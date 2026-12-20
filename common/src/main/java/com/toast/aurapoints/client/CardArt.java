package com.toast.aurapoints.client;

/**
 * CLIENT ONLY. The moving pictures of the aura cards: one living scene per aura, the card's back, its border, and the light
 * of the roll. Everything is a function of the time, so nothing is kept between frames and any card can be drawn at any size.
 * On purpose without a single Minecraft class: the same code renders to a picture outside the game.
 */
final class CardArt {

	private CardArt() {
	}

	/** Where the triangles go; a color per corner, 0xAARRGGBB. */
	interface Canvas {
		void tri(float ax, float ay, int ac, float bx, float by, int bc, float cx, float cy, int cc);
	}

	/** The pictures. The last three belong to branches that look nothing like their aura. */
	enum Scene { SHADOW, WATER, FIRE, WIND, FROST, VERDANT, THUNDER, RESONANCE, EARTH, LIGHT, BLOOD, MAGE, CLOCK, BONES, ELEMENTS }

	/** The scene for an aura id and a branch id ("" = none). */
	static Scene scene(String aura, String branch) {
		switch (branch) {
			case "chronomancer": return Scene.CLOCK;
			case "summoner": return Scene.BONES;
			case "elementalist": return Scene.ELEMENTS;
			case "healer": return Scene.LIGHT;
			case "warden": return Scene.RESONANCE;
			case "black_mage": return Scene.SHADOW;
			case "blood_mage": return Scene.BLOOD;
			default:
		}
		for (Scene s : Scene.values()) if (s.name().equalsIgnoreCase(aura)) return s;
		return Scene.MAGE;
	}

	// ---------------------------------------------------------------
	// Small maths
	// ---------------------------------------------------------------

	private static final float TAU = (float) (Math.PI * 2);

	static float sin(float a) {
		return (float) Math.sin(a);
	}

	static float cos(float a) {
		return (float) Math.cos(a);
	}

	/** A fixed "random" number 0..1 for a thing's number. */
	static float rnd(int i, int salt) {
		double v = Math.sin(i * 127.1 + salt * 311.7 + 17.3) * 43758.5453;
		return (float) (v - Math.floor(v));
	}

	static float frac(float v) {
		return v - (float) Math.floor(v);
	}

	static float clamp(float v) {
		return v < 0 ? 0 : v > 1 ? 1 : v;
	}

	static float smooth(float v) {
		v = clamp(v);
		return v * v * (3 - 2 * v);
	}

