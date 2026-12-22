package com.toast.aurapoints.client;

import java.util.Arrays;

/**
 * CLIENT ONLY. A small grid of hard pixels that {@link CardArt} paints on (5.92.0): no smoothing anywhere, and at the end every
 * pixel becomes one of a few colors ({@link #reduce}). Places are given in units (GUI pixels on a card), one pixel is
 * {@link #cell} units. On purpose without a single Minecraft class: the same code renders to a picture outside the game.
 */
final class PixelCanvas {

	private static final int[] BAYER = {0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5};

	/** Size in pixels, and the unit place of the top left corner. */
	final int w, h;
	final float ox, oy, cell;
	/** 0xAARRGGBB, row by row. */
	final int[] pixels;
	/** Everything drawn is this see-through. */
	float alpha = 1;
	int cx0, cy0, cx1, cy1;

	PixelCanvas(float x, float y, float width, float height, float cell) {
		this.cell = cell;
		ox = x;
		oy = y;
		w = Math.max(1, Math.round(width / cell));
		h = Math.max(1, Math.round(height / cell));
		pixels = new int[w * h];
		free();
	}

	void clear() {
		Arrays.fill(pixels, 0);
		alpha = 1;
		free();
	}

	/** Nothing is drawn outside this frame. */
	void clip(float x, float y, float width, float height) {
		cx0 = Math.max(0, col(x));
		cy0 = Math.max(0, row(y));
		cx1 = Math.min(w, col(x + width));
		cy1 = Math.min(h, row(y + height));
	}

	void free() {
		cx0 = cy0 = 0;
		cx1 = w;
		cy1 = h;
	}

	int col(float x) {
		return Math.round((x - ox) / cell);
	}

	int row(float y) {
		return Math.round((y - oy) / cell);
	}

	/** One pixel, by column and row. */
	void set(int x, int y, int c) {
		if (x < cx0 || x >= cx1 || y < cy0 || y >= cy1) return;
		int a = c >>> 24;
		if (alpha < 1) a = Math.round(a * Math.max(0, alpha));
		if (a == 0) return;
		int i = y * w + x, d = pixels[i], b = d >>> 24;
		if (a == 255 || b == 0) {
			pixels[i] = a << 24 | c & 0xFFFFFF;
			return;
		}
		int over = a * 255, under = b * (255 - a), sum = over + under, r = 0;
		for (int s = 16; s >= 0; s -= 8) {
			int o = c >> s & 255, u = d >> s & 255;
			r = r << 8 | (o * over + u * under) / sum;
		}
		pixels[i] = sum / 255 << 24 | r;
	}

	/** A block of whole pixels. */
	void block(int x, int y, int width, int height, int c) {
		int x1 = Math.min(cx1, x + width), y1 = Math.min(cy1, y + height);
		for (int j = Math.max(cy0, y); j < y1; j++) for (int i = Math.max(cx0, x); i < x1; i++) set(i, j, c);
	}

	void rect(float x, float y, float width, float height, int c) {
		int x0 = col(x), y0 = row(y);
		block(x0, y0, Math.max(1, col(x + width) - x0), Math.max(1, row(y + height) - y0), c);
	}

	void grad(float x, float y, float width, float height, int top, int bottom) {
		int x0 = col(x), x1 = col(x + width), y0 = row(y), y1 = row(y + height);
		for (int j = Math.max(cy0, y0); j < Math.min(cy1, y1); j++) {
			int c = blend(top, bottom, (j - y0 + 0.5f) / (y1 - y0));
			for (int i = Math.max(cx0, x0); i < Math.min(cx1, x1); i++) set(i, j, c);
		}
	}

	/** One row of pixels between two places. */
	void span(int y, float from, float to, int c) {
		if (y < cy0 || y >= cy1) return;
		int a = Math.max(cx0, col(from)), b = Math.min(cx1, col(to));
		for (int i = a; i < b; i++) set(i, y, c);
	}

