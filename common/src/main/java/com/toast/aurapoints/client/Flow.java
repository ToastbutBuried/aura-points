package com.toast.aurapoints.client;

import net.minecraft.util.Mth;

/**
 * CLIENT ONLY. Keyframe playback that flows (5.90.0): the old playback slowed to a stop at every key, which read as
 * robotic. Here a channel only comes to rest where it turns round or is really held; keys it passes through are passed at
 * speed (monotone cubic, so nothing ever swings further than it was keyed - no arm through a body that way).
 * A "hit" key is the opposite of a soft landing: reached at full speed, then stopped dead (a fist on the ground, a catch).
 */
final class Flow {

	private Flow() {
	}

	/** One channel {@code v} over the key times {@code ts}, at {@code t}. {@code hit} may be null. */
	static float at(float t, float[] ts, float[] v, boolean[] hit) {
		int n = ts.length;
		if (t <= ts[0]) return v[0];
		if (t >= ts[n - 1]) return v[n - 1];
		int i = 0;
		while (i < n - 2 && t >= ts[i + 1]) i++;
		float h = Math.max(0.01f, ts[i + 1] - ts[i]), u = (t - ts[i]) / h, d = (v[i + 1] - v[i]) / h;
		float m0 = hit != null && hit[i] ? 0f : tangent(i, ts, v);
		float m1 = hit != null && hit[i + 1] ? 2.4f * d : tangent(i + 1, ts, v);
		float u2 = u * u, u3 = u2 * u;
		return v[i] * (2 * u3 - 3 * u2 + 1) + m0 * h * (u3 - 2 * u2 + u) + v[i + 1] * (-2 * u3 + 3 * u2) + m1 * h * (u3 - u2);
	}

	/** The speed through key i: none at the ends, at a turn or beside a hold, else between the slopes on both sides (Fritsch-Carlson). */
	private static float tangent(int i, float[] ts, float[] v) {
		if (i == 0 || i == ts.length - 1) return 0f;
		float h0 = Math.max(0.01f, ts[i] - ts[i - 1]), h1 = Math.max(0.01f, ts[i + 1] - ts[i]);
		float d0 = (v[i] - v[i - 1]) / h0, d1 = (v[i + 1] - v[i]) / h1;
		if (d0 * d1 <= 0) return 0f;
		float w0 = 2 * h1 + h0, w1 = h1 + 2 * h0;
		return (w0 + w1) / (w0 / d0 + w1 / d1);
	}

	/** {@code t} moved by {@code by} ticks, fading to nothing at both ends so a track still starts and ends on time. */
	static float shifted(float t, float by, float end) {
		if (by == 0) return t;
		return t + by * Mth.clamp(Math.min(t, end - t) / 8f, 0f, 1f);
	}

	/** The small life of a body that never holds perfectly still, about -1..1; nothing at both ends of the track. */
	static float drift(float t, float seed, float end) {
		float w = Mth.clamp(Math.min(t, end - t) / 14f, 0f, 1f);
		return w * (0.62f * Mth.sin(t * 0.112f + seed) + 0.38f * Mth.sin(t * 0.187f + seed * 2.3f));
	}
}
