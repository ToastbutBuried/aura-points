package com.toast.aurapoints.classes.client.moves;

import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.classes.client.ClassesClient;
import com.toast.aurapoints.classes.client.ClientNet;
import com.toast.aurapoints.classes.client.moves.ClientMoves.Body;
import com.toast.aurapoints.classes.moves.Move;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * CLIENT ONLY. Clicks with empty hands become moves; every click that means something in vanilla (mining, opening, trading,
 * riding) stays what it is. The move shows at once here and the server decides what it does.
 */
@EventBusSubscriber(modid = ClassesAddon.ID, value = Dist.CLIENT)
final class MovesInput {
	private MovesInput() {
	}

	private static Move last = Move.NONE;
	private static int lastAt = -1000, ready, flyingReady, axeReady;
	/** A click a moment too early is kept until the fist is free again. */
	private static int buffered = -1000;
	private static boolean flip;
	/** The attack key throws (it went down while the arms were full). */
	private static boolean throwing;
	private static int chargeFor;
	private static boolean airJump, wasJump;
	private static int wallKicks;
	/** In the air after a throw: our own course, so that it flies the arc the thrower saw. */
	private static Vec3 flight;
	private static int flightFor;

	static void clear() {
		last = Move.NONE;
		lastAt = -1000;
		ready = flyingReady = axeReady = 0;
		buffered = -1000;
		throwing = false;
		chargeFor = 0;
		flight = null;
	}

	private static boolean playing(LocalPlayer p) {
		return ClientMoves.on && ClientNet.live() && p.isAlive() && !p.isSpectator();
	}

	/** Free to punch and grab. */
	private static boolean able(LocalPlayer p, Body b) {
		return playing(p) && !p.isPassenger() && !p.isSleeping() && !p.isFallFlying() && !b.down && b.stun <= 0 && b.by < 0 && !b.flying;
	}

	private static boolean emptyHanded(LocalPlayer p) {
		return p.getMainHandItem().isEmpty() || ClientMoves.anyHands;
	}

	private static boolean fighting() {
		return ClientMoves.clock() - lastAt < 60;
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onClick(InputEvent.InteractionKeyMappingTriggered event) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer p = mc.player;
		if (p == null || !playing(p)) return;
		Body b = ClientMoves.me();
		if (b.down || b.stun > 0 || b.by >= 0 || b.flying) {
			// lying in somebody's arms, seeing stars: no clicks at all (the server says no as well)
			if (event.isAttack() || event.isUseItem()) stop(event);
			return;
		}
		if (!able(p, b) || !emptyHanded(p)) return;
		if (event.isAttack()) {
			if (b.carries >= 0) {
				stop(event);
				if (!throwing && mc.options.keyAttack.isDown()) {
					throwing = true;
					chargeFor = 0;
					b.charge = true;
					ClientNet.send("mv", ClientMoves.tag("charge"));
				} else if (!throwing) {
					// a click shorter than a tick
					toss(b, 0);
				}
				return;
			}
			HitResult hit = mc.hitResult;
			if (hit instanceof EntityHitResult eh && !(eh.getEntity() instanceof LivingEntity l && !(l instanceof ArmorStand))) return;
			if (hit instanceof BlockHitResult bh && hit.getType() == HitResult.Type.BLOCK) {
				// mining stays mining. Only in a fight a fist that aims just past somebody still goes at them
				if (mc.gameMode != null && mc.gameMode.isDestroying()) return;
				if (!(fighting() && near(p, bh.getLocation()) != null) && !(falling(p) && ClientMoves.clock() >= axeReady && p.fallDistance > 1.5f)) return;
			}
			stop(event);
			click(p, b);
		} else if (event.isUseItem() && event.getHand() == InteractionHand.MAIN_HAND) {
			if (b.carries >= 0) {
				stop(event);
				return;
			}
			if (!p.getOffhandItem().isEmpty() && !ClientMoves.anyHands || !guards(p, mc.hitResult)) return;
			stop(event);
			if (!b.guard) {
				b.guard = true;
				ClientNet.send("mv", ClientMoves.tag("guard"));
			}
		}
	}

	private static void stop(InputEvent.InteractionKeyMappingTriggered event) {
		event.setCanceled(true);
		event.setSwingHand(false);
	}

