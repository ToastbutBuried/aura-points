package com.toast.aurapoints.client;

import com.toast.aurapoints.ability.AuraSounds;
import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.network.ClientAuraState;
import net.minecraft.client.gui.GuiGraphics;

/**
 * CLIENT ONLY. Mastery feel (5.74, plan Z5): a thin line under the ability slots shows the held aura's Mastery progress
 * to the next level (FxPacket.MASTERY). What was just gained shows white, then fills with color; on a level-up of the same aura the slots
 * flash one after another and a chord plays. Option hud.masteryLine; reduced motion keeps the line, drops the white part, the sweep
 * and the flashes. Drawn by both HUD styles (CleanHud.panel, ClientAuraHud.panel).
 */
public final class MasteryFeel {

	private MasteryFeel() {
	}

	private static int level = -1;
	private static String aura = "";
	private static float progress = 0, shown = -1;
	private static long sweepAt = 0, levelUpAt = 0;
	/** What was gained just now: from where, since when, and its last addition (gains within a second are one). */
	private static float gainFrom = 0;
	private static long gainAt = 0, gainLast = 0;
	private static final long WHITE_MILLIS = 300, FILL_MILLIS = 250, MERGE_MILLIS = 1000;
	private static final long SWEEP_MILLIS = 700, FLASH_MILLIS = 260, FLASH_STEP = 70;
	static final int GOLD = 0xFFC83D;

	/** FxPacket.MASTERY: value = permille, text = "level;aura id". */
	public static void onPacket(int permille, String text) {
		String[] parts = text.split(";", -1);
		int lv;
		try {
			lv = Integer.parseInt(parts[0]);
		} catch (NumberFormatException e) {
			return;
		}
		String id = parts.length > 1 ? parts[1] : "";
		float p = Math.max(0f, Math.min(1f, permille / 1000f));
		long now = System.currentTimeMillis();
		boolean sameAura = id.equals(aura) && level >= 0;
		if (sameAura && lv > level) {
			levelUpAt = now;
			gainFrom = 0;
			gainAt = gainLast = now;
			sweepAt = now;
			chord();
		} else if (sameAura && lv == level && p > progress + 0.0005f) {
			if (now - gainAt > MERGE_MILLIS) {
				gainFrom = progress;
				gainAt = now;
			}
			gainLast = now;
		}
		if (!sameAura) {
			shown = -1;
			gainAt = 0;
		}
		level = lv;
		aura = id;
		progress = p;
	}

	public static void clear() {
		level = -1;
		aura = "";
		progress = 0;
		shown = -1;
	}

	private static boolean on() {
		return AuraClientConfig.MASTERY_LINE.get() && level >= 0 && !aura.isEmpty() && ClientAuraState.aura != null;
	}

	/** Three notes at once (a major chord on bells) and a high amethyst ring over it. */
	private static void chord() {
		if (!AuraClientConfig.MASTERY_LINE.get()) return;
		ClientSounds.ui(AuraSounds.NOTE_BLOCK_BELL.value(), 0.55f, 1.0f);
		ClientSounds.ui(AuraSounds.NOTE_BLOCK_BELL.value(), 0.45f, 1.26f);
		ClientSounds.ui(AuraSounds.NOTE_BLOCK_BELL.value(), 0.45f, 1.5f);
		ClientSounds.ui(AuraSounds.AMETHYST_BLOCK_CHIME.value(), 0.5f, 2.0f);
	}

	/** The line, {@code w} wide at ({@code x}, {@code y}), 1 pixel high, in the aura's colour (gold once mastered). */
	public static void drawLine(GuiGraphics g, int x, int y, int w, int rgb, long now) {
		if (!on() || w <= 0) return;
		boolean calm = AuraClientConfig.calm();
		// the new part shows white first, then the color fills it
		long settle = Math.min(gainLast + WHITE_MILLIS, gainAt + MERGE_MILLIS);
		float filled = gainAt == 0 || calm ? 1f : net.minecraft.util.Mth.clamp((now - settle) / (float) FILL_MILLIS, 0f, 1f);
		shown = gainFrom > progress ? progress : gainFrom + (progress - gainFrom) * filled;
		g.fill(x, y, x + w, y + 1, 0x50101030);
		int fill = Math.round(w * shown);
		int col = level >= com.toast.aurapoints.ability.Mastery.MAX ? GOLD : HudColors.mix(rgb, 0xFFFFFF, 0.25f);
		if (fill > 0) g.fill(x, y, x + fill, y + 1, 0xC0000000 | (col & 0xFFFFFF));
		if (filled < 1f) {
			int end = Math.round(w * progress), start = Math.min(fill, end - 1);
			g.fill(x + Math.max(0, start), y, x + Math.max(1, end), y + 1, 0xFFFFFFFF);
		}
		long age = now - sweepAt;
		if (calm || fill <= 0 || age < 0 || age >= SWEEP_MILLIS) return;
		// a bright band running from the start to the end of the filled part, fading as it goes
		float t = age / (float) SWEEP_MILLIS;
		float mid = x + fill * t;
		for (int i = -4; i <= 4; i++) {
			int px = Math.round(mid) + i;
			if (px < x || px >= x + fill) continue;
			int a = Math.round((1f - t) * 230 * (1f - Math.abs(i) / 5f));
			if (a > 0) g.fill(px, y - (Math.abs(i) <= 1 ? 1 : 0), px + 1, y + 1, (a << 24) | 0xFFFFFF);
		}
	}

	/** Over slot {@code index} (a {@code size} square at x, y): its turn in the level-up flash. */
	public static void slotFlash(GuiGraphics g, int x, int y, int size, int index, long now) {
		if (!on() || AuraClientConfig.calm()) return;
		long age = now - levelUpAt - index * FLASH_STEP;
		if (age < 0 || age >= FLASH_MILLIS) return;
		int a = Math.round((1f - age / (float) FLASH_MILLIS) * 0xB0);
		if (a > 0) g.fill(x, y, x + size, y + size, (a << 24) | 0xFFFFFF);
	}
}
