package com.toast.aurapoints.ability;

import net.minecraft.world.entity.Entity;

import java.util.EnumMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * What a player is right now for the Spirit aura, readable on both sides (mixins, movement, drawing) and without any
 * client class. The server side is written by {@link Spirit} and {@link SpiritDeaths} only, the client side by
 * client/SpiritFx from FxPacket.SPIRIT ("out"/"in", "possess", "soul", "hunt"). In single player both live in one JVM, so
 * each side has its own set: the entity's own level says which one is meant.
 */
public final class SpiritState {

	private SpiritState() {
	}

	public enum What {
		/** out of the body (Leave Body, and while possessing): can't be hit, can't touch anything */
		SOUL,
		/** steering a mob (Possess); they are a {@link #SOUL} too */
		POSSESSING,
		/** riding at the head of the Wild Hunt */
		HUNT,
		/** a dead player's ghost: waiting for a Soul Lantern, or with Unfinished Business */
		GHOST
	}

	private static final Map<What, Set<UUID>> SERVER = new EnumMap<>(What.class), CLIENT = new EnumMap<>(What.class);

	static {
		for (What w : What.values()) {
			SERVER.put(w, new HashSet<>());
			CLIENT.put(w, new HashSet<>());
		}
	}

	private static Set<UUID> of(Entity e, What what) {
		return (e.level().isClientSide ? CLIENT : SERVER).get(what);
	}

	public static boolean is(Entity e, What what) {
		if (e == null) return false;
		Set<UUID> set = of(e, what);
		return !set.isEmpty() && set.contains(e.getUUID());
	}

	/** Out of the body: Leave Body, or steering a mob. */
	public static boolean isSoul(Entity e) {
		return is(e, What.SOUL);
	}

	public static boolean isPossessing(Entity e) {
		return is(e, What.POSSESSING);
	}

	/** Riding the Wild Hunt. */
	public static boolean isHunting(Entity e) {
		return is(e, What.HUNT);
	}

	/** Dead, but still here (Soul Lantern, Unfinished Business). */
	public static boolean isGhost(Entity e) {
		return is(e, What.GHOST);
	}

	public static void set(Entity e, What what, boolean on) {
		if (on) of(e, what).add(e.getUUID());
		else of(e, what).remove(e.getUUID());
	}

	/** The client left the world. */
	public static void clearClient() {
		CLIENT.values().forEach(Set::clear);
	}

	static void clearServer() {
		SERVER.values().forEach(Set::clear);
	}

	static void forgetServer(UUID id) {
		SERVER.values().forEach(s -> s.remove(id));
	}
}
