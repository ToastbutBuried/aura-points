package com.toast.aurapoints.arena;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.toast.aurapoints.AuraCurrency;
import com.toast.aurapoints.AuraPoints;
import com.toast.aurapoints.ability.AuraAbilities;
import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.ability.AuraFx;
import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.ability.Ultimates;
import com.toast.aurapoints.arena.WaveBlessings.Blessing;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.data.AuraState;
import com.toast.aurapoints.shim.neoforge.common.util.FakePlayerFactory;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/**
 * /auradev blessings (dev servers): the offers, every blessing's numbers, Wild Magic's values and rerolls and the clean-up,
 * with fake players in a real run. "[arenatest] ... (must be X)" lines, BAD in front of a wrong one, "WAVETEST DONE" at the end.
 */
public final class WaveBlessingsDevTest {

	private WaveBlessingsDevTest() {
	}

	private static int bad;

	private static void check(String what, Object is, Object must) {
		boolean ok = String.valueOf(is).equals(String.valueOf(must));
		if (!ok) bad++;
		AuraPoints.LOGGER.info("[arenatest] {}{}: {} (must be {})", ok ? "" : "BAD ", what, is, must);
	}

	private static void near(String what, double is, double must) {
		boolean ok = Math.abs(is - must) < 0.02 * Math.max(1, Math.abs(must));
		if (!ok) bad++;
		AuraPoints.LOGGER.info("[arenatest] {}{}: {} (must be {})", ok ? "" : "BAD ", what, AuraAbilities.fmt(Math.round(is * 100) / 100f), AuraAbilities.fmt(Math.round(must * 100) / 100f));
	}

	/** Goes on as soon as {@code when} holds; {@code max} ticks later it goes on anyway and says so. */
	private static void when(MinecraftServer server, String what, int max, BooleanSupplier when, Runnable then) {
		if (when.getAsBoolean() || max <= 0) {
			if (max <= 0) check(what + " in time", false, true);
			try {
				then.run();
			} catch (RuntimeException e) {
				bad++;
				AuraPoints.LOGGER.error("[arenatest] BAD step after {}", what, e);
				finish(server);
			}
			return;
		}
		AuraFx.later(server, 1, () -> when(server, what, max - 1, when, then));
	}

	private static int pickSeconds, readySeconds, breakSeconds, voteSeconds;
	private static String off;
	private static boolean noCooldowns;

	/** No real player is near: without this the ring's chunks unload and take the mobs along. */
	private static void hold(ServerLevel arena, boolean on) {
		for (int cx = -2; cx <= 1; cx++) for (int cz = -2; cz <= 2; cz++) arena.setChunkForced(cx, (Arena.RING_Z >> 4) + cz, on);
	}

	private static void finish(MinecraftServer server) {
		hold(Arena.level(server), false);
		Match.stop(server);
		Duel.TEST_PLAYERS.clear();
		AuraConfig.WAVES_BLESSING_PICK_SECONDS = pickSeconds;
		AuraConfig.WAVES_WILD_READY_SECONDS = readySeconds;
		AuraConfig.WAVES_BLESSING_BREAK_SECONDS = breakSeconds;
		AuraConfig.WAVES_BOSS_BREAK_SECONDS = voteSeconds;
		AuraConfig.WAVES_BLESSINGS_OFF = off;
		AuraState.get(server).cooldownsDisabled = noCooldowns;
		AuraPoints.LOGGER.info("[arenatest] blessings: {} wrong", bad);
		RingLayout.forced = null;
		AuraPoints.LOGGER.info("WAVETEST DONE");
	}

