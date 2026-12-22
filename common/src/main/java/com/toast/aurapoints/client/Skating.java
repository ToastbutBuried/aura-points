package com.toast.aurapoints.client;

import com.toast.aurapoints.ability.AuraSounds;
import com.toast.aurapoints.ability.SkateState;
import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.network.RiftInputPacket;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.ClientTickEvent;
import com.toast.aurapoints.shim.neoforge.network.PacketDistributor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * CLIENT ONLY. Everybody on ice skates (Frost's Skater branch, ability/Skater), your own player too: how fast they go, how
 * steep it is, how hard they turn, where their stride and their spin jump are. All of it is read off their movement, tick
 * by tick; client/SkatingAnimation poses the body from it, client/SkateLayer draws the skates, client/SkateTrail the ice,
 * client/SpeedHud the bar. client/SkateDrive moves your own player.
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class Skating {

	private Skating() {
	}

	/** Heard nothing for this many ticks (Skater.RESEND_TICKS is 20): they stopped, or are out of sight. */
	private static final int TIMEOUT = 70;
	/** Below this share of the starting speed, sneaking is just sneaking. */
	static final double TUCK_FROM = 0.7;

	/** The numbers the server sends with "on" (Skater.send); speeds in blocks a tick, turns in degrees a tick. */
	record Params(double start, double top, double downhill, int build, double turnSlow, double turnFast, double spinAt, int trail, boolean edges, double tuck, double tuckTurn, double tuckMax, double uphill,
				  double hopGain, double hopMax, int hopWindow, double hopAngle, double hopPerfect, double hopDrop) {
		static Params parse(String[] p) {
			return new Params(Double.parseDouble(p[1]) / 20, Double.parseDouble(p[2]) / 20, Double.parseDouble(p[3]) / 20, Math.max(1, Integer.parseInt(p[4])),
					Double.parseDouble(p[5]), Double.parseDouble(p[6]), Double.parseDouble(p[7]), Math.max(1, Integer.parseInt(p[8])), p[9].equals("1"),
					Double.parseDouble(p[10]), Double.parseDouble(p[11]), Double.parseDouble(p[12]), Double.parseDouble(p[13]),
					Double.parseDouble(p[14]) / 20, Double.parseDouble(p[15]), Integer.parseInt(p[16]), Double.parseDouble(p[17]),
					Double.parseDouble(p[18]), Double.parseDouble(p[19]));
		}
	}

	/** The moves (ability/SkateMoves) that take the body over for a moment, and how many ticks each lasts. */
	static final int SLASH = 1, STOP = 2, WHIRL = 3, LANCE = 4, RAMP = 5, SLICK = 6, BURST = 7, WALL = 8, DROP = 9;
	static final int[] LENGTH = {0, 13, 14, 16, 18, 14, 13, 15, 15, 16};
	/** The dive of a Drop In stays at this tick of its pose until the ice is reached. */
	private static final int DROP_HANG = 4;
	private static final List<String> MOVES = List.of("", "slash", "stop", "whirl", "lance", "ramp", "slick", "burst", "wall", "drop");

	/** One skater. Values with an O are last tick's, to draw between ticks. */
	static final class Rider {
		final int id;
		Params params;
		boolean on = true;
		int heard;
		/** 0 = walking as usual, 1 = fully in the skating pose. */
		float weight, weightO;
		double x, y, z;
		boolean placed, ground = true, groundO = true;
		/** Blocks a tick, smoothed; the bar 0..1. */
		double speed, speedO;
		float bar, barO;
		/** Rise over run, smoothed: below 0 = downhill. */
		float slope;
		float down, downO, up, upO;
		/** Where they are heading (yaw, degrees), how hard they turn: -1 left .. 1 right. */
		float heading, headingO;
		/** How far the ice has grown out ahead of the blades, 0..1. */
		float reach, reachO;
		boolean headed;
		float turn, turnO;
		/** How much they push (0 = only gliding along), brake, and are in the air. */
		float push, pushO, brake, brakeO, air, airO;
		/** Ducked low for speed (sneaking), 0..1. */
		float tuck, tuckO;
		/** How far beyond the normal full speed they are, 0..1 (1 = the most a tuck gives). */
		float over, overO;
		/** Where the blades last touched the ice. */
		double gx, gy, gz;
		/** The stride, in whole strides (right push, left push). */
		float phase, phaseO;
		/** Minecraft's steps made a slope (SkateGround), as offsets to the feet: for the eyes, and for the body and the ice. */
		float step, stepO, ramp, rampO;
		/** The knees giving way on a landing, 0..1; degrees turned in the last tick. */
		float dip, dipO, curve, curveO;
		/** A bad landing wobbles this much. */
		float wobble, wobbleO;
		/** Riding the avalanche, 0..1; how far it lifts them (blocks), over walls evened out. */
		float wave, waveO, raise, raiseO;
		double fall;
		// the spin jump: seconds into the approved animation (0.42 = take-off, 2.2 = over; below 0 = none), degrees turned
		float jump = -1, jumpO = -1, spin, spinO;
		/** The move they are doing (0 = none) and for how many ticks. */
		int move, moveAge;
		/** The lance broke on someone: gone from the hand. */
		boolean broken;
		private float rest, settled;
		private int unwind = -1;
		final ArrayDeque<SkateTrail.Point> trail = new ArrayDeque<>();
		/** The blades left the ground (or moved elsewhere) since the last bit of ice. */
		boolean lifted = true;

		Rider(int id) {
			this.id = id;
		}

		/** 0..1 through the move, below 0 = none. */
		float moving(float partial) {
			return move == 0 ? -1 : Math.min(1, (moveAge + partial) / LENGTH[move]);
		}

		boolean spinning() {
			return jump >= 0;
		}

		void takeOff() {
			jump = jumpO = SkatingPose.TAKE_OFF;
			spin = spinO = 0;
			unwind = -1;
		}
	}

	private static final Map<Integer, Rider> RIDERS = new HashMap<>();
	private static int clock;

	static Rider of(int entityId) {
		return RIDERS.get(entityId);
	}

	static Iterable<Rider> all() {
		return RIDERS.values();
	}

	/** Your own skates, null while you wear none. */
	static Rider own() {
		Minecraft mc = Minecraft.getInstance();
		Rider r = mc.player == null ? null : RIDERS.get(mc.player.getId());
		return r != null && r.on ? r : null;
	}

	static int clock() {
		return clock;
	}

	public static void onPacket(int entityId, String text) {
		String[] p = text.split(",");
		Rider r = RIDERS.get(entityId);
		switch (p[0]) {
			case "on" -> {
				if (p.length < 20) return;
				if (r == null) RIDERS.put(entityId, r = new Rider(entityId));
				try {
					r.params = Params.parse(p);
				} catch (NumberFormatException e) {
					RIDERS.remove(entityId);
					return;
				}
				r.on = true;
				r.heard = clock;
				SkateState.CLIENT.add(entityId);
			}
			case "spin" -> {
				Minecraft mc = Minecraft.getInstance();
				// your own already plays
				if (r != null && (mc.player == null || mc.player.getId() != entityId)) spinJump(r, mc.level == null ? null : mc.level.getEntity(entityId));
			}
			case "move" -> {
				int move = p.length < 3 ? -1 : MOVES.indexOf(p[1]);
				if (r == null || move < 1) return;
				r.move = move;
				r.moveAge = 0;
				r.broken = false;
				if (r == own()) try {
					SkateDrive.order(move, Double.parseDouble(p[2]));
				} catch (NumberFormatException ignored) {
					// the pose alone, then
				}
			}
			case "spent" -> {
				if (r == null) return;
				// the lance broke on them: what is left of the thrust plays out, the speed is gone
				r.broken = true;
				if (r.move == LANCE) r.moveAge = Math.max(r.moveAge, LENGTH[LANCE] - 4);
				if (r == own()) SkateDrive.order(STOP, 0);
			}
			case "pierce" -> {
				if (r == null || p.length < 2) return;
				// the lance stays out for the next one
				if (r.move == LANCE) r.moveAge = Math.min(r.moveAge, 8);
				if (r == own()) try {
					SkateDrive.slow(Double.parseDouble(p[1]));
				} catch (NumberFormatException ignored) {
					// full speed on, then
				}
			}
			case "say" -> SkateSounds.onPacket(entityId, p);
			case "slam" -> {
				if (r == null) return;
				r.dip = 1;
				if (r.move == DROP) r.moveAge = Math.max(r.moveAge, DROP_HANG + 1);
				Minecraft mc = Minecraft.getInstance();
				if (mc.level != null && mc.level.getEntity(entityId) instanceof AbstractClientPlayer e) burst(e, 30);
			}
			case "shatter" -> SkateForms.shatter(r);
			case "prop" -> SkateForms.add(entityId, p);
			case "wave" -> SkateWave.onPacket(entityId, p);
			default -> off(r);
		}
	}

	private static void off(Rider r) {
		if (r == null) return;
		r.on = false;
		SkateState.CLIENT.remove(r.id);
	}

	/** Your own jump at high speed (SkateDrive): plays at once, the server tells the others. */
	static void ownSpinJump(Rider r) {
		spinJump(r, Minecraft.getInstance().player);
		PacketDistributor.sendToServer(new RiftInputPacket(RiftInputPacket.SKATE_SPIN, 0, 1));
	}

	private static void spinJump(Rider r, net.minecraft.world.entity.Entity e) {
		r.takeOff();
		if (e == null) return;
		SkateSounds.play(e, AuraSounds.SKATE_SPIN.value(), 1, 1);
		for (int i = 0; i < 10; i++) spray(e, e.getRandom().nextFloat() * 360, 0.12, 0.12);
	}

	@SubscribeEvent
	public static void onClientTick(ClientTickEvent.Post event) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null) {
			RIDERS.clear();
			SkateState.CLIENT.clear();
			return;
		}
		if (mc.isPaused()) return;
		clock++;
		if (RIDERS.isEmpty()) return;
		List<Integer> gone = new ArrayList<>();
		for (Rider r : RIDERS.values()) {
			if (r.on && clock - r.heard > TIMEOUT) off(r);
			if (!(mc.level.getEntity(r.id) instanceof AbstractClientPlayer p) || p.isRemoved()) {
				r.placed = false;
				SkateTrail.age(r);
				if (!r.on && r.trail.isEmpty()) gone.add(r.id);
				continue;
			}
			tick(r, p, p == mc.player);
			SkateTrail.age(r);
			if (!r.on && r.weight <= 0 && r.weightO <= 0 && r.trail.isEmpty()) gone.add(r.id);
		}
		gone.forEach(RIDERS::remove);
	}

	private static float to(float value, float goal, float share) {
		return value + (goal - value) * share;
	}

	private static void tick(Rider r, AbstractClientPlayer p, boolean own) {
		r.weightO = r.weight;
		r.speedO = r.speed;
		r.barO = r.bar;
		r.downO = r.down;
		r.upO = r.up;
		r.turnO = r.turn;
		r.pushO = r.push;
		r.brakeO = r.brake;
		r.airO = r.air;
		r.tuckO = r.tuck;
		r.overO = r.over;
		r.phaseO = r.phase;
		r.stepO = r.step;
		r.rampO = r.ramp;
		r.dipO = r.dip;
		r.curveO = r.curve;
		r.headingO = r.heading;
		r.reachO = r.reach;
		r.wobbleO = r.wobble;
		r.waveO = r.wave;
		r.raiseO = r.raise;
		r.jumpO = r.jump;
		r.spinO = r.spin;
		r.groundO = r.ground;
		boolean show = r.on && !p.isPassenger() && !p.isFallFlying() && !p.isVisuallySwimming() && !p.isSleeping();
		r.weight = Mth.clamp(r.weight + (show ? 0.2f : -0.2f), 0, 1);

		double dx = p.getX() - r.x, dy = p.getY() - r.y, dz = p.getZ() - r.z, flat = Math.sqrt(dx * dx + dz * dz);
		boolean jumped = !r.placed || flat > 4 || Math.abs(dy) > 8;
		r.x = p.getX();
		r.y = p.getY();
		r.z = p.getZ();
		r.placed = true;
		if (jumped) {
			flat = dy = 0;
			SkateTrail.lift(r);
		}
		// skating over water counts as ground (SkateDrive holds them on it; for others: water right below, not falling)
		boolean ground = own ? p.onGround() || SkateDrive.onWater() : p.onGround() || Math.abs(dy) < 0.02 && SkateDrive.waterBelow(p);
		r.ground = ground;
		Params k = r.params;

		double before = r.speed;
		r.speed += (flat - r.speed) * (own ? 0.6 : 0.3);
		float bar = (float) Mth.clamp((r.speed - k.start) / Math.max(0.01, k.top - k.start), 0, 1);
		r.bar = to(r.bar, r.on ? bar : 0, 0.35f);
		r.over = to(r.over, r.on ? (float) Mth.clamp((r.speed / k.top - 1.01) / Math.max(0.05, Math.max(k.tuckMax, k.hopMax) - 1), 0, 1) : 0, 0.25f);

		if (ground && r.groundO && flat > 0.03) r.slope = to(r.slope, (float) Mth.clamp(dy / flat, -1.5, 1.5), 0.14f);
		else r.slope *= 0.9f;
		float fast = (float) Mth.clamp(r.speed / k.start, 0, 1);
		r.down = to(r.down, Mth.clamp(-r.slope / 0.5f, 0, 1) * fast, 0.2f);
		r.up = to(r.up, Mth.clamp(r.slope / 0.5f, 0, 1), 0.2f);

		float turned = 0;
		if (flat > 0.04) {
			float yaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90;
			if (r.headed) turned = Mth.clamp(Mth.wrapDegrees(yaw - r.heading), -40, 40);
			if (!r.headed) r.headingO = yaw;
			r.heading = yaw;
			r.headed = true;
		} else r.headed = false;
		// as on real ice: the body leans in as far as speed and curve ask for
		float lean = (float) (Math.atan(r.speed * turned * Mth.DEG_TO_RAD / 0.08) * Mth.RAD_TO_DEG) / 45f;
		r.turn = to(r.turn, Mth.clamp(lean, -1, 1), 0.22f);

		boolean braking = own ? SkateDrive.braking() : before - r.speed > 0.02;
		boolean pushing = own ? SkateDrive.pushing() : r.speed > 0.08 && r.speed > before - 0.004;
		r.brake = to(r.brake, braking && ground && r.speed > 0.05 ? 1 : 0, 0.3f);
		r.push = to(r.push, pushing && !braking ? 1 : 0, 0.15f);
		r.air = to(r.air, ground ? 0 : 1, 0.35f);
		boolean tucked = own ? SkateDrive.tucked() : p.isCrouching() && r.speed > k.start * TUCK_FROM;
		r.tuck = to(r.tuck, tucked && ground ? 1 : 0, 0.28f);

		SkateWave.Wave wave = r.on ? SkateWave.ridden(r.id) : null;
		boolean carried = wave != null && wave.age() >= com.toast.aurapoints.ability.Avalanche.BREAK_LOOSE - 6;
		r.wave = to(r.wave, carried ? 1 : 0, 0.2f);
		// a wall it rolls over is two blocks in one tick: the snow takes the edge off (single steps: SkateGround does)
		if (carried && !jumped && Math.abs(dy) > 1.2) r.raise = (float) Mth.clamp(r.raise - dy, -1.1, 3);
		r.raise = to(r.raise, carried ? SkateWave.LIFT : 0, 0.22f);
		if (carried) r.push = to(r.push, 0, 0.4f);

		// one whole stride (both legs) is 1.8 s in the model; quicker with speed, quicker still downhill, short and hard uphill
		float rate = (0.75f + 0.45f * r.bar + 0.95f * r.down + 0.55f * r.up) / 36f;
		if (ground) {
			float was = r.phase;
			r.phase += rate * (0.35f + 0.65f * r.push) * (1 - 0.85f * r.tuck);
			// each push: the blade bites
			if (r.on && r.push > 0.5f && r.speed > 0.1 && Math.floor(was * 2 + 0.5) != Math.floor(r.phase * 2 + 0.5)) bite(r, p, own);
		}

		// the ice makes a slope of Minecraft's steps: worked out from the blocks around, so nothing lags behind or jerks
		float even = r.on && r.headed ? (float) Mth.clamp(r.speed / (k.start * 0.5), 0, 1) : 0;
		if (even > 0 && ground) {
			float yaw = r.heading * Mth.DEG_TO_RAD;
			SkateGround.read(p.level(), r.x, r.y, r.z, -Mth.sin(yaw), Mth.cos(yaw));
			// back on the ground after a jump it comes in softly
			r.settled = Math.min(1, r.settled + 0.25f);
			r.step = SkateGround.mean * even * r.settled;
			r.ramp = SkateGround.ice * even * r.settled;
		} else {
			r.settled = Math.max(0, r.settled - 0.34f);
			r.step *= 0.7f;
			r.ramp *= 0.7f;
		}
		r.curve = to(r.curve, turned, 0.2f);
		r.reach = r.on && ground ? to(r.reach, (float) Mth.clamp(r.speed / k.start, 0, 1), 0.2f) : 0;
		r.dip = r.dip < 0.01f ? 0 : r.dip * 0.78f;
		// ice is flat: no head-bob from walking over it
		if (own && r.on) p.bob = p.oBob = 0;

		r.fall = ground ? r.fall : Math.max(0, r.fall - Math.min(0, dy));
		if (ground && !r.groundO) {
			if (r.on) {
				r.dip = Math.max(r.dip, (float) Mth.clamp(r.fall / 3, 0.12, 0.6));
				if (r.fall > 3 && !r.spinning()) r.wobble = r.wobbleO = 1;
				// a Drop In has its own landing, and in the snow of an avalanche no blade touches down
				if (r.move != DROP && r.wave < 0.3f) SkateSounds.play(p, AuraSounds.SKATE_LAND.value(), (float) Mth.clamp(0.45 + r.fall / 5, 0.45, 1), 0.96f + 0.08f * p.getRandom().nextFloat());
				for (int i = 0; i < 8; i++) spray(p, p.getRandom().nextFloat() * 360, 0.1, 0.06);
			}
			r.fall = 0;
		}
		r.wobble = Math.max(0, r.wobble - 0.055f);
		if (r.move == DROP && !ground && r.moveAge >= DROP_HANG) {
			// still falling: ice trails off the blades
			spray(p, p.getRandom().nextFloat() * 360, 0.03, 0.25);
		} else if (r.move != 0 && ++r.moveAge >= LENGTH[r.move]) r.move = r.moveAge = 0;
		jump(r, p, ground, dy);

		if (!r.on) SkateTrail.leave(r, p);
		else {
			if (ground && !p.isInvisible() && r.wave < 0.1f) SkateTrail.lay(r, p);
			else SkateTrail.leave(r, p);
			// hard turns and brakes throw ice off the edge, outwards
			float hard = Math.max(Math.abs(r.turn) - 0.25f, r.brake * 0.9f) * (float) Mth.clamp(r.speed / k.top, 0, 1);
			if (ground && hard > 0 && p.getRandom().nextFloat() < hard * 1.6f) {
				float side = r.brake > 0.5f ? r.heading : r.heading - Math.signum(r.turn) * 80;
				for (int i = 0; i < (r.brake > 0.5f ? 4 : 2); i++) spray(p, side + (p.getRandom().nextFloat() - 0.5f) * 50, 0.08 + 0.16 * hard, 0.08 + 0.1 * hard);
			}
		}
	}

	/** The spin jump's clock: in the approved timing, but a long fall stays tucked and spinning until the ground is near. */
	private static void jump(Rider r, AbstractClientPlayer p, boolean ground, double dy) {
		if (r.jump < 0) return;
		boolean near = dy < 0 && !p.level().noCollision(p, p.getBoundingBox().move(0, Math.min(-0.1, dy * 4), 0));
		float next = r.jump + 0.05f;
		if (ground && r.jump > SkatingPose.TAKE_OFF + 0.12f && r.jump < SkatingPose.TOUCH_DOWN) next = SkatingPose.TOUCH_DOWN;
		else if (!ground && next > SkatingPose.OPEN_UP && !near && r.unwind < 0) next = SkatingPose.OPEN_UP;
		else if (!ground && next > SkatingPose.TOUCH_DOWN) next = SkatingPose.TOUCH_DOWN;
		r.jump = next;
		if (r.unwind < 0 && (next > SkatingPose.OPEN_UP || ground && next >= SkatingPose.TOUCH_DOWN)) {
			// arms open: the rest of the last turn, slowing down
			r.unwind = 0;
			r.rest = (float) Math.ceil((r.spin + 90) / 360) * 360 - r.spin;
		}
		if (r.unwind < 0) r.spin += 66 * Math.min(1, 0.25f + (next - SkatingPose.TAKE_OFF) / 0.2f);
		else if (r.unwind < 4) r.spin += r.rest * (r.unwind < 2 ? 0.3f : r.unwind == 2 ? 0.24f : 0.16f);
		if (r.unwind >= 0) r.unwind++;
		if (r.jump >= SkatingPose.OVER) {
			r.jump = r.jumpO = -1;
			r.spin = r.spinO = 0;
		}
	}

	/** One push: a scrape and a little ice off the pushing blade. */
	private static void bite(Rider r, AbstractClientPlayer p, boolean own) {
		var random = p.getRandom();
		SkateSounds.play(p, AuraSounds.SKATE_STRIDE.value(), (own ? 0.55f : 0.8f) * (0.7f + 0.3f * r.bar), 0.95f + 0.12f * r.bar + 0.06f * random.nextFloat());
		float side = Math.floorMod((int) Math.floor(r.phase * 2 + 0.5), 2) == 0 ? -1 : 1;
		for (int i = 0; i < 3 + Math.round(3 * r.bar); i++) spray(p, r.heading + 180 + side * 40 + (random.nextFloat() - 0.5f) * 40, 0.05 + 0.08 * r.bar, 0.05);
	}

	/** Ice flying off all round the feet. */
	static void burst(net.minecraft.world.entity.Entity p, int n) {
		for (int i = 0; i < n; i++) spray(p, p.getRandom().nextFloat() * 360, 0.14, 0.12);
	}

	/** One bit of ice from the blade, flying towards {@code yaw}. */
	private static void spray(net.minecraft.world.entity.Entity p, float yaw, double out, double up) {
		var random = p.getRandom();
		if (random.nextFloat() > AuraClientConfig.effectKeep()) return;
		Vec3 dir = Vec3.directionFromRotation(0, yaw);
		double x = p.getX() + dir.x * 0.25, y = p.getY() + 0.08, z = p.getZ() + dir.z * 0.25;
		if (random.nextInt(3) == 0) p.level().addParticle(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.PACKED_ICE.defaultBlockState()), x, y, z, dir.x * out * 8, up * 8, dir.z * out * 8);
		else p.level().addParticle(ParticleTypes.SNOWFLAKE, x, y, z, dir.x * out, up * (0.5 + random.nextDouble()), dir.z * out);
	}

	/** Camera height: steps of the ground come in softly (mixin/CameraMixin). */
	public static float cameraStep(net.minecraft.world.entity.Entity e, float partial) {
		Rider r = RIDERS.isEmpty() ? null : RIDERS.get(e.getId());
		return r == null ? 0 : Mth.lerp(partial, r.stepO, r.step) + Mth.lerp(partial, r.raiseO, r.raise) - (AuraClientConfig.calm() ? 0 : 0.35f * Mth.lerp(partial, r.dipO, r.dip));
	}

	@SubscribeEvent
	public static void onFov(com.toast.aurapoints.shim.neoforge.client.event.ViewportEvent.ComputeFov event) {
		if (!event.usedConfiguredFov() || !AuraClientConfig.FOV_KICK.get() || AuraClientConfig.calm()) return;
		Minecraft mc = Minecraft.getInstance();
		Rider r = mc.player == null ? null : RIDERS.get(mc.player.getId());
		if (r == null) return;
		float bar = Mth.lerp((float) event.getPartialTick(), r.barO, r.bar);
		float down = Mth.lerp((float) event.getPartialTick(), r.downO, r.down), jump = r.jump < 0 ? 0 : Mth.sin(Mth.PI * Mth.clamp((r.jump - SkatingPose.TAKE_OFF) / 0.9f, 0, 1));
		// a wide view already has the rush: it opens up less, or it turns into a fisheye
		double room = Mth.clamp((140 - event.getFOV()) / 70, 0.15, 1);
		// a full tuck widens the view as much as ever, the fastest hops half as much again
		double rush = Math.min(1.5, Mth.lerp((float) event.getPartialTick(), r.overO, r.over) * Math.max(0.05, Math.max(r.params.tuckMax, r.params.hopMax) - 1) / Math.max(0.05, r.params.tuckMax - 1));
		double kick = (0.17 * bar + 0.07 * down * bar + 0.05 * jump + 0.05 * Mth.lerp((float) event.getPartialTick(), r.tuckO, r.tuck) + 0.14 * rush + 0.09 * Mth.lerp((float) event.getPartialTick(), r.waveO, r.wave)) * room;
		if (kick > 0.001) event.setFOV(event.getFOV() * (1 + kick));
	}
}
