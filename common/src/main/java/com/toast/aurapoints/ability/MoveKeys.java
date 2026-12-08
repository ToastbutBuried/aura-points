package com.toast.aurapoints.ability;

import com.toast.aurapoints.AuraHooks;
import net.minecraft.server.level.ServerPlayer;

/**
 * Movement keys for datapacks (ticket #24): the scoreboards {@code aura_key_forward}, {@code _back}, {@code _left},
 * {@code _right}, {@code _jump}, {@code _sneak} and {@code _sprint} are 1 while the player holds that key (whatever it is
 * bound to), else 0. The server cannot see these itself, so the client sends a bit mask whenever it changes.
 */
public final class MoveKeys {

	private MoveKeys() {
	}

	/** Bit order of the mask: append only, the client sends it (ClientKeyHandler.sendMoveKeys). */
	public static final String[] OBJECTIVES = {"aura_key_forward", "aura_key_back", "aura_key_left", "aura_key_right",
			"aura_key_jump", "aura_key_sneak", "aura_key_sprint"};

	public static void set(ServerPlayer player, int mask) {
		if (player.getServer() == null) return;
		for (int i = 0; i < OBJECTIVES.length; i++) AuraHooks.setScore(player, OBJECTIVES[i], mask >> i & 1);
	}
}
