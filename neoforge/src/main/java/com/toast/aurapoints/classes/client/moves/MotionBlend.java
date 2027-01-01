package com.toast.aurapoints.classes.client.moves;

import net.minecraft.util.Mth;

/**
 * CLIENT ONLY. One move that begins while another is still shown takes over without a jump ("dead blending"): what was seen last runs on
 * with its own speed, which dies away quickly, while the new move fades in over it. Done before the new move's strike, so no hit looks late.
 * One of these per picture (a hand, a body); ask it once a frame.
 */
public final class MotionBlend {
	/** Ticks a takeover lasts at most, and after how many the old speed is halved. */
	private static final float LENGTH = 2.5f, HALF = 0.6f;
	/** Not seen for so long: nothing to take over from. */
	private static final float GAP = 1.5f;

	private float[] shown, speed, old;
	private Object move;
	private float clock = Float.NEGATIVE_INFINITY, time, since, span;

	/** {@code time}: ticks into the move; {@code strike}: when it has to be all there (0 = no matter); {@code out} is changed. */
	public void apply(Object now, float time, float strike, float partial, float[] out) {
		float at = ClientMoves.clock() + partial, dt = at - clock;
		if (shown == null || shown.length != out.length || !(dt < GAP) || dt < -GAP) {
			shown = out.clone();
			speed = new float[out.length];
			old = new float[out.length];
			span = 0;
		} else {
			if (now != move || time < this.time - 0.5f) {
				for (int i = 0; i < out.length; i++) {
					// angles: the short way round (lengths are never that big)
					old[i] = shown[i] + 360 * Math.round((out[i] - shown[i]) / 360);
				}
				since = 0;
				span = strike > 0 ? Math.min(LENGTH, strike) : LENGTH;
			}
			dt = Math.max(0, dt);
			if (since < span) {
				since += dt;
				float w = Mth.clamp(since / span, 0, 1), slower = (float) Math.pow(0.5, dt / HALF);
				w = w * w * (3 - 2 * w);
				for (int i = 0; i < out.length; i++) {
					old[i] += speed[i] * dt;
					speed[i] *= slower;
					out[i] = Mth.lerp(w, old[i], out[i]);
				}
			} else if (dt > 1.0e-4f) for (int i = 0; i < out.length; i++) speed[i] = (out[i] - shown[i]) / dt;
			System.arraycopy(out, 0, shown, 0, out.length);
		}
		clock = Math.max(at, dt < 0 ? at : clock);
		move = now;
		this.time = time;
	}
}
