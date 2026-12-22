package com.toast.aurapoints.arena;

import com.toast.aurapoints.ability.AuraSounds;
import com.toast.aurapoints.AuraCurrency;
import com.toast.aurapoints.AuraPoints;
import com.toast.aurapoints.ability.AuraFx;
import com.toast.aurapoints.ability.AuraStats;
import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.ability.Mastery;
import com.toast.aurapoints.ability.TouchedMobs;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.data.AuraState;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.BossEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.component.Unbreakable;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Wave Survival, Match's WAVES mode: 1-8 players hold the duel ring against endless waves of mobs that come in
 * through four gates on its rim. A wave's size is a budget (WAVES_BUDGET_BASE + WAVES_BUDGET_PER_WAVE x wave, more
 * per extra player) spent on mobs by cost; every WAVES_BOSS_EVERY-th wave brings an aura-touched champion with a boss
 * bar. From wave 3 a growing share of the mobs is aura-touched (TouchedMobs), from WAVES_SCALE_FROM they get tougher
 * every wave. Clearing a wave pays everyone who was in it, then a WAVES_BREAK_SECONDS break: the knocked out come
 * back, everyone is healed and late joiners step in. The run ends when everyone is down at once; the score is the last
 * wave cleared (WAVE RECORDS board, weekly challenge, "Wave Breaker" title).
 *
 * Match owns the players (lobby, join, knockouts, the end); this class owns the mobs. Wave mobs carry the entity
 * tag TAG, never drop loot or XP, can't grief, wear a cap so the noon sun doesn't burn them, and are thrown away
 * when one loads from disk (a run is never saved).
 */
public final class Waves {

	private Waves() {
	}

	static final String TAG = "aurapoints_wave";
	private static final ResourceLocation SCALE_ID = ResourceLocation.fromNamespaceAndPath(AuraPoints.MOD_ID, "wave_scale");
	private static final ResourceLocation BOSS_ID = ResourceLocation.fromNamespaceAndPath(AuraPoints.MOD_ID, "wave_boss");
	private static final ResourceLocation BOSS_SIZE_ID = ResourceLocation.fromNamespaceAndPath(AuraPoints.MOD_ID, "wave_boss_size");

	/** An optional twist on a run, chosen when it is opened. Only a standard run sets records; the hard ones pay extra Aura. */
	public enum Modifier {
		NONE("standard", "Standard", "The normal run. The only kind that sets records."),
		SWIFT("swift", "Swift", "Mobs move faster."),
		BRUTAL("brutal", "Brutal", "Mobs hit harder."),
		TOUGH("tough", "Tough", "Mobs have more health."),
		FLOW("flow", "Flow", "Your cooldowns are much shorter. Just for fun.");

		public final String id;
		public final String displayName;
		public final String blurb;

		Modifier(String id, String displayName, String blurb) {
			this.id = id;
			this.displayName = displayName;
			this.blurb = blurb;
		}

		public static Modifier byId(String id) {
			for (Modifier m : values()) if (m.id.equalsIgnoreCase(id)) return m;
			return null;
		}

		/** The three that make the run harder and pay for it. */
		public boolean hard() {
			return this == SWIFT || this == BRUTAL || this == TOUGH;
		}
	}

	private static final ResourceLocation MOD_ID = ResourceLocation.fromNamespaceAndPath(AuraPoints.MOD_ID, "wave_modifier");

	/** A mob a wave can buy: its cost and the first wave it shows up in. */
	record Kind(String id, EntityType<? extends Mob> type, int cost, int fromWave) {
		Kind(EntityType<? extends Mob> type, int cost, int fromWave) {
			this(EntityType.getKey(type).getPath(), type, cost, fromWave);
		}
	}

	static final List<Kind> KINDS = List.of(
			new Kind(EntityType.ZOMBIE, 1, 1),
			new Kind(EntityType.SKELETON, 2, 1),
			new Kind(EntityType.SPIDER, 2, 1),
			new Kind(EntityType.HUSK, 2, 2),
			new Kind(EntityType.STRAY, 2, 2),
			new Kind(EntityType.CREEPER, 3, 3),
			new Kind(EntityType.WITCH, 4, 6),
			new Kind(EntityType.VINDICATOR, 5, 6),
			new Kind(EntityType.BLAZE, 5, 8));

	/** The champions, in turn. */
	static final List<EntityType<? extends Mob>> BOSSES = List.of(EntityType.RAVAGER, EntityType.EVOKER, EntityType.WITHER_SKELETON);

