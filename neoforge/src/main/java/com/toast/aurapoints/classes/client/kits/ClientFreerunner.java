package com.toast.aurapoints.classes.client.kits;

import com.toast.aurapoints.classes.kits.FreerunnerGround;
import com.toast.aurapoints.classes.client.AuraClient;
import com.toast.aurapoints.classes.client.moves.MovesHud;
import com.toast.aurapoints.classes.client.moves.RunnerBody;
import com.toast.aurapoints.classes.core.Net;
import com.toast.aurapoints.classes.moves.Move;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;

import javax.annotation.Nullable;

/**
 * CLIENT ONLY. The Freerunner's feet: slide, vault, roll and wall run move the own player here, at once, right before vanilla
 * moves them; the server is told in the same tick, before the new position, and answers only when it says no. Any push from
 * outside (an aura, a blow) ends what runs and keeps its speed.
 */
final class ClientFreerunner extends ClientKit {
	private static final int WALK = 0, SLIDE = 1, VAULT = 2, WALL = 3, ROLL = 4;

	// the server's numbers
	private static int slideTicks = 18, slideRest = 10, rollTicks = 8, wallTicks = 30, wallMax = 4;
	private static float slideBoost = 1.4f;
	/** The server said no (or knows better): stop at the next chance. */
	private static boolean refused;

	static {
		Net.onClient("runme", t -> {
			if (t.contains("no")) {
				refused = true;
				return;
			}
			slideTicks = t.getInt("st");
			slideRest = t.getInt("sr");
			rollTicks = t.getInt("ro");
			wallTicks = Math.max(1, t.getInt("wt"));
			wallMax = t.getInt("wm");
			slideBoost = t.getFloat("sb");
		});
	}

	private int doing, since, clock, rest;
	private Vec3 dir = Vec3.ZERO, wall = Vec3.ZERO;
	private double speed, top;
	private boolean wasSneak, wasJump, kicked;
	/** The jump key was used up by a move: vanilla (and the bare hands' wall kick) see it again once it was let go. */
	private boolean swallow;
	private int airFor, slideAsk = -100, rollAsk = -100, walls, over;
	private double floor, fell, wasY;
	@Nullable
	private Vec3 lastWall, was;
	/** What vanilla left of the velocity after the last tick; anything else now is a push from outside. */
	@Nullable
	private Vec3 left;

	@Override
	void clear() {
		LocalPlayer p = Minecraft.getInstance().player;
		if (p != null && doing != WALK) stop(p);
		doing = WALK;
		wasSneak = wasJump = swallow = kicked = false;
		slideAsk = rollAsk = -100;
		rest = walls = airFor = 0;
		lastWall = was = left = null;
	}

	/** Nothing else has a say in where they go. */
	private static boolean able(LocalPlayer p) {
		return RunnerBody.free() && !AuraClient.held() && !p.isPassenger() && !p.isFallFlying() && !p.getAbilities().flying && !p.isInWater() && !p.isInLava()
				&& !p.isSwimming() && !p.isAutoSpinAttack() && !p.isSleeping() && !p.noPhysics && !p.onClimbable();
	}

	private static double run(LocalPlayer p) {
		double s = p.getAttributeValue(Attributes.MOVEMENT_SPEED);
		return (p.isSprinting() ? s : s * 1.3) * 2.16;
	}

	private static Vec3 flat(Vec3 v) {
		return new Vec3(v.x, 0, v.z);
	}

	private static CompoundTag way(Vec3 d) {
		CompoundTag t = new CompoundTag();
		t.putFloat("x", (float) d.x);
		t.putFloat("z", (float) d.z);
		return t;
	}

