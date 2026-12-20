package com.toast.aurapoints.arena;

import com.toast.aurapoints.ability.Branch;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.data.AuraPlayerData;
import com.toast.aurapoints.data.AuraState;
import com.toast.aurapoints.menu.AuraCards;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Wave Survival: the aura, then the branch, as cards (5.89.0), before anything else in a boss break or at a checkpoint start.
 * A player's blessings wait for their own pick (they depend on the aura), the twist vote and the next wave for everyone's.
 * No answer in WAVES_AURA_PICK_SECONDS = everything stays as it is. What may be switched is still up to Match and Branch.
 */
final class WaveAuraPick implements WaveModule {

	private enum Stage { AURA, BRANCH, DONE }

	private static final class Pick {
		Stage stage;
		int ticks;
		/** Opened again with the chat button: nothing waits for this one. */
		boolean again;
	}

	private static final class State {
		final Map<UUID, Pick> picks = new HashMap<>();
	}

	/** After the last pick, before the blessing cards: the burst plays out first. */
	private static final int GAP_TICKS = 12;

	private static Map<UUID, Pick> picks(Waves.Run run) {
		return run.state(State.class, State::new).picks;
	}

	static boolean enabled() {
		return AuraConfig.WAVES_AURA_PICK_SECONDS > 0;
	}

	/** This player's other choices wait. */
	static boolean choosing(Waves.Run run, UUID player) {
		Pick p = picks(run).get(player);
		return p != null && !p.again;
	}

	private static AuraPlayerData data(ServerPlayer p) {
		return AuraState.get(p.getServer()).getOrCreate(p.getUUID());
	}

	/** True when this player has an aura or a branch to choose from at all. */
	static boolean hasChoice(ServerPlayer p) {
		AuraPlayerData data = data(p);
		return data.aura != null && (WaveAuras.unlocked(p, data).size() > 1 || Branch.blocker(data) == null);
	}

	/** Opens the cards: the aura first, or straight the branch for someone with a single aura. */
	static boolean begin(Waves.Run run, ServerPlayer p, boolean again) {
		if (!enabled() || !hasChoice(p)) return false;
		AuraPlayerData data = data(p);
		Pick pick = new Pick();
		pick.again = again;
		picks(run).put(p.getUUID(), pick);
		if (WaveAuras.unlocked(p, data).size() > 1) {
			stage(pick, Stage.AURA);
			AuraCards.waveAuras(p, WaveAuras.unlocked(p, data), pick.ticks, again);
		} else branch(run, p, pick);
		return true;
	}

	/** The chat button while the cards are still open on the server: the same cards, the same time left. */
	static void show(Waves.Run run, ServerPlayer p) {
		Pick pick = picks(run).get(p.getUUID());
		if (pick == null || pick.stage == Stage.DONE) return;
		if (pick.stage == Stage.AURA) AuraCards.waveAuras(p, WaveAuras.unlocked(p, data(p)), pick.ticks, true);
		else AuraCards.branches(p, true, pick.ticks);
	}

	private static void stage(Pick pick, Stage stage) {
		pick.stage = stage;
		pick.ticks = stage == Stage.DONE ? GAP_TICKS : AuraConfig.WAVES_AURA_PICK_SECONDS * 20;
	}

	private static void branch(Waves.Run run, ServerPlayer p, Pick pick) {
		if (Branch.blocker(data(p)) != null) {
			done(run, p);
			return;
		}
		stage(pick, Stage.BRANCH);
		AuraCards.branches(p, true, pick.ticks);
	}

	/** The aura is chosen (a new one, or their own card): on to its branches. */
	static void auraPicked(Waves.Run run, ServerPlayer p) {
		Pick pick = picks(run).get(p.getUUID());
		if (pick != null && pick.stage == Stage.AURA) branch(run, p, pick);
	}

	/** True while the aura cards are up: a click on their own aura is an answer, not a mistake. */
	static boolean pickingAura(Waves.Run run, ServerPlayer p) {
		Pick pick = picks(run).get(p.getUUID());
		return pick != null && pick.stage == Stage.AURA;
	}

	/** Chosen, kept or out of time. */
	static void done(Waves.Run run, ServerPlayer p) {
		Pick pick = picks(run).get(p.getUUID());
		if (pick == null || pick.stage == Stage.DONE) return;
		AuraCards.close(p);
		stage(pick, Stage.DONE);
	}

	@Override
	public void onBreakTick(ServerLevel arena, Waves.Run run, List<ServerPlayer> players, int ticksLeft) {
		Map<UUID, Pick> picks = picks(run);
		for (ServerPlayer p : players) {
			Pick pick = picks.get(p.getUUID());
			if (pick == null) continue;
			if (--pick.ticks <= 0) {
				if (pick.stage == Stage.DONE) picks.remove(p.getUUID());
				else done(run, p);
			} else if (pick.stage != Stage.DONE && pick.ticks % 20 == 0) AuraCards.time(p, pick.ticks);
		}
	}

	@Override
	public boolean holdsBreak(Waves.Run run, List<ServerPlayer> players) {
		for (ServerPlayer p : players) if (choosing(run, p.getUUID())) return true;
		return false;
	}

	@Override
	public boolean holdsTwistVote(Waves.Run run) {
		for (Pick p : picks(run).values()) if (!p.again) return true;
		return false;
	}

	@Override
	public void onWaveStart(ServerLevel arena, Waves.Run run, List<ServerPlayer> players) {
		for (ServerPlayer p : players) if (picks(run).containsKey(p.getUUID())) AuraCards.close(p);
		picks(run).clear();
	}

	@Override
	public void onLeave(ServerPlayer player, Waves.Run run) {
		if (picks(run).remove(player.getUUID()) != null) AuraCards.close(player);
	}

	@Override
	public void onEnd(MinecraftServer server, ServerLevel arena, Waves.Run run) {
		for (UUID id : picks(run).keySet()) {
			ServerPlayer p = server == null ? null : server.getPlayerList().getPlayer(id);
			if (p != null) AuraCards.close(p);
		}
		picks(run).clear();
	}
}
