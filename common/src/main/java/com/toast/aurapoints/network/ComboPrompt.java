package com.toast.aurapoints.network;

import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.client.HudColors;
import com.toast.aurapoints.config.AuraClientConfig;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * CLIENT ONLY. Combo prompt (5.76 W2, FxPacket.COMBO_PROMPT from ability/Combos.prompt): an ally's combo zone is in
 * reach and one of your Ability keys can set it off, so that key's slot shows a small diamond in the combo's colour
 * at its top-left corner and a soft outline (dimmer while it cools down). Option hud.comboPrompt; gone 1.5 s after the
 * last packet.
 */
public final class ComboPrompt {

	private ComboPrompt() {
	}

	private static int mask, rgb;
	private static long lastPacket;
	/** When the prompt last went from nothing to lit (the diamond pops in). */
	private static long litAt;

	public static void onPacket(int value, String text) {
		long now = System.currentTimeMillis();
		if (value != 0 && (mask == 0 || now - lastPacket > 1500)) litAt = now;
		mask = value;
		try {
			rgb = text.isEmpty() ? rgb : Integer.parseInt(text, 16);
		} catch (NumberFormatException e) {
			rgb = 0xFFFFFF;
		}
		lastPacket = now;
	}

	/** The abilities lit right now (by the loadout's key order). */
	static Set<Ability> lit(long now) {
		Set<Ability> out = EnumSet.noneOf(Ability.class);
		if (mask == 0 || now - lastPacket > 1500 || !AuraClientConfig.COMBO_PROMPT.get()) return out;
		List<Ability> keys = ClientAuraState.keySlots();
		for (int i = 0; i < keys.size(); i++) if ((mask & 1 << i) != 0) out.add(keys.get(i));
		return out;
	}

	/** Draws the mark on a slot centred on (cx, cy), {@code half} = half the slot's size. */
	static void mark(GuiGraphics g, Ability ability, int cx, int cy, int half, boolean cooling, long now) {
		if (!lit(now).contains(ability)) return;
		boolean calm = CleanHud.calm();
		float pulse = calm ? 1f : 0.7f + 0.3f * Mth.sin(now / 140f);
		float a = (cooling ? 0.45f : 1f) * pulse;
		CleanHud.roundOutline(g, cx - half, cy - half, half * 2, half * 2, HudColors.argb(0.55f * a, rgb));
		// a 7x7 diamond sitting on the top-left corner, popping in when it first lights
		float pop = calm ? 1f : Math.min(1f, (now - litAt) / 160f);
		g.pose().pushPose();
		g.pose().translate(cx - half + 1, cy - half + 1, 250);
		float s = pop < 1f ? 0.6f + 0.6f * Mth.sin(pop * Mth.PI * 0.75f) : 1f;
		g.pose().scale(s, s, 1);
		int fill = HudColors.argb(Math.max(0.6f, a), HudColors.mix(rgb, 0xFFFFFF, 0.15f)), edge = HudColors.argb(0.9f, 0x0A0A14);
		for (int r = 0; r < 7; r++) {
			int w = r <= 3 ? r : 6 - r;
			g.fill(-w - 1, r - 4, w + 2, r - 3, edge);
		}
		for (int r = 1; r < 6; r++) {
			int w = r <= 3 ? r - 1 : 5 - r;
			g.fill(-w, r - 4, w + 1, r - 3, fill);
		}
		g.pose().popPose();
	}
}
