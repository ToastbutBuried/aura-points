package com.toast.aurapoints.client;

/**
 * CLIENT ONLY. The moving pictures of the aura cards: one living scene per aura, the card's back, its border, and the light
 * of the roll. Everything is a function of the time, so nothing is kept between frames. All of it is
 * pixel art on a {@link PixelCanvas} (5.92.0), without a single Minecraft class.
 */
final class CardArt {

	private CardArt() {
	}

	/** The pictures. The last three belong to branches that look nothing like their aura. */
	enum Scene { SHADOW, WATER, FIRE, WIND, FROST, VERDANT, THUNDER, RESONANCE, EARTH, LIGHT, BLOOD, MAGE, GRAVITY, CLOCK, BONES, ELEMENTS }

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
			case "dune": case "glass": return Scene.EARTH;
			case "shepherd": case "poltergeist": return Scene.BONES;
			default:
		}
		if ("sand".equalsIgnoreCase(aura)) return Scene.EARTH; // the same strata, in its own colors
		if ("spirit".equalsIgnoreCase(aura)) return Scene.BONES; // the graveyard, in its own colors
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
	// The scenes
	// ---------------------------------------------------------------

	/**
	 * Draws a scene into a frame. {@code t} = seconds, {@code px} = how many units one "pixel" of the picture is (1 on a card,
	 * more when it fills the screen), {@code calm} = no flashes.
	 */
	static void scene(PixelCanvas p, Scene s, int rgb, float x, float y, float w, float h, float t, float px, boolean calm) {
		paint(p, s, rgb, x, y, w, h, t, px, calm);
		if (s != Scene.ELEMENTS) p.reduce(palette(s, rgb), 15);
	}

	/** The few colors a scene is made of. */
	private static int[] palette(Scene s, int rgb) {
		int hot = hot(rgb);
		return switch (s) {
			case SHADOW -> new int[]{0x050209, 0x0B0615, dark(rgb, 0.8f), dark(rgb, 0.65f), dark(rgb, 0.5f), dark(rgb, 0.3f), rgb, mix(rgb, 0xFFFFFF, 0.45f), 0xF6E4FF};
			case FIRE -> new int[]{dark(rgb, 0.9f), dark(rgb, 0.78f), dark(rgb, 0.65f), dark(rgb, 0.5f), mix(rgb, 0x6A0A10, 0.5f), rgb, mix(rgb, hot, 0.5f), hot, 0xFFFBE0};
			case CLOCK -> new int[]{dark(rgb, 0.92f), dark(rgb, 0.84f), dark(rgb, 0.74f), dark(rgb, 0.62f), dark(rgb, 0.5f), dark(rgb, 0.38f), dark(rgb, 0.22f), rgb, hot, 0xFFF3CF, 0xFFFFFF};
			case WATER -> new int[]{dark(rgb, 0.8f), dark(rgb, 0.66f), dark(rgb, 0.5f), dark(rgb, 0.36f), dark(rgb, 0.2f), rgb, mix(rgb, 0xFFFFFF, 0.25f), mix(rgb, 0xFFFFFF, 0.5f), 0xDDF6FF, 0xFFB04A, 0xC8622A};
			case WIND -> new int[]{mix(rgb, 0x2F7ECB, 0.85f), mix(rgb, 0x4E9BDD, 0.8f), mix(rgb, 0x6DB4E8, 0.75f), mix(rgb, 0x93CDF2, 0.7f), 0xB9D9EC, 0xDCEFFA, 0xFFFFFF, 0x5B8FB8};
			case FROST -> new int[]{0x0A1230, 0x122048, 0x1C3363, mix(rgb, 0x274C86, 0.9f), mix(rgb, 0x2E6FA8, 0.8f), 0x1F6E78, 0x37A894, 0x6FE6C4, 0x5A5FB8, mix(rgb, 0x3C86C4, 0.4f), rgb, mix(rgb, 0xFFFFFF, 0.55f), 0xFFFFFF};
			case VERDANT -> new int[]{dark(rgb, 0.82f), dark(rgb, 0.68f), dark(rgb, 0.52f), dark(rgb, 0.36f), dark(rgb, 0.18f), rgb, mix(rgb, 0xFFF3A0, 0.35f), mix(rgb, 0xFFF3A0, 0.6f), 0xF4F7B8, 0xFFD23E, 0x9E2A5E, 0xD2447F, 0xFF8FC0, 0xFFD0E4};
			case THUNDER -> new int[]{0x0B0C20, 0x14152F, 0x1F2142, 0x2C2F56, 0x3D416E, 0x565B8C, dark(rgb, 0.45f), rgb, 0xFFF6B0, 0xFFFFFF, 0x7F8CC0};
			case RESONANCE -> new int[]{0x050E16, 0x0A1A26, mix(0x07202B, rgb, 0.25f), mix(0x07202B, rgb, 0.45f), mix(rgb, 0x2FE6E0, 0.2f), mix(rgb, 0x2FE6E0, 0.5f), mix(rgb, 0x9FFFF8, 0.6f), 0xFFFFFF};
			case EARTH -> new int[]{0x1C120C, dark(rgb, 0.68f), dark(rgb, 0.52f), dark(rgb, 0.34f), dark(rgb, 0.14f), rgb, mix(rgb, 0xFFCF8A, 0.35f), mix(rgb, 0xFFCF8A, 0.65f), 0xFFDDA0, 0xFFF0C8, 0x4C7A30, 0x7FB24A, 0xD8581E, 0xFFB040};
			case LIGHT -> new int[]{mix(rgb, 0x8A4A2A, 0.75f), mix(rgb, 0xA85E2C, 0.7f), mix(rgb, 0xC8782E, 0.7f), mix(rgb, 0xE8963A, 0.7f), mix(rgb, 0xF2B04E, 0.6f), rgb, 0xFFF6D6, 0xFFFFFF};
			case BLOOD -> new int[]{dark(rgb, 0.86f), dark(rgb, 0.72f), dark(rgb, 0.58f), dark(rgb, 0.42f), dark(rgb, 0.24f), rgb, mix(rgb, 0xFF3A3A, 0.6f), 0xFF7A5A, 0xFFC0B0};
			case MAGE -> new int[]{0x0C0A2A, 0x171344, dark(rgb, 0.68f), dark(rgb, 0.54f), dark(rgb, 0.4f), dark(rgb, 0.24f), 0x7A3A9A, rgb, hot, 0xFFFFFF, 0x7FE8FF, 0xFF8AE0, 0xFFE27A};
			case GRAVITY -> new int[]{0x0B0716, 0x160E28, 0x24163C, 0x3A1F52, 0x5E2A66, 0x4A4560, 0x6E6884, 0x9A93AC, 0xC9C2D4, 0xB8246E, rgb, mix(rgb, 0xFFFFFF, 0.5f), 0xFFF4F2};
			case BONES -> new int[]{0x050C0A, 0x0B1914, 0x13271F, dark(rgb, 0.62f), dark(rgb, 0.45f), 0x2F443B, 0x4A6257, mix(rgb, 0x8AFFC8, 0.3f), mix(rgb, 0x8AFFC8, 0.65f), 0xC8EBD6, 0xF4FFF9};
			case ELEMENTS -> new int[]{rgb};
		};
	}

	private static void paint(PixelCanvas p, Scene s, int rgb, float x, float y, float w, float h, float t, float px, boolean calm) {
		switch (s) {
			case SHADOW -> shadow(p, rgb, x, y, w, h, t, px);
			case WATER -> water(p, rgb, x, y, w, h, t, px);
			case FIRE -> fire(p, rgb, x, y, w, h, t, px);
			case WIND -> wind(p, rgb, x, y, w, h, t, px);
			case FROST -> frost(p, rgb, x, y, w, h, t, px);
			case VERDANT -> verdant(p, rgb, x, y, w, h, t, px);
			case THUNDER -> thunder(p, rgb, x, y, w, h, t, px, calm);
			case GRAVITY -> gravity(p, rgb, x, y, w, h, t, px);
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

	private static final String[] EYE = {"ab....", ".bcbb.", "..bccb", "...bba"}, EYE_SHUT = {"......", "aa....", "..aaa.", "......"};

	private static void shadow(PixelCanvas p, int rgb, float x, float y, float w, float h, float t, float px) {
		p.grad(x, y, w, h, 0xFF000000 | dark(rgb, 0.6f), 0xFF06030C);
		float cx = x + w / 2, cy = y + h * 0.44f, r = h * 0.33f;
		// a violet eclipse, its burning rim licking outwards
		p.disc(cx, cy, r * 2.2f, argb(0.85f, dark(rgb, 0.15f)), argb(0, rgb));
		corona(p, cx, cy, r, 0.42f, t, 11, 0xF6E4FF, mix(rgb, 0xFFFFFF, 0.45f), rgb);
		p.disc(cx, cy, r, 0xFF050209, 0xFF050209);
		// eyes that open in the dark, look about and close
		for (int i = 0; i < 4; i++) {
			float life = t * 0.32f + i * 0.27f, u = frac(life);
			int seed = i * 31 + (int) Math.floor(life), big = big(p, px);
			if (u > 0.8f) continue;
			boolean shut = u < 0.06f || u > 0.74f || Math.abs(u - 0.42f) < 0.025f;
			float ex = x + w * (rnd(seed, 1) < 0.5f ? 0.11f + 0.09f * rnd(seed, 2) : 0.8f + 0.09f * rnd(seed, 2)), ey = y + h * (0.16f + 0.5f * rnd(seed, 3));
			for (int side = -1; side <= 1; side += 2) p.sprite(ex + side * 4 * px, ey, shut ? EYE_SHUT : EYE, big, side > 0, 1, rgb, mix(rgb, 0xFFFFFF, 0.45f), 0xF6E4FF);
		}
		// smoke rolling along the ground
		for (int i = 0; i < 16; i++) {
			float u = frac(rnd(i, 4) + t * (0.03f + 0.04f * rnd(i, 5)) * (i % 2 == 0 ? 1 : -1)), sx = x + (u * 1.4f - 0.2f) * w, sy = y + h * (0.9f + 0.14f * rnd(i, 6)) + 2 * px * sin(t * 0.9f + i);
			int c = argb(1, i % 3 == 0 ? dark(rgb, 0.62f) : i % 3 == 1 ? dark(rgb, 0.78f) : 0x08040F);
			p.oval(sx, sy, h * (0.2f + 0.14f * rnd(i, 7)), h * (0.1f + 0.07f * rnd(i, 8)), c, c);
		}
	}

	/** Fire round a disc, pixel by pixel: how far it reaches differs with the angle and the time. */
	private static void corona(PixelCanvas p, float cx, float cy, float r, float reach, float t, int tongues, int hot, int mid, int low) {
		float in = r / p.cell, mx = (cx - p.ox) / p.cell, my = (cy - p.oy) / p.cell;
		int far = (int) (in * (1 + reach) + 2);
		for (int j = (int) my - far; j <= my + far; j++) for (int i = (int) mx - far; i <= mx + far; i++) {
			float dx = i + 0.5f - mx, dy = j + 0.5f - my, d = (float) Math.sqrt(dx * dx + dy * dy) / in - 1;
			if (d < -0.1f || d > reach) continue;
			float a = (float) Math.atan2(dy, dx), swirl = a + d * 0.9f, n = 0.5f + 0.5f * sin(swirl * tongues + t * 1.3f + 1.4f * sin(swirl * 3 - t * 0.9f));
			float tall = reach * (0.22f + 0.78f * n * n * (0.6f + 0.4f * sin(swirl * 2 + t * 2.1f))), u = d / tall;
			if (u < 1) p.set(i, j, argb(1, u < 0.3f ? hot : u < 0.65f ? mid : low));
		}
	}

	/** How many canvas pixels a sprite's pixel is: 1, more when the picture is blown up. */
	private static int big(PixelCanvas p, float px) {
		return Math.max(1, Math.round(px / p.cell));
	}

	private static final String[][] FISH = {{"..aaa...c", ".aaaaa.cc", "adaaaacc.", "bbbaaacc.", ".bbbb..cc", "........c"}, {"..aaa....", ".aaaaa.c.", "adaaaaccc", "bbbaaaccc", ".bbbb..c.", "........."}};
	private static final String[][] BUBBLE = {{"a"}, {".a.", "a.a", ".a."}, {".aaa.", "ab..a", "a...a", "a...a", ".aaa."}};

	private static void water(PixelCanvas p, int rgb, float x, float y, float w, float h, float t, float px) {
		p.grad(x, y, w, h, 0xFF000000 | mix(rgb, 0xFFFFFF, 0.25f), 0xFF000000 | dark(rgb, 0.75f));
		// light falling in from above
		for (int i = 0; i < 6; i++) {
			float a = x + w * (0.08f + 0.17f * i) + 5 * px * sin(t * 0.5f + i * 1.9f), b = a + h * (0.28f + 0.1f * sin(t * 0.4f + i)), g = 0.16f + 0.12f * sin(t * 0.9f + i * 2.4f), s = h * 0.06f;
			p.quad(a - s, y, argb(g + 0.12f, 0xE8FBFF), a + s, y, argb(g + 0.12f, 0xE8FBFF), b + s * 3.2f, y + h, argb(0, 0xE8FBFF), b - s * 2, y + h, argb(0, 0xE8FBFF));
		}
		// little fish, their tails beating
		for (int i = 0; i < 3; i++) {
			float dir = i % 2 == 0 ? 1 : -1, u = frac(t * 0.07f * (1 + 0.3f * i) + i * 0.37f), fx = dir > 0 ? x + (u * 1.3f - 0.15f) * w : x + (1.15f - u * 1.3f) * w, fy = y + h * (0.3f + 0.17f * i) + 2.5f * px * sin(t * 1.7f + i * 2);
			boolean beat = frac(t * 2.5f + i * 0.3f) < 0.5f;
			if (i == 1) p.sprite(fx, fy, FISH[beat ? 0 : 1], big(p, px), dir > 0, 1, 0xFFB04A, 0xDDF6FF, 0xC8622A, dark(rgb, 0.8f));
			else p.sprite(fx, fy, FISH[beat ? 0 : 1], big(p, px), dir > 0, 1, mix(rgb, 0xFFFFFF, 0.5f), 0xDDF6FF, mix(rgb, 0xFFFFFF, 0.25f), dark(rgb, 0.8f));
		}
		for (int i = 0; i < 16; i++) {
			float u = frac(rnd(i, 1) + t * (0.1f + 0.14f * rnd(i, 2))), bx = x + w * rnd(i, 4) + 3 * px * sin(t * 2 + i * 1.7f), by = y + h * (1.06f - 1.12f * u);
			p.sprite(bx, by, BUBBLE[(int) (rnd(i, 3) * 2.99f)], big(p, px), false, 1, 0xDDF6FF, 0xFFFFFF);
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

	private static void fire(PixelCanvas p, int rgb, float x, float y, float w, float h, float t, float px) {
		p.grad(x, y, w, h, 0xFF000000 | dark(rgb, 0.88f), 0xFF000000 | dark(rgb, 0.45f));
		p.oval(x + w / 2, y + h, w * 0.75f, h * (0.92f + 0.05f * sin(t * 5)), argb(0.8f, dark(rgb, 0.25f)), argb(0, rgb));
		int hot = hot(rgb), deep = mix(rgb, 0x6A0A10, 0.5f);
		// four walls of flame, the hottest in front; each flame is a stack of pixel rows
		for (int l = 0; l < 4; l++) {
			int n = 8 - l % 2, c = argb(1, l == 0 ? deep : l == 1 ? rgb : l == 2 ? hot : 0xFFFBE0);
			for (int i = 0; i <= n; i++) {
				float lick = 0.5f + 0.28f * sin(t * (4.2f + l) + i * 2.1f + l) + 0.22f * sin(t * (7.3f + l) + i * 4.7f);
				float fx = x + w * i / n + 2 * px * sin(t * 1.3f + i * 2 + l), half = w / n * (0.66f - 0.09f * l), tall = h * (0.86f - 0.2f * l) * (0.5f + 0.5f * lick), lean = 6 * px * sin(t * 2.6f + i * 1.3f + l);
				int bottom = p.row(y + h), top = p.row(y + h - tall);
				for (int j = top; j < bottom; j++) {
					float v = 1 - (j - top + 0.5f) / (bottom - top), wide = half * (float) Math.pow(1 - v, 0.8f) * (1 + 0.25f * sin(v * 5 + i)), mid = fx + lean * v * v + 1.6f * px * v * sin(v * 7 - t * 9 + i * 2);
					p.span(j, mid - wide, mid + wide, c);
				}
			}
		}
		int big = big(p, px);
		for (int i = 0; i < 26; i++) {
			float u = frac(rnd(i, 1) + t * (0.25f + 0.35f * rnd(i, 2))), ex = x + w * rnd(i, 3) + 5 * px * sin(t * 2.2f + i * 1.9f) * u, ey = y + h * (0.95f - u);
			if (u > 0.9f) continue;
			int s = big * (rnd(i, 4) > 0.6f && u < 0.5f ? 2 : 1);
			p.block(p.col(ex), p.row(ey), s, s, argb(1, u < 0.35f ? 0xFFFBE0 : u < 0.65f ? hot : rgb));
		}
	}

	private static final String[][] FEATHER = {{".......aa", ".....aaab", "...aaacb.", "..aacbb..", ".aacbb...", ".cbb.....", "c........"}, {".........", ".aaaaa...", "aaaaaaaa.", "ccccccccc", ".bbbbbb..", "........."}};

	private static void wind(PixelCanvas p, int rgb, float x, float y, float w, float h, float t, float px) {
		p.grad(x, y, w, h, 0xFF000000 | mix(rgb, 0x2F7ECB, 0.85f), 0xFF000000 | mix(rgb, 0x93CDF2, 0.7f));
		// clouds of blocks, like the ones over the world
		for (int i = 0; i < 4; i++) {
			float u = frac(rnd(i, 1) + t * (0.025f + 0.012f * i)), cx = x + (u * 1.5f - 0.25f) * w, cy = y + h * (0.2f + 0.21f * i), b = 4 * px;
			for (int l = 0; l < 3; l++) for (int k = -3; k <= 3; k++) {
				int tall = Math.max(0, 3 - Math.abs(k) + (int) (rnd(i * 7 + k, 2) * 2 - 0.6f));
				if (tall == 0) continue;
				// shade below, light on top
				if (l == 0) p.rect(cx + k * b, cy, b, b * 0.75f, 0xFFB9D9EC);
				else if (l == 1) p.rect(cx + k * b, cy - b * 0.5f * tall, b, b * 0.5f * tall, 0xFFDCEFFA);
				else p.rect(cx + k * b, cy - b * 0.5f * tall, b, b * 0.5f * tall - (tall > 1 ? px : 0), 0xFFFFFFFF);
			}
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
				if (last >= 0 && f > 0.12f) p.line(lx, ly, gx, yy, (f > 0.7f ? 2 : 1) * px, argb(1, f > 0.4f ? 0xFFFFFF : 0xDCEFFA), argb(1, f > 0.4f ? 0xFFFFFF : 0xDCEFFA));
				last = k;
				lx = gx;
				ly = yy;
			}
		}
		// feathers tumbling by
		for (int i = 0; i < 5; i++) {
			float u = frac(rnd(i, 6) + t * (0.12f + 0.06f * rnd(i, 7))), fx = x + (u * 1.3f - 0.15f) * w, fy = y + h * (0.2f + 0.65f * rnd(i, 8)) + h * 0.1f * sin(u * 9 + i);
			int turn = (int) Math.floor(t * 2.2f + i) & 3;
			p.sprite(fx, fy, FEATHER[turn % 2], big(p, px), turn > 1, 1, 0xFFFFFF, 0xDCEFFA, 0x5B8FB8);
		}
	}

	private static final String[] FLAKE = {"a.a.a", ".aaa.", "aaaaa", ".aaa.", "a.a.a"}, FLAKE_BIG = {"...a...", ".a.a.a.", "..aaa..", "aaa.aaa", "..aaa..", ".a.a.a.", "...a..."};

	private static void frost(PixelCanvas p, int rgb, float x, float y, float w, float h, float t, float px) {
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
			float near = rnd(i, 4), u = frac(rnd(i, 5) + t * (0.06f + 0.1f * near)), fx = x + w * frac(rnd(i, 6) + 0.05f * sin(t * 0.7f + i)), fy = y + h * (u * 1.15f - 0.08f), r = (0.8f + 2.8f * near * near) * px;
			if (r < 1.7f * px) p.rect(fx, fy, px * (near > 0.4f ? 2 : 1), px * (near > 0.4f ? 2 : 1), 0xFFFFFFFF);
			else p.sprite(fx, fy, r < 2.7f * px ? FLAKE : FLAKE_BIG, big(p, px), false, 1, 0xFFFFFF);
		}
	}

	private static float aurora(float ax, float t, int l, float px) {
		return 5 * px * sin(ax / px * 0.06f + t * 0.6f + l * 3) + 3 * px * sin(ax / px * 0.13f - t * 0.8f);
	}

	private static final String[] LEAF = {".aa..", "aaaab", "cbbb."};
	/** Closed, half open, open. */
	private static final String[][] LOTUS = {
			{".................", ".................", "........a........", ".......aba.......", ".......aba.......", "......abbba......", "......abcba......", "......bbcbb......", "......bcccb......", ".......ccc.......", "....gffecefffg...", "......ggggg......"},
			{".................", "........a........", ".......aba.......", "....a..aba..a....", "....ab.aba.ba....", "....abbbbbbba....", "....bbcbbbcbb....", "....ecbcbcbce....", ".....ccbdbcc.....", "......ecdce......", "...gffeecceefffg.", ".....ggggggg....."},
			{"........a........", ".......aba.......", "...a...aba...a...", "...ab.abbba.ba...", "a..abbabbbabba..a", "ab.bbbbabbabbb.ba", ".abbcbbbbbbcbbba.", ".bbbccbdddbccbbb.", "..ecbbcdddcbbce..", "....eecccccee....", "..gffffeeeffffg..", "....ggggggggg...."}};

	private static void verdant(PixelCanvas p, int rgb, float x, float y, float w, float h, float t, float px) {
		p.grad(x, y, w, h, 0xFF000000 | mix(rgb, 0xFFF3A0, 0.45f), 0xFF000000 | dark(rgb, 0.72f));
		p.disc(x + w * 0.72f, y + h * 0.1f, h * 0.75f, argb(0.65f, 0xFFF8C0), argb(0, 0xFFF8C0));
		// hills of leaves
		for (int i = 0; i < 12; i++) {
			float r = h * (0.2f + 0.08f * rnd(i, 1));
			p.oval(x + w * i / 11 + 1.2f * px * sin(t * 0.8f + i), y + h * (0.98f + 0.06f * rnd(i, 2)), r * 1.25f, r, argb(1, dark(rgb, 0.82f)), argb(1, dark(rgb, 0.82f)));
			p.oval(x + w * i / 11 + 1.2f * px * sin(t * 0.8f + i), y + h * (0.98f + 0.06f * rnd(i, 2)) + 1.5f * px, r * 1.25f, r, argb(1, dark(rgb, 0.36f + 0.16f * (i % 2))), argb(1, dark(rgb, 0.52f + 0.16f * (i % 2))));
		}
		// vines hanging in from the top corners, leaves swaying
		for (int v = 0; v < 4; v++) {
			float side = v % 2 == 0 ? 0 : 1, sx = x + w * (side == 0 ? 0.03f + 0.11f * (v / 2) : 0.97f - 0.11f * (v / 2)), len = h * (0.82f - 0.3f * (v / 2)), lx = sx, ly = y - 1;
			int n = 9;
			for (int k = 1; k <= n; k++) {
				float u = k / (float) n, vx = sx + (side == 0 ? 1 : -1) * 4 * px * sin(u * 5 + v) + 5 * px * u * u * sin(t * 1.1f + v * 1.7f), vy = y + len * u;
				p.line(lx, ly, vx, vy, 2 * px, argb(1, dark(rgb, 0.68f)), argb(1, dark(rgb, 0.52f)));
				p.sprite(vx + (k % 2 == 0 ? 2.5f : -2.5f) * px, vy + (sin(t * 1.8f + k + v) > 0 ? px : 0), LEAF, big(p, px), k % 2 != 0, 1, rgb, dark(rgb, 0.36f), dark(rgb, 0.68f));
				lx = vx;
				ly = vy;
			}
		}
		// a flower that opens and closes
		int open = Math.round(1 + 1.2f * sin(t * 0.9f));
		open = Math.max(0, Math.min(2, open));
		p.sprite(x + w * 0.5f, y + h * 0.84f, LOTUS[open], big(p, px), false, 1, 0xFFD0E4, 0xFF8FC0, 0xD2447F, 0xFFD23E, 0x9E2A5E, dark(rgb, 0.18f), dark(rgb, 0.52f));
		// fireflies
		for (int i = 0; i < 14; i++) {
			float gx = x + w * frac(rnd(i, 4) + 0.08f * sin(t * 0.5f + i * 2)), gy = y + h * (0.15f + 0.7f * rnd(i, 5)) + 5 * px * sin(t * 0.8f + i * 1.3f), g = clamp(0.5f + 0.6f * sin(t * 2.1f + i * 2.4f));
			if (g < 0.25f) continue;
			if (g > 0.6f) p.star(gx, gy, 2.6f * px, 0xFFF4F7B8);
			p.rect(gx, gy, px, px, argb(1, g > 0.6f ? 0xFFFFFF : 0xFFD23E));
		}
	}

	private static void thunder(PixelCanvas p, int rgb, float x, float y, float w, float h, float t, float px, boolean calm) {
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
			for (int l = 0; l < 3; l++) for (int k = 1; k <= n; k++) {
				if (k == 1) {
					lx = bx;
					ly = y + h * 0.1f;
				}
				float nx = bx + (rnd(seed, k + 10) - 0.5f) * w * 0.2f * Math.min(1, k * 0.5f), ny = y + h * (0.1f + 0.86f * k / n);
				int c = argb(on, l == 0 ? dark(rgb, 0.45f) : l == 1 ? rgb : 0xFFFFFF);
				p.line(lx, ly, nx, ny, (5 - 2 * l) * px, c, c);
				// a side branch
				if (l == 1 && (k == 3 || k == 6)) {
					float d = rnd(seed, k + 30) < 0.5f ? -1 : 1, mx = nx + d * w * 0.1f, my = ny + h * 0.1f;
					p.line(nx, ny, mx, my, 1.1f * px, argb(on, 0xFFF6B0), argb(on * 0.8f, 0xFFF6B0));
					p.line(mx, my, mx + d * w * 0.04f, my + h * 0.13f, 0.9f * px, argb(on * 0.8f, 0xFFF6B0), argb(0, rgb));
				}
				lx = nx;
				ly = ny;
			}
			p.oval(lx, y + h, h * 0.34f, h * 0.13f, argb(on, 0xFFF6B0), argb(0.5f * on, dark(rgb, 0.45f)));
		}
		if (!calm) p.rect(x, y, w, h, argb(0.22f * flash, 0x8A90D0));
		// the cloud bank, lit from inside
		for (int l = 0; l < 2; l++) for (int i = 0; i < 10; i++) {
			float cx = x + w * frac(i / 10f + t * 0.018f * (l + 1)) * 1.2f - w * 0.1f, r = h * (0.16f + 0.09f * rnd(i, l));
			int c = mix(l == 0 ? 0x2C2F56 : 0x3D416E, 0xB8BCE8, 0.5f * flash * rnd(i, 9)), low = 0x1F2142;
			p.oval(cx, y + h * (0.05f + 0.07f * (1 - l)), r * 1.5f, r, argb(1, low), argb(1, low));
			p.oval(cx, y + h * (0.05f + 0.07f * (1 - l)) - 1.5f * px, r * 1.5f, r, argb(1, c), argb(1, c));
		}
		for (int i = 0; i < 22; i++) {
			float u = frac(rnd(i, 3) + t * (1.1f + 0.5f * rnd(i, 4))), rx = x + w * rnd(i, 5) - u * 5 * px, ry = y + h * u * 1.1f;
			p.line(rx, ry, rx - 1.1f * px, ry + 4 * px, px, argb(1, 0x3D416E), argb(1, 0x7F8CC0));
		}
		// static jumping over the ground
		for (int i = 0; i < 5; i++) {
			int seed = (int) Math.floor(t * 9) * 5 + i;
			float sx = x + w * rnd(seed, 6), sy = y + h * (0.86f + 0.12f * rnd(seed, 7));
			if (rnd(seed, 8) < 0.5f) p.star(sx, sy, (2 + 3.4f * rnd(seed, 9)) * px, argb(0.95f, hot(rgb)));
		}
	}

	private static void resonance(PixelCanvas p, int rgb, float x, float y, float w, float h, float t, float px) {
		p.grad(x, y, w, h, 0xFF06121C, 0xFF000000 | mix(0x07202B, rgb, 0.3f));
		float cx = x + w / 2, cy = y + h * 0.5f;
		int teal = mix(rgb, 0x2FE6E0, 0.45f);
		// the pulse lights every spore it passes
		for (int k = 0; k < 4; k++) {
			float u = frac(t * 0.42f + k / 4f), r = u * w * 0.75f;
			p.ring(cx, cy, r, (1 + 3.5f * (1 - u)) * px, argb(0.9f * (1 - u), teal));
			p.ring(cx, cy, r, px, argb(1 - u, 0xFFFFFF));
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

	/** Little islands that hang in the air: grass, soil, stone. */
	private static final String[][] ISLE = {
			{"...a.....a...a...", ".aaaaaaaaaaaaaaa.", "aabaabaaabaabaaba", "bccbccbcccbccbccb", ".cccdccccccdccce.", "..cdddcccddddde..", "...ddddddddeee...", "....dedddeeee....", "......ddeee......", ".......dee.......", "........e........"},
			{"..a....a....", ".aaaaaaaaaa.", "aabaaabaabab", "bccbccbccbce", ".cddcccddde.", "..ddddddee..", "...ddedee...", ".....dee....", "......e....."},
			{"..a..a..", "aaaaaaaa", "bcbbcbbe", ".cddcde.", "..ddee..", "...de..."}};

	private static void earth(PixelCanvas p, int rgb, float x, float y, float w, float h, float t, float px) {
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
			p.line(lx, ly, nx, ny, 3 * px, argb(0.35f + 0.65f * glow, 0xD8581E), argb(0.35f + 0.65f * glow, 0xD8581E));
			p.line(lx, ly, nx, ny, px, argb(1, glow > 0.5f ? 0xFFB040 : 0xD8581E), argb(1, glow > 0.5f ? 0xFFB040 : 0xD8581E));
			lx = nx;
			ly = ny;
		}
		// boulders that hang in the air, grit falling off them
		for (int i = 0; i < 6; i++) {
			float near = rnd(i, 31), bx = x + w * (0.08f + 0.168f * i), by = y + h * (0.3f + 0.36f * rnd(i, 32)) + 3.5f * px * sin(t * (0.8f + 0.3f * near) + i * 1.8f), r = (3.6f + 4.6f * near) * px;
			p.sprite(bx, by, ISLE[near > 0.6f ? 0 : near > 0.3f ? 1 : 2], big(p, px), i % 2 == 0, 1, 0x7FB24A, 0x4C7A30, rgb, dark(rgb, 0.34f), dark(rgb, 0.52f), 0x1C120C);
			for (int k = 0; k < 3; k++) {
				float u = frac(t * 0.7f + k / 3f + rnd(i, 33));
				p.rect(bx + (rnd(i, k + 50) - 0.5f) * r * 1.2f, by + r * 0.7f + u * h * 0.2f, px, px, argb(u < 0.75f ? 1 : 0, dark(rgb, 0.34f)));
			}
		}
	}

	private static void light(PixelCanvas p, int rgb, float x, float y, float w, float h, float t, float px) {
		p.grad(x, y, w, h, 0xFF000000 | mix(rgb, 0xE8963A, 0.55f), 0xFF000000 | mix(rgb, 0x8A4A2A, 0.6f));
		float cx = x + w / 2, cy = y + h * 0.46f, far = w * 0.9f;
		for (int l = 0; l < 2; l++) for (int i = 0; i < 12; i++) {
			float a = TAU * i / 12 + t * (l == 0 ? 0.16f : -0.1f) + l * 0.2f, wide = (0.1f + 0.05f * sin(t * 1.1f + i * 2.2f)) * (l == 0 ? 1 : 0.6f);
			p.tri(cx, cy, argb(0.6f, 0xFFFBEA), cx + cos(a - wide) * far, cy + sin(a - wide) * far, argb(0, rgb), cx + cos(a + wide) * far, cy + sin(a + wide) * far, argb(0, rgb));
		}
		p.disc(cx, cy, h * (0.5f + 0.03f * sin(t * 2)), argb(0.95f, 0xFFFFF4), argb(0, mix(rgb, 0xFFFFFF, 0.2f)));
		// the halo: two rings, one tilting round the other
		p.ring(cx, cy, h * 0.4f + px, px, argb(1, mix(rgb, 0xC8782E, 0.7f)));
		p.ring(cx, cy, h * 0.4f, 2 * px, argb(1, rgb));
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

	private static void blood(PixelCanvas p, int rgb, float x, float y, float w, float h, float t, float px) {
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
			int c = argb(1, rgb);
			p.rect(dx - w / 24 - 0.3f, y, w / 12 + 0.6f, h * 0.07f, c);
			p.rect(dx - r, y, r * 2, len, c);
			p.disc(dx, y + len, r, c, c);
			p.rect(dx - r * 0.5f, y + h * 0.05f, px, len - h * 0.04f, 0xFFFF7A5A);
			if (run > 0.45f) {
				float f = (run - 0.45f) / 0.55f, fy = y + len + f * f * h * 1.1f, s = r * 0.8f;
				p.disc(dx, fy, s, c, c);
				p.tri(dx - s * 0.85f, fy - s * 0.4f, c, dx + s * 0.85f, fy - s * 0.4f, c, dx, fy - s * 2.6f, c);
				p.rect(dx - s * 0.5f, fy - s * 0.4f, px, 2 * px, 0xFFFFC0B0);
			}
		}
	}

	private static void mage(PixelCanvas p, int rgb, float x, float y, float w, float h, float t, float px) {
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
	static void circle(PixelCanvas p, float cx, float cy, float r, float t, float px, int light, int rgb) {
		p.disc(cx, cy, r * 1.25f, argb(0.5f, rgb), argb(0, rgb));
		p.ring(cx, cy, r, 1.1f * px, argb(0.95f, light));
		p.ring(cx, cy, r * 0.78f, 0.7f * px, argb(0.85f, light));
		for (int l = 0; l < 2; l++) for (int i = 0; i < 3; i++) {
			float a = TAU * i / 3 + t * (l == 0 ? 0.5f : -0.5f) + l * TAU / 6, b = a + TAU / 3;
			p.line(cx + cos(a) * r * 0.78f, cy + sin(a) * r * 0.78f, cx + cos(b) * r * 0.78f, cy + sin(b) * r * 0.78f, px, argb(1, light), argb(1, light));
		}
		for (int i = 0; i < 12; i++) {
			float a = TAU * i / 12 - t * 0.35f, g = 0.4f + 0.6f * clamp(sin(t * 2.2f - i * TAU / 12)), gx = cx + cos(a) * r * 0.89f, gy = cy + sin(a) * r * 0.89f, s = 1.4f * px, dx = cos(a) * s, dy = sin(a) * s;
			p.line(gx - dx, gy - dy, gx + dx, gy + dy, 0.7f * px, argb(g, 0xFFFFFF), argb(g, 0xFFFFFF));
			if (i % 2 == 0) p.line(gx - dy, gy + dx, gx + dy, gy - dx, 0.6f * px, argb(g, 0xFFFFFF), argb(g, 0xFFFFFF));
		}
	}

	private static void clock(PixelCanvas p, int rgb, float x, float y, float w, float h, float t, float px) {
		p.grad(x, y, w, h, 0xFF000000 | dark(rgb, 0.86f), 0xFF000000 | dark(rgb, 0.66f));
		float cx = x + w / 2, cy = y + h / 2, r = h * 0.43f;
		gear(p, x + w * 0.1f, y + h * 0.82f, h * 0.36f, 10, t * 0.5f, px, dark(rgb, 0.42f));
		gear(p, x + w * 0.92f, y + h * 0.2f, h * 0.42f, 12, -t * 0.42f, px, dark(rgb, 0.52f));
		gear(p, x + w * 0.87f, y + h * 0.95f, h * 0.24f, 8, t * 0.8f, px, dark(rgb, 0.3f));
		p.disc(cx, cy, r * 1.4f, argb(0.55f, rgb), argb(0, rgb));
		// the face: a dark edge, a golden rim with its light at the top
		p.disc(cx, cy, r + 1.5f * px, argb(1, dark(rgb, 0.86f)), argb(1, dark(rgb, 0.86f)));
		p.disc(cx, cy, r + px, argb(1, dark(rgb, 0.25f)), argb(1, dark(rgb, 0.25f)));
		p.disc(cx, cy - 0.5f * px, r + 0.5f * px, argb(1, hot(rgb)), argb(1, hot(rgb)));
		p.disc(cx, cy, r - px, argb(1, dark(rgb, 0.66f)), argb(1, dark(rgb, 0.86f)));
		for (int i = 0; i < 12; i++) {
			float a = TAU * i / 12, k = i % 3 == 0 ? 0.74f : 0.84f;
			p.line(cx + cos(a) * r * k, cy + sin(a) * r * k, cx + cos(a) * r * 0.92f, cy + sin(a) * r * 0.92f, (i % 3 == 0 ? 1.5f : 0.5f) * px, argb(1, 0xFFF3CF), argb(1, 0xFFF3CF));
		}
		// time runs, stops, and runs back; the big hand jumps from minute to minute
		float turn = t * 0.25f, way = (float) (Math.floor(turn) % 2 == 0 ? smooth(frac(turn) * 1.25f) : 1 - smooth(frac(turn) * 1.25f));
		float big = Math.round(way * 120) / 120f * TAU * 2 - TAU / 4, small = way * TAU / 3 - TAU / 4;
		for (int k = 4; k >= 1; k--) p.line(cx, cy, cx + cos(big - k * 0.12f) * r * 0.72f, cy + sin(big - k * 0.12f) * r * 0.72f, px, argb(0.12f * (5 - k), hot(rgb)), argb(0.12f * (5 - k), hot(rgb)));
		p.line(cx, cy, cx + cos(small) * r * 0.5f, cy + sin(small) * r * 0.5f, 2 * px, argb(1, hot(rgb)), argb(1, 0xFFF3CF));
		p.line(cx, cy, cx + cos(big) * r * 0.76f, cy + sin(big) * r * 0.76f, 1.5f * px, px, 0xFFFFFFFF, 0xFFFFFFFF);
		p.disc(cx, cy, 2.2f * px, argb(1, dark(rgb, 0.25f)), argb(1, dark(rgb, 0.25f)));
		p.disc(cx, cy, 1.2f * px, 0xFFFFFFFF, 0xFFFFFFFF);
		for (int i = 0; i < 18; i++) {
			float u = frac(rnd(i, 1) + t * 0.11f), a = u * TAU * 0.6f + i, d = h * (0.5f + 0.5f * rnd(i, 2));
			if (u < 0.15f || u > 0.85f) continue;
			int s = big(p, px) * (u > 0.35f && u < 0.65f ? 2 : 1);
			p.block(p.col(cx + cos(a) * d * 1.3f), p.row(cy + sin(a) * d), s, s, argb(1, s > big(p, px) ? 0xFFF3CF : hot(rgb)));
		}
	}

	private static void gear(PixelCanvas p, float cx, float cy, float r, int teeth, float turn, float px, int rgb) {
		int edge = dark(rgb, 0.55f), light = mix(rgb, 0xFFE9A8, 0.22f);
		// drawn twice: a dark one a pixel larger is its outline
		for (int o = 1; o >= 0; o--) {
			int c = argb(1, o == 1 ? edge : rgb);
			float more = o * px * 0.6f;
			for (int i = 0; i < teeth; i++) {
				float a = TAU * i / teeth + turn;
				p.line(cx + cos(a) * r * 0.75f, cy + sin(a) * r * 0.75f, cx + cos(a) * (r + more), cy + sin(a) * (r + more), r * 0.2f + 2 * more, c, c);
			}
			p.ring(cx, cy, r * 0.73f, r * 0.24f + 2 * more, c);
			for (int i = 0; i < 4; i++) {
				float a = TAU * i / 4 + turn;
				p.line(cx, cy, cx + cos(a) * r * 0.64f, cy + sin(a) * r * 0.64f, 2.2f * px + 2 * more, c, c);
			}
			p.disc(cx, cy, r * 0.22f + more, c, c);
		}
		p.ring(cx, cy, r * 0.83f, 0.5f * px, argb(1, light));
		p.disc(cx, cy, r * 0.1f, argb(1, edge), argb(1, edge));
	}

	/** Craters of the small moon: place on it (-1..1), size. */
	private static final float[][] HOLES = {{-0.45f, -0.3f, 0.24f}, {0.25f, -0.55f, 0.15f}, {0.5f, 0.05f, 0.2f}, {-0.1f, 0.48f, 0.27f}, {-0.68f, 0.28f, 0.13f}, {0.05f, -0.08f, 0.1f}};
	private static final String[] FALLER = {"..aa.....", ".aaaa..b.", "..aabbbb.", ".bbbbbb..", "b..bbbccc", "....cc...", "...cc...."};

	/** A small cracked moon, the ground coming loose under it, somebody falling the wrong way, and a meteor now and then. */
	private static void gravity(PixelCanvas p, int rgb, float x, float y, float w, float h, float t, float px) {
		p.grad(x, y, w, h, 0xFF0B0716, 0xFF5E2A66);
		for (int i = 0; i < 26; i++) {
			float a = 0.35f + 0.65f * clamp(0.5f + 0.5f * sin(t * (0.8f + rnd(i, 1)) + i));
			p.rect(x + w * rnd(i, 2), y + h * 0.8f * rnd(i, 3), px, px, argb(a, i % 4 == 0 ? rgb : 0xC9C2D4));
		}
		// the meteor, every seven seconds: down behind the moon, the glowing air in front of it
		float fall = frac(t / 7) * 7;
		if (fall < 1.5f) {
			float u = fall / 1.5f, mx = x + w * (0.02f + 0.42f * u), my = y + h * (-0.15f + 1.1f * u * u), dx = -w * 0.17f, dy = -h * (0.12f + 0.3f * u);
			p.line(mx, my, mx + dx, my + dy, 7 * px, px, argb(0.9f, rgb), argb(0, 0xB8246E));
			p.line(mx, my, mx + dx * 0.6f, my + dy * 0.6f, 3 * px, px, 0xFFFFF4F2, argb(0, rgb));
			p.disc(mx + px, my + px, 5 * px, argb(0.9f, 0xFFF4F2), argb(0.2f, rgb));
			p.disc(mx - px, my - px, 3 * px, 0xFF24163C, 0xFF3A1F52);
		}
		float mx = x + w * 0.71f, my = y + h * 0.4f + 1.5f * px * sin(t * 0.8f), r = Math.min(w, h * 1.25f) * 0.27f, beat = 0.55f + 0.45f * sin(t * 2.1f);
		p.disc(mx, my, r * (1.75f + 0.08f * beat), argb(0.55f, rgb), argb(0, 0xB8246E));
		// what circles it: the half behind, the moon, the half in front
		for (int side = 0; side < 2; side++) {
			for (int i = 0; i < 16; i++) {
				float a = TAU * i / 16 + t * 0.7f + rnd(i, 4), deep = sin(a);
				if (deep < 0 != (side == 0)) continue;
				float far = 1.42f + 0.22f * rnd(i, 5), rx = mx + cos(a) * r * far, ry = my + deep * r * 0.34f - cos(a) * r * 0.3f, s = (1 + 2 * rnd(i, 6)) * px;
				p.rect(rx - s, ry - s, 2 * s, 2 * s, argb(1, deep < 0 ? 0x3A1F52 : 0x4A4560));
				p.rect(rx - s, ry - s, 2 * s - px, px, argb(1, deep < 0 ? 0x4A4560 : i % 5 == 0 ? rgb : 0xC9C2D4));
			}
			if (side == 1) break;
			p.disc(mx, my, r, 0xFF4A4560, 0xFF4A4560);
			p.disc(mx - r * 0.12f, my - r * 0.12f, r * 0.87f, 0xFF6E6884, 0xFF6E6884);
			p.disc(mx - r * 0.27f, my - r * 0.27f, r * 0.66f, 0xFF9A93AC, 0xFF9A93AC);
			for (float[] c : HOLES) {
				float cx = mx + c[0] * r, cy = my + c[1] * r, cr = c[2] * r;
				p.disc(cx + px * 0.6f, cy + px * 0.6f, cr, 0xFFC9C2D4, 0xFFC9C2D4);
				p.disc(cx, cy, cr, 0xFF4A4560, 0xFF4A4560);
			}
			// the cracks glow
			float lx = mx - r * 0.15f, ly = my - r * 0.96f;
			for (int k = 1; k <= 7; k++) {
				float nx = mx + r * (0.02f + 0.36f * (rnd(k, 8) - 0.5f) + 0.05f * k), ny = my + r * (-0.96f + 0.25f * k);
				p.line(lx, ly, nx, ny, 3 * px, argb(1, 0xB8246E), argb(1, 0xB8246E));
				p.line(lx, ly, nx, ny, (0.8f + beat) * px, argb(1, beat > 0.6f ? 0xFFF4F2 : rgb), argb(1, rgb));
				if (k == 3 || k == 5) p.line(nx, ny, nx + (k == 3 ? 0.5f : -0.5f) * r, ny + 0.14f * r, 1.6f * px, argb(1, rgb), argb(1, 0xB8246E));
				lx = nx;
				ly = ny;
			}
		}
		// the ground comes loose and falls up
		for (int i = 0; i < 9; i++) {
			float u = frac(rnd(i, 11) + t * (0.07f + 0.05f * rnd(i, 12))), bx = x + w * (0.04f + 0.92f * rnd(i, 13)) + 2 * px * sin(t + i), by = y + h * (0.98f - 0.85f * u), s = (1.5f + 3 * rnd(i, 14)) * px * (1 - 0.6f * u), a = clamp((1 - u) * 5);
			p.rect(bx - s, by - s, 2 * s, 2 * s, argb(a, 0x24163C));
			p.rect(bx - s, by - s, 2 * s - px, 2 * s - px, argb(a, 0x4A4560));
			p.rect(bx - s, by - s, 2 * s - px, px, argb(a, 0x9A93AC));
			p.rect(bx - px * 0.5f, by + s, px, (3 + 5 * rnd(i, 15)) * px, argb(0.5f * a, rgb));
		}
		for (int i = 0; i < 14; i++) {
			float gx = x + w * i / 13, top = h * (0.07f + 0.09f * rnd(i, 16));
			p.rect(gx - w * 0.05f, y + h - top, w * 0.1f, top + px, 0xFF160E28);
			p.rect(gx - w * 0.05f, y + h - top, w * 0.1f, px, i % 3 == 0 ? argb(1, 0xB8246E) : 0xFF3A1F52);
		}
		// somebody falls sideways into the picture
		float go = frac(t / 5.2f), fx = x + w * (-0.12f + 0.52f * smooth(go * 1.3f)), fy = y + h * (0.62f + 0.03f * sin(t * 3)), seen = 1 - clamp((go - 0.86f) * 8);
		for (int k = 0; k < 4; k++) p.rect(fx - (12 + 5 * rnd(k, 17)) * px - 3 * px * k, fy + (k * 2 - 3) * px, (5 + 4 * rnd(k, 18)) * px, px, argb(0.8f * seen, k % 2 == 0 ? rgb : 0xFFF4F2));
		p.sprite(fx, fy, FALLER, big(p, px), true, seen, 0xFFF4F2, rgb, 0xB8246E);
	}

	private static final String[] SKULL = {".aaaaa.", "aaaaaaa", "accacca", "accacca", "aaacaab", ".aaaab.", ".cacac."};

	private static void bones(PixelCanvas p, int rgb, float x, float y, float w, float h, float t, float px) {
		p.grad(x, y, w, h, 0xFF08130F, 0xFF000000 | dark(rgb, 0.55f));
		int soul = mix(rgb, 0x8AFFC8, 0.6f);
		p.disc(x + w * 0.78f, y + h * 0.24f, h * 0.3f, argb(0.5f, 0xD8FFE8), argb(0, soul));
		p.disc(x + w * 0.78f, y + h * 0.24f, h * 0.15f, argb(1, 0xF2FFF6), argb(1, 0xC8EBD6));
		// gravestones, hands of mist, souls rising
		for (int i = 0; i < 6; i++) {
			float gx = x + w * (0.08f + 0.168f * i), tall = h * (0.2f + 0.12f * rnd(i, 1)), gw = w * 0.045f, tilt = (rnd(i, 2) - 0.5f) * 5 * px;
			gx += tilt;
			// a stone in steps, lit by the moon on its right
			for (int l = 0; l < 3; l++) {
				int c = argb(1, l == 0 ? 0x0B1914 : l == 1 ? 0x4A6257 : 0x2F443B);
				float in = l == 0 ? -px : 0, less = l == 2 ? px : 0;
				p.rect(gx - gw + in, y + h - tall + 2 * px + in, 2 * gw - 2 * in - less, tall, c);
				p.rect(gx - gw + 2 * px + in, y + h - tall + in + less, 2 * gw - 4 * px - 2 * in - less, tall, c);
			}
			p.rect(gx - px, y + h - tall + 4 * px, px, 5 * px, 0xFF13271F);
			p.rect(gx - 2 * px, y + h - tall + 5 * px, 3 * px, px, 0xFF13271F);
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
			if (a > 0.3f) p.sprite(hx, hy, SKULL, big(p, px), false, 1, 0xF4FFF9, mix(rgb, 0x8AFFC8, 0.65f), 0x050C0A);
		}
		for (int i = 0; i < 10; i++) {
			float u = frac(rnd(i, 7) + t * 0.03f * (i % 2 == 0 ? 1 : -1));
			p.oval(x + (u * 1.4f - 0.2f) * w, y + h * 0.99f, w * 0.2f, h * 0.13f, argb(0.4f, mix(soul, 0x35584A, 0.6f)), argb(0, soul));
		}
	}

	private static void elements(PixelCanvas p, int rgb, float x, float y, float w, float h, float t, float px) {
		// a corner each, melting into one another round a turning middle
		Scene[] four = {Scene.FIRE, Scene.FROST, Scene.THUNDER, Scene.WATER};
		int[] colors = {0xFF5A1F, 0xA8E4FF, 0xFFE347, 0x2E9BFF};
		float qw = w / 4;
		int left = p.cx0, right = p.cx1;
		for (int i = 0; i < 4; i++) {
			p.cx0 = Math.max(left, p.col(x + qw * i));
			p.cx1 = Math.min(right, p.col(x + qw * (i + 1)));
			if (p.cx1 > p.cx0) scene(p, four[i], colors[i], x + qw * i - qw * 0.5f, y, qw * 2, h, t + i * 3, px, true);
		}
		p.cx0 = left;
		p.cx1 = right;
		for (int i = 1; i < 4; i++) {
			p.rect(x + qw * i - 1.5f * px, y, 3 * px, h, 0xFF2A1B10);
			p.rect(x + qw * i - 0.5f * px, y, px, h, argb(1, frac(t * 0.7f + i / 3f) < 0.5f ? 0xFFF3D0 : rgb));
		}
		p.disc(x + w / 2, y + h / 2, h * 0.4f, 0xFF1A1226, 0xFF1A1226);
		circle(p, x + w / 2, y + h / 2, h * 0.36f, t, px, 0xFFF3D0, dark(rgb, 0.5f));
	}

	// ---------------------------------------------------------------
	// Card parts (all around 0, 0)
	// ---------------------------------------------------------------

	/** One pixel of a card = one GUI pixel, the grid the game's own items are on (5.92.0). */
	static final float CELL = 1;
	/** Room round a card for its light, in units. */
	static final int RIM = 8;
	/** The frame's width, in units. */
	static final int EDGE = 3;

	/** True where a card with stepped corners is, {@code in} pixels in from its edge. */
	private static boolean inside(int i, int j, int w, int h, int in, int cut) {
		int x = Math.min(i, w - 1 - i) - in, y = Math.min(j, h - 1 - j) - in;
		return x >= 0 && y >= 0 && x + y >= Math.max(0, cut - in);
	}

	/** Clears what a picture or paper painted outside the stepped corners; the rim comes after it. */
	static void corners(PixelCanvas p, float w, float h) {
		int x0 = p.col(-w / 2), y0 = p.row(-h / 2), cw = p.col(w / 2) - x0, ch = p.row(h / 2) - y0, cut = Math.round(2 / p.cell);
		for (int j = 0; j < cut; j++) for (int i = 0; i < cut - j; i++) for (int k = 0; k < 4; k++) {
			p.pixels[(y0 + (k < 2 ? j : ch - 1 - j)) * p.w + x0 + (k % 2 == 0 ? i : cw - 1 - i)] = 0;
		}
	}

	/** Light standing behind a card in three hard steps, {@code a} 0..1 = how strong, {@code size} units wide. */
	static void rim(PixelCanvas p, float w, float h, float size, int rgb, float a) {
		int x0 = p.col(-w / 2), y0 = p.row(-h / 2), x1 = p.col(w / 2), y1 = p.row(h / 2), far = Math.round(size / p.cell);
		for (int j = y0 - far; j < y1 + far; j++) for (int i = x0 - far; i < x1 + far; i++) {
			int dx = Math.max(0, Math.max(x0 - i, i - x1 + 1)), dy = Math.max(0, Math.max(y0 - j, j - y1 + 1)), d = dx > 0 && dy > 0 ? dx + dy : Math.max(dx, dy);
			if (d > far || d == 0 && inside(i - x0, j - y0, x1 - x0, y1 - y0, 0, Math.round(2 / p.cell))) continue;
			int step = far < 3 ? 0 : Math.max(0, d - 1) * 3 / far;
			p.set(i, j, argb(a * (step == 0 ? 0.8f : step == 1 ? 0.42f : 0.18f), step == 0 ? mix(rgb, 0xFFFFFF, 0.25f) : rgb));
		}
	}

	/**
	 * A card's frame: a dark outline, a bevel lit from the top left, a dark line inside, stepped corners with a stud, and two
	 * lights that run round it pixel by pixel. {@code split} = where the picture ends (units from the top), 0 = no bar.
	 */
	static void frame(PixelCanvas p, float w, float h, float split, int rgb, float t, float bright) {
		corners(p, w, h);
		int x0 = p.col(-w / 2), y0 = p.row(-h / 2), cw = p.col(w / 2) - x0, ch = p.row(h / 2) - y0, cut = Math.round(2 / p.cell), unit = Math.max(1, Math.round(0.5f / p.cell)), edge = Math.max(3, Math.round(EDGE / p.cell));
		int base = mix(rgb, 0xFFFFFF, 0.1f * bright), light = mix(base, 0xFFFFFF, 0.5f), shade = dark(rgb, 0.45f), line = dark(rgb, 0.85f), round = 2 * (cw + ch);
		for (int j = 0; j < ch; j++) for (int i = 0; i < cw; i++) {
			int x = Math.min(i, cw - 1 - i), y = Math.min(j, ch - 1 - j);
			if (x >= edge + cut && y >= edge + cut) {
				i = cw - 1 - edge - cut;
				continue;
			}
			if (!inside(i, j, cw, ch, 0, cut)) continue;
			if (inside(i, j, cw, ch, edge, cut + edge)) continue;
			int c;
			if (!inside(i, j, cw, ch, unit, cut + unit) || inside(i, j, cw, ch, edge - unit, cut + edge - unit)) c = line;
			else {
				boolean lit = j < ch - 1 - i * (float) ch / cw, outer = !inside(i, j, cw, ch, 2 * unit, cut + 2 * unit), inner = inside(i, j, cw, ch, edge - 2 * unit, cut + edge - 2 * unit);
				c = lit ? outer ? light : inner ? shade : base : outer ? shade : inner ? base : dark(rgb, 0.2f);
				// the lights
				int d = y <= x ? j < ch / 2 ? i : cw + ch + (cw - i) : i > cw / 2 ? cw + j : 2 * cw + ch + (ch - j);
				float near = frac(frac(d / (float) round - t * 0.12f) * 2);
				if (near > 0.94f - 0.05f * bright && !inner) c = near > 0.98f ? 0xFFFFFF : mix(c, 0xFFFFFF, 0.55f);
			}
			p.set(x0 + i, y0 + j, 0xFF000000 | c);
		}
		if (split > 0) {
			int y = p.row(-h / 2 + split), a = x0 + edge - unit, wide = cw - 2 * (edge - unit);
			p.block(a, y - unit, wide, 4 * unit, 0xFF000000 | line);
			p.block(a, y, wide, unit, 0xFF000000 | light);
			p.block(a, y + unit, wide, unit, 0xFF000000 | shade);
			// a stud in the middle of the bar
			for (int k = 0; k < 4 * unit; k++) {
				int half = 4 * unit - k;
				p.block(x0 + cw / 2 - half, y + unit / 2 - k, 2 * half, 1 + 2 * k, 0xFF000000 | (k < unit ? line : k < 3 * unit ? base : light));
			}
		}
	}

	/** The paper below the picture: dark, a little of the color at the top, a quiet grain in it. */
	static void paper(PixelCanvas p, float x, float y, float w, float h, int rgb) {
		int paper = 0x100F19;
		p.clip(x, y, w, h);
		p.grad(x, y, w, h, 0xFF000000 | mix(paper, rgb, 0.34f), 0xFF000000 | mix(paper, rgb, 0.08f));
		p.reduce(new int[]{mix(paper, rgb, 0.06f), mix(paper, rgb, 0.13f), mix(paper, rgb, 0.2f), mix(paper, rgb, 0.27f), mix(paper, rgb, 0.34f)}, 12);
		p.free();
	}

	/** The back every card of the roll shares: night blue, a golden frame, an eye that looks about. {@code heat} 0..1 = it is about to burst. */
	static void back(PixelCanvas p, float w, float h, float t, float heat) {
		float x = -w / 2, y = -h / 2, px = 1;
		int gold = 0xFFC95A, pale = 0xFFF3CF, bronze = 0xA8692E, night = 0x130E33, iris = hue(t * 0.12f, 0.2f), irisDark = mix(hue(t * 0.12f, 0), night, 0.45f);
		p.clip(x + 1, y + 1, w - 2, h - 2);
		p.grad(x, y, w, h, 0xFF1F1650, 0xFF0A1430);
		// slow clouds in the dark of it
		for (int i = 0; i < 4; i++) p.oval(w * 0.34f * sin(t * 0.4f + i * 1.6f), h * 0.38f * cos(t * 0.33f + i * 2.1f), w * 0.5f, h * 0.3f, argb(0.6f, i % 2 == 0 ? 0x3A2C86 : 0x1C4A78), argb(0, 0x1B1442));
		// the weave: little diamonds
		for (int j = 0; j < 19; j++) for (int i = 0; i < 14; i++) if ((i + j) % 2 == 0) {
			int c = p.col(x + 1 + i * 8), r = p.row(y + 1 + j * 8);
			p.set(c, r, argb(0.8f, 0x4A3C9A));
			p.set(c - 1, r, argb(0.8f, 0x35307A));
			p.set(c + 1, r, argb(0.8f, 0x35307A));
			p.set(c, r - 1, argb(0.8f, 0x35307A));
			p.set(c, r + 1, argb(0.8f, 0x35307A));
		}
		// a sheen passing over, in steps
		float s = x - h * 0.5f + frac(t * 0.22f) * (w + h) * 1.5f;
		for (int j = p.cy0; j < p.cy1; j++) {
			float at = s - j * p.cell * 0.35f;
			p.span(j, at - 7, at + 7, argb(0.1f, 0xFFFFFF));
			p.span(j, at - 3, at + 3, argb(0.14f, 0xFFFFFF));
		}
		// the inner golden line, broken at the corners by a star
		float m = 8;
		p.rect(x + m + 7, y + m, w - 2 * m - 14, 1, argb(1, gold));
		p.rect(x + m + 7, y + h - m - 1, w - 2 * m - 14, 1, argb(1, bronze));
		p.rect(x + m, y + m + 7, 1, h - 2 * m - 14, argb(1, gold));
		p.rect(x + w - m - 1, y + m + 7, 1, h - 2 * m - 14, argb(1, bronze));
		for (int sx = -1; sx <= 1; sx += 2) for (int sy = -1; sy <= 1; sy += 2) {
			float gx = sx * (w / 2 - 11), gy = sy * (h / 2 - 11);
			p.star(gx, gy, 6 + sin(t * 2 + sx + sy * 2), argb(1, gold));
			p.disc(gx, gy, 1.5f, argb(1, pale), argb(1, pale));
		}
		// the sigil: sun rays, a ring, the eye
		float r = w * 0.27f;
		for (int i = 0; i < 16; i++) {
			float a = TAU * i / 16 + t * 0.22f, l = r * (i % 2 == 0 ? 1.55f : 1.3f);
			p.tri(cos(a - 0.11f) * r, sin(a - 0.11f) * r, argb(1, gold), cos(a + 0.11f) * r, sin(a + 0.11f) * r, argb(1, gold), cos(a) * l, sin(a) * l, argb(1, bronze));
		}
		p.disc(0, 0, r + 1.5f, argb(1, night), argb(1, night));
		p.disc(0, 0, r + 0.5f, argb(1, bronze), argb(1, bronze));
		p.disc(0, -0.5f, r, argb(1, gold), argb(1, gold));
		p.disc(0, 0, r - 1.5f, argb(1, night), 0xFF0B0920);
		float blink = frac(t * 0.23f) > 0.965f ? 0.1f : 1, open = (0.52f + 0.12f * heat) * blink, lookX = r * 0.2f * sin(t * 0.8f) * (1 - heat), lookY = r * 0.08f * sin(t * 1.1f);
		for (int l = 0; l < 2; l++) for (float ex = -r * 0.84f; ex < r * 0.84f; ex += p.cell) {
			// first the golden lids, then the white in them
			float u = (ex / (r * 0.84f) + 1) / 2, ey = sin(u * (float) Math.PI) * r * open + (l == 0 ? 1 : 0);
			p.rect(ex, -ey, p.cell, 2 * ey, argb(1, l == 0 ? gold : 0xFFF6E0));
		}
		if (blink == 1) {
			float round = r * 0.42f;
			p.disc(lookX, lookY, round + 0.5f, argb(1, night), argb(1, night));
			p.disc(lookX, lookY, round - 0.5f, argb(1, iris), argb(1, irisDark));
			float slit = round * (0.2f + 0.4f * heat);
			p.oval(lookX, lookY, slit, round * 0.7f, 0xFF080512, 0xFF080512);
			p.rect(lookX - round * 0.5f, lookY - round * 0.55f, 1.5f, 1.5f, 0xFFFFFFFF);
		}
		p.reduce(new int[]{0x080512, 0x0B0920, night, 0x1B1442, 0x241C5C, 0x35307A, 0x1C3A66, 0x4A3C9A, bronze, gold, pale, 0xFFFFFF, iris, irisDark}, 18);
		// light breaking out along cracks
		if (heat > 0) {
			p.clip(x + EDGE, y + EDGE, w - 2 * EDGE, h - 2 * EDGE);
			for (int l = 0; l < 2; l++) for (int i = 0; i < 9; i++) {
				float a = TAU * i / 9 + 0.3f, reach = h * 0.75f * clamp(heat * 1.5f - 0.08f * (i % 4)), px0 = cos(a) * r * 0.2f, py0 = sin(a) * r * 0.2f;
				for (int k = 1; k <= 6; k++) {
					float d = reach * k / 6, b = a + (rnd(i * 9 + k, 3) - 0.5f) * 0.5f, nx = cos(b) * d, ny = sin(b) * d;
					p.line(px0, py0, nx, ny, l == 0 ? 1.5f + 3 * heat : 0.5f + 1.5f * heat, argb(1, l == 0 ? gold : 0xFFFFFF), argb(1, l == 0 ? gold : 0xFFFFFF));
					px0 = nx;
					py0 = ny;
				}
			}
			// the last of it: pixel after pixel turns white
			for (int j = p.cy0; j < p.cy1; j++) for (int i = p.cx0; i < p.cx1; i++) if (PixelCanvas.pattern(i, j) < heat * heat * 0.75f - 0.1f) p.set(i, j, 0xFFFFFBE8);
		}
		p.free();
		frame(p, w, h, 0, mix(gold, 0xFFFFFF, 0.6f * heat), t, 0.5f + 0.5f * heat);
	}

	/** Rays turning round a place, from {@code from} out to {@code to}. */
	static void rays(PixelCanvas p, float cx, float cy, float from, float to, float t, int count, int rgb, float a) {
		if (a <= 0.02f) return;
		for (int l = 0; l < 2; l++) for (int i = 0; i < count; i++) {
			float b = TAU * i / count + t * (l == 0 ? 0.35f : -0.24f) + l * 0.17f, wide = TAU / count * (0.16f + 0.14f * sin(t * 2.1f + i * 1.7f + l)), far = to * (0.7f + 0.3f * rnd(i, l));
			int c = argb(a, rgb), o = argb(0, rgb);
			p.quad(cx + cos(b - wide) * from, cy + sin(b - wide) * from, c, cx + cos(b + wide) * from, cy + sin(b + wide) * from, c, cx + cos(b + wide) * far, cy + sin(b + wide) * far, o, cx + cos(b - wide) * far, cy + sin(b - wide) * far, o);
		}
	}

	/** Hard steps instead of a smooth fade: the light keeps this many strengths, mixed in a pattern where they meet. */
	static void steps(PixelCanvas p, int count) {
		for (int j = 0; j < p.h; j++) for (int i = 0; i < p.w; i++) {
			int k = j * p.w + i, a = p.pixels[k] >>> 24;
			if (a == 0 || a == 255) continue;
			int step = (int) (a / 255f * count + 0.3f + 0.4f * PixelCanvas.pattern(i, j));
			p.pixels[k] = Math.min(255, step * 255 / count) << 24 | p.pixels[k] & 0xFFFFFF;
		}
	}

	/** 0..1: when a pixel goes as something spreads from cx, cy (pixels): the near ones first, in clumps, never in a clean circle. */
	static float spread(int i, int j, float cx, float cy, float far) {
		float dx = i - cx, dy = j - cy, d = (float) Math.sqrt(dx * dx + dy * dy) / far;
		return clamp(0.62f * d + 0.2f * rnd(i / 3 + j / 3 * 131, 5) + 0.18f * PixelCanvas.pattern(i, j));
	}

	/** Where a square goes; places in units. */
	interface Dots {
		void dot(float x, float y, float size, int argb);
	}

	/** Square sparks thrown out of 0, 0, {@code age} seconds ago; they slow down, sink and go out. */
	static void sparks(Dots out, int count, float speed, float age, float life, int rgb, int seed) {
		if (age <= 0 || age >= life * 1.3f) return;
		for (int i = 0; i < count; i++) {
			float mine = life * (0.6f + 0.7f * rnd(i, seed)), u = age / mine;
			if (u >= 1) continue;
			float a = TAU * rnd(i, seed + 1), v = speed * (0.25f + 0.75f * rnd(i, seed + 2)), k = 3.2f;
			int c = i % 4 == 0 ? 0xFFFFFF : i % 4 == 1 ? mix(rgb, 0xFFFFFF, 0.5f) : rgb, size = u > 0.7f ? 1 : i % 5 == 0 ? 3 : 2;
			// two paler squares behind each one
			for (int back = 2; back >= 0; back--) {
				float then = Math.max(0, age - 0.03f * back), d = v * (1 - (float) Math.exp(-k * then)) / k;
				if (back > 0 && u > 0.6f) continue;
				out.dot(cos(a) * d, sin(a) * d + 26 * then * then, Math.max(1, size - back), argb((1 - u * u) * (back == 0 ? 1 : 0.5f / back), c));
			}
		}
	}

	/** The light coming off a card when it shows its face: bits of it that tumble away. */
	static void shards(Dots out, int count, float w, float h, float age, int rgb, int seed) {
		float life = 1.1f;
		if (age <= 0 || age >= life) return;
		for (int i = 0; i < count; i++) {
			float bx = (rnd(i, seed) - 0.5f) * w, by = (rnd(i, seed + 1) - 0.5f) * h, d = 1 - (float) Math.exp(-3.5f * age), far = 1 + d * (1.2f + 1.8f * rnd(i, seed + 2)), u = age / life;
			out.dot(bx * far, by * far + 34 * age * age, u > 0.75f ? 1 : u > 0.4f ? 2 : 2 + (int) (2.9f * rnd(i, seed + 4)), argb(1 - u * u, mix(0xFFFFFF, rgb, rnd(i, seed + 5) * 0.8f)));
		}
	}

	/** The top of a simpler card (the blessings): a dithered glow of its color with a few sparkles. */
	static void plain(PixelCanvas p, float x, float y, float w, float h, int rgb, float t, float bright) {
		int paper = 0x100F19;
		p.clip(x, y, w, h);
		p.rect(x, y, w, h, 0xFF000000 | mix(paper, rgb, 0.12f));
		p.oval(x + w / 2, y + h * 0.5f, w * 0.62f, h * (0.72f + 0.04f * sin(t * 2)), 0xFF000000 | mix(paper, rgb, 0.6f + 0.25f * bright), argb(0, rgb));
		p.reduce(new int[]{mix(paper, rgb, 0.12f), mix(paper, rgb, 0.22f), mix(paper, rgb, 0.34f), mix(paper, rgb, 0.48f), mix(paper, rgb, 0.64f), mix(paper, rgb, 0.8f)}, 15);
		for (int i = 0; i < 9; i++) {
			float u = frac(rnd(i, 1) + t * (0.12f + 0.1f * rnd(i, 2)));
			int size = u > 0.3f && u < 0.7f && i % 3 == 0 ? 2 : 1;
			p.block(p.col(x + w * rnd(i, 3) + 2 * sin(t + i)), p.row(y + h * (1 - u)), size, size, 0xFF000000 | mix(rgb, 0xFFFFFF, u > 0.6f ? 0.2f : 0.6f));
		}
		p.free();
	}

	/** A small card for the row at the end: {@code rgb} -1 = face down. */
	static void mini(PixelCanvas p, int rgb, boolean yours) {
		int w = p.w, h = p.h, edge = rgb < 0 ? 0xFFC95A : yours ? 0xFFFFFF : rgb;
		for (int j = 0; j < h; j++) for (int i = 0; i < w; i++) {
			int x = Math.min(i, w - 1 - i), y = Math.min(j, h - 1 - j), d = Math.min(x, y);
			if (x + y == 0) continue;
			boolean lit = j < h - 1 - i * (float) h / w;
			int c = d == 0 ? dark(edge, 0.8f) : d == 1 ? lit ? mix(edge, 0xFFFFFF, 0.3f) : dark(edge, 0.35f) : rgb < 0 ? (i + j) % 4 == 0 ? 0x35307A : 0x1B1442 : mix(0x100F19, rgb, 0.7f - 0.5f * j / h);
			p.set(i, j, 0xFF000000 | c);
		}
		if (rgb < 0) p.sprite(p.ox + w * p.cell / 2, p.oy + h * p.cell / 2, new String[]{"..aaaa..", ".abccba.", "abbccbba", ".abccba.", "..aaaa.."}, 1, false, 1, 0xFFC95A, 0xFFF6E0, 0x080512);
	}
}
