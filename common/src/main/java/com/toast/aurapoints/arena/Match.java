package com.toast.aurapoints.arena;

import com.toast.aurapoints.ability.AuraSounds;
import com.toast.aurapoints.AuraCurrency;
import com.toast.aurapoints.ability.AuraFx;
import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.data.AuraState;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Arena matches for more than two: the ring, with modes.
 * <ul>
 * <li>TEAMS - two teams (2v2 up to 4v4, players dealt out in turn), best of MATCH_ROUNDS: a round ends when one team is
 * all knocked out. Teammates can't hurt each other.</li>
 * <li>FFA - everyone for themselves (3-8), best of MATCH_ROUNDS, last one standing takes the round.</li>
 * <li>KOTH - King of the Hill (2-8): a hill in the middle of the ring; standing on it alone scores a point a second,
 * first to MATCH_KOTH_TARGET (or the most when MATCH_KOTH_SECONDS run out) wins. Knocked out = back in
 * MATCH_KOTH_RESPAWN_SECONDS.</li>
 * <li>WAVES - Wave Survival (1-8, together): endless waves of mobs, see Waves. Knocked out = back in the next break;
 * late joiners step in during a break; over when everyone is down at once.</li>
 * <li>CRYSTAL - Hold the Crystal (1-8, together): keep the crystal in the middle standing, endless, see Crystal.
 * Knocked out = back in CRYSTAL_RESPAWN_SECONDS; lost when it breaks or everyone is down at once.</li>
 * </ul>
 * A host opens one (/aura arena match create &lt;mode&gt;), others join from the broadcast, the host starts it. Shares the
 * ring with Duel: only one of them at a time. Duel's own checks (isIn, canBeHurt, knockout ...) ask this class too,
 * so the arena's damage rules work for matches unchanged. Nothing is saved.
 */
public final class Match {

	private Match() {
	}

	public enum Mode {
		TEAMS("Team Battle", 4), FFA("Free-for-All", 3), KOTH("King of the Hill", 2), WAVES("Wave Survival", 1), CRYSTAL("Hold the Crystal", 1);

		final String displayName;
		final int minPlayers;

		Mode(String displayName, int minPlayers) {
			this.displayName = displayName;
			this.minPlayers = minPlayers;
		}

		public String id() {
			return name().toLowerCase(Locale.ROOT);
		}

		/** In a sentence: "the Team Battle", but "Hold the Crystal" without one more "the". */
		String named(boolean start) {
			return this == CRYSTAL ? displayName : (start ? "The " : "the ") + displayName;
		}

		/** Everyone on one side, against mobs. */
		boolean together() {
			return this == WAVES || this == CRYSTAL;
		}

		public static Mode byId(String id) {
			for (Mode m : values()) if (m.id().equalsIgnoreCase(id)) return m;
			return null;
		}
	}

	/** BREAK: Wave Survival between two waves. RETRY: everyone is down and the party is asked (WaveRetry), or has paid and rises. */
	private enum Phase { LOBBY, COUNTDOWN, FIGHT, KNOCKOUT, BREAK, RETRY }

	private static final class Game {
		final Mode mode;
		final UUID host;
		/** Everyone in it, in join order, with their name. */
		final Map<UUID, String> players = new LinkedHashMap<>();
		/** Player -> side (team 0/1, or their own number in FFA and KOTH). */
		final Map<UUID, Integer> side = new HashMap<>();
		final Map<UUID, Vec3> spawn = new HashMap<>();
		final Set<UUID> out = new HashSet<>();
		/** KOTH, CRYSTAL: knocked-out player -> tick they come back. */
		final Map<UUID, Long> respawnAt = new HashMap<>();
		int[] wins = new int[0];
		/** KOTH: hill points per side, and ticks held toward the next point. */
		int[] score = new int[0];
		int holdTicks, holder = -1;
		int rounds, round;
		Phase phase = Phase.LOBBY;
		int ticks;
		long lobbyEnds;
		/** WAVES: the mob side of the run. */
		Waves.Run run;
		/** CRYSTAL: the crystal and its mobs. */
		Crystal.State crystal;
		/** WAVES: the twist picked when the run was opened. */
		Waves.Modifier mod = Waves.Modifier.NONE;
		/** WAVES: the break after a boss wave, when players may switch aura (WaveAuras). */
		boolean auraSwitch;
		/** The break ran out while someone was still choosing: a short countdown follows once they are done. */
		boolean breakHeld;
		/** WAVES: this break's twist vote is still to open (a module may hold it back: blessings come first). */
		boolean twistPending;
		/** WAVES: the wave the run starts at (a checkpoint), and whether it is the weekly run. Picked in the lobby. */
		int startWave = 1;
		/** WAVES: begun by an owner at any wave (/aura waves start N): no checkpoint needed, nothing earned. */
		boolean admin;
		boolean weekly;
		/** WAVES, checkpoint start: twist votes to catch up on, and ticks until the next one opens. */
		int votesOwed, voteGap;
		/** WAVES: paused (5.42.1) - who did it, since when, and where each standing player is held (pos, then yaw/pitch). */
		boolean paused;
		String pausedBy = "";
		long pausedAt;
		final Map<UUID, Vec3[]> held = new HashMap<>();

		Game(Mode mode, ServerPlayer host, long now) {
			this.mode = mode;
			this.host = host.getUUID();
			this.lobbyEnds = now + Math.max(20, AuraConfig.MATCH_LOBBY_SECONDS) * 20L;
			players.put(host.getUUID(), host.getGameProfile().getName());
		}

		int sides() {
			return mode == Mode.TEAMS ? 2 : mode.together() ? 1 : players.size();
		}

		boolean alive(UUID id) {
			return players.containsKey(id) && !out.contains(id) && !respawnAt.containsKey(id);
		}

		String sideName(int s) {
			if (mode.together()) return "The party";
			if (mode == Mode.TEAMS) return s == 0 ? "Red Team" : "Blue Team";
			for (var e : side.entrySet()) if (e.getValue() == s) return players.get(e.getKey());
			return "?";
		}

		List<UUID> members(int s) {
			List<UUID> out = new ArrayList<>();
			for (UUID id : players.keySet()) if (side.getOrDefault(id, -1) == s) out.add(id);
			return out;
		}
	}

	private static Game current;

	// ---------------------------------------------------------------
	// Lobby
	// ---------------------------------------------------------------

	public static int create(ServerPlayer host, Mode mode) {
		return create(host, mode, Waves.Modifier.NONE);
	}

	public static int create(ServerPlayer host, Mode mode, Waves.Modifier mod) {
		return create(host, mode, mod, 1, false);
	}

	/** {@code start} = the wave to begin at (Wave Survival checkpoints), {@code weekly} = this week's run. */
	public static int create(ServerPlayer host, Mode mode, Waves.Modifier mod, int start, boolean weekly) {
		if (!AuraConfig.ARENA_ENABLED || !AuraConfig.MATCH_ENABLED) return fail(host, "Arena matches are switched off right now.");
		if (mode == Mode.WAVES && !AuraConfig.WAVES_ENABLED) return fail(host, "Wave Survival is switched off right now.");
		if (mode == Mode.CRYSTAL && !AuraConfig.CRYSTAL_ENABLED) return fail(host, "Hold the Crystal is switched off right now.");
		if (current != null) return fail(host, (current.mode == Mode.CRYSTAL ? "" : "A ") + current.mode.displayName + " is already " + (current.phase == Phase.LOBBY ? "open - " : "on - ") + "one at a time.");
		if (Duel.running()) return fail(host, "The ring is busy with a duel. Try again after.");
		if (Duel.isIn(host)) return fail(host, "You're in a duel.");
		if (weekly && !AuraConfig.WAVES_WEEKLY_ENABLED) return fail(host, "The weekly run is switched off right now.");
		if (start != 1 && !WaveProgress.isStart(start)) return fail(host, "A run can't start at wave " + start + ".");
		if (start != 1 && !WaveProgress.starts(AuraState.get(host.getServer()).getOrCreate(host.getUUID())).contains(start)) {
			return fail(host, "You haven't unlocked the start at wave " + start + ". If a friend has, open a normal run and pick the start once they have joined.");
		}
		current = new Game(mode, host, host.getServer().getTickCount());
		if (mode == Mode.WAVES && mod != null) current.mod = mod;
		if (mode == Mode.WAVES) {
			current.startWave = start;
			current.weekly = weekly;
		}
		host.getServer().getPlayerList().broadcastSystemMessage(Component.literal("⚔ " + host.getGameProfile().getName() + " opened a "
				+ (weekly ? "weekly " : "") + (current.mod == Waves.Modifier.NONE ? "" : current.mod.displayName + " ") + mode.displayName + (start > 1 ? " from wave " + start : "")
				+ " in the Aura Arena (" + mode.minPlayers + "-" + maxPlayers() + " players)! ").withStyle(ChatFormatting.GOLD)
				.append(button("[Join]", ChatFormatting.GREEN, "/aura arena match join", "Join " + mode.named(false))), false);
		host.sendSystemMessage(Component.literal("Start it once enough have joined: ").withStyle(ChatFormatting.GRAY)
				.append(button("[Start]", ChatFormatting.GREEN, "/aura arena match start", "Start the match"))
				.append(Component.literal(" "))
				.append(button("[Cancel]", ChatFormatting.RED, "/aura arena match leave", "Close the match")));
		offerStarts(host.getServer(), current);
		return 1;
	}