	/** Would a right click here do nothing in vanilla? Only then it raises the guard. */
	private static boolean guards(LocalPlayer p, HitResult hit) {
		if (hit == null || hit.getType() == HitResult.Type.MISS) return true;
		if (hit instanceof EntityHitResult eh) {
			Entity e = eh.getEntity();
			return e instanceof Player || e instanceof Enemy && !(e instanceof OwnableEntity);
		}
		if (hit instanceof BlockHitResult bh) return !clickable(p.level().getBlockState(bh.getBlockPos())) && (fighting() || threatened(p));
		return false;
	}

	private static boolean threatened(LocalPlayer p) {
		return !p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(6), e -> e instanceof Enemy && e.isAlive()).isEmpty();
	}

	private static final Map<Class<?>, Boolean> CLICKABLE = new HashMap<>();

	/** Blocks that do something on a click with an empty hand: they bring their own code for it. */
	private static boolean clickable(BlockState state) {
		if (state.getBlock() instanceof BushBlock || state.hasBlockEntity()) return true;
		return CLICKABLE.computeIfAbsent(state.getBlock().getClass(), c -> {
			for (Class<?> k = c; k != null && k != Block.class && k != BlockBehaviour.class; k = k.getSuperclass()) {
				try {
					k.getDeclaredMethod("useWithoutItem", BlockState.class, Level.class, BlockPos.class, Player.class, BlockHitResult.class);
					return true;
				} catch (NoSuchMethodException ignored) {
					// not here
				} catch (LinkageError | RuntimeException e) {
					return true;
				}
			}
			return false;
		});
	}

	/** Somebody right beside the line of sight, nearer than the block behind them. */
	private static LivingEntity near(LocalPlayer p, Vec3 block) {
		Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
		double max = Math.min(4.2, block.distanceTo(eye) + 0.6);
		LivingEntity best = null;
		double bestDot = Math.cos(Math.toRadians(26));
		for (LivingEntity e : p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(4.5), e -> e != p && e.isAlive() && !(e instanceof ArmorStand))) {
			AABB box = e.getBoundingBox();
			if (box.distanceToSqr(eye) > max * max) continue;
			double dot = box.getCenter().subtract(eye).normalize().dot(look);
			if (dot > bestDot) {
				bestDot = dot;
				best = e;
			}
		}
		return best;
	}

	private static boolean falling(LocalPlayer p) {
		return !p.onGround() && p.getDeltaMovement().y < -0.08 && p.fallDistance > 0.35f && !p.isInWater() && !p.onClimbable() && !p.getAbilities().flying;
	}

	private static void click(LocalPlayer p, Body b) {
		int now = ClientMoves.clock();
		if (now < ready) {
			if (ready - now <= 5) buffered = now;
			return;
		}
		buffered = -1000;
		int target = -1;
		if (Minecraft.getInstance().hitResult instanceof EntityHitResult eh) target = eh.getEntity().getId();
		Move m;
		if (b.arrows > 0) m = Move.THROW_ARROW;
		else if (falling(p) && now >= axeReady) m = Move.AXE;
		else if (p.isSprinting() && now >= flyingReady && !p.isInWater() && !p.getAbilities().flying) m = Move.FLYING;
		else if (ClientMoves.hint.startsWith("finish")) {
			m = flip ? Move.SPIN_KICK : Move.UPPERCUT;
			flip = !flip;
			target = ClientMoves.hintId;
		} else if (ClientMoves.hint.startsWith("takedown") && p.isShiftKeyDown()) {
			m = Move.TAKEDOWN;
			target = ClientMoves.hintId;
		} else m = Move.next(last, now - lastAt);
		run(p, b, m, target, true);
	}

	/** Shows the move at once and tells the server. */
	static void run(LocalPlayer p, Body b, Move m, int target, boolean tell) {
		int now = ClientMoves.clock();
		last = m;
		lastAt = now;
		ready = now + m.cooldown;
		if (b.guard) {
			b.guard = false;
			ClientNet.send("mv", ClientMoves.tag("unguard"));
		}
		b.play(m, target);
		if (m == Move.FLYING) {
			flyingReady = now + ClientMoves.flyingCooldown;
			Vec3 dir = Vec3.directionFromRotation(0, p.getYRot());
			float s = ClientMoves.flyingSpeed;
			Vec3 v = p.getDeltaMovement();
			p.setDeltaMovement(dir.x * s, Math.max(v.y, p.onGround() ? 0.34 : 0.2), dir.z * s);
		} else if (m == Move.AXE) {
			axeReady = now + ClientMoves.axeCooldown;
			Vec3 v = p.getDeltaMovement();
			p.setDeltaMovement(v.x * 0.6, Math.min(v.y, -0.25), v.z * 0.6);
		}
		if (m == Move.JAB || m == Move.CROSS || m == Move.HEAVY || m == Move.UPPERCUT || m == Move.SPIN_KICK) lunge(p, m, target);
		MovesCamera.started(m);
		if (!tell) return;
		CompoundTag t = ClientMoves.tag("hit");
		t.putInt("m", m.ordinal());
		if (target >= 0) t.putInt("id", target);
		ClientNet.send("mv", t);
	}

	/** Every punch goes with a small step at whoever it is for, or a string would run out of reach after two hits. */
	private static void lunge(LocalPlayer p, Move m, int target) {
		if (!p.onGround() || p.isShiftKeyDown() || p.input.forwardImpulse < 0) return;
		LivingEntity e = p.level().getEntity(target) instanceof LivingEntity l ? l : near(p, p.getEyePosition().add(p.getLookAngle().scale(5)));
		if (e == null || !e.isAlive()) return;
		Vec3 to = e.position().subtract(p.position()).multiply(1, 0, 1);
		double gap = to.length() - e.getBbWidth() / 2 - 1.1;
		if (gap < 0.15 || gap > 3.5 || Math.abs(e.getY() - p.getY()) > 1.2) return;
		// on the ground a push fades to about 2.2 times itself in total
		double push = Math.min(m == Move.JAB ? 0.26 : 0.4, gap / 2.2);
		Vec3 v = p.getDeltaMovement(), d = to.normalize();
		double have = Math.max(0, v.x * d.x + v.z * d.z);
		if (push <= have) return;
		Vec3 step = d.scale(push - have);
		// never over an edge
		if (p.level().noBlockCollision(p, p.getBoundingBox().move(d.scale(Math.min(gap, 1))).move(0, -1.2, 0))) return;
		p.setDeltaMovement(v.add(step));
	}

	/** Does the server's word about our own move change what we already show? */
	static boolean takes(Body b, Move m) {
		if (b.move == m && b.at < 10) return false;
		boolean fist = m == Move.JAB || m == Move.CROSS || m == Move.HEAVY;
		if (fist && (b.move == Move.JAB || b.move == Move.CROSS || b.move == Move.HEAVY) && b.at < 9) return false;
		if ((m == Move.UPPERCUT || m == Move.SPIN_KICK) && (b.move == Move.UPPERCUT || b.move == Move.SPIN_KICK) && b.at < 12) return false;
		// a throw or an arrow we let go ourselves a moment ago, already over on our side
		return !(m == Move.THROW && ClientMoves.clock() - lastAt < 12 && last == Move.THROW);
	}

	private static void toss(Body b, float power) {
		if (b.load && power * b.chargeTicks < ClientMoves.loadHold - 0.5f) {
			// a click by reflex: the server lets it rattle
			ClientNet.send("mv", ClientMoves.tag("throw"));
			throwing = false;
			b.charge = false;
			b.shake = 1;
			return;
		}
		CompoundTag t = ClientMoves.tag("throw");
		t.putFloat("p", power);
		ClientNet.send("mv", t);
		throwing = false;
		b.charge = false;
		last = Move.THROW;
		lastAt = ClientMoves.clock();
		ready = lastAt + Move.THROW.cooldown;
		b.play(Move.THROW, b.carries);
		MovesCamera.started(Move.THROW);
	}

	/** Whatever we carried is gone. */
	static void letGo(int carrier) {
		LocalPlayer p = Minecraft.getInstance().player;
		if (p == null || p.getId() != carrier) return;
		throwing = false;
		chargeFor = 0;
	}

	/** 0..1 while the throw charges, -1 else. */
	static float charge(float partial) {
		Body b = ClientMoves.me();
		return throwing && b.carries >= 0 && !(b.load && chargeFor < 2) ? Mth.clamp((chargeFor + partial) / b.chargeTicks, 0, 1) : -1;
	}

	static void thrown(Body b) {
		flight = b.v;
		flightFor = 0;
		MovesCamera.kick(-4, 3, 6);
	}

	@SubscribeEvent
	public static void before(ClientTickEvent.Pre event) {
		LocalPlayer p = Minecraft.getInstance().player;
		if (p == null || flight == null) return;
		Body b = ClientMoves.me();
		if (!b.flying || p.isPassenger() || !p.isAlive() || p.isInWater() || flightFor > 3 && p.onGround() || ++flightFor > 120) {
			flight = null;
			return;
		}
		if (flightFor > 1) {
			// a wall takes the speed; the server tells us where it bounces
			if (p.horizontalCollision) flight = new Vec3(flight.x * 0.1, flight.y, flight.z * 0.1);
			flight = new Vec3(flight.x * b.drag, (flight.y - b.gravity) * b.drag, flight.z * b.drag);
		}
		p.setDeltaMovement(flight);
	}

	@SubscribeEvent
	public static void onTick(ClientTickEvent.Post event) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer p = mc.player;
		while (ClassesClient.GRAB.consumeClick()) {
			if (p == null || !playing(p) || mc.screen != null) continue;
			Body b = ClientMoves.me();
			if (!able(p, b)) continue;
			if (!emptyHanded(p)) {
				p.displayClientMessage(net.minecraft.network.chat.Component.literal("Your main hand must be empty"), true);
				continue;
			}
			ClientNet.send("mv", ClientMoves.tag("grab"));
			if (b.carries < 0 && !b.busy()) b.play(Move.REACH, -1);
		}
		if (p == null || !playing(p)) return;
		Body b = ClientMoves.me();
		int now = ClientMoves.clock();

		if (b.guard && (!mc.options.keyUse.isDown() || !able(p, b) || !emptyHanded(p) || !p.getOffhandItem().isEmpty() && !ClientMoves.anyHands || mc.screen != null)) {
			b.guard = false;
			ClientNet.send("mv", ClientMoves.tag("unguard"));
		}
		if (throwing) {
			if (b.carries < 0 || !able(p, b)) {
				throwing = false;
				b.charge = false;
			} else if (mc.options.keyAttack.isDown() && mc.screen == null) {
				chargeFor = Math.min(chargeFor + 1, b.chargeTicks);
			} else {
				toss(b, chargeFor / (float) b.chargeTicks);
			}
		}
		if (now - buffered <= 6 && now >= ready && able(p, b) && b.carries < 0 && emptyHanded(p)) click(p, b);
		wall(p, b);
	}

	/** WALL_KICK: jump again against a wall in the air. Twice at most before the ground. */
	private static void wall(LocalPlayer p, Body b) {
		boolean jump = p.input.jumping;
		boolean pressed = jump && !wasJump;
		wasJump = jump;
		if (p.onGround() || p.isInWater() || p.onClimbable()) {
			wallKicks = 0;
			airJump = false;
			return;
		}
		if (!airJump) {
			// the jump that brought us up does not count
			airJump = true;
			if (pressed) return;
		}
		if (!pressed || !ClientMoves.wallKick || wallKicks >= 2 || !able(p, b) || b.carries >= 0 || p.getAbilities().flying) return;
		Vec3 away = Vec3.ZERO;
		for (Vec3 d : List.of(new Vec3(0.35, 0, 0), new Vec3(-0.35, 0, 0), new Vec3(0, 0, 0.35), new Vec3(0, 0, -0.35))) {
			if (!p.level().noBlockCollision(p, p.getBoundingBox().deflate(0, 0.3, 0).move(d))) away = away.subtract(d);
		}
		if (away.lengthSqr() < 0.01) return;
		wallKicks++;
		away = away.normalize();
		Vec3 look = Vec3.directionFromRotation(0, p.getYRot());
		Vec3 go = away.scale(0.34).add(look.scale(look.dot(away) > -0.3 ? 0.22 : 0));
		p.setDeltaMovement(go.x, 0.56, go.z);
		p.fallDistance = 0;
		b.play(Move.WALL_KICK, -1);
		MovesCamera.started(Move.WALL_KICK);
		ClientNet.send("mv", ClientMoves.tag("wall"));
	}

	@SubscribeEvent(priority = EventPriority.LOW)
	public static void onMove(MovementInputUpdateEvent event) {
		LocalPlayer p = Minecraft.getInstance().player;
		if (p == null || event.getEntity() != p) return;
		Body b = ClientMoves.get(p.getId());
		if (b == null) return;
		var in = event.getInput();
		if (b.flying && flight != null) {
			in.forwardImpulse = in.leftImpulse = 0;
			in.jumping = false;
		} else if (b.down) {
			in.jumping = false;
		} else if (b.carries >= 0 && b.weight > ClientMoves.sprintWeight) {
			// too heavy to run: with keys this soft the game starts no sprint, the server makes up for the walking speed
			p.setSprinting(false);
			in.forwardImpulse *= Move.NO_SPRINT;
			in.leftImpulse *= Move.NO_SPRINT;
		}
	}
}
