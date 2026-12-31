package com.toast.aurapoints.classes.core;

import com.toast.aurapoints.classes.ClassesAddon;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Everything the classes addon remembers: {@code world/data/aurapoints_classes.dat} (class, levels, cook book, trinkets, the two
 * switches of /hands). Made for the first time, it takes over what the test mod betaidea had saved; that file stays as it is.
 */
public final class Store extends SavedData {
	private final Map<UUID, CompoundTag> players = new HashMap<>();
	private CompoundTag world = new CompoundTag();

	public static Store get(MinecraftServer server) {
		return server.overworld().getDataStorage().computeIfAbsent(new Factory<>(() -> takeOver(server), Store::load), "aurapoints_classes");
	}

	/** This player's own tag: read and write it freely, it is saved with the world. */
	public static CompoundTag of(ServerPlayer p) {
		return of(p.server, p.getUUID());
	}

	public static CompoundTag of(MinecraftServer server, UUID id) {
		Store s = get(server);
		s.setDirty();
		return s.players.computeIfAbsent(id, k -> new CompoundTag());
	}

	/** Shared by everyone (records, the placed building ...). */
	public static CompoundTag world(MinecraftServer server) {
		Store s = get(server);
		s.setDirty();
		return s.world;
	}

	/** What of a player's tag in betaidea is the classes' and the hands'. The rest is the heist's: its cash, and items it keeps for people ("kept") that must not exist twice. */
	private static final java.util.Set<String> OURS = java.util.Set.of("class", "classes", "cook", "cookback", "hunter", "pocketsOff", "handsOff", "noGrab", "techniques");

	private static Store takeOver(MinecraftServer server) {
		Store s = new Store();
		java.nio.file.Path old = server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).resolve("data/betaidea.dat");
		if (!java.nio.file.Files.exists(old)) return s;
		try {
			CompoundTag tag = net.minecraft.nbt.NbtIo.readCompressed(old, net.minecraft.nbt.NbtAccounter.unlimitedHeap()).getCompound("data");
			s = load(tag, server.registryAccess());
			for (CompoundTag t : s.players.values()) for (String key : java.util.List.copyOf(t.getAllKeys())) if (!OURS.contains(key)) t.remove(key);
			for (String key : java.util.List.copyOf(s.world.getAllKeys())) if (!key.equals("goblin") && !key.equals("held")) s.world.remove(key);
			s.setDirty();
			ClassesAddon.LOG.info("[classes] took over the classes of {} players from betaidea", s.players.size());
		} catch (Exception e) {
			ClassesAddon.LOG.error("[classes] could not read {}: everybody starts new", old, e);
			return new Store();
		}
		return s;
	}

	private static Store load(CompoundTag tag, HolderLookup.Provider lookup) {
		Store s = new Store();
		s.world = tag.getCompound("world");
		CompoundTag all = tag.getCompound("players");
		for (String key : all.getAllKeys()) {
			try {
				if (all.contains(key, Tag.TAG_COMPOUND)) s.players.put(UUID.fromString(key), all.getCompound(key));
			} catch (IllegalArgumentException ignored) {
				// not a player id: skip it
			}
		}
		return s;
	}

	@Override
	public CompoundTag save(CompoundTag tag, HolderLookup.Provider lookup) {
		CompoundTag all = new CompoundTag();
		players.forEach((id, t) -> all.put(id.toString(), t));
		tag.put("players", all);
		tag.put("world", world);
		return tag;
	}
}