	private static ServerPlayer fake(ServerLevel arena, int i, String name, AuraType aura) {
		ServerPlayer p = FakePlayerFactory.get(arena, new GameProfile(UUID.fromString("5d1e3c1a-0000-4000-8000-00000000f0" + (10 + i)), name));
		var data = AuraState.get(arena.getServer()).getOrCreate(p.getUUID());
		data.arenaRealAura = null;
		data.aura = aura;
		// what another test left on these two would open aura cards first (WaveAuraPick)
		AuraPoints.LOGGER.info("[arenatest] {} left over: auras {}, branch pick {}", name, WaveAuras.unlocked(p, data), com.toast.aurapoints.ability.Branch.blocker(data) == null);
		data.rolled.clear();
		data.awakened.clear();
		data.owned.clear();
		data.mastery.clear();
		data.branches.clear();
		data.trialKit = true;
		data.awakened.add(aura);
		Duel.TEST_PLAYERS.put(p.getUUID(), p);
		p.moveTo(Arena.LOBBY.x + i, Arena.LOBBY.y, Arena.LOBBY.z);
		return p;
	}

	/** {@code n} mobs of the running wave on one spot, standing still, with this much health each. */
	private static List<Mob> mobs(ServerLevel arena, Waves.Run run, ServerPlayer near, int n, double health) {
		List<Mob> out = new ArrayList<>();
		for (int i = 0; i < n; i++) {
			Mob m = Waves.spawn(arena, run, Waves.KINDS.get(3), null, near.position().add(2 + i * 0.1, 0, 0));
			if (m == null) continue;
			m.moveTo(near.getX() + 2 + i * 0.1, near.getY(), near.getZ()); // spawn() scatters them by 1.5 blocks
			m.setNoAi(true);
			m.getAttribute(Attributes.MAX_HEALTH).setBaseValue(health);
			m.getAttribute(Attributes.ARMOR).setBaseValue(0);
			m.setHealth(m.getMaxHealth());
			run.alive.add(m);
			out.add(m);
		}
		return out;
	}

	private static float hit(ServerLevel arena, ServerPlayer p, Mob m, float damage) {
		return WaveModules.damage(m, arena.damageSources().playerAttack(p), damage);
	}

