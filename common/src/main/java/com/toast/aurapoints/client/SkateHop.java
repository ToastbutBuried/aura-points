package com.toast.aurapoints.client;

import com.toast.aurapoints.ability.AuraSounds;
import com.toast.aurapoints.config.AuraClientConfig;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;

/**
 * CLIENT ONLY. The timed hop of your own skates: jump again right as the blades touch the ground, looking where you fly, and you
 * come out faster; from higher up even more. One press per flight: holding or mashing the key gains nothing. While you are in
 * the air it works out when you will land, which client/SpeedHud shows.
 */
final class SkateHop {

	private SkateHop() {
	}

	/** Shorter flights (a step down) don't count; it looks this many ticks ahead. */
	private static final int LEAST = 4, FAR = 40;

	private static int air, presses, since;
	private static boolean held;
	/** Moves left until the press counts from (-1 = none), and the highest point of this flight. */
	private static int pressedAt = -1;
	private static double peak;

	/** For the bar: moves until you touch down (-1 = not flying, or too far off), now and a tick ago; whether the angle fits. */
	static int landIn = -1, landInO = -1;
	static boolean fits;
	/** Where the marks stood when you pressed too early (-1 = not), until {@code missUntil}; the last good hop; how many in a row. */
	static int missAt = -1;
	static long missUntil, hopAt;
	static boolean perfect;
	static int chain;

	static void reset() {
		air = presses = since = 0;
		pressedAt = landIn = landInO = missAt = -1;
		chain = 0;
		held = true;
	}

	/** Every tick before the move. Returns the speed gained (blocks a tick) when this is a well-timed hop, else 0. */
	static double tick(LocalPlayer p, boolean jump, boolean ground, double vx, double dy, double vz, double lift, double gravity, Skating.Params k) {
		boolean fresh = jump && !held;
		held = jump;
		double speed = Math.sqrt(vx * vx + vz * vz);
		landInO = landIn;
		if (k.hopGain() <= 0) {
			landIn = -1;
			return 0;
		}
		fits = speed >= k.start() * 0.8 && Math.abs(Mth.wrapDegrees(p.getYRot() - ((float) (Mth.atan2(vz, vx) * Mth.RAD_TO_DEG) - 90))) <= k.hopAngle();
		if (!ground) {
			if (air++ == 0) {
				presses = 0;
				pressedAt = -1;
				peak = p.getY();
			}
			peak = Math.max(peak, p.getY());
			int n = landing(p, vx, dy, vz, lift, gravity);
			landIn = speed >= k.start() * 0.8 && (air >= LEAST || n + air >= LEAST) ? n : -1;
			if (fresh && air > 1) {
				presses++;
				pressedAt = n < 0 ? FAR : n;
				if (n > k.hopWindow() || n < 0) miss(n);
			}
			since = 0;
			return 0;
		}
		landIn = -1;
		boolean landed = air > 0;
		if (landed) {
			since = 0;
			if (air < LEAST) presses = 9;
			air = 0;
		} else since++;
		// just before the ground, or just after touching it
		boolean before = landed && presses == 1 && pressedAt <= k.hopWindow(), after = !before && fresh && presses == 0 && since < k.hopWindow();
		if (since >= k.hopWindow()) {
			if (presses != 9) chain = 0;
			presses = 9;
		}
		if (!before && !after) return 0;
		presses = 9;
		if (!fits) {
			chain = 0;
			return 0;
		}
		perfect = before ? pressedAt <= 1 : since == 0;
		hopAt = System.currentTimeMillis();
		chain++;
		double high = Mth.clamp((peak - p.getY() - 1.3) / 5, 0, 1);
		SkateSounds.play(p, perfect ? AuraSounds.SKATE_HOP_PERFECT.value() : AuraSounds.SKATE_HOP.value(), 1, 1);
		Skating.burst(p, perfect ? 18 : 10);
		return k.hopGain() * (perfect ? k.hopPerfect() : 1) * Mth.lerp(high, 1, k.hopDrop());
	}

	private static void miss(int n) {
		missAt = n < 0 ? FAR : n;
		missUntil = System.currentTimeMillis() + 700;
	}

	/** How many moves until the feet touch something: the same fall SkateDrive and vanilla will do. */
	private static int landing(LocalPlayer p, double vx, double dy, double vz, double lift, double gravity) {
		AABB box = p.getBoundingBox();
		double y = 0, x = 0, z = 0;
		boolean lifted = !Double.isNaN(lift);
		double v = lifted ? lift : dy;
		BlockPos.MutableBlockPos feet = new BlockPos.MutableBlockPos();
		for (int n = 1; n <= FAR; n++) {
			if (vx != 0 || vz != 0) {
				// a wall in the way: straight down from there
				if (p.level().noCollision(p, box.move(x + vx, y + 0.6, z + vz))) {
					x += vx;
					z += vz;
				} else vx = vz = 0;
			}
			if (v < 0) {
				feet.set(Mth.floor(p.getX() + x), Mth.floor(p.getY() + y + v), Mth.floor(p.getZ() + z));
				if (!p.level().noCollision(p, box.move(x, y + v, z)) || p.level().getFluidState(feet).is(FluidTags.WATER)) return n;
			}
			y += v;
			if (lifted) {
				v -= gravity;
				if (v < -0.45) lifted = false;
			} else v = (v - 0.08) * 0.98;
		}
		return -1;
	}

	/** 0..1, how fresh the last good hop is. */
	static float flash(long now) {
		return AuraClientConfig.calm() ? (now - hopAt < 300 ? 0.6f : 0) : Math.max(0, 1 - (now - hopAt) / 450f);
	}
}
