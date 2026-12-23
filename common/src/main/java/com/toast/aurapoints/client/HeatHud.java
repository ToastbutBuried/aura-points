package com.toast.aurapoints.client;

import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.ability.Branch;
import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.network.ClientAuraState;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;

/**
 * CLIENT ONLY. The Incandescent's White Heat: a thin upright bar at the left edge that fills from the bottom, orange to white. Full
 * (every cast burns you) it gets a red edge. Beside it a spark for every fire you caught. Burnt out after the Ultimate it is grey and
 * runs empty. Gone while you are cold. Its place and size: /aurahud.
 */
public final class HeatHud {

	private HeatHud() {
	}

	/** The whole of it, unscaled: the bar with its edge (BAR wide) and the sparks to the right of it. */
	public static final int W = 13, H = 66, BAR = 7;

	private static final int EDGE = 0xF0201008, EMPTY = 0xD7382418, HOT = 0xFFE2402C, GREY = 0xFF8C8680, GREY_DEEP = 0xFF5C5650;
	private static final int[] RAMP = {0xFFC4602C, 0xFFF0963A, 0xFFFFCD60, 0xFFFFE8A4, 0xFFFFFFFF};

	/** You are an Incandescent and the bar is switched on. */
	public static boolean on() {
		return ClientAuraState.aura == AuraType.LIGHT && ClientAuraState.branch == Branch.INCANDESCENT && AuraClientConfig.HEAT_BAR.get();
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
		float dt = Math.min(0.1f, (now - last) / 1000f), partial = delta.getGameTimeDeltaPartialTick(false);
		last = now;
		boolean sample = mc.screen instanceof HudEditorScreen;
		float heat = Mth.lerp(partial, WhiteFire.heatO, WhiteFire.heat), burnt = WhiteFire.burnt(partial);
		int fire = WhiteFire.ownFire();
		if (sample && heat <= 0) heat = 0.7f;
		if (sample && fire <= 0) fire = 3;
		shown = Mth.clamp(shown + (heat > 0 || burnt > 0 || fire > 0 ? dt : -dt) * 5, 0, 1);
		if (shown <= 0.02f) return;
		float[] at = HudLayout.heat(g.guiWidth(), g.guiHeight());
		float s = HudLayout.heatScale(), h = heat;
		int n = fire;
		g.pose().pushPose();
		g.pose().translate(at[0], at[1], 0);
		g.pose().scale(s, s, 1);
		g.drawManaged(() -> bar(g, h, burnt, n, now));
		g.pose().popPose();
	}

	private static int fade(int argb) {
		return Math.round((argb >>> 24) * shown) << 24 | argb & 0xFFFFFF;
	}

	private static void bar(GuiGraphics g, float heat, float burnt, int fire, long now) {
		boolean full = heat >= 0.995f && burnt <= 0;
		float beat = AuraClientConfig.calm() ? 1 : 0.6f + 0.4f * Mth.sin(now / 110f);
		int edge = full ? 0xFF000000 | HudColors.mix(EDGE & 0xFFFFFF, HOT & 0xFFFFFF, beat) : EDGE;
		// the edge has cut corners
		g.fill(1, 0, BAR - 1, H, fade(edge));
		g.fill(0, 1, 1, H - 1, fade(edge));
		g.fill(BAR - 1, 1, BAR, H - 1, fade(edge));
		g.fill(1, 1, BAR - 1, H - 1, fade(EMPTY));
		int room = H - 2, fill = Math.round(room * (burnt > 0 ? burnt : heat));
		for (int y = 0; y < fill; y++) {
			int row = H - 2 - y, left, right;
			if (burnt > 0) {
				left = GREY;
				right = GREY_DEEP;
			} else {
				float t = (float) y / (room - 1) * (RAMP.length - 1);
				int i = Math.min(RAMP.length - 2, (int) t), c = 0xFF000000 | HudColors.mix(RAMP[i] & 0xFFFFFF, RAMP[i + 1] & 0xFFFFFF, t - i);
				left = 0xFF000000 | HudColors.mix(c & 0xFFFFFF, 0xFFFFFF, y == fill - 1 ? 0.8f : 0.35f);
				right = c;
			}
			g.fill(1, row, 3, row + 1, fade(left));
			g.fill(3, row, BAR - 1, row + 1, fade(right));
		}
		// three marks: quarters
		for (int q = 1; q < 4; q++) g.fill(BAR - 2, H - 1 - room * q / 4, BAR - 1, H - room * q / 4, fade(EDGE));
		for (int i = 0; i < Math.min(6, fire); i++) {
			int y = H - 6 - i * 7;
			g.fill(BAR + 1, y, BAR + 6, y + 5, fade(EDGE));
			g.fill(BAR + 2, y + 1, BAR + 5, y + 4, fade(RAMP[2]));
			g.fill(BAR + 3, y + 2, BAR + 4, y + 4, fade(RAMP[4]));
		}
	}
}
