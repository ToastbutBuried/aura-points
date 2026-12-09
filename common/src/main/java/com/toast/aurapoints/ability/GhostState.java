package com.toast.aurapoints.ability;

import net.minecraft.world.entity.player.Player;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Who walks through walls right now (5.81.0, the Black Mage's Ghost, ability/BlackMage). Read by mixin/PlayerMixin on
 * both sides every tick: vanilla's Player.tick sets {@code noPhysics = isSpectator()}, the mixin turns it back on for a
 * ghost. Server: BlackMage keeps {@link #SERVER}. Client: client/BlackMageFx sets {@link #client} from the server's
 * "ghost,on|off" (with a timeout). No client classes here: the server loads this too.
 */
public final class GhostState {

	private GhostState() {
	}

	static final Set<UUID> SERVER = ConcurrentHashMap.newKeySet();
	/** The local player while the server says it is a ghost (null otherwise). */
	public static volatile UUID client;

	public static boolean ghosted(Player p) {
		if (p.level().isClientSide) {
			UUID c = client;
			return c != null && c.equals(p.getUUID());
		}
		return !SERVER.isEmpty() && SERVER.contains(p.getUUID());
	}
}