	@Override
	void movement(LocalPlayer p, MovementInputUpdateEvent event) {
		Input in = event.getInput();
		clock++;
		boolean sneak = in.shiftKeyDown, jump = in.jumping, sneaked = sneak && !wasSneak, jumped = jump && !wasJump;
		wasSneak = sneak;
		wasJump = jump;
		if (rest > 0) rest--;
		// on a wall "ground" is only our own word for it (see tick)
		if (doing == WALL && p.level().noBlockCollision(p, p.getBoundingBox().move(0, -0.06, 0))) p.setOnGround(false);
		Vec3 now = p.position(), step = was == null ? Vec3.ZERO : now.subtract(was);
		was = now;
		if (step.lengthSqr() > 16) step = Vec3.ZERO; // teleported
		double pace = step.horizontalDistance();
		boolean landed = p.onGround() && airFor > 0;
		if (p.onGround()) {
			floor = p.getY();
			airFor = walls = 0;
			lastWall = null;
		} else {
			airFor++;
			fell = p.fallDistance;
		}
		if (!jump || p.onGround()) swallow = false;

		if (!able(p) || refused) {
			refused = false;
			if (doing != WALK) stop(p);
			return;
		}
		Vec3 v = p.getDeltaMovement();
		if (doing != WALK && left != null && v.subtract(left).lengthSqr() > 0.08 * 0.08) stop(p);
		since++;
		switch (doing) {
			case SLIDE -> slide(p, in, pace, sneaked, jumped);
			case VAULT -> vault(p, in);
			case WALL -> along(p, in, sneaked, jumped);
			case ROLL -> rolling(p, in);
			default -> {
			}
		}
		if (doing == WALK) {
			if (sneaked) {
				slideAsk = clock;
				// mashing does not help: every press starts the count again, and only the first of a row counts
				if (!p.onGround() && p.fallDistance > 1.5f && clock - rollAsk > 15) {
					rollAsk = clock;
					send("roll");
				}
			}
			if (landed && fell >= 2.5 && clock - rollAsk <= rollTicks + 1) startRoll(p, in, pace);
			else if (sneak && p.onGround() && clock - slideAsk <= 8) startSlide(p, in, pace);
			else if (jump && !sneak && !vaults(p, in, pace)) startWall(p, in, step);
		}
		if (swallow) in.jumping = false;
		wasY = p.getY();
	}

	private boolean running(LocalPlayer p, Input in) {
		return p.isSprinting() && in.forwardImpulse > 0 && !p.isUsingItem();
	}

	// ---- slide

	private void startSlide(LocalPlayer p, Input in, double pace) {
		if (!running(p, in) || rest > 0 || pace < 0.12 || pace > 0.9 || !FreerunnerGround.onBlocks(p)) return;
		slideAsk = -100;
		doing = SLIDE;
		since = over = 0;
		kicked = false;
		dir = flat(p.getDeltaMovement()).lengthSqr() > 1.0E-3 ? flat(p.getDeltaMovement()).normalize() : Vec3.directionFromRotation(0, p.getYRot());
		speed = Math.min(0.65, Math.max(pace, run(p)) * slideBoost);
		send("slide", way(dir));
		p.setForcedPose(Pose.SWIMMING);
		p.setPose(Pose.SWIMMING);
		RunnerBody.own(RunnerBody.SLIDE, 0);
		RunnerBody.play(Move.SLIDE, -1);
		// a sneak key that stays down by itself has done its work
		var key = Minecraft.getInstance().options;
		if (key.toggleCrouch().get() && key.keyShift.isDown()) key.keyShift.setDown(true);
		slide(p, in, pace, false, false);
	}

	private void slide(LocalPlayer p, Input in, double pace, boolean sneaked, boolean jumped) {
		boolean low = !FreerunnerGround.roomToStand(p);
		over = p.onGround() ? 0 : over + 1;
		// the look steers, a little
		float yaw = (float) (Mth.atan2(dir.z, dir.x) * Mth.RAD_TO_DEG) - 90;
		yaw += Mth.clamp(Mth.wrapDegrees(p.getYRot() - yaw), -3.5f, 3.5f);
		dir = Vec3.directionFromRotation(0, yaw);
		if (p.onGround()) speed -= 0.008;
		if (since > 1 && wasY - p.getY() > 0.2 && over < 3) speed = Math.min(0.65, speed + 0.05); // downhill
		// under a low ceiling nobody gets up: it goes on as long as it goes on
		if (low) speed = Math.max(speed, 0.22);
		boolean stuck = since > 2 && pace < 0.05;
		boolean over = !p.isSprinting() || stuck || !low && (since > slideTicks || speed < 0.17 || this.over > 8 || sneaked && since > 4) || since > 90;
		if (over || jumped && !low) {
			stop(p);
			if (!stuck) {
				p.setDeltaMovement(dir.x * speed, p.getDeltaMovement().y, dir.z * speed);
				p.setSprinting(in.forwardImpulse > 0);
			}
			// still holding sneak: that was for the slide
			in.shiftKeyDown = in.shiftKeyDown && low;
			return;
		}
		if (p.getForcedPose() != Pose.SWIMMING) p.setForcedPose(Pose.SWIMMING);
		// no walking and no sneaking now (sneaking would also stop at every edge), but still running for vanilla
		in.shiftKeyDown = false;
		in.jumping = false;
		in.leftImpulse = 0;
		in.forwardImpulse = 1.0E-4f;
		p.setDeltaMovement(dir.x * speed, p.getDeltaMovement().y, dir.z * speed);
	}

