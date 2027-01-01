package com.toast.aurapoints.ability;

import com.toast.aurapoints.config.AuraConfig;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * The way of Gravity's Flyby: in from wherever you are, once round the moon, and out just the way you looked at the start. Only numbers: the client swings its
 * own player by it (client/GravityMove), the server asks it how long that takes. All points are the middle of the body.
 */
public final class GravitySwing {

	/** How far from the moon's middle, and by how much closer where the moon is behind you: that part is over quickly, the part where you see it takes longer. */
	private static final double ROUND = 3.16, LEAN = 0.3;
	/** You are in from far away after this much of the turn: nearly straight to the moon, so it stays ahead of you. */
	private static final double IN = Math.PI / 3;
	/** It starts at this share of its full speed and has all of it after so many ticks. */
	private static final double FIRST = 0.25, RAMP = 3;
	private static final int STEPS = 240;

	private final Vec3 moon, out, side;
	private final double from, turn, ahead;
	/** Blocks gone after each step. */
	private final double[] gone = new double[STEPS + 1];

	public GravitySwing(Vec3 moon, Vec3 start, Vec3 look) {
		this.moon = moon;
		Vec3 arm = start.subtract(moon);
		from = Math.max(1, arm.length());
		out = arm.lengthSqr() < 0.01 ? new Vec3(1, 0, 0) : arm.normalize();
		// the plane of the swing holds you, the moon and the way you look
		Vec3 s = look.subtract(out.scale(look.dot(out)));
		if (s.lengthSqr() < 0.02) s = out.cross(new Vec3(0, 1, 0));
		if (s.lengthSqr() < 0.02) s = new Vec3(1, 0, 0);
		side = s.normalize();
		ahead = Math.atan2(Math.max(0.05, look.dot(side)), look.dot(out));
		// where the way round goes just there
		turn = Math.PI * 1.5 + ahead;
		Vec3 last = spot(0);
		for (int i = 1; i <= STEPS; i++) {
			Vec3 next = spot(i / (double) STEPS);
			gone[i] = gone[i - 1] + next.distanceTo(last);
			last = next;
		}
	}

	/** After this share of the turn. */
	private Vec3 spot(double share) {
		double a = turn * share, round = ROUND * (1 - LEAN * Math.cos(a - ahead)), left = 1 - Math.min(1, a / IN);
		double r = Mth.lerp(left * left, round, from);
		return moon.add(out.scale(Math.cos(a) * r)).add(side.scale(Math.sin(a) * r));
	}

	/** Ticks at full speed that {@code t} ticks are worth. */
	private static double worth(double t) {
		return t < RAMP ? FIRST * t + (1 - FIRST) * t * t / (2 * RAMP) : t - (1 - FIRST) * RAMP / 2;
	}

	/** How long it takes: GRAVITY_FLYBY_TICKS, more from far away, so that no tick is longer than GRAVITY_FLYBY_TOP_SPEED. */
	public int ticks() {
		double top = Math.max(0.5, AuraConfig.GRAVITY_FLYBY_TOP_SPEED);
		return Mth.clamp(Mth.ceil(gone[STEPS] / top + (1 - FIRST) * RAMP / 2), Math.max(4, AuraConfig.GRAVITY_FLYBY_TICKS), 100);
	}

	/** The velocity that brings you from {@code middle} to where you are after {@code t} ticks; never more than the top speed, however far a wall has held you back. */
	public Vec3 step(Vec3 middle, int t, int ticks) {
		Vec3 v = at(t, ticks).subtract(middle);
		double top = Math.max(0.5, AuraConfig.GRAVITY_FLYBY_TOP_SPEED);
		return v.length() > top ? v.normalize().scale(top) : v;
	}

	/** Where you are {@code t} ticks into a swing of {@code ticks}. */
	public Vec3 at(double t, int ticks) {
		double want = gone[STEPS] * Mth.clamp(worth(Math.max(0, t)) / worth(ticks), 0, 1);
		int i = 1;
		while (i < STEPS && gone[i] < want) i++;
		double step = gone[i] - gone[i - 1];
		return spot((i - 1 + (step < 1.0e-9 ? 1 : Mth.clamp((want - gone[i - 1]) / step, 0, 1))) / STEPS);
	}
}