	void tri(float ax, float ay, int ac, float bx, float by, int bc, float cx, float cy, int cc) {
		if ((ac | bc | cc) >>> 24 == 0) return;
		ax = (ax - ox) / cell;
		bx = (bx - ox) / cell;
		cx = (cx - ox) / cell;
		ay = (ay - oy) / cell;
		by = (by - oy) / cell;
		cy = (cy - oy) / cell;
		float area = (bx - ax) * (cy - ay) - (by - ay) * (cx - ax);
		if (Math.abs(area) < 1e-5f) return;
		if (area < 0) {
			float s = bx;
			bx = cx;
			cx = s;
			s = by;
			by = cy;
			cy = s;
			int k = bc;
			bc = cc;
			cc = k;
			area = -area;
		}
		int x0 = Math.max(cx0, (int) Math.floor(Math.min(ax, Math.min(bx, cx)))), x1 = Math.min(cx1, (int) Math.ceil(Math.max(ax, Math.max(bx, cx))));
		int y0 = Math.max(cy0, (int) Math.floor(Math.min(ay, Math.min(by, cy)))), y1 = Math.min(cy1, (int) Math.ceil(Math.max(ay, Math.max(by, cy))));
		boolean flat = ac == bc && bc == cc;
		// a pixel on a shared edge belongs to one of the two sides only
		boolean ea = owns(cx - bx, cy - by), eb = owns(ax - cx, ay - cy), ec = owns(bx - ax, by - ay);
		for (int j = y0; j < y1; j++) for (int i = x0; i < x1; i++) {
			float px = i + 0.5f, py = j + 0.5f;
			float u = (cx - bx) * (py - by) - (cy - by) * (px - bx), v = (ax - cx) * (py - cy) - (ay - cy) * (px - cx), t = (bx - ax) * (py - ay) - (by - ay) * (px - ax);
			if (u < 0 || v < 0 || t < 0 || u == 0 && !ea || v == 0 && !eb || t == 0 && !ec) continue;
			if (flat) set(i, j, ac);
			else {
				u /= area;
				v /= area;
				set(i, j, blend(blend(ac, bc, u + v <= 0 ? 0 : v / (u + v)), cc, 1 - u - v));
			}
		}
	}

	private static boolean owns(float dx, float dy) {
		return dy < 0 || dy == 0 && dx > 0;
	}

	void quad(float ax, float ay, int ac, float bx, float by, int bc, float cx, float cy, int cc, float dx, float dy, int dc) {
		tri(ax, ay, ac, bx, by, bc, cx, cy, cc);
		tri(ax, ay, ac, cx, cy, cc, dx, dy, dc);
	}

	/** A round thing in steps: {@code in} in the middle, {@code out} at the rim. */
	void disc(float cx, float cy, float r, int in, int out) {
		oval(cx, cy, r, r, in, out);
	}

	void oval(float cx, float cy, float rx, float ry, int in, int out) {
		// the middle sits on a pixel or between two: both sides come out the same
		float mx = Math.round((cx - ox) / cell * 2) / 2f, my = Math.round((cy - oy) / cell * 2) / 2f, a = Math.max(0.5f, rx / cell), b = Math.max(0.5f, ry / cell);
		for (int j = Math.max(cy0, (int) (my - b - 1)); j < Math.min(cy1, my + b + 1); j++) for (int i = Math.max(cx0, (int) (mx - a - 1)); i < Math.min(cx1, mx + a + 1); i++) {
			float dx = (i + 0.5f - mx) / a, dy = (j + 0.5f - my) / b, d = dx * dx + dy * dy;
			if (d <= 1) set(i, j, in == out ? in : blend(in, out, (float) Math.sqrt(d)));
		}
	}

	void ring(float cx, float cy, float r, float width, int c) {
		float mx = Math.round((cx - ox) / cell * 2) / 2f, my = Math.round((cy - oy) / cell * 2) / 2f, half = Math.max(1, width / cell) / 2, in = Math.max(0, r / cell - half), out = r / cell + half;
		for (int j = Math.max(cy0, (int) (my - out - 1)); j < Math.min(cy1, my + out + 1); j++) for (int i = Math.max(cx0, (int) (mx - out - 1)); i < Math.min(cx1, mx + out + 1); i++) {
			float dx = i + 0.5f - mx, dy = j + 0.5f - my, d = dx * dx + dy * dy;
			if (d >= in * in && d < out * out) set(i, j, c);
		}
	}

	void line(float ax, float ay, float bx, float by, float width, int ca, int cb) {
		line(ax, ay, bx, by, width, width, ca, cb);
	}

