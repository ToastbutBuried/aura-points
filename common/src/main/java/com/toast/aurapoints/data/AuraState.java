package com.toast.aurapoints.data;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * World-level persistent storage for every player's {@link AuraPlayerData}.
 * Stored once on the overworld's DimensionDataStorage so it survives
 * restarts and isn't tied to any single dimension.
 *
 * This is a FRESH data format (not compatible with the old Fabric mod's
 * "aurapoints_player_data" PersistentState file) - the file name below is
 * new on purpose, per the decision to start fresh rather than migrate.
 */
public class AuraState extends SavedData {

	private static final String ID = "aurapoints_player_data_v2";

	private final Map<UUID, AuraPlayerData> playerData = new HashMap<>();
	/**
	 * Player entries that failed to read, kept byte for byte and written back under "playersUnreadable" so a bad entry
	 * is never lost (one bad entry must not throw, or vanilla drops the WHOLE file and starts empty). Tried again on
	 * every load; restore by hand (aura-player-rescue) if the player got fresh data meanwhile.
	 */
	private final ListTag unreadablePlayers = new ListTag();
	/** Made by create(), not load(): get() checks whether a save file was there that failed to load. */
	private boolean fresh;

	/** /aura cooldowns off: every ability cooldown is skipped, for everyone. Saved. */
	public boolean cooldownsDisabled = false;

	/** /aura lock all: every player's aura is switched off. Saved; mirrored in AuraAbilities.allLocked. */
	public boolean allLocked = false;

	/** The arena map version built into the arena dimension (0 = not built yet); see arena/ArenaBuilder. */
	public int arenaMapVersion = 0;
	/** The Altar Hall's crystals as they stand: "serial|aura,aura,..." (AltarRitual.arrange lays them out again when the auras differ). */
	public String altarLayout = "";
	/** Local storms (5.39.0): overworld game time the next one may form (0 = pick one). The storms themselves are weather/Storms. */
	public long nextStormAt = 0;

	/** Counts arena (re)builds; the entities of a build are tagged with it (arena/ArenaBuilder.isStale). */
	public int arenaBuildId = 0;

	/** A player's line on an arena board: their name then, and the numbers (DPS best; duel wins and losses). */
	public static final class ArenaRecord {
		public String name;
		public double best;
		public int wins, losses;
		/** Wave Survival: who the best run was with. */
		public String party = "";

		public ArenaRecord(String name) {
			this.name = name;
		}
	}

	/** Training Hall DPS challenge bests and duel results, per player (shown on the arena's sign boards). */
	public final Map<UUID, ArenaRecord> dpsRecords = new HashMap<>();
	/** Training Hall ROTATION kiosk bests (5.37.0): damage + chains, reactions and different casts. */
	public final Map<UUID, ArenaRecord> rotationRecords = new HashMap<>();
	public final Map<UUID, ArenaRecord> duelRecords = new HashMap<>();
	/** Wave Survival: best wave cleared (best), runs (wins), with whom (party). */
	public final Map<UUID, ArenaRecord> waveRecords = new HashMap<>();
	/** Wave Survival with two or more players: its own board, so solo and party records stay apart (waveRecords = solo). */
	public final Map<UUID, ArenaRecord> partyWaveRecords = new HashMap<>();
	/** Wave Survival's weekly run (5.88.0, arena/WaveWeekly): this week's solo and party board, and the week and seed they belong to. */
	public final Map<UUID, ArenaRecord> weeklyWaveRecords = new HashMap<>();
	public final Map<UUID, ArenaRecord> weeklyPartyWaveRecords = new HashMap<>();
	public long weeklyWaveWeek = Long.MIN_VALUE;
	public int weeklyWaveSeed = 0;
	/** Which record boards are in use: 0 = the ones from before the blessings (5.88.0), deleted on the first load after a backup. */
	public int waveBoards = WAVE_BOARDS;
	private static final int WAVE_BOARDS = 1;
	/** The best wave each player had on the deleted boards, kept until they log in (arena/WaveProgress fills their data from it). */
	public final Map<UUID, Integer> oldWaveBest = new HashMap<>();

	public static AuraState create() {
		AuraState state = new AuraState();
		state.fresh = true;
		return state;
	}

