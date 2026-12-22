package com.toast.aurapoints.ability;

import net.minecraft.world.entity.player.Player;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Who wears the Skater's ice skates right now (Frost branch, ability/Skater). Read by mixins on both sides (skates make no
 * footsteps). Server: Skater keeps {@link #SERVER}. Client: client/Skating keeps {@link #CLIENT} (entity ids) from the
 * server's packets. No client classes here: the server loads this too.
 */
public final class SkateState {

	private SkateState() {
	}

	static final Set<UUID> SERVER = ConcurrentHashMap.newKeySet();
	public static final Set<Integer> CLIENT = ConcurrentHashMap.newKeySet();

	public static boolean skating(Player p) {
		return p.level().isClientSide ? !CLIENT.isEmpty() && CLIENT.contains(p.getId()) : !SERVER.isEmpty() && SERVER.contains(p.getUUID());
	}
}