	// ---- vault

	private boolean vaults(LocalPlayer p, Input in, double pace) {
		var o = Minecraft.getInstance().options;
		if (!running(p, in) || pace > 0.9 || o.keyUse.isDown() || Minecraft.getInstance().gameMode.isDestroying()) return false;
		Vec3 go = Vec3.directionFromRotation(0, p.getYRot());
		double y = FreerunnerGround.ledge(p, go, 0.25 + Math.max(pace, 0.2) * 1.2, floor);
		if (Double.isNaN(y)) return false;
		doing = VAULT;
		since = over = 0;
		top = y;
		dir = go;
		speed = Mth.clamp(Math.max(pace, run(p)), 0.2, 0.5);
		send("vault", way(dir));
		RunnerBody.play(Move.VAULT, -1);
		vault(p, in);
		return true;
	}

	private void vault(LocalPlayer p, Input in) {
		in.jumping = false;
		in.shiftKeyDown = false;
		swallow = true;
		double up = top - p.getY();
		if (since > 14 || in.forwardImpulse <= 0 || over > 0 && p.onGround()) {
			end(p, in);
			return;
		}
		if (up > 0.01) {
			// up first, and forward only as far as the wall lets them: bumping into it would end the run
			boolean free = p.level().noBlockCollision(p, p.getBoundingBox().move(dir.x * speed, Math.min(0.45, up), dir.z * speed));
			p.setDeltaMovement(free ? dir.x * speed : 0, Math.min(0.45, up + 0.01), free ? dir.z * speed : 0);
			if (since > 8) end(p, in);
			return;
		}
		if (++over > 4) {
			end(p, in);
			return;
		}
		p.setDeltaMovement(dir.x * speed, 0, dir.z * speed);
		p.fallDistance = 0;
		p.setSprinting(true);
	}

	private void end(LocalPlayer p, Input in) {
		stop(p);
		p.setDeltaMovement(dir.x * speed, p.getDeltaMovement().y, dir.z * speed);
		if (in.forwardImpulse > 0) p.setSprinting(true);
	}

	// ---- roll

	private void startRoll(LocalPlayer p, Input in, double pace) {
		rollAsk = slideAsk = -100;
		doing = ROLL;
		since = 0;
		dir = Vec3.directionFromRotation(0, p.getYRot());
		if (in.forwardImpulse > 0) speed = Mth.clamp(Math.max(pace, run(p)), 0.2, 0.6);
		else speed = 0;
		RunnerBody.play(Move.ROLL, -1);
		rolling(p, in);
	}

	private void rolling(LocalPlayer p, Input in) {
		in.jumping = false;
		in.shiftKeyDown = false;
		if (since > 8 || !p.onGround() && since > 2) {
			if (speed > 0) end(p, in);
			else stop(p);
			return;
		}
		if (speed <= 0) {
			in.forwardImpulse = in.leftImpulse = 0;
			return;
		}
		// not over an edge nobody saw coming
		if (p.level().noBlockCollision(p, p.getBoundingBox().move(dir.scale(speed * 2)).expandTowards(0, -2.5, 0))) {
			stop(p);
			return;
		}
		p.setDeltaMovement(dir.x * speed, p.getDeltaMovement().y, dir.z * speed);
		p.setSprinting(true);
	}

	// ---- wall run

	private void startWall(LocalPlayer p, Input in, Vec3 step) {
		if (ClientClasses.level < 2 || p.onGround() || airFor < 3 || walls >= wallMax || !running(p, in) || Minecraft.getInstance().options.keyUse.isDown()) return;
		double up = p.getDeltaMovement().y, pace = step.horizontalDistance();
		if (up > 0.2 || up < -0.6 || pace < 0.12 || pace > 0.9) return;
		Vec3 go = flat(step).normalize(), side = FreerunnerGround.wall(p, go, 0.3);
		if (side == null || lastWall != null && side.dot(lastWall) > 0.9) return;
		Vec3 to = go.subtract(side.scale(go.dot(side))).normalize();
		if (Vec3.directionFromRotation(0, p.getYRot()).dot(to) < 0.4 || !FreerunnerGround.clear(p, to)) return;
		doing = WALL;
		since = 0;
		walls++;
		lastWall = wall = side;
		dir = to;
		speed = Mth.clamp(Math.max(pace, run(p) * 1.1), 0.2, 0.5);
		// is the wall on the right hand?
		int hand = dir.x * side.z - dir.z * side.x > 0 ? 1 : -1;
		CompoundTag t = way(dir);
		t.putInt("side", hand);
		send("wall", t);
		RunnerBody.own(RunnerBody.WALL, hand);
		RunnerBody.play(Move.WALL_RUN, -1);
		along(p, in, false, false);
	}