	public static AuraState load(CompoundTag tag, HolderLookup.Provider registries) {
		AuraState state = new AuraState();
		state.cooldownsDisabled = tag.getBoolean("cooldownsDisabled");
		state.allLocked = tag.getBoolean("allLocked");
		state.arenaMapVersion = tag.getInt("arenaMapVersion");
		state.altarLayout = tag.getString("altarLayout");
		state.nextStormAt = tag.getLong("nextStormAt");
		guard("storms", () -> com.toast.aurapoints.weather.Storms.read(tag, "storms"));
		guard("shrines", () -> com.toast.aurapoints.shrine.Shrines.read(tag));
		state.arenaBuildId = tag.getInt("arenaBuildId");
		readRecords(tag.getList("dpsRecords", CompoundTag.TAG_COMPOUND), state.dpsRecords);
		readRecords(tag.getList("rotationRecords", CompoundTag.TAG_COMPOUND), state.rotationRecords);
		readRecords(tag.getList("duelRecords", CompoundTag.TAG_COMPOUND), state.duelRecords);
		readRecords(tag.getList("waveRecords", CompoundTag.TAG_COMPOUND), state.waveRecords);
		readRecords(tag.getList("partyWaveRecords", CompoundTag.TAG_COMPOUND), state.partyWaveRecords);
		// before 5.8.0 one board held both: a best that came from a party moves over
		for (var it = state.waveRecords.entrySet().iterator(); it.hasNext(); ) {
			var e = it.next();
			if (e.getValue().party.contains(", ") && !state.partyWaveRecords.containsKey(e.getKey())) {
				state.partyWaveRecords.put(e.getKey(), e.getValue());
				it.remove();
			}
		}
		readRecords(tag.getList("weeklyWaveRecords", CompoundTag.TAG_COMPOUND), state.weeklyWaveRecords);
		readRecords(tag.getList("weeklyPartyWaveRecords", CompoundTag.TAG_COMPOUND), state.weeklyPartyWaveRecords);
		if (tag.contains("weeklyWaveWeek")) state.weeklyWaveWeek = tag.getLong("weeklyWaveWeek");
		state.weeklyWaveSeed = tag.getInt("weeklyWaveSeed");
		CompoundTag old = tag.getCompound("oldWaveBest");
		for (String key : old.getAllKeys()) guard("old wave best " + key, () -> state.oldWaveBest.put(UUID.fromString(key), old.getInt(key)));
		state.waveBoards = tag.getInt("waveBoards");
		guard("the old wave boards", () -> com.toast.aurapoints.arena.WaveProgress.retireOldBoards(state, WAVE_BOARDS));
		ListTag list = tag.getList("players", CompoundTag.TAG_COMPOUND);
		for (int i = 0; i < list.size(); i++) state.readPlayer(list.getCompound(i), false);
		ListTag kept = tag.getList("playersUnreadable", CompoundTag.TAG_COMPOUND);
		for (int i = 0; i < kept.size(); i++) state.readPlayer(kept.getCompound(i), true);
		return state;
	}

	/** One player entry; on any error it is kept as it is (see unreadablePlayers) instead of failing the whole load. */
	private void readPlayer(CompoundTag entry, boolean retry) {
		try {
			UUID id = entry.getUUID("uuid");
			if (retry && playerData.containsKey(id)) {
				// the player has newer data from the main list: keep the old entry untouched for a manual restore
				unreadablePlayers.add(entry.copy());
				return;
			}
			playerData.put(id, AuraPlayerData.readNbt(entry.getCompound("data")));
			if (retry) com.toast.aurapoints.AuraPoints.LOGGER.warn("Aura data: an entry kept as unreadable reads fine now, restored for {}.", id);
		} catch (RuntimeException e) {
			unreadablePlayers.add(entry.copy());
			com.toast.aurapoints.AuraPoints.LOGGER.error("Aura data: can't read a player entry ({}), kept as it is under \"playersUnreadable\" - "
					+ "that player starts fresh until it is restored.", entry.contains("uuid") ? safeId(entry) : "no uuid", e);
		}
	}

	private static String safeId(CompoundTag entry) {
		try {
			return entry.getUUID("uuid").toString();
		} catch (RuntimeException e) {
			return "bad uuid";
		}
	}

	/** Runs one part of load/save; an error there is logged and the rest still loads or saves. */
	private static void guard(String part, Runnable run) {
		try {
			run.run();
		} catch (RuntimeException e) {
			com.toast.aurapoints.AuraPoints.LOGGER.error("Aura data: {} failed, skipped - the rest is unaffected.", part, e);
		}
	}

	/** The state of the running server, looked up once (it's asked for many times every tick). */
	private static volatile MinecraftServer cachedServer;
	private static volatile AuraState cached;

	public static AuraState get(MinecraftServer server) {
		AuraState state = cached;
		if (state != null && cachedServer == server) return state;
		ServerLevel overworld = server.overworld();
		state = overworld.getDataStorage().computeIfAbsent(
				new SavedData.Factory<>(AuraState::create, AuraState::load, null),
				ID
		);
		if (state.fresh) {
			state.fresh = false;
			backUpUnloadable(server);
		}
		cached = state;
		cachedServer = server;
		return state;
	}

	/**
	 * Started empty although a save file is there: vanilla could not load it (it logs "Error loading saved data") and the
	 * next save would write the empty state over everyone's progress. Copy the file aside first so it can be restored.
	 */
	private static void backUpUnloadable(MinecraftServer server) {
		Path file = server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(ID + ".dat");
		if (!Files.exists(file)) return;
		Path backup = file.resolveSibling(ID + ".unloadable-" + System.currentTimeMillis() + ".dat");
		try {
			Files.copy(file, backup);
			com.toast.aurapoints.AuraPoints.LOGGER.error("Aura data: {} exists but could not be loaded - ALL players start fresh. "
					+ "The file was copied to {}; stop the server and restore it from there.", file, backup);
		} catch (java.io.IOException e) {
			com.toast.aurapoints.AuraPoints.LOGGER.error("Aura data: {} could not be loaded AND not backed up - stop the server before it saves.", file, e);
		}
	}