	private static void abilityKill(ServerLevel arena, ServerPlayer p, Mob m) {
		m.invulnerableTime = 0;
		m.hurt(arena.damageSources().playerAttack(p), AuraAbilities.vsMob(m, 5000));
	}

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		// /auradev wildspin 45-130 [STRAIGHT|OVER|BACK|DOUBLE] [again]: plays these values for your abilities, no run needed
		dispatcher.register(Commands.literal("auradev").requires(s -> s.hasPermission(4)).then(Commands.literal("wildspin")
				.then(Commands.argument("values", com.mojang.brigadier.arguments.StringArgumentType.word())
						.executes(ctx -> wildspin(ctx, "", true))
						.then(Commands.argument("tease", com.mojang.brigadier.arguments.StringArgumentType.word())
								.executes(ctx -> wildspin(ctx, com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "tease"), true))
								.then(Commands.literal("again").executes(ctx -> wildspin(ctx, com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "tease"), false)))))));
		// /auradev blessingcards [5]: an offer on your screen, for looking at only
		dispatcher.register(Commands.literal("auradev").requires(s -> s.hasPermission(4)).then(Commands.literal("blessingcards")
				.then(Commands.argument("cards", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 5)).executes(ctx -> {
					WaveBlessings.showOffer(ctx.getSource().getPlayerOrException(), com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "cards"));
					return 1;
				}))));
		dispatcher.register(Commands.literal("auradev").requires(s -> s.hasPermission(4)).then(Commands.literal("blessings").executes(ctx -> {
			MinecraftServer server = ctx.getSource().getServer();
			ServerLevel arena = Arena.level(server);
			if (arena == null) return 0;
			bad = 0;
			hold(arena, true);
			pickSeconds = AuraConfig.WAVES_BLESSING_PICK_SECONDS;
			readySeconds = AuraConfig.WAVES_WILD_READY_SECONDS;
			breakSeconds = AuraConfig.WAVES_BLESSING_BREAK_SECONDS;
			voteSeconds = AuraConfig.WAVES_BOSS_BREAK_SECONDS;
			off = AuraConfig.WAVES_BLESSINGS_OFF;
			noCooldowns = AuraState.get(server).cooldownsDisabled;
			AuraState.get(server).cooldownsDisabled = false;
			ServerPlayer fire = fake(arena, 0, "B1", AuraType.FIRE), mage = fake(arena, 1, "B2", AuraType.MAGE);
			offers(arena, fire, mage);
			AuraConfig.WAVES_BLESSING_PICK_SECONDS = 2;
			AuraConfig.WAVES_WILD_READY_SECONDS = 2;
			AuraConfig.WAVES_BLESSING_BREAK_SECONDS = 4;
			AuraConfig.WAVES_BOSS_BREAK_SECONDS = 4;
			AuraConfig.WAVES_BLESSINGS_OFF = "wild_magic";
		RingLayout.forced = RingLayout.PILLARS; // mobs are put next to the middle: the Terraces have a dais there
			check("create / join / start", Match.create(fire, Match.Mode.WAVES) + "" + Match.join(mage) + Match.start(fire), "111");
			when(server, "wave 1", 200, () -> Match.devRun() != null && Match.devRun().wave == 1 && !Match.devRun().alive.isEmpty(), () -> picks(server, arena, fire, mage));
			return 1;
		})));
	}

	private static int wildspin(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx, String tease, boolean first) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
		ServerPlayer p = ctx.getSource().getPlayerOrException();
		String[] values = com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "values").split("-");
		// the whole kit, bought or not: a fresh dev world owns nothing
		var data = AuraState.get(p.getServer()).getOrCreate(p.getUUID());
		List<Ability> all = new java.util.ArrayList<>();
		if (data.aura != null) for (Ability a : data.aura.abilities(com.toast.aurapoints.ability.Branch.current(data))) if (a.active && a.cooldownTicks() > 0) all.add(a);
		if (all.isEmpty()) ctx.getSource().sendFailure(net.minecraft.network.chat.Component.literal("Pick an aura first."));
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < values.length && i < all.size(); i++) sb.append(i > 0 ? "," : "").append(all.get(i).name()).append(':').append(Integer.parseInt(values[i].trim()));
		char f = WaveBlessings.FIELD;
		com.toast.aurapoints.network.NetworkHandler.sendFx(p, com.toast.aurapoints.network.FxPacket.WILD_MAGIC, p.getId(), "spin" + f + 0 + f + (first ? 1 : 0) + f + (WaveWildMagic.isMage(p) ? 1 : 0) + f + sb + f + tease);
		int n = Math.min(values.length, all.size());
		AuraFx.later(p.getServer(), WaveWildMagic.length(n, first) + 2, () -> com.toast.aurapoints.network.NetworkHandler.sendFx(p, com.toast.aurapoints.network.FxPacket.WILD_MAGIC, p.getId(),
				"ask" + f + 0 + f + 2 + f + 0 + f + 600 + f + sb));
		return n;
	}

	// ---- the offers, without a match ----

	private static void offers(ServerLevel arena, ServerPlayer fire, ServerPlayer mage) {
		Waves.Run a = new Waves.Run(42), b = new Waves.Run(42), c = new Waves.Run(43);
		for (Waves.Run r : List.of(a, b, c)) {
			r.wave = 5;
			WaveBlessings.state(r).held(fire);
			WaveBlessings.state(r).held(mage);
		}
		AuraConfig.WAVES_BLESSINGS_OFF = "";
		check("same seed, same offer", WaveBlessings.roll(a, fire, 2).equals(WaveBlessings.roll(b, fire, 2)) && WaveBlessings.roll(a, mage, 2).equals(WaveBlessings.roll(b, mage, 2)), true);
		check("other seed or place, other offer", !WaveBlessings.roll(a, fire, 2).equals(WaveBlessings.roll(c, fire, 2)) || !WaveBlessings.roll(a, fire, 2).equals(WaveBlessings.roll(a, mage, 2)), true);
		check("choices", WaveBlessings.roll(a, fire, 2).size(), 3);
		WaveBlessings.state(a).bonusNow = 1;
		check("choices with a Cursed Chest's bonus", WaveBlessings.roll(a, fire, 2).size(), 4);
		java.util.Set<Blessing> solo = new java.util.TreeSet<>(), duo = new java.util.TreeSet<>(), blood = new java.util.TreeSet<>(), m = new java.util.TreeSet<>();
		ServerPlayer red = fake(arena, 5, "B6", AuraType.BLOOD);
		for (int s = 0; s < 300; s++) {
			Waves.Run r = new Waves.Run(s);
			r.wave = 5;
			solo.addAll(WaveBlessings.roll(r, fire, 1));
			duo.addAll(WaveBlessings.roll(r, fire, 2));
			blood.addAll(WaveBlessings.roll(r, red, 2));
			m.addAll(WaveBlessings.roll(r, mage, 2));
		}
		Duel.TEST_PLAYERS.remove(red.getUUID());
		check("Guardian offered alone", solo.contains(Blessing.GUARDIAN), false);
		check("offered in a party (Fire / Mage / Blood, which has nothing to echo)", duo.size() + "/" + m.size() + "/" + blood.size() + " echo " + blood.contains(Blessing.ECHO), "11/11/10 echo false");
		AuraConfig.WAVES_BLESSINGS_OFF = "echo, vampire";
		java.util.Set<Blessing> less = new java.util.TreeSet<>();
		for (int s = 0; s < 300; s++) {
			Waves.Run r = new Waves.Run(s);
			r.wave = 5;
			less.addAll(WaveBlessings.roll(r, fire, 2));
		}
		check("switched off in the config", less.size(), 9);
		// the values: inside their limits, the same for everyone in a weekly run
		java.util.Random rnd = new java.util.Random(1);
		int lo = 999, hi = 0, ulo = 999, uhi = 0;
		for (int i = 0; i < 4000; i++) {
			int v = WaveWildMagic.roll(rnd, false), u = WaveWildMagic.roll(rnd, true);
			lo = Math.min(lo, v);
			hi = Math.max(hi, v);
			ulo = Math.min(ulo, u);
			uhi = Math.max(uhi, u);
		}
		check("Wild Magic values / Ultimates", lo + "-" + hi + " / " + ulo + "-" + uhi, "20-150 / 50-150");
	}

	// ---- a pick and a player who never picks ----

	private static void picks(MinecraftServer server, ServerLevel arena, ServerPlayer fire, ServerPlayer mage) {
		Waves.Run run = Match.devRun();
		run.wave = 5;
		WaveBlessings.State s = WaveBlessings.state(run);
		Waves.devClear(run);
		when(server, "offers open", 100, () -> s.held(fire).offer.size() == 3 && s.held(mage).offer.size() == 3, () -> {
			check("choosing a card that isn't there", WaveBlessings.choose(fire, 4), 0);
			Blessing want = s.held(fire).offer.get(1);
			check("choosing card 2", WaveBlessings.choose(fire, 2), 1);
			check("got it", s.held(fire).stacks(want), 1);
			check("choosing twice", WaveBlessings.choose(fire, 1), 0);
			check("the AFK one holds the break and the twist vote", WaveBlessings.state(run).held(mage).picking() && new WaveBlessings().holdsTwistVote(run), true);
			when(server, "a random pick for the AFK one", 60, () -> !s.held(mage).picking(), () -> {
				check("AFK: one random blessing", s.held(mage).stacks.size(), 1);
				// three owed at once (a checkpoint start): one offer runs out, the rest is chosen at once
				WaveBlessings.owePicks(run, mage, 3);
				WaveBlessings.owePicks(run, fire, 1);
				when(server, "owed picks done", 100, () -> !s.held(mage).picking() && !s.held(fire).picking(), () -> {
					int n = 0;
					for (int v : s.held(mage).stacks.values()) n += v;
					check("AFK with 3 owed picks: blessings", n, 4);
					when(server, "wave 6", 200, () -> run.wave == 6 && !Duel.holdsStill(fire), () -> effects(server, arena, run, fire, mage));
				});
			});
		});
	}

	// ---- what each one does ----

	private static void effects(MinecraftServer server, ServerLevel arena, Waves.Run run, ServerPlayer fire, ServerPlayer mage) {
		WaveBlessings.State s = WaveBlessings.state(run);
		for (ServerPlayer p : List.of(fire, mage)) {
			s.held(p).stacks.clear();
			WaveBlessings.restore(p);
			p.setHealth(p.getMaxHealth());
		}
		run.queue.clear();
		run.queueAura.clear();
		for (Mob m : new ArrayList<>(run.alive)) m.discard();
		run.alive.clear();
		run.queue.add(Waves.KINDS.get(0)); // the wave never counts as cleared meanwhile
		AuraConfig.WAVES_MAX_ALIVE = -AuraConfig.WAVES_MAX_ALIVE; // and that one never comes in
		fire.moveTo(0.5, Arena.RING_FLOOR + 1, Arena.RING_Z + 0.5);
		mage.moveTo(3.5, Arena.RING_FLOOR + 1, Arena.RING_Z + 0.5);
		Mob full = mobs(arena, run, fire, 1, 100).get(0), weak = mobs(arena, run, fire, 1, 100).get(0);
		weak.setHealth(20);
		near("no blessing: 10 damage", hit(arena, fire, full, 10), 10);
		WaveBlessings.give(run, fire, Blessing.GLASS_CANNON);
		near("Glass Cannon: 10 damage", hit(arena, fire, full, 10), 16);
		near("Glass Cannon: max health", fire.getMaxHealth(), 10);
		WaveBlessings.give(run, fire, Blessing.EXECUTIONERS_MARK);
		near("+ Executioner's Mark on a weak mob", hit(arena, fire, weak, 10), 20);
		near("+ Executioner's Mark on a healthy mob", hit(arena, fire, full, 10), 16);
		s.held(fire).momentum = 5;
		near("+ Momentum x5", hit(arena, fire, weak, 10), 22);
		double cap = AuraConfig.WAVES_BLESSING_DAMAGE_CAP, glass = AuraConfig.WAVES_BLESSING_GLASS_DAMAGE;
		AuraConfig.WAVES_BLESSING_GLASS_DAMAGE = 3;
		near("the cap: +150% at most", hit(arena, fire, weak, 10), 25);
		AuraConfig.WAVES_BLESSING_GLASS_DAMAGE = glass;
		check("cap setting", cap, 1.5);
		s.held(fire).momentum = 0;
		// taking damage
		WaveBlessings.give(run, fire, Blessing.LAST_STAND);
		var src = arena.damageSources().generic();
		fire.setHealth(9);
		near("Last Stand at 90%", WaveModules.damage(fire, src, 10), 10);
		fire.setHealth(2);
		near("Last Stand at 20%", WaveModules.damage(fire, src, 10), 7);
		WaveBlessings.give(run, mage, Blessing.GUARDIAN);
		near("+ a Guardian next to you", WaveModules.damage(fire, src, 10), 5.95);
		near("the Guardian themself", WaveModules.damage(mage, src, 10), 10);
		mage.moveTo(12.5, Arena.RING_FLOOR + 1, Arena.RING_Z + 0.5);
		near("a Guardian 12 blocks away", WaveModules.damage(fire, src, 10), 7);
		// cooldowns and prices
		int before = Waves.cooldown(fire, Ability.FIREBALL, 100);
		WaveBlessings.give(run, fire, Blessing.QUICK_HANDS);
		near("Quick Hands: cooldown of " + before, Waves.cooldown(fire, Ability.FIREBALL, 100), before * 0.85);
		WaveBlessings.give(run, fire, Blessing.QUICK_HANDS);
		near("Quick Hands x2", Waves.cooldown(fire, Ability.FIREBALL, 100), before * 0.7);
		near("a Mage's price without it", WaveBlessings.costFactor(mage, Ability.ARCANE_RAY), 1);
		WaveBlessings.give(run, mage, Blessing.QUICK_HANDS);
		near("a Mage's price with it (ray, staff bolt)", WaveBlessings.costFactor(mage, Ability.ARCANE_RAY) + WaveBlessings.costFactor(mage, Ability.ARCANE_BOLT), 1.7);
		// kills
		full.discard();
		weak.discard();
		fire.setHealth(1);
		WaveBlessings.give(run, fire, Blessing.VAMPIRE);
		WaveBlessings.give(run, fire, Blessing.MOMENTUM);
		float lifesteal = AuraConfig.LIFESTEAL_FRACTION;
		AuraConfig.LIFESTEAL_FRACTION = 0; // Fire's own passive heals from these hits too
		for (Mob m : mobs(arena, run, fire, 5, 20)) abilityKill(arena, fire, m);
		AuraConfig.LIFESTEAL_FRACTION = lifesteal;
		near("Vampire: 5 ability kills at once heal 3 hearts", fire.getHealth(), 7);
		check("Momentum after 5 kills", s.held(fire).momentum, 5);
		check("Momentum speed on", fire.getAttribute(Attributes.MOVEMENT_SPEED).getModifiers().stream().anyMatch(x -> x.id().getPath().equals("wave_blessing_momentum")), true);
		WaveBlessings.give(run, fire, Blessing.CHAIN_REACTION);
		List<Mob> row = mobs(arena, run, fire, 4, 60);
		row.get(1).setHealth(3); // the blast kills this one: no second blast
		float[] had = {row.get(2).getHealth(), row.get(3).getHealth()};
		AuraFx.later(server, 5, () -> abilityKill(arena, fire, row.get(0)));
		AuraFx.later(server, 17, () -> {
			near("Chain Reaction: damage next to it, once", had[0] - row.get(2).getHealth(), 4);
			check("Chain Reaction: killed one, set off no other", row.get(1).isAlive() + " " + Math.round(had[1] - row.get(3).getHealth()), "false 4");
			for (Mob m : row) m.discard();
			second(server, arena, run, fire, mage);
		});
	}

	private static void second(MinecraftServer server, ServerLevel arena, Waves.Run run, ServerPlayer fire, ServerPlayer mage) {
		var src = arena.damageSources().generic();
		WaveBlessings.State s = WaveBlessings.state(run);
		WaveBlessings.give(run, mage, Blessing.SECOND_WIND);
		check("Second Wind: killing blow caught, still in", Arena.catchLethal(mage, src, 500f) + " " + mage.gameMode.getGameModeForPlayer().getName(), "true adventure");
		near("Second Wind: health", mage.getHealth(), mage.getMaxHealth() * 0.3);
		check("a retry gives it back", retryKeeps(arena, run, mage), false);
		check("the next killing blow", Arena.catchLethal(mage, src, 500f) + " " + mage.gameMode.getGameModeForPlayer().getName(), "true spectator");
		// Echo: four Heat Waves, the fourth comes twice, the second time at half damage
		s.held(fire).stacks.clear();
		WaveBlessings.restore(fire);
		fire.setHealth(fire.getMaxHealth());
		WaveBlessings.give(run, fire, Blessing.ECHO);
		AuraState.get(server).getOrCreate(fire.getUUID()).aura = AuraType.WATER; // Shockwave: one clean hit, no burning after it
		Mob m = mobs(arena, run, fire, 1, 1000).get(0);
		m.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
		AuraFx.later(server, 5, () -> {
			long now = server.getTickCount();
			float[] cast = new float[4];
			for (int i = 0; i < 4; i++) {
				m.invulnerableTime = 0;
				float h = m.getHealth();
				AuraAbilities.clearCooldowns(fire);
				AuraAbilities.tryActivate(fire, Ability.SHOCKWAVE, now);
				cast[i] = h - m.getHealth();
			}
			check("Echo: casts counted after the 4th", s.held(fire).taps, 0);
			int left = AuraAbilities.cooldownTicksLeft(fire, Ability.SHOCKWAVE, now);
			float h = m.getHealth();
			AuraFx.later(server, AuraConfig.WAVES_BLESSING_ECHO_DELAY_TICKS + 3, () -> {
				near("Echo: half of the cast's " + cast[3], h - m.getHealth(), cast[3] * 0.5);
				check("Echo: not counted itself", s.held(fire).taps, 0);
				check("Echo: the cooldown runs on from the real cast", AuraAbilities.cooldownTicksLeft(fire, Ability.SHOCKWAVE, server.getTickCount()) <= left - 10, true);
				AuraState.get(server).getOrCreate(fire.getUUID()).aura = AuraType.FIRE;
				m.discard();
				AuraConfig.WAVES_MAX_ALIVE = Math.abs(AuraConfig.WAVES_MAX_ALIVE);
				run.queue.clear();
				wild(server, arena, run, fire, mage);
			});
		});
	}

	private static boolean retryKeeps(ServerLevel arena, Waves.Run run, ServerPlayer p) {
		new WaveBlessings().onWaveReset(arena, run);
		return !WaveBlessings.state(run).held(p).windUsed || !WaveBlessings.state(run).held(p).has(Blessing.SECOND_WIND);
	}

	// ---- Wild Magic ----

	private static void wild(MinecraftServer server, ServerLevel arena, Waves.Run run, ServerPlayer fire, ServerPlayer mage) {
		WaveBlessings.State s = WaveBlessings.state(run);
		AuraConfig.WAVES_BLESSINGS_ENABLED = false; // only the two given here
		s.held(fire).stacks.clear();
		s.held(mage).stacks.clear();
		Waves.devClear(run);
		when(server, "the break", 60, () -> Duel.holdsStill(fire), () -> {
			WaveBlessings.give(run, fire, Blessing.WILD_MAGIC);
			WaveBlessings.give(run, mage, Blessing.WILD_MAGIC);
			var w = s.held(fire).wild;
			when(server, "spinning", 40, () -> w.phase == WaveWildMagic.Phase.SPINNING && s.held(mage).wild.phase == WaveWildMagic.Phase.SPINNING, () -> {
				check("values for", w.values.keySet(), WaveWildMagic.abilities(fire).stream().sorted().toList());
				check("with the Ultimate", w.values.keySet().stream().anyMatch(a -> Ultimates.auraOf(a) != null), true);
				Ability a = Ability.FIREBALL;
				double base = 100 * AuraConfig.WAVES_COOLDOWN_MULTIPLIER;
				near("a cooldown of " + base + " at " + w.values.get(a) + "%", Waves.cooldown(fire, a, 100), Math.max(1, Math.round(base * w.values.get(a) / 100.0)));
				var mw = s.held(mage).wild;
				near("a Mage's price at " + mw.values.get(Ability.ARCANE_RAY) + "%", WaveBlessings.costFactor(mage, Ability.ARCANE_RAY), mw.values.get(Ability.ARCANE_RAY) / 100.0);
				Ability ult = Ultimates.of(AuraType.MAGE);
				near("a Mage's Ultimate: price as always", WaveBlessings.costFactor(mage, ult), 1);
				AuraCurrency.set(fire, 250);
				int set = w.set;
				check("free reroll / the same button again", WaveWildMagic.answerReroll(fire, set) + " " + WaveWildMagic.answerReroll(fire, set), "1 0");
				check("second free one", WaveWildMagic.answerReroll(fire, w.set), 1);
				check("Aura after the free ones, free left", AuraCurrency.get(fire) + " " + w.free, "250 0");
				set = w.set;
				WaveWildMagic.answerReroll(fire, set);
				WaveWildMagic.answerReroll(fire, set);
				WaveWildMagic.answerReroll(fire, set);
				check("a paid reroll clicked three times", AuraCurrency.get(fire), 150);
				WaveWildMagic.answerReroll(fire, w.set);
				check("the next one costs the same", AuraCurrency.get(fire), 50);
				java.util.Map<Ability, Integer> keep = java.util.Map.copyOf(w.values);
				check("too little Aura: refused, nothing taken, values kept", WaveWildMagic.answerReroll(fire, w.set) + " " + AuraCurrency.get(fire) + " " + keep.equals(w.values), "0 50 true");
				AuraCurrency.set(fire, 500);
				run.weekly = true;
				check("a weekly run: no paid rerolls", WaveWildMagic.answerReroll(fire, w.set) + " " + AuraCurrency.get(fire), "0 500");
				// the same set number gives everyone the same values there
				w.free = 1;
				WaveWildMagic.answerReroll(fire, w.set);
				var one = java.util.Map.copyOf(w.values);
				w.free = 1;
				w.set--;
				WaveWildMagic.answerReroll(fire, w.set);
				check("a weekly run: the same values again", one.equals(w.values), true);
				run.weekly = false;
				check("the run waits for them", new WaveBlessings().holdsBreak(run, List.of(fire, mage)), true);
				// the Fire player switches aura: the new abilities get a spin of their own, the old values stay
				WaveWildMagic.answerReady(fire);
				check("ready", w.phase, "IDLE");
				AuraState.get(server).getOrCreate(fire.getUUID()).aura = AuraType.EARTH;
				AuraState.get(server).getOrCreate(fire.getUUID()).awakened.add(AuraType.EARTH);
				int had = w.values.size(), sets = w.set, free = w.free;
				when(server, "a spin for the new aura", 40, () -> w.phase == WaveWildMagic.Phase.SPINNING, () -> {
					check("new aura: sets +1, old values kept, no reroll used", (w.set - sets) + " " + w.values.get(a).equals(one.get(a)) + " " + (w.free - free) + " " + (w.values.size() > had), "1 true 0 true");
					AuraState.get(server).getOrCreate(fire.getUUID()).aura = AuraType.FIRE;
					// nobody answers from here on
					int spin = WaveWildMagic.length(5, true);
					when(server, "the next wave with two AFK players", spin + 40 + 200, () -> run.wave == 7, () -> end(server, arena, run, fire, mage));
				});
			});
		});
	}

	// ---- nothing stays behind ----

	private static void end(MinecraftServer server, ServerLevel arena, Waves.Run run, ServerPlayer fire, ServerPlayer mage) {
		WaveBlessings.State s = WaveBlessings.state(run);
		AuraConfig.WAVES_BLESSINGS_ENABLED = true;
		check("values stay in the next wave", s.held(fire).wild.owned && !s.held(fire).wild.values.isEmpty(), true);
		for (ServerPlayer p : List.of(fire, mage)) {
			WaveBlessings.give(run, p, Blessing.GLASS_CANNON);
			WaveBlessings.give(run, p, Blessing.MOMENTUM);
			WaveBlessings.give(run, p, Blessing.QUICK_HANDS);
			for (Mob m : mobs(arena, run, p, 2, 10)) abilityKill(arena, p, m);
		}
		check("both at half health, with speed", left(fire) + " " + left(mage), "10.0/1 10.0/1");
		Match.leave(mage);
		check("left the run: health, modifiers, price", left(mage) + " " + WaveBlessings.costFactor(mage, Ability.ARCANE_RAY), "20.0/0 1.0");
		check("the one who stays keeps theirs", left(fire), "10.0/1");
		Match.stop(server);
		check("the run stopped: health, modifiers, cooldown, blessings", left(fire) + " " + Waves.cooldown(fire, Ability.FIREBALL, 100) + " " + s.players.size(), "20.0/0 100 0");
		// a crash leaves no modifier either (transient), and login takes off whatever there is
		s.held(fire).stacks.put(Blessing.GLASS_CANNON, 1);
		WaveBlessings.give(run, fire, Blessing.GLASS_CANNON);
		net.minecraft.nbt.CompoundTag saved = fire.saveWithoutId(new net.minecraft.nbt.CompoundTag());
		check("saved with the player", saved.toString().contains("wave_blessing"), false);
		WaveBlessings.restore(fire);
		check("after a login", left(fire), "20.0/0");
		finish(server);
	}

	private static String left(ServerPlayer p) {
		long n = p.getAttribute(Attributes.MOVEMENT_SPEED).getModifiers().stream().filter(x -> x.id().getPath().startsWith("wave_blessing")).count();
		return p.getMaxHealth() + "/" + n;
	}
}