	private void along(LocalPlayer p, Input in, boolean sneaked, boolean jumped) {
		in.jumping = false;
		swallow = true;
		floor = p.getY() - 0.6;
		if (jumped) {
			stop(p);
			Vec3 look = Vec3.directionFromRotation(0, p.getYRot());
			// off the wall, on where they look (never back into it)
			Vec3 go = look.subtract(wall.scale(Math.max(0, look.dot(wall)))).scale(0.3).subtract(wall.scale(0.3));
			p.setDeltaMovement(go.x, 0.48, go.z);
			p.fallDistance = 0;
			p.setSprinting(true);
			send("off");
			RunnerBody.play(Move.WALL_KICK, -1);
			return;
		}
		boolean ends = p.onGround() && since > 1 || since > wallTicks || sneaked || in.forwardImpulse <= 0 || !FreerunnerGround.wallAt(p, wall, 0.4)
				|| Vec3.directionFromRotation(0, p.getYRot()).dot(dir) < -0.2;
		if (ends || !FreerunnerGround.clear(p, dir)) {
			end(p, in);
			// round the corner or onto the edge at its end
			swallow = false;
			if (in.forwardImpulse > 0 && !sneaked && Minecraft.getInstance().options.keyJump.isDown()) vaults(p, in, speed);
			return;
		}
		in.leftImpulse = 0;
		boolean gap = !FreerunnerGround.wallAt(p, wall, 0.12);
		Vec3 go = dir.scale(speed).add(wall.scale(gap ? 0.08 : 0));
		p.setDeltaMovement(go.x, 0.12 * (1 - 2.0 * since / wallTicks) + 0.01, go.z);
		p.fallDistance = 0;
		p.setSprinting(true);
	}

	// ---- the end of everything

	private void stop(LocalPlayer p) {
		int what = doing;
		doing = WALK;
		RunnerBody.own(RunnerBody.NONE, 0);
		if (what == SLIDE) {
			rest = slideRest;
			// from here on vanilla decides: up if there is room, else it stays as low as it must
			if (!RunnerBody.flat() && p.getForcedPose() == Pose.SWIMMING) p.setForcedPose(null);
		}
		if (what == SLIDE || what == WALL) send("end");
	}

	@Override
	void tick(LocalPlayer p) {
		left = p.getDeltaMovement();
		// on a wall there is ground under the feet: a press of jump goes off the wall and is no double jump (Wind, Skyrunner)
		if (doing == WALL) p.setOnGround(true);
	}

	@Override
	void click(LocalPlayer p, InputEvent.InteractionKeyMappingTriggered event) {
		if (doing != SLIDE || !event.isAttack() || !RunnerBody.bare()) return;
		event.setCanceled(true);
		event.setSwingHand(false);
		if (kicked) return;
		kicked = true;
		RunnerBody.play(Move.SLIDE_KICK, -1);
		CompoundTag t = new CompoundTag();
		if (Minecraft.getInstance().hitResult instanceof EntityHitResult e) t.putInt("id", e.getEntity().getId());
		send("kick", t);
	}

	@Nullable
	@Override
	Component hint(LocalPlayer p) {
		var o = Minecraft.getInstance().options;
		if (doing == WALL) return key(o.keyJump, "  off the wall");
		if (doing == SLIDE) return !kicked && RunnerBody.bare() && !p.level().getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, p.getBoundingBox().inflate(4, 1, 4), e -> e instanceof Enemy && e.isAlive()).isEmpty()
				? key(o.keyAttack, "  kick") : null;
		if (!p.onGround() && p.fallDistance > 3 && able(p)) return key(o.keyShift, "  just before the ground: roll");
		if (ClientClasses.level >= 3 && ClientClasses.bar >= 0.995f) return Component.literal("The next hit misses you").withStyle(s -> s.withColor(0x7BE0B0));
		return null;
	}

	private static Component key(net.minecraft.client.KeyMapping k, String what) {
		return MovesHud.key(MovesHud.name(k)).append(what);
	}
}