	/**
	 * Writes the file now if anything changed. Called on logout: vanilla writes the player's own file (inventory) right
	 * then, while this one would wait for the next autosave - a crash in between left the two out of step, so a
	 * stashed twist hotbar or a kept Mjolnir could be lost (stash not on disk) or handed out twice (hand-back not on disk).
	 */
	public void saveNow(MinecraftServer server) {
		if (!isDirty()) return;
		try {
			save(server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(ID + ".dat").toFile(), server.registryAccess());
		} catch (RuntimeException e) {
			com.toast.aurapoints.AuraPoints.LOGGER.error("Aura data: saving on logout failed, the next autosave tries again.", e);
			setDirty();
		}
	}

	/** The server is stopping: the next one (single player) loads its own. */
	public static void forget() {
		cached = null;
		cachedServer = null;
	}

	public AuraPlayerData getOrCreate(UUID playerId) {
		return playerData.computeIfAbsent(playerId, id -> new AuraPlayerData());
	}

	/** True if this player has saved aura data (getOrCreate would not make a new entry). */
	public boolean has(UUID playerId) {
		return playerData.containsKey(playerId);
	}

	/** Every player with saved aura data. */
	public java.util.Set<UUID> playerIds() {
		return java.util.Collections.unmodifiableSet(playerData.keySet());
	}

	/** Call after any mutation to a returned {@link AuraPlayerData} to ensure it gets saved. */
	public void markDirty() {
		this.setDirty();
	}

	@Override
	public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
		ListTag list = new ListTag();
		for (Map.Entry<UUID, AuraPlayerData> entry : playerData.entrySet()) {
			CompoundTag wrapper = new CompoundTag();
			wrapper.putUUID("uuid", entry.getKey());
			wrapper.put("data", entry.getValue().writeNbt());
			list.add(wrapper);
		}
		tag.put("players", list);
		if (!unreadablePlayers.isEmpty()) tag.put("playersUnreadable", unreadablePlayers.copy());
		tag.putBoolean("cooldownsDisabled", cooldownsDisabled);
		tag.putBoolean("allLocked", allLocked);
		tag.putInt("arenaMapVersion", arenaMapVersion);
		tag.putString("altarLayout", altarLayout);
		tag.putLong("nextStormAt", nextStormAt);
		guard("saving storms", () -> tag.put("storms", com.toast.aurapoints.weather.Storms.write()));
		guard("saving shrines", () -> com.toast.aurapoints.shrine.Shrines.write(tag));
		tag.putInt("arenaBuildId", arenaBuildId);
		tag.put("dpsRecords", writeRecords(dpsRecords));
		tag.put("rotationRecords", writeRecords(rotationRecords));
		tag.put("duelRecords", writeRecords(duelRecords));
		tag.put("waveRecords", writeRecords(waveRecords));
		tag.put("partyWaveRecords", writeRecords(partyWaveRecords));
		tag.put("weeklyWaveRecords", writeRecords(weeklyWaveRecords));
		tag.put("weeklyPartyWaveRecords", writeRecords(weeklyPartyWaveRecords));
		tag.putLong("weeklyWaveWeek", weeklyWaveWeek);
		tag.putInt("weeklyWaveSeed", weeklyWaveSeed);
		tag.putInt("waveBoards", waveBoards);
		CompoundTag old = new CompoundTag();
		oldWaveBest.forEach((id, best) -> old.putInt(id.toString(), best));
		tag.put("oldWaveBest", old);
		return tag;
	}

	private static ListTag writeRecords(Map<UUID, ArenaRecord> records) {
		ListTag list = new ListTag();
		for (Map.Entry<UUID, ArenaRecord> e : records.entrySet()) {
			CompoundTag r = new CompoundTag();
			r.putUUID("uuid", e.getKey());
			r.putString("name", e.getValue().name);
			r.putDouble("best", e.getValue().best);
			r.putInt("wins", e.getValue().wins);
			r.putInt("losses", e.getValue().losses);
			if (!e.getValue().party.isEmpty()) r.putString("party", e.getValue().party);
			list.add(r);
		}
		return list;
	}

	private static void readRecords(ListTag list, Map<UUID, ArenaRecord> into) {
		for (int i = 0; i < list.size(); i++) {
			CompoundTag r = list.getCompound(i);
			try {
				ArenaRecord record = new ArenaRecord(r.getString("name"));
				record.best = r.getDouble("best");
				record.wins = r.getInt("wins");
				record.losses = r.getInt("losses");
				record.party = r.getString("party");
				into.put(r.getUUID("uuid"), record);
			} catch (RuntimeException e) {
				com.toast.aurapoints.AuraPoints.LOGGER.warn("Aura data: skipped a bad arena board entry {}", r, e);
			}
		}
	}
}
