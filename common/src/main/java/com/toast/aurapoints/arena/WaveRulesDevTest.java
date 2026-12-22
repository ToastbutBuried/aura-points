package com.toast.aurapoints.arena;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.toast.aurapoints.AuraCurrency;
import com.toast.aurapoints.AuraPoints;
import com.toast.aurapoints.ability.AuraFx;
import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.data.AuraPlayerData;
import com.toast.aurapoints.data.AuraState;
import com.toast.aurapoints.shim.fml.loading.FMLPaths;
import com.toast.aurapoints.shim.neoforge.common.util.FakePlayerFactory;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/**
 * DEV ONLY: /auradev waverules - the run rules of 5.88.0: the price split, buying a lost wave (leave and spend between
 * confirm and pay, stop in every phase), checkpoints, what they pay, the weekly run, and the old boards' backup.
 * "[arenatest]" lines, BAD in front of a wrong one, "WAVETEST DONE" at the end.
 */
public final class WaveRulesDevTest {

	private WaveRulesDevTest() {
	}

	private static int bad, checks;
	private static final ServerPlayer[] PS = new ServerPlayer[3];
	private static final List<Runnable> UNDO = new ArrayList<>();

	private static void check(String what, Object got, Object want) {
		checks++;
		boolean ok = String.valueOf(got).equals(String.valueOf(want));
		if (!ok) bad++;
		AuraPoints.LOGGER.info("[arenatest] {}{}: {}{}", ok ? "" : "BAD ", what, got, ok ? "" : " (must be " + want + ")");
	}

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("auradev").requires(s -> s.hasPermission(4)).then(Commands.literal("waverules").executes(ctx -> {
			MinecraftServer server = ctx.getSource().getServer();
			ServerLevel arena = Arena.level(server);
			if (arena == null) return 0;
			bad = checks = 0;
			setUp(server, arena);
			try {
				splits();
				pay();
				fills(server);
				checkpoints(server);
				weekly(server);
				backup();
				steps(server, arena);
			} catch (RuntimeException | IOException e) {
				crashed(server, e);
			}
			return 1;
		})));
	}

	private static void setUp(MinecraftServer server, ServerLevel arena) {
		AuraState state = AuraState.get(server);
		AuraType[] auras = {AuraType.FIRE, AuraType.FROST, AuraType.WIND};
		for (int i = 0; i < 3; i++) {
			PS[i] = FakePlayerFactory.get(arena, new GameProfile(UUID.fromString("5d1e3c1a-0000-4000-8000-00000000e0" + (50 + i)), "R" + (i + 1)));
			fresh(server, PS[i]);
			state.getOrCreate(PS[i].getUUID()).aura = auras[i];
			Duel.TEST_PLAYERS.put(PS[i].getUUID(), PS[i]);
			PS[i].moveTo(Arena.LOBBY.x + i, Arena.LOBBY.y, Arena.LOBBY.z);
		}
		int countdown = AuraConfig.DUEL_COUNTDOWN_SECONDS, brk = AuraConfig.WAVES_BREAK_SECONDS, secs = AuraConfig.WAVES_RETRY_SECONDS;
		String prices = AuraConfig.WAVES_RETRY_PRICES;
		boolean blessings = AuraConfig.WAVES_BLESSINGS_ENABLED;
		AuraConfig.WAVES_BLESSINGS_ENABLED = false; // a break waits for the pick, and nobody picks here
		UNDO.add(() -> {
			AuraConfig.WAVES_BLESSINGS_ENABLED = blessings;
			AuraConfig.DUEL_COUNTDOWN_SECONDS = countdown;
			AuraConfig.WAVES_BREAK_SECONDS = brk;
			AuraConfig.WAVES_RETRY_SECONDS = secs;
			AuraConfig.WAVES_RETRY_PRICES = prices;
		});
		AuraConfig.DUEL_COUNTDOWN_SECONDS = 1;
		AuraConfig.WAVES_BREAK_SECONDS = 1;
		AuraConfig.WAVES_RETRY_PRICES = "300,500";
		// no real player is near: without this the ring's chunks unload and take the mobs along
		hold(arena, true);
		UNDO.add(() -> hold(arena, false));
	}

	private static void hold(ServerLevel arena, boolean on) {
		for (int cx = -2; cx <= 1; cx++) for (int cz = -2; cz <= 2; cz++) arena.setChunkForced(cx, (Arena.RING_Z >> 4) + cz, on);
	}

	private static void fresh(MinecraftServer server, ServerPlayer p) {
		AuraState state = AuraState.get(server);
		AuraPlayerData d = state.getOrCreate(p.getUUID());
		d.waveBest = d.waveCheckpoint = 0;
		d.waveFilled = true;
		d.arenaRealAura = null;
		for (var board : List.of(state.waveRecords, state.partyWaveRecords, state.weeklyWaveRecords, state.weeklyPartyWaveRecords)) board.remove(p.getUUID());
	}

	private static void finish(MinecraftServer server) {
		if (Match.running()) Match.stop(server);
		for (ServerPlayer p : PS) if (p != null) {
			fresh(server, p);
			AuraCurrency.set(p, 0);
		}
		UNDO.forEach(Runnable::run);
		UNDO.clear();
		Duel.TEST_PLAYERS.clear();
		AuraPoints.LOGGER.info("[arenatest] waverules: {} checks, {} wrong", checks, bad);
		AuraPoints.LOGGER.info("WAVETEST DONE");
	}

	private static void crashed(MinecraftServer server, Exception e) {
		bad++;
		AuraPoints.LOGGER.error("[arenatest] BAD the test itself failed", e);
		finish(server);
	}

	// ---- without a match ----

	private static void splits() {
		Object[][] rows = {
				{300, new int[]{1000}, "[300]"}, {300, new int[]{299}, "null"}, {300, new int[]{300}, "[300]"},
				{300, new int[]{500, 500}, "[150, 150]"}, {300, new int[]{100, 1000}, "[100, 200]"}, {300, new int[]{1000, 100}, "[200, 100]"},
				{300, new int[]{500, 500, 500}, "[100, 100, 100]"}, {500, new int[]{500, 500, 500}, "[167, 167, 166]"},
				{800, new int[]{50, 100, 2000}, "[50, 100, 650]"}, {800, new int[]{50, 900, 900}, "[50, 375, 375]"}, {1000, new int[]{300, 300, 399}, "null"}, {1000, new int[]{300, 300, 400}, "[300, 300, 400]"},
				{1000, new int[]{10, 20, 30, 5000}, "[10, 20, 30, 940]"}, {300, new int[]{0, 300}, "[0, 300]"}, {300, new int[]{-50, 300}, "[0, 300]"},
				{7, new int[]{9, 9, 9, 9}, "[2, 2, 2, 1]"}, {300, new int[]{}, "null"}, {0, new int[]{5}, "null"},
				{300, new int[]{Integer.MAX_VALUE, Integer.MAX_VALUE}, "[150, 150]"}};
		for (Object[] r : rows) check("split " + r[0] + " over " + Arrays.toString((int[]) r[1]), Arrays.toString(WaveRetry.split((int) r[0], (int[]) r[1])), r[2]);
		// whatever the balances: the sum is the price, nobody pays more than they have
		var rnd = net.minecraft.util.RandomSource.create(588);
		int wrong = 0;
		for (int n = 0; n < 20000; n++) {
			int[] b = new int[1 + rnd.nextInt(8)];
			long total = 0;
			for (int i = 0; i < b.length; i++) total += b[i] = rnd.nextInt(700);
			int price = 1 + rnd.nextInt(1500);
			int[] s = WaveRetry.split(price, b);
			if ((s != null) != (total >= price)) wrong++;
			if (s == null) continue;
			long sum = 0;
			for (int i = 0; i < b.length; i++) {
				sum += s[i];
				if (s[i] < 0 || s[i] > b[i]) wrong++;
			}
			if (sum != price) wrong++;
		}
		check("20000 random splits, wrong", wrong, 0);
		String old = AuraConfig.WAVES_RETRY_PRICES;
		AuraConfig.WAVES_RETRY_PRICES = "300, x;500 -4 0 800";
		check("prices with typos", WaveRetry.prices(), "[300, 500, 800]");
		AuraConfig.WAVES_RETRY_PRICES = old;
	}

	private static void pay() {
		UUID id = PS[0].getUUID();
		for (int aura : new int[]{2, 3, 10}) {
			Waves.Run run = new Waves.Run(1);
			run.firstWave = 11;
			int sum = 0;
			for (run.wave = 11; run.wave <= 15; run.wave++) sum += WaveRunRules.pay(run, id, aura);
			check("5 waves at 75% of " + aura, sum, (int) Math.floor(5 * aura * AuraConfig.WAVES_CHECKPOINT_PAY));
			check("the wave after them pays all of " + aura, WaveRunRules.pay(run, id, aura) >= aura, true);
		}
		Waves.Run run = new Waves.Run(1);
		run.wave = 3;
		check("a normal run pays all", WaveRunRules.pay(run, id, 7), 7);
	}

	private static void fills(MinecraftServer server) {
		AuraPlayerData d = AuraState.get(server).getOrCreate(PS[0].getUUID());
		d.waveFilled = false;
		WaveProgress.fill(d, 23, 7);
		check("filled from stat 23, board 7", d.waveBest + " " + d.waveCheckpoint, "23 20");
		WaveProgress.fill(d, 99, 99);
		check("filled a second time", d.waveBest + " " + d.waveCheckpoint, "23 20");
		WaveProgress.wipe(PS[0], d);
		WaveProgress.fill(d, 50, 50);
		check("after a wipe nothing old comes back", d.waveBest + " " + d.waveCheckpoint, "0 0");
		d.waveFilled = false;
		WaveProgress.fill(d, 9, 0);
		check("best 9: no checkpoint", d.waveBest + " " + d.waveCheckpoint, "9 0");
		fresh(server, PS[0]);
	}

	/** Clears waves from..to of a run for one player. */
	private static int cleared(MinecraftServer server, ServerPlayer p, Waves.Run run, int from, int to) {
		for (run.wave = from; run.wave <= to; run.wave++) WaveProgress.cleared(run, p);
		return AuraState.get(server).getOrCreate(p.getUUID()).waveCheckpoint;
	}

	private static void checkpoints(MinecraftServer server) {
		ServerPlayer p = PS[0];
		AuraPlayerData d = AuraState.get(server).getOrCreate(p.getUUID());
		check("waves 1-9", cleared(server, p, new Waves.Run(1), 1, 9), 0);
		check("waves 1-10", cleared(server, p, new Waves.Run(1), 1, 10), 10);
		check("starts with it", WaveProgress.starts(d), "[11]");
		fresh(server, p);
		check("in from wave 7: too few waves", cleared(server, p, new Waves.Run(1), 7, 10), 0);
		check("in from wave 6", cleared(server, p, new Waves.Run(1), 6, 10), 10);
		fresh(server, p);
		check("carried through 11-20 without wave 10", cleared(server, p, new Waves.Run(1), 11, 20), 0);
		check("best wave counts all the same", d.waveBest, 20);
		d.waveCheckpoint = 10;
		check("11-20 with it", cleared(server, p, new Waves.Run(1), 11, 20), 20);
		check("10 again takes nothing away", cleared(server, p, new Waves.Run(1), 1, 10), 20);
		check("start at 12 / 11 / 1", WaveProgress.isStart(12) + " " + WaveProgress.isStart(11) + " " + WaveProgress.isStart(1), "false true true");
		check("start 11: picks and votes", WaveProgress.blessingPicks(11) + " " + WaveProgress.twistVotes(11), 10 / AuraConfig.WAVES_BOSS_EVERY + " " + 10 / AuraConfig.WAVES_TWIST_EVERY);
		fresh(server, p);
	}

	private static void weekly(MinecraftServer server) {
		AuraState state = AuraState.get(server);
		check("the week's seed stays", WaveWeekly.seed() == WaveWeekly.seed(), true);
		int old = AuraConfig.WEEKLY_SEED;
		long now = WaveWeekly.seed();
		AuraConfig.WEEKLY_SEED = old + 1;
		check("another seed number, another week", WaveWeekly.seed() == now, false);
		AuraConfig.WEEKLY_SEED = old;
		var kept = new java.util.HashMap<>(WaveWeekly.board(state, false));
		WaveWeekly.board(state, false).put(PS[0].getUUID(), new AuraState.ArenaRecord("R1"));
		check("this week's board keeps it", WaveWeekly.board(state, false).containsKey(PS[0].getUUID()), true);
		state.weeklyWaveWeek--;
		check("a new week starts empty", WaveWeekly.board(state, false).size(), 0);
		WaveWeekly.board(state, false).putAll(kept);
		Waves.Run run = new Waves.Run(WaveWeekly.seed() + 1);
		run.weekly = true;
		run.joinedAt.put(PS[0].getUUID(), 1);
		check("a weekly run from last week sets no record", Waves.record(server, 5, java.util.Map.of(PS[0].getUUID(), "R1"), run), false);
	}

	private static Set<Path> backups() throws IOException {
		try (var files = Files.list(FMLPaths.CONFIGDIR.get())) {
			return new HashSet<>(files.filter(f -> f.getFileName().toString().startsWith(WaveProgress.BACKUP)).toList());
		}
	}

	private static void backup() throws IOException {
		Set<Path> before = backups();
		AuraState s = new AuraState();
		s.waveBoards = 0;
		UUID id = UUID.randomUUID();
		AuraState.ArenaRecord solo = new AuraState.ArenaRecord("Old"), party = new AuraState.ArenaRecord("Old");
		solo.best = 12;
		party.best = 17;
		party.party = "Old, Friend";
		s.waveRecords.put(id, solo);
		s.partyWaveRecords.put(id, party);
		WaveProgress.retireOldBoards(s, 1);
		Set<Path> added = backups();
		added.removeAll(before);
		check("old boards gone, best kept, one backup", s.waveRecords.size() + " " + s.partyWaveRecords.size() + " " + s.oldWaveBest.get(id) + " " + added.size(), "0 0 17 1");
		for (Path f : added) {
			String text = Files.readString(f);
			check("the backup holds both", text.contains("\"bestWave\": 12") && text.contains("\"bestWave\": 17") && text.contains("Old, Friend"), true);
		}
		s.waveRecords.put(id, solo);
		WaveProgress.retireOldBoards(s, 1);
		check("new boards are never retired", s.waveRecords.size(), 1);
		for (Path f : added) Files.delete(f); // only the one this test wrote
	}

	// ---- real runs ----

	private record Step(String name, BooleanSupplier until, Runnable then) {
	}

	private static final List<Step> STEPS = new ArrayList<>();

	private static void step(String name, BooleanSupplier until, Runnable then) {
		STEPS.add(new Step(name, until, then));
	}

	/** Each step waits for its moment, not for a time. */
	private static void next(MinecraftServer server, int waited) {
		if (STEPS.isEmpty()) {
			finish(server);
			return;
		}
		Step s = STEPS.get(0);
		try {
			if (s.until.getAsBoolean()) {
				STEPS.remove(0);
				s.then.run();
				waited = 0;
			} else if (++waited > 400) {
				check("waited 20s for: " + s.name, Match.debugState(), "there");
				STEPS.clear();
			}
		} catch (RuntimeException e) {
			STEPS.clear();
			crashed(server, e);
			return;
		}
		int w = waited;
		AuraFx.later(server, 1, () -> next(server, w));
	}

	private static boolean in(String phase) {
		return Match.debugState().contains(" " + phase + " ");
	}

	private static String aura() {
		return AuraCurrency.get(PS[0]) + " " + AuraCurrency.get(PS[1]) + " " + AuraCurrency.get(PS[2]);
	}

	private static void aura(int a, int b, int c) {
		AuraCurrency.set(PS[0], a);
		AuraCurrency.set(PS[1], b);
		AuraCurrency.set(PS[2], c);
	}

	private static void open(int players) {
		Match.create(PS[0], Match.Mode.WAVES);
		for (int i = 1; i < players; i++) Match.join(PS[i]);
		check("run with " + players + " starts", Match.start(PS[0]), 1);
	}

	private static void allDown(ServerLevel arena, int players) {
		for (int i = 0; i < players; i++) Arena.catchLethal(PS[i], arena.damageSources().generic(), 500f);
	}

	private static WaveRetry.State retry() {
		return WaveRetry.state(Match.devRun());
	}

	private static void steps(MinecraftServer server, ServerLevel arena) {
		AuraState state = AuraState.get(server);
		STEPS.clear();

		// 1: three players, the price changes hands between confirm and pay
		aura(100, 1000, 50);
		open(3);
		step("wave 1", () -> in("FIGHT") && !Match.devRun().alive.isEmpty(), () -> {
			Match.devRun().wave = 3;
			allDown(arena, 3);
			check("everyone down: asked, ring empty", in("RETRY") + " " + retry().asking + " " + retry().price + " " + Waves.devCountInRing(arena), "true true 300 0");
			check("join while asked", Match.join(PS[0]), 0);
			check("R1 in (100 of 300)", Match.retry(PS[0], true, -1) + " " + retry().shares.size(), "1 0");
			check("R1 in again", Match.retry(PS[0], true, -1), 0);
			check("confirm without a share", Match.retry(PS[0], false, 100), 0);
			check("R2 in", Match.retry(PS[1], true, -1) + " " + retry().shares.values(), "1 [100, 200]");
			check("a wrong amount", Match.retry(PS[1], false, 150) + " " + retry().confirmed.size(), "0 0");
			check("both confirm", Match.retry(PS[0], false, 100) + " " + Match.retry(PS[1], false, 200) + " " + retry().confirmed.size(), "1 1 2");
			AuraCurrency.set(PS[0], 40); // spent in the same tick
			check("paying now fails and takes nothing", WaveRetry.pay(Match.devRun(), List.of(PS)) + " " + aura(), "false 40 1000 50");
		});
		step("new shares", () -> retry().confirmed.isEmpty() && !retry().shares.isEmpty(), () -> {
			check("shares after R1 spent", retry().shares.values(), "[40, 260]");
			check("R2's old button", Match.retry(PS[1], false, 200) + " " + retry().confirmed.size(), "0 0");
			check("both again", Match.retry(PS[0], false, 40) + " " + Match.retry(PS[1], false, 260), "1 1");
			check("R3 joins in: all confirmations void", Match.retry(PS[2], true, -1) + " " + retry().confirmed.size() + " " + retry().shares.values(), "1 0 [40, 210, 50]");
			check("R3 out again", Match.retry(PS[2], false, -1) + " " + retry().shares.values(), "1 [40, 260]");
			Match.retry(PS[0], false, 40);
			Match.retry(PS[1], false, 260);
		});
		step("paid", () -> retry().rising, () -> {
			check("paid in one go", aura() + " used " + retry().used + " retried " + Match.devRun().retried, "0 740 50 used 1 retried true");
			check("no second answer", Match.retry(PS[1], false, 260), 0);
			check("all up again, the one who didn't pay too", Match.debugState().contains(" out=0 "), true);
		});
		step("the same wave again", () -> in("FIGHT") && !Match.devRun().alive.isEmpty(), () -> {
			check("wave", Match.devRun().wave, 3);
			Waves.devClear(Match.devRun());
		});
		step("cleared", () -> in("BREAK"), () -> check("settled: nothing to pay back", retry().paid.size(), 0));
		step("wave 4", () -> in("FIGHT") && Match.devRun().wave == 4, () -> {
			aura(1000, 1000, 1000);
			allDown(arena, 3);
			check("the second one costs more", retry().price, 500);
			for (ServerPlayer p : PS) Match.retry(p, false, -1);
		});
		step("everyone said no", () -> !Match.running(), () -> {
			check("nobody paid, no record after a retry", aura() + " " + state.partyWaveRecords.containsKey(PS[0].getUUID()), "1000 1000 1000 false");
			check("nothing left in the ring", Waves.devCountInRing(arena), 0);

			// 2: an owner stops it while the bought wave is fought
			open(2);
		});
		step("run 2", () -> in("FIGHT"), () -> {
			allDown(arena, 2);
			Match.retry(PS[0], true, -1);
			Match.retry(PS[1], true, -1);
			Match.stop(server);
			check("stopped while asked", aura() + " " + Match.running(), "1000 1000 1000 false");
			open(2);
		});
		for (String phase : new String[]{"rise", "fight", "server"}) {
			step("run for " + phase, () -> in("FIGHT"), () -> {
				aura(1000, 1000, 1000);
				allDown(arena, 2);
				Match.retry(PS[0], true, -1);
				Match.retry(PS[1], true, -1);
				Match.retry(PS[0], false, 150);
				Match.retry(PS[1], false, 150);
			});
			step("paid for " + phase, () -> retry().rising, () -> check("paid (" + phase + ")", aura(), "850 850 1000"));
			step("in " + phase, () -> phase.equals("rise") || in("FIGHT"), () -> {
				if (phase.equals("server")) Match.clearAll();
				else Match.stop(server);
				check("cut short (" + phase + "): all back", aura(), "1000 1000 1000");
				Match.stop(server);
				check("and only once", aura(), "1000 1000 1000");
				// clearAll is for a stopping server: the players are still where they were
				if (phase.equals("server")) for (ServerPlayer p : PS) if (p.isSpectator()) p.setGameMode(net.minecraft.world.level.GameType.ADVENTURE);
				check("ring empty", Waves.devCountInRing(arena), 0);
				open(2);
			});
		}

		// 3: someone leaves after confirming; then everybody does
		step("run 3", () -> in("FIGHT"), () -> {
			Match.devRun().wave = 3;
			allDown(arena, 2);
			Match.retry(PS[0], true, -1);
			Match.retry(PS[1], true, -1);
			Match.retry(PS[0], false, 150);
			Match.leave(PS[1]);
			check("R2 left: R1's share is new and unconfirmed", retry().shares.values() + " " + retry().confirmed.size(), "[300] 0");
			Match.leave(PS[0]);
			var r = state.partyWaveRecords.get(PS[1].getUUID());
			check("all gone: over, unpaid, the score stands for both", Match.running() + " " + aura() + " " + (r == null ? "none" : r.best), "false 1000 1000 1000 2.0");
			open(1);
		});
		step("run 4", () -> in("FIGHT"), () -> {
			allDown(arena, 1);
			Match.retry(PS[0], true, -1);
			Match.retry(PS[0], false, 300);
		});
		step("paid alone", () -> retry().rising, () -> {
			Match.leave(PS[0]);
			check("left while rising: over, ring empty", Match.running() + " " + Waves.devCountInRing(arena), "false 0");
			aura(100, 100, 100);
			open(1);
		});
		step("run 5", () -> in("FIGHT"), () -> {
			allDown(arena, 1);
			check("too poor: not even asked", Match.running() + " " + aura(), "false 100 100 100");
			aura(1000, 1000, 1000);
			AuraConfig.WAVES_RETRY_SECONDS = 5;
			open(1);
		});
		step("run 6", () -> in("FIGHT"), () -> {
			allDown(arena, 1);
			check("a pause stops the clock", Match.pause(PS[0], false), 1);
			check("no answer while paused", Match.retry(PS[0], true, -1), 0);
			Match.pause(PS[0], false);
		});
		step("time's up", () -> !Match.running(), () -> {
			check("nobody paid", aura(), "1000 1000 1000");

			// 4: the weekly run has no retry
			check("weekly run opens", Match.create(PS[0], Match.Mode.WAVES, Waves.Modifier.NONE, 1, true) + " " + Match.startFrom(PS[0], 11) + " " + Match.start(PS[0]), "1 0 1");
		});
		step("weekly wave 1", () -> in("FIGHT"), () -> {
			check("the week's seed", Match.devRun().seed == WaveWeekly.seed(), true);
			Match.devRun().wave = 3;
			allDown(arena, 1);
			var r = WaveWeekly.board(state, false).get(PS[0].getUUID());
			check("no question, its own board", Match.running() + " " + (r == null ? "none" : r.best) + " " + state.waveRecords.containsKey(PS[0].getUUID()), "false 2.0 false");
			fresh(server, PS[0]);

			// 5: a start at wave 11 with a friend's checkpoint
			Match.create(PS[0], Match.Mode.WAVES);
			check("nobody has it", Match.startFrom(PS[0], 11), 0);
			state.getOrCreate(PS[1].getUUID()).waveCheckpoint = 10;
			Match.join(PS[1]);
			check("only the host picks", Match.startFrom(PS[1], 11), 0);
			check("the friend has it", Match.startFrom(PS[0], 11), 1);
			Match.leave(PS[1]);
			check("the friend left: not started", Match.start(PS[0]), 0);
			Match.join(PS[1]);
			check("picked again, started", Match.startFrom(PS[0], 11) + " " + Match.start(PS[0]), "1 1");
		});
		Set<Integer> votes = new HashSet<>();
		step("catching up", () -> in("BREAK"), () -> check("before wave 11", Match.devRun().wave + " " + Match.devRun().preparing() + " " + Waves.devCountInRing(arena), "10 true 0"));
		step("wave 11", () -> {
			var tw = Match.devRun().twists;
			if (tw.open && votes.add(tw.wave)) for (int i = 0; i < 2; i++) WaveTwists.vote(PS[i], tw, 1);
			return in("FIGHT");
		}, () -> {
			check("wave and votes", Match.devRun().wave + " " + votes.size(), "11 " + WaveProgress.twistVotes(11));
			Match.devRun().twists.stacks.clear(); // whichever won: some change the pay
			aura(0, 0, 0);
			Waves.devClear(Match.devRun());
		});
		step("wave 11 cleared", () -> in("BREAK"), () -> {
			check("R1 is paid less", AuraCurrency.get(PS[0]), (int) Math.floor(AuraConfig.WAVES_AURA_PER_WAVE * AuraConfig.WAVES_CHECKPOINT_PAY));
			check("best wave 11, no checkpoint for the one carried", state.getOrCreate(PS[0].getUUID()).waveBest + " " + state.getOrCreate(PS[0].getUUID()).waveCheckpoint, "11 0");
		});
		step("wave 12", () -> in("FIGHT"), () -> {
			allDown(arena, 2);
			check("over, no record from a checkpoint", Match.running() + " " + state.partyWaveRecords.containsKey(PS[0].getUUID()), "false false");
			fresh(server, PS[0]);

			// 6: an owner's start at a wave nobody has (/aura waves start 17)
			aura(0, 0, 0);
			check("admin start at 17", Match.adminWaves(PS[0], 17, Waves.Modifier.NONE) + " " + Match.running(), "1 true");
			check("a second one while it runs", Match.adminWaves(PS[0], 5, Waves.Modifier.NONE), 0);
		});
		step("admin: catching up", () -> in("BREAK"), () -> check("before wave 17", Match.devRun().wave + " " + Match.devRun().admin, "16 true"));
		step("admin: wave 17", () -> {
			var tw = Match.devRun().twists;
			if (tw.open) WaveTwists.vote(PS[0], tw, 1);
			return in("FIGHT");
		}, () -> {
			check("at wave 17", Match.devRun().wave, 17);
			Waves.devClear(Match.devRun());
		});
		step("admin: wave 17 cleared", () -> in("BREAK"), () -> {
			var d = state.getOrCreate(PS[0].getUUID());
			check("nothing earned", AuraCurrency.get(PS[0]) + " " + d.waveBest + " " + d.waveCheckpoint, "0 0 0");
			Match.stop(server);
		});
		next(server, 0);
	}
}