	/** One run's mob side. */
	static final class Run {
		final long seed;
		Modifier mod = Modifier.NONE;
		int wave;
		/** The weekly run: everyone gets the same seed, no retries, no paid rerolls (WaveRunRules sets it). */
		boolean weekly;
		/** The first wave played (1, or 11 / 21 / ... from a checkpoint). */
		int firstWave = 1;
		/** Begun by an owner past wave 1 (Match.adminWaves): nobody earns anything in it. */
		boolean admin;
		/** Bought at least one retry: no records. */
		boolean retried;
		/** Mobs still to come this wave (spawned as room frees up). */
		final List<Kind> queue = new ArrayList<>();
		/** What the modules keep for this run (by their state class). */
		private final Map<Class<?>, Object> state = new HashMap<>();
		/** The touched ones among the queue: index in the queue at roll time -> aura (consumed as they spawn). */
		final List<AuraType> queueAura = new ArrayList<>();
		/** This wave's mobs that count toward clearing it. */
		final List<Mob> alive = new ArrayList<>();
		/** Mobs that came with them (vexes, jockey riders): cleared with the wave, not counted. */
		final Set<Mob> extras = new HashSet<>();
		/** Extras that must die too (Splitter's small ones, Cursed Chest elites, the Bounty): counted in {@link #left()}. */
		final Set<Mob> counted = new HashSet<>();
		/** Places under WAVES_MAX_ALIVE kept free for mobs that are sure to come (what living Splitters break into). */
		int reserved;
		Mob boss;
		ServerBossEvent bar;
		long waveStarted;
		/** Player -> the wave they joined in (paid from that one on). */
		final Map<UUID, Integer> joinedAt = new HashMap<>();
		/** Player -> Aura earned this run. */
		final Map<UUID, Integer> earned = new HashMap<>();
		/** The twists voted in so far (5.15.0). */
		final WaveTwists.State twists = new WaveTwists.State();
		/** Paused (5.42.1): projectiles held in the air -> their speed and gravity before. */
		final Map<Entity, Object[]> heldShots = new HashMap<>();

		Run(long seed) {
			this.seed = seed;
		}

		<T> T state(Class<T> type, java.util.function.Supplier<T> fresh) {
			return type.cast(state.computeIfAbsent(type, k -> fresh.get()));
		}

		/** A checkpoint run before its first wave: nothing was cleared yet, {@code wave} is the skipped one before it. */
		boolean preparing() {
			return wave < firstWave;
		}

		int left() {
			return alive.size() + queue.size() + counted.size();
		}

		boolean bossWave() {
			return isBossWave(wave);
		}
	}

	static boolean isBossWave(int wave) {
		int every = AuraConfig.WAVES_BOSS_EVERY;
		return every > 0 && wave % every == 0;
	}

	/** Set while this class adds mobs: anything joining the level meanwhile (a jockey's rider) is one of ours. */
	private static boolean spawning;
	/** The run being fought, for the entity hooks (null when none). */
	private static Run active;

	/**
	 * Kill flourish (5.74): {@code victim}, dying right now, is the last mob of the running wave: nothing left to
	 * come, no other counted mob (or champion) still alive. Called while it dies, before the tick drops it.
	 */
	public static boolean isLastOfWave(net.minecraft.world.entity.LivingEntity victim) {
		Run run = active;
		if (run == null || !run.queue.isEmpty()) return false;
		if (victim != run.boss && !run.alive.contains(victim) && !run.counted.contains(victim)) return false;
		if (WaveMobs.splits(victim) || WaveModules.any(m -> m.blocksClear(run))) return false; // more is to come
		for (Mob m : run.alive) if (m != victim && m.isAlive() && !m.isRemoved()) return false;
		for (Mob m : run.counted) if (m != victim && m.isAlive() && !m.isRemoved()) return false;
		return run.boss == null || run.boss == victim || !run.boss.isAlive();
	}

	// ---------------------------------------------------------------
	// The plan of a wave
	// ---------------------------------------------------------------

	static int budget(int wave, int players) {
		double b = AuraConfig.WAVES_BUDGET_BASE + AuraConfig.WAVES_BUDGET_PER_WAVE * (double) wave;
		b *= 1.0 + Math.max(0, players - 1) * Math.max(0.0, AuraConfig.WAVES_EXTRA_PLAYER_BONUS);
		if (isBossWave(wave)) b *= 0.5; // the champion is most of a boss wave
		return Math.max(1, (int) Math.round(b));
	}

	/** Share of a wave's mobs that are aura-touched: none before WAVES_TOUCHED_FROM, then rising to the max over 17 waves. */
	static double touchedShare(int wave) {
		int from = Math.max(1, AuraConfig.WAVES_TOUCHED_FROM);
		if (wave < from) return 0;
		double t = Math.min(1.0, (wave - from) / 17.0);
		return AuraConfig.WAVES_TOUCHED_START + (AuraConfig.WAVES_TOUCHED_MAX - AuraConfig.WAVES_TOUCHED_START) * t;
	}

	/** Extra health and damage (0.25 = +25%) for this wave's mobs. */
	static double scaling(int wave) {
		int from = Math.max(1, AuraConfig.WAVES_SCALE_FROM);
		return wave < from ? 0 : (wave - from + 1) * Math.max(0.0, AuraConfig.WAVES_SCALE_PER_WAVE);
	}

