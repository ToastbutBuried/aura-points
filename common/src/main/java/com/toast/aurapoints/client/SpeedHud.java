package com.toast.aurapoints.client;

import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.ability.Branch;
import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.network.ClientAuraState;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * CLIENT ONLY. The Skater's Momentum: a thin arc under the crosshair that fills from left to right with your speed. The gold
 * mark is where a jump becomes the spin jump; at full speed the arc turns white, and a tuck beyond that fills it with gold. In the air two marks run in from
 * both ends below it and meet as you land: jump then (client/SkateHop). Only there while you skate. Its place and
 * size: /aurahud.
 */
public final class SpeedHud {

	private SpeedHud() {
	}

	/** The arc's box (unscaled), its outline included; the crosshair is at (CX, CY) in it. */
	public static final int W = 49, H = 23, CX = 24, CY = -11;

	private static final int OUTLINE = 0xAA0C1830, EMPTY = 0xD71B2C4C, DEEP = 0xFF3F86C4, MID = 0xFF76B8E2, LITE = 0xFFA8E4FF, WHITE = 0xFFFFFFFF, GOLD = 0xFFFFDC6E, DIM = 0xFF8A7A48;

	/** One pixel of the arc: where, how far along (0..1), and which of its three rings (0 = the outer one). */
	private record Cell(int x, int y, float t, int ring) {
	}

	private static final List<Cell> CELLS = new ArrayList<>();
	private static final List<int[]> RIM = new ArrayList<>();

