package com.toast.aurapoints.arena;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.toast.aurapoints.AuraPoints;
import com.toast.aurapoints.ability.AuraFx;
import com.toast.aurapoints.ability.AuraSounds;
import com.toast.aurapoints.ability.AuraStats;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.cosmetic.Cosmetics;
import com.toast.aurapoints.data.AuraPlayerData;
import com.toast.aurapoints.data.AuraState;
import com.toast.aurapoints.shim.fml.loading.FMLPaths;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What a player keeps from Wave Survival (5.88.0): the highest wave cleared in any run (it earns the wave cosmetics) and
 * their checkpoints. Clearing wave 10, 20 ... opens a start at the wave after it, for players who own the checkpoint
 * before it and played at least WAVES_CHECKPOINT_MIN_WAVES of its waves in that run. Both were filled once from the
 * best_wave stat and the record boards from before the blessings, which {@link #retireOldBoards} backs up and deletes.
 */
public final class WaveProgress {

	private WaveProgress() {
	}

	/** Player -> {block of waves, waves of it played}: what the checkpoint rule asks for. Part of the run. */
	static final class State {
		final Map<UUID, int[]> played = new HashMap<>();
	}

	// ---------------------------------------------------------------
	// Checkpoints
	// ---------------------------------------------------------------

	static int every() {
		return AuraConfig.WAVES_CHECKPOINT_ENABLED ? Math.max(0, AuraConfig.WAVES_CHECKPOINT_EVERY) : 0;
	}

	/** The waves this player can start at besides 1 (11, 21 ...), lowest first. */
	static List<Integer> starts(AuraPlayerData data) {
		List<Integer> out = new ArrayList<>();
		int every = every();
		if (every > 0) for (int c = every; c <= data.waveCheckpoint; c += every) out.add(c + 1);
		return out;
	}

	/** Is {@code start} a wave a run can begin at (1, or the wave after a checkpoint)? */
	static boolean isStart(int start) {
		int every = every();
		return start == 1 || every > 0 && start > every && (start - 1) % every == 0;
	}

	/** Boss waves skipped by a start: that many blessing picks. */
	static int blessingPicks(int start) {
		int every = AuraConfig.WAVES_BOSS_EVERY;
		return every <= 0 ? 0 : Math.max(0, start - 1) / every;
	}

	/** Twist votes skipped by a start. */
	static int twistVotes(int start) {
		int every = AuraConfig.WAVES_TWIST_EVERY;
		return !AuraConfig.WAVES_TWIST_ENABLED || every <= 0 ? 0 : Math.max(0, start - 1) / every;
	}

	/** A wave was cleared with this player in it: the best wave, the cosmetics, and maybe the next checkpoint. */
	static void cleared(Waves.Run run, ServerPlayer p) {
		AuraState state = AuraState.get(p.getServer());
		AuraPlayerData data = state.getOrCreate(p.getUUID());
		if (run.wave > data.waveBest) {
			data.waveBest = run.wave;
			state.markDirty();
			Cosmetics.checkEarned(p);
		}
		int every = every();
		if (every <= 0) return;
		int block = (run.wave - 1) / every;
		int[] seen = run.state(State.class, State::new).played.computeIfAbsent(p.getUUID(), k -> new int[]{block, 0});
		if (seen[0] != block) {
			seen[0] = block;
			seen[1] = 0;
		}
		seen[1]++;
		if (run.wave % every != 0 || data.waveCheckpoint >= run.wave) return;
		int need = Math.min(every, Math.max(1, AuraConfig.WAVES_CHECKPOINT_MIN_WAVES));
		if (data.waveCheckpoint < run.wave - every) {
			p.sendSystemMessage(Component.literal("⚑ No checkpoint for wave " + (run.wave + 1) + " yet: clear wave " + (data.waveCheckpoint + every) + " first.").withStyle(ChatFormatting.GRAY));
			return;
		}
		if (seen[1] < need) {
			p.sendSystemMessage(Component.literal("⚑ No checkpoint for wave " + (run.wave + 1) + " yet: play at least " + need + " of the " + every + " waves before it (" + seen[1] + " now).").withStyle(ChatFormatting.GRAY));
			return;
		}
		data.waveCheckpoint = run.wave;
		state.markDirty();
		p.sendSystemMessage(Component.literal("⚑ Checkpoint! ").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD)
				.append(Component.literal("You can start a run at wave " + (run.wave + 1) + " from now on.").withStyle(s -> s.withColor(ChatFormatting.YELLOW).withBold(false))));
		AuraFx.helix(p, AuraFx.dust(0xFFC83D, 1.3f), 30, 1.0, 2.6);
		AuraFx.burst(p.serverLevel(), p.getX(), p.getY() + 2.6, p.getZ(), ParticleTypes.WAX_ON, 24, 0.5, 0.4);
		AuraFx.sound(p.serverLevel(), p, AuraSounds.WAVE_CHECKPOINT.value(), 1f, 1f);
	}

	// ---------------------------------------------------------------
	// Filled once, from before 5.88.0
	// ---------------------------------------------------------------

	/** On login: the best wave and checkpoint from the best_wave stat and the old boards. Only once; the stat isn't read again. */
	public static void fill(ServerPlayer player, AuraPlayerData data, AuraState state) {
		if (data.waveFilled) return;
		int stat = player.getStats().getValue(Stats.CUSTOM.get(AuraStats.BEST_WAVE));
		fill(data, stat, state.oldWaveBest.getOrDefault(player.getUUID(), 0));
		state.oldWaveBest.remove(player.getUUID());
		state.markDirty();
		if (data.waveBest > 0) AuraPoints.LOGGER.info("[arena] {}: best wave {} and checkpoint {} filled from the old stat and boards", player.getGameProfile().getName(), data.waveBest, data.waveCheckpoint);
	}

	static void fill(AuraPlayerData data, int stat, int board) {
		if (data.waveFilled) return;
		int best = Math.max(Math.max(0, stat), Math.max(0, board));
		data.waveBest = Math.max(data.waveBest, best);
		// counted in config steps even while checkpoints are switched off, so switching them on later loses nobody's
		int every = Math.max(1, AuraConfig.WAVES_CHECKPOINT_EVERY);
		data.waveCheckpoint = Math.max(data.waveCheckpoint, best / every * every);
		data.waveFilled = true;
	}

	/** The login wipe and /aura resetprogress: wave progress starts over, and nothing old comes back. */
	public static void wipe(ServerPlayer player, AuraPlayerData data) {
		data.waveBest = 0;
		data.waveCheckpoint = 0;
		data.waveFilled = true;
		if (player.getServer() != null) AuraState.get(player.getServer()).oldWaveBest.remove(player.getUUID());
	}

	public static final String BACKUP = "aurapoints-wave-records-before-5.88.0";

	/**
	 * While the world data loads: the boards from before the blessings go, once. They are written to
	 * config/aurapoints-wave-records-before-5.88.0.json first; if that fails they stay and the next start tries again.
	 */
	public static void retireOldBoards(AuraState state, int version) {
		if (state.waveBoards >= version) return;
		if (!state.waveRecords.isEmpty() || !state.partyWaveRecords.isEmpty()) {
			Path file;
			try {
				file = backUp(state);
			} catch (IOException | RuntimeException e) {
				AuraPoints.LOGGER.error("Wave Survival: the old record boards could not be backed up, so they stay for now - the next start tries again.", e);
				return;
			}
			for (var board : List.of(state.waveRecords, state.partyWaveRecords)) {
				for (var e : board.entrySet()) if (e.getValue().best > 0) state.oldWaveBest.merge(e.getKey(), (int) e.getValue().best, Math::max);
			}
			AuraPoints.LOGGER.info("Wave Survival: the record boards from before the blessings were cleared ({} solo, {} party), backup: {}",
					state.waveRecords.size(), state.partyWaveRecords.size(), file);
			state.waveRecords.clear();
			state.partyWaveRecords.clear();
		}
		state.waveBoards = version;
		state.markDirty();
	}

	/** Writes both boards to a new file (an older backup with other contents is never overwritten). */
	private static Path backUp(AuraState state) throws IOException {
		JsonObject json = new JsonObject();
		json.addProperty("_info", "Wave Survival record boards from before 5.88.0 (blessings). Deleted from the game when the new boards came; kept here only to look up.");
		json.add("solo", board(state.waveRecords));
		json.add("party", board(state.partyWaveRecords));
		String text = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(json) + "\n";
		Path dir = FMLPaths.CONFIGDIR.get();
		Files.createDirectories(dir);
		for (int n = 1; ; n++) {
			Path file = dir.resolve(BACKUP + (n == 1 ? "" : "-" + n) + ".json");
			if (Files.exists(file)) {
				if (Files.readString(file, StandardCharsets.UTF_8).equals(text)) return file; // a crash before the world was saved: the same boards again
				continue;
			}
			Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
			Files.writeString(tmp, text, StandardCharsets.UTF_8);
			Files.move(tmp, file);
			return file;
		}
	}

	private static JsonArray board(Map<UUID, AuraState.ArenaRecord> records) {
		JsonArray out = new JsonArray();
		records.entrySet().stream().sorted((a, b) -> a.getValue().best != b.getValue().best ? Double.compare(b.getValue().best, a.getValue().best) : a.getKey().compareTo(b.getKey())).forEach(e -> {
			JsonObject r = new JsonObject();
			r.addProperty("uuid", e.getKey().toString());
			r.addProperty("name", e.getValue().name);
			r.addProperty("bestWave", (int) e.getValue().best);
			r.addProperty("runs", e.getValue().wins);
			if (!e.getValue().party.isEmpty()) r.addProperty("party", e.getValue().party);
			out.add(r);
		});
		return out;
	}
}
