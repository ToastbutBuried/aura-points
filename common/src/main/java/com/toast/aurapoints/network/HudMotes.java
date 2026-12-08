package com.toast.aurapoints.network;

import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.client.HudColors;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * CLIENT ONLY. Clean HUD motion that never repeats (5.75): small sets of motes kept per slot, born and gone at random
 * times, so a ready slot does not look like a looping clip. Every aura's ready slot has its own (Mage runes, Fire
 * embers, Wind gusts and so on: how many, where, how fast and when all change), and the Ultimate's gold ring splashes
 * droplets now and then. Drawn in slot space
 * ((0,0) = the slot's middle, the slot runs -11..11). Callers skip it while not ready or with reduced motion; a slot
 * not drawn for a moment starts fresh.
 */
final class HudMotes {

	private HudMotes() {
	}

	private static final Random RNG = new Random();
	/** A slot not drawn for this long (cooldown, other aura, HUD hidden) starts over. */
	private static final long STALE_MILLIS = 400;
	private static final int MAX_RUNES = 4;

	private static final Map<Ability, Field> RUNES = new EnumMap<>(Ability.class);
	private static final Map<Ability, Field> SPLASHES = new EnumMap<>(Ability.class);
	/** Every other aura's motes (a slot only ever shows its own aura's style). */
	private static final Map<Ability, Field> IDLE = new EnumMap<>(Ability.class);

	static void clear() {
		RUNES.clear();
		SPLASHES.clear();
		IDLE.clear();
	}

	/** The motes of one slot plus its own clock. */
	private static final class Field {
		final List<Mote> motes = new ArrayList<>();
		long last, nextSpawn;
		/** Where and when the last splash left the ring (for the little bulge). */
		int bulgeX, bulgeY;
		long bulgeAt = Long.MIN_VALUE;
	}

	/** A rune (angle a, radius r, turn speed) or a droplet (x, y, vx, vy). */
	private static final class Mote {
		float a, r, speed, phase, x, y, vx, vy, tint;
		long born, life;
		boolean big;
	}

	/** This slot's field moved on to {@code now}; {@code dt[0]} = seconds since the last frame (0 if it just started). */
	private static Field step(Map<Ability, Field> map, Ability ability, long now, float[] dt) {
		Field f = map.get(ability);
		long gap = f == null ? Long.MAX_VALUE : now - f.last;
		if (f == null || gap < 0 || gap > STALE_MILLIS) {
			f = new Field();
			f.nextSpawn = Long.MIN_VALUE;
			map.put(ability, f);
			gap = 0;
		}
		f.last = now;
		dt[0] = Math.min(gap, 100) / 1000f;
		return f;
	}

	// ---------------------------------------------------------------
	// Mage: runes drifting round the slot
	// ---------------------------------------------------------------

	static void runes(GuiGraphics g, Ability ability, int rgb, long now) {
		float[] dt = new float[1];
		Field f = step(RUNES, ability, now, dt);
		if (f.nextSpawn == Long.MIN_VALUE) {
			// a fresh slot: one or two already on their way in
			for (int k = 1 + RNG.nextInt(2); k > 0; k--) f.motes.add(rune(now - RNG.nextInt(300)));
			f.nextSpawn = now + 400 + RNG.nextInt(1400);
		}
		if (now >= f.nextSpawn) {
			if (f.motes.size() < MAX_RUNES) f.motes.add(rune(now));
			// mostly a calm pace, sometimes two close together
			f.nextSpawn = now + (RNG.nextInt(5) == 0 ? 150 + RNG.nextInt(250) : 500 + RNG.nextInt(1700));
		}
		if (f.motes.isEmpty()) f.motes.add(rune(now));

		int bright = HudColors.mix(rgb, 0xFFFFFF, 0.55f);
		for (Iterator<Mote> it = f.motes.iterator(); it.hasNext(); ) {
			Mote m = it.next();
			long age = now - m.born;
			if (age >= m.life) {
				it.remove();
				continue;
			}
			// the speed wanders, now and then through zero: a rune slows, stops and turns back
			m.speed = Mth.clamp(m.speed + (RNG.nextFloat() - 0.5f) * 2.4f * dt[0], -0.9f, 0.9f);
			m.a += m.speed * dt[0];
			float r = m.r + Mth.sin(age / 650f + m.phase) * 0.9f;
			int x = (int) Math.floor(Math.cos(m.a) * r), y = (int) Math.floor(Math.sin(m.a) * r);
			float alpha = fade(age, m.life, 350, 500) * (0.7f + 0.3f * Mth.sin(age / 180f + m.phase * 3));
			int col = HudColors.argb(0.9f * alpha, bright);
			dot(g, x, y, col);
			if (m.big) {
				// a brighter rune: a faint cross round it
				int arm = HudColors.argb(0.35f * alpha, bright);
				dot(g, x - 1, y, arm);
				dot(g, x + 1, y, arm);
				dot(g, x, y - 1, arm);
				dot(g, x, y + 1, arm);
			}
		}
	}

	private static Mote rune(long now) {
		Mote m = new Mote();
		m.a = RNG.nextFloat() * Mth.TWO_PI;
		m.r = 10.5f + RNG.nextFloat() * 2f;
		m.speed = (0.25f + RNG.nextFloat() * 0.55f) * (RNG.nextBoolean() ? 1 : -1);
		m.phase = RNG.nextFloat() * Mth.TWO_PI;
		m.born = now;
		m.life = 1800 + RNG.nextInt(3600);
		m.big = RNG.nextInt(5) == 0;
		return m;
	}

	// ---------------------------------------------------------------
	// Ultimate: the gold ring splashing
	// ---------------------------------------------------------------

	/** Droplets jumping off the ready Ultimate's outer ring (-12..11) at random moments. */
	static void splash(GuiGraphics g, Ability ability, int gold, long now) {
		float[] dt = new float[1];
		Field f = step(SPLASHES, ability, now, dt);
		if (f.nextSpawn == Long.MIN_VALUE) f.nextSpawn = now + 250 + RNG.nextInt(900);
		if (now >= f.nextSpawn) {
			burst(f, now);
			// sometimes a second splash right after, else a quiet wait of varying length
			f.nextSpawn = now + (RNG.nextInt(5) == 0 ? 120 + RNG.nextInt(180) : 600 + RNG.nextInt(1900));
		}

		// the ring swelling for a moment where a splash left it
		long since = now - f.bulgeAt;
		if (since >= 0 && since < 220) {
			float k = 1 - since / 220f;
			int col = HudColors.argb(0.8f * k, HudColors.mix(gold, 0xFFFFFF, 0.5f));
			boolean horizontal = f.bulgeY == -13 || f.bulgeY == 12;
			dot(g, f.bulgeX, f.bulgeY, col);
			int side = HudColors.argb(0.45f * k, gold);
			if (horizontal) {
				dot(g, f.bulgeX - 1, f.bulgeY, side);
				dot(g, f.bulgeX + 1, f.bulgeY, side);
			} else {
				dot(g, f.bulgeX, f.bulgeY - 1, side);
				dot(g, f.bulgeX, f.bulgeY + 1, side);
			}
		}

		for (Iterator<Mote> it = f.motes.iterator(); it.hasNext(); ) {
			Mote m = it.next();
			long age = now - m.born;
			if (age >= m.life) {
				it.remove();
				continue;
			}
			m.vy += 48f * dt[0]; // gravity
			m.x += m.vx * dt[0];
			m.y += m.vy * dt[0];
			float t = age / (float) m.life;
			float alpha = (float) Math.pow(1 - t, 0.7);
			dot(g, Math.round(m.x), Math.round(m.y), HudColors.argb(0.95f * alpha, HudColors.mix(gold, 0xFFF4C8, m.tint)));
		}
	}

	/** One splash: 2-4 droplets from a random point on the ring, thrown outward with a little sideways spread. */
	private static void burst(Field f, long now) {
		int side = RNG.nextInt(4), along = -9 + RNG.nextInt(18);
		float px, py, nx, ny;
		switch (side) {
			case 0 -> { px = along; py = -12; nx = 0; ny = -1; }
			case 1 -> { px = 11; py = along; nx = 1; ny = 0; }
			case 2 -> { px = along; py = 11; nx = 0; ny = 1; }
			default -> { px = -12; py = along; nx = -1; ny = 0; }
		}
		f.bulgeX = (int) (px + nx);
		f.bulgeY = (int) (py + ny);
		f.bulgeAt = now;
		for (int k = 2 + RNG.nextInt(3); k > 0; k--) {
			Mote m = new Mote();
			float out = 9 + RNG.nextFloat() * 13, sideways = (RNG.nextFloat() - 0.5f) * 14;
			m.x = px + nx;
			m.y = py + ny;
			m.vx = nx * out + ny * sideways;
			m.vy = ny * out + nx * sideways;
			m.tint = RNG.nextFloat() * 0.5f;
			m.born = now;
			m.life = 380 + RNG.nextInt(340);
			f.motes.add(m);
		}
	}

	// ---------------------------------------------------------------
	// The other auras (5.76.1): same idea, nothing on a fixed beat
	// ---------------------------------------------------------------

	/** The slot's field, spawning whenever its random wait is over: {@code gap}..{@code gap + spread} ms apart. */
	private static Field spawning(Ability ability, long now, float[] dt, int max, int gap, int spread, Spawner spawner) {
		Field f = step(IDLE, ability, now, dt);
		boolean fresh = f.nextSpawn == Long.MIN_VALUE;
		if (fresh || now >= f.nextSpawn) {
			if (f.motes.size() < max) f.motes.add(spawner.make(now));
			// sometimes two close together
			f.nextSpawn = now + (RNG.nextInt(6) == 0 ? gap / 4 + RNG.nextInt(gap / 4 + 1) : gap + RNG.nextInt(spread));
		}
		f.motes.removeIf(m -> now - m.born >= m.life);
		return f;
	}

	private interface Spawner {
		Mote make(long now);
	}

	private static Mote mote(long now, int life, int spread) {
		Mote m = new Mote();
		m.born = now;
		m.life = life + RNG.nextInt(spread);
		m.phase = RNG.nextFloat() * Mth.TWO_PI;
		m.tint = RNG.nextFloat();
		return m;
	}

	private static float between(float lo, float hi) {
		return lo + RNG.nextFloat() * (hi - lo);
	}

	/** Fire: embers lifting off the top edge, each at its own speed, now and then a hot one. */
	static void embers(GuiGraphics g, Ability ability, long now) {
		float[] dt = new float[1];
		Field f = spawning(ability, now, dt, 6, 160, 420, t -> {
			Mote m = mote(t, 450, 650);
			m.x = between(-8, 8);
			m.vy = -between(5, 12);
			m.big = RNG.nextInt(7) == 0;
			return m;
		});
		for (Mote m : f.motes) {
			long age = now - m.born;
			float k = 1 - age / (float) m.life;
			int x = Math.round(m.x + Mth.sin(age / 130f + m.phase) * 1.3f), y = Math.round(-10 + m.vy * age / 1000f);
			int col = HudColors.argb(k, HudColors.mix(0xFF5A1F, 0xFFE066, k * (0.5f + 0.5f * m.tint)));
			dot(g, x, y, col);
			if (m.big) dot(g, x, y + 1, HudColors.argb(0.5f * k, 0xFF5A1F));
		}
	}

	/** Frost: crystals creeping out of a random corner, holding, melting back. */
	static void frost(GuiGraphics g, Ability ability, long now) {
		float[] dt = new float[1];
		Field f = spawning(ability, now, dt, 3, 600, 1300, t -> {
			Mote m = mote(t, 1600, 2200);
			m.x = RNG.nextBoolean() ? 1 : -1;
			m.y = RNG.nextBoolean() ? 1 : -1;
			m.vx = 2 + RNG.nextInt(5); // arm lengths
			m.vy = 2 + RNG.nextInt(5);
			return m;
		});
		for (Mote m : f.motes) {
			long age = now - m.born;
			float grow = fade(age, m.life, 700, 900);
			int cx = m.x > 0 ? 10 : -11, cy = m.y > 0 ? 10 : -11, sx = (int) -m.x, sy = (int) -m.y;
			int col = HudColors.argb(0.75f * grow, 0xDDF6FF);
			for (int k = Math.round(grow * m.vx); k >= 0; k--) dot(g, cx + sx * k, cy, col);
			for (int k = Math.round(grow * m.vy); k > 0; k--) dot(g, cx, cy + sy * k, col);
			if (grow > 0.8f) dot(g, cx + sx, cy + sy, HudColors.argb(0.5f * grow, 0xFFFFFF));
		}
	}

	/** Thunder: a jagged spark flickering on a random edge, quiet waits of any length between. */
	static void sparks(GuiGraphics g, Ability ability, long now) {
		float[] dt = new float[1];
		Field f = spawning(ability, now, dt, 3, 180, 700, t -> {
			Mote m = mote(t, 80, 140);
			m.x = RNG.nextInt(4);           // side
			m.y = -9 + RNG.nextInt(15);     // start along it
			m.r = 2 + RNG.nextInt(4);       // length
			m.vx = RNG.nextInt(64);         // zigzag bits
			return m;
		});
		for (Mote m : f.motes) {
			int col = HudColors.argb((now - m.born) / 40 % 2 == 0 ? 0.95f : 0.55f, 0xFFF6B0);
			int side = (int) m.x, at = (int) m.y;
			for (int k = 0; k < (int) m.r; k++) {
				int j = ((int) m.vx >> k) & 1;
				switch (side) {
					case 0 -> dot(g, at + k, -12 + j, col);
					case 1 -> dot(g, 11 - j, at + k, col);
					case 2 -> dot(g, at + k, 11 - j, col);
					default -> dot(g, -12 + j, at + k, col);
				}
			}
		}
	}

	/** Water: ripples spreading from the slot, each its own size and pace. */
	static void ripples(GuiGraphics g, Ability ability, int rgb, long now) {
		float[] dt = new float[1];
		Field f = spawning(ability, now, dt, 3, 550, 1500, t -> {
			Mote m = mote(t, 1100, 900);
			m.r = between(12, 15);
			return m;
		});
		int col = HudColors.mix(rgb, 0xFFFFFF, 0.4f);
		for (Mote m : f.motes) {
			float ph = (now - m.born) / (float) m.life;
			CleanHud.ring(g, 0, 0, 9 + ph * (m.r - 9), HudColors.argb((0.3f + 0.25f * m.tint) * (1 - ph), col));
		}
	}

	/** Shadow: smoke puffs rising from anywhere along the top, drifting either way. */
	static void smoke(GuiGraphics g, Ability ability, long now) {
		float[] dt = new float[1];
		Field f = spawning(ability, now, dt, 4, 350, 800, t -> {
			Mote m = mote(t, 1200, 1300);
			m.x = between(-9, 8);
			m.vx = between(-3.5f, 1.5f);
			m.vy = -between(2.5f, 5);
			m.r = between(1.5f, 3);
			return m;
		});
		for (Mote m : f.motes) {
			long age = now - m.born;
			float t = age / 1000f, ph = age / (float) m.life;
			int x = Math.round(m.x + m.vx * t + Mth.sin(age / 400f + m.phase)), y = Math.round(-10 + m.vy * t);
			int r = 1 + Math.round(ph * (m.r - 1));
			g.fill(x - r, y - r, x + r, y + r, HudColors.argb(0.4f * fade(age, m.life, 200, 800), 0x1E0C30));
		}
	}

	/** Blood: a heartbeat whose rest and strength vary, now and then an extra beat right after. */
	static void heartbeat(GuiGraphics g, Ability ability, long now) {
		float[] dt = new float[1];
		Field f = spawning(ability, now, dt, 2, 850, 600, t -> {
			Mote m = mote(t, 460, 1);
			m.a = between(0.4f, 0.7f);
			return m;
		});
		float beat = 0;
		for (Mote m : f.motes) {
			float ph = (now - m.born) / 1100f; // lub-dub
			float b = ph < 0.1f ? ph / 0.1f : ph < 0.2f ? 1 - (ph - 0.1f) / 0.1f : ph < 0.3f ? (ph - 0.2f) / 0.1f * 0.7f : ph < 0.42f ? 0.7f * (1 - (ph - 0.3f) / 0.12f) : 0f;
			beat = Math.max(beat, b * m.a);
		}
		if (beat > 0) CleanHud.roundOutline(g, -12, -12, 24, 24, HudColors.argb(beat, 0xE0202E));
	}

	/** Verdant: small leaves coming loose under the slot and fluttering down. */
	static void leaves(GuiGraphics g, Ability ability, long now) {
		float[] dt = new float[1];
		Field f = spawning(ability, now, dt, 3, 500, 1300, t -> {
			Mote m = mote(t, 1200, 1100);
			m.x = between(-8, 7);
			m.vx = between(-2, 2);
			m.vy = between(2.5f, 4.5f);
			m.speed = between(160, 300); // sway
			return m;
		});
		for (Mote m : f.motes) {
			long age = now - m.born;
			float swing = Mth.sin(age / m.speed + m.phase), alpha = 0.9f * fade(age, m.life, 200, 500);
			int x = Math.round(m.x + m.vx * age / 1000f + swing * 2.5f), y = Math.round(11 + m.vy * age / 1000f);
			int col = HudColors.argb(alpha, HudColors.mix(0x7EDC5A, 0x4FB848, m.tint));
			dot(g, x, y, col);
			dot(g, x + 1, y, col);
			dot(g, x + (swing > 0 ? 2 : -1), y - 1, HudColors.argb(alpha, 0x4FB848));
		}
	}

	/** Earth: dust and the odd pebble dropping off the bottom edge. */
	static void dust(GuiGraphics g, Ability ability, long now) {
		float[] dt = new float[1];
		Field f = spawning(ability, now, dt, 6, 220, 700, t -> {
			Mote m = mote(t, 450, 500);
			m.x = between(-9, 8);
			m.vx = between(-2, 2);
			m.big = RNG.nextInt(8) == 0;
			return m;
		});
		for (Mote m : f.motes) {
			float t = (now - m.born) / 1000f, ph = (now - m.born) / (float) m.life;
			int x = Math.round(m.x + m.vx * t), y = Math.round(11 + 2 * t + 9 * t * t);
			int col = HudColors.argb(0.85f * (1 - ph), HudColors.mix(0xB08A5C, 0x7A5C3C, m.tint));
			if (m.big) g.fill(x, y, x + 2, y + 2, col);
			else dot(g, x, y, col);
		}
	}

	/** Light: a glint crossing the slot, either diagonal, either way, at random moments; tiny twinkles between. */
	static void glints(GuiGraphics g, Ability ability, long now) {
		float[] dt = new float[1];
		Field f = spawning(ability, now, dt, 3, 700, 1900, t -> {
			Mote m = mote(t, 550, 500);
			m.big = RNG.nextInt(3) != 0; // a sweep, else a twinkle
			m.vx = RNG.nextBoolean() ? 1 : -1;
			m.vy = RNG.nextBoolean() ? 1 : -1;
			m.x = RNG.nextBoolean() ? between(-10, 9) : (RNG.nextBoolean() ? -11 : 10);
			m.y = Math.abs(m.x) > 9.5f ? between(-10, 9) : (RNG.nextBoolean() ? -11 : 10);
			return m;
		});
		for (Mote m : f.motes) {
			float ph = (now - m.born) / (float) m.life, shine = Mth.sin(ph * Mth.PI);
			if (m.big) {
				int d = Math.round(m.vy * (-22 + ph * 44)), col = HudColors.argb((0.3f + 0.2f * m.tint) * shine, 0xFFFFFF);
				for (int k = -11; k < 11; k++) {
					int y = d - k;
					if (y >= -11 && y < 11) dot(g, m.vx > 0 ? k : -1 - k, y, col);
				}
			} else {
				int x = Math.round(m.x), y = Math.round(m.y), arm = HudColors.argb(0.5f * shine, 0xFFF4C8);
				dot(g, x, y, HudColors.argb(shine, 0xFFFFFF));
				dot(g, x - 1, y, arm);
				dot(g, x + 1, y, arm);
				dot(g, x, y - 1, arm);
				dot(g, x, y + 1, arm);
			}
		}
	}

	/** Wind: motes caught on gusts round the slot, each at its own speed and distance, trailing a faint tail. */
	static void gusts(GuiGraphics g, Ability ability, long now) {
		float[] dt = new float[1];
		Field f = spawning(ability, now, dt, 4, 220, 700, t -> {
			Mote m = mote(t, 600, 1100);
			m.a = RNG.nextFloat() * Mth.TWO_PI;
			m.r = between(10, 13);
			m.speed = between(2, 4.8f); // always the same way round
			return m;
		});
		for (Mote m : f.motes) {
			long age = now - m.born;
			float alpha = 0.75f * fade(age, m.life, 200, 350);
			double a = m.a + m.speed * age / 1000.0;
			float r = m.r + Mth.sin(age / 300f + m.phase) * 1.2f;
			for (int k = 0; k < 3; k++) {
				double at = a - k * 0.13;
				dot(g, (int) Math.floor(Math.cos(at) * r), (int) Math.floor(Math.sin(at) * r), HudColors.argb(alpha / (1 + k * 1.5f), 0xF2FAFF));
			}
		}
	}

	// ---------------------------------------------------------------

	/** 0..1: fading in over {@code in} ms and out over the last {@code out} ms of {@code life}. */
	private static float fade(long age, long life, int in, int out) {
		return Math.min(1f, Math.min(age / (float) in, (life - age) / (float) out));
	}

	private static void dot(GuiGraphics g, int x, int y, int color) {
		g.fill(x, y, x + 1, y + 1, color);
	}
}
