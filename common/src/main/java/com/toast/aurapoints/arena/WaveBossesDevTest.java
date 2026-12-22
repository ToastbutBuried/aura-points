package com.toast.aurapoints.arena;

import com.mojang.brigadier.CommandDispatcher;
import com.toast.aurapoints.AuraPoints;
import com.toast.aurapoints.ability.AuraFx;
import com.toast.aurapoints.config.AuraConfig;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.entity.projectile.EvokerFangs;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * DEV ONLY: /auradev wavebosses - every boss in a real run with two fake players: each attack against someone who stays
 * and someone who leaves the mark, phases at their health, the pair's limits, pause, retry, stop.
 */
public final class WaveBossesDevTest {

	private WaveBossesDevTest() {
	}

	private record Step(String name, BooleanSupplier until, Runnable then) {
	}

	private static final List<Step> STEPS = new ArrayList<>();
	private static int bad, checks;
	private static ServerPlayer a, b;
	private static ServerLevel arena;
	/** Runs every tick of the test. */
	private static Runnable each = () -> {
	};
	private static float hurtA, hurtB;

	private static void check(String what, Object got, Object want) {
		checks++;
		boolean ok = String.valueOf(got).equals(String.valueOf(want));
		if (!ok) bad++;
		AuraPoints.LOGGER.info("[arenatest] {}{}: {}{}", ok ? "" : "BAD ", what, got, ok ? "" : " (must be " + want + ")");
	}

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("auradev").requires(s -> s.hasPermission(4)).then(Commands.literal("wavebosses").executes(ctx -> {
			run(ctx.getSource().getServer(), RingLayout.PILLARS);
			return 1;
		}).then(Commands.literal("terraces").executes(ctx -> {
			run(ctx.getSource().getServer(), RingLayout.TERRACES);
			return 1;
		})).then(Commands.literal("clockwork").executes(ctx -> {
			run(ctx.getSource().getServer(), RingLayout.CLOCKWORK);
			return 1;
		})).then(Commands.literal("overgrowth").executes(ctx -> {
			run(ctx.getSource().getServer(), RingLayout.OVERGROWTH);
			return 1;
		})).then(Commands.literal("low_tide").executes(ctx -> {
			run(ctx.getSource().getServer(), RingLayout.LOW_TIDE);
			return 1;
		})).then(Commands.literal("frozen_lake").executes(ctx -> {
			run(ctx.getSource().getServer(), RingLayout.FROZEN_LAKE);
			return 1;
		}))));
	}

	/** The loaders' fake players can't be hurt: this one takes everything and keeps count. */
	private static final class Target extends ServerPlayer {
		Target(ServerPlayer fake) {
			super(fake.getServer(), arena, fake.getGameProfile(), net.minecraft.server.level.ClientInformation.createDefault());
			connection = fake.connection;
		}

		@Override
		public boolean hurt(net.minecraft.world.damagesource.DamageSource source, float amount) {
			float took = WaveModules.damage(this, source, amount);
			AuraPoints.LOGGER.info("[arenatest] hit {} for {} by {} ({})", getGameProfile().getName(), took, source.getDirectEntity() == null ? source.getMsgId() : source.getDirectEntity().getType().toShortString(), state());
			if (getGameProfile().getName().equals("C1")) {
				hurtA += took;
				hitsA++;
			} else hurtB += took;
			return true;
		}
	}

	private static ServerPlayer target(int n) {
		ServerPlayer fake = WaveMobsDevTest.fake(arena, n), p = new Target(fake);
		p.moveTo(fake.position());
		Duel.TEST_PLAYERS.put(p.getUUID(), p);
		return p;
	}

	private static int hitsA;

	private static final java.util.Set<String> BITTEN = new java.util.HashSet<>();

	/** Fangs look for their victims in the level, where these players aren't: the same bite, done here (once per fang). */
	private static void fangs() {
		for (ServerPlayer p : List.of(a, b)) {
			for (EvokerFangs f : arena.getEntitiesOfClass(EvokerFangs.class, p.getBoundingBox().inflate(0.2, 0.3, 0.2), f -> f.tickCount >= 8)) {
				if (BITTEN.add(f.getId() + p.getGameProfile().getName())) p.hurt(arena.damageSources().indirectMagic(f, f.getOwner()), 6f);
			}
		}
	}

	private static void step(String name, BooleanSupplier until, Runnable then) {
		STEPS.add(new Step(name, until, then));
	}

	private static void next(MinecraftServer server, Runnable done, int waited) {
		if (STEPS.isEmpty()) {
			done.run();
			return;
		}
		fangs();
		Step s = STEPS.get(0);
		try {
			each.run();
			if (s.until.getAsBoolean()) {
				STEPS.remove(0);
				s.then.run();
				waited = 0;
			} else if (++waited > 900) {
				check("waited 45s for: " + s.name, state(), "there");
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

	private static String state() {
		WaveBosses.Fight f = f();
		return Match.debugState() + (f == null ? "" : " rav=" + (f.rav == null ? "-" : f.rav.mode) + " evo=" + (f.evo == null ? "-" : f.evo.mode) + " reaper=" + (f.reaper == null ? "-" : f.reaper.mode) + " combo=" + f.combo + "/" + f.comboTicks);
	}

	private static WaveBosses.Fight f() {
		return WaveBosses.fight(Match.devRun());
	}

	private static Vec3 ring(double x, double z) {
		return new Vec3(0.5 + x, Arena.RING_FLOOR + 1, Arena.RING_Z + 0.5 + z);
	}

	private static void put(ServerPlayer p, Vec3 at) {
		WaveBosses.Fight f = f();
		Vec3 g = f == null ? at : f.bosses.get(0).ground(at);
		p.moveTo(g.x, g.y, g.z);
		p.setDeltaMovement(Vec3.ZERO);
		p.setOnGround(true);
	}

	private static void zero() {
		hurtA = hurtB = 0;
		hitsA = 0;
	}

	private static String left() {
		AABB box = new AABB(-30, Arena.RING_FLOOR - 2, Arena.RING_Z - 30, 31, Arena.RING_FLOOR + 22, Arena.RING_Z + 31);
		StringBuilder out = new StringBuilder();
		for (Mob m : arena.getEntitiesOfClass(Mob.class, box, m -> !m.getTags().contains("aurapoints_arena"))) out.append(m.getType().toShortString()).append(m.isAlive() ? "" : "(dying)").append(m.getTags()).append(m.position());
		return out.toString();
	}

	private static <T> int count(Class<T> type) {
		AABB box = new AABB(-30, Arena.RING_FLOOR - 2, Arena.RING_Z - 30, 31, Arena.RING_FLOOR + 22, Arena.RING_Z + 31);
		int n = 0;
		for (var e : arena.getEntities((net.minecraft.world.entity.Entity) null, box, type::isInstance)) if (!e.isRemoved()) n++;
		return n;
	}

	/** The boss of this wave, alone in the ring, past its entrance. */
	private static void boss(int wave, Runnable atEntrance, Runnable then) {
		step("before wave " + wave, () -> Match.debugState().contains(" FIGHT "), () -> {
			each = () -> {
			};
			Match.devRun().wave = wave - 1;
			Waves.devClear(Match.devRun());
		});
		step("wave " + wave, () -> Match.debugState().contains(" FIGHT ") && Match.devRun().wave == wave && f() != null && Match.devRun().boss != null, () -> {
			Match.devRun().queue.clear();
			Match.devRun().queueAura.clear();
			put(a, ring(0, 0));
			put(b, ring(3, 3));
			zero();
			atEntrance.run();
		});
		step("wave " + wave + " only the boss left", () -> {
			for (Mob m : List.copyOf(Match.devRun().alive)) m.discard();
			Match.devRun().queue.clear();
			Match.devRun().queueAura.clear();
			return f().bosses.stream().noneMatch(WaveBoss::untouchable) && f().clock > 30;
		}, then);
	}

	private static float strikeBoss(WaveBoss w, ServerPlayer by, float amount) {
		w.invulnerableTime = 0;
		float before = w.getHealth();
		w.hurt(arena.damageSources().playerAttack(by), amount);
		return before - w.getHealth();
	}

	private static void run(MinecraftServer server, RingLayout layout) {
		arena = Arena.level(server);
		Match.stop(server);
		STEPS.clear();
		bad = checks = 0;
		a = target(1);
		b = target(2);
		int countdown = AuraConfig.DUEL_COUNTDOWN_SECONDS, brk = AuraConfig.WAVES_BREAK_SECONDS, bossBrk = AuraConfig.WAVES_BOSS_BREAK_SECONDS;
		int auraPick = AuraConfig.WAVES_AURA_PICK_SECONDS;
		AuraConfig.WAVES_AURA_PICK_SECONDS = 0;
		boolean blessings = AuraConfig.WAVES_BLESSINGS_ENABLED, specials = AuraConfig.WAVES_SPECIAL_ENABLED, events = AuraConfig.WAVES_EVENTS_ENABLED;
		AuraConfig.DUEL_COUNTDOWN_SECONDS = AuraConfig.WAVES_BREAK_SECONDS = AuraConfig.WAVES_BOSS_BREAK_SECONDS = 1;
		AuraConfig.WAVES_BLESSINGS_ENABLED = AuraConfig.WAVES_SPECIAL_ENABLED = AuraConfig.WAVES_EVENTS_ENABLED = false;
		WaveMobsDevTest.hold(arena, true);
		RingLayout.forced = layout;
		server.tickRateManager().setTickRate(60); // everything here counts ticks
		Match.create(a, Match.Mode.WAVES);
		Match.join(b);
		check("start", Match.start(a), 1);
		check("who comes", WaveBosses.who(5) + " " + WaveBosses.who(10) + " " + WaveBosses.who(15) + " " + WaveBosses.who(20) + " " + WaveBosses.who(25) + " " + WaveBosses.who(7), "RAVAGER EVOKER DUO REAPER RAVAGER null");
		for (String m : List.of("wave_ravager", "wave_evoker", "wave_reaper")) for (var c : BossClips.of(m)) {
			if (c.name().equals("entrance")) check(m + ": entrance of at most 3 s", c.ticks() <= 60, true);
			for (int s : c.strikes()) if (s > c.ticks()) check(m + "/" + c.name() + ": strike inside the clip", s, c.ticks());
		}
		ravager();
		evoker();
		duo();
		reaper();
		ends(server);
		next(server, () -> {
			Match.stop(server);
			RingLayout.forced = null;
			server.tickRateManager().setTickRate(20);
			AuraConfig.DUEL_COUNTDOWN_SECONDS = countdown;
			AuraConfig.WAVES_BREAK_SECONDS = brk;
			AuraConfig.WAVES_BOSS_BREAK_SECONDS = bossBrk;
			AuraConfig.WAVES_BLESSINGS_ENABLED = blessings;
			AuraConfig.WAVES_AURA_PICK_SECONDS = auraPick;
			AuraConfig.WAVES_SPECIAL_ENABLED = specials;
			AuraConfig.WAVES_EVENTS_ENABLED = events;
			each = () -> {
			};
			WaveMobsDevTest.hold(arena, false);
			Duel.TEST_PLAYERS.clear();
			AuraPoints.LOGGER.info("[arenatest] wavebosses on {}: {} checks, {} wrong", layout, checks, bad);
			AuraPoints.LOGGER.info("WAVETEST DONE");
		}, 0);
	}

	/** {@code d}, or the nearest direction to it the charge can come from without a wall in between (Clockwork's ring wall stops it). */
	private static Vec3 clearLine(Vec3 e, Vec3 d) {
		for (int turn : new int[]{0, 30, -30, 60, -60, 90, -90, 120, -120, 150, -150, 180}) {
			Vec3 way = d.yRot((float) Math.toRadians(turn));
			boolean clear = true;
			for (double k = -2.5; k <= 10; k += 0.5) {
				Vec3 at = e.add(way.scale(k));
				if (f().rav.pillar(at) || Math.hypot(at.x - 0.5, at.z - Arena.RING_Z - 0.5) > Arena.RING_R - 2) clear = false;
			}
			if (clear) return way;
		}
		return d;
	}

	private static void ravager() {
		boss(5, () -> {
			RavagerBoss r = f().rav;
			check("Ravager: nothing hurts it in its entrance", strikeBoss(r, a, 20), 0.0f);
			check("its health", Math.round(r.getMaxHealth()), Math.round(Waves.bossHealth(5, 2)));
			check("its bar", Match.devRun().bar != null, true);
		}, () -> {
			RavagerBoss r = f().rav;
			r.blink(ring(0, -9));
			put(a, ring(0, 2));
			put(b, ring(14, -14));
			zero();
			r.aim(a, 0, false);
		});
		step("the lane is chosen", () -> f().rav.settled(), () -> {
			RavagerBoss r = f().rav;
			check("it runs at the one it marked", Math.round(r.dir.z * 100), 100L);
			int t = r.t;
			Match.pause(a, true);
			AuraFx.later(arena.getServer(), 15, () -> {
				check("paused: mode, clip and place stay", r.mode + " " + (r.t - t <= 1) + " " + r.pace(), "PAW true 0.0");
				Match.pause(a, true);
			});
		});
		step("it has run into the wall", () -> f().rav.mode == RavagerBoss.Mode.STUNNED, () -> {
			RavagerBoss r = f().rav;
			check("who stood in the lane is hit once, the other not", (hurtA > 5) + " " + hitsA + " " + hurtB, "true 1 0.0");
			check("charges and crashes", r.charges + " " + r.crashes, "1 1");
			check("it stopped inside the ring", WaveBoss.fromMiddle(r.position()) < Arena.RING_R, true);
			float open = strikeBoss(r, a, 10);
			r.mode = RavagerBoss.Mode.RECOVER;
			float shut = strikeBoss(r, a, 10);
			check("stunned it takes half as much again", Math.round(open / shut * 100), 150);
			r.mode = RavagerBoss.Mode.STUNNED;
		});
		step("up again", () -> f().rav.mode == RavagerBoss.Mode.IDLE, () -> {
			RavagerBoss r = f().rav;
			r.blink(ring(0, -9));
			put(a, ring(0, 2));
			zero();
			r.aim(a, 0, false);
		});
		step("the lane is chosen again", () -> f().rav.settled(), () -> put(a, ring(5, 2)));
		step("ran past", () -> f().rav.mode == RavagerBoss.Mode.CRASH, () -> check("who steps aside in time isn't hit", hurtA, 0.0f));
		step("up again", () -> f().rav.mode == RavagerBoss.Mode.IDLE, () -> {
			RavagerBoss r = f().rav;
			r.blink(ring(0, 0));
			put(a, ring(0, 3));
			put(b, ring(0, 8));
			zero();
			r.go(RavagerBoss.Mode.STOMP, "stomp");
		});
		step("just before it stomps", () -> f().rav.t == 19, () -> check("nobody is hit before the strike", hurtA, 0.0f));
		step("stomped", () -> f().rav.t >= 22, () -> check("hit inside the circle, not outside", (hurtA > 3) + " " + hurtB, "true 0.0"));
		step("up again", () -> f().rav.mode == RavagerBoss.Mode.IDLE, () -> {
			RavagerBoss r = f().rav;
			r.setHealth(r.getMaxHealth() * 0.45f);
			put(a, ring(4, 16));
			put(b, ring(12, 0));
		});
		step("angry", () -> f().rav.angry, () -> {
		});
		step("calm enough", () -> f().rav.mode == RavagerBoss.Mode.IDLE, () -> {
			RavagerBoss r = f().rav;
			r.blink(ring(0, -10));
			r.charges = r.crashes = 0;
			r.aim(a, 1, false);
		});
		step("two charges", () -> f().rav.crashes == 1, () -> check("below half: the first brakes, the second crashes", f().rav.charges, 2));
		step("dies", () -> true, () -> {
			RavagerBoss r = f().rav;
			r.kill();
			check("dead, and still there for its clip", r.isAlive() + " " + r.isRemoved() + " " + r.plays("death"), "false false true");
		});
		step("cleared", () -> Match.debugState().contains(" BREAK "), () -> check("no boss bar, no fight", (Match.devRun().bar == null) + " " + f(), "true null"));
	}

	private static void evoker() {
		boss(10, () -> check("Evoker: no pair", f().pair(), false), () -> {
			EvokerBoss e = f().evo;
			check("the Ravager has gone up in smoke", count(RavagerBoss.class), 0);
			e.blink(ring(0, -8));
			put(a, ring(0, 0));
			put(b, ring(12, 6));
			zero();
			e.cast(EvokerBoss.Shape.ROW, a);
		});
		step("just before the fangs", () -> f().evo.mode == EvokerBoss.Mode.CAST && f().evo.t == 18, () -> check("nobody bitten yet, fangs placed", hurtA + " " + (count(EvokerFangs.class) > 8) + " of " + f().evo.planned(), "0.0 true of " + f().evo.planned()));
		step("the row is through", () -> f().evo.mode == EvokerBoss.Mode.IDLE, () -> {
			check("bitten on the row, not beside it", (hurtA > 2) + " " + hurtB, "true 0.0");
			check("a fang does what the config says, scaled", Math.round(hurtA / hitsA * 100), Math.round(f().evo.dealt(AuraConfig.WAVES_EVOKER_FANG_DAMAGE) * 100));
			EvokerBoss e = f().evo;
			e.blink(ring(0, -8));
			put(a, ring(0, 0));
			zero();
			e.cast(EvokerBoss.Shape.ROW, a);
		});
		step("the marks are set", () -> f().evo.t == 9, () -> put(a, ring(3, 0)));
		step("the row is through again", () -> f().evo.mode == EvokerBoss.Mode.IDLE, () -> {
			check("who steps aside isn't bitten", hurtA, 0.0f);
			EvokerBoss e = f().evo;
			e.go(EvokerBoss.Mode.SUMMON, "summon");
		});
		step("vexes", () -> count(Vex.class) >= 2, () -> {
			for (Mob m : List.copyOf(Match.devRun().extras)) if (m instanceof Vex) m.discard();
			EvokerBoss e = f().evo;
			e.setHealth(e.getMaxHealth() * 0.69f);
		});
		step("split", () -> f().evo.copies.size() == 3, () -> {
			EvokerBoss e = f().evo;
			check("no damage while it splits", strikeBoss(e, a, 20), 0.0f);
			check("four of them, the copies don't count for the wave", count(EvokerBoss.class) + " " + Match.devRun().counted.size(), "4 0");
			put(a, ring(0, 0));
			put(b, ring(1, 0));
			zero();
		});
		step("the real one casts", () -> f().evo.mode == EvokerBoss.Mode.CAST && f().evo.t == 10, () -> check("the copies wait", f().evo.copies.stream().noneMatch(c -> c.mode == EvokerBoss.Mode.CAST), true));
		step("a copy casts", () -> f().evo.copies.stream().anyMatch(c -> c.mode == EvokerBoss.Mode.CAST && c.t == 19), () -> {
			EvokerBoss c = f().evo.copies.get(0);
			check("with the other hand", c.plays("cast_fake") || f().evo.copies.get(1).plays("cast_fake"), true);
			int v = count(Vex.class);
			float real = f().evo.getHealth();
			c.invulnerableTime = 0;
			c.hurt(arena.damageSources().playerAttack(a), 5);
			check("hit: it turns into a vex, the real one keeps its health", count(Vex.class) - v + " " + c.mode + " " + (f().evo.getHealth() == real), "1 DISSOLVE true");
		});
		step("one left less", () -> f().evo.copies.size() == 2, () -> strikeBoss(f().evo, a, f().evo.getMaxHealth() * 0.12f));
		step("the real one was hit: the copies go", () -> f().evo.copies.isEmpty() && count(EvokerBoss.class) == 1, () -> {
			check("one split so far", f().evo.splits, 1);
			f().evo.setHealth(f().evo.getMaxHealth() * 0.3f);
		});
		step("splits again", () -> f().evo.copies.size() == 3, () -> f().evo.kill());
		step("cleared with copies out", () -> Match.debugState().contains(" BREAK "), () -> {
		});
	}

	private static void duo() {
		boss(15, () -> {
			check("Pair: both, 60% each, both count", Math.round(f().rav.getMaxHealth() / Waves.bossHealth(15, 2) * 100) + " " + Math.round(f().evo.getMaxHealth() / Waves.bossHealth(15, 2) * 100) + " " + (f().secondBar != null), "60 60 true");
		}, () -> {
			put(a, ring(0, 6));
			put(b, ring(6, -2));
			f().comboWait = 100000; // the plain attacks first
		});
		step("twenty seconds of plain attacks", () -> f().clock > 460, () -> {
			check("at least 1.5 s between two marks (" + f().closest + " ticks)", f().closest >= WaveBosses.GAP, true);
			f().comboWait = 0;
			f().nextCombo = 0;
		});
		step("Fang Lane", () -> f().laneCast && f().evo.mode == EvokerBoss.Mode.CAST, () -> {
			put(a, f().rav.position().add(f().rav.dir.scale(6)));
			zero();
		});
		step("the lane closes", () -> f().rav.mode == RavagerBoss.Mode.CHARGE, () -> check("fangs on both sides as it runs", count(EvokerFangs.class) > 10, true));
		step("lane over", () -> f().combo == null, () -> {
			check("hit in the lane", hurtA > 5, true);
			f().comboWait = 0;
			f().nextCombo = 1;
		});
		step("Ward", () -> f().ward, () -> {
			RavagerBoss r = f().rav;
			float shielded = strikeBoss(r, a, 10);
			f().ward = false;
			float plain = strikeBoss(r, a, 10);
			f().ward = true;
			check("the shield takes 85%", Math.round(shielded / plain * 100), r.open() ? -1 : 15);
		});
		step("it can charge", () -> f().ward && (f().rav.mode == RavagerBoss.Mode.IDLE || f().rav.mode == RavagerBoss.Mode.PAW), () -> {
			// the Evoker stands between the two
			Vec3 e = f().evo.position(), mid = ring(0, 0), d = clearLine(e, mid.subtract(e).multiply(1, 0, 1).normalize());
			f().rav.blink(WaveMobs.onFloor(e.add(d.scale(9))));
			put(a, WaveMobs.onFloor(e.subtract(d.scale(1.5))));
			put(b, a.position());
			f().lastMark = -1000;
			f().rav.aim(a, 0, false);
		});
		step("the shield breaks", () -> f().wardsBroken == 1, () -> {
			check("both are stunned", f().rav.open() + " " + f().evo.mode + " " + f().ward, "true STUNNED false");
			f().comboWait = 0;
			f().nextCombo = 2;
			put(a, ring(0, 8));
			put(b, ring(-6, 4));
		});
		step("Vex Rider: in the saddle", () -> f().evo.isPassenger(), () -> check("it sits on the Ravager", f().evo.getVehicle() == f().rav, true));
		step("it jumps off by itself", () -> f().combo == null, () -> {
			check("after three charges at most, unless it was thrown", f().rideCharges == 3 && f().throwsOff == 0 || f().rideCharges <= 3 && f().throwsOff == 1, true);
			check("nobody rides any more", f().evo.isPassenger(), false);
			AuraPoints.LOGGER.info("[arenatest] charges {}, thrown {}", f().rideCharges, f().throwsOff);
			f().comboWait = 0;
			f().nextCombo = 2;
		});
		step("in the saddle again", () -> f().evo.isPassenger() && f().rav.mode == RavagerBoss.Mode.CHARGE, () -> {
			int n = f().throwsOff;
			f().rav.crash();
			check("a pillar: both stunned", f().throwsOff - n + " " + f().evo.mode + " " + f().evo.isPassenger() + " " + f().rav.open(), "1 THROWN false true");
		});
		step("over", () -> f().combo == null, () -> {
			f().comboWait = 0;
			f().nextCombo = 3;
		});
		step("Roar and Snare", () -> f().combo == WaveBosses.Combo.SNARE && f().comboTicks == 2, () -> {
			Vec3 c = f().snare;
			Vec3 d = ring(0, 0).subtract(c).multiply(1, 0, 1);
			d = d.lengthSqr() < 1 ? new Vec3(0, 0, 1) : d.normalize();
			put(a, c.add(d.scale(3)));
			put(b, c.add(d.scale(6)));
			Vec3 dir = d;
			each = () -> {
				if (f() == null || f().combo != WaveBosses.Combo.SNARE || f().snare == null || a.getDeltaMovement().horizontalDistance() < 0.05) return;
				// the floor brakes a shove to 0.546 of it every tick
				double far = a.position().add(a.getDeltaMovement().scale(1 / (1 - 0.546))).subtract(f().snare).horizontalDistance(), farB = b.position().add(b.getDeltaMovement().scale(1 / (1 - 0.546))).subtract(f().snare).horizontalDistance();
				check("the roar (tick " + f().comboTicks + ") carries them outward but ends 1.5 blocks short of the fangs (" + Math.round(far * 10) / 10.0 + ", " + Math.round(farB * 10) / 10.0 + ")", (far > 4 && farB > 4) + " " + (far <= WaveBosses.Fight.SNARE_R - 1.5) + " " + (farB <= WaveBosses.Fight.SNARE_R - 1.5), "true true true");
				a.setDeltaMovement(Vec3.ZERO);
				b.setDeltaMovement(Vec3.ZERO);
				roared = f().comboTicks;
				zero();
			};
		});
		step("the snare snaps", () -> f().combo == WaveBosses.Combo.SNARE && f().comboTicks > 72 && count(EvokerFangs.class) > 10, () -> check("1.5 s to walk away", 78 - roared >= 28, true));
		step("snare over", () -> f().combo == null, () -> {
			each = () -> {
			};
			check("nobody inside was bitten", hurtA + " " + hurtB, "0.0 0.0");
			check("marks still at least 1.5 s apart (" + f().closest + ")", f().closest >= WaveBosses.GAP, true);
			f().rav.kill();
		});
		step("the Evoker is alone", () -> f().evo.raged, () -> check("the wave goes on, its bar too", Match.debugState().contains(" FIGHT ") + " " + (f().secondBar != null), "true true"));
		step("alone it splits", () -> f().evo.copies.size() == 3, () -> f().evo.kill());
		step("both dead: cleared", () -> Match.debugState().contains(" BREAK "), () -> {
		});
		boss(15, () -> {
		}, () -> f().evo.kill());
		step("the Ravager is alone", () -> f().rav.angry, () -> {
			put(a, ring(0, 10));
			put(b, ring(1, 10));
		});
		step("three in a row", () -> f().rav.more == 2, () -> f().rav.charges = 0);
		step("it crashes in the end", () -> f().rav.mode == RavagerBoss.Mode.CRASH, () -> check("charges", f().rav.charges <= 3 && f().rav.charges >= 1, true));
	}

	private static int roared;

	private static void reaper() {
		boss(20, () -> check("Reaper in the middle", WaveBoss.fromMiddle(f().reaper.position()) < 3, true), () -> {
			put(a, ring(4, 16));
			put(b, ring(10, 0));
		});
		step("it points at someone", () -> !f().reaper.marked.isEmpty(), () -> {
			ReaperBoss r = f().reaper;
			check("one mark, and it can be broken", r.marked.size() + " " + (r.need > 0), "1 true");
			zero();
			marked = r.marked.get(0);
			other = marked == a ? b : a;
			since = f().clock;
		});
		step("the slash", () -> f().reaper.slashes > 0 && f().reaper.mode == ReaperBoss.Mode.SLASH && f().reaper.t > 23, () -> {
			int took = f().clock - since;
			check("about 5 s later (" + took + " ticks)", Math.abs(took - 100) <= 8, true);
			check("the marked one is hit, the other not", ((marked == a ? hurtA : hurtB) > 6) + " " + (marked == a ? hurtB : hurtA), "true 0.0");
		});
		step("another mark", () -> f().reaper.mode == ReaperBoss.Mode.HUNT && f().reaper.markTicks > 5, () -> {
			ReaperBoss r = f().reaper;
			marked = r.marked.get(0);
			other = marked == a ? b : a;
			strikeBoss(r, marked, r.getMaxHealth() * 0.1f);
			check("the marked one's own hits don't count", r.broken, 0.0f);
			strikeBoss(r, other, r.getMaxHealth() * 0.1f);
		});
		step("broken", () -> f().reaper.mode == ReaperBoss.Mode.STAGGER, () -> check("no mark left, it staggers", f().reaper.marked.size() + " " + f().reaper.breaks + " " + f().reaper.open(), "0 1 true"));
		step("it slams", () -> f().reaper.mode == ReaperBoss.Mode.IDLE, () -> {
			put(a, f().reaper.position().add(0, 0, 2));
			put(b, ring(-14, 14));
		});
		step("slammed or slashed", () -> f().reaper.hits > 1, () -> {
		});
	}

	private static ServerPlayer marked, other;
	private static int since;

	private static void ends(MinecraftServer server) {
		boss(10, () -> {
		}, () -> f().evo.setHealth(f().evo.getMaxHealth() * 0.6f));
		step("split before a retry", () -> f().evo.copies.size() == 3, () -> {
			com.toast.aurapoints.AuraCurrency.set(a, 1000);
			com.toast.aurapoints.AuraCurrency.set(b, 1000);
			for (ServerPlayer p : List.of(a, b)) Arena.catchLethal(p, arena.damageSources().generic(), 500f);
			check("all down: asked, nothing left in the ring", Match.debugState().contains(" RETRY ") + " " + left() + " " + f(), "true  null");
			Match.retry(a, true, -1);
			Match.retry(a, false, WaveRetry.state(Match.devRun()).price);
			Match.retry(b, false, -1);
		});
		step("the same boss again, as new", () -> Match.debugState().contains(" FIGHT ") && f() != null && f().evo != null, () -> check("full health", f().evo.getHealth() == f().evo.getMaxHealth(), true));
		boss(15, () -> {
		}, () -> {
			f().comboWait = 0;
			f().nextCombo = 2;
		});
		step("stopped while it rides", () -> f().evo.isPassenger(), () -> {
			Match.stop(server);
			check("nothing is left: mobs, props", left(), "");
			Match.create(a, Match.Mode.WAVES);
			AuraConfig.WAVES_BOSS_RAVAGER_ENABLED = false;
			Match.start(a);
		});
		step("solo", () -> Match.debugState().contains(" FIGHT "), () -> {
			Match.devRun().wave = 4;
			Waves.devClear(Match.devRun());
		});
		step("switched off", () -> Match.devRun().wave == 5 && Match.devRun().boss != null, () -> {
			check("the plain champion comes", Match.devRun().boss.getType() == net.minecraft.world.entity.EntityType.RAVAGER, true);
			AuraConfig.WAVES_BOSS_RAVAGER_ENABLED = true;
			Match.devRun().wave = 19;
			Waves.devClear(Match.devRun());
		});
		step("the Reaper alone with one", () -> f() != null && f().reaper != null, () -> {
			put(a, ring(4, 16));
			each = () -> {
				for (Mob m : List.copyOf(Match.devRun().alive)) m.discard();
				Match.devRun().queue.clear();
				Match.devRun().queueAura.clear();
			};
		});
		step("marked, alone", () -> f().reaper.mode == ReaperBoss.Mode.HUNT, () -> {
			check("alone the mark can't be broken", f().reaper.need, 0.0f);
			zero();
		});
		step("it comes up", () -> f().reaper.mode == ReaperBoss.Mode.SLASH && f().reaper.t == 2, () -> put(a, a.position().add(WaveBoss.fromMiddle(a.position()) > 10 ? -Math.signum(a.getX()) * 4 : 4, 0, 0)));
		step("slashed at nothing", () -> f().reaper.slashes > 0 && f().reaper.t > 23, () -> check("stepped out of the circle: not hit", hurtA, 0.0f));
	}
}
