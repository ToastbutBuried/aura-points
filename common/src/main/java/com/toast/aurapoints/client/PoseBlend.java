package com.toast.aurapoints.client;

import net.minecraft.util.Mth;

/**
 * CLIENT ONLY. Dead blending, for a cast that cuts into another one: the old move is not frozen and not played on, its last
 * shown pose just coasts along with the speed it had, slowing down quickly, while the new move takes over. Nothing jumps, and the
 * new move is exactly itself from the end of the blend on. Pure functions of the time since the switch, so every pass of a frame
 * (first person, third person, ArmPose) gets the same answer.
 */
final class PoseBlend {

	private PoseBlend() {
	}

	/** Ticks a blend takes, at most (0.15 s). */
	static final float TICKS = 3f;
	/** ... when the new move starts about where the old pose is anyway, and how near that is (radians, per channel). */
	static final float SHORT = 1f, NEAR = 0.35f;
	/** How far ahead (ticks) the old pose is asked for its speed. */
	static final float AHEAD = 0.05f;
	/** The speed halves every tick; a very fast arm is slowed sooner, so it coasts this far (radians) at most. */
	private static final float DECAY = 0.693f, COAST = 0.5f;

	/** No two keyed poses are further apart than this (radians). */
	private static final float FAR = 4.2f;

	private static final float TURN = (float) (Math.PI * 2);

	/** How long to blend into a move that starts {@code near} the old pose or not, and first strikes at tick {@code strike}. */
	static float length(boolean near, float strike) {
		return Math.min(near ? SHORT : TICKS, strike);
	}

	/**
	 * The pose {@code t} ticks into a blend of {@code length}: {@code last} = the old move's last shown pose, {@code ahead} = where it
	 * would have been AHEAD ticks later, {@code to} = the new move now. Only the first {@code coasting} channels keep their speed.
	 * {@code turns} = whole turns to take off the way from old to new (see {@link #turns}), or null.
	 */
	static float[] mix(float[] last, float[] ahead, float[] to, float t, float length, int coasting, float[] turns) {
		float a = Mth.clamp(t / length, 0f, 1f);
		a = a * a * (3 - 2 * a);
		float[] v = new float[last.length];
		float speed = 0;
		for (int i = 0; i < coasting; i++) {
			v[i] = wrap(ahead[i] - last[i]) / AHEAD;
			speed += v[i] * v[i];
		}
		float k = Math.max(DECAY, Mth.sqrt(speed) / COAST), run = (1 - (float) Math.exp(-k * t)) / k;
		float[] out = new float[last.length];
		for (int i = 0; i < out.length; i++) {
			float target = to[i] - (turns == null ? 0 : turns[i] * TURN);
			out[i] = Mth.lerp(a, last[i] + v[i] * run, target);
		}
		return out;
	}

	/**
	 * Whole turns between two poses, so a spun arm comes back the short way. Settled once per blend: it must not change its mind
	 * halfway. Up to FAR it goes the way it is keyed: an arm straight up comes down in front, not backwards behind the head.
	 */
	static float[] turns(float[] last, float[] to) {
		float[] n = new float[last.length];
		for (int i = 0; i < n.length; i++) n[i] = Math.abs(to[i] - last[i]) < FAR ? 0 : Math.round((to[i] - last[i]) / TURN);
		return n;
	}

	static boolean near(float[] a, float[] b) {
		for (int i = 0; i < a.length; i++) if (Math.abs(wrap(a[i] - b[i])) > NEAR) return false;
		return true;
	}

	static float wrap(float a) {
		return a - TURN * Math.round(a / TURN);
	}
}