	/**
	 * /aura waves start N [twist], owners only: a run that begins at any wave right away, whether anyone has unlocked it or not.
	 * Their own open lobby comes along, else they start alone (friends can join in a break). From wave 2 on nobody earns
	 * anything in it: no Aura, Mastery XP, checkpoint, best wave or record.
	 */
	public static int adminWaves(ServerPlayer host, int wave, Waves.Modifier mod) {
		if (!AuraConfig.ARENA_ENABLED || !AuraConfig.MATCH_ENABLED || !AuraConfig.WAVES_ENABLED) return fail(host, "Wave Survival is switched off right now.");
		if (Duel.running()) return fail(host, "The ring is busy with a duel. Try again after.");
		Game g = current;
		if (g != null && (g.mode != Mode.WAVES || g.phase != Phase.LOBBY || !g.host.equals(host.getUUID()))) {
			return fail(host, "The arena is busy (" + g.mode.displayName + (g.phase == Phase.LOBBY ? ", open lobby" : "") + "). /aura arena match stop ends it.");
		}
		boolean opened = g == null;
		if (opened) g = current = new Game(Mode.WAVES, host, host.getServer().getTickCount());
		if (mod != null) g.mod = mod;
		g.weekly = false;
		g.startWave = wave;
		g.admin = wave > 1;
		if (start(host) == 1) {
			if (wave > 1) toPlayers(host.getServer(), g, Component.literal("⚑ Admin start at wave " + wave + ": nothing is earned in this run.").withStyle(ChatFormatting.GRAY));
			return 1;
		}
		// it could not begin: a lobby that was there before stays as it was
		if (opened) current = null;
		else {
			g.startWave = 1;
			g.admin = false;
		}
		return 0;
	}

	// ---- checkpoint starts (5.88.0): the party may begin at any checkpoint one of them has

	/** The starts this party has, besides wave 1. */
	private static List<Integer> partyStarts(MinecraftServer server, Game g) {
		List<Integer> best = List.of();
		for (ServerPlayer p : online(server, g, false)) {
			List<Integer> s = WaveProgress.starts(AuraState.get(server).getOrCreate(p.getUUID()));
			if (s.size() > best.size()) best = s;
		}
		return best;
	}

	/** The host's buttons for where the run begins (nothing if nobody has a checkpoint). */
	private static void offerStarts(MinecraftServer server, Game g) {
		ServerPlayer host = player(server, g.host);
		if (host == null || g.mode != Mode.WAVES || g.weekly) return;
		List<Integer> starts = partyStarts(server, g);
		if (starts.isEmpty()) return;
		MutableComponent line = Component.literal("Start at: ").withStyle(ChatFormatting.GRAY);
		line.append(button("[Wave 1]", g.startWave == 1 ? ChatFormatting.GREEN : ChatFormatting.YELLOW, "/aura arena match from 1", "The whole run. Only these set records."));
		for (int s : starts) {
			line.append(Component.literal(" ")).append(button("[Wave " + s + "]", g.startWave == s ? ChatFormatting.GREEN : ChatFormatting.YELLOW, "/aura arena match from " + s, startHover(s)));
		}
		host.sendSystemMessage(line);
	}

	static String startHover(int start) {
		return "You begin with " + WaveProgress.blessingPicks(start) + " blessing picks and " + WaveProgress.twistVotes(start) + " twist votes. The first "
				+ Math.max(0, AuraConfig.WAVES_CHECKPOINT_PAY_WAVES) + " waves pay " + Math.round(AuraConfig.WAVES_CHECKPOINT_PAY * 100) + "% Aura, skipped waves pay nothing. No records.";
	}

	/** /aura arena match from N: the host picks where the open run begins. */
	public static int startFrom(ServerPlayer player, int wave) {
		Game g = current;
		if (g == null || g.mode != Mode.WAVES || g.phase != Phase.LOBBY) return fail(player, "There's no open Wave Survival.");
		if (!g.host.equals(player.getUUID())) return fail(player, "Only " + g.players.get(g.host) + " (the host) can pick the start.");
		if (g.weekly && wave != 1) return fail(player, "The weekly run always starts at wave 1.");
		if (wave != 1 && !partyStarts(player.getServer(), g).contains(wave)) return fail(player, "Nobody in the party has the start at wave " + wave + ".");
		g.startWave = wave;
		toPlayers(player.getServer(), g, Component.literal("⚑ The run starts at wave " + wave + (wave > 1 ? " (no records, less Aura at first)." : ".")).withStyle(ChatFormatting.GOLD));
		offerStarts(player.getServer(), g);
		return 1;
	}

	// ---- buying a lost wave again (5.88.0, WaveRetry)

	/** /aura arena match retry in | no | confirm N. {@code confirm} = the share on the button, -1 for the other two. */
	public static int retry(ServerPlayer player, boolean in, int confirm) {
		Game g = current;
		if (g == null || g.mode != Mode.WAVES || g.phase != Phase.RETRY || !g.players.containsKey(player.getUUID()) || !WaveRetry.state(g.run).asking) {
			return fail(player, "There's no retry to pay for right now.");
		}
		if (g.paused) return fail(player, "The run is paused.");
		List<ServerPlayer> here = online(player.getServer(), g, false);
		return confirm >= 0 ? WaveRetry.confirm(player, g.run, here, confirm) : in ? WaveRetry.chipIn(player, g.run, here) : WaveRetry.decline(player, g.run, here);
	}

	private static int maxPlayers() {
		return Math.max(2, Math.min(8, AuraConfig.MATCH_MAX_PLAYERS));
	}

	public static int join(ServerPlayer player) {
		Game g = current;
		if (g != null && g.mode == Mode.WAVES && g.phase != Phase.LOBBY) return joinRun(player, g);
		if (g == null || g.phase != Phase.LOBBY) return fail(player, "There's no open match to join.");
		if (g.players.containsKey(player.getUUID())) return fail(player, "You're already in it.");
		if (Duel.isIn(player)) return fail(player, "You're in a duel.");
		if (g.players.size() >= maxPlayers()) return fail(player, "It's full (" + maxPlayers() + ").");
		g.players.put(player.getUUID(), player.getGameProfile().getName());
		toPlayers(player.getServer(), g, Component.literal("+ " + player.getGameProfile().getName() + " joined " + g.mode.named(false)
				+ " (" + g.players.size() + "/" + maxPlayers() + ")").withStyle(ChatFormatting.GREEN));
		if (g.mode == Mode.WAVES && !WaveProgress.starts(AuraState.get(player.getServer()).getOrCreate(player.getUUID())).isEmpty()) offerStarts(player.getServer(), g);
		return 1;
	}

	/** Leaves an open match (the host closes it); mid-match it's a forfeit. */
	public static int leave(ServerPlayer player) {
		Game g = current;
		if (g == null || !g.players.containsKey(player.getUUID())) return fail(player, "You're not in a match.");
		if (g.phase == Phase.LOBBY) {
			if (g.host.equals(player.getUUID())) {
				toPlayers(player.getServer(), g, Component.literal(g.mode.named(true) + " was closed.").withStyle(ChatFormatting.GRAY));
				current = null;
			} else {
				g.players.remove(player.getUUID());
				toPlayers(player.getServer(), g, Component.literal("- " + player.getGameProfile().getName() + " left " + g.mode.named(false)).withStyle(ChatFormatting.GRAY));
				player.sendSystemMessage(Component.literal("You left " + g.mode.named(false) + ".").withStyle(ChatFormatting.GRAY));
			}
			return 1;
		}
		forfeit(player, "left");
		return 1;
	}