	static {
		Map<Long, Cell> cells = new LinkedHashMap<>();
		for (int i = 0; i < 900; i++) {
			float t = i / 899f;
			double a = Math.toRadians(150 - 120 * t);
			for (int k = 0; k < 3; k++) {
				int x = (int) Math.round(CX + (26 - k) * Math.cos(a)), y = (int) Math.round(CY + (26 - k) * Math.sin(a));
				cells.putIfAbsent(key(x, y), new Cell(x, y, t, k));
			}
		}
		CELLS.addAll(cells.values());
		Set<Long> rim = new HashSet<>();
		for (Cell c : CELLS) for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) {
			if (!cells.containsKey(key(c.x + dx, c.y + dy)) && rim.add(key(c.x + dx, c.y + dy))) RIM.add(new int[]{c.x + dx, c.y + dy});
		}
	}

	private static long key(int x, int y) {
		return (long) (x + 100) << 32 | (y + 100);
	}

	/** You are a Skater and the bar is switched on. */
	public static boolean on() {
		return ClientAuraState.aura == AuraType.FROST && ClientAuraState.branch == Branch.SKATER && AuraClientConfig.SPEED_BAR.get();
	}

	private static float shown;
	private static long last;

	public static void render(GuiGraphics g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (!on() || mc.player == null || mc.options.hideGui || mc.player.isSpectator()) {
			shown = 0;
			return;
		}
		long now = System.currentTimeMillis();
		float dt = Math.min(0.1f, (now - last) / 1000f);
		last = now;
		boolean sample = mc.screen instanceof HudEditorScreen;
		Skating.Rider r = Skating.own();
		shown = Mth.clamp(shown + (r != null || sample ? dt : -dt) * 5, 0, 1);
		if (shown <= 0.02f) return;
		float partial = delta.getGameTimeDeltaPartialTick(false);
		float bar = r != null ? Mth.lerp(partial, r.barO, r.bar) : sample ? 0.78f : 0, mark = r != null ? (float) r.params.spinAt() : 0.7f, over = r != null ? Mth.lerp(partial, r.overO, r.over) : 0;
		float[] at = HudLayout.speed(g.guiWidth(), g.guiHeight());
		float s = HudLayout.speedScale();
		g.pose().pushPose();
		g.pose().translate(at[0], at[1], 0);
		g.pose().scale(s, s, 1);
		g.drawManaged(() -> arc(g, bar, mark, over, shown, now, partial));
		g.pose().popPose();
	}

	private static int fade(int argb, float alpha) {
		return Math.round((argb >>> 24) * alpha) << 24 | argb & 0xFFFFFF;
	}

	/** The marks start this many ticks before the landing. */
	private static final float RUN = 14;

	/** A bar straight across the arc, {@code t} along it (0..1), from {@code in} to {@code out} pixels off the crosshair, with a dark edge: it shows on snow too. */
	private static void bar(GuiGraphics g, float t, float in, float out, int argb, float alpha) {
		double a = Math.toRadians(150 - 120 * t), cos = Math.cos(a), sin = Math.sin(a);
		for (int pass = 0; pass < 2; pass++) {
			int edge = 1 - pass, rgb = fade(pass == 0 ? 0xFF0C1830 : argb, alpha);
			for (float r = in; r <= out; r += 1) {
				int x = (int) Math.round(CX + r * cos - 0.5), y = (int) Math.round(CY + r * sin - 0.5);
				g.fill(x - edge, y - edge, x + 2 + edge, y + 2 + edge, rgb);
			}
		}
	}

	private static void pair(GuiGraphics g, float off, float in, float out, int argb, float alpha) {
		bar(g, 0.5f - off, in, out, argb, alpha);
		bar(g, 0.5f + off, in, out, argb, alpha);
	}

	/**
	 * When to jump for the timed hop: two bars run in from the ends and meet in the middle as you touch down; they are gold while
	 * a press counts. Short and dull = you don't look where you fly.
	 */
	private static void hop(GuiGraphics g, float alpha, long now, float partial) {
		float flash = SkateHop.flash(now);
		if (flash > 0) {
			// it worked: they run back out, all the way when it was on the dot
			pair(g, AuraClientConfig.calm() ? 0.06f : (1 - flash * flash) * (SkateHop.perfect ? 0.5f : 0.25f), 23, 30, SkateHop.perfect ? WHITE : GOLD, alpha * Math.min(1, flash * 1.6f));
			if (flash > 0.5f) return;
		}
		// too early: this is where they stood when you pressed
		if (now < SkateHop.missUntil && SkateHop.missAt > 0) pair(g, 0.5f * Math.min(1, SkateHop.missAt / RUN), 28, 31, 0xFFE0705A, alpha);
		if (SkateHop.landIn < 0) return;
		float left = SkateHop.landInO < 0 ? SkateHop.landIn : Mth.lerp(partial, SkateHop.landInO, SkateHop.landIn);
		Skating.Rider r = Skating.own();
		boolean fits = SkateHop.fits, soon = fits && r != null && left <= r.params.hopWindow();
		// the place where they meet
		bar(g, 0.5f, 28, soon ? 32 : 30, soon ? WHITE : fits ? GOLD : DIM, alpha);
		if (left <= RUN) pair(g, Math.max(0.035f, 0.5f * left / RUN), fits ? 22 : 27, 30, soon ? GOLD : fits ? WHITE : DIM, alpha * Math.min(1, (RUN - left) / 2));
	}

	private static void arc(GuiGraphics g, float bar, float mark, float over, float alpha, long now, float partial) {
		boolean full = bar >= 0.985f;
		for (int[] p : RIM) g.fill(p[0], p[1], p[0] + 1, p[1] + 1, fade(OUTLINE, alpha));
		for (Cell c : CELLS) {
			int rgb;
			if (Math.abs(c.t - mark) < 0.018f) rgb = bar >= mark ? GOLD : DIM;
			else if (c.t >= bar) rgb = EMPTY;
			// faster than full: it fills a second time, in gold
			else if (c.t < over) rgb = c.ring == 0 ? 0xFFFFF3C4 : c.ring == 1 ? GOLD : 0xFFE0A038;
			else rgb = full ? c.ring == 0 ? WHITE : c.ring == 1 ? LITE : MID : c.ring == 0 ? LITE : c.ring == 1 ? MID : DEEP;
			g.fill(c.x, c.y, c.x + 1, c.y + 1, fade(rgb, alpha));
		}
		hop(g, alpha, now, partial);
		if (!full) return;
		// two sparks off the full end, taking turns
		int[][] at = {{CX + 25, CY + 10}, {CX + 29, CY + 17}, {CX + 17, CY + 26}};
		boolean calm = AuraClientConfig.calm();
		for (int i = 0; i < at.length; i++) {
			float glow = calm ? (i < 2 ? 1 : 0) : Math.max(0, Mth.sin(now / 130f + i * 2.1f));
			if (glow < 0.15f) continue;
			int x = at[i][0], y = at[i][1];
			g.fill(x, y, x + 1, y + 1, fade(WHITE, alpha * glow));
			if (glow < 0.5f) continue;
			int arm = fade(LITE, alpha * glow);
			g.fill(x - 1, y, x, y + 1, arm);
			g.fill(x + 1, y, x + 2, y + 1, arm);
			g.fill(x, y - 1, x + 1, y, arm);
			g.fill(x, y + 1, x + 1, y + 2, arm);
		}
	}
}
