package com.toast.aurapoints.network;

import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.ability.AuraType;
import net.minecraft.client.gui.GuiGraphics;

/**
 * CLIENT ONLY. Clean HUD: the small motion a READY slot makes in its aura's own style (small motes at its edges; the motion is in
 * {@link HudMotes}). Drawn in slot space: (0,0) is the slot's middle, the slot runs -11..11. Reduced motion skips it (caller).
 */
final class AuraIdle {

	private AuraIdle() {
	}

	static void draw(GuiGraphics g, AuraType aura, Ability ability, int rgb, long now) {
		if (aura == null) return;
		switch (aura) {
			case FIRE -> HudMotes.embers(g, ability, now);
			case FROST -> HudMotes.frost(g, ability, now);
			case THUNDER, REDSTONE -> HudMotes.sparks(g, ability, now);
			case WATER -> HudMotes.ripples(g, ability, rgb, now);
			case SHADOW -> HudMotes.smoke(g, ability, now);
			case MAGE, RESONANCE, FATE, SPIRIT, GRAVITY -> HudMotes.runes(g, ability, rgb, now);
			case BLOOD -> HudMotes.heartbeat(g, ability, now);
			case VERDANT -> HudMotes.leaves(g, ability, now);
			case EARTH, SAND -> HudMotes.dust(g, ability, now);
			case LIGHT -> HudMotes.glints(g, ability, now);
			case WIND -> HudMotes.gusts(g, ability, now);
			default -> {
			}
		}
	}
}
