package com.toast.aurapoints.arena;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.toast.aurapoints.AuraCurrency;
import com.toast.aurapoints.AuraPoints;
import com.toast.aurapoints.ability.AuraFx;
import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.ability.Branch;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.data.AuraPlayerData;
import com.toast.aurapoints.data.AuraState;
import com.toast.aurapoints.shim.neoforge.common.util.FakePlayerFactory;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/**
 * /auradev wavepick: the break after a boss wave with three fake players. P1 picks an aura, then a branch; P2 only has
 * branches and is AFK; P3 has nothing to choose. The order is aura, branch, blessing, twist vote, wave.
 */
public final class WaveAuraPickDevTest {

	private WaveAuraPickDevTest() {
	}

	private static int checks, bad;
	private static final List<Runnable> UNDO = new ArrayList<>();

	private static void check(String what, Object got, Object want) {
		checks++;
		boolean ok = String.valueOf(got).equals(String.valueOf(want));
		if (!ok) bad++;
		AuraPoints.LOGGER.info("[arenatest] {}{}: {}{}", ok ? "" : "BAD ", what, got, ok ? "" : " (must be " + want + ")");
	}

	private static void when(MinecraftServer server, String what, int max, BooleanSupplier when, Runnable then) {
		try {
			if (!when.getAsBoolean()) {
				if (max > 0) {
					AuraFx.later(server, 1, () -> when(server, what, max - 1, when, then));
					return;
				}
				check(what + " in time", false, true);
				finish(server);
				return;
			}
			then.run();
		} catch (RuntimeException e) {
			bad++;
			AuraPoints.LOGGER.error("[arenatest] BAD step after {}", what, e);
			finish(server);
		}
	}

	private static void finish(MinecraftServer server) {
		Match.stop(server);
		UNDO.forEach(Runnable::run);
		UNDO.clear();
		Duel.TEST_PLAYERS.clear();
		AuraPoints.LOGGER.info("[arenatest] wavepick: {} checks, {} wrong", checks, bad);
		AuraPoints.LOGGER.info("WAVETEST DONE");
	}

	private static AuraPlayerData data(ServerPlayer p) {
		return AuraState.get(p.getServer()).getOrCreate(p.getUUID());
	}

