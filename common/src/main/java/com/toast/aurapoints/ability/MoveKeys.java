package com.toast.aurapoints.ability;

import com.toast.aurapoints.AuraHooks;
import net.minecraft.server.level.ServerPlayer;

/**
 * Movement keys for datapacks (ticket #24): the scoreboards {@code aura_key_w}, {@code _a}, {@code _s},
 * {@code _d}, {@code _space}, {@code _shift} and {@code _ctrl} are 1 while the player holds that key (whatever it is
 * bound to), else 0. The server cannot see these itself, so the client sends a bit mask whenever it changes.
 */
public final class MoveKeys {

	private MoveKeys() {
	}

	/** Bit order of the mask: append only, the client sends it (ClientKeyHandler.sendMoveKeys). */
	public static final String[] OBJECTIVES = {"aura_key_w", "aura_key_s", "aura_key_a", "aura_key_d",
			"aura_key_space", "aura_key_shift", "aura_key_ctrl"};

	public static void set(ServerPlayer player, int mask) {
		if (player.getServer() == null) return;
		for (int i = 0; i < OBJECTIVES.length; i++) AuraHooks.setScore(player, OBJECTIVES[i], mask >> i & 1);
	}
}
