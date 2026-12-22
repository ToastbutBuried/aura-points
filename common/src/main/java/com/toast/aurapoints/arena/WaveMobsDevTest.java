package com.toast.aurapoints.arena;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.toast.aurapoints.AuraPoints;
import com.toast.aurapoints.ability.AuraFx;
import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.ability.HitOrigin;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.data.AuraState;
import com.toast.aurapoints.shim.neoforge.common.util.FakePlayerFactory;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * DEV ONLY: /auradev wavemobs - the wave plan for 1 and 4 players, then every mob's rule in a real run with two fake
 * players (Shieldbearer's front against melee, shots, areas and minions; the Bomber's blast; Menders; the Hunter's hit and
 * miss; the Splitter's small ones and the last-mob flourish), and that a reset, a pause and a stop leave nothing behind.
 * /auradev waveperf - average tick time with 24 plain zombies, then with 24 of ours.
 */
public final class WaveMobsDevTest {

	private WaveMobsDevTest() {
	}

	static final Waves.Kind ZOMBIE = new Waves.Kind(EntityType.ZOMBIE, 1, 1);

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("auradev")
				.then(Commands.literal("wavemobs").executes(ctx -> run(ctx.getSource().getServer())))
				.then(Commands.literal("waveperf").executes(ctx -> perf(ctx.getSource().getServer()))));
	}

	static void log(String what) {
		AuraPoints.LOGGER.info("[arenatest] {}", what);
	}

	static void check(String what, Object got, Object want) {
		log((String.valueOf(got).equals(String.valueOf(want)) ? "ok   " : "FAIL ") + what + ": " + got + " (must be " + want + ")");
	}

	/** Later on the server thread; an exception is a failed test, not a lost one. */
	static void at(MinecraftServer server, int ticks, Runnable what) {
		AuraFx.later(server, ticks, () -> {
			try {
				what.run();
			} catch (RuntimeException e) {
				log("FAIL exception " + e);
				AuraPoints.LOGGER.error("[arenatest] test step failed", e);
			}
		});
	}

	/** No real player near: without this the ring's chunks don't tick and every mob stands still. */
	static void hold(ServerLevel arena, boolean on) {
		for (int cx = -2; cx <= 1; cx++) for (int cz = -2; cz <= 2; cz++) arena.setChunkForced(cx, (Arena.RING_Z >> 4) + cz, on);
	}

	static ServerPlayer fake(ServerLevel arena, int n) {
		ServerPlayer p = FakePlayerFactory.get(arena, new GameProfile(UUID.fromString("5d1e3c1a-0000-4000-8000-00000000f" + (100 + n)), "C" + n));
		AuraState.get(arena.getServer()).getOrCreate(p.getUUID()).aura = AuraType.FIRE;
		Duel.TEST_PLAYERS.put(p.getUUID(), p);
		p.moveTo(Arena.LOBBY.x + n, Arena.LOBBY.y, Arena.LOBBY.z);
		return p;
	}

	static Vec3 ring(double x, double z) {
		return new Vec3(0.5 + x, Arena.RING_FLOOR + 1, Arena.RING_Z + 0.5 + z);
	}

	/** One of these, right there, counted. */
	static Mob put(ServerLevel arena, Waves.Run run, Waves.Kind kind, Vec3 at) {
		Mob m = Waves.spawn(arena, run, kind, null, at);
		m.teleportTo(at.x, at.y, at.z);
		run.alive.add(m);
		return m;
	}

	/** Everything this run has out goes, the queue too; a frozen zombie at the edge keeps the wave going. */
	static Mob empty(ServerLevel arena, Waves.Run run) {
		run.queue.clear();
		run.queueAura.clear();
		for (Mob m : run.alive) m.discard();
		for (Mob m : run.extras) m.discard();
		for (Mob m : run.counted) m.discard();
		run.alive.clear();
		run.extras.clear();
		run.counted.clear();
		Mob keeper = put(arena, run, ZOMBIE, ring(0, -12));
		keeper.setNoAi(true);
		keeper.setInvulnerable(true);
		return keeper;
	}

	static int props(ServerLevel arena) {
		int n = 0;
		for (var e : arena.getAllEntities()) if (e instanceof Display.BlockDisplay && e.getTags().contains("aurapoints_prop") && !e.isRemoved()) n++;
		return n;
	}

	/** What a hit of 10 really takes off. */
	private static float hit(Mob m, DamageSource source) {
		m.setHealth(m.getMaxHealth());
		m.invulnerableTime = 0;
		float before = m.getHealth();
		m.hurt(source, 10f);
		m.setDeltaMovement(Vec3.ZERO);
		return before - m.getHealth();
	}

	private static String share(float got, float full) {
		return String.format(java.util.Locale.ROOT, "%.2f", full <= 0 ? -1 : got / full);
	}

	private static int run(MinecraftServer server) {
		ServerLevel arena = Arena.level(server);
		if (arena == null) return 0;
		for (String line : Waves.describePlan(1, 30)) log("solo " + line);
		for (String line : Waves.describePlan(4, 30)) log("4p " + line);
		Match.stop(server);
		hold(arena, true);
		ServerPlayer a = fake(arena, 1), b = fake(arena, 2);
		log("create: " + Match.create(a, Match.Mode.WAVES) + ", join: " + Match.join(b) + ", start: " + Match.start(a));
		int t = Math.max(1, AuraConfig.DUEL_COUNTDOWN_SECONDS) * 20 + 30;
		at(server, t, () -> shield(server, arena, a));
		at(server, t += 2, () -> shieldLaunch(server, arena));
		at(server, t += 86, () -> bomber(server, arena, a, b));
		at(server, t += 90, () -> mender(server, arena, a, b));
		at(server, t += 70, () -> hunter(server, arena, a, b));
		at(server, t += 260, () -> splitter(server, arena, a));
		at(server, t += 10, () -> cleanup(server, arena, a));
		at(server, t + 30, () -> {
			Match.stop(server);
			check("after the stop: wave mobs in the ring", Waves.devCountInRing(arena), 0);
			check("after the stop: props", props(arena), 0);
			hold(arena, false);
			Duel.TEST_PLAYERS.clear();
			log("WAVETEST DONE");
		});
		return 1;
	}

	private static Mob shieldMob;

	private static void shield(MinecraftServer server, ServerLevel arena, ServerPlayer a) {
		Waves.Run run = Match.devRun();
		empty(arena, run);
		Mob m = shieldMob = put(arena, run, WaveMobs.Role.SHIELDBEARER.kind, ring(0, 0));
		m.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ARMOR).setBaseValue(0);
		m.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(100);
		WaveMobs.Info i = WaveMobs.info(run, m);
		i.yaw = 0; // its shields point to +z
		check("shieldbearer name", m.getCustomName() == null ? "" : m.getCustomName().getString(), "Shieldbearer");
		DamageSource melee = arena.damageSources().playerAttack(a);
		a.moveTo(ring(0, -3));
		float back = hit(m, melee);
		log("a hit of 10 from behind takes " + back);
		a.moveTo(ring(0, 3));
		check("melee from the front", share(hit(m, melee), back), "0.20");
		a.moveTo(ring(3, 0.8));
		check("melee from front-side (75 degrees)", share(hit(m, melee), back), "0.20");
		a.moveTo(ring(3, -0.6));
		check("melee from the side", share(hit(m, melee), back), "1.00");
		// the caster stands in front, the blast goes off behind it
		a.moveTo(ring(0, 5));
		m.setHealth(m.getMaxHealth());
		m.invulnerableTime = 0;
		float before = m.getHealth();
		int n = HitOrigin.devArea(a, ring(0, -1.5).add(0, 1, 0), 2.5, 10f);
		float area = before - m.getHealth();
		check("area behind it, caster in front: hits " + n + ", all of it", area > back * 0.99f, true); // abilities hit mobs harder than a sword
		float all = area;
		m.setHealth(m.getMaxHealth());
		m.invulnerableTime = 0;
		a.moveTo(ring(0, -5));
		HitOrigin.devArea(a, ring(0, 1.5).add(0, 1, 0), 2.5, 10f);
		check("area in front of it, caster behind", share(m.getMaxHealth() - m.getHealth(), all), "0.20");
		// the note is only good for its own tick's target: a melee hit next tick counts from the player (shieldLaunch)
		Arrow arrow = new Arrow(arena, a, new ItemStack(Items.ARROW), null);
		arrow.setDeltaMovement(0, 0, -2);
		check("arrow flying into the shields, shooter behind", share(hit(m, arena.damageSources().arrow(arrow, a)), back), "0.20");
		arrow.setDeltaMovement(0, 0, 2);
		a.moveTo(ring(0, 5));
		check("arrow flying into its back, shooter in front", share(hit(m, arena.damageSources().arrow(arrow, a)), back), "1.00");
		Mob minion = put(arena, run, ZOMBIE, ring(0, 2));
		check("a mob's (minion's) hit from the front", share(hit(m, arena.damageSources().mobAttack(minion)), back), "0.20");
		minion.teleportTo(0.5, minion.getY(), Arena.RING_Z - 2);
		check("a mob's hit from behind", share(hit(m, arena.damageSources().mobAttack(minion)), back), "1.00");
		minion.discard();
		check("poison / magic", share(hit(m, arena.damageSources().magic()), 10f), "1.00");
		a.moveTo(ring(0, 0).add(0, 4, 0));
		HitOrigin.devArea(a, m.position().add(0, 1, 0), 1.5, 0.01f);
		check("from right above", WaveMobs.blocks(i, melee), false);
		a.moveTo(ring(0, 5));
	}

	private static void shieldLaunch(MinecraftServer server, ServerLevel arena) {
		Waves.Run run = Match.devRun();
		Mob m = shieldMob;
		WaveMobs.Info i = WaveMobs.info(run, m);
		ServerPlayer a = Duel.TEST_PLAYERS.values().iterator().next();
		m.setTarget(a);
		// turn speed: the target right behind it
		float want = (float) Math.toDegrees(Math.atan2(a.getZ() - m.getZ(), a.getX() - m.getX())) - 90f;
		i.yaw = want + 180f;
		float start = i.yaw;
		at(server, 20, () -> {
			float turned = Math.abs(net.minecraft.util.Mth.wrapDegrees(i.yaw - start));
			check("turned in one second: " + Math.round(turned) + " degrees, about " + AuraConfig.WAVES_SHIELD_TURN, turned > 30 && turned < AuraConfig.WAVES_SHIELD_TURN + 6, true);
			m.setDeltaMovement(0, 0.9, 0);
			m.hurtMarked = true;
		});
		at(server, 23, () -> {
			check("launched: guard open", i.down > 0, true);
			check("launched: shields gone from its hands", m.getMainHandItem().isEmpty() && m.getOffhandItem().isEmpty(), true);
		});
		at(server, 80, () -> {
			check("back on its feet: guard up again", i.down, 0);
			check("shields back", m.getMainHandItem().is(Items.SHIELD) && m.getOffhandItem().is(Items.SHIELD), true);
		});
	}

	private static void bomber(MinecraftServer server, ServerLevel arena, ServerPlayer a, ServerPlayer b) {
		Waves.Run run = Match.devRun();
		empty(arena, run);
		WaveMobs.State s = run.state(WaveMobs.State.class, WaveMobs.State::new);
		a.moveTo(ring(1.5, 0));
		b.moveTo(ring(10, 0));
		Mob bomb = put(arena, run, WaveMobs.Role.BOMBER.kind, ring(0, 0));
		Mob near = put(arena, run, ZOMBIE, ring(-1.5, 0));
		Mob far = put(arena, run, ZOMBIE, ring(0, 8));
		near.setNoAi(true);
		far.setNoAi(true);
		check("bomber wears TNT", bomb.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD).is(Items.TNT), true);
		bomb.hurt(arena.damageSources().playerAttack(a), 1000f);
		check("bomber down: charges lit", s.bombs.size(), 1);
		check("the wave waits for it", WaveModules.any(m -> m.blocksClear(run)), true);
		at(server, 8, () -> {
			check("8 ticks later: nobody hurt yet", near.getHealth() == near.getMaxHealth(), true);
			log("pause: " + Match.pause(a, true));
		});
		at(server, 45, () -> {
			check("paused for 37 ticks: the fuse waited", s.bombs.size() + " lit, " + s.blasts + " blasts", "1 lit, 0 blasts");
			log("resume: " + Match.pause(a, true));
			near.setNoAi(true);
			far.setNoAi(true);
		});
		at(server, 70, () -> {
			check("it went off", s.blasts, 1);
			check("hits (the player and the near mob)", s.blastHits, 2);
			check("near mob hurt", !near.isAlive() || near.getHealth() < near.getMaxHealth(), true);
			check("far mob unhurt", far.getHealth() == far.getMaxHealth(), true);
			check("the near mob's kill credit", near.getKillCredit() == a, true);
			check("props left", props(arena), 0);
			check("the wave may end", WaveModules.any(m -> m.blocksClear(run)), false);
		});
	}

	private static void mender(MinecraftServer server, ServerLevel arena, ServerPlayer a, ServerPlayer b) {
		Waves.Run run = Match.devRun();
		empty(arena, run);
		WaveMobs.State s = run.state(WaveMobs.State.class, WaveMobs.State::new);
		a.moveTo(ring(3, 0));
		b.moveTo(ring(12, 0));
		Mob m1 = put(arena, run, WaveMobs.Role.MENDER.kind, ring(0, 0));
		Mob hurt = put(arena, run, ZOMBIE, ring(0, 5));
		hurt.setNoAi(true);
		hurt.setHealth(4);
		double before = m1.distanceTo(a);
		at(server, 50, () -> {
			check("healed the hurt mob (4 -> " + hurt.getHealth() + ")", hurt.getHealth() > 7, true);
			check("backed off from the player (" + Math.round(before * 10) / 10.0 + " -> " + Math.round(m1.distanceTo(a) * 10) / 10.0 + ")", m1.distanceTo(a) > before + 1.5, true);
			put(arena, run, WaveMobs.Role.MENDER.kind, ring(-5, 0));
			run.queue.add(WaveMobs.Role.MENDER.kind);
			check("third mender waits at the gate (-1)", WaveMobs.nextInQueue(run), -1);
			run.queue.add(ZOMBIE);
			check("the next one goes first", WaveMobs.nextInQueue(run), 1);
			run.queue.clear();
			hurt.setHealth(4);
			m1.invulnerableTime = 0;
			m1.hurt(arena.damageSources().playerAttack(a), 1f);
			WaveMobs.Info mi = WaveMobs.info(run, m1);
			check("a hit stops the healing (wait " + mi.mendWait + ")", mi.mendWait > 0, true);
			check("speed", m1.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED).getBaseValue(), AuraConfig.WAVES_MENDER_SPEED);
			int most = 0, wave = run.wave;
			StringBuilder caps = new StringBuilder();
			java.util.List<Waves.Kind> queue = new java.util.ArrayList<>(run.queue);
			for (int w = 9; w <= 40; w++) {
				run.wave = w;
				Waves.roll(run, 6);
				int n = 0;
				for (Waves.Kind k : run.queue) if (k == WaveMobs.Role.MENDER.kind) n++;
				most = Math.max(most, n - WaveMobs.menderCap(w));
				if (w == 9 || w == 15 || w == 25 || w == 40) caps.append(WaveMobs.menderCap(w)).append(' ');
			}
			run.wave = wave;
			run.queue.clear();
			run.queueAura.clear();
			run.queue.addAll(queue);
			check("menders over the cap in waves 9-40", Math.max(0, most), 0);
			check("caps at waves 9, 15, 25, 40", caps.toString().trim(), "1 2 3 3");
			m1.invulnerableTime = 0;
			m1.hurt(arena.damageSources().playerAttack(a), 1000f);
			run.queue.add(WaveMobs.Role.MENDER.kind);
			check("one fell: the next may come", WaveMobs.nextInQueue(run), 0);
			run.queue.clear();
			run.queueAura.clear();
		});
	}

	private static void hunter(MinecraftServer server, ServerLevel arena, ServerPlayer a, ServerPlayer b) {
		Waves.Run run = Match.devRun();
		empty(arena, run);
		WaveMobs.State s = run.state(WaveMobs.State.class, WaveMobs.State::new);
		a.moveTo(ring(4, 0));
		b.moveTo(ring(0, 10));
		Mob m = put(arena, run, WaveMobs.Role.HUNTER.kind, ring(0, -2));
		WaveMobs.Info i = WaveMobs.info(run, m);
		i.wait = 1;
		at(server, 12, () -> check("marks the player farthest away", i.phase + " " + (i.prey == b ? "C2" : i.prey == a ? "C1" : "nobody"), "MARK C2"));
		at(server, 70, () -> {
			check("leapt and landed on them", s.leaps + " leaps, " + s.leapHits + " hits, " + s.misses + " misses", "1 leaps, 1 hits, 0 misses");
			// again, and this time they step out of the circle once it holds still
			m.teleportTo(0.5, Arena.RING_FLOOR + 1, Arena.RING_Z - 1.5);
			i.wait = 1;
			boolean[] moved = {false};
			for (int k = 1; k < 60; k++) at(server, k, () -> {
				if (!moved[0] && i.phase == WaveMobs.Phase.MARK && i.t > AuraConfig.WAVES_HUNTER_MARK_TICKS * 2 / 3 + 1) {
					moved[0] = true;
					b.moveTo(ring(7, 8));
				}
			});
		});
		at(server, 135, () -> {
			check("a miss stuns it", s.misses + " misses, " + i.phase, "1 misses, STUNNED");
			Vec3 at = m.position();
			at(server, 10, () -> check("stunned: it stays where it is", m.position().distanceTo(at) < 0.3, true));
		});
		at(server, 200, () -> {
			check("and it gets over it", i.phase == WaveMobs.Phase.STUNNED, false);
			b.moveTo(ring(10, 0));
		});
	}

	private static void splitter(MinecraftServer server, ServerLevel arena, ServerPlayer a) {
		Waves.Run run = Match.devRun();
		Mob keeper = empty(arena, run);
		a.moveTo(ring(0, 10));
		Mob m = put(arena, run, WaveMobs.Role.SPLITTER.kind, ring(0, 0));
		check("a splitter keeps two places free", run.reserved, AuraConfig.WAVES_SPLITTER_CHILDREN - 1);
		check("room with 2 out and 2 reserved", Waves.room(run), AuraConfig.WAVES_MAX_ALIVE - 4);
		run.alive.remove(keeper);
		keeper.discard();
		check("a lone splitter is not the last mob", Waves.isLastOfWave(m), false);
		m.hurt(arena.damageSources().playerAttack(a), 10000f);
		check("broke into", run.counted.size(), AuraConfig.WAVES_SPLITTER_CHILDREN);
		check("nothing reserved now", run.reserved, 0);
		check("mobs nobody knows about (the dying one goes first)", Waves.devUntracked(arena, run).replaceAll("slime\\(dead\\)=1", ""), "{}");
		run.alive.remove(m);
		check("left", run.left(), AuraConfig.WAVES_SPLITTER_CHILDREN);
		List<Mob> kids = new ArrayList<>(run.counted);
		List<String> last = new ArrayList<>();
		for (int k = 0; k < kids.size(); k++) {
			last.add(String.valueOf(Waves.isLastOfWave(kids.get(k))));
			if (k < kids.size() - 1) kids.get(k).hurt(arena.damageSources().playerAttack(a), 10000f);
		}
		check("last-mob flourish for the small ones", last, "[false, false, true]");
		check("small ones don't break up again: counted", run.counted.size(), AuraConfig.WAVES_SPLITTER_CHILDREN);
	}

	private static void cleanup(MinecraftServer server, ServerLevel arena, ServerPlayer a) {
		Waves.Run run = Match.devRun();
		empty(arena, run);
		Mob bomb = put(arena, run, WaveMobs.Role.BOMBER.kind, ring(3, 3));
		Mob split = put(arena, run, WaveMobs.Role.SPLITTER.kind, ring(-3, 3));
		bomb.hurt(arena.damageSources().playerAttack(a), 1000f);
		split.hurt(arena.damageSources().playerAttack(a), 10000f);
		WaveModules.each(m -> m.onWaveReset(arena, run));
		check("reset with a lit charge and small ones out: props", props(arena), 0);
		check("reset: counted", run.counted.size(), 0);
		check("reset: waits for nothing", WaveModules.any(m -> m.blocksClear(run)), false);
		// and once more, for the stop that follows
		put(arena, run, WaveMobs.Role.HUNTER.kind, ring(3, 3));
		put(arena, run, WaveMobs.Role.SPLITTER.kind, ring(-3, 3)).hurt(arena.damageSources().playerAttack(a), 10000f);
		AuraConfig.WAVES_BOMBER_FUSE_TICKS = 200;
		put(arena, run, WaveMobs.Role.BOMBER.kind, ring(5, 3)).hurt(arena.damageSources().playerAttack(a), 1000f);
		AuraConfig.WAVES_BOMBER_FUSE_TICKS = 20;
		check("a charge is lit before the stop", props(arena), 1);
	}

	// ---------------------------------------------------------------

	private static int perf(MinecraftServer server) {
		ServerLevel arena = Arena.level(server);
		if (arena == null) return 0;
		Match.stop(server);
		hold(arena, true);
		ServerPlayer a = fake(arena, 1), b = fake(arena, 2);
		log("create: " + Match.create(a, Match.Mode.WAVES) + ", join: " + Match.join(b) + ", start: " + Match.start(a));
		int t = Math.max(1, AuraConfig.DUEL_COUNTDOWN_SECONDS) * 20 + 60;
		at(server, t, () -> fill(arena, a, b, List.of(ZOMBIE)));
		at(server, t += 220, () -> log("PERF 24 zombies: " + ms(server)));
		List<Waves.Kind> ours = new ArrayList<>();
		for (WaveMobs.Role r : WaveMobs.Role.values()) if (r != WaveMobs.Role.SPLITTER) ours.add(r.kind);
		ours.add(WaveMobs.SPLITLING);
		at(server, t, () -> fill(arena, a, b, ours));
		at(server, t += 220, () -> log("PERF 24 of ours: " + ms(server)));
		at(server, t + 5, () -> {
			Match.stop(server);
			hold(arena, false);
			Duel.TEST_PLAYERS.clear();
			log("WAVETEST DONE");
		});
		return 1;
	}

	static void fill(ServerLevel arena, ServerPlayer a, ServerPlayer b, List<Waves.Kind> kinds) {
		Waves.Run run = Match.devRun();
		empty(arena, run);
		a.moveTo(ring(4, 0));
		b.moveTo(ring(-6, 6));
		for (int i = 0; i < 23; i++) put(arena, run, kinds.get(i % kinds.size()), Waves.gate(i % 4)).setHealth(5);
	}

	/** The last 100 ticks: average and worst. */
	static String ms(MinecraftServer server) {
		long[] times = server.getTickTimesNanos();
		long sum = 0, max = 0;
		for (long n : times) {
			sum += n;
			max = Math.max(max, n);
		}
		return String.format(java.util.Locale.ROOT, "%.2f ms average, %.2f ms worst of %d ticks", sum / 1e6 / times.length, max / 1e6, times.length);
	}
}