	private static ServerPlayer fake(ServerLevel arena, int i, AuraType aura, int mastery) {
		ServerPlayer p = FakePlayerFactory.get(arena, new GameProfile(UUID.fromString("5d1e3c1a-0000-4000-8000-00000000f1" + (10 + i)), "P" + (i + 1)));
		AuraPlayerData d = data(p);
		d.aura = aura;
		d.arenaRealAura = null;
		d.rolled.clear();
		d.awakened.clear();
		d.owned.clear();
		d.mastery.clear();
		d.branches.clear();
		d.branchUsed.clear();
		if (mastery > 0) d.mastery.put(aura, mastery);
		Duel.TEST_PLAYERS.put(p.getUUID(), p);
		p.moveTo(Arena.LOBBY.x + i, Arena.LOBBY.y, Arena.LOBBY.z);
		return p;
	}

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		// /auradev switchshow: you switch to Water, back to Fire and to Blue Flame, two seconds apart, with the real commands
		dispatcher.register(Commands.literal("auradev").requires(s -> s.hasPermission(4)).then(Commands.literal("switchshow").executes(ctx -> {
			ServerPlayer p = ctx.getSource().getPlayerOrException();
			MinecraftServer server = ctx.getSource().getServer();
			AuraPlayerData d = data(p);
			d.aura = AuraType.FIRE;
			d.rolled.add(AuraType.FIRE);
			d.rolled.add(AuraType.WATER);
			d.mastery.put(AuraType.FIRE, AuraConfig.BRANCH_MASTERY_REQUIRED);
			d.branches.remove(AuraType.FIRE);
			AuraCurrency.set(p, 2000);
			String[] cmds = {"aura switch water", "aura switch fire", "aura branch blue_flame"};
			for (int i = 0; i < cmds.length; i++) {
				String cmd = cmds[i];
				AuraFx.later(server, 40 + 40 * i, () -> {
					if (!AuraFx.alive(p)) return;
					server.getCommands().performPrefixedCommand(p.createCommandSourceStack(), cmd);
					AuraPoints.LOGGER.info("[switchshow] {} -> {} {}, {} Aura", cmd, data(p).aura, data(p).branches.get(AuraType.FIRE), AuraCurrency.get(p));
				});
			}
			return 1;
		})));
		dispatcher.register(Commands.literal("auradev").requires(s -> s.hasPermission(4)).then(Commands.literal("wavepick").executes(ctx -> {
			MinecraftServer server = ctx.getSource().getServer();
			ServerLevel arena = Arena.level(server);
			if (arena == null) return 0;
			checks = bad = 0;
			Match.stop(server);
			for (int cx = -2; cx <= 1; cx++) for (int cz = -2; cz <= 1; cz++) arena.setChunkForced(cx, (Arena.RING_Z >> 4) + cz, true);
			int pick = AuraConfig.WAVES_AURA_PICK_SECONDS, bless = AuraConfig.WAVES_BLESSING_PICK_SECONDS, every = AuraConfig.WAVES_TWIST_EVERY;
			String off = AuraConfig.WAVES_BLESSINGS_OFF;
			boolean special = AuraConfig.WAVES_SPECIAL_ENABLED, events = AuraConfig.WAVES_EVENTS_ENABLED;
			UNDO.add(() -> {
				for (int cx = -2; cx <= 1; cx++) for (int cz = -2; cz <= 1; cz++) arena.setChunkForced(cx, (Arena.RING_Z >> 4) + cz, false);
				AuraConfig.WAVES_AURA_PICK_SECONDS = pick;
				AuraConfig.WAVES_BLESSING_PICK_SECONDS = bless;
				AuraConfig.WAVES_BLESSINGS_OFF = off;
				AuraConfig.WAVES_TWIST_EVERY = every;
				AuraConfig.WAVES_SPECIAL_ENABLED = special;
				AuraConfig.WAVES_EVENTS_ENABLED = events;
				RingLayout.forced = null;
			});
			AuraConfig.WAVES_AURA_PICK_SECONDS = 5;
			AuraConfig.WAVES_BLESSING_PICK_SECONDS = 4;
			AuraConfig.WAVES_BLESSINGS_OFF = "wild_magic";
			AuraConfig.WAVES_TWIST_EVERY = 5; // a vote in the same break
			AuraConfig.WAVES_SPECIAL_ENABLED = AuraConfig.WAVES_EVENTS_ENABLED = false;
			RingLayout.forced = RingLayout.PILLARS;
			int need = AuraConfig.BRANCH_MASTERY_REQUIRED;
			ServerPlayer a = fake(arena, 0, AuraType.FIRE, need), b = fake(arena, 1, AuraType.FROST, need), c = fake(arena, 2, AuraType.WIND, 0);
			data(a).rolled.add(AuraType.EARTH);
			data(a).mastery.put(AuraType.EARTH, need);
			check("create / join / join / start", Match.create(a, Match.Mode.WAVES) + "" + Match.join(b) + Match.join(c) + Match.start(a), "1111");
			when(server, "wave 1", 300, () -> Match.devRun() != null && Match.devRun().wave == 1 && !Match.devRun().alive.isEmpty(), () -> {
				Match.devRun().wave = 5; // cleared as a boss wave
				Waves.devClear(Match.devRun());
				when(server, "the boss break", 100, () -> Match.branchSwitchOpen(a), () -> opened(server, a, b, c));
			});
			return 1;
		})));
	}

	/** Blessing cards open right now (WaveBlessings.busy also means one still to come). */
	private static boolean cards(Waves.Run run, ServerPlayer p) {
		return !WaveBlessings.state(run).held(p).offer.isEmpty();
	}

	private static boolean choosing(ServerPlayer p) {
		return WaveAuraPick.choosing(Match.devRun(), p.getUUID());
	}

	private static void opened(MinecraftServer server, ServerPlayer a, ServerPlayer b, ServerPlayer c) {
		Waves.Run run = Match.devRun();
		long start = server.getTickCount();
		check("P1 aura cards, P2 branch cards, P3 nothing", choosing(a) + " " + WaveAuraPick.pickingAura(run, a) + " / " + choosing(b) + " " + WaveAuraPick.pickingAura(run, b) + " / " + choosing(c), "true true / true false / false");
		// the one with nothing to choose gets on with the blessing, the others' waits for their aura
		when(server, "P3's blessing", 80, () -> cards(run, c), () -> {
			check("P1 and P2 still without blessing cards", cards(run, a) + " " + cards(run, b), "false false");
			check("no twist vote yet", run.twists.open, false);
			check("an aura never held", Match.switchAura(a, "void") + " " + data(a).aura, "0 FIRE");
			check("P1 -> Earth", Match.switchAura(a, "earth") + " " + data(a).aura + " " + data(a).arenaRealAura, "1 EARTH FIRE");
			check("P1's branch cards follow", choosing(a) + " " + WaveAuraPick.pickingAura(run, a), "true false");
			Branch want = Branch.of(AuraType.EARTH).get(1);
			int had = AuraCurrency.get(a);
			Branch.pick(a, want);
			check("P1's branch, the first one free", Branch.current(data(a)) + " " + (AuraCurrency.get(a) - had), want + " 0");
			when(server, "P1's blessing", 60, () -> cards(run, a), () -> {
				check("P1 done choosing", choosing(a), false);
				check("the cards again during the blessing", Match.switchAura(a, "cards"), 0);
				check("P2 is still asked, no vote", choosing(b) + " " + run.twists.open, "true false");
				check("P2 asks for the cards again: no fresh timer", Match.switchAura(b, "cards"), 1);
				when(server, "P2 out of time", 120, () -> !choosing(b), () -> {
					long took = server.getTickCount() - start;
					check("P2 kept everything", data(b).aura + " " + data(b).branches.get(AuraType.FROST), "FROST null");
					check("P2's time was the 5 s it started with (" + took + " ticks)", took >= 95 && took <= 125, true);
					check("still no vote: P2's blessing comes first", run.twists.open, false);
					when(server, "the twist vote", 400, () -> run.twists.open, () -> {
						check("nobody has cards open under the vote", choosing(a) + " " + choosing(b) + " " + cards(run, a) + " " + cards(run, b) + " " + cards(run, c), "false false false false false");
						check("not in wave 6 yet", run.wave, 5);
						when(server, "wave 6", 600, () -> run.wave == 6 && !run.alive.isEmpty(), () -> {
							check("no switch any more", Match.switchAura(a, "fire") + " " + data(a).aura, "0 EARTH");
							Match.stop(server);
							check("after the run: P1's own aura, the branch stays", data(a).aura + " " + data(a).arenaRealAura + " " + data(a).branches.get(AuraType.EARTH), "FIRE null " + want);
							finish(server);
						});
					});
				});
			});
		});
	}
}