	/** Rolls a wave: the mobs (spent from the budget, dearest affordable first-ish) and which are touched. */
	static void roll(Run run, int players) {
		Random r = new Random(run.seed * 31L + run.wave);
		run.queue.clear();
		run.queueAura.clear();
		int left = Math.max(1, (int) Math.round(budget(run.wave, players) * WaveTwists.swarm(run)));
		List<Kind> open = new ArrayList<>();
		for (Kind k : KINDS) if (run.wave >= k.fromWave) open.add(k);
		for (WaveModule m : WaveModules.ALL) for (Kind k : m.kinds()) if (run.wave >= k.fromWave) open.add(k);
		while (left > 0) {
			List<Kind> fits = new ArrayList<>();
			for (Kind k : open) if (k.cost <= left) fits.add(k);
			if (fits.isEmpty()) break;
			Kind k = fits.get(r.nextInt(fits.size()));
			run.queue.add(k);
			left -= k.cost;
		}
		java.util.Collections.shuffle(run.queue, r);
		double share = touchedShare(run.wave);
		AuraType[] auras = AuraType.values();
		for (int i = 0; i < run.queue.size(); i++) run.queueAura.add(r.nextDouble() < share ? auras[r.nextInt(auras.length)] : null);
		WaveModules.each(m -> m.onRoll(run, players, r));
	}

	/** Dev test: "wave 7: budget 27, 14 mobs {ZOMBIE=5, ...}, touched 4, +0%" for waves 1..n. */
	static List<String> describePlan(int players, int waves) {
		List<String> out = new ArrayList<>();
		Run run = new Run(42);
		for (int w = 1; w <= waves; w++) {
			run.wave = w;
			roll(run, players);
			Map<String, Integer> count = new java.util.TreeMap<>();
			for (Kind k : run.queue) count.merge(k.id, 1, Integer::sum);
			int touched = 0;
			for (AuraType a : run.queueAura) if (a != null) touched++;
			out.add("wave " + w + ": budget " + budget(w, players) + ", " + run.queue.size() + " mobs " + count + ", touched " + touched
					+ ", +" + Math.round(scaling(w) * 100) + "%" + (isBossWave(w) ? ", BOSS " + EntityType.getKey(bossType(w)).getPath() + " " + Math.round(bossHealth(w, players)) + " hp" : "") + WaveBosses.plan(w) + WaveEvents.plan(run, w));
		}
		return out;
	}

	static EntityType<? extends Mob> bossType(int wave) {
		int every = Math.max(1, AuraConfig.WAVES_BOSS_EVERY);
		return BOSSES.get((wave / every - 1) % BOSSES.size());
	}

	// ---------------------------------------------------------------
	// A run
	// ---------------------------------------------------------------

	static Run newRun(MinecraftServer server, Modifier mod) {
		return newRun(server.overworld().getRandom().nextLong(), mod);
	}

	static Run newRun(long seed, Modifier mod) {
		Run run = new Run(seed);
		run.mod = mod == null ? Modifier.NONE : mod;
		active = run;
		return run;
	}

	/** The next wave: rolled, announced; its mobs start coming in through the gates. */
	static void startWave(MinecraftServer server, ServerLevel arena, Run run, List<ServerPlayer> players) {
		run.wave++;
		beginWave(server, arena, run, players);
	}

	/** The wave {@code run.wave} from its start: the next one, or a bought retry of the same one. */
	static void beginWave(MinecraftServer server, ServerLevel arena, Run run, List<ServerPlayer> players) {
		run.waveStarted = server.getTickCount();
		roll(run, players.size());
		ArenaBuilder.setGates(arena, false);
		ArenaFx.sound(arena, new Vec3(0.5, Arena.RING_FLOOR + 2, Arena.RING_Z + 0.5), AuraSounds.IRON_DOOR_OPEN.value(), 1.5f, 0.6f);
		Component title = Component.literal("Wave " + run.wave).withStyle(run.bossWave() ? ChatFormatting.DARK_RED : ChatFormatting.GOLD, ChatFormatting.BOLD);
		Component sub = Component.literal(run.bossWave() ? WaveBosses.title(run.wave) : run.left() + " mobs incoming").withStyle(ChatFormatting.GRAY);
		for (ServerPlayer p : players) {
			ArenaFx.title(p, title, sub);
			AuraFx.sound(arena, p, run.bossWave() ? AuraSounds.RAID_HORN.value() : AuraSounds.NOTE_BLOCK_BELL.value(), run.bossWave() ? 0.6f : 1f, 0.8f);
		}
		if (run.bossWave() && !WaveModules.any(m -> m.spawnBoss(arena, run, players.size()))) spawnBoss(arena, run, players.size());
		WaveModules.each(m -> m.onWaveStart(arena, run, players));
	}