	/** A stepped line of whole pixels; it may get thinner and change its color on the way. */
	void line(float ax, float ay, float bx, float by, float wa, float wb, int ca, int cb) {
		ax = (ax - ox) / cell;
		ay = (ay - oy) / cell;
		bx = (bx - ox) / cell;
		by = (by - oy) / cell;
		int n = Math.max(1, Math.round(Math.max(Math.abs(bx - ax), Math.abs(by - ay))));
		if (n > 4000) return;
		boolean steep = Math.abs(by - ay) > Math.abs(bx - ax);
		for (int k = 0; k < n; k++) {
			float u = (k + 0.5f) / n, x = ax + (bx - ax) * u, y = ay + (by - ay) * u;
			int wide = Math.max(1, Math.round((wa + (wb - wa) * u) / cell)), c = blend(ca, cb, u);
			// slanted lines would look thinner than straight ones
			if (steep) for (int i = 0; i < wide; i++) set((int) Math.floor(x - wide / 2f + 0.5f) + i, (int) Math.floor(y), c);
			else for (int i = 0; i < wide; i++) set((int) Math.floor(x), (int) Math.floor(y - wide / 2f + 0.5f) + i, c);
		}
	}

	/** A sparkle: a plus of pixels, {@code r} units long arms that go out. */
	void star(float x, float y, float r, int c) {
		int cx = (int) Math.floor((x - ox) / cell), cy = (int) Math.floor((y - oy) / cell), arm = Math.round(r / cell * 0.8f);
		set(cx, cy, c);
		for (int k = 1; k <= arm; k++) {
			int f = Math.round((c >>> 24) * (1 - k / (arm + 1f))) << 24 | c & 0xFFFFFF;
			set(cx + k, cy, f);
			set(cx - k, cy, f);
			set(cx, cy + k, f);
			set(cx, cy - k, f);
		}
	}

	/**
	 * A little hand-set picture with its middle at x, y. Each letter in {@code rows} is a color: a = colors[0], b = colors[1] ...,
	 * anything else stays empty. {@code big} = pixels per pixel.
	 */
	void sprite(float x, float y, String[] rows, int big, boolean flip, float a, int... colors) {
		int wide = rows[0].length(), x0 = Math.round((x - ox) / cell - wide * big / 2f), y0 = Math.round((y - oy) / cell - rows.length * big / 2f);
		for (int j = 0; j < rows.length; j++) for (int i = 0; i < wide; i++) {
			int k = rows[j].charAt(flip ? wide - 1 - i : i) - 'a';
			if (k >= 0 && k < colors.length) block(x0 + i * big, y0 + j * big, big, big, Math.round(255 * Math.max(0, Math.min(1, a))) << 24 | colors[k] & 0xFFFFFF);
		}
	}

	/** Leaves only the colors of this palette inside the frame; {@code dither} (0..255) mixes two of them in a pattern where they meet. */
	void reduce(int[] palette, int dither) {
		int n = palette.length;
		int[] r = new int[n], g = new int[n], b = new int[n];
		for (int i = 0; i < n; i++) {
			r[i] = palette[i] >> 16 & 255;
			g[i] = palette[i] >> 8 & 255;
			b[i] = palette[i] & 255;
		}
		int last = -1, lastOut = 0, lastD = 99;
		for (int y = cy0; y < cy1; y++) for (int x = cx0; x < cx1; x++) {
			int i = y * w + x, c = pixels[i], d = BAYER[(y & 3) * 4 + (x & 3)];
			if (c >>> 24 == 0) continue;
			if (c == last && d == lastD) {
				pixels[i] = lastOut;
				continue;
			}
			int off = (d * 2 - 15) * dither / 32, cr = (c >> 16 & 255) + off, cg = (c >> 8 & 255) + off, cb = (c & 255) + off, best = Integer.MAX_VALUE, at = 0;
			for (int k = 0; k < n; k++) {
				int dr = cr - r[k], dg = cg - g[k], db = cb - b[k], far = 3 * dr * dr + 5 * dg * dg + 2 * db * db;
				if (far < best) {
					best = far;
					at = k;
				}
			}
			last = c;
			lastD = d;
			pixels[i] = lastOut = c & 0xFF000000 | palette[at] & 0xFFFFFF;
		}
	}

	/** The pattern's threshold at a pixel, 0..1: things that appear or go pixel by pixel. */
	static float pattern(int x, int y) {
		return (BAYER[(y & 3) * 4 + (x & 3)] + 0.5f) / 16;
	}

	static int blend(int a, int b, float t) {
		t = t < 0 ? 0 : t > 1 ? 1 : t;
		int out = 0;
		for (int s = 24; s >= 0; s -= 8) {
			int u = a >>> s & 255, v = b >>> s & 255;
			out |= Math.round(u + (v - u) * t) << s;
		}
		return out;
	}
}
