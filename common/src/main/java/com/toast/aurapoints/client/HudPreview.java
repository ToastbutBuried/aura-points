package com.toast.aurapoints.client;

import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.network.ClientAuraState;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * CLIENT ONLY. The live preview of /aurahud (5.68.0, X1): while the editor is open, the real HUD runs through made-up
 * cooldowns (each ready slot goes on a short cooldown after a moment, staggered, the Ultimate a longer one) and, for a
 * Mage, mana that drains in spends and fills back up. Everything goes through the real HUD code, so pops, ready
 * chimes, the mana ghost and the style options show as they will in a fight. Real cooldowns are never covered, and
 * closing the editor takes every made-up value back out.
 */
public final class HudPreview {
	private HudPreview() {
	}

	/** The editor's Preview button. */
	public static boolean enabled = true;

	/** The made-up cooldowns handed out (by identity: a real cooldown is a different array). */
	private static final List<long[]> OURS = new ArrayList<>();
	private static final Map<Ability, Long> READY_SINCE = new EnumMap<>(Ability.class);
	private static long manaStart = 0;
	private static boolean running = false;

	/** Each frame of the editor: keeps the made-up cooldowns and mana going. */
	public static void tick(List<Ability> shown, long now) {
		if (!enabled) {
			stop();
			return;
		}
		running = true;
		for (int i = 0; i < shown.size(); i++) {
			Ability a = shown.get(i);
			if (ClientAuraState.cooldown(a, null) != null) {
				READY_SINCE.remove(a);
				continue;
			}
			// ready: shown as ready for a moment (staggered per slot), then off on another round
			long since = READY_SINCE.computeIfAbsent(a, k -> now);
			if (now - since < 1400 + 450L * i) continue;
			boolean ult = com.toast.aurapoints.ability.Ultimates.auraOf(a) != null;
			long length = ult ? 7000 : 2600 + 1100L * i;
			long[] cd = {now, now + length};
			ClientAuraState.previewCooldown(a, cd);
			OURS.add(cd);
			READY_SINCE.remove(a);
		}
		if (OURS.size() > 64) OURS.subList(0, OURS.size() - 32).clear();

		// a Mage's bar: three spends a cycle, then it fills back up
		if (ClientAuraState.mana >= 0 && !ClientAuraState.manaInfinite) {
			ClientAuraState.beginManaPreview();
			if (manaStart == 0) manaStart = now;
			float max = Math.max(1, ClientAuraState.manaMax);
			float t = ((now - manaStart) % 6000) / 6000f;
			float mana;
			if (t < 0.45f) mana = max * (1f - 0.22f * (float) Math.floor(t / 0.15f + 1)); // spends at 0, 0.15, 0.3
			else mana = max * (0.34f + 0.66f * Math.min(1f, (t - 0.45f) / 0.4f)); // regen, then full a moment
			ClientAuraState.previewMana(mana);
		}
	}

	/** The editor closed (or the preview was switched off): every made-up value goes back out. */
	public static void stop() {
		if (!running) return;
		running = false;
		ClientAuraState.clearPreviewCooldowns(OURS);
		OURS.clear();
		READY_SINCE.clear();
		manaStart = 0;
		ClientAuraState.endManaPreview();
	}
}
