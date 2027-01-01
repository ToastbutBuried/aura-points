package com.toast.aurapoints.classes.client.moves;

/**
 * CLIENT ONLY. Keyframes of a hand, a shield or a leg in first person, played without a stop at every key (as client/Flow does for the
 * aura casts): the first stretch sets off at once, keys on the way are passed at speed, it only rests where it turns or is held, and it
 * never swings further than it was keyed.
 */
public final class HandCurve {
	private HandCurve() {
	}

	/** Rows of {when, values ...} at {@code t}, into {@code out} (as long as the values). */
	public static void at(float[][] rows, float t, float[] out) {
		int n = rows.length;
		for (int k = 0; k < out.length; k++) {
			int c = k + 1;
			if (t <= rows[0][0]) out[k] = rows[0][c];
			else if (t >= rows[n - 1][0]) out[k] = rows[n - 1][c];
			else {
				int i = 0;
				while (i < n - 2 && t >= rows[i + 1][0]) i++;
				float h = rows[i + 1][0] - rows[i][0], d = (rows[i + 1][c] - rows[i][c]) / h;
				out[k] = hermite((t - rows[i][0]) / h, h, rows[i][c], rows[i + 1][c], i == 0 ? 2 * d : speed(rows, i, c), speed(rows, i + 1, c));
			}
		}
	}

	private static float hermite(float u, float h, float a, float b, float m0, float m1) {
		float u2 = u * u, u3 = u2 * u;
		return a * (2 * u3 - 3 * u2 + 1) + m0 * h * (u3 - 2 * u2 + u) + b * (3 * u2 - 2 * u3) + m1 * h * (u3 - u2);
	}

	/** The speed through key i: none at the ends, at a turn or beside a hold, else between the slopes on both sides (Fritsch-Butland). */
	private static float speed(float[][] rows, int i, int c) {
		if (i == 0 || i == rows.length - 1) return 0;
		float h0 = rows[i][0] - rows[i - 1][0], h1 = rows[i + 1][0] - rows[i][0], d0 = (rows[i][c] - rows[i - 1][c]) / h0, d1 = (rows[i + 1][c] - rows[i][c]) / h1;
		if (d0 * d1 <= 0) return 0;
		float w0 = 2 * h1 + h0, w1 = h1 + 2 * h0;
		return (w0 + w1) / (w0 / d0 + w1 / d1);
	}
}
