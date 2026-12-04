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
 * times, so a ready slot does not look like a looping clip. Mage runes drift round the slot (how many, where, how
 * fast and which way all change), the Ultimate's gold ring splashes droplets now and then. Drawn in slot space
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

	static void clear() {
		RUNES.clear();
		SPLASHES.clear();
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

	/** 0..1: fading in over {@code in} ms and out over the last {@code out} ms of {@code life}. */
	private static float fade(long age, long life, int in, int out) {
		return Math.min(1f, Math.min(age / (float) in, (life - age) / (float) out));
	}

	private static void dot(GuiGraphics g, int x, int y, int color) {
		g.fill(x, y, x + 1, y + 1, color);
	}
}