	static int mix(int a, int b, float t) {
		t = clamp(t);
		int r = Math.round(((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
		int g = Math.round(((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
		int l = Math.round((a & 255) * (1 - t) + (b & 255) * t);
		return r << 16 | g << 8 | l;
	}

	static int argb(float alpha, int rgb) {
		return Math.round(clamp(alpha) * 255) << 24 | rgb & 0xFFFFFF;
	}

	/** A color of the rainbow, h 0..1. */
	static int hue(float h, float light) {
		float r = clamp(Math.abs(frac(h) * 6 - 3) - 1), g = clamp(2 - Math.abs(frac(h) * 6 - 2)), b = clamp(2 - Math.abs(frac(h) * 6 - 4));
		return mix(Math.round(r * 255) << 16 | Math.round(g * 255) << 8 | Math.round(b * 255), 0xFFFFFF, light);
	}

	/** The color's hottest light: warm colors glow towards gold, the others towards white. */
	private static int hot(int rgb) {
		int r = rgb >> 16 & 255, b = rgb & 255;
		return mix(rgb, r > b + 70 ? 0xFFE27A : 0xFFFFFF, 0.65f);
	}

	private static int dark(int rgb, float t) {
		return mix(rgb, 0x05040C, t);
	}

	// ---------------------------------------------------------------
	// The pen: shapes cut off at a frame
	// ---------------------------------------------------------------

	static final class Pen {
		private final Canvas canvas;
		private float x0 = -1e6f, y0 = -1e6f, x1 = 1e6f, y1 = 1e6f;
		/** Everything drawn is this see-through. */
		float alpha = 1;
		private float[] px = new float[16], py = new float[16], qx = new float[16], qy = new float[16];
		private int[] pc = new int[16], qc = new int[16];

		Pen(Canvas canvas) {
			this.canvas = canvas;
		}

		void clip(float x, float y, float w, float h) {
			x0 = x;
			y0 = y;
			x1 = x + w;
			y1 = y + h;
		}

		void free() {
			x0 = y0 = -1e6f;
			x1 = y1 = 1e6f;
		}

		private int fade(int c) {
			return alpha >= 1 ? c : Math.round((c >>> 24) * clamp(alpha)) << 24 | c & 0xFFFFFF;
		}

		void tri(float ax, float ay, int ac, float bx, float by, int bc, float cx, float cy, int cc) {
			if ((ac | bc | cc) >>> 24 == 0) return;
			ac = fade(ac);
			bc = fade(bc);
			cc = fade(cc);
			float lx = Math.min(ax, Math.min(bx, cx)), hx = Math.max(ax, Math.max(bx, cx)), ly = Math.min(ay, Math.min(by, cy)), hy = Math.max(ay, Math.max(by, cy));
			if (hx <= x0 || lx >= x1 || hy <= y0 || ly >= y1) return;
			if (lx >= x0 && hx <= x1 && ly >= y0 && hy <= y1) {
				canvas.tri(ax, ay, ac, bx, by, bc, cx, cy, cc);
				return;
			}
			px[0] = ax;
			py[0] = ay;
			pc[0] = ac;
			px[1] = bx;
			py[1] = by;
			pc[1] = bc;
			px[2] = cx;
			py[2] = cy;
			pc[2] = cc;
			int n = 3;
			for (int edge = 0; edge < 4 && n > 0; edge++) n = cut(n, edge);
			for (int i = 1; i + 1 < n; i++) canvas.tri(px[0], py[0], pc[0], px[i], py[i], pc[i], px[i + 1], py[i + 1], pc[i + 1]);
		}

		private float inside(int edge, float x, float y) {
			return edge == 0 ? x - x0 : edge == 1 ? x1 - x : edge == 2 ? y - y0 : y1 - y;
		}

		/** Cuts the shape in p along one side of the frame. */
		private int cut(int n, int edge) {
			int m = 0;
			for (int i = 0; i < n; i++) {
				int j = (i + 1) % n;
				float a = inside(edge, px[i], py[i]), b = inside(edge, px[j], py[j]);
				if (a >= 0) {
					qx[m] = px[i];
					qy[m] = py[i];
					qc[m++] = pc[i];
				}
				if (a >= 0 != b >= 0) {
					float t = a / (a - b);
					qx[m] = px[i] + (px[j] - px[i]) * t;
					qy[m] = py[i] + (py[j] - py[i]) * t;
					int ai = pc[i] >>> 24, aj = pc[j] >>> 24;
					qc[m++] = Math.round(ai + (aj - ai) * t) << 24 | mix(pc[i], pc[j], t);
				}
			}
			float[] sx = px, sy = py;
			int[] sc = pc;
			px = qx;
			py = qy;
			pc = qc;
			qx = sx;
			qy = sy;
			qc = sc;
			return m;
		}

		void quad(float ax, float ay, int ac, float bx, float by, int bc, float cx, float cy, int cc, float dx, float dy, int dc) {
			tri(ax, ay, ac, bx, by, bc, cx, cy, cc);
			tri(ax, ay, ac, cx, cy, cc, dx, dy, dc);
		}

		void rect(float x, float y, float w, float h, int c) {
			quad(x, y, c, x, y + h, c, x + w, y + h, c, x + w, y, c);
		}

		void grad(float x, float y, float w, float h, int top, int bottom) {
			quad(x, y, top, x, y + h, bottom, x + w, y + h, bottom, x + w, y, top);
		}

		/** A round light: {@code in} in the middle, {@code out} at the rim. */
		void disc(float cx, float cy, float r, int in, int out) {
			oval(cx, cy, r, r, in, out);
		}

		void oval(float cx, float cy, float rx, float ry, int in, int out) {
			int n = Math.max(8, Math.min(28, Math.round(Math.max(rx, ry) * 1.2f) + 6));
			float lx = cx + rx, ly = cy;
			for (int i = 1; i <= n; i++) {
				float a = TAU * i / n, x = cx + cos(a) * rx, y = cy + sin(a) * ry;
				tri(cx, cy, in, lx, ly, out, x, y, out);
				lx = x;
				ly = y;
			}
		}

		void ring(float cx, float cy, float r, float width, int c) {
			arc(cx, cy, r, width, 0, 1, c, c);
		}

		/** Part of a ring, from and to in turns. */
		void arc(float cx, float cy, float r, float width, float from, float to, int c0, int c1) {
			int n = Math.max(3, Math.min(48, Math.round(Math.abs(to - from) * (10 + r * 1.1f))));
			float in = Math.max(0, r - width / 2), out = r + width / 2;
			for (int i = 0; i < n; i++) {
				float u = i / (float) n, v = (i + 1) / (float) n, a = TAU * (from + (to - from) * u), b = TAU * (from + (to - from) * v);
				int cu = blend(c0, c1, u), cv = blend(c0, c1, v);
				quad(cx + cos(a) * in, cy + sin(a) * in, cu, cx + cos(a) * out, cy + sin(a) * out, cu,
						cx + cos(b) * out, cy + sin(b) * out, cv, cx + cos(b) * in, cy + sin(b) * in, cv);
			}
		}

		void line(float ax, float ay, float bx, float by, float w, int ca, int cb) {
			line(ax, ay, bx, by, w, w, ca, cb);
		}

		/** A line that gets thinner (or wider) and changes its color on the way. */
		void line(float ax, float ay, float bx, float by, float wa, float wb, int ca, int cb) {
			float dx = bx - ax, dy = by - ay, l = (float) Math.sqrt(dx * dx + dy * dy);
			if (l < 0.01f) return;
			float nx = -dy / l / 2, ny = dx / l / 2;
			quad(ax + nx * wa, ay + ny * wa, ca, ax - nx * wa, ay - ny * wa, ca, bx - nx * wb, by - ny * wb, cb, bx + nx * wb, by + ny * wb, cb);
		}

		/** A little four-pointed star. */
		void star(float x, float y, float r, int c) {
			int out = c & 0xFFFFFF;
			for (int i = 0; i < 4; i++) {
				float a = TAU * i / 4, b = a + TAU / 4;
				tri(x + cos(a) * r, y + sin(a) * r, out, x, y, c, x + cos(a + TAU / 8) * r * 0.22f, y + sin(a + TAU / 8) * r * 0.22f, c);
				tri(x + cos(b) * r, y + sin(b) * r, out, x, y, c, x + cos(a + TAU / 8) * r * 0.22f, y + sin(a + TAU / 8) * r * 0.22f, c);
			}
		}

		/** A jagged thing: a regular shape with rnd corners (rocks, crystals). */
		void rock(float cx, float cy, float r, float turn, int seed, int light, int shade) {
			int n = 7;
			float lx = 0, ly = 0;
			for (int i = 0; i <= n; i++) {
				float a = TAU * i / n + turn, k = r * (0.75f + 0.4f * rnd(i % n, seed)), x = cx + cos(a) * k, y = cy + sin(a) * k * 0.85f;
				if (i > 0) {
					float lit = 0.5f - 0.5f * sin(a - 0.4f);
					int c = 0xFF000000 | mix(shade, light, lit);
					tri(cx - r * 0.12f, cy - r * 0.18f, 0xFF000000 | mix(shade, light, 0.35f + 0.5f * lit), lx, ly, c, x, y, c);
				}
				lx = x;
				ly = y;
			}
		}
	}

	private static int blend(int a, int b, float t) {
		int x = a >>> 24, y = b >>> 24;
		return Math.round(x + (y - x) * t) << 24 | mix(a, b, t);
	}

	// ---------------------------------------------------------------
	// The scenes
	// ---------------------------------------------------------------

	/**
	 * Draws a scene into a frame. {@code t} = seconds, {@code px} = how many units one "pixel" of the picture is (1 on a card,
	 * more when it fills the screen), {@code calm} = no flashes.
	 */
	static void scene(Pen p, Scene s, int rgb, float x, float y, float w, float h, float t, float px, boolean calm) {
		switch (s) {
			case SHADOW -> shadow(p, rgb, x, y, w, h, t, px);
			case WATER -> water(p, rgb, x, y, w, h, t, px);
			case FIRE -> fire(p, rgb, x, y, w, h, t, px);
			case WIND -> wind(p, rgb, x, y, w, h, t, px);
			case FROST -> frost(p, rgb, x, y, w, h, t, px);
			case VERDANT -> verdant(p, rgb, x, y, w, h, t, px);
			case THUNDER -> thunder(p, rgb, x, y, w, h, t, px, calm);
			case RESONANCE -> resonance(p, rgb, x, y, w, h, t, px);
			case EARTH -> earth(p, rgb, x, y, w, h, t, px);
			case LIGHT -> light(p, rgb, x, y, w, h, t, px);
			case BLOOD -> blood(p, rgb, x, y, w, h, t, px);
			case MAGE -> mage(p, rgb, x, y, w, h, t, px);
			case CLOCK -> clock(p, rgb, x, y, w, h, t, px);
			case BONES -> bones(p, rgb, x, y, w, h, t, px);
			case ELEMENTS -> elements(p, rgb, x, y, w, h, t, px);
		}
	}

	private static void shadow(Pen p, int rgb, float x, float y, float w, float h, float t, float px) {
		p.grad(x, y, w, h, 0xFF000000 | dark(rgb, 0.55f), 0xFF06030C);
		float cx = x + w / 2, cy = y + h * 0.42f;
		// a violet eclipse with a burning rim
		float r = h * 0.34f;
		p.disc(cx, cy, r * 2.3f, argb(0.75f, rgb), argb(0, rgb));
		for (int i = 0; i < 22; i++) {
			float a = TAU * i / 22 + t * 0.12f, l = r * (1.12f + 0.3f * (0.5f + 0.5f * sin(t * 2.3f + i * 2.7f)));
			p.tri(cx + cos(a - 0.15f) * r, cy + sin(a - 0.15f) * r, argb(0.9f, hot(rgb)), cx + cos(a + 0.15f) * r, cy + sin(a + 0.15f) * r, argb(0.9f, hot(rgb)),
					cx + cos(a + 0.12f) * l, cy + sin(a + 0.12f) * l, argb(0, rgb));
		}
		p.disc(cx, cy, r, 0xFF050209, 0xFF0B0415);
		// eyes that open in the dark, look about and close
		for (int i = 0; i < 4; i++) {
			float life = t * 0.32f + i * 0.27f, u = frac(life);
			int seed = i * 31 + (int) Math.floor(life);
			float open = smooth(u / 0.12f) * smooth((0.75f - u) / 0.1f) * (Math.abs(u - 0.42f) < 0.025f ? 0.1f : 1);
			if (open < 0.02f) continue;
			float ex = x + w * (rnd(seed, 1) < 0.5f ? 0.06f + 0.2f * rnd(seed, 2) : 0.74f + 0.2f * rnd(seed, 2)), ey = y + h * (0.2f + 0.5f * rnd(seed, 3)), look = 0.9f * px * sin(t * 1.3f + i);
			for (int side = -1; side <= 1; side += 2) {
				p.oval(ex + side * 3.6f * px, ey, 4.2f * px, 3.4f * px * open, argb(0.5f, rgb), argb(0, rgb));
				p.oval(ex + side * 3.6f * px + look, ey, 2.1f * px, 1.5f * px * open, argb(1, 0xF6E4FF), argb(1, mix(rgb, 0xFFFFFF, 0.35f)));
			}
		}
		// smoke rolling along the ground
		for (int i = 0; i < 16; i++) {
			float u = frac(rnd(i, 4) + t * (0.03f + 0.04f * rnd(i, 5)) * (i % 2 == 0 ? 1 : -1)), sx = x + (u * 1.4f - 0.2f) * w, sy = y + h * (0.86f + 0.14f * rnd(i, 6)) + 2 * px * sin(t * 0.9f + i);
			p.oval(sx, sy, h * (0.28f + 0.2f * rnd(i, 7)), h * (0.16f + 0.1f * rnd(i, 8)), argb(0.75f, i % 3 == 0 ? dark(rgb, 0.45f) : 0x08040F), argb(0, 0x08040F));
		}
	}

	private static void water(Pen p, int rgb, float x, float y, float w, float h, float t, float px) {
		p.grad(x, y, w, h, 0xFF000000 | mix(rgb, 0xFFFFFF, 0.25f), 0xFF000000 | dark(rgb, 0.75f));
		// light falling in from above
		for (int i = 0; i < 6; i++) {
			float a = x + w * (0.08f + 0.17f * i) + 5 * px * sin(t * 0.5f + i * 1.9f), b = a + h * (0.28f + 0.1f * sin(t * 0.4f + i)), g = 0.16f + 0.12f * sin(t * 0.9f + i * 2.4f), s = h * 0.06f;
			p.quad(a - s, y, argb(g + 0.12f, 0xE8FBFF), a + s, y, argb(g + 0.12f, 0xE8FBFF), b + s * 3.2f, y + h, argb(0, 0xE8FBFF), b - s * 2, y + h, argb(0, 0xE8FBFF));
		}
		// two little fish
		for (int i = 0; i < 3; i++) {
			float dir = i % 2 == 0 ? 1 : -1, u = frac(t * 0.07f * (1 + 0.3f * i) + i * 0.37f), fx = dir > 0 ? x + (u * 1.3f - 0.15f) * w : x + (1.15f - u * 1.3f) * w, fy = y + h * (0.3f + 0.17f * i) + 2.5f * px * sin(t * 1.7f + i * 2);
			float s = 2.6f * px, flap = sin(t * 9 + i) * 0.6f;
			int c = argb(0.85f, i == 1 ? 0xFFB04A : mix(rgb, 0xFFFFFF, 0.7f));
			p.oval(fx, fy, s * 1.5f, s * 0.75f, c, c);
			p.tri(fx - dir * s * 1.1f, fy, c, fx - dir * s * 2.4f, fy - s * (0.8f + flap * 0.4f), c, fx - dir * s * 2.4f, fy + s * (0.8f - flap * 0.4f), c);
		}
		// bubbles, each with its glint
		for (int i = 0; i < 20; i++) {
			float u = frac(rnd(i, 1) + t * (0.1f + 0.14f * rnd(i, 2))), r = (0.8f + 2.3f * rnd(i, 3)) * px * (0.6f + 0.5f * u), bx = x + w * rnd(i, 4) + 3 * px * sin(t * 2 + i * 1.7f), by = y + h * (1.06f - 1.12f * u);
			p.disc(bx, by, r, argb(0.1f, 0xFFFFFF), argb(0.4f, 0xDDF6FF));
			p.ring(bx, by, r, 0.45f * px, argb(0.8f, 0xF2FCFF));
			p.disc(bx - r * 0.35f, by - r * 0.35f, r * 0.28f, 0xE0FFFFFF, 0x60FFFFFF);
		}
		// three swells along the floor
		for (int l = 0; l < 3; l++) {
			float base = y + h * (0.74f + 0.1f * l), amp = h * (0.05f - 0.008f * l);
			int c = argb(0.55f + 0.15f * l, l == 0 ? mix(rgb, 0xFFFFFF, 0.2f) : dark(rgb, 0.2f * l)), foam = argb(0.75f - 0.2f * l, 0xFFFFFF), low = argb(0.9f, dark(rgb, 0.55f));
			float lastX = x, lastY = swell(base, amp, x, t, l, px);
			for (float at = x + 3 * px; at < x + w + 3 * px; at += 3 * px) {
				float ny = swell(base, amp, at, t, l, px);
				p.quad(lastX, lastY, c, lastX, y + h, low, at, y + h, low, at, ny, c);
				p.line(lastX, lastY, at, ny, 0.8f * px, foam, foam);
				lastX = at;
				lastY = ny;
			}
		}
	}

	private static float swell(float base, float amp, float at, float t, int l, float px) {
		return base + amp * sin(at / px * 0.11f + t * (1.5f - 0.35f * l) * (l == 1 ? -1 : 1) + l * 2) + amp * 0.5f * sin(at / px * 0.23f + t * 1.1f + l);
	}

	private static void fire(Pen p, int rgb, float x, float y, float w, float h, float t, float px) {
		p.grad(x, y, w, h, 0xFF000000 | dark(rgb, 0.86f), 0xFF000000 | dark(rgb, 0.35f));
		p.oval(x + w / 2, y + h, w * 0.75f, h * (0.95f + 0.05f * sin(t * 5)), argb(0.8f, rgb), argb(0, rgb));
		int hot = hot(rgb);
		// three walls of flame, the hottest in front
		for (int l = 0; l < 3; l++) {
			int n = 9 - l, tip = l == 0 ? mix(rgb, 0x6A0A10, 0.35f) : l == 1 ? rgb : hot, root = l == 2 ? 0xFFFBE0 : l == 1 ? hot : rgb;
			for (int i = 0; i <= n; i++) {
				float fx = x + w * i / n + 2 * px * sin(t * 1.3f + i * 2 + l), wide = w / n * (0.95f - 0.12f * l);
				float lick = 0.5f + 0.28f * sin(t * (4.2f + l) + i * 2.1f + l) + 0.22f * sin(t * (7.3f + l) + i * 4.7f);
				float tall = h * (0.78f - 0.2f * l) * (0.55f + 0.45f * lick), lean = 5 * px * sin(t * 2.6f + i * 1.3f + l), fy = y + h;
				// a flame: a bulging body and a whipping tip
				float mx = fx + lean * 0.25f, my = fy - tall * 0.42f, tx = fx + lean, ty = fy - tall;
				int cr = argb(1, root), cm = argb(0.92f, mix(root, tip, 0.6f)), ct = argb(0, tip);
				p.quad(fx - wide * 0.55f, fy, cr, fx + wide * 0.55f, fy, cr, mx + wide * 0.46f, my, cm, mx - wide * 0.46f, my, cm);
				p.tri(mx - wide * 0.46f, my, cm, mx + wide * 0.46f, my, cm, tx, ty, ct);
			}
		}
		for (int i = 0; i < 26; i++) {
			float u = frac(rnd(i, 1) + t * (0.25f + 0.35f * rnd(i, 2))), ex = x + w * rnd(i, 3) + 5 * px * sin(t * 2.2f + i * 1.9f) * u, ey = y + h * (0.95f - u), s = (0.5f + 0.9f * rnd(i, 4)) * px * (1 - 0.6f * u);
			p.disc(ex, ey, s * 2.6f, argb(0.5f * (1 - u), rgb), argb(0, rgb));
			p.rect(ex - s / 2, ey - s / 2, s, s, argb(1 - u * u, mix(0xFFF6C8, rgb, u)));
		}
	}

	private static void wind(Pen p, int rgb, float x, float y, float w, float h, float t, float px) {
		p.grad(x, y, w, h, 0xFF000000 | mix(rgb, 0x3E8FD8, 0.75f), 0xFF000000 | mix(rgb, 0xA7DDF5, 0.6f));
		// far clouds
		for (int i = 0; i < 4; i++) {
			float u = frac(rnd(i, 1) + t * (0.025f + 0.012f * i)), cx = x + (u * 1.5f - 0.25f) * w, cy = y + h * (0.24f + 0.2f * i), r = h * (0.13f + 0.04f * rnd(i, 2));
			for (int k = -2; k <= 2; k++) p.oval(cx + k * r * 0.85f, cy + Math.abs(k) * r * 0.22f, r * (1.1f - 0.2f * Math.abs(k)), r * (0.8f - 0.16f * Math.abs(k)), argb(0.85f, 0xFFFFFF), argb(0.0f, 0xFFFFFF));
		}
		// gusts: long streaks that end in a curl
		for (int i = 0; i < 6; i++) {
			float u = frac(t * (0.28f + 0.07f * rnd(i, 3)) + i / 6f), gy = y + h * (0.14f + 0.145f * i), len = w * 0.95f, curl = h * (0.08f + 0.035f * rnd(i, 4)), head = u * (len + w * 0.6f) - w * 0.3f, tail = head - w * 0.6f;
			int last = -1;
			float lx = 0, ly = 0, reach = w * 0.62f + w * 0.14f * rnd(i, 5), turns = curl * 8.5f;
			for (int k = 0; k <= 34; k++) {
				float d = Math.max(0, tail) + (Math.max(0, head) - Math.max(0, tail)) * k / 34f;
				if (d > reach + turns) break;
				float gx, yy;
				if (d < reach) {
					gx = x + d;
					yy = gy + 2.4f * px * sin(d / px * 0.07f + i + t);
				} else {
					float a = (d - reach) / turns, r = curl * (1 - 0.72f * a), ang = TAU * 0.25f - a * TAU * 1.35f;
					gx = x + reach + cos(ang) * r;
					yy = gy + 2.4f * px * sin(reach / px * 0.07f + i + t) - curl + sin(ang) * r;
				}
				float f = sin(k / 34f * (float) Math.PI) * clamp((len + w * 0.3f - head) / (w * 0.3f));
				if (last >= 0) p.line(lx, ly, gx, yy, 1.5f * px * (0.4f + 0.6f * f), argb(f, 0xFFFFFF), argb(f, 0xFFFFFF));
				last = k;
				lx = gx;
				ly = yy;
			}
		}
		// feathers tumbling by
		for (int i = 0; i < 5; i++) {
			float u = frac(rnd(i, 6) + t * (0.12f + 0.06f * rnd(i, 7))), fx = x + (u * 1.3f - 0.15f) * w, fy = y + h * (0.2f + 0.65f * rnd(i, 8)) + h * 0.1f * sin(u * 9 + i), a = t * 1.6f + i * 2, s = 4.2f * px, flat = 0.35f + 0.65f * Math.abs(cos(t * 1.9f + i));
			float ax = cos(a) * s, ay = sin(a) * s, bx = -sin(a) * s * 0.34f * flat, by = cos(a) * s * 0.34f * flat;
			p.quad(fx - ax, fy - ay, 0xFFFFFFFF, fx + bx, fy + by, argb(1, 0xE9F6FF), fx + ax, fy + ay, 0xFFFFFFFF, fx - bx, fy - by, argb(1, mix(rgb, 0x7FB6DC, 0.6f)));
			p.line(fx - ax * 1.35f, fy - ay * 1.35f, fx + ax, fy + ay, 0.5f * px, argb(1, 0x6FA3C8), argb(1, 0x6FA3C8));
		}
	}

	private static void frost(Pen p, int rgb, float x, float y, float w, float h, float t, float px) {
		p.grad(x, y, w, h, 0xFF0B1638, 0xFF000000 | mix(rgb, 0x2E6FA8, 0.6f));
		// northern lights
		for (int l = 0; l < 2; l++) {
			float step = w / 22;
			for (int i = 0; i < 22; i++) {
				float ax = x + i * step, a = aurora(ax, t, l, px), b = aurora(ax + step, t, l, px);
				float ga = 0.32f + 0.22f * sin(i * 0.7f + t * 1.4f + l * 2), gb = 0.32f + 0.22f * sin((i + 1) * 0.7f + t * 1.4f + l * 2);
				int c = l == 0 ? 0x66F2C8 : mix(rgb, 0xB59CFF, 0.5f);
				float top = y + h * (0.08f + 0.12f * l);
				p.quad(ax, top + a, argb(0, c), ax, top + a + h * 0.34f, argb(ga, c), ax + step, top + b + h * 0.34f, argb(gb, c), ax + step, top + b, argb(0, c));
				p.quad(ax, top + a + h * 0.34f, argb(ga, c), ax, top + a + h * 0.42f, argb(0, c), ax + step, top + b + h * 0.42f, argb(0, c), ax + step, top + b + h * 0.34f, argb(gb, c));
			}
		}
		// crystals growing out of the ground, a glint running over them
		for (int i = 0; i < 9; i++) {
			float cx = x + w * (i + 0.5f) / 9, tall = h * (0.2f + 0.3f * rnd(i, 1)) * (0.94f + 0.06f * sin(t * 1.1f + i)), wide = w * (0.05f + 0.025f * rnd(i, 2)), lean = (rnd(i, 3) - 0.5f) * tall * 0.6f, by = y + h;
			float tx = cx + lean, ty = by - tall, shine = clamp(1 - Math.abs(frac(t * 0.28f) * 1.6f - 0.3f - i / 9f) * 6);
			p.tri(cx - wide, by, argb(1, mix(rgb, 0x3C86C4, 0.5f)), cx, by, argb(1, mix(rgb, 0xFFFFFF, 0.1f)), tx, ty, argb(1, mix(rgb, 0xFFFFFF, 0.5f + 0.5f * shine)));
			p.tri(cx, by, argb(1, mix(rgb, 0xFFFFFF, 0.35f + 0.6f * shine)), cx + wide, by, argb(1, mix(rgb, 0x5FA9DE, 0.4f)), tx, ty, 0xFFFFFFFF);
			if (shine > 0.3f) p.star(tx, ty, 6 * px * shine, argb(shine, 0xFFFFFF));
		}
		for (int i = 0; i < 18; i++) {
			float near = rnd(i, 4), u = frac(rnd(i, 5) + t * (0.06f + 0.1f * near)), fx = x + w * frac(rnd(i, 6) + 0.05f * sin(t * 0.7f + i)), fy = y + h * (u * 1.15f - 0.08f), r = (0.8f + 2.8f * near * near) * px, a = t * (0.6f + near) * (i % 2 == 0 ? 1 : -1) + i;
			if (r < 1.7f * px) {
				p.disc(fx, fy, r, 0xF0FFFFFF, 0x30FFFFFF);
				continue;
			}
			for (int k = 0; k < 6; k++) {
				float b = a + TAU * k / 6, ex = fx + cos(b) * r, ey = fy + sin(b) * r, mx = fx + cos(b) * r * 0.6f, my = fy + sin(b) * r * 0.6f;
				p.line(fx, fy, ex, ey, 0.6f * px, 0xFFFFFFFF, 0xFFFFFFFF);
				for (int side = -1; side <= 1; side += 2) p.line(mx, my, mx + cos(b + side * 0.9f) * r * 0.36f, my + sin(b + side * 0.9f) * r * 0.36f, 0.45f * px, 0xE0FFFFFF, 0xE0FFFFFF);
			}
		}
	}

	private static float aurora(float ax, float t, int l, float px) {
		return 5 * px * sin(ax / px * 0.06f + t * 0.6f + l * 3) + 3 * px * sin(ax / px * 0.13f - t * 0.8f);
	}

	private static void verdant(Pen p, int rgb, float x, float y, float w, float h, float t, float px) {
		p.grad(x, y, w, h, 0xFF000000 | mix(rgb, 0xFFF3A0, 0.45f), 0xFF000000 | dark(rgb, 0.72f));
		p.disc(x + w * 0.72f, y + h * 0.1f, h * 0.75f, argb(0.65f, 0xFFF8C0), argb(0, 0xFFF8C0));
		// hills of leaves
		for (int i = 0; i < 12; i++) {
			float r = h * (0.2f + 0.08f * rnd(i, 1));
			p.oval(x + w * i / 11 + 1.2f * px * sin(t * 0.8f + i), y + h * (0.98f + 0.06f * rnd(i, 2)), r * 1.25f, r, argb(1, mix(rgb, 0x2C7A35, 0.4f + 0.4f * rnd(i, 3))), argb(0.95f, dark(rgb, 0.62f)));
		}
		// vines hanging in from the top corners, leaves swaying
		for (int v = 0; v < 4; v++) {
			float side = v % 2 == 0 ? 0 : 1, sx = x + w * (side == 0 ? 0.03f + 0.11f * (v / 2) : 0.97f - 0.11f * (v / 2)), len = h * (0.82f - 0.3f * (v / 2)), lx = sx, ly = y - 1;
			int n = 9;
			for (int k = 1; k <= n; k++) {
				float u = k / (float) n, vx = sx + (side == 0 ? 1 : -1) * 4 * px * sin(u * 5 + v) + 5 * px * u * u * sin(t * 1.1f + v * 1.7f), vy = y + len * u;
				p.line(lx, ly, vx, vy, 1.5f * px * (1.2f - 0.6f * u), argb(1, 0x2F6E2E), argb(1, 0x3D8A38));
				float a = (k % 2 == 0 ? 0.5f : (float) Math.PI - 0.5f) + 0.3f * sin(t * 1.8f + k + v), s = 4.6f * px * (1.1f - 0.4f * u);
				leaf(p, vx, vy, a, s, mix(rgb, 0xB8F07A, 0.15f + 0.4f * rnd(k, v)), dark(rgb, 0.25f));
				lx = vx;
				ly = vy;
			}
		}
		// a flower that opens and closes
		float open = 0.55f + 0.45f * sin(t * 0.9f), fx = x + w * 0.5f, fy = y + h * 0.86f;
		for (int k = 0; k < 7; k++) leaf(p, fx, fy, (float) -Math.PI / 2 + (k - 3) * 0.42f * (0.35f + 0.65f * open), h * (0.2f + 0.03f * sin(t * 1.4f + k)), k % 2 == 0 ? 0xFF8FC0 : 0xFFB9D8, 0xD2447F);
		p.disc(fx, fy, 3.2f * px, 0xFFFFE680, 0xFFE8A93A);
		// fireflies
		for (int i = 0; i < 14; i++) {
			float gx = x + w * frac(rnd(i, 4) + 0.08f * sin(t * 0.5f + i * 2)), gy = y + h * (0.15f + 0.7f * rnd(i, 5)) + 5 * px * sin(t * 0.8f + i * 1.3f), g = clamp(0.5f + 0.6f * sin(t * 2.1f + i * 2.4f));
			p.disc(gx, gy, 3.2f * px, argb(0.7f * g, 0xF2FF9A), argb(0, 0xE5FF70));
			p.disc(gx, gy, 0.8f * px, argb(g, 0xFFFFFF), argb(g, 0xFFFFD0));
		}
	}

	private static void leaf(Pen p, float x, float y, float a, float s, int light, int shade) {
		float ex = x + cos(a) * s, ey = y + sin(a) * s, mx = x + cos(a) * s * 0.45f, my = y + sin(a) * s * 0.45f, nx = -sin(a) * s * 0.3f, ny = cos(a) * s * 0.3f;
		p.tri(x, y, argb(1, shade), mx + nx, my + ny, argb(1, light), ex, ey, argb(1, light));
		p.tri(x, y, argb(1, shade), mx - nx, my - ny, argb(1, mix(light, shade, 0.45f)), ex, ey, argb(1, light));
	}

	private static void thunder(Pen p, int rgb, float x, float y, float w, float h, float t, float px, boolean calm) {
		p.grad(x, y, w, h, 0xFF11122C, 0xFF000000 | mix(0x2C2A5A, rgb, 0.1f));
		float flash = 0;
		for (int b = 0; b < 3; b++) {
			float life = t * (0.75f + 0.13f * b) + b * 0.37f, u = frac(life);
			int seed = (int) Math.floor(life) * 7 + b * 101;
			if (u > 0.42f) continue;
			float on = (u < 0.06f ? 1 : u < 0.1f ? 0.25f : u < 0.16f ? 1 : 1 - (u - 0.16f) / 0.26f), bx = x + w * (0.14f + 0.72f * rnd(seed, 1));
			flash = Math.max(flash, on);
			float lx = bx, ly = y + h * 0.1f;
			int n = 9;
			for (int k = 1; k <= n; k++) {
				float nx = bx + (rnd(seed, k + 10) - 0.5f) * w * 0.2f * Math.min(1, k * 0.5f), ny = y + h * (0.1f + 0.86f * k / n);
				p.line(lx, ly, nx, ny, 7 * px, argb(0.28f * on, rgb), argb(0.28f * on, rgb));
				p.line(lx, ly, nx, ny, 1.9f * px, argb(on, 0xFFFDE0), argb(on, 0xFFFDE0));
				// a side branch
				if (k == 3 || k == 6) {
					float d = rnd(seed, k + 30) < 0.5f ? -1 : 1, mx = nx + d * w * 0.1f, my = ny + h * 0.1f;
					p.line(nx, ny, mx, my, 1.1f * px, argb(on, 0xFFF6B0), argb(on * 0.8f, 0xFFF6B0));
					p.line(mx, my, mx + d * w * 0.04f, my + h * 0.13f, 0.9f * px, argb(on * 0.8f, 0xFFF6B0), argb(0, rgb));
				}
				lx = nx;
				ly = ny;
			}
			p.oval(lx, y + h, h * 0.34f, h * 0.13f, argb(0.9f * on, hot(rgb)), argb(0, rgb));
		}
		if (!calm) p.rect(x, y, w, h, argb(0.2f * flash, hot(rgb)));
		// the cloud bank, lit from inside
		for (int l = 0; l < 2; l++) for (int i = 0; i < 10; i++) {
			float cx = x + w * frac(i / 10f + t * 0.018f * (l + 1)) * 1.2f - w * 0.1f, r = h * (0.16f + 0.09f * rnd(i, l));
			int c = mix(l == 0 ? 0x2B2D52 : 0x454A78, hot(rgb), 0.45f * flash * rnd(i, 9) + (l == 1 ? 0.08f : 0));
			p.oval(cx, y + h * (0.05f + 0.07f * (1 - l)), r * 1.5f, r, argb(1, c), argb(0.2f, dark(c, 0.3f)));
		}
		for (int i = 0; i < 22; i++) {
			float u = frac(rnd(i, 3) + t * (1.1f + 0.5f * rnd(i, 4))), rx = x + w * rnd(i, 5) - u * 5 * px, ry = y + h * u * 1.1f;
			p.line(rx, ry, rx - 1.1f * px, ry + 5 * px, 0.5f * px, argb(0, 0xBFD0FF), argb(0.45f, 0xBFD0FF));
		}
		// static jumping over the ground
		for (int i = 0; i < 5; i++) {
			int seed = (int) Math.floor(t * 9) * 5 + i;
			float sx = x + w * rnd(seed, 6), sy = y + h * (0.86f + 0.12f * rnd(seed, 7));
			if (rnd(seed, 8) < 0.5f) p.star(sx, sy, (2 + 3.4f * rnd(seed, 9)) * px, argb(0.95f, hot(rgb)));
		}
	}

	private static void resonance(Pen p, int rgb, float x, float y, float w, float h, float t, float px) {
		p.grad(x, y, w, h, 0xFF06121C, 0xFF000000 | mix(0x07202B, rgb, 0.3f));
		float cx = x + w / 2, cy = y + h * 0.5f;
		int teal = mix(rgb, 0x2FE6E0, 0.45f);
		// the pulse lights every spore it passes
		for (int k = 0; k < 4; k++) {
			float u = frac(t * 0.42f + k / 4f), r = u * w * 0.75f;
			p.ring(cx, cy, r, (1 + 3.5f * (1 - u)) * px, argb(0.75f * (1 - u), teal));
			p.ring(cx, cy, r, 0.8f * px, argb(1 - u, 0xFFFFFF));
		}
		for (int i = 0; i < 46; i++) {
			float gx = x + w * rnd(i, 1), gy = y + h * rnd(i, 2), d = (float) Math.hypot(gx - cx, gy - cy) / (w * 0.75f), hit = 0;
			for (int k = 0; k < 4; k++) {
				float since = frac(t * 0.42f + k / 4f) - d;
				if (since > 0 && since < 0.3f) hit = Math.max(hit, 1 - since / 0.3f);
			}
			float s = (0.7f + 0.6f * rnd(i, 3) + hit) * px;
			p.disc(gx, gy, s * 2.6f, argb(0.6f * hit, teal), argb(0, teal));
			p.rect(gx - s / 2, gy - s / 2, s, s, argb(0.3f + 0.7f * hit, mix(teal, 0xFFFFFF, 0.6f * hit)));
		}
		int bars = 17;
		for (int i = 0; i < bars; i++) {
			float v = 0.12f + 0.3f * Math.abs(sin(t * (2.1f + 0.13f * i) + i * 1.9f) * sin(t * 1.3f + i * 0.6f)), bw = w / bars;
			p.grad(x + i * bw + bw * 0.14f, y + h * (1 - v), bw * 0.72f, h * v, argb(0.95f, mix(teal, 0xFFFFFF, 0.35f)), argb(0.25f, rgb));
		}
		p.disc(cx, cy, h * (0.3f + 0.05f * sin(t * 5.2f)), argb(0.75f, teal), argb(0, rgb));
	}

	private static void earth(Pen p, int rgb, float x, float y, float w, float h, float t, float px) {
		p.grad(x, y, w, h, 0xFF000000 | mix(rgb, 0xFFCF8A, 0.55f), 0xFF000000 | dark(rgb, 0.4f));
		p.disc(x + w * 0.24f, y + h * 0.28f, h * 0.62f, argb(0.7f, 0xFFE9B8), argb(0, 0xFFD890));
		// mountains, far to near
		for (int l = 0; l < 3; l++) {
			int c = argb(1, mix(mix(rgb, 0xE0B078, 0.5f), 0x2E1E14, 0.2f + 0.32f * l)), n = 7;
			float shift = 3 * px * sin(t * 0.25f + l);
			for (int i = 0; i < n; i++) {
				float mx = x + w * (i + 0.5f * rnd(i, l)) / (n - 1) + shift * (l + 1) * 0.4f, tall = h * (0.5f - 0.11f * l) * (0.55f + 0.6f * rnd(i, l + 5)), wide = w * 0.17f;
				p.tri(mx - wide, y + h, c, mx, y + h - tall, argb(1, mix(c & 0xFFFFFF, 0xFFE2B0, 0.2f)), mx + wide, y + h, c);
				p.tri(mx, y + h - tall, argb(1, dark(c & 0xFFFFFF, 0.28f)), mx + wide, y + h, c, mx + wide * 0.15f, y + h, argb(1, dark(c & 0xFFFFFF, 0.2f)));
			}
		}
		// the ground breathes: molten cracks
		float glow = 0.55f + 0.45f * sin(t * 1.7f);
		p.rect(x, y + h * 0.88f, w, h * 0.12f, argb(1, dark(rgb, 0.72f)));
		float lx = x, ly = y + h * 0.94f;
		for (int i = 1; i <= 14; i++) {
			float nx = x + w * i / 14, ny = y + h * (0.9f + 0.08f * rnd(i, 21));
			p.line(lx, ly, nx, ny, 4 * px, argb(0.45f * glow, 0xFF8A2A), argb(0.45f * glow, 0xFF8A2A));
			p.line(lx, ly, nx, ny, 1.1f * px, argb(0.4f + 0.6f * glow, 0xFFD070), argb(0.4f + 0.6f * glow, 0xFFD070));
			lx = nx;
			ly = ny;
		}
		// boulders that hang in the air, grit falling off them
		for (int i = 0; i < 6; i++) {
			float near = rnd(i, 31), bx = x + w * (0.08f + 0.168f * i), by = y + h * (0.3f + 0.36f * rnd(i, 32)) + 3.5f * px * sin(t * (0.8f + 0.3f * near) + i * 1.8f), r = (3.6f + 4.6f * near) * px;
			p.rock(bx, by, r, 0.25f * sin(t * 0.5f + i) + i, i + 40, mix(rgb, 0xFFE6C0, 0.45f), dark(rgb, 0.6f));
			// a tuft of grass on top
			p.line(bx - r * 0.55f, by - r * 0.62f, bx + r * 0.5f, by - r * 0.66f, 1.5f * px, argb(1, 0x7FB24A), argb(1, 0x5E9438));
			for (int k = 0; k < 3; k++) {
				float u = frac(t * 0.7f + k / 3f + rnd(i, 33));
				p.rect(bx + (rnd(i, k + 50) - 0.5f) * r * 1.2f, by + r * 0.7f + u * h * 0.2f, 0.9f * px, 0.9f * px, argb(1 - u, mix(rgb, 0xFFE0B0, 0.3f)));
			}
		}
	}

	private static void light(Pen p, int rgb, float x, float y, float w, float h, float t, float px) {
		p.grad(x, y, w, h, 0xFF000000 | mix(rgb, 0xE8963A, 0.55f), 0xFF000000 | mix(rgb, 0x8A4A2A, 0.6f));
		float cx = x + w / 2, cy = y + h * 0.46f, far = w * 0.9f;
		for (int l = 0; l < 2; l++) for (int i = 0; i < 12; i++) {
			float a = TAU * i / 12 + t * (l == 0 ? 0.16f : -0.1f) + l * 0.2f, wide = (0.1f + 0.05f * sin(t * 1.1f + i * 2.2f)) * (l == 0 ? 1 : 0.6f);
			p.tri(cx, cy, argb(0.75f, 0xFFFBEA), cx + cos(a - wide) * far, cy + sin(a - wide) * far, argb(0, rgb), cx + cos(a + wide) * far, cy + sin(a + wide) * far, argb(0, rgb));
		}
		p.disc(cx, cy, h * (0.62f + 0.03f * sin(t * 2)), argb(0.95f, 0xFFFFF4), argb(0, mix(rgb, 0xFFFFFF, 0.2f)));
		// the halo: two rings, one tilting round the other
		p.ring(cx, cy, h * 0.4f, 1.6f * px, argb(0.95f, 0xFFF3C4));
		float tilt = cos(t * 0.8f);
		float lx = 0, ly = 0;
		for (int i = 0; i <= 36; i++) {
			float a = TAU * i / 36, ex = cos(a) * h * 0.5f, ey = sin(a) * h * 0.5f * tilt, q = 0.45f * sin(t * 0.5f), rx = cx + ex * cos(q) - ey * sin(q), ry = cy + ex * sin(q) + ey * cos(q);
			if (i > 0) p.line(lx, ly, rx, ry, 1.1f * px, argb(0.9f, 0xFFFFFF), argb(0.9f, 0xFFFFFF));
			lx = rx;
			ly = ry;
		}
		for (int i = 0; i < 22; i++) {
			float u = frac(rnd(i, 1) + t * (0.07f + 0.08f * rnd(i, 2))), g = clamp(sin(u * (float) Math.PI) * (0.6f + 0.6f * sin(t * 3 + i * 2.3f)));
			p.star(x + w * rnd(i, 3) + 3 * px * sin(t + i), y + h * (1.05f - 1.1f * u), (1.6f + 2.8f * rnd(i, 4)) * px * (0.5f + 0.5f * g), argb(g, 0xFFFFFF));
		}
	}

	private static void blood(Pen p, int rgb, float x, float y, float w, float h, float t, float px) {
		// the heart: two beats, then a rest
		float u = frac(t * 0.85f), beat = Math.max((float) Math.exp(-Math.pow((u - 0.1f) / 0.055f, 2)), 0.7f * (float) Math.exp(-Math.pow((u - 0.3f) / 0.06f, 2)));
		p.grad(x, y, w, h, 0xFF000000 | dark(rgb, 0.8f), 0xFF000000 | dark(rgb, 0.45f));
		float cx = x + w / 2, cy = y + h * 0.5f;
		p.oval(cx, cy, w * (0.5f + 0.12f * beat), h * (0.72f + 0.16f * beat), argb(0.55f + 0.4f * beat, mix(rgb, 0xFF3A3A, 0.35f)), argb(0, rgb));
		// veins running to the edges, a surge going through them
		for (int v = 0; v < 8; v++) {
			float a = TAU * v / 8 + 0.35f, lx = cx + cos(a) * h * 0.2f, ly = cy + sin(a) * h * 0.2f;
			for (int k = 1; k <= 8; k++) {
				float d = h * 0.2f + w * 0.075f * k, b = a + 0.3f * sin(k * 1.3f + v * 2), nx = cx + cos(b) * d, ny = cy + sin(b) * d * 0.85f;
				float surge = (float) Math.exp(-Math.pow((frac(t * 0.85f - 0.08f) * 9 - k) / 1.3f, 2));
				p.line(lx, ly, nx, ny, (2 + 1.6f * surge) * px * (1.15f - k * 0.1f), argb(1, mix(dark(rgb, 0.25f), 0xFF7A5A, surge)), argb(1, mix(dark(rgb, 0.3f), 0xFF7A5A, surge)));
				lx = nx;
				ly = ny;
			}
		}
		// ripples of the beat
		p.ring(cx, cy, h * (0.2f + 0.95f * clamp(u - 0.1f)), 1.4f * px, argb(0.8f * clamp(1 - (u - 0.1f) * 1.8f) * (u > 0.1f ? 1 : 0), 0xFF6A5A));
		// it runs down from the top
		for (int i = 0; i < 12; i++) {
			float dx = x + w * (i + 0.5f) / 12, r = w / 12 * (0.32f + 0.14f * rnd(i, 1)), run = frac(t * (0.09f + 0.06f * rnd(i, 2)) + rnd(i, 3)), len = h * (0.1f + 0.2f * rnd(i, 4) + 0.05f * sin(t * 0.8f + i));
			int c = argb(1, dark(rgb, 0.15f));
			p.rect(dx - w / 24 - 0.3f, y, w / 12 + 0.6f, h * 0.07f, c);
			p.rect(dx - r, y, r * 2, len, c);
			p.disc(dx, y + len, r, c, c);
			p.rect(dx - r * 0.5f, y + h * 0.05f, r * 0.4f, len - h * 0.04f, argb(0.55f, 0xFF8A80));
			if (run > 0.45f) {
				float f = (run - 0.45f) / 0.55f, fy = y + len + f * f * h * 1.1f, s = r * 0.8f;
				p.disc(dx, fy, s, c, c);
				p.tri(dx - s * 0.85f, fy - s * 0.4f, c, dx + s * 0.85f, fy - s * 0.4f, c, dx, fy - s * 2.6f, c);
				p.disc(dx - s * 0.3f, fy - s * 0.2f, s * 0.35f, argb(0.8f, 0xFFB0A8), argb(0, 0xFFB0A8));
			}
		}
	}

	private static void mage(Pen p, int rgb, float x, float y, float w, float h, float t, float px) {
		p.grad(x, y, w, h, 0xFF0C0A2A, 0xFF000000 | dark(rgb, 0.45f));
		float cx = x + w / 2, cy = y + h / 2;
		// a slow nebula and stars
		for (int i = 0; i < 6; i++) p.oval(x + w * frac(rnd(i, 1) + 0.04f * sin(t * 0.3f + i)), y + h * rnd(i, 2), w * 0.3f, h * 0.34f, argb(0.34f, i % 2 == 0 ? rgb : mix(rgb, 0xFF6AD8, 0.6f)), argb(0, rgb));
		for (int i = 0; i < 26; i++) {
			float g = 0.35f + 0.65f * Math.abs(sin(t * (0.7f + rnd(i, 5)) + i * 2));
			p.star(x + w * rnd(i, 3), y + h * rnd(i, 4), (0.9f + 1.8f * rnd(i, 6)) * px, argb(g, 0xFFFFFF));
		}
		circle(p, cx, cy, h * 0.43f, t, px, hot(rgb), rgb);
		// orbs on their own paths, with tails
		for (int i = 0; i < 3; i++) {
			int c = i == 0 ? 0x7FE8FF : i == 1 ? 0xFF8AE0 : 0xFFE27A;
			for (int k = 9; k >= 0; k--) {
				float a = t * (1.5f + 0.25f * i) + i * 2.1f - k * 0.085f, q = i * 1.05f, ex = cos(a) * w * 0.43f, ey = sin(a) * h * 0.2f, ox = cx + ex * cos(q) - ey * sin(q) * 1.2f, oy = cy + (ex * sin(q) * 0.5f + ey * cos(q)), f = 1 - k / 10f;
				p.disc(ox, oy, (k == 0 ? 4.6f : 2 * f) * px, argb(k == 0 ? 0.8f : 0.5f * f, c), argb(0, c));
				if (k == 0) p.disc(ox, oy, 1.6f * px, 0xFFFFFFFF, argb(0.9f, c));
			}
		}
	}

	/** A spell circle: two rings, a star turning each way, runes between them. */
	static void circle(Pen p, float cx, float cy, float r, float t, float px, int light, int rgb) {
		p.disc(cx, cy, r * 1.25f, argb(0.5f, rgb), argb(0, rgb));
		p.ring(cx, cy, r, 1.1f * px, argb(0.95f, light));
		p.ring(cx, cy, r * 0.78f, 0.7f * px, argb(0.85f, light));
		for (int l = 0; l < 2; l++) for (int i = 0; i < 3; i++) {
			float a = TAU * i / 3 + t * (l == 0 ? 0.5f : -0.5f) + l * TAU / 6, b = a + TAU / 3;
			p.line(cx + cos(a) * r * 0.78f, cy + sin(a) * r * 0.78f, cx + cos(b) * r * 0.78f, cy + sin(b) * r * 0.78f, 0.9f * px, argb(0.9f, light), argb(0.9f, light));
		}
		for (int i = 0; i < 12; i++) {
			float a = TAU * i / 12 - t * 0.35f, g = 0.4f + 0.6f * clamp(sin(t * 2.2f - i * TAU / 12)), gx = cx + cos(a) * r * 0.89f, gy = cy + sin(a) * r * 0.89f, s = 1.4f * px, dx = cos(a) * s, dy = sin(a) * s;
			p.line(gx - dx, gy - dy, gx + dx, gy + dy, 0.7f * px, argb(g, 0xFFFFFF), argb(g, 0xFFFFFF));
			if (i % 2 == 0) p.line(gx - dy, gy + dx, gx + dy, gy - dx, 0.6f * px, argb(g, 0xFFFFFF), argb(g, 0xFFFFFF));
		}
	}

	private static void clock(Pen p, int rgb, float x, float y, float w, float h, float t, float px) {
		p.grad(x, y, w, h, 0xFF000000 | dark(rgb, 0.82f), 0xFF000000 | dark(rgb, 0.5f));
		float cx = x + w / 2, cy = y + h / 2;
		gear(p, x + w * 0.1f, y + h * 0.82f, h * 0.36f, 10, t * 0.5f, px, dark(rgb, 0.4f));
		gear(p, x + w * 0.92f, y + h * 0.2f, h * 0.42f, 12, -t * 0.42f, px, dark(rgb, 0.5f));
		gear(p, x + w * 0.87f, y + h * 0.95f, h * 0.24f, 8, t * 0.8f, px, dark(rgb, 0.3f));
		float r = h * 0.43f;
		p.disc(cx, cy, r * 1.35f, argb(0.65f, rgb), argb(0, rgb));
		p.disc(cx, cy, r, argb(0.95f, dark(rgb, 0.7f)), argb(0.95f, dark(rgb, 0.85f)));
		p.ring(cx, cy, r, 2 * px, argb(1, hot(rgb)));
		for (int i = 0; i < 12; i++) {
			float a = TAU * i / 12, k = i % 3 == 0 ? 0.76f : 0.84f;
			p.line(cx + cos(a) * r * k, cy + sin(a) * r * k, cx + cos(a) * r * 0.93f, cy + sin(a) * r * 0.93f, (i % 3 == 0 ? 1.4f : 0.8f) * px, argb(1, 0xFFF3CF), argb(1, 0xFFF3CF));
		}
		// time runs, stops, and runs back
		float turn = t * 0.25f, way = (float) (Math.floor(turn) % 2 == 0 ? smooth(frac(turn) * 1.25f) : 1 - smooth(frac(turn) * 1.25f));
		float big = way * TAU * 2 - TAU / 4, small = way * TAU / 3 - TAU / 4;
		for (int k = 5; k >= 1; k--) p.line(cx, cy, cx + cos(big - k * 0.09f) * r * 0.74f, cy + sin(big - k * 0.09f) * r * 0.74f, 1.2f * px, argb(0.07f * (6 - k), hot(rgb)), argb(0.07f * (6 - k), hot(rgb)));
		p.line(cx, cy, cx + cos(big) * r * 0.76f, cy + sin(big) * r * 0.76f, 1.5f * px, 0.8f * px, 0xFFFFFFFF, 0xFFFFFFFF);
		p.line(cx, cy, cx + cos(small) * r * 0.5f, cy + sin(small) * r * 0.5f, 2 * px, 1.1f * px, argb(1, 0xFFF3CF), argb(1, 0xFFF3CF));
		p.disc(cx, cy, 1.9f * px, 0xFFFFFFFF, argb(1, rgb));
		for (int i = 0; i < 18; i++) {
			float u = frac(rnd(i, 1) + t * 0.11f), a = u * TAU * 0.6f + i, d = h * (0.5f + 0.5f * rnd(i, 2));
			p.disc(cx + cos(a) * d * 1.3f, cy + sin(a) * d, 1.1f * px, argb(sin(u * (float) Math.PI), 0xFFF3CF), argb(0, rgb));
		}
	}

	private static void gear(Pen p, float cx, float cy, float r, int teeth, float turn, float px, int rgb) {
		int c = argb(1, rgb), l = argb(1, mix(rgb, 0xFFFFFF, 0.18f));
		for (int i = 0; i < teeth; i++) {
			float a = TAU * i / teeth + turn, b = TAU / teeth * 0.24f;
			p.quad(cx + cos(a - b) * r * 0.8f, cy + sin(a - b) * r * 0.8f, c, cx + cos(a - b * 0.7f) * r, cy + sin(a - b * 0.7f) * r, l,
					cx + cos(a + b * 0.7f) * r, cy + sin(a + b * 0.7f) * r, l, cx + cos(a + b) * r * 0.8f, cy + sin(a + b) * r * 0.8f, c);
			if (i % 2 == 0) p.line(cx, cy, cx + cos(a) * r * 0.65f, cy + sin(a) * r * 0.65f, 2.2f * px, c, c);
		}
		p.ring(cx, cy, r * 0.72f, r * 0.2f, c);
		p.disc(cx, cy, r * 0.2f, l, c);
	}

	private static void bones(Pen p, int rgb, float x, float y, float w, float h, float t, float px) {
		p.grad(x, y, w, h, 0xFF08130F, 0xFF000000 | dark(rgb, 0.55f));
		int soul = mix(rgb, 0x8AFFC8, 0.6f);
		p.disc(x + w * 0.78f, y + h * 0.24f, h * 0.3f, argb(0.5f, 0xD8FFE8), argb(0, soul));
		p.disc(x + w * 0.78f, y + h * 0.24f, h * 0.15f, argb(1, 0xF2FFF6), argb(1, 0xC8EBD6));
		// gravestones, hands of mist, souls rising
		for (int i = 0; i < 6; i++) {
			float gx = x + w * (0.08f + 0.168f * i), tall = h * (0.2f + 0.12f * rnd(i, 1)), gw = w * 0.045f, tilt = (rnd(i, 2) - 0.5f) * 5 * px;
			int c = argb(1, i % 2 == 0 ? 0x24352E : 0x1A2822);
			p.quad(gx - gw, y + h, c, gx + gw, y + h, c, gx + gw + tilt, y + h - tall, c, gx - gw + tilt, y + h - tall, c);
			p.disc(gx + tilt, y + h - tall, gw, c, c);
		}
		for (int i = 0; i < 7; i++) {
			float u = frac(rnd(i, 3) + t * (0.1f + 0.06f * rnd(i, 4))), sx = x + w * (0.08f + 0.84f * rnd(i, 5)), a = sin(u * (float) Math.PI), s = (2.6f + 1.4f * rnd(i, 6)) * px;
			float lx = sx + 4 * px * sin(u * 11 + i), ly = y + h * (1.02f - u), hx = lx, hy = ly;
			for (int k = 1; k <= 7; k++) {
				float nx = sx + 4 * px * sin((u - k * 0.03f) * 11 + i), ny = y + h * (1.02f - u + k * 0.03f);
				p.line(lx, ly, nx, ny, s * 2 * (1 - k / 8f), argb(0.6f * a * (1 - (k - 1) / 7f), soul), argb(0.6f * a * (1 - k / 7f), soul));
				lx = nx;
				ly = ny;
			}
			p.disc(hx, hy, s * 2.4f, argb(0.6f * a, soul), argb(0, soul));
			p.disc(hx, hy, s, argb(a, 0xF4FFF9), argb(a, soul));
			for (int side = -1; side <= 1; side += 2) p.disc(hx + side * s * 0.38f, hy - s * 0.05f, s * 0.24f, argb(a, 0x0A1A14), argb(a, 0x0A1A14));
		}
		for (int i = 0; i < 10; i++) {
			float u = frac(rnd(i, 7) + t * 0.03f * (i % 2 == 0 ? 1 : -1));
			p.oval(x + (u * 1.4f - 0.2f) * w, y + h * 0.99f, w * 0.2f, h * 0.13f, argb(0.4f, mix(soul, 0x35584A, 0.6f)), argb(0, soul));
		}
	}

	private static void elements(Pen p, int rgb, float x, float y, float w, float h, float t, float px) {
		// a corner each, melting into one another round a turning middle
		Scene[] four = {Scene.FIRE, Scene.FROST, Scene.THUNDER, Scene.WATER};
		int[] colors = {0xFF5A1F, 0xA8E4FF, 0xFFE347, 0x2E9BFF};
		float qw = w / 4;
		float ox0 = p.x0, oy0 = p.y0, ox1 = p.x1, oy1 = p.y1;
		for (int i = 0; i < 4; i++) {
			float a = Math.max(ox0, x + qw * i), b = Math.min(ox1, x + qw * (i + 1));
			if (b <= a) continue;
			p.x0 = a;
			p.x1 = b;
			scene(p, four[i], colors[i], x + qw * i - qw * 0.5f, y, qw * 2, h, t + i * 3, px, true);
		}
		p.x0 = ox0;
		p.y0 = oy0;
		p.x1 = ox1;
		p.y1 = oy1;
		for (int i = 1; i < 4; i++) {
			float g = 0.6f + 0.3f * sin(t * 2 + i * 2);
			p.quad(x + qw * i - 3 * px, y, argb(0, 0xFFFFFF), x + qw * i - 3 * px, y + h, argb(0, 0xFFFFFF), x + qw * i, y + h, argb(g, 0xFFF3D0), x + qw * i, y, argb(g, 0xFFF3D0));
			p.quad(x + qw * i, y, argb(g, 0xFFF3D0), x + qw * i, y + h, argb(g, 0xFFF3D0), x + qw * i + 3 * px, y + h, argb(0, 0xFFFFFF), x + qw * i + 3 * px, y, argb(0, 0xFFFFFF));
		}
		circle(p, x + w / 2, y + h / 2, h * 0.36f, t, px, 0xFFF3D0, dark(rgb, 0.3f));
	}

	// ---------------------------------------------------------------
	// Card parts (all around 0, 0)
	// ---------------------------------------------------------------

	/** The card's edge: a colored line with two lights running round it. */
	static void border(Pen p, float w, float h, int rgb, float t, float bright) {
		float x = -w / 2, y = -h / 2, round = 2 * (w + h), step = 4;
		int base = mix(rgb, 0xFFFFFF, 0.15f + 0.25f * bright);
		for (float d = 0; d < round; d += step) {
			float l = Math.min(step, round - d), f = frac(d / round - t * 0.16f), g = (float) (Math.pow(clamp(1 - frac(f * 2) * 3.2f), 1.4f)) * (0.55f + 0.45f * bright);
			int c = argb(1, mix(base, 0xFFFFFF, g));
			if (d < w) p.rect(x + Math.max(1, d), y, Math.min(l, w - 1 - Math.max(1, d)), 1, c);
			else if (d < w + h) p.rect(x + w - 1, y + Math.max(1, d - w), 1, Math.min(l, h - 1 - Math.max(1, d - w)), c);
			else if (d < 2 * w + h) p.rect(x + Math.max(1, 2 * w + h - d - l), y + h - 1, Math.min(l, w - 2), 1, c);
			else p.rect(x, y + Math.max(1, round - d - l), 1, Math.min(l, h - 2), c);
		}
	}

	/** Light standing behind a card. */
	static void glow(Pen p, float w, float h, float size, int rgb, float a) {
		int in = argb(a, rgb), out = argb(0, rgb);
		float x = w / 2, y = h / 2;
		p.quad(-x, -y, in, x, -y, in, x, -y - size, out, -x, -y - size, out);
		p.quad(-x, y, in, x, y, in, x, y + size, out, -x, y + size, out);
		p.quad(-x, -y, in, -x, y, in, -x - size, y, out, -x - size, -y, out);
		p.quad(x, -y, in, x, y, in, x + size, y, out, x + size, -y, out);
		for (int sx = -1; sx <= 1; sx += 2) for (int sy = -1; sy <= 1; sy += 2) for (int i = 0; i < 4; i++) {
			float a0 = TAU / 16 * i, a1 = TAU / 16 * (i + 1);
			p.tri(sx * x, sy * y, in, sx * (x + cos(a0) * size), sy * (y + sin(a0) * size), out, sx * (x + cos(a1) * size), sy * (y + sin(a1) * size), out);
		}
	}

	/** The back every card of the roll shares: night blue, a golden frame, an eye that looks about. {@code heat} 0..1 = it is about to burst. */
	static void back(Pen p, float w, float h, float t, float heat) {
		float x = -w / 2, y = -h / 2;
		p.rect(x + 1, y + 1, w - 2, h - 2, 0xFF0B0920);
		p.clip(x + 1, y + 1, w - 2, h - 2);
		p.grad(x, y, w, h, 0xFF1B1442, 0xFF0A1430);
		// every aura's color drifts through the dark of it, so the back gives nothing away
		for (int i = 0; i < 5; i++) p.oval(w * 0.34f * sin(t * 0.4f + i * 1.3f), h * 0.38f * cos(t * 0.33f + i * 2.1f), w * 0.46f, h * 0.3f, argb(0.42f, hue(t * 0.05f + i / 5f, 0.15f)), argb(0, 0x1B1442));
		// the weave
		for (float d = -h; d < w + h; d += 13) {
			int c = argb(0.13f, 0xFFE9A8);
			p.line(x + d, y, x + d + h, y + h, 0.7f, c, c);
			p.line(x + d, y + h, x + d + h, y, 0.7f, c, c);
		}
		// a sheen passing over
		float s = x - h * 0.5f + frac(t * 0.22f) * (w + h) * 1.5f;
		p.quad(s - 13, y, argb(0, 0xFFFFFF), s - 13 - h * 0.35f, y + h, argb(0, 0xFFFFFF), s - h * 0.35f, y + h, argb(0.26f, 0xFFFFFF), s, y, argb(0.26f, 0xFFFFFF));
		p.quad(s, y, argb(0.26f, 0xFFFFFF), s - h * 0.35f, y + h, argb(0.26f, 0xFFFFFF), s + 13 - h * 0.35f, y + h, argb(0, 0xFFFFFF), s + 13, y, argb(0, 0xFFFFFF));
		int gold = 0xFFD98A;
		for (int i = 0; i < 2; i++) {
			float m = 5 + i * 3, a = i == 0 ? 0.95f : 0.45f;
			p.rect(x + m, y + m, w - 2 * m, 1, argb(a, gold));
			p.rect(x + m, y + h - m - 1, w - 2 * m, 1, argb(a, gold));
			p.rect(x + m, y + m, 1, h - 2 * m, argb(a, gold));
			p.rect(x + w - m - 1, y + m, 1, h - 2 * m, argb(a, gold));
		}
		for (int sx = -1; sx <= 1; sx += 2) for (int sy = -1; sy <= 1; sy += 2) {
			p.disc(sx * (w / 2 - 13), sy * (h / 2 - 13), 7, argb(0.5f, gold), argb(0, gold));
			p.star(sx * (w / 2 - 13), sy * (h / 2 - 13), 5 + sin(t * 2 + sx + sy * 2), argb(1, 0xFFF3CF));
		}
		// the sigil: sun rays, a ring, the eye
		float r = w * 0.27f;
		for (int i = 0; i < 16; i++) {
			float a = TAU * i / 16 + t * 0.22f, l = r * (i % 2 == 0 ? 1.55f : 1.3f);
			p.tri(cos(a - 0.1f) * r * 1.06f, sin(a - 0.1f) * r * 1.06f, argb(0.95f, gold), cos(a + 0.1f) * r * 1.06f, sin(a + 0.1f) * r * 1.06f, argb(0.95f, gold), cos(a) * l, sin(a) * l, argb(0.5f, gold));
		}
		p.disc(0, 0, r, 0xFF130E33, 0xFF0B0920);
		p.ring(0, 0, r, 1.4f, argb(1, gold));
		float blink = frac(t * 0.23f) > 0.965f ? 0.12f : 1, open = (0.5f + 0.12f * heat) * blink, lookX = r * 0.2f * sin(t * 0.8f) * (1 - heat), lookY = r * 0.08f * sin(t * 1.1f);
		float lx = -r * 0.84f, ly = 0;
		for (int i = 1; i <= 16; i++) {
			float u = i / 16f, nx = -r * 0.84f + r * 1.68f * u, ny = sin(u * (float) Math.PI) * r * open;
			p.quad(lx, -ly, argb(1, 0xFFF6E0), lx, ly, argb(1, 0xE8D8C0), nx, ny, argb(1, 0xE8D8C0), nx, -ny, argb(1, 0xFFF6E0));
			p.line(lx, -ly, nx, -ny, 1, argb(1, gold), argb(1, gold));
			p.line(lx, ly, nx, ny, 1, argb(1, gold), argb(1, gold));
			lx = nx;
			ly = ny;
		}
		if (blink == 1) {
			float iris = r * 0.42f;
			p.disc(lookX, lookY, iris, argb(1, hue(t * 0.12f, 0.45f)), argb(1, mix(hue(t * 0.12f, 0), 0x130E33, 0.35f)));
			p.oval(lookX, lookY, iris * (0.22f + 0.4f * heat), iris * 0.62f, 0xFF080512, 0xFF080512);
			p.disc(lookX - iris * 0.35f, lookY - iris * 0.35f, iris * 0.2f, 0xFFFFFFFF, 0xC0FFFFFF);
		}
		// light breaking out along cracks
		if (heat > 0) {
			for (int i = 0; i < 9; i++) {
				float a = TAU * i / 9 + 0.3f, reach = h * 0.75f * clamp(heat * 1.5f - 0.08f * (i % 4)), px0 = cos(a) * r * 0.2f, py0 = sin(a) * r * 0.2f;
				for (int k = 1; k <= 6; k++) {
					float d = reach * k / 6, b = a + (rnd(i * 9 + k, 3) - 0.5f) * 0.4f, nx = cos(b) * d, ny = sin(b) * d;
					p.line(px0, py0, nx, ny, 7 * heat, argb(0.35f * heat, 0xFFF3C8), argb(0.3f * heat, 0xFFF3C8));
					p.line(px0, py0, nx, ny, 0.8f + 1.6f * heat, argb(clamp(heat * 1.6f), 0xFFFFFF), argb(clamp(heat * 1.4f), 0xFFFFFF));
					px0 = nx;
					py0 = ny;
				}
			}
			p.rect(x, y, w, h, argb(0.55f * heat * heat, 0xFFFBE8));
		}
		p.free();
		border(p, w, h, mix(gold, 0xFFFFFF, heat), t, 0.5f + 0.5f * heat);
	}

	/** Rays turning round the middle, from {@code from} out to {@code to}. */
	static void rays(Pen p, float from, float to, float t, int count, int rgb, float a) {
		for (int l = 0; l < 2; l++) for (int i = 0; i < count; i++) {
			float b = TAU * i / count + t * (l == 0 ? 0.35f : -0.24f) + l * 0.17f, wide = TAU / count * (0.16f + 0.14f * sin(t * 2.1f + i * 1.7f + l)), far = to * (0.7f + 0.3f * rnd(i, l));
			int c = argb(a, rgb), o = argb(0, rgb);
			p.quad(cos(b - wide) * from, sin(b - wide) * from, c, cos(b + wide) * from, sin(b + wide) * from, c, cos(b + wide) * far, sin(b + wide) * far, o, cos(b - wide) * far, sin(b - wide) * far, o);
		}
	}

	/** Sparks thrown out of a point, {@code age} seconds ago; they slow down, sink and go out. */
	static void sparks(Pen p, int count, float speed, float age, float life, int rgb, int seed) {
		if (age <= 0 || age >= life * 1.3f) return;
		for (int i = 0; i < count; i++) {
			float mine = life * (0.6f + 0.7f * rnd(i, seed)), u = age / mine;
			if (u >= 1) continue;
			float a = TAU * rnd(i, seed + 1), v = speed * (0.25f + 0.75f * rnd(i, seed + 2)), k = 3.2f, d = v * (1 - (float) Math.exp(-k * age)) / k, e = v * (1 - (float) Math.exp(-k * Math.max(0, age - 0.045f))) / k;
			float fall = 26 * age * age, sx = cos(a) * d, sy = sin(a) * d + fall, ox = cos(a) * e, oy = sin(a) * e + 26 * (age - 0.045f) * (age - 0.045f), s = 0.8f + 1.8f * rnd(i, seed + 3);
			int c = i % 4 == 0 ? 0xFFFFFF : i % 4 == 1 ? mix(rgb, 0xFFFFFF, 0.5f) : rgb;
			p.line(ox, oy, sx, sy, s * (1 - u) + 0.5f, argb(0, c), argb(1 - u * u, c));
			if (i % 5 == 0) p.star(sx, sy, 5 * (1 - u) * (0.6f + 0.4f * sin(age * 22 + i)), argb(1 - u, 0xFFFFFF));
		}
	}

	/** Scatter of paper-thin shards: the light coming off the card when it shows its face. */
	static void shards(Pen p, int count, float w, float h, float age, int rgb, int seed) {
		float life = 1.1f;
		if (age <= 0 || age >= life) return;
		for (int i = 0; i < count; i++) {
			float bx = (rnd(i, seed) - 0.5f) * w, by = (rnd(i, seed + 1) - 0.5f) * h, d = 1 - (float) Math.exp(-3.5f * age), far = 1 + d * (1.2f + 1.8f * rnd(i, seed + 2)), u = age / life, a = age * (4 + 7 * rnd(i, seed + 3)) + i, s = (3 + 6 * rnd(i, seed + 4)) * (1 - 0.5f * u), flat = Math.abs(cos(age * 9 + i));
			float x = bx * far, y = by * far + 34 * age * age, f = 1 - u * u;
			int c = mix(0xFFFFFF, rgb, rnd(i, seed + 5) * 0.8f);
			p.tri(x + cos(a) * s, y + sin(a) * s * flat, argb(f, c), x + cos(a + 2.2f) * s, y + sin(a + 2.2f) * s * flat, argb(f * 0.85f, c), x + cos(a + 4) * s * 0.7f, y + sin(a + 4) * s * 0.7f * flat, argb(f * 0.6f, 0xFFFFFF));
		}
	}

}