	/** Wave Survival under way: in during a break (until it's full), else wait for one. */
	private static int joinRun(ServerPlayer player, Game g) {
		MinecraftServer server = player.getServer();
		if (g.players.containsKey(player.getUUID())) return fail(player, "You're already in it.");
		if (Duel.isIn(player)) return fail(player, "You're in a duel.");
		if (g.players.size() >= maxPlayers()) return fail(player, "It's full (" + maxPlayers() + ").");
		if (g.phase == Phase.RETRY) return fail(player, "The party is down on wave " + g.run.wave + " - join in the break after it, if they buy a retry.");
		if (g.phase != Phase.BREAK) {
			return fail(player, "Wave " + g.run.wave + " is being fought - join in the next break (when the ring is clear).");
		}
		if (!Arena.in(player) && !Arena.enter(player)) return 0;
		ServerLevel arena = Arena.level(server);
		if (arena == null) return 0;
		g.players.put(player.getUUID(), player.getGameProfile().getName());
		g.side.put(player.getUUID(), 0);
		// back after leaving: an Ultimate they used stays on cooldown, like everyone's
		boolean again = g.run.joinedAt.put(player.getUUID(), g.run.wave + 1) != null && AuraConfig.WAVES_REFILL_ENABLED;
		placeSpawns(g);
		ready(player, arena, g.spawn.get(player.getUUID()), !again);
		if (again) WaveRunRules.refill(player, g.run.bossWave());
		ArenaFx.title(player, Component.literal("Wave Survival").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD),
				Component.literal("You're in from wave " + (g.run.wave + 1)).withStyle(ChatFormatting.YELLOW));
		if (g.auraSwitch) offerAuras(g, player, Math.max(1, g.ticks / 20));
		WaveModules.each(x -> x.onJoin(player, g.run));
		toPlayers(server, g, Component.literal("+ " + player.getGameProfile().getName() + " joined the Wave Survival (" + g.players.size() + "/" + maxPlayers() + ")").withStyle(ChatFormatting.GREEN));
		return 1;
	}

	public static int start(ServerPlayer player) {
		Game g = current;
		MinecraftServer server = player.getServer();
		if (g == null || g.phase != Phase.LOBBY) return fail(player, "There's no open match.");
		if (!g.host.equals(player.getUUID())) return fail(player, "Only " + g.players.get(g.host) + " (the host) can start it.");
		g.players.keySet().removeIf(id -> player(server, id) == null);
		if (g.players.size() < g.mode.minPlayers) return fail(player, (g.mode == Mode.CRYSTAL ? "" : "A ") + g.mode.displayName + " needs at least " + g.mode.minPlayers + " players (" + g.players.size() + " now).");
		if (Duel.running()) return fail(player, "The ring is busy with a duel.");
		if (!g.admin && g.startWave > 1 && !partyStarts(server, g).contains(g.startWave)) {
			int wanted = g.startWave;
			g.startWave = 1;
			offerStarts(server, g);
			return fail(player, "Nobody here has the start at wave " + wanted + " any more. Set back to wave 1 - start again if that's fine.");
		}
		if (g.weekly && !AuraConfig.WAVES_WEEKLY_ENABLED) return fail(player, "The weekly run is switched off right now.");
		for (UUID id : g.players.keySet()) {
			ServerPlayer p = player(server, id);
			if (!Arena.in(p) && !Arena.enter(p)) return fail(player, g.players.get(id) + " can't come to the arena right now.");
		}
		begin(server, g);
		return 1;
	}

	/** Sides, spawn points, and the first round. */
	private static void begin(MinecraftServer server, Game g) {
		int i = 0;
		for (UUID id : g.players.keySet()) g.side.put(id, g.mode == Mode.TEAMS ? i++ % 2 : g.mode.together() ? 0 : i++);
		if (g.mode == Mode.WAVES) {
			g.run = g.weekly ? Waves.newRun(WaveWeekly.seed(), Waves.Modifier.NONE) : Waves.newRun(server, g.mod);
			g.run.weekly = g.weekly;
			g.run.admin = g.admin;
			g.run.firstWave = Math.max(1, g.startWave);
			g.run.wave = g.run.firstWave - 1;
			for (UUID id : g.players.keySet()) g.run.joinedAt.put(id, g.run.firstWave);
		}
		g.wins = new int[g.sides()];
		g.score = new int[g.sides()];
		g.rounds = g.mode == Mode.KOTH || g.mode.together() ? 1 : Math.max(1, AuraConfig.MATCH_ROUNDS);
		RingLayout layout = RingLayout.roll(g.weekly ? net.minecraft.util.RandomSource.create(g.run.seed) : server.overworld().getRandom(), g.mode);
		placeSpawns(g);
		Component title = Component.literal(g.mode.displayName).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD);
		MutableComponent lineup = Component.empty();
		if (g.mode == Mode.TEAMS) {
			lineup.append(Component.literal(String.join(", ", names(g, 0))).withStyle(ChatFormatting.RED))
					.append(Component.literal("  vs  ").withStyle(ChatFormatting.GOLD))
					.append(Component.literal(String.join(", ", names(g, 1))).withStyle(ChatFormatting.BLUE));
		} else {
			lineup.append(Component.literal(String.join(" · ", g.players.values())).withStyle(ChatFormatting.YELLOW));
		}
		server.getPlayerList().broadcastSystemMessage(Component.literal("⚔ ").withStyle(ChatFormatting.GOLD).append(title)
				.append(Component.literal(" in the Aura Arena (" + layout.displayName + "): ").withStyle(ChatFormatting.GOLD)).append(lineup).append(Component.literal(" "))
				.append(button("[Watch]", ChatFormatting.AQUA, "/aura arena spectate", "Spectate the match")), false);
		Component leaveTip = Component.literal("Leave any time: ").withStyle(ChatFormatting.GRAY).append(button("[/aura leave]", ChatFormatting.RED, "/aura leave", "Back to where you were before the arena"));
		toPlayers(server, g, leaveTip);
		com.toast.aurapoints.AuraPoints.LOGGER.info("[arena] {} with {}", g.mode, g.players.values());
		startRound(server, g);
	}

	private static List<String> names(Game g, int side) {
		List<String> out = new ArrayList<>();
		for (UUID id : g.members(side)) out.add(g.players.get(id));
		return out;
	}

	/** On a circle round the ring's middle: teams on opposite sides, everyone else spread evenly, facing the middle. */
	private static void placeSpawns(Game g) {
		double r = g.mode.together() ? 4 : Math.max(4, Math.min(Arena.RING_R - 3, AuraConfig.MATCH_SPAWN_RADIUS));
		int n = g.players.size(), k = 0;
		Map<Integer, Integer> perSide = new HashMap<>();
		for (UUID id : g.players.keySet()) {
			int s = g.side.get(id);
			double a;
			if (g.mode == Mode.TEAMS) {
				int idx = perSide.merge(s, 1, Integer::sum) - 1, size = g.members(s).size();
				a = (s == 0 ? -Math.PI / 2 : Math.PI / 2) + (idx - (size - 1) / 2.0) * 0.35;
			} else {
				// Wave Survival: back to back in the middle, between the gates
				a = (g.mode.together() ? -Math.PI / 4 : -Math.PI / 2) + Math.PI * 2 * k / n;
			}
			k++;
			double x = Math.cos(a) * r, dz = Math.sin(a) * r;
			g.spawn.put(id, new Vec3(0.5 + x, RingLayout.current.standY(x, dz), Arena.RING_Z + 0.5 + dz));
		}
	}

	private static float faceMiddle(Vec3 from) {
		return (float) Math.toDegrees(Math.atan2(-(0.5 - from.x), (Arena.RING_Z + 0.5) - from.z));
	}

	// ---------------------------------------------------------------
	// Rounds
	// ---------------------------------------------------------------

	private static void startRound(MinecraftServer server, Game g) {
		ServerLevel arena = Arena.level(server);
		if (arena == null) return;
		g.round++;
		g.phase = Phase.COUNTDOWN;
		g.ticks = Math.max(1, AuraConfig.DUEL_COUNTDOWN_SECONDS) * 20;
		g.out.clear();
		g.respawnAt.clear();
		ArenaBuilder.resetRing(arena);
		RingMotion.reset(arena, arena.getGameTime());
		RingMotion.stop();
		if (g.mode == Mode.CRYSTAL) g.crystal = Crystal.begin(arena, g.players.size());
		String which = g.mode == Mode.WAVES ? "Wave Survival" : g.mode == Mode.CRYSTAL ? "Hold the Crystal" : g.mode == Mode.KOTH ? "First to " + target() + " on the hill"
				: g.round > g.rounds ? "Sudden death!" : "Round " + g.round + " of " + g.rounds;
		for (UUID id : g.players.keySet()) {
			ServerPlayer p = player(server, id);
			if (p == null) continue;
			ready(p, arena, g.spawn.get(id));
			ArenaFx.title(p, Component.literal(which).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD), Component.literal(sideLine(g, id)).withStyle(sideColor(g, id)));
		}
	}

	private static String sideLine(Game g, UUID id) {
		if (g.mode == Mode.WAVES) return "Hold the ring as long as you can";
		if (g.mode == Mode.CRYSTAL) return AuraConfig.CRYSTAL_STAGE_AURA + " Aura for every " + waves(Math.max(1, AuraConfig.CRYSTAL_STAGE_WAVES)) + " you hold it";
		if (g.mode != Mode.TEAMS) return "Everyone for themselves";
		List<String> mates = names(g, g.side.get(id));
		mates.remove(g.players.get(id));
		return g.sideName(g.side.get(id)) + (mates.isEmpty() ? "" : " - with " + String.join(", ", mates));
	}

	private static ChatFormatting sideColor(Game g, UUID id) {
		if (g.mode != Mode.TEAMS) return ChatFormatting.YELLOW;
		return g.side.get(id) == 0 ? ChatFormatting.RED : ChatFormatting.BLUE;
	}

	/** Fresh on the spot, facing the middle: full health and food, no effects or fire, every cooldown ready. */
	private static void ready(ServerPlayer p, ServerLevel arena, Vec3 at) {
		ready(p, arena, at, true);
	}

	/** {@code cooldowns} false = leave them to the caller (Wave Survival's refill keeps a cooling Ultimate). */
	private static void ready(ServerPlayer p, ServerLevel arena, Vec3 at, boolean cooldowns) {
		p.setGameMode(GameType.ADVENTURE);
		p.teleportTo(arena, at.x, at.y, at.z, faceMiddle(at), 0f);
		p.setDeltaMovement(Vec3.ZERO);
		p.fallDistance = 0;
		p.removeAllEffects();
		p.clearFire();
		p.setHealth(p.getMaxHealth());
		p.getFoodData().setFoodLevel(20);
		p.getFoodData().setSaturation(5f);
		com.toast.aurapoints.ability.Stun.onLogout(p);
		com.toast.aurapoints.ability.Rooted.unlock(p);
		if (cooldowns) Arena.resetCooldowns(p);
	}

	private static int target() {
		return Math.max(1, AuraConfig.MATCH_KOTH_TARGET);
	}

	static void tick(MinecraftServer server) {
		Game g = current;
		if (g == null) return;
		if (g.phase == Phase.LOBBY) {
			if (server.getTickCount() > g.lobbyEnds) {
				toPlayers(server, g, Component.literal(g.mode.named(true) + " didn't start in time and was closed.").withStyle(ChatFormatting.GRAY));
				current = null;
			}
			return;
		}
		ServerLevel arena = Arena.level(server);
		if (arena == null) return;
		if (g.paused) {
			holdPaused(server, arena, g);
			return;
		}
		g.ticks--;
		switch (g.phase) {
			case COUNTDOWN -> {
				if (g.crystal != null) Crystal.idle(arena, g.crystal);
				for (UUID id : g.players.keySet()) {
					ServerPlayer p = player(server, id);
					if (p == null) continue;
					Vec3 at = g.spawn.get(id);
					if (p.position().distanceToSqr(at) > 0.25) p.teleportTo(arena, at.x, at.y, at.z, p.getYRot(), p.getXRot());
					ArenaFx.padColumn(arena, at, ArenaFx.rgbOf(AuraState.get(server).getOrCreate(id).aura));
					if (g.ticks > 0 && g.ticks % 20 == 0) {
						ArenaFx.countdown(p, Component.literal(String.valueOf(g.ticks / 20)).withStyle(ChatFormatting.YELLOW, ChatFormatting.BOLD));
						AuraFx.sound(arena, p, AuraSounds.NOTE_BLOCK_HAT.value(), 1f, 1f);
					}
				}
				if (g.ticks <= 0) {
					g.phase = Phase.FIGHT;
					g.ticks = g.mode == Mode.KOTH ? Math.max(10, AuraConfig.MATCH_KOTH_SECONDS) * 20 : Integer.MAX_VALUE;
					RingMotion.reset(arena, arena.getGameTime());
					for (UUID id : g.players.keySet()) {
						ServerPlayer p = player(server, id);
						if (p == null) continue;
						if (g.mode == Mode.WAVES) continue;
						ArenaFx.countdown(p, Component.literal("FIGHT!").withStyle(ChatFormatting.RED, ChatFormatting.BOLD));
						AuraFx.sound(arena, p, AuraSounds.NOTE_BLOCK_BELL.value(), 1f, 1.4f);
					}
					ArenaFx.shockwave(arena, 0xFFFFFF);
					ArenaFx.flashRing(net.minecraft.world.level.block.Blocks.WHITE_STAINED_GLASS, 12, arena.getGameTime());
					if (g.mode == Mode.CRYSTAL) for (ServerPlayer p : online(server, g, false)) com.toast.aurapoints.ability.Mage.fillMana(p);
					if (g.mode == Mode.WAVES) {
						for (ServerPlayer p : online(server, g, false)) com.toast.aurapoints.ability.Mage.fillMana(p);
						if (g.run.firstWave > 1) prepare(server, arena, g);
						else Waves.startWave(server, arena, g.run, online(server, g, false));
					}
				}
			}
			case FIGHT -> {
				RingMotion.tick(arena, arena.getGameTime());
				if (g.mode == Mode.WAVES) tickWaves(server, arena, g);
				else if (g.mode == Mode.CRYSTAL) tickCrystal(server, arena, g);
				else if (g.mode == Mode.KOTH) tickHill(server, arena, g);
				else if (server.getTickCount() % 10 == 0) {
					for (UUID id : g.players.keySet()) {
						ServerPlayer p = player(server, id);
						if (p != null) p.displayClientMessage(Component.literal("⚔ " + standing(g)).withStyle(ChatFormatting.GOLD), true);
					}
				}
			}
			case BREAK -> {
				var tw = g.run.twists;
				if (g.twistPending && !tw.open && g.voteGap-- <= 0 && !WaveModules.any(x -> x.holdsTwistVote(g.run))) {
					g.twistPending = false;
					g.breakHeld = false;
					int secs = Math.max(1, AuraConfig.WAVES_TWIST_VOTE_SECONDS) + 3;
					g.ticks = Math.max(g.ticks, secs * 20);
					if (g.votesOwed > 0) {
						// a checkpoint start: the votes of the skipped waves, one after another
						int nth = WaveProgress.twistVotes(g.run.firstWave) - g.votesOwed-- + 1;
						WaveTwists.openFor(server, g.run, online(server, g, false), nth * AuraConfig.WAVES_TWIST_EVERY);
						g.twistPending = g.votesOwed > 0;
						g.voteGap = 50; // time to see the card before the next vote
					} else WaveTwists.open(server, g.run, online(server, g, false), secs);
				}
				WaveModules.each(x -> x.onBreakTick(arena, g.run, online(server, g, false), g.ticks));
				if (tw.open) {
					List<ServerPlayer> here = online(server, g, false);
					// the vote ends 3s before the break does, or as soon as everyone has voted
					if (g.ticks <= 60 || WaveTwists.allVoted(tw, here)) {
						WaveTwists.resolve(server, g.run, here);
						g.ticks = Math.min(g.ticks, 60);
					} else if (g.ticks % 10 == 0) WaveTwists.bar(tw, here, g.ticks);
				} else if (g.ticks % 20 == 0 && g.ticks > 0) {
					Component bar = Component.literal("☠ Wave " + (g.run.wave + 1) + " in " + g.ticks / 20 + "s").withStyle(ChatFormatting.YELLOW);
					for (ServerPlayer p : online(server, g, false)) p.displayClientMessage(bar, true);
				}
				if (g.ticks > 0) return;
				if (g.twistPending || tw.open || WaveModules.any(x -> x.holdsBreak(g.run, online(server, g, false)))) {
					g.ticks = 1; // ask again next tick
					g.breakHeld = true;
					return;
				}
				if (g.breakHeld) {
					// the wave never starts on top of the last click
					g.breakHeld = false;
					g.ticks = 60;
					return;
				}
				g.phase = Phase.FIGHT;
				g.auraSwitch = false;
				g.ticks = Integer.MAX_VALUE;
				Waves.startWave(server, arena, g.run, online(server, g, false));
			}
			case RETRY -> tickRetry(server, arena, g);
			case KNOCKOUT -> {
				if (g.ticks > 0) return;
				int best = -1, top = -1;
				boolean tie = false;
				for (int s = 0; s < g.wins.length; s++) {
					if (g.wins[s] > top) {
						top = g.wins[s];
						best = s;
						tie = false;
					} else if (g.wins[s] == top) tie = true;
				}
				// first to a majority, or the last round played
				if (!tie && (top > g.rounds / 2 || g.round >= g.rounds)) {
					finish(server, g, best);
				} else {
					if (g.round >= g.rounds) {
						g.rounds = g.round + 1;
						toPlayers(server, g, Component.literal("⚔ It's a tie - sudden death!").withStyle(ChatFormatting.RED));
					}
					startRound(server, g);
				}
			}
			default -> {
			}
		}
	}

	/** "3 left · Red 1 – 0 Blue" style line for the action bar. */
	private static String standing(Game g) {
		int alive = 0;
		for (UUID id : g.players.keySet()) if (g.alive(id)) alive++;
		if (g.mode == Mode.WAVES && g.phase == Phase.RETRY) return (g.paused ? "paused · " : "") + "wave " + g.run.wave + " · " + (WaveRetry.state(g.run).asking ? "everyone is down, retry?" : "starting over");
		if (g.mode == Mode.WAVES) return g.run == null ? alive + " in" : (g.paused ? "paused · " : "") + "wave " + g.run.wave + " · " + g.run.left() + " left · " + alive + " standing";
		if (g.mode == Mode.CRYSTAL) return g.crystal == null ? alive + " in" : "crystal " + Math.round(g.crystal.share() * 100) + "% · wave " + (g.crystal.held() + 1) + " · " + alive + " standing";
		if (g.mode == Mode.TEAMS) return "Red " + g.wins[0] + " – " + g.wins[1] + " Blue · " + alive + " standing";
		return "Round " + Math.min(g.round, g.rounds) + "/" + g.rounds + " · " + alive + " standing";
	}

	// ---------------------------------------------------------------
	// Wave Survival (the mobs are Waves')
	// ---------------------------------------------------------------

	/** The players in this match who are online (standing only, or all). */
	private static List<ServerPlayer> online(MinecraftServer server, Game g, boolean standingOnly) {
		List<ServerPlayer> out = new ArrayList<>();
		for (UUID id : g.players.keySet()) {
			ServerPlayer p = player(server, id);
			if (p != null && (!standingOnly || g.alive(id))) out.add(p);
		}
		return out;
	}

	/** A checkpoint start: before the first wave everyone picks the blessings and votes on the twists of the skipped ones. */
	private static void prepare(MinecraftServer server, ServerLevel arena, Game g) {
		int picks = WaveProgress.blessingPicks(g.run.firstWave);
		g.phase = Phase.BREAK;
		g.breakHeld = false;
		// the skipped boss waves would each have offered it
		g.auraSwitch = AuraConfig.WAVES_AURA_SWITCH;
		g.votesOwed = WaveProgress.twistVotes(g.run.firstWave);
		g.twistPending = g.votesOwed > 0;
		g.voteGap = 0;
		int secs = Waves.breakSeconds(g.run);
		for (WaveModule x : WaveModules.ALL) secs = x.breakSeconds(g.run, secs);
		g.ticks = secs * 20;
		int breakSecs = secs;
		List<ServerPlayer> here = online(server, g, false);
		for (ServerPlayer p : here) {
			ArenaFx.title(p, Component.literal("Start at wave " + g.run.firstWave).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD),
					Component.literal(picks + " blessing picks, " + g.votesOwed + " twist votes").withStyle(ChatFormatting.GRAY));
			AuraFx.sound(arena, p, AuraSounds.WAVE_CHECKPOINT.value(), 0.8f, 1f);
			if (picks > 0) WaveBlessings.owePicks(g.run, p, picks);
		}
		if (g.auraSwitch) for (ServerPlayer p : here) offerAuras(g, p, breakSecs);
		WaveModules.each(x -> x.onBreakStart(arena, g.run, here, breakSecs));
	}

	/** Everyone is down: the party may buy the wave again, else the run is over. */
	private static void overrun(MinecraftServer server, Game g) {
		ServerLevel arena = Arena.level(server);
		if (!WaveRetry.open(server, arena, g.run, g.players, online(server, g, false))) {
			finishWaves(server, g, false);
			return;
		}
		g.phase = Phase.RETRY;
		g.ticks = WaveRetry.seconds() * 20;
		RingMotion.stop();
		Waves.resetWave(arena, g.run);
	}

	private static void tickRetry(MinecraftServer server, ServerLevel arena, Game g) {
		List<ServerPlayer> here = online(server, g, false);
		WaveRetry.State s = WaveRetry.state(g.run);
		if (s.asking) {
			switch (WaveRetry.tick(server, arena, g.run, here, g.ticks)) {
				case WAIT -> {
				}
				case OVER -> finishWaves(server, g, false);
				case PAID -> {
					// up again, payers or not: fresh, every cooldown ready (the Ultimate too), mana full
					g.ticks = WaveRetry.RISE_TICKS;
					g.out.clear();
					toPlayers(server, g, Component.literal("⛁ " + s.price + " Aura paid: wave " + g.run.wave + " starts over!").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
					placeSpawns(g);
					for (ServerPlayer p : here) {
						ready(p, arena, g.spawn.get(p.getUUID()));
						com.toast.aurapoints.ability.Mage.fillMana(p);
					}
					WaveRetry.coins(arena, g.run, here);
				}
			}
			return;
		}
		WaveRetry.riseTick(arena, here, WaveRetry.RISE_TICKS - g.ticks);
		for (ServerPlayer p : here) {
			Vec3 at = g.spawn.get(p.getUUID());
			if (at != null && p.position().distanceToSqr(at) > 0.25) p.teleportTo(arena, at.x, at.y, at.z, p.getYRot(), p.getXRot());
		}
		if (g.ticks > 0) return;
		s.rising = false;
		g.phase = Phase.FIGHT;
		g.ticks = Integer.MAX_VALUE;
		RingMotion.reset(arena, arena.getGameTime());
		ArenaFx.shockwave(arena, 0xFFE08A);
		Waves.beginWave(server, arena, g.run, here);
	}

	private static void tickWaves(MinecraftServer server, ServerLevel arena, Game g) {
		if (!Waves.tickWave(server, arena, g.run, online(server, g, true), online(server, g, false))) return;
		// cleared: pay, then a break - the knocked out come back, everyone fresh, late joiners welcome
		WaveRetry.settled(g.run);
		WaveModules.each(x -> x.onWaveCleared(arena, g.run, online(server, g, false)));
		Waves.payWave(g.run, online(server, g, false));
		ArenaBuilder.setGates(arena, true);
		g.phase = Phase.BREAK;
		g.breakHeld = false;
		boolean twistVote = WaveTwists.due(g.run);
		int breakSecs = Waves.breakSeconds(g.run);
		if (twistVote) breakSecs = Math.max(breakSecs, Math.max(1, AuraConfig.WAVES_TWIST_VOTE_SECONDS) + 3);
		for (WaveModule x : WaveModules.ALL) breakSecs = x.breakSeconds(g.run, breakSecs);
		g.ticks = breakSecs * 20;
		g.auraSwitch = AuraConfig.WAVES_AURA_SWITCH && g.run.bossWave();
		for (UUID id : g.players.keySet()) {
			ServerPlayer p = player(server, id);
			if (p == null) continue;
			if (g.out.contains(id)) {
				ready(p, arena, g.spawn.get(id), false);
				ArenaFx.title(p, Component.literal("Back in!").withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD), Component.literal("Wave " + g.run.wave + " cleared").withStyle(ChatFormatting.GRAY));
			} else {
				p.setHealth(p.getMaxHealth());
				p.getFoodData().setFoodLevel(20);
				p.clearFire();
			}
			WaveRunRules.refill(p, g.run.bossWave());
		}
		g.out.clear();
		g.twistPending = twistVote;
		int secs = breakSecs;
		WaveModules.each(x -> x.onBreakStart(arena, g.run, online(server, g, false), secs));
		if (g.auraSwitch) for (ServerPlayer p : online(server, g, false)) offerAuras(g, p, breakSecs);
		ArenaFx.flashRing(net.minecraft.world.level.block.Blocks.LIME_STAINED_GLASS, 30, arena.getGameTime());
		if (g.players.size() < maxPlayers()) {
			Component line = Component.literal("⚔ Wave Survival: wave " + g.run.wave + " cleared - join in the next " + breakSecs + "s! ")
					.withStyle(ChatFormatting.GOLD).append(button("[Join]", ChatFormatting.GREEN, "/aura arena match join", "Join the Wave Survival"));
			for (ServerPlayer p : arena.players()) if (!g.players.containsKey(p.getUUID())) p.sendSystemMessage(line);
		}
	}

	/**
	 * /aura match pause (5.42.1): the host or an owner freezes a running Wave Survival - wave mobs, shots in the
	 * air, the standing players and every timer (wave, break, twist vote) - and runs it again to go on.
	 */
	public static int pause(ServerPlayer player, boolean owner) {
		Game g = current;
		if (g == null || g.mode != Mode.WAVES || g.phase == Phase.LOBBY || g.run == null) return fail(player, "There's no Wave Survival run to pause.");
		if (!owner && !g.host.equals(player.getUUID())) return fail(player, "Only the host (" + g.players.get(g.host) + ") can pause the run.");
		setPaused(player.getServer(), g, !g.paused, player.getGameProfile().getName());
		return 1;
	}

	private static void setPaused(MinecraftServer server, Game g, boolean on, String by) {
		if (g.paused == on) return;
		ServerLevel arena = Arena.level(server);
		g.paused = on;
		g.held.clear();
		Waves.freeze(arena, g.run, on);
		if (on) {
			g.pausedBy = by;
			g.pausedAt = server.getTickCount();
		} else {
			g.run.waveStarted += server.getTickCount() - g.pausedAt; // the glow-the-last-ones timer doesn't count the pause
		}
		if (by == null) return;
		Component msg = on ? Component.literal("⏸ " + by + " paused the run.").withStyle(ChatFormatting.YELLOW)
				: Component.literal("▶ " + by + " resumed the run.").withStyle(ChatFormatting.GREEN);
		toPlayers(server, g, msg);
		for (ServerPlayer p : online(server, g, false)) {
			ArenaFx.title(p, Component.literal(on ? "PAUSED" : "GO!").withStyle(on ? ChatFormatting.YELLOW : ChatFormatting.GREEN, ChatFormatting.BOLD), Component.empty());
			AuraFx.sound(p.serverLevel(), p, on ? AuraSounds.NOTE_BLOCK_BASS.value() : AuraSounds.NOTE_BLOCK_BELL.value(), 1f, on ? 0.7f : 1.4f);
		}
	}

	/** Each tick while paused: standing players stay put, the mobs stay frozen, a reminder on the action bar. */
	private static void holdPaused(MinecraftServer server, ServerLevel arena, Game g) {
		for (ServerPlayer p : online(server, g, true)) {
			Vec3[] h = g.held.computeIfAbsent(p.getUUID(), k -> new Vec3[]{p.position(), new Vec3(p.getYRot(), p.getXRot(), 0)});
			if (p.level() != arena || p.position().distanceToSqr(h[0]) > 0.01) p.teleportTo(arena, h[0].x, h[0].y, h[0].z, p.getYRot(), p.getXRot());
			p.setDeltaMovement(Vec3.ZERO);
			p.hurtMarked = true;
			p.fallDistance = 0;
		}
		Waves.holdFrozen(arena, g.run);
		if (server.getTickCount() % 20 == 0) {
			if (g.phase == Phase.RETRY) WaveRetry.panel(g.run, online(server, g, false), g.ticks, true);
			Component bar = Component.literal("⏸ Paused by " + g.pausedBy + " · /aura match pause to go on").withStyle(ChatFormatting.YELLOW);
			for (ServerPlayer p : online(server, g, false)) p.displayClientMessage(bar, true);
		}
	}

	/** Paused state for dev tests: "paused=true held=2". */
	static String debugPause() {
		Game g = current;
		return g == null ? "none" : "paused=" + g.paused + " held=" + g.held.size();
	}

	/**
	 * Everyone down at once (or gone): the run is over. Score = the last wave cleared. {@code abandoned} = the last one
	 * standing left (/aura leave, left the arena, logged out): nothing goes on the record boards and nothing is broadcast.
	 */
	private static void finishWaves(MinecraftServer server, Game g, boolean abandoned) {
		if (g.paused) setPaused(server, g, false, null);
		current = null;
		RingMotion.stop();
		Spectate.duelOver(server);
		ServerLevel arena = Arena.level(server);
		int cleared = g.run == null ? 0 : g.phase == Phase.BREAK ? g.run.wave : g.run.wave - 1;
		// a checkpoint run that cleared nothing: the waves before its start don't count
		if (g.run != null && cleared < g.run.firstWave) cleared = 0;
		// it ended at the retry question: the score belongs to everyone who was in it then, also those who left meanwhile
		Map<UUID, String> party = g.run != null && WaveRetry.state(g.run).asking ? new LinkedHashMap<>(WaveRetry.state(g.run).roster) : g.players;
		if (g.run != null) WaveRetry.hidePanel(online(server, g, false));
		Waves.cleanup(arena, g.run);
		boolean record = !abandoned && Waves.record(server, cleared, party, g.run);
		for (UUID id : g.players.keySet()) {
			ServerPlayer p = player(server, id);
			if (p == null) continue;
			if (p.isSpectator() && Arena.in(p)) p.setGameMode(GameType.ADVENTURE);
			WaveAuras.restore(p);
			WaveTwists.restore(p);
			int earned = g.run == null ? 0 : g.run.earned.getOrDefault(id, 0);
			ArenaFx.title(p, Component.literal(abandoned ? "RUN ABANDONED" : cleared > 0 ? "WAVE " + cleared + " CLEARED" : "OVERRUN").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD),
					Component.literal((earned > 0 ? "+" + earned + " Aura this run" : "No wave cleared") + (record ? " · new record!" : "")).withStyle(ChatFormatting.YELLOW));
			com.toast.aurapoints.cosmetic.Cosmetics.checkEarned(p);
			AuraFx.later(server, 100, () -> {
				if (AuraFx.alive(p) && Arena.in(p) && !isIn(p) && !Duel.isIn(p)) Arena.toLobby(p);
			});
		}
		if (abandoned) {
			toPlayers(server, g, Component.literal("The Wave Survival run was abandoned (the last one standing left): no record is saved.").withStyle(ChatFormatting.GRAY));
			return;
		}
		if (arena != null && cleared > 0) ArenaFx.victory(arena, 0xFFC83D);
		if (arena != null) Holograms.updateBoards(arena);
		server.getPlayerList().broadcastSystemMessage(Component.literal("⚔ " + String.join(", ", party.values()) + (party.size() == 1 ? " was" : " were")
				+ (g.run.firstWave > 1 ? " overrun in Wave Survival on wave " + g.run.wave + " (started at " + g.run.firstWave + ")"
				: " overrun in " + (g.run.weekly ? "the weekly wave run" : "Wave Survival") + " after " + cleared + (cleared == 1 ? " wave" : " waves")) + (record ? " - a new record!" : ".")).withStyle(ChatFormatting.GOLD), false);
	}

	/**
	 * The aura and branch cards (WaveAuraPick) and one chat button to open them again. With the cards switched off: the two
	 * menus in chat, if this player has more than one aura to pick from, and the branches (ticket #28).
	 */
	private static void offerAuras(Game g, ServerPlayer p, int seconds) {
		if (WaveAuraPick.enabled()) {
			if (WaveAuraPick.begin(g.run, p, false)) p.sendSystemMessage(Component.literal("✦ Choose your aura and branch for the run. ").withStyle(ChatFormatting.GOLD)
					.append(button("[Open the cards]", ChatFormatting.YELLOW, "/aura arena match aura cards", "Until the next wave starts")));
			return;
		}
		var data = AuraState.get(p.getServer()).getOrCreate(p.getUUID());
		if (data.aura != null && WaveAuras.unlocked(p, data).size() > 1) p.sendSystemMessage(WaveAuras.menu(p, seconds));
		Component branches = WaveAuras.branchMenu(p, data);
		if (branches != null) p.sendSystemMessage(branches);
	}

	/** True in the break after a Wave Survival boss wave: the same window as the aura switch, branches may be swapped too. */
	public static boolean branchSwitchOpen(ServerPlayer player) {
		Game g = current;
		return g != null && g.mode == Mode.WAVES && g.phase == Phase.BREAK && g.auraSwitch && g.players.containsKey(player.getUUID());
	}

	/** /aura arena match aura <id>: switch aura for the rest of the run, only in the break after a boss wave. */
	public static int switchAura(ServerPlayer player, String id) {
		Game g = current;
		if (g == null || g.mode != Mode.WAVES || !g.players.containsKey(player.getUUID())) return fail(player, "You're not in a Wave Survival run.");
		if (g.phase != Phase.BREAK || !g.auraSwitch) return fail(player, "You can switch aura in the break after a boss wave (every " + Math.max(1, AuraConfig.WAVES_BOSS_EVERY) + " waves).");
		if (id.equalsIgnoreCase("keep")) {
			WaveAuraPick.done(g.run, player);
			return 1;
		}
		if (id.equalsIgnoreCase("cards")) {
			if (WaveAuraPick.choosing(g.run, player.getUUID())) {
				WaveAuraPick.show(g.run, player); // never a fresh timer: the others wait for it
				return 1;
			}
			if (WaveBlessings.busy(g.run, player)) return fail(player, "Finish your blessing first.");
			return WaveAuraPick.begin(g.run, player, true) ? 1 : fail(player, "You have no other aura or branch to choose from.");
		}
		var aura = com.toast.aurapoints.ability.AuraType.byId(id);
		var data = AuraState.get(player.getServer()).getOrCreate(player.getUUID());
		if (aura != null && aura == data.aura) {
			if (!WaveAuraPick.pickingAura(g.run, player)) return fail(player, "That's your aura already.");
			WaveAuraPick.auraPicked(g.run, player);
			return 1;
		}
		var before = data.aura;
		if (!WaveAuras.switchTo(player, aura)) return fail(player, "You haven't had that aura yet.");
		com.toast.aurapoints.ability.SwitchFx.play(player, before.rgb, aura.rgb);
		// with the cards up the next ones follow at once: a title would only lie behind them
		if (!WaveAuraPick.pickingAura(g.run, player)) ArenaFx.title(player, Component.literal(aura.displayName).withStyle(aura.color, ChatFormatting.BOLD), Component.literal("Your aura for this run").withStyle(ChatFormatting.GRAY));
		toPlayers(player.getServer(), g, Component.literal("✦ " + player.getGameProfile().getName() + " switched to " + aura.displayName).withStyle(aura.color));
		WaveAuraPick.auraPicked(g.run, player);
		return 1;
	}

	/** Branch: a branch was picked. In the boss break that answers the branch cards. */
	public static void branchPicked(ServerPlayer player) {
		if (branchSwitchOpen(player)) WaveAuraPick.done(current.run, player);
	}

	/** Fighting the waves right now (a running Wave Survival, standing or not). */
	/** The twist of the Wave Survival run that is on (NONE when there is none). */
	public static Waves.Modifier waveModifier() {
		Game g = current;
		return g != null && g.mode == Mode.WAVES ? g.mod : Waves.Modifier.NONE;
	}

	/** The mob side of the Wave Survival run that is on (null when there is none). */
	public static Waves.Run waveRun() {
		Game g = current;
		return g != null && g.mode == Mode.WAVES ? g.run : null;
	}

	/** /aura arena match twist N: vote in the twist vote of the break. */
	public static int voteTwist(ServerPlayer player, int n) {
		Game g = current;
		if (g == null || g.mode != Mode.WAVES || g.run == null || !g.players.containsKey(player.getUUID()) || !g.run.twists.open) {
			return fail(player, "There's no twist vote for you right now.");
		}
		return WaveTwists.vote(player, g.run.twists, n);
	}

	public static boolean inWaves(ServerPlayer player) {
		Game g = current;
		return g != null && g.mode == Mode.WAVES && g.phase != Phase.LOBBY && g.players.containsKey(player.getUUID());
	}

	/** Open lobby, or a Wave Survival run that takes late joiners. */
	public static boolean joinable() {
		Game g = current;
		return g != null && (g.phase == Phase.LOBBY || g.mode == Mode.WAVES && g.players.size() < maxPlayers());
	}

	// ---------------------------------------------------------------
	// King of the Hill
	// ---------------------------------------------------------------

	/** The knocked out whose time is up come back. */
	private static void bringBack(MinecraftServer server, ServerLevel arena, Game g) {
		long now = server.getTickCount();
		for (var it = g.respawnAt.entrySet().iterator(); it.hasNext(); ) {
			var e = it.next();
			if (e.getValue() > now) continue;
			it.remove();
			ServerPlayer p = player(server, e.getKey());
			if (p != null) ready(p, arena, g.spawn.get(e.getKey()), g.mode == Mode.KOTH);
		}
	}

	private static void tickHill(MinecraftServer server, ServerLevel arena, Game g) {
		long now = server.getTickCount();
		bringBack(server, arena, g);
		double r = Math.max(1, AuraConfig.MATCH_KOTH_RADIUS);
		Vec3 hill = new Vec3(0.5, RingLayout.current.standY(0, 0), Arena.RING_Z + 0.5);
		Set<Integer> on = new HashSet<>();
		for (UUID id : g.players.keySet()) {
			ServerPlayer p = player(server, id);
			if (p == null || !g.alive(id)) continue;
			double dx = p.getX() - hill.x, dz = p.getZ() - hill.z;
			if (dx * dx + dz * dz <= r * r && Math.abs(p.getY() - hill.y) < 3) on.add(g.side.get(id));
		}
		int holder = on.size() == 1 ? on.iterator().next() : -1;
		if (holder != g.holder) {
			g.holder = holder;
			g.holdTicks = 0;
		}
		int rgb = 0xFFC83D;
		if (holder >= 0) {
			UUID h = g.members(holder).get(0);
			rgb = ArenaFx.rgbOf(AuraState.get(server).getOrCreate(h).aura);
			if (++g.holdTicks >= 20) {
				g.holdTicks = 0;
				if (++g.score[holder] >= target()) {
					finish(server, g, holder);
					return;
				}
			}
		}
		if (now % 4 == 0) AuraFx.ring(arena, hill.x, hill.y + 0.1, hill.z, r, AuraFx.dust(on.size() > 1 ? 0xFF4040 : rgb, 1.4f), 32);
		if (now % 10 == 0) {
			String status = holder >= 0 ? "♛ " + g.sideName(holder) + " holds the hill" : on.size() > 1 ? "♛ The hill is contested!" : "♛ The hill is free";
			Component bar = Component.literal(status + "  ·  " + hillScores(g) + "  ·  " + g.ticks / 20 + "s").withStyle(ChatFormatting.GOLD);
			for (UUID id : g.players.keySet()) {
				ServerPlayer p = player(server, id);
				if (p != null) p.displayClientMessage(bar, true);
			}
		}
		if (g.ticks <= 0) {
			int best = -1, top = -1;
			boolean tie = false;
			for (int s = 0; s < g.score.length; s++) {
				if (g.score[s] > top) {
					top = g.score[s];
					best = s;
					tie = false;
				} else if (g.score[s] == top) tie = true;
			}
			finish(server, g, tie ? -1 : best);
		}
	}

	private static String hillScores(Game g) {
		StringBuilder sb = new StringBuilder();
		for (int s = 0; s < g.score.length; s++) {
			if (!sb.isEmpty()) sb.append("  ");
			sb.append(g.sideName(s)).append(' ').append(g.score[s]).append('/').append(target());
		}
		return sb.toString();
	}

	// ---------------------------------------------------------------
	// Hold the Crystal (the crystal and the mobs are Crystal's)
	// ---------------------------------------------------------------

	private static void tickCrystal(MinecraftServer server, ServerLevel arena, Game g) {
		bringBack(server, arena, g);
		if (!Crystal.tick(arena, g.crystal, online(server, g, true), online(server, g, false))) finishCrystal(server, g, false);
	}

	/** Pays what the crystal game has banked so far: once per player, when it is over for them. */
	private static int payCrystal(ServerPlayer p, Crystal.State c) {
		int stages = c.stages(), aura = c.aura();
		if (aura > 0) AuraCurrency.add(p, aura);
		if (stages > 0 && AuraConfig.CRYSTAL_STAGE_MASTERY_XP > 0) com.toast.aurapoints.ability.Mastery.addXp(p, stages * AuraConfig.CRYSTAL_STAGE_MASTERY_XP);
		return aura;
	}

	private static String waves(int n) {
		return n + (n == 1 ? " wave" : " waves");
	}

	/** Broken, or nobody left to hold it ({@code abandoned}: the last one walked out with their pay, nothing is broadcast). */
	private static void finishCrystal(MinecraftServer server, Game g, boolean abandoned) {
		current = null;
		RingMotion.stop();
		Spectate.duelOver(server);
		Crystal.State c = g.crystal;
		int held = c.held();
		Crystal.end(Arena.level(server), c);
		for (ServerPlayer p : online(server, g, false)) {
			if (p.isSpectator() && Arena.in(p)) p.setGameMode(GameType.ADVENTURE);
			p.setHealth(p.getMaxHealth());
			int aura = payCrystal(p, c);
			ArenaFx.title(p, Component.literal(c.broken ? "THE CRYSTAL BROKE" : "OVERRUN").withStyle(ChatFormatting.RED, ChatFormatting.BOLD),
					Component.literal(waves(held) + " held" + (aura > 0 ? "  ·  +" + aura + " Aura" : "")).withStyle(ChatFormatting.YELLOW));
			if (aura > 0) AuraFx.sound(p.serverLevel(), p, AuraSounds.UI_TOAST_CHALLENGE_COMPLETE.value(), 0.8f, 1f);
			AuraFx.later(server, 100, () -> {
				if (AuraFx.alive(p) && Arena.in(p) && !isIn(p) && !Duel.isIn(p)) Arena.toLobby(p);
			});
		}
		com.toast.aurapoints.AuraPoints.LOGGER.info("[arena] CRYSTAL over: {} waves held, broken={} abandoned={} pay={}", held, c.broken, abandoned, c.aura());
		if (abandoned) return;
		server.getPlayerList().broadcastSystemMessage(Component.literal("❖ " + String.join(", ", g.players.values()) + " held the Crystal for " + waves(held) + ".").withStyle(ChatFormatting.AQUA), false);
	}

	/** Nobody in it is on their feet right now. */
	private static boolean allDown(MinecraftServer server, Game g) {
		for (UUID id : g.players.keySet()) if (g.alive(id) && player(server, id) != null) return false;
		return true;
	}

	// ---------------------------------------------------------------
	// Knockouts
	// ---------------------------------------------------------------

	/** A killing blow on someone in a running match: they're out (KOTH: for a few seconds). False if not in a fight. */
	static boolean knockout(ServerPlayer loser, DamageSource source) {
		Game g = current;
		MinecraftServer server = loser.getServer();
		if (g == null || server == null || g.phase != Phase.FIGHT || !g.alive(loser.getUUID())) return false;
		if (g.mode == Mode.WAVES && WaveModules.any(x -> x.saves(loser, g.run, source))) return true;
		Entity by = source.getEntity();
		ServerPlayer killer = by instanceof ServerPlayer k && k != loser && g.players.containsKey(k.getUUID()) ? k : null;
		ServerLevel arena = loser.serverLevel();
		AuraType killerAura = killer == null ? null : AuraState.get(server).getOrCreate(killer.getUUID()).aura;
		ArenaFx.lightning(arena, loser.position());
		AuraFx.particles(arena, AuraFx.dust(ArenaFx.rgbOf(killerAura), 2.0f), loser.getX(), loser.getY() + 1, loser.getZ(), 60, 1.0, 1.0, 1.0, 0);
		loser.setHealth(loser.getMaxHealth());
		loser.clearFire();
		loser.removeAllEffects();
		loser.setGameMode(GameType.SPECTATOR);
		AuraFx.sound(arena, loser, AuraSounds.PLAYER_DEATH.value(), 1f, 1f);
		if (killer != null) com.toast.aurapoints.ability.Mastery.addXp(killer, AuraConfig.MASTERY_DUEL_ROUND_XP);
		String line = killer != null ? killer.getGameProfile().getName() + " knocked out " + loser.getGameProfile().getName()
				: by != null && g.mode.together() ? loser.getGameProfile().getName() + " fell to " + by.getDisplayName().getString()
				: loser.getGameProfile().getName() + " is out";
		toPlayers(server, g, Component.literal("☠ " + line).withStyle(ChatFormatting.YELLOW));
		if (g.mode == Mode.WAVES) {
			g.out.add(loser.getUUID());
			boolean anyone = false;
			for (UUID id : g.players.keySet()) if (g.alive(id) && player(server, id) != null) anyone = true;
			if (!anyone) {
				overrun(server, g);
				return true;
			}
			ArenaFx.title(loser, Component.literal("Knocked out").withStyle(ChatFormatting.RED, ChatFormatting.BOLD), Component.literal("Back in when this wave is cleared").withStyle(ChatFormatting.GRAY));
			return true;
		}
		if (g.mode == Mode.KOTH || g.mode == Mode.CRYSTAL) {
			int secs = Math.max(1, g.mode == Mode.KOTH ? AuraConfig.MATCH_KOTH_RESPAWN_SECONDS : AuraConfig.CRYSTAL_RESPAWN_SECONDS);
			g.respawnAt.put(loser.getUUID(), server.getTickCount() + secs * 20L);
			if (g.mode == Mode.CRYSTAL && allDown(server, g)) {
				finishCrystal(server, g, false);
				return true;
			}
			ArenaFx.title(loser, Component.literal("Knocked out").withStyle(ChatFormatting.RED, ChatFormatting.BOLD), Component.literal("Back in " + secs + "s").withStyle(ChatFormatting.GRAY));
			return true;
		}
		g.out.add(loser.getUUID());
		ArenaFx.title(loser, Component.literal("Knocked out").withStyle(ChatFormatting.RED, ChatFormatting.BOLD), Component.literal("Watch until the round ends").withStyle(ChatFormatting.GRAY));
		checkRound(server, g);
		return true;
	}

	/** One side (or none) left standing: the round is decided. */
	private static void checkRound(MinecraftServer server, Game g) {
		if (g.phase != Phase.FIGHT || g.mode == Mode.KOTH || g.mode.together()) return;
		Set<Integer> standing = new HashSet<>();
		for (UUID id : g.players.keySet()) if (g.alive(id)) standing.add(g.side.get(id));
		if (standing.size() > 1) return;
		RingMotion.stop();
		g.phase = Phase.KNOCKOUT;
		g.ticks = Math.max(1, AuraConfig.DUEL_KNOCKOUT_SECONDS) * 20;
		if (standing.isEmpty()) {
			toPlayers(server, g, Component.literal("⚔ Nobody left standing - the round is a draw.").withStyle(ChatFormatting.GRAY));
			return;
		}
		int s = standing.iterator().next();
		g.wins[s]++;
		for (UUID id : g.members(s)) {
			ServerPlayer p = player(server, id);
			if (p == null) continue;
			com.toast.aurapoints.cosmetic.Weekly.onRoundWon(p);
			ArenaFx.title(p, Component.literal("Round won").withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD), Component.literal(standing(g)).withStyle(ChatFormatting.GRAY));
		}
		ServerLevel arena = Arena.level(server);
		if (arena != null) ArenaFx.flashRing(ArenaFx.glassOf(AuraState.get(server).getOrCreate(g.members(s).get(0)).aura), 50, arena.getGameTime());
		toPlayers(server, g, Component.literal("⚔ " + g.sideName(s) + " takes round " + g.round + "  (" + standing(g) + ")").withStyle(ChatFormatting.GOLD));
	}

	// ---------------------------------------------------------------
	// The end
	// ---------------------------------------------------------------

	/** Over: MATCH_PRIZE_AURA to each winner (side {@code winner}, -1 = nobody), everyone back to the lobby. */
	private static void finish(MinecraftServer server, Game g, int winner) {
		current = null;
		RingMotion.stop();
		Spectate.duelOver(server);
		int prize = Math.max(0, AuraConfig.MATCH_PRIZE_AURA);
		List<UUID> winners = winner >= 0 ? g.members(winner) : List.of();
		for (UUID id : g.players.keySet()) {
			ServerPlayer p = player(server, id);
			if (p == null) continue;
			boolean won = winners.contains(id);
			if (p.isSpectator() && Arena.in(p)) p.setGameMode(GameType.ADVENTURE);
			if (won) {
				if (prize > 0) AuraCurrency.add(p, prize);
				p.awardStat(com.toast.aurapoints.ability.AuraStats.DUEL_WINS);
				com.toast.aurapoints.cosmetic.Weekly.onDuelWon(p);
				ArenaFx.title(p, Component.literal("VICTORY").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD),
						Component.literal(g.mode.displayName + (prize > 0 ? "  ·  +" + prize + " Aura" : "")).withStyle(ChatFormatting.YELLOW));
				AuraFx.helix(p, AuraFx.dust(0xFFC83D, 1.3f), 30, 0.9, 2.4);
				AuraFx.sound(p.serverLevel(), p, AuraSounds.UI_TOAST_CHALLENGE_COMPLETE.value(), 0.8f, 1f);
				AuraFx.later(server, 15, () -> {
					if (AuraFx.alive(p)) com.toast.aurapoints.cosmetic.Cosmetics.victory(p);
				});
			} else {
				ArenaFx.title(p, Component.literal(winner < 0 ? "DRAW" : "DEFEAT").withStyle(winner < 0 ? ChatFormatting.GRAY : ChatFormatting.RED, ChatFormatting.BOLD),
						Component.literal(winner < 0 ? "Nobody wins this one" : g.sideName(winner) + " wins").withStyle(ChatFormatting.GRAY));
			}
			AuraFx.later(server, 100, () -> {
				if (AuraFx.alive(p) && Arena.in(p) && !isIn(p) && !Duel.isIn(p)) Arena.toLobby(p);
			});
		}
		ServerLevel arena = Arena.level(server);
		if (arena != null && winner >= 0) ArenaFx.victory(arena, ArenaFx.rgbOf(AuraState.get(server).getOrCreate(winners.get(0)).aura));
		String what = g.mode == Mode.KOTH ? " (" + hillScores(g) + ")" : g.mode == Mode.TEAMS ? " (" + g.wins[0] + "–" + g.wins[1] + ")" : "";
		server.getPlayerList().broadcastSystemMessage(Component.literal("⚔ " + (winner < 0 ? g.mode.named(true) + " ended in a draw" + what + "."
				: g.sideName(winner) + " won " + g.mode.named(false) + what + (prize > 0 ? " and takes " + prize + " Aura" + (winners.size() > 1 ? " each" : "") : "") + "!"))
				.withStyle(ChatFormatting.GOLD), false);
	}

	/** Logged out, left the arena or /aura arena match leave mid-match: out for good; the rest play on (or it ends). */
	static void forfeit(ServerPlayer quitter, String why) {
		Game g = current;
		MinecraftServer server = quitter.getServer();
		if (g == null || server == null || !g.players.containsKey(quitter.getUUID())) return;
		if (g.phase == Phase.LOBBY) {
			if (g.host.equals(quitter.getUUID())) {
				toPlayers(server, g, Component.literal(g.mode.named(true) + " was closed (the host " + why + ").").withStyle(ChatFormatting.GRAY));
				current = null;
			} else {
				g.players.remove(quitter.getUUID());
			}
			return;
		}
		int side = g.side.getOrDefault(quitter.getUUID(), -1);
		g.out.add(quitter.getUUID());
		g.respawnAt.remove(quitter.getUUID());
		g.players.remove(quitter.getUUID());
		if (quitter.isSpectator() && Arena.in(quitter)) quitter.setGameMode(GameType.ADVENTURE);
		toPlayers(server, g, Component.literal("☠ " + quitter.getGameProfile().getName() + " " + why + " and is out of the match.").withStyle(ChatFormatting.GRAY));
		if (g.mode == Mode.WAVES) {
			WaveAuras.restore(quitter);
			WaveTwists.dropped(g.run, quitter);
			if (g.run != null) WaveModules.each(x -> x.onLeave(quitter, g.run));
			if (g.run != null && g.run.bar != null) g.run.bar.removePlayer(quitter);
			if (g.run != null && g.phase == Phase.RETRY && WaveRetry.state(g.run).asking) {
				WaveRetry.hidePanel(List.of(quitter));
				WaveRetry.left(g.run, quitter.getUUID(), quitter.getGameProfile().getName(), online(server, g, false));
				// they were overrun, not abandoned: the last one leaving ends the question, and the score stands
				if (g.players.isEmpty()) finishWaves(server, g, false);
				return;
			}
			boolean anyone = false;
			for (UUID id : g.players.keySet()) if (g.alive(id) && player(server, id) != null) anyone = true;
			if (!anyone && (g.phase == Phase.FIGHT || g.players.isEmpty())) {
				// the last one standing quit: the run is abandoned, not overrun - no record (5.42.1)
				quitter.sendSystemMessage(Component.literal("You left the Wave Survival run: it isn't saved as a record.").withStyle(ChatFormatting.GRAY));
				finishWaves(server, g, true);
			}
			return;
		}
		if (g.mode == Mode.CRYSTAL) {
			if (g.crystal != null) {
				g.crystal.bar.removePlayer(quitter);
				int aura = payCrystal(quitter, g.crystal);
				quitter.sendSystemMessage(Component.literal("You held the Crystal for " + waves(g.crystal.held()) + (aura > 0 ? ": +" + aura + " Aura." : ".")).withStyle(ChatFormatting.AQUA));
			}
			if (g.players.isEmpty() || g.phase == Phase.FIGHT && allDown(server, g)) finishCrystal(server, g, g.players.isEmpty());
			return;
		}
		// whole sides that are gone for good
		Set<Integer> left = new HashSet<>();
		for (UUID id : g.players.keySet()) left.add(g.side.get(id));
		if (left.size() <= 1) {
			finish(server, g, left.isEmpty() ? -1 : left.iterator().next());
			return;
		}
		if (side >= 0) checkRound(server, g);
	}

	/** An owner stopped it: nobody wins, everyone back to the lobby. */
	public static int stop(MinecraftServer server) {
		Game g = current;
		if (g == null) return 0;
		if (g.paused) setPaused(server, g, false, null);
		current = null;
		RingMotion.stop();
		if (g.run != null) {
			WaveRetry.refund(server, g.run, id -> player(server, id));
			WaveRetry.hidePanel(online(server, g, false));
			Waves.cleanup(Arena.level(server), g.run);
		}
		if (g.crystal != null) {
			// called off: what they had banked is theirs
			for (ServerPlayer p : online(server, g, false)) payCrystal(p, g.crystal);
			Crystal.end(Arena.level(server), g.crystal);
		}
		Spectate.duelOver(server);
		for (UUID id : g.players.keySet()) {
			ServerPlayer p = player(server, id);
			if (p == null) continue;
			if (p.isSpectator() && Arena.in(p)) p.setGameMode(GameType.ADVENTURE);
			if (g.phase != Phase.LOBBY && Arena.in(p)) Arena.toLobby(p);
			WaveAuras.restore(p);
			WaveTwists.restore(p);
			p.sendSystemMessage(Component.literal(g.mode.named(true) + " was called off.").withStyle(ChatFormatting.GRAY));
		}
		return 1;
	}

	// ---------------------------------------------------------------
	// Asked by Duel (and so by Arena and the abilities)
	// ---------------------------------------------------------------

	/** A match is being fought (an open lobby doesn't count). */
	public static boolean running() {
		return current != null && current.phase != Phase.LOBBY;
	}

	public static boolean open() {
		return current != null && current.phase == Phase.LOBBY;
	}

	/** "Free-for-All · round 1/3 · 4 standing" (or ""). */
	public static String describe() {
		Game g = current;
		if (g == null) return "";
		String twist = g.weekly ? "Weekly " : g.mod == Waves.Modifier.NONE ? "" : g.mod.displayName + " ";
		if (g.phase == Phase.LOBBY) return twist + g.mode.displayName + " (open, " + g.players.size() + " joined)";
		return twist + g.mode.displayName + " · " + (g.mode == Mode.KOTH ? hillScores(g) : standing(g));
	}

	/** In a match that has started. */
	/** In this match in any phase, the lobby too. */
	public static boolean signedUp(ServerPlayer player) {
		Game g = current;
		return g != null && g.players.containsKey(player.getUUID());
	}

	public static boolean isIn(ServerPlayer player) {
		Game g = current;
		return g != null && g.phase != Phase.LOBBY && g.players.containsKey(player.getUUID());
	}

	/** In a started Wave Survival run or Hold the Crystal (everyone in it is on one side). */
	public static boolean isTogether(ServerPlayer player) {
		Game g = current;
		return g != null && g.mode.together() && isIn(player);
	}

	/** Same side of a started match: Team Battle teammates, or two players in the same co-op mode. */
	public static boolean teammates(ServerPlayer a, ServerPlayer b) {
		Game g = current;
		if (g == null || a == b || !isIn(a) || !isIn(b)) return false;
		if (g.mode.together()) return true;
		return g.mode == Mode.TEAMS && java.util.Objects.equals(g.side.get(a.getUUID()), g.side.get(b.getUUID()));
	}

	/** Waiting for "FIGHT!", knocked out, or between rounds: no abilities. */
	public static boolean holdsStill(ServerPlayer player) {
		Game g = current;
		return isIn(player) && (g.paused || g.phase != Phase.FIGHT || !g.alive(player.getUUID()));
	}

	/** May {@code attacker} (null = no one) hurt this player? Mid-fight only, never a teammate or someone who's out. */
	static boolean canBeHurt(ServerPlayer victim, Entity attacker) {
		Game g = current;
		if (g == null || g.paused || g.phase != Phase.FIGHT || !g.alive(victim.getUUID())) return false;
		if (!(attacker instanceof ServerPlayer a)) return true;
		if (!g.alive(a.getUUID())) return false;
		if (g.mode.together()) return false; // everyone in it is on one side
		return g.mode != Mode.TEAMS || !g.side.get(a.getUUID()).equals(g.side.get(victim.getUUID()));
	}

	/** Where this player starts (for falling off the map mid-match), or null. */
	static Vec3 spawnOf(ServerPlayer player) {
		Game g = current;
		return isIn(player) ? g.spawn.get(player.getUUID()) : null;
	}

	/** Dev tests: "FFA FIGHT round 1/3 wins=[0, 1, 0] out=1" (or "none"). */
	static String debugState() {
		Game g = current;
		if (g == null) return "none";
		return g.mode + " " + g.phase + " round " + g.round + "/" + g.rounds + " wins=" + java.util.Arrays.toString(g.wins)
				+ " score=" + java.util.Arrays.toString(g.score) + " out=" + g.out.size() + " respawning=" + g.respawnAt.size()
				+ (g.run == null ? "" : " wave=" + g.run.wave + " left=" + g.run.left() + " boss=" + (g.run.boss != null) + " players=" + g.players.size());
	}

	/** Dev tests: the running Wave Survival's mob side (or null). */
	/** Everyone in the running match who is online. */
	static List<ServerPlayer> everyone(MinecraftServer server) {
		return current == null ? new ArrayList<>() : online(server, current, false);
	}

	/** An online player (or a dev test's stand-in). */
	static ServerPlayer find(MinecraftServer server, UUID id) {
		return player(server, id);
	}

	static Waves.Run devRun() {
		return current == null ? null : current.run;
	}

	private static ServerPlayer player(MinecraftServer server, UUID id) {
		ServerPlayer p = server.getPlayerList().getPlayer(id);
		return p != null || Duel.TEST_PLAYERS.isEmpty() ? p : Duel.TEST_PLAYERS.get(id);
	}

	private static void toPlayers(MinecraftServer server, Game g, Component message) {
		com.toast.aurapoints.AuraPoints.LOGGER.info("[arena] {}", message.getString());
		for (UUID id : g.players.keySet()) {
			ServerPlayer p = player(server, id);
			if (p != null) p.sendSystemMessage(message);
		}
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			if (!g.players.containsKey(p.getUUID()) && Spectate.watching(p)) p.sendSystemMessage(message);
		}
	}

	private static int fail(ServerPlayer player, String why) {
		player.sendSystemMessage(Component.literal(why).withStyle(ChatFormatting.RED));
		return 0;
	}

	private static MutableComponent button(String text, ChatFormatting color, String command, String hover) {
		return Component.literal(text).withStyle(s -> s.withColor(color).withBold(true)
				.withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))
				.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(hover))));
	}

	/** Server stop (the players are still here): a retry paid for a wave that isn't decided goes back to them. */
	static void clearAll() {
		Game g = current;
		if (g != null && g.run != null) {
			MinecraftServer server = com.toast.aurapoints.shim.neoforge.server.ServerLifecycleHooks.getCurrentServer();
			if (server == null) for (ServerPlayer p : Duel.TEST_PLAYERS.values()) server = p.getServer();
			MinecraftServer at = server;
			if (at != null) WaveRetry.refund(at, g.run, id -> player(at, id));
		}
		current = null;
		Crystal.clearAll();
		Waves.clearAll();
	}
}