	/** Every tick of a wave. True once it's cleared. */
	static boolean tickWave(MinecraftServer server, ServerLevel arena, Run run, List<ServerPlayer> fighters, List<ServerPlayer> everyone) {
		long now = server.getTickCount();
		run.alive.removeIf(m -> m.isRemoved() || !m.isAlive());
		run.extras.removeIf(m -> m.isRemoved() || !m.isAlive());
		run.counted.removeIf(m -> m.isRemoved() || !m.isAlive());
		if (run.boss != null && (run.boss.isRemoved() || !run.boss.isAlive())) {
			run.boss = null;
			if (run.bar != null) run.bar.removeAllPlayers();
			run.bar = null;
		}
		// let them in, a few at a time
		if (now % 10 == 0) {
			for (int i = 0; i < 4 && room(run) > 0 && !run.queue.isEmpty(); i++) {
				int next = WaveMobs.nextInQueue(run);
				if (next < 0) break; // only mobs that wait their turn (a third Mender)
				Kind kind = run.queue.remove(next);
				AuraType aura = run.queueAura.size() <= next ? null : run.queueAura.remove(next);
				Mob m = spawn(arena, run, kind, aura, gate(arena.getRandom().nextInt(4)));
				if (m != null) run.alive.add(m);
			}
		}
		if (now % 20 == 0) {
			Vec3 mid = new Vec3(0.5, Arena.RING_FLOOR + 1, Arena.RING_Z + 0.5);
			boolean glow = now - run.waveStarted > Math.max(5, AuraConfig.WAVES_GLOW_AFTER_SECONDS) * 20L && run.left() <= 3;
			List<Mob> all = new ArrayList<>(run.alive);
			all.addAll(run.extras);
			all.addAll(run.counted);
			if (run.boss != null) all.add(run.boss);
			for (Mob m : all) {
				// off the ring floor (over the wall, knocked up high): back through a gate
				double dx = m.getX() - mid.x, dz = m.getZ() - mid.z;
				if (dx * dx + dz * dz > (Arena.RING_R - 0.5) * (Arena.RING_R - 0.5) || m.getY() < Arena.RING_FLOOR - 1 || m.getY() > Arena.FLOOR + 3) {
					Vec3 g = gate(arena.getRandom().nextInt(4));
					m.teleportTo(g.x, g.y, g.z);
					m.setDeltaMovement(Vec3.ZERO);
				}
				// after the closest standing player
				if (!(m.getTarget() instanceof ServerPlayer t) || !fighters.contains(t)) {
					ServerPlayer best = null;
					double bestD = Double.MAX_VALUE;
					for (ServerPlayer p : fighters) {
						double d = p.distanceToSqr(m);
						if (d < bestD) {
							bestD = d;
							best = p;
						}
					}
					m.setTarget(best);
				}
				if (glow && !m.hasGlowingTag()) m.setGlowingTag(true);
			}
		}
		if (run.bar != null && run.boss != null && now % 5 == 0) {
			run.bar.setProgress(Math.max(0f, Math.min(1f, run.boss.getHealth() / run.boss.getMaxHealth())));
			for (ServerPlayer p : arena.players()) if (!run.bar.getPlayers().contains(p)) run.bar.addPlayer(p);
		}
		if (now % 10 == 0) {
			Component bar = Component.literal("☠ Wave " + run.wave + " · " + run.left() + " left · " + fighters.size() + " standing").withStyle(ChatFormatting.GOLD);
			for (ServerPlayer p : everyone) p.displayClientMessage(bar, true);
		}
		if (now % 4 == 0 && !run.queue.isEmpty()) {
			for (int i = 0; i < 4; i++) {
				Vec3 g = gate(i);
				AuraFx.ring(arena, g.x, g.y + 0.1, g.z, 1.4, AuraFx.dust(0xFFC83D, 1.2f), 12);
			}
		}
		WaveModules.each(m -> m.onWaveTick(arena, run, fighters, everyone));
		return run.left() == 0 && run.boss == null && !WaveModules.any(m -> m.blocksClear(run));
	}

	/** How many more mobs fit under WAVES_MAX_ALIVE: whatever came along and what Splitters will break into counts as well. */
	static int room(Run run) {
		int room = Math.max(1, AuraConfig.WAVES_MAX_ALIVE) - run.alive.size() - run.extras.size() - run.counted.size() - run.reserved;
		return run.alive.isEmpty() && run.counted.isEmpty() ? Math.max(1, room) : room;
	}

	/** How long the break after the wave just cleared lasts (longer after a boss wave: aura switching). */
	static int breakSeconds(Run run) {
		return Math.max(1, run.bossWave() ? AuraConfig.WAVES_BOSS_BREAK_SECONDS : AuraConfig.WAVES_BREAK_SECONDS);
	}

