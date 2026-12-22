package com.toast.aurapoints.client;

import com.toast.aurapoints.network.ClientAuraState;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.ClientTickEvent;
import com.toast.aurapoints.shim.neoforge.client.event.MovementInputUpdateEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * CLIENT ONLY. How your own player skates (ability/Skater's Glide). Vanilla walking is switched off meanwhile and the
 * velocity set by hand every tick, right before the player moves: you keep your speed, the look steers, W pushes, S brakes.
 * Collisions, gravity and jumping stay vanilla. It runs here and not on the server, so a high ping can't be felt.
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class SkateDrive {

	private SkateDrive() {
	}

	/** Gravity of the spin jump, and how fast it leaves the ground after the first tick: 0.88 s in the air, as in the animation. */
	private static final double SPIN_GRAVITY = 0.039, SPIN_LIFT = 0.30;

	private static double vx, vz;
	/** What vanilla left of the velocity after the last tick: anything else next tick is a push from outside. */
	private static Vec3 left;
	private static Vec3 from;
	private static boolean active, water, brake, push, tuck, jumping, grounded;
	private static double lift = Double.NaN;
	private static int sinceLanding;
	/** What a move asked for (ability/SkateMoves): ticks of a dead stop, a push upwards, a push forward. */
	private static int halt;
	private static double launch, thrust;
	private static boolean fling;
	/** The dive of a Drop In: how fast down (0 = none), and for how many ticks it has been going. */
	private static double dive;
	private static int dived;
	private static final int DIVE_HANG = 3;
	private static int clear;

	/** Keeps only this share of the speed (the lance went through someone). */
	static void slow(double keep) {
		if (!(keep >= 0 && keep < 1)) return;
		vx *= keep;
		vz *= keep;
	}

	static void order(int move, double force) {
		if (!Double.isFinite(force)) return;
		if (move == Skating.STOP) {
			halt = 10;
			thrust = 0;
		} else if (move == Skating.DROP) {
			dive = Mth.clamp(force, 0, 3);
			dived = 0;
			thrust = launch = 0;
		} else if (move == Skating.RAMP) launch = Mth.clamp(force, 0, 2);
		else if (move == Skating.SLASH || move == Skating.LANCE) thrust = Mth.clamp(force, 0, 1);
	}

	/** The avalanche comes to rest and throws you on ahead, at full speed. */
	static void fling() {
		fling = true;
	}

	static boolean onWater() {
		return water;
	}

	static boolean braking() {
		return brake;
	}

	/** Sneaking at speed: ducked low, faster, but a wide turner. */
	static boolean tucked() {
		return tuck;
	}

	static boolean pushing() {
		return push;
	}

	/** The height of the water's surface at the feet (or just below), NaN when there is none. */
	private static double surface(Entity p, double reach) {
		for (int i = 0; i < 3; i++) {
			BlockPos pos = BlockPos.containing(p.getX(), p.getY() + 0.6 - i, p.getZ());
			FluidState f = p.level().getFluidState(pos);
			if (!f.is(FluidTags.WATER)) continue;
			if (!p.level().getBlockState(pos).getCollisionShape(p.level(), pos).isEmpty() || p.level().getFluidState(pos.above()).is(FluidTags.WATER)) return Double.NaN;
			double top = pos.getY() + f.getHeight(p.level(), pos);
			return p.getY() - top <= reach ? top : Double.NaN;
		}
		return Double.NaN;
	}

	static boolean waterBelow(Entity p) {
		return !Double.isNaN(surface(p, 0.3));
	}

	private static void end() {
		active = water = brake = push = tuck = jumping = false;
		left = null;
		from = null;
		lift = Double.NaN;
		halt = clear = 0;
		launch = thrust = dive = 0;
		fling = false;
		SkateHop.reset();
	}

	@SubscribeEvent
	public static void onMovementInput(MovementInputUpdateEvent event) {
		Skating.Rider r = Skating.own();
		if (!(event.getEntity() instanceof LocalPlayer p) || r == null || p.isPassenger() || p.getAbilities().flying || p.isFallFlying()
				|| p.onClimbable() || p.isUnderWater() || p.isInLava() || p.isSpectator()) {
			end();
			return;
		}
		var in = event.getInput();
		var k = r.params;
		Vec3 now = p.getDeltaMovement();
		if (!active) {
			// on with the speed you have (vanilla keeps it as what friction left of it)
			double kept = p.onGround() ? 0.546 : 0.91, most = k.start() * 1.3;
			vx = Mth.clamp(now.x / kept, -most, most);
			vz = Mth.clamp(now.z / kept, -most, most);
			active = true;
			sinceLanding = 100;
			grounded = p.onGround();
		} else {
			// in the snow and just off it, nobody in the way slows you down
			boolean carried = SkateWave.ridden(r.id) != null || clear > 0;
			if (clear > 0) clear--;
			// a wall took speed away: go on with what is left of it
			if (p.horizontalCollision && from != null) {
				double mx = p.getX() - from.x, mz = p.getZ() - from.z;
				if (mx * mx + mz * mz < vx * vx + vz * vz) {
					vx = mx;
					vz = mz;
				}
			}
			// knockback and every other push from outside
			if (left != null && !carried) {
				double px = now.x - left.x, pz = now.z - left.z;
				// behind the lance, bumping into a crowd does not count; a real blow does
				double feel = r.move == Skating.LANCE && !r.broken ? 0.2 : 0.05;
				if (px * px + pz * pz > feel * feel) {
					vx = vx * 0.5 + px;
					vz = vz * 0.5 + pz;
				}
			}
		}
		from = p.position();

		double forward = Math.signum(in.forwardImpulse), side = Math.signum(in.leftImpulse);
		boolean held = ClientAuraState.isFrozen() || ClientAuraState.rooted;
		in.forwardImpulse = 0;
		in.leftImpulse = 0;
		p.setSprinting(false);

		// water carries you like ice: feet kept on its surface
		double top = surface(p, 0.6 + Math.max(0, -now.y));
		water = !Double.isNaN(top) && now.y <= 0.05 && !(jumping && now.y > 0) && p.getY() + Math.min(0, now.y) <= top + 0.02;
		if (water) p.setOnGround(true); // so a jump works; vanilla looks again after the move
		boolean ground = p.onGround();
		sinceLanding = ground ? grounded ? sinceLanding + 1 : 0 : sinceLanding;

		SkateWave.Wave wave = SkateWave.ridden(r.id);
		boolean leap = false;
		if (wave != null) {
			// jumping gets you off it, not up on it
			leap = in.jumping && ground && wave.age() > com.toast.aurapoints.ability.Avalanche.BREAK_LOOSE;
			in.jumping = false;
			forward = 1;
			side = 0;
		}
		if (wave == null && !held) {
			double gain = SkateHop.tick(p, in.jumping, ground, vx, now.y, vz, lift, SPIN_GRAVITY, k), was = Math.sqrt(vx * vx + vz * vz), most = k.top() * k.hopMax();
			if (gain > 0) {
				// pressed a moment early: the jump comes now
				in.jumping = true;
				if (was < most) {
					double then = Math.min(most, was + gain);
					vx *= then / was;
					vz *= then / was;
				}
			}
		} else SkateHop.reset();
		if (fling) {
			fling = false;
			clear = 20;
			float way = r.heading * Mth.DEG_TO_RAD;
			vx = -Mth.sin(way) * k.top();
			vz = Mth.cos(way) * k.top();
			launch = 0.42;
		}
		if (thrust > 0) {
			// straight on where they go; from a standstill where they look
			double was = Math.sqrt(vx * vx + vz * vz), then = Math.min(Math.max(was, k.top() * k.tuckMax()), was + thrust);
			float look = p.getYRot() * Mth.DEG_TO_RAD;
			double wx = was < 0.05 ? -Mth.sin(look) : vx / was, wz = was < 0.05 ? Mth.cos(look) : vz / was;
			vx = wx * then;
			vz = wz * then;
			thrust = 0;
		}
		double speed = Math.sqrt(vx * vx + vz * vz);
		// slows and speed effects count as they do for walking
		double pace = Mth.clamp(p.getAttributeValue(Attributes.MOVEMENT_SPEED) / 0.1, 0, 1.5);
		double top0 = Mth.lerp(r.down, k.top(), k.downhill()) * Mth.lerp(r.up, 1, k.uphill()) * pace;
		if (p.isUsingItem()) top0 *= 0.7;
		double rush = 1;
		tuck = !held && in.shiftKeyDown && forward >= 0 && speed > k.start() * Skating.TUCK_FROM;
		if (tuck) {
			// a quick burst first, then it keeps building for as long as you stay down
			rush = speed < top0 * k.tuck() ? 1.5 : 0.5;
			top0 *= Mth.lerp(r.up, Math.max(k.tuck(), k.tuckMax()), 1);
			// ducking alone carries you on, no key needed
			if (side == 0) forward = 1;
		}
		brake = push = false;
		if (wave != null && !held) {
			// it goes its own speed whatever the ground, and turns slowly after your look
			float yaw = speed > 0.001 ? (float) (Mth.atan2(vz, vx) * Mth.RAD_TO_DEG) - 90 : p.getYRot();
			if (speed < 0.05) yaw = p.getYRot();
			else yaw += (float) Mth.clamp(Mth.wrapDegrees(p.getYRot() - yaw), -wave.turn, wave.turn);
			speed += Mth.clamp(wave.speed - speed, -0.05, 0.07);
			vx = -Mth.sin(yaw * Mth.DEG_TO_RAD) * speed;
			vz = Mth.cos(yaw * Mth.DEG_TO_RAD) * speed;
			tuck = false;
			if (leap) {
				SkateWave.leap(wave);
				Skating.ownSpinJump(r);
				launch = 0.62;
				thrust = 0.2;
				clear = 30;
			}
		} else if (held) {
			vx *= 0.4;
			vz *= 0.4;
		} else {
			boolean steer = forward != 0 || side != 0;
			float yaw = speed > 0.001 ? (float) (Mth.atan2(vz, vx) * Mth.RAD_TO_DEG) - 90 : p.getYRot();
			if (forward < 0 && side == 0) brake = true;
			else if (steer) {
				float want = p.getYRot() - (float) (Mth.atan2(side, forward) * Mth.RAD_TO_DEG);
				float off = Mth.wrapDegrees(want - yaw);
				if (speed < 0.05) yaw = want;
				else if (Math.abs(off) > 130) brake = true; // turning right round: stop first
				else {
					double most = Mth.lerp(Mth.clamp(speed / k.top(), 0, 1), k.turnSlow(), k.turnFast()) * (ground ? 1 : 0.5) * (tuck ? k.tuckTurn() : 1);
					float turned = (float) Mth.clamp(off, -most, most);
					yaw += turned;
					if (!k.edges() && ground) speed *= 1 - 0.004 * Math.abs(turned);
				}
				push = !brake;
			}
			if (ground) {
				if (brake) speed = Math.max(0, speed - 0.04);
				else if (push && speed < top0) {
					double start = k.start() * pace;
					// away quickly, then the long build-up to full speed
					speed = speed < start ? Math.min(top0, speed + 0.035) : Math.min(top0, speed + (k.top() - k.start()) / k.build() * (1 + 1.5 * r.down) * rush);
				} else if (speed > top0) speed = Math.max(top0, speed - (pace < 0.7 ? 0.05 : 0.009 + 0.035 * r.up));
				else speed = r.down > 0.2f ? Math.min(top0, speed + 0.004 * r.down) : speed * 0.985 - 0.0004;
			}
			if (halt > 0) {
				halt--;
				speed *= 0.55;
				brake = true;
				push = false;
			}
			if (speed < 0.004) speed = 0;
			vx = -Mth.sin(yaw * Mth.DEG_TO_RAD) * speed;
			vz = Mth.cos(yaw * Mth.DEG_TO_RAD) * speed;
		}

		double dy = now.y;
		if (ground) {
			lift = Double.NaN;
			jumping = false;
		}
		if (water) dy = Math.min(0.35, top + 0.01 - p.getY());
		else if ((ground || grounded) && !jumping && !in.jumping && dy <= 0) {
			// over an edge no higher than a block: the skates stay on the ice
			Vec3 drop = Entity.collideBoundingBox(p, new Vec3(0, -1.15, 0), p.getBoundingBox(), p.level(), List.of());
			if (drop.y > -1.14) dy = drop.y - 0.01;
		} else if (!Double.isNaN(lift)) {
			dy = lift;
			lift -= SPIN_GRAVITY;
			if (lift < -0.45) lift = Double.NaN; // a long fall: vanilla takes over
		}
		if (launch > 0) {
			// the ramp: up and away, whatever the ground says
			if (!held) {
				dy = launch;
				jumping = true;
				water = false;
				lift = Double.NaN;
			}
			launch = 0;
		}
		if (dive > 0) {
			// a breath at the top, then straight down onto the blades; the speed ahead stays
			if (ground || water || held) dive = 0;
			else {
				dy = dived++ < DIVE_HANG ? 0.06 : -dive;
				jumping = true;
				lift = Double.NaN;
			}
		}
		double[] ride = SkateForms.along(p, vx, vz);
		if (ride != null) {
			vx = ride[0];
			vz = ride[1];
		}
		p.setDeltaMovement(vx, dy, vz);
		grounded = ground;
	}

	@SubscribeEvent
	public static void onClientTick(ClientTickEvent.Post event) {
		LocalPlayer p = Minecraft.getInstance().player;
		if (p == null) {
			end();
			return;
		}
		if (!active) return;
		Vec3 now = p.getDeltaMovement();
		// off the ground upwards: a jump. Fast enough and not right out of the last one, it is the spin jump
		if (!jumping && !p.onGround() && now.y > 0.2 && from != null && p.getY() - from.y > 0.25) {
			jumping = true;
			Skating.Rider r = Skating.own();
			if (r != null && r.bar >= r.params.spinAt() && sinceLanding >= 8) {
				lift = SPIN_LIFT;
				Skating.ownSpinJump(r);
			}
		}
		left = p.getDeltaMovement();
	}
}
