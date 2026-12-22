package com.toast.aurapoints.arena;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.toast.aurapoints.AuraCurrency;
import com.toast.aurapoints.AuraPoints;
import com.toast.aurapoints.ability.AuraFx;
import com.toast.aurapoints.ability.Reactions;
import com.toast.aurapoints.config.AuraConfig;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;

/**
 * DEV ONLY: /auradev waveevents - which waves get a special or an event over many seeds, then every one of them in a
 * real run with two fake players, and that clear, retry, pause and stop leave nothing behind.
 * /auradev wavetry NAME [wave] - the next wave of your own run is this special wave or event (for looking at it).
 */
public final class WaveEventsDevTest {

	private WaveEventsDevTest() {
	}

	private static int bad, checks;

	private static void check(String what, Object got, Object want) {
		checks++;
		boolean ok = String.valueOf(got).equals(String.valueOf(want));
		if (!ok) bad++;
		AuraPoints.LOGGER.info("[arenatest] {}{}: {}{}", ok ? "" : "BAD ", what, got, ok ? "" : " (must be " + want + ")");
	}

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("auradev").requires(s -> s.hasPermission(4)).then(Commands.literal("waveevents").executes(ctx -> {
			bad = checks = 0;
			plans();
			run(ctx.getSource().getServer());
			return 1;
		})).then(Commands.literal("wavetry").then(Commands.argument("name", StringArgumentType.word())
				.executes(ctx -> tryOut(StringArgumentType.getString(ctx, "name"), 7))
				.then(Commands.argument("wave", IntegerArgumentType.integer(1, 99)).executes(ctx -> tryOut(StringArgumentType.getString(ctx, "name"), IntegerArgumentType.getInteger(ctx, "wave")))))));
	}

	static int tryOut(String name, int wave) {
		Waves.Run run = Match.devRun();
		if (run == null) return 0;
		force(name);
		run.wave = wave - 1;
		Waves.devClear(run);
		return 1;
	}

	private static void force(String name) {
		WaveEvents.devSpecial = null;
		WaveEvents.devEvent = null;
		for (var s : WaveEvents.Special.values()) if (s.name().equalsIgnoreCase(name)) WaveEvents.devSpecial = s;
		for (var e : WaveEvents.Event.values()) if (e.name().equalsIgnoreCase(name)) WaveEvents.devEvent = e;
	}

	private static void plans() {
		int onBoss = 0, notOne = 0, missing = 0, both = 0, early = 0, waves = 0, events = 0, unlike = 0;
		for (int seed = 0; seed < 400; seed++) {
			Waves.Run run = new Waves.Run(seed * 7919L + 5), again = new Waves.Run(seed * 7919L + 5);
			Set<WaveEvents.Special> types = EnumSet.noneOf(WaveEvents.Special.class);
			int every = AuraConfig.WAVES_BOSS_EVERY;
			for (int block = 0; block < 6; block++) {
				int n = 0;
				for (int w = block * every + 1; w <= (block + 1) * every; w++) {
					var s = WaveEvents.specialOf(run, w);
					var e = WaveEvents.eventOf(run, w);
					if (s != WaveEvents.specialOf(again, w) || e != WaveEvents.eventOf(again, w)) unlike++;
					if (s != null) {
						n++;
						types.add(s);
						if (Waves.isBossWave(w)) onBoss++;
						if (w < AuraConfig.WAVES_SPECIAL_FROM) early++;
					}
					if (s != null && e != null || e != null && Waves.isBossWave(w)) both++;
					if (e != null && w < AuraConfig.WAVES_EVENTS_FROM) early++;
					if (w >= AuraConfig.WAVES_EVENTS_FROM && s == null && !Waves.isBossWave(w)) {
						waves++;
						if (e != null) events++;
					}
				}
				if (n != (block == 0 ? 0 : 1)) notOne++;
			}
			if (types.size() < 5) missing++; // five blocks, five types
		}
		check("400 seeds: on a boss wave, not exactly one between bosses, a type missing in 25 waves, special and event at once, too early, not the same twice",
				onBoss + " " + notOne + " " + missing + " " + both + " " + early + " " + unlike, "0 0 0 0 0 0");
		double share = events / (double) waves;
		check("share of waves with an event is near " + AuraConfig.WAVES_EVENTS_CHANCE + " (" + Math.round(share * 1000) / 10.0 + "%)", Math.abs(share - AuraConfig.WAVES_EVENTS_CHANCE) < 0.02, true);
		check("15 Aura over 1, 2, 4 and 8", Arrays.toString(WaveEvents.shares(15, 1)) + Arrays.toString(WaveEvents.shares(15, 2)) + Arrays.toString(WaveEvents.shares(15, 4)) + Arrays.toString(WaveEvents.shares(15, 8)),
				"[15][8, 7][4, 4, 4, 3][2, 2, 2, 2, 2, 2, 2, 1]");
		Waves.Run run = new Waves.Run(99);
		run.wave = 12;
		WaveEvents.devSpecial = null;
		WaveEvents.devEvent = WaveEvents.Event.AURA_WELL;
		Waves.roll(run, 2);
		int plain = run.queue.size();
		force("BLACKOUT");
		Waves.roll(run, 2);
		check("Blackout: a quarter fewer mobs", run.queue.size() + " " + run.queueAura.size(), (int) Math.ceil(plain * 0.75) + " " + (int) Math.ceil(plain * 0.75));
		force("ELEMENTAL_TIDE");
		Waves.roll(run, 2);
		var auras = new java.util.HashSet<>(run.queueAura);
		auras.remove(null);
		check("Tide: one element, " + run.queueAura.stream().filter(a -> a != null).count() + " of " + plain + " touched", auras.size(), 1);
		force("");
		for (String line : Waves.describePlan(1, 30)) AuraPoints.LOGGER.info("[arenatest] solo {}", line);
	}

	// ---- a real run ----

	private record Step(String name, BooleanSupplier until, Runnable then) {
	}

	private static final List<Step> STEPS = new ArrayList<>();

	private static void step(String name, BooleanSupplier until, Runnable then) {
		STEPS.add(new Step(name, until, then));
	}

	private static void next(MinecraftServer server, Runnable done, int waited) {
		if (STEPS.isEmpty()) {
			done.run();
			return;
		}
		Step s = STEPS.get(0);
		try {
			if (s.until.getAsBoolean()) {
				STEPS.remove(0);
				s.then.run();
				waited = 0;
			} else if (++waited > 500) {
				check("waited 25s for: " + s.name, Match.debugState(), "there");
				STEPS.clear();
			}
		} catch (RuntimeException e) {
			bad++;
			STEPS.clear();
			AuraPoints.LOGGER.error("[arenatest] BAD the test itself failed at: " + s.name, e);
		}
		int w = waited;
		AuraFx.later(server, 1, () -> next(server, done, w));
	}

	private static WaveEvents.State st() {
		return WaveEvents.state(Match.devRun());
	}

	private static int props(ServerLevel arena) {
		return arena.getEntitiesOfClass(Display.BlockDisplay.class, new AABB(-30, Arena.RING_FLOOR - 2, Arena.RING_Z - 30, 31, Arena.RING_FLOOR + 22, Arena.RING_Z + 31), d -> d.getTags().contains("aurapoints_prop")).size();
	}

	private static Mob someMob() {
		for (Mob m : Match.devRun().alive) if (m.isAlive()) return m;
		return null;
	}

	/** The next wave is this one; {@code then} runs a moment into it. */
	private static void wave(String name, Runnable then) {
		step("before " + name, () -> Match.debugState().contains(" FIGHT "), () -> {
			force(name);
			Match.devRun().wave = 6;
			Waves.devClear(Match.devRun());
		});
		step(name, () -> Match.debugState().contains(" FIGHT ") && Match.devRun().wave == 7 && st().t > 2 && someMob() != null, then);
	}

	private static void run(MinecraftServer server) {
		ServerLevel arena = Arena.level(server);
		Match.stop(server);
		STEPS.clear();
		ServerPlayer a = WaveMobsDevTest.fake(arena, 1), b = WaveMobsDevTest.fake(arena, 2);
		int countdown = AuraConfig.DUEL_COUNTDOWN_SECONDS, brk = AuraConfig.WAVES_BREAK_SECONDS;
		Map<String, Integer> n = new HashMap<>();
		AuraConfig.DUEL_COUNTDOWN_SECONDS = 1;
		AuraConfig.WAVES_BREAK_SECONDS = 1;
		hold(arena, true);
		Match.create(a, Match.Mode.WAVES);
		Match.join(b);
		check("start", Match.start(a), 1);

		wave("THUNDERSTORM", () -> {
			check("storm: a mob and a player count as Wet", Reactions.marked(someMob(), Reactions.Mark.WET) + " " + Reactions.marked(a, Reactions.Mark.WET), "true true");
			check("announced in the break", st().announced, 7);
		});
		step("marked spots", () -> !st().spots.isEmpty(), () -> {
			var spot = st().spots.get(0);
			Mob m = someMob();
			m.setNoAi(true);
			m.teleportTo(spot.at.x, spot.at.y, spot.at.z);
			Match.pause(a, false);
			n.put("t", spot.t);
			AuraFx.later(server, 10, () -> {
				check("a pause holds the strike", st().spots.isEmpty() ? "gone" : st().spots.get(0).t, n.get("t"));
				Match.pause(a, false);
				m.setNoAi(true); // the end of the pause gave it its AI back: it stays on the mark
				m.teleportTo(spot.at.x, spot.at.y, spot.at.z);
			});
		});
		step("struck", () -> st().strikes >= 3, () -> check("the mob on the mark was hit", st().strikeHits >= 1, true));

		wave("BOUNTY", () -> check("not Wet any more", Reactions.marked(someMob(), Reactions.Mark.WET), false));
		step("the runner", () -> st().bounty != null, () -> {
			check("it counts for the wave, with a bar", Match.devRun().counted.size() + " " + (st().bar != null), "1 true");
			AuraCurrency.set(a, 0);
			AuraCurrency.set(b, 0);
			st().bounty.invulnerableTime = 0;
			st().bounty.hurt(arena.damageSources().playerAttack(b), 9999);
			check("caught: split, the catcher first", AuraCurrency.get(a) + " " + AuraCurrency.get(b) + " " + st().caught + " " + (st().bar == null), "7 8 1 true");
		});
		wave("BOUNTY", () -> {
		});
		step("the runner again", () -> st().bounty != null, () -> {
			AuraCurrency.set(a, 0);
			st().bountyLeft = 2;
		});
		step("it got away", () -> st().escaped == 1, () -> check("nothing paid, nothing left to wait for", AuraCurrency.get(a) + " " + Match.devRun().counted.size() + " " + (st().bar == null), "0 0 true"));

		wave("HOT_FLOOR", () -> {
		});
		step("glowing floor", () -> !st().spots.isEmpty(), () -> {
			check("zones and their discs", st().spots.size() + " " + props(arena), AuraConfig.WAVES_FLOOR_ZONES + " " + AuraConfig.WAVES_FLOOR_ZONES * 3);
			Mob m = someMob();
			m.setNoAi(true);
			Vec3 at = st().spots.get(0).at;
			m.teleportTo(at.x, at.y, at.z);
			check("only glowing so far", st().burns, 0);
		});
		step("burning floor", () -> st().burns > 0, () -> check("the mob burns", someMob() == null || someMob().getRemainingFireTicks() > 0 || someMob().isOnFire() || st().burns > 0, true));

		wave("BLACKOUT", () -> check("hot floor is gone", st().spots.size() + " " + props(arena), "0 0"));
		step("dark", () -> st().dark.size() == 2, () -> {
			check("both in the dark", a.hasEffect(MobEffects.DARKNESS) + " " + b.hasEffect(MobEffects.DARKNESS), "true true");
			Waves.devClear(Match.devRun());
		});
		step("light again", () -> Match.debugState().contains(" BREAK "), () -> check("light again", a.hasEffect(MobEffects.DARKNESS) + " " + st().dark.size(), "false 0"));

		wave("SUPPLY_DROP", () -> {
		});
		step("the crate", () -> st().at != null && st().t > 125, () -> {
			a.setHealth(4);
			b.setHealth(3);
			check("nobody near: no progress", st().hold, 0);
			a.moveTo(st().at.x + 1, st().at.y, st().at.z);
		});
		step("taken", () -> st().supplies == 1, () -> {
			check("both healed, crate gone", (a.getHealth() == a.getMaxHealth()) + " " + (b.getHealth() == b.getMaxHealth()) + " " + props(arena) + " " + (st().at == null), "true true 0 true");
		});

		wave("CURSED_CHEST", () -> {
		});
		step("the chest", () -> st().at != null, () -> {
			a.moveTo(st().at.x + 1, st().at.y, st().at.z);
			n.put("left", st().left);
		});
		step("a while next to it", () -> st().left < n.get("left") - 30, () -> {
			check("standing there doesn't open it", st().chests, 0);
			a.setShiftKeyDown(true);
		});
		step("opened", () -> st().chests == 1, () -> {
			a.setShiftKeyDown(false);
			check("three elites that count", st().elites.size() + " " + Match.devRun().counted.size() + " " + props(arena), "3 3 0");
			List<Mob> elites = new ArrayList<>(st().elites);
			elites.get(0).kill();
			elites.get(1).kill();
			check("two down: no reward yet", st().bonus, 0);
			elites.get(2).kill();
			check("all down: one more card", st().bonus, 1);
		});

		wave("CURSED_CHEST", () -> {
		});
		step("the chest again", () -> st().at != null, () -> {
			a.moveTo(st().at.x + 1, st().at.y, st().at.z);
			a.setShiftKeyDown(true);
		});
		step("opened again", () -> st().chests == 2, () -> {
			a.setShiftKeyDown(false);
			AuraCurrency.set(a, 1000);
			for (ServerPlayer p : List.of(a, b)) Arena.catchLethal(p, arena.damageSources().generic(), 500f);
			check("all down with elites out: asked, ring empty, no card", Match.debugState().contains(" RETRY ") + " " + Waves.devCountInRing(arena) + " " + Match.devRun().counted.size() + " " + st().bonus, "true 0 0 1");
			Match.retry(a, true, -1);
			Match.retry(a, false, WaveRetry.state(Match.devRun()).price);
			Match.retry(b, false, -1);
		});
		step("the same wave again", () -> Match.debugState().contains(" FIGHT ") && st().at != null, () -> check("with the same event", st().event, "CURSED_CHEST"));

		wave("AURA_WELL", () -> {
		});
		step("the well", () -> st().at != null, () -> {
			Mob m = someMob();
			m.setNoAi(true);
			a.moveTo(st().at.x + 20, st().at.y, st().at.z);
			m.invulnerableTime = 0;
			m.hurt(arena.damageSources().playerAttack(a), 1);
			check("from outside: nothing", st().lastWell, 0.0f);
			a.moveTo(st().at.x + 1, st().at.y, st().at.z);
			float in = WaveModules.damage(m, arena.damageSources().playerAttack(a), 10);
			a.moveTo(st().at.x + 20, st().at.y, st().at.z);
			float out = WaveModules.damage(m, arena.damageSources().playerAttack(a), 10);
			check("from inside: +30%", Math.round(in / out * 100), Math.round((1 + AuraConfig.WAVES_WELL_DAMAGE) * 100));
			st().left = 2;
		});
		step("the well is gone", () -> st().at == null, () -> {
		});
		wave("HOT_FLOOR", () -> {
		});
		step("zones", () -> !st().spots.isEmpty(), () -> {
			Match.stop(server);
			check("stopped in the middle: no mobs, no props", Waves.devCountInRing(arena) + " " + props(arena), "0 0");
		});
		next(server, () -> {
			Match.stop(server);
			force("");
			AuraConfig.DUEL_COUNTDOWN_SECONDS = countdown;
			AuraConfig.WAVES_BREAK_SECONDS = brk;
			hold(arena, false);
			AuraCurrency.set(a, 0);
			AuraCurrency.set(b, 0);
			Duel.TEST_PLAYERS.clear();
			AuraPoints.LOGGER.info("[arenatest] waveevents: {} checks, {} wrong", checks, bad);
			AuraPoints.LOGGER.info("WAVETEST DONE");
		}, 0);
	}

	private static void hold(ServerLevel arena, boolean on) {
		for (int cx = -2; cx <= 1; cx++) for (int cz = -2; cz <= 2; cz++) arena.setChunkForced(cx, (Arena.RING_Z >> 4) + cz, on);
	}
}