	/** Cleared: everyone who was in it gets paid. */
	static void payWave(Run run, List<ServerPlayer> players) {
		int aura = Math.max(0, AuraConfig.WAVES_AURA_PER_WAVE) + (run.bossWave() ? Math.max(0, AuraConfig.WAVES_BOSS_BONUS) : 0);
		if (run.mod.hard()) aura = (int) Math.round(aura * (1.0 + Math.max(0.0, AuraConfig.WAVES_MOD_AURA_BONUS)));
		int[] paid = WaveTwists.pay(run, aura, AuraConfig.WAVES_MASTERY_XP);
		aura = paid[0];
		int xp = paid[1];
		for (ServerPlayer p : players) {
			if (run.joinedAt.getOrDefault(p.getUUID(), Integer.MAX_VALUE) > run.wave) continue;
			int earned = WaveRunRules.pay(run, p.getUUID(), aura);
			if (earned > 0) AuraCurrency.add(p, earned);
			run.earned.merge(p.getUUID(), earned, Integer::sum);
			if (xp > 0 && !run.admin) Mastery.addXp(p, xp);
			if (!run.admin) p.awardStat(AuraStats.WAVES_CLEARED);
			if (run.firstWave <= 1) { // a checkpoint run skipped waves: not a best wave for the stat, not a weekly challenge
				var best = Stats.CUSTOM.get(AuraStats.BEST_WAVE);
				if (p.getStats().getValue(best) < run.wave) p.getStats().setValue(p, best, run.wave);
				com.toast.aurapoints.cosmetic.Weekly.onWaveCleared(p, run.wave);
			}
			if (!run.admin) WaveProgress.cleared(run, p);
			ArenaFx.title(p, Component.literal("Wave " + run.wave + " cleared").withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD),
					Component.literal((earned > 0 ? "+" + earned + " Aura · " : "") + "next wave in " + breakSeconds(run) + "s").withStyle(ChatFormatting.GRAY));
			AuraFx.sound(p.serverLevel(), p, AuraSounds.PLAYER_LEVELUP.value(), 0.7f, 1.2f);
		}
		// what came along (vexes, riders) goes with the wave
		for (Mob m : run.extras) m.discard();
		run.extras.clear();
	}

	/** This wave's mobs, what is still to come and the boss bar go. */
	private static void dropMobs(Run run) {
		for (Mob m : run.alive) m.discard();
		for (Mob m : run.extras) m.discard();
		for (Mob m : run.counted) m.discard();
		run.counted.clear();
		if (run.boss != null) run.boss.discard();
		if (run.bar != null) run.bar.removeAllPlayers();
		run.alive.clear();
		run.extras.clear();
		run.queue.clear();
		run.queueAura.clear();
		run.boss = null;
		run.bar = null;
	}

	/** Everyone is down but the run may go on (a retry): the wave goes, as if it had never begun. */
	static void resetWave(ServerLevel arena, Run run) {
		WaveModules.each(m -> m.onWaveReset(arena, run));
		dropMobs(run);
		if (arena == null) return;
		ArenaBuilder.setGates(arena, true);
		for (Mob m : arena.getEntitiesOfClass(Mob.class, ringBox(), Waves::isWaveMob)) m.discard();
		// the mobs' arrows and fangs; never a player's trident or hammer
		for (Entity e : arena.getEntitiesOfClass(Entity.class, ringBox(), e -> e instanceof net.minecraft.world.entity.projectile.Projectile p && p.getOwner() instanceof Mob m && isWaveMob(m)
				|| e instanceof net.minecraft.world.entity.projectile.EvokerFangs f && !(f.getOwner() instanceof ServerPlayer))) e.discard();
	}

	/** Everything this run put in the arena goes; the boss bar too. */
	static void cleanup(ServerLevel arena, Run run) {
		if (run != null) dropMobs(run);
		if (run != null) WaveModules.each(m -> m.onEnd(arena == null ? null : arena.getServer(), arena, run));
		if (active == run) active = null;
		if (arena != null) {
			ArenaBuilder.setGates(arena, true);
			AABB ring = new AABB(-Arena.RING_R - 4, Arena.RING_FLOOR - 4, Arena.RING_Z - Arena.RING_R - 4,
					Arena.RING_R + 4, Arena.FLOOR + 30, Arena.RING_Z + Arena.RING_R + 4);
			for (Mob m : arena.getEntitiesOfClass(Mob.class, ring, Waves::isWaveMob)) m.discard();
		}
	}

	// ---------------------------------------------------------------
	// Mobs
	// ---------------------------------------------------------------

	/** The angle of gate 0-3 round the ring's middle: the diagonals (NW, NE, SE, SW), clear of the pads. */
	static double gateAngle(int i) {
		return -3 * Math.PI / 4 + i * Math.PI / 2;
	}

	/** Gate 0-3 on the ring floor just inside its barred tunnel in the pit wall (ArenaBuilder.waveGate). */
	static Vec3 gate(int i) {
		double r = Arena.RING_R - 2, a = gateAngle(i);
		return new Vec3(0.5 + Math.cos(a) * r, Arena.RING_FLOOR + 1, Arena.RING_Z + 0.5 + Math.sin(a) * r);
	}

	/** The run modifier's part of a mob: speed, damage or health on top of the wave scaling. */
	private static void applyModifier(Mob m, Modifier mod) {
		var attribute = switch (mod) {
			case SWIFT -> m.getAttribute(Attributes.MOVEMENT_SPEED);
			case BRUTAL -> m.getAttribute(Attributes.ATTACK_DAMAGE);
			case TOUGH -> m.getAttribute(Attributes.MAX_HEALTH);
			default -> null;
		};
		double amount = switch (mod) {
			case SWIFT -> AuraConfig.WAVES_MOD_SPEED;
			case BRUTAL -> AuraConfig.WAVES_MOD_DAMAGE;
			case TOUGH -> AuraConfig.WAVES_MOD_HEALTH;
			default -> 0;
		};
		if (attribute == null || amount <= 0) return;
		attribute.addPermanentModifier(new AttributeModifier(MOD_ID, amount, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
		if (mod == Modifier.TOUGH) m.setHealth(m.getMaxHealth());
	}

	/** A mob of the run at {@code at}: tagged, scaled, twisted. The caller adds it to run.alive or run.extras. */
	static Mob spawn(ServerLevel arena, Run run, Kind kind, AuraType aura, Vec3 at) {
		Mob m = kind.type.create(arena);
		if (m == null) return null;
		double ox = (arena.getRandom().nextDouble() - 0.5) * 3, oz = (arena.getRandom().nextDouble() - 0.5) * 3;
		m.moveTo(at.x + ox, at.y, at.z + oz, arena.getRandom().nextFloat() * 360f, 0f);
		if (!arena.noCollision(m)) m.moveTo(at.x, at.y, at.z, m.getYRot(), 0f);
		m.addTag(TAG);
		spawning = true;
		try {
			com.toast.aurapoints.shim.neoforge.event.EventHooks.finalizeMobSpawn(m, arena, arena.getCurrentDifficultyAt(BlockPos.containing(at)), MobSpawnType.EVENT, null);
			if (m instanceof Zombie z) {
				z.setBaby(false);
				var reinforce = z.getAttribute(Attributes.SPAWN_REINFORCEMENTS_CHANCE);
				if (reinforce != null) reinforce.setBaseValue(0);
			}
			m.setPersistenceRequired();
			double scale = scaling(run.wave);
			if (scale > 0) {
				var hp = m.getAttribute(Attributes.MAX_HEALTH);
				if (hp != null) hp.addPermanentModifier(new AttributeModifier(SCALE_ID, scale, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
				var dmg = m.getAttribute(Attributes.ATTACK_DAMAGE);
				if (dmg != null) dmg.addPermanentModifier(new AttributeModifier(SCALE_ID, scale, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
				m.setHealth(m.getMaxHealth());
			}
			applyModifier(m, run.mod);
			WaveTwists.applyToMob(m, run);
			if (aura != null) TouchedMobs.touch(m, aura);
			cap(m, aura == null ? 0xFFC83D : aura.rgb);
			arena.addFreshEntityWithPassengers(m);
		} finally {
			spawning = false;
		}
		AuraFx.burst(arena, m.getX(), m.getY() + 1, m.getZ(), ParticleTypes.PORTAL, 20, 0.4, 0.3);
		WaveModules.each(x -> x.onSpawn(arena, run, m, kind));
		return m;
	}

	/** The champion's health: WAVES_BOSS_HEALTH_BASE + PER_WAVE x wave, more per extra player. */
	static double bossHealth(int wave, int players) {
		double hp = Math.max(1, AuraConfig.WAVES_BOSS_HEALTH_BASE + AuraConfig.WAVES_BOSS_HEALTH_PER_WAVE * (double) wave);
		return hp * (1.0 + Math.max(0, players - 1) * Math.max(0.0, AuraConfig.WAVES_EXTRA_PLAYER_BONUS));
	}

	/** The plain champion: a big vanilla mob, for a boss wave whose fight (WaveBosses) is switched off. */
	private static void spawnBoss(ServerLevel arena, Run run, int players) {
		AuraType[] auras = AuraType.values();
		AuraType aura = auras[new Random(run.seed + run.wave * 7L).nextInt(auras.length)];
		EntityType<? extends Mob> type = bossType(run.wave);
		Component name = Component.literal("★ " + aura.displayName + "-touched ").append(type.getDescription()).append(" Champion ★").withStyle(aura.color, ChatFormatting.BOLD);
		Mob boss = champion(arena, run, type, aura, gate(0), bossHealth(run.wave, players), 1.4, name);
		if (boss == null) return;
		run.boss = boss;
		run.bar = new ServerBossEvent(name, BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.NOTCHED_10);
		for (ServerPlayer p : arena.players()) run.bar.addPlayer(p);
	}

	/** Big, aura-touched, exactly this much health, with a name and a bolt of lightning. */
	static Mob champion(ServerLevel arena, Run run, EntityType<? extends Mob> type, AuraType aura, Vec3 at, double health, double scale, Component name) {
		Mob boss = spawn(arena, run, new Kind(type, 0, 0), aura, at);
		if (boss == null) return null;
		var hp = boss.getAttribute(Attributes.MAX_HEALTH);
		if (hp != null) {
			// whatever the mob, the touch and the wave scaling made it: brought to the target exactly
			double now = hp.getValue();
			if (now > 0) hp.addPermanentModifier(new AttributeModifier(BOSS_ID, health / now - 1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
			boss.setHealth(boss.getMaxHealth());
		}
		var size = boss.getAttribute(Attributes.SCALE);
		if (size != null) size.addPermanentModifier(new AttributeModifier(BOSS_SIZE_ID, scale - 1, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
		boss.setCustomName(name);
		ArenaFx.lightning(arena, boss.position());
		return boss;
	}

	/** A dyed leather cap that never drops or breaks: undead don't burn under the arena's noon sun. */
	private static void cap(Mob m, int rgb) {
		if (!(m instanceof Zombie || m instanceof AbstractSkeleton)) return;
		ItemStack cap = new ItemStack(Items.LEATHER_HELMET);
		cap.set(DataComponents.DYED_COLOR, new DyedItemColor(rgb, false));
		cap.set(DataComponents.UNBREAKABLE, new Unbreakable(false));
		m.setItemSlot(EquipmentSlot.HEAD, cap);
		m.setDropChance(EquipmentSlot.HEAD, 0f);
	}

	// ---------------------------------------------------------------
	// Entity hooks (from AuraPoints' events)
	// ---------------------------------------------------------------

	public static boolean isWaveMob(Entity e) {
		return e.getTags().contains(TAG);
	}

	/**
	 * EntityJoinLevelEvent in the arena. True = cancel it: a wave mob loaded from disk (runs are never saved).
	 * Riders that come with a spawn, and vexes an evoker calls in mid-run, become extras of the wave.
	 */
	public static boolean onJoin(Entity e, boolean loadedFromDisk) {
		if (!(e instanceof Mob m)) return false;
		if (loadedFromDisk) return isWaveMob(m);
		Run run = active;
		if (run == null || isWaveMob(m) && !spawning) return false;
		if (spawning || m instanceof Vex) {
			if (!isWaveMob(m)) {
				m.addTag(TAG);
				m.setPersistenceRequired();
				run.extras.add(m);
			}
		}
		return false;
	}

	/** Shorter cooldowns for players fighting the waves (WAVES_COOLDOWN_MULTIPLIER). */
	public static int cooldown(ServerPlayer player, com.toast.aurapoints.ability.AuraAbilities.Ability ability, int ticks) {
		ticks = cooldown(player, ticks);
		return ticks <= 0 || !Match.inWaves(player) ? ticks : WaveModules.cooldown(player, ability, ticks);
	}

	/** The run's part only, without the modules (blessings). */
	static int cooldown(ServerPlayer player, int ticks) {
		if (ticks <= 0 || !Match.inWaves(player)) return ticks;
		double mult = Math.max(0.0, AuraConfig.WAVES_COOLDOWN_MULTIPLIER);
		if (Match.waveModifier() == Modifier.FLOW) mult *= Math.max(0.0, AuraConfig.WAVES_MOD_FLOW_COOLDOWN);
		return mult == 1.0 ? ticks : (int) Math.round(ticks * mult);
	}

	/**
	 * Records the run's score for each player who was in it from the first wave: best wave, and the party it was with.
	 * Solo and party runs have their own boards ({@code run.joinedAt}: everyone who was ever in the run), the weekly
	 * run its own pair. Returns true if any record broke. What sets no record: WaveRunRules.recordable.
	 */
	static boolean record(MinecraftServer server, int cleared, Map<UUID, String> players, Run run) {
		if (cleared <= 0 || !WaveRunRules.recordable(run)) return false;
		if (run.weekly && run.seed != WaveWeekly.seed()) return false; // begun last week: that board is gone
		AuraState state = AuraState.get(server);
		boolean together = run.joinedAt.size() > 1;
		Map<UUID, AuraState.ArenaRecord> board = run.weekly ? WaveWeekly.board(state, together) : together ? state.partyWaveRecords : state.waveRecords;
		String party = together ? String.join(", ", players.values()) : "";
		boolean any = false;
		for (var e : players.entrySet()) {
			if (run.weekly && run.joinedAt.getOrDefault(e.getKey(), 1) > 1) continue; // the weekly board is for the whole run
			AuraState.ArenaRecord r = board.computeIfAbsent(e.getKey(), id -> new AuraState.ArenaRecord(e.getValue()));
			r.name = e.getValue();
			r.wins++; // runs played
			if (cleared > r.best) {
				r.best = cleared;
				r.party = party;
				any = true;
			}
		}
		state.markDirty();
		return any;
	}

	/** Dev tests: the rest of this wave dies at once (queue emptied, the boss too). */
	static void devClear(Run run) {
		run.queue.clear();
		run.queueAura.clear();
		for (Mob m : new ArrayList<>(run.alive)) m.kill();
		for (Mob m : new ArrayList<>(run.counted)) m.kill();
		if (run.boss != null) run.boss.kill();
	}

	/** Dev tests: wave mobs left anywhere in the ring. */
	static int devCountInRing(ServerLevel arena) {
		AABB ring = new AABB(-Arena.RING_R - 4, Arena.RING_FLOOR - 4, Arena.RING_Z - Arena.RING_R - 4,
				Arena.RING_R + 4, Arena.FLOOR + 30, Arena.RING_Z + Arena.RING_R + 4);
		return arena.getEntitiesOfClass(Mob.class, ring, Waves::isWaveMob).size();
	}

	/** Dev tests: tagged mobs in the ring this run doesn't know about, by type ("{zombie=2}"). */
	static String devUntracked(ServerLevel arena, Run run) {
		AABB ring = new AABB(-Arena.RING_R - 4, Arena.RING_FLOOR - 4, Arena.RING_Z - Arena.RING_R - 4,
				Arena.RING_R + 4, Arena.FLOOR + 30, Arena.RING_Z + Arena.RING_R + 4);
		Map<String, Integer> out = new java.util.TreeMap<>();
		for (Mob m : arena.getEntitiesOfClass(Mob.class, ring, Waves::isWaveMob)) {
			if (run.alive.contains(m) || run.extras.contains(m) || run.counted.contains(m) || m == run.boss) continue;
			out.merge(EntityType.getKey(m.getType()).getPath() + (m.isAlive() ? "" : "(dead)") + (m.isRemoved() ? "(removed)" : ""), 1, Integer::sum);
		}
		return out.toString();
	}

	private static AABB ringBox() {
		return new AABB(-Arena.RING_R - 4, Arena.RING_FLOOR - 4, Arena.RING_Z - Arena.RING_R - 4,
				Arena.RING_R + 4, Arena.FLOOR + 30, Arena.RING_Z + Arena.RING_R + 4);
	}

	/**
	 * Pause (5.42.1): every wave mob in the ring stops (no AI, can't be hurt, creepers stop swelling) and the
	 * projectiles in flight hang where they are; {@code false} lets it all go again.
	 */
	static void freeze(ServerLevel arena, Run run, boolean on) {
		if (arena == null) return;
		WaveModules.each(x -> x.onPause(arena, run, on));
		for (Mob m : runMobs(arena, run)) {
			m.setNoAi(on);
			m.setInvulnerable(on);
			if (on) {
				m.setDeltaMovement(Vec3.ZERO);
				if (m instanceof net.minecraft.world.entity.monster.Creeper c) c.setSwellDir(-1);
			}
		}
		if (on) {
			freezeNewShots(arena, run);
		} else {
			for (var e : run.heldShots.entrySet()) {
				Entity shot = e.getKey();
				if (shot.isRemoved()) continue;
				shot.setDeltaMovement((Vec3) e.getValue()[0]);
				shot.setNoGravity((Boolean) e.getValue()[1]);
				shot.hurtMarked = true;
			}
			run.heldShots.clear();
		}
	}

	/** While paused: what still moves (pushed mobs, shots fired the tick it began) is stopped again. */
	static void holdFrozen(ServerLevel arena, Run run) {
		if (arena == null) return;
		for (Mob m : runMobs(arena, run)) {
			if (!m.isNoAi()) {
				m.setNoAi(true);
				m.setInvulnerable(true);
			}
			Vec3 v = m.getDeltaMovement();
			if (v.x != 0 || v.z != 0 || v.y > 0) m.setDeltaMovement(0, Math.min(0, v.y), 0);
		}
		for (var e : run.heldShots.keySet()) if (!e.isRemoved()) e.setDeltaMovement(Vec3.ZERO);
		freezeNewShots(arena, run);
	}

	/** The run's mobs (counted, extras, boss) plus any other wave mob in the ring - a fresh one may still be at a gate. */
	private static Set<Mob> runMobs(ServerLevel arena, Run run) {
		Set<Mob> all = new HashSet<>(arena.getEntitiesOfClass(Mob.class, ringBox(), Waves::isWaveMob));
		all.addAll(run.alive);
		all.addAll(run.extras);
		all.addAll(run.counted);
		if (run.boss != null) all.add(run.boss);
		all.removeIf(Entity::isRemoved);
		return all;
	}

	private static void freezeNewShots(ServerLevel arena, Run run) {
		for (var shot : arena.getEntitiesOfClass(net.minecraft.world.entity.projectile.Projectile.class, ringBox(), e -> !run.heldShots.containsKey(e))) {
			run.heldShots.put(shot, new Object[]{shot.getDeltaMovement(), shot.isNoGravity()});
			shot.setDeltaMovement(Vec3.ZERO);
			shot.setNoGravity(true);
		}
	}

	static void clearAll() {
		active = null;
		spawning = false;
		WaveModules.each(WaveModule::clearAll);
	}
}
