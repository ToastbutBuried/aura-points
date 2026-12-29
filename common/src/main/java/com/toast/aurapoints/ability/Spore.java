package com.toast.aurapoints.ability;

import com.toast.aurapoints.AuraPoints;
import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.arena.Arena;
import com.toast.aurapoints.arena.ArenaNpc;
import com.toast.aurapoints.arena.Duel;
import com.toast.aurapoints.arena.TrainingDummy;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.data.AuraPlayerData;
import com.toast.aurapoints.data.AuraState;
import com.toast.aurapoints.geo.ShroomTitan;
import com.toast.aurapoints.network.BendingAnimPacket;
import com.toast.aurapoints.network.FxPacket;
import com.toast.aurapoints.network.NetworkHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Spore, Verdant's third branch: infect first, then make something of the infection. Puffballs, clouds, mushrooms, infections and the
 * Overgrown crust are records here, no entities and no blocks: nothing of it ever changes the world. The clients draw them
 * (client/SporeFx, FxPacket.SPORE). Only the Shroom Titan is an entity (geo/ShroomTitan). Everything hangs on its caster's
 * {@link State} and goes with it: death, logout, another branch or aura, another world, a duel that starts or ends.
 */
public final class Spore {

	private Spore() {
	}

	static final int GREEN = 0xA9C06A;
	public static final double GRAVITY = 0.05;
	private static final int MAX_FLIGHT = 160;
	/** Everyone this near is told about it. */
	private static final double SEEN = 160;
	/** How long somebody takes to rise out of the ground at the other end. */
	private static final int RISE = 8;
	/** From the key to the first burst: the clients let the sprouts swell. */
	private static final int SWELL = 4;
	private static final ResourceLocation SLOW = ResourceLocation.fromNamespaceAndPath("aurapoints", "spore_sprout"), CRUST = ResourceLocation.fromNamespaceAndPath("aurapoints", "spore_crust");

	private enum Kind {
		BOUNCE, TRAP, TRIP, FEED, HEAL;

		final String id = name().toLowerCase(Locale.ROOT);
	}

	/** A mushroom on the ground. */
	private static final class Cap {
		final int id = ++nextId;
		final Kind kind;
		final ServerLevel level;
		final Vec3 at;
		final float yaw;
		final long born, until;
		final Map<Integer, Long> bounced = new HashMap<>();
		float heal;
		int food;

		Cap(Kind kind, ServerLevel level, Vec3 at, float yaw, long now, int ticks) {
			this.kind = kind;
			this.level = level;
			this.at = at;
			this.yaw = yaw;
			born = now;
			until = now + Math.max(20, ticks);
		}

		/** Root Network comes out here (loose healing caps don't count). */
		boolean exit() {
			return kind != Kind.HEAL;
		}
	}

	private static final class Ball {
		final int id = ++nextId;
		Vec3 at, v;
		int age;
		double wide = 1;
	}

	private static final class Cloud {
		final int id = ++nextId;
		Vec3 at;
		double radius;
		long until;
		final Map<UUID, Long> dosed = new HashMap<>();
	}

	private static final class Infection {
		final ServerPlayer owner;
		final LivingEntity e;
		final boolean duel;
		int stage, generation, caps;
		long until, worse, last = -100, sprouted, hijacked, tripping;
		/** Whom it goes for while hijacked or tripping. */
		LivingEntity prey;

		Infection(ServerPlayer owner, LivingEntity e) {
			this.owner = owner;
			this.e = e;
			duel = e instanceof ServerPlayer sp && Duel.isIn(sp);
		}
	}

	private static final class Crust {
		ServerPlayer wearer;
		float left, full, lastAmount;
		boolean thick, sneaking;
		long since, until, lastSneak, lastHit;
	}

	private static final class Root {
		Cap cap;
		Vec3 from, to;
		int t;
	}

	private static final class State {
		final ServerLevel level;
		final boolean duel;
		final Map<UUID, Infection> ill = new LinkedHashMap<>();
		/** The oldest first. */
		final List<Cap> caps = new ArrayList<>();
		final List<Ball> balls = new ArrayList<>();
		final List<Cloud> clouds = new ArrayList<>();
		final List<Crust> crusts = new ArrayList<>();
		Root root;
		double harvest;
		long decomposed = -100000;
		ShroomTitan titan;
		long titanSince, titanUntil, nextStomp;
		boolean stomped;

		State(ServerPlayer p) {
			level = p.serverLevel();
			duel = Duel.isIn(p);
		}

		boolean empty() {
			return ill.isEmpty() && caps.isEmpty() && balls.isEmpty() && clouds.isEmpty() && crusts.isEmpty() && root == null && titan == null;
		}

		long count(Kind kind) {
			return caps.stream().filter(c -> c.kind == kind).count();
		}
	}

	private static final Map<UUID, State> STATES = new HashMap<>();
	/** Mobs the spores lead around, for MobMixin. */
	private static final Map<UUID, Infection> STEERED = new HashMap<>();
	/** "caster wearer": who shook this caster's crust off, and until when it won't take again. */
	private static final Map<String, Long> REFUSED = new HashMap<>();
	private static int nextId;
	/** The infection's own small damage and the bursts: no healing caps for those. */
	private static boolean quiet;
	private static long soundTick;
	private static int soundCount;

	private static State state(ServerPlayer p) {
		return STATES.computeIfAbsent(p.getUUID(), k -> new State(p));
	}

	private static long now(ServerPlayer p) {
		return p.getServer() == null ? 0 : p.getServer().getTickCount();
	}

	private static void say(ServerPlayer p, String text, ChatFormatting color) {
		p.displayClientMessage(Component.literal(text).withStyle(color), true);
	}

	private static boolean no(ServerPlayer p, String why) {
		say(p, why, ChatFormatting.GRAY);
		return false;
	}

	private static void sound(ServerLevel level, Vec3 at, SoundEvent sound, float volume, float pitch) {
		level.playSound(null, at.x, at.y, at.z, sound, SoundSource.PLAYERS, volume, pitch * (0.95f + level.random.nextFloat() * 0.1f));
	}

	private static void spores(ServerLevel level, Vec3 at, int n, double spread) {
		AuraFx.particles(level, AuraFx.dust(GREEN, 1.0f), at.x, at.y, at.z, n, spread, spread, spread, 0);
		AuraFx.particles(level, ParticleTypes.SPORE_BLOSSOM_AIR, at.x, at.y, at.z, n / 2, spread, spread, spread, 0);
	}

	private static boolean has(ServerPlayer p, Ability a) {
		return p.getServer() != null && AuraAbilities.hasAbility(AuraState.get(p.getServer()).getOrCreate(p.getUUID()), a);
	}

	/** Who the spores take: an enemy they may harm. Never villagers, pets, golems somebody built, friends or anyone outside the fight. */
	private static boolean mayInfect(ServerPlayer p, LivingEntity e) {
		// party members never, whatever COMBO_PARTY_PROTECTION says
		return !(e instanceof ShroomTitan) && !(e instanceof ServerPlayer o && Allies.party(p, o)) && Summoner.mayHarm(p, e);
	}

	/** The spores' own damage: it shakes no healing caps loose. */
	private static void hurt(ServerPlayer p, LivingEntity e, float damage, boolean fresh) {
		quiet = true;
		try {
			if (fresh) e.invulnerableTime = 0;
			Handhelds.hurt(p, e, damage);
		} finally {
			quiet = false;
		}
	}

	// ---------------------------------------------------------------
	// Telling the clients
	// ---------------------------------------------------------------

	private static void tell(ServerPlayer p, Vec3 at, String text) {
		boolean self = false;
		for (ServerPlayer o : p.serverLevel().players()) {
			if (o != p && o.distanceToSqr(at) > SEEN * SEEN) continue;
			NetworkHandler.sendFx(o, FxPacket.SPORE, p.getId(), text);
			self |= o == p;
		}
		if (!self) NetworkHandler.sendFx(p, FxPacket.SPORE, p.getId(), text);
	}

	private static String xyz(Vec3 v) {
		return String.format(Locale.ROOT, "%.3f,%.3f,%.3f", v.x, v.y, v.z);
	}

	private static String num(double d) {
		return String.format(Locale.ROOT, "%.2f", d);
	}

	private static void show(ServerPlayer p, Cap c, long now) {
		tell(p, c.at, "cap," + c.id + "," + c.kind.id + "," + xyz(c.at) + "," + num(c.yaw) + "," + (c.until - now) + "," + (now - c.born));
	}

	private static void show(ServerPlayer p, Ball b) {
		tell(p, b.at, "ball," + b.id + "," + xyz(b.at) + "," + xyz(b.v) + "," + b.age + "," + num(b.wide));
	}

	private static void show(ServerPlayer p, Cloud c, long now) {
		tell(p, c.at, "cloud," + c.id + "," + xyz(c.at) + "," + num(c.radius) + "," + (c.until - now));
	}

	private static void show(Infection i, long now) {
		tell(i.owner, i.e.position(), "ill," + i.e.getId() + "," + i.stage + "," + Math.max(1, i.until - now) + "," + Math.max(0, i.sprouted - now) + "," + Math.max(0, i.tripping - now) + ","
				+ Math.max(0, i.hijacked - now));
	}

	private static void show(ServerPlayer p, Crust c, long now) {
		tell(p, c.wearer.position(), "crust," + c.wearer.getId() + "," + String.format(Locale.ROOT, "%.3f", Math.max(0.01, c.left / c.full)) + "," + (c.thick ? 1 : 0) + "," + (c.until - now));
	}

	/** {@code used}: burst, bitten or eaten, not just faded. */
	private static void hide(ServerPlayer p, Cap c, boolean used) {
		tell(p, c.at, "gone," + c.id + "," + (used ? 1 : 0));
	}

	// ---------------------------------------------------------------
	// The infection
	// ---------------------------------------------------------------

	/** A dose: takes hold, or makes it worse. False = nothing happened. */
	private static boolean infect(ServerPlayer p, State s, LivingEntity e, int stages, int generation) {
		if (!mayInfect(p, e)) return false;
		long now = now(p);
		Infection i = s.ill.get(e.getUUID());
		if (i == null) {
			if (s.ill.size() >= Math.max(1, AuraConfig.VERDANT_SPORE_INFECT_MAX)) return false;
			s.ill.put(e.getUUID(), i = new Infection(p, e));
			i.generation = generation;
		} else if (now - i.last < 5) return false;
		i.last = now;
		i.stage = Mth.clamp(i.stage + stages, 1, 3);
		i.generation = Math.min(i.generation, generation);
		i.until = Math.max(i.until, now + Math.max(20, AuraConfig.VERDANT_SPORE_INFECT_TICKS));
		i.worse = now + Math.max(1, AuraConfig.VERDANT_SPORE_STAGE_TICKS);
		if (now < i.sprouted) slow(i);
		took(i, now);
		return true;
	}

	private static void took(Infection i, long now) {
		show(i, now);
		ServerLevel level = (ServerLevel) i.e.level();
		spores(level, AuraFx.chest(i.e), 6 + 3 * i.stage, 0.3);
		// a cloud over a crowd: three of them are enough to hear
		if (soundTick != now) {
			soundTick = now;
			soundCount = 0;
		}
		if (soundCount++ < 3) sound(level, i.e.position(), AuraSounds.SPORE_INFECT.value(), 0.5f, 0.92f + 0.08f * i.stage);
	}

	/** One tick of an infection; false = it is over. */
	private static boolean tick(ServerPlayer p, State s, Infection i, long now) {
		LivingEntity e = i.e;
		if (!e.isAlive() || e.isRemoved() || e.level() != s.level || e instanceof ServerPlayer sp && Duel.isIn(sp) != i.duel) return false;
		// a friend by now, watching from the stands ...
		if (now % 20 == 0 && !mayInfect(p, e)) return false;
		boolean led = now < i.hijacked;
		if (now >= i.until && now >= i.sprouted && !led) return false;
		if (now >= i.worse) {
			i.worse = now + Math.max(1, AuraConfig.VERDANT_SPORE_STAGE_TICKS);
			if (i.stage < 3) {
				i.stage++;
				if (now < i.sprouted) slow(i);
				took(i, now);
			}
		}
		// one that fights for you is left alone meanwhile
		if (!led && (now + e.getId()) % Math.max(5, AuraConfig.VERDANT_SPORE_DOT_EVERY_TICKS) == 0) {
			quiet = true;
			try {
				Blood.hurtQuietly(p, e, AuraConfig.VERDANT_SPORE_DOT + (i.stage - 1) * AuraConfig.VERDANT_SPORE_DOT_STAGE);
			} finally {
				quiet = false;
			}
			// dead of it: onDeath has dealt with the infection
			if (s.ill.get(e.getUUID()) != i) return true;
		}
		if (i.sprouted != 0 && now >= i.sprouted) {
			i.sprouted = 0;
			unslow(e, SLOW);
		}
		if (STEERED.get(e.getUUID()) == i) steer(i, now);
		return true;
	}

	/** Cured, however it ended: nothing of it stays on them. */
	private static void end(Infection i, boolean tell) {
		unslow(i.e, SLOW);
		if (STEERED.remove(i.e.getUUID(), i)) letGo(i);
		i.hijacked = i.tripping = i.sprouted = 0;
		if (tell) tell(i.owner, i.e.position(), "ill," + i.e.getId() + ",0,0,0,0,0");
	}

	private static void cure(State s, LivingEntity e) {
		Infection i = s.ill.remove(e.getUUID());
		if (i != null) end(i, true);
	}

	/** Every infection on them, whoever's it is (Purify, a new round). */
	public static boolean purify(LivingEntity e) {
		boolean any = false;
		for (State s : new ArrayList<>(STATES.values())) {
			if (!s.ill.containsKey(e.getUUID())) continue;
			cure(s, e);
			any = true;
		}
		return any;
	}

	private static void unslow(LivingEntity e, ResourceLocation id) {
		AttributeInstance speed = e.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) speed.removeModifier(id);
	}

	private static void slow(LivingEntity e, ResourceLocation id, double by) {
		AttributeInstance speed = e.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) speed.addOrUpdateTransientModifier(new AttributeModifier(id, -Mth.clamp(by, 0, 0.9), AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
	}

	private static void slow(Infection i) {
		if (!TimeScale.isBoss(i.e)) slow(i.e, SLOW, AuraConfig.VERDANT_SPORE_SPROUT_SLOW + (i.stage - 1) * AuraConfig.VERDANT_SPORE_SPROUT_SLOW_STAGE);
	}

	/** LivingDeathEvent: Contagion for the infected, Decomposer for the killer. */
	public static void onDeath(LivingEntity dead, DamageSource source) {
		if (!(dead.level() instanceof ServerLevel level) || dead instanceof ShroomTitan) return;
		for (State s : new ArrayList<>(STATES.values())) {
			Infection i = s.ill.remove(dead.getUUID());
			if (i == null) continue;
			end(i, true);
			spread(i.owner, s, level, i);
		}
		if (source.getEntity() instanceof ServerPlayer k && k != dead && k.isAlive() && dead.level() == k.level() && has(k, Ability.DECOMPOSER)) decompose(k, level, dead);
	}

	/** Contagion: few at a time, only the healthy, and not for ever (a mob farm would keep itself going). */
	private static void spread(ServerPlayer p, State s, ServerLevel level, Infection from) {
		if (p.isRemoved() || !p.isAlive() || p.level() != level || !has(p, Ability.CONTAGION) || from.generation >= AuraConfig.VERDANT_SPORE_CONTAGION_GENERATIONS) return;
		Vec3 c = AuraFx.chest(from.e);
		double r = Math.max(0.5, AuraConfig.VERDANT_SPORE_CONTAGION_RADIUS);
		List<LivingEntity> near = level.getEntitiesOfClass(LivingEntity.class, new AABB(c, c).inflate(r),
				e -> e != from.e && !s.ill.containsKey(e.getUUID()) && AuraFx.chest(e).distanceToSqr(c) <= r * r && mayInfect(p, e));
		near.sort(Comparator.comparingDouble(e -> e.distanceToSqr(c)));
		int left = Math.max(0, AuraConfig.VERDANT_SPORE_CONTAGION_MAX);
		for (LivingEntity e : near) {
			if (left <= 0) break;
			if (infect(p, s, e, Math.max(1, from.stage - 1), from.generation + 1)) left--;
		}
		spores(level, c, 24, 0.7);
		sound(level, c, AuraSounds.SPORE_PUFF.value(), 0.6f, 1.15f);
	}

	private static void decompose(ServerPlayer p, ServerLevel level, LivingEntity dead) {
		State s = state(p);
		long now = now(p);
		if (s.level != level || now - s.decomposed < Math.max(0, AuraConfig.VERDANT_SPORE_DECOMPOSER_EVERY_TICKS) || s.count(Kind.FEED) >= Math.max(0, AuraConfig.VERDANT_SPORE_DECOMPOSER_MAX)) return;
		Vec3 at = ground(level, p, dead.position().add(0, 0.4, 0), 6);
		if (at == null) return;
		s.decomposed = now;
		Cap c = new Cap(Kind.FEED, level, at, level.random.nextFloat() * 360, now, AuraConfig.VERDANT_SPORE_DECOMPOSER_TICKS);
		c.heal = AuraConfig.VERDANT_SPORE_DECOMPOSER_HEAL;
		c.food = AuraConfig.VERDANT_SPORE_DECOMPOSER_FOOD;
		s.caps.add(c);
		show(p, c, now);
		sound(level, at, AuraSounds.SPORE_SPROUT.value(), 0.5f, 1.1f);
	}

	/** A hit by a player (AuraPoints.applyAttackerBonuses): off somebody with mushrooms on them it shakes a healing cap loose. */
	public static void onHit(ServerPlayer attacker, LivingEntity victim, float amount) {
		if (quiet || amount <= 0 || STATES.isEmpty()) return;
		long now = now(attacker);
		for (State s : STATES.values()) {
			Infection i = s.ill.get(victim.getUUID());
			if (i == null || i.caps <= 0 || now >= i.sprouted || attacker != i.owner && !Light.friend(i.owner, attacker)) continue;
			if (s.count(Kind.HEAL) >= Math.max(0, AuraConfig.VERDANT_SPORE_SPROUT_CAP_MAX) || !AuraFx.ready(attacker, "sporecap", 5)) return;
			Vec3 mid = victim.position().add(0, 0.4, 0);
			double turn = s.level.random.nextDouble() * Math.PI * 2, far = 0.7 + victim.getBbWidth() / 2;
			Vec3 to = mid.add(Math.cos(turn) * far, 0, Math.sin(turn) * far);
			Vec3 at = ground(s.level, i.owner, Flash.sees(s.level, i.owner, mid, to) ? to : mid, 5);
			if (at == null) return;
			i.caps--;
			Cap c = new Cap(Kind.HEAL, s.level, at, s.level.random.nextFloat() * 360, now, AuraConfig.VERDANT_SPORE_SPROUT_CAP_TICKS);
			c.heal = AuraConfig.VERDANT_SPORE_SPROUT_CAP_HEAL;
			s.caps.add(c);
			show(i.owner, c, now);
			return;
		}
	}

	// ---------------------------------------------------------------
	// Leading mobs around: Hijack and Bad Trip
	// ---------------------------------------------------------------

	/** MobMixin: hijacked or tripping, whatever its own mind says. */
	public static boolean isSteered(Mob m) {
		return !STEERED.isEmpty() && STEERED.containsKey(m.getUUID());
	}

	/** MobMixin: it only goes for whom the spores show it. */
	public static boolean refusesTarget(Mob m, LivingEntity target) {
		if (STEERED.isEmpty() || m.level().isClientSide()) return false;
		Infection i = STEERED.get(m.getUUID());
		return i != null && i.prey != target;
	}

	/** AuraPoints: a hijacked mob does nothing to its own side, whatever it hits them with. */
	public static boolean ownSide(LivingEntity victim, DamageSource source) {
		if (STEERED.isEmpty() || !(source.getEntity() instanceof Mob m)) return false;
		Infection i = STEERED.get(m.getUUID());
		if (i == null || i.hijacked <= now(i.owner) || victim == i.prey) return false;
		// a creeper's blast reaches everybody round it: nobody who may not be infected, no player outside a fight
		if (m instanceof Creeper && (!mayInfect(i.owner, victim) || victim instanceof Player && !Allies.pvpFight(i.owner))) return true;
		return victim == i.owner || Light.friend(i.owner, victim) || victim instanceof ShroomTitan t && riderOf(t) == i.owner || Summoner.ownerOf(victim) == i.owner;
	}

	private static void steer(Infection i, long now) {
		Mob m = (Mob) i.e;
		boolean hijack = now < i.hijacked;
		if (!hijack && now >= i.tripping) {
			STEERED.remove(m.getUUID(), i);
			letGo(i);
			show(i, now);
			return;
		}
		boolean stale = i.prey == null || !i.prey.isAlive() || i.prey.isRemoved() || i.prey.level() != m.level() || i.prey.distanceToSqr(m) > 24 * 24;
		if (stale) i.prey = null;
		// a hijacked one ends the fight it is in, a tripping one always turns to whoever is closest now
		if ((stale || !hijack) && (now + m.getId()) % 5 == 0) {
			LivingEntity next = hijack ? foe(i, m) : closest(m);
			if (next != null) i.prey = next;
		}
		if (m.getTarget() != i.prey) m.setTarget(i.prey);
		if (m.getBrain().checkMemory(MemoryModuleType.ATTACK_TARGET, MemoryStatus.REGISTERED)) {
			if (i.prey == null) m.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
			else m.getBrain().setMemory(MemoryModuleType.ATTACK_TARGET, i.prey);
		}
		// nobody to fight: it comes along
		if (hijack && i.prey == null && now % 20 == 0 && m.distanceToSqr(i.owner) > 5 * 5) m.getNavigation().moveTo(i.owner, 1.1);
		if (now % 6 == 0) spores((ServerLevel) m.level(), m.getEyePosition().add(0, 0.3, 0), 2, 0.2);
	}

	/** CreeperTimeMixin: a hijacked creeper goes off as usual, but breaks no blocks. */
	public static boolean tamesBlast(Creeper c) {
		Infection i = STEERED.get(c.getUUID());
		return i != null && i.hijacked > now(i.owner);
	}

	private static void letGo(Infection i) {
		i.prey = null;
		if (i.e instanceof Creeper c) c.setSwellDir(-1);
		if (i.e instanceof Mob m && m.isAlive()) {
			m.setTarget(null);
			if (m.getBrain().checkMemory(MemoryModuleType.ATTACK_TARGET, MemoryStatus.REGISTERED)) m.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
		}
	}

	/** Whom a hijacked mob fights: monsters, whoever is after you, whoever you are fighting or infected; never an uninvolved player. */
	private static LivingEntity foe(Infection i, Mob m) {
		ServerPlayer p = i.owner;
		State s = STATES.get(p.getUUID());
		boolean fight = Allies.pvpFight(p);
		return m.level().getEntitiesOfClass(LivingEntity.class, m.getBoundingBox().inflate(16, 8, 16), e -> {
			if (e == m || !mayInfect(p, e)) return false;
			Infection same = STEERED.get(e.getUUID());
			if (same != null && same.owner == p && same.hijacked > now(p)) return false;
			if (s != null && s.ill.containsKey(e.getUUID()) || e instanceof Enemy) return true;
			if (e instanceof Mob o) return o.getTarget() == p || o.getTarget() instanceof Player f && Light.friend(p, f);
			return fight || p.getLastHurtByMob() == e && p.tickCount - p.getLastHurtByMobTimestamp() < 200 || p.getLastHurtMob() == e && p.tickCount - p.getLastHurtMobTimestamp() < 200;
		}).stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(m) * (m.getSensing().hasLineOfSight(e) ? 1 : 4))).orElse(null);
	}

	/** Whom a tripping mob goes for: the nearest monster or player in sight, whoever's side they are on. */
	private static LivingEntity closest(Mob m) {
		return m.level().getEntitiesOfClass(LivingEntity.class, m.getBoundingBox().inflate(12, 6, 12), e -> {
			if (e == m || !e.isAlive() || !e.canBeSeenAsEnemy() || !(e instanceof Enemy || e instanceof ServerPlayer || e instanceof TrainingDummy)) return false;
			if (e instanceof ServerPlayer sp && Arena.in(sp) && Arena.blocksDamage(sp, m.damageSources().mobAttack(m))) return false;
			return m.getSensing().hasLineOfSight(e);
		}).stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(m))).orElse(null);
	}

	private static boolean canLead(LivingEntity e) {
		return e instanceof Mob && !(e instanceof ArenaNpc) && !TimeScale.isBoss(e);
	}

	static boolean hijack(ServerPlayer p, long now) {
		if (!AuraAbilities.checkCooldown(p, Ability.HIJACK, Ability.HIJACK.cooldownTicks(), now)) return false;
		State s = STATES.get(p.getUUID());
		if (s == null || s.ill.isEmpty()) return no(p, "Nobody is infected.");
		Infection i = aimed(p, s, Math.max(4, AuraConfig.VERDANT_SPORE_HIJACK_RANGE));
		if (i == null) return no(p, "Look at somebody you infected.");
		LivingEntity e = i.e;
		if (TimeScale.isBoss(e)) return no(p, "Too mighty for the spores.");
		if (e instanceof ServerPlayer victim) {
			int ticks = Math.max(1, AuraConfig.VERDANT_SPORE_HIJACK_PLAYER_TICKS);
			i.hijacked = now + ticks;
			Stun.breakHolds(victim);
			NetworkHandler.sendFx(victim, FxPacket.SPORE, p.getId(), "stumble," + ticks);
			say(victim, "Your legs won't listen!", ChatFormatting.DARK_GREEN);
		} else {
			if (!canLead(e) || !(e instanceof TrainingDummy) && e.getAttribute(Attributes.ATTACK_DAMAGE) == null) return no(p, "That one can't fight.");
			Infection other = STEERED.put(e.getUUID(), i);
			if (other != null && other != i) other.hijacked = other.tripping = 0;
			i.hijacked = now + Math.max(20, AuraConfig.VERDANT_SPORE_HIJACK_TICKS + (i.stage - 1) * AuraConfig.VERDANT_SPORE_HIJACK_STAGE_TICKS);
			i.tripping = 0;
			i.until = Math.max(i.until, i.hijacked);
			i.prey = foe(i, (Mob) e);
			steer(i, now);
		}
		show(i, now);
		spores(s.level, e.getEyePosition(), 20, 0.35);
		sound(s.level, e.position(), AuraSounds.SPORE_HIJACK.value(), 0.9f, 1.0f);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_SPORE, 3);
		AuraAbilities.startCooldown(p, Ability.HIJACK, AuraConfig.VERDANT_SPORE_HIJACK_COOLDOWN_TICKS, now);
		return true;
	}

	/** How far off the crosshair this body is, or -1: behind, too far or out of sight. */
	private static double miss(ServerPlayer p, LivingEntity e, double range) {
		Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
		double along = AuraFx.chest(e).subtract(eye).dot(look);
		if (!e.isAlive() || along < 0 || along > range) return -1;
		Vec3 at = eye.add(look.scale(along));
		Vec3 body = new Vec3(e.getX(), Mth.clamp(at.y, e.getY(), e.getY() + e.getBbHeight()), e.getZ());
		if (!Flash.sees(p.serverLevel(), p, eye, AuraFx.chest(e)) && !Flash.sees(p.serverLevel(), p, eye, e.getEyePosition())) return -1;
		return Math.max(0, at.distanceTo(body) - e.getBbWidth() / 2);
	}

	/** The infected one nearest the crosshair, in plain sight. */
	private static Infection aimed(ServerPlayer p, State s, double range) {
		Infection best = null;
		double off = 1.2;
		for (Infection i : s.ill.values()) {
			double miss = miss(p, i.e, range);
			if (miss < 0 || miss >= off) continue;
			best = i;
			off = miss;
		}
		return best;
	}

	// ---------------------------------------------------------------
	// Key 1: Puffball, Bounce Cap, Root Network
	// ---------------------------------------------------------------

	static boolean puffball(ServerPlayer p, long now) {
		if (!AuraAbilities.checkCooldown(p, Ability.PUFFBALL, Ability.PUFFBALL.cooldownTicks(), now)) return false;
		State s = state(p);
		Vec3 hand = Light.pointingHand(p), eye = p.getEyePosition(), aim = Handhelds.aim(p, 40);
		if (eye.distanceTo(aim) < 1.5 || !Flash.sees(s.level, p, eye, hand)) hand = eye;
		Vec3 to = aim.subtract(hand), dir = to.lengthSqr() < 0.01 ? p.getLookAngle() : to.normalize();
		Ball b = new Ball();
		b.at = hand;
		// lobbed: a little up, so that it comes down about where you aim
		double speed = Mth.clamp(AuraConfig.VERDANT_SPORE_PUFF_SPEED, 0.2, 4);
		b.v = dir.scale(speed).add(0, Math.min(0.45, to.length() / speed * GRAVITY / 2), 0);
		s.balls.add(b);
		show(p, b);
		sound(s.level, hand, AuraSounds.SPORE_PUFF.value(), 0.35f, 1.3f);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_SPORE, 0);
		AuraAbilities.startCooldown(p, Ability.PUFFBALL, AuraConfig.VERDANT_SPORE_PUFF_COOLDOWN_TICKS, now);
		return true;
	}

	/** Spore Rain only counts for a puffball thrown in the air. */
	static boolean airborne(ServerPlayer p) {
		return !p.onGround() && !p.isInWater() && !p.isPassenger() && !p.getAbilities().flying;
	}

	/** Spore Rain: the ball that just left the hand makes a wider cloud. */
	static void rain(ServerPlayer p, double power) {
		State s = STATES.get(p.getUUID());
		if (s == null || s.balls.isEmpty()) return;
		Ball b = s.balls.get(s.balls.size() - 1);
		b.wide = 1 + Mth.clamp(power, 0, 3);
		show(p, b);
	}

	/** One tick of a puffball; false = it burst (or got lost). */
	private static boolean fly(ServerPlayer p, State s, Ball b, long now) {
		if (++b.age > MAX_FLIGHT || b.at.y < s.level.getMinBuildHeight() - 16 || !s.level.isLoaded(BlockPos.containing(b.at))) return false;
		b.v = b.v.add(0, -GRAVITY, 0);
		Vec3 to = b.at.add(b.v);
		BlockHitResult wall = s.level.clip(new ClipContext(b.at, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		if (wall.getType() != HitResult.Type.MISS) to = wall.getLocation();
		var struck = ProjectileUtil.getEntityHitResult(s.level, p, b.at, to, new AABB(b.at, to).inflate(1), e -> e instanceof LivingEntity && Handhelds.enemy(p, e), 0.35f);
		if (struck != null) to = struck.getLocation();
		else if (wall.getType() == HitResult.Type.MISS) {
			b.at = to;
			return true;
		}
		// just off the wall, so the cloud doesn't sit in it
		b.at = struck != null ? to : to.add(Vec3.atLowerCornerOf(wall.getDirection().getNormal()).scale(0.25));
		double r = Math.max(0.5, AuraConfig.VERDANT_SPORE_CLOUD_RADIUS) * b.wide;
		for (LivingEntity e : near(p, s.level, b.at, r)) {
			HitOrigin.mark(e, b.at);
			hurt(p, e, AuraConfig.VERDANT_SPORE_PUFF_DAMAGE, false);
		}
		cloud(p, s, b.at, r, AuraConfig.VERDANT_SPORE_CLOUD_TICKS, now);
		sound(s.level, b.at, AuraSounds.SPORE_PUFF.value(), 1.0f, b.wide > 1 ? 0.85f : 1.0f);
		return false;
	}

	/** Everyone the spores may take around a place, not through walls. */
	private static List<LivingEntity> near(ServerPlayer p, ServerLevel level, Vec3 at, double r) {
		return level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(r), e -> e.getBoundingBox().distanceToSqr(at) <= r * r && mayInfect(p, e)
				&& (Flash.sees(level, p, at, AuraFx.chest(e)) || Flash.sees(level, p, at, e.getEyePosition())));
	}

	private static void cloud(ServerPlayer p, State s, Vec3 at, double r, int ticks, long now) {
		Cloud c = new Cloud();
		c.at = at;
		c.radius = r;
		c.until = now + Math.max(5, ticks);
		s.clouds.add(c);
		show(p, c, now);
		tick(p, s, c, now);
	}

	private static void tick(ServerPlayer p, State s, Cloud c, long now) {
		for (LivingEntity e : near(p, s.level, c.at, c.radius)) {
			if (c.dosed.getOrDefault(e.getUUID(), 0L) > now) continue;
			c.dosed.put(e.getUUID(), now + Math.max(5, AuraConfig.VERDANT_SPORE_CLOUD_EVERY_TICKS));
			infect(p, s, e, 1, 0);
		}
	}

	/** Where a mushroom goes that you plant: the ground you look at, or below where you look. */
	private static Vec3 plot(ServerPlayer p) {
		Vec3 eye = p.getEyePosition(), end = eye.add(p.getLookAngle().scale(Math.max(2, AuraConfig.VERDANT_SPORE_PLANT_RANGE)));
		BlockHitResult hit = p.serverLevel().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		if (hit.getType() != HitResult.Type.MISS) {
			if (hit.getDirection() == Direction.UP) return Flash.sameGround(p, hit.getLocation()) ? hit.getLocation() : null;
			end = hit.getLocation().add(Vec3.atLowerCornerOf(hit.getDirection().getNormal()).scale(0.4));
		}
		Vec3 at = ground(p.serverLevel(), p, end, 5);
		return at != null && Flash.sameGround(p, at) ? at : null;
	}

	/** The ground below, or null. */
	private static Vec3 ground(ServerLevel level, ServerPlayer p, Vec3 from, double deep) {
		BlockHitResult hit = level.clip(new ClipContext(from, from.add(0, -deep, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		return hit.getType() == HitResult.Type.MISS || hit.isInside() ? null : hit.getLocation();
	}

	private static void plant(ServerPlayer p, State s, Kind kind, Vec3 at, int ticks, int max, long now) {
		while (s.count(kind) >= Math.max(1, max)) {
			Cap old = s.caps.stream().filter(c -> c.kind == kind).findFirst().orElseThrow();
			s.caps.remove(old);
			hide(p, old, false);
		}
		Cap c = new Cap(kind, s.level, at, 180 - p.getYRot(), now, ticks);
		s.caps.add(c);
		show(p, c, now);
	}

	static boolean bounceCap(ServerPlayer p, long now) {
		if (!AuraAbilities.checkCooldown(p, Ability.PUFFBALL, Ability.PUFFBALL.cooldownTicks(), now)) return false;
		Vec3 at = plot(p);
		if (at == null) return no(p, "No ground there.");
		State s = state(p);
		plant(p, s, Kind.BOUNCE, at, AuraConfig.VERDANT_SPORE_BOUNCE_TICKS, AuraConfig.VERDANT_SPORE_BOUNCE_MAX, now);
		sound(s.level, at, AuraSounds.SPORE_SPROUT.value(), 0.6f, 0.9f);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_SPORE, 1);
		AuraAbilities.startCooldown(p, Ability.PUFFBALL, AuraConfig.VERDANT_SPORE_BOUNCE_COOLDOWN_TICKS, now);
		return true;
	}

	private static void tickBounce(ServerPlayer p, State s, Cap c, long now) {
		if (now - c.born < 6) return;
		AABB top = new AABB(c.at.x - 0.6, c.at.y, c.at.z - 0.6, c.at.x + 0.6, c.at.y + 0.85, c.at.z + 0.6);
		for (LivingEntity e : s.level.getEntitiesOfClass(LivingEntity.class, top, e -> e.isAlive() && !e.isSpectator() && !e.isPassenger() && !(e instanceof ArmorStand) && !(e instanceof ArenaNpc)
				&& !(e instanceof ShroomTitan) && !TimeScale.isBoss(e) && !(e instanceof Player pl && (pl.isShiftKeyDown() || pl.getAbilities().flying)))) {
			if (c.bounced.getOrDefault(e.getId(), 0L) > now || e.getDeltaMovement().y > 0.15 || e instanceof ServerPlayer sp && (rooting(sp) || Duel.holdsStill(sp))) continue;
			c.bounced.put(e.getId(), now + 14);
			e.fallDistance = 0;
			tell(p, c.at, "used," + c.id);
			sound(s.level, c.at, AuraSounds.SPORE_BOUNCE.value(), 1.0f, 1.0f);
			if (mayInfect(p, e)) infect(p, s, e, 1, 0);
			// they leave when the cap comes back up
			AuraFx.later(p.getServer(), 2, () -> {
				if (!e.isAlive() || e.isRemoved() || e.level() != c.level || e.position().distanceToSqr(c.at) > 9) return;
				Vec3 v = e.getDeltaMovement();
				e.setDeltaMovement(v.x, Mth.clamp(AuraConfig.VERDANT_SPORE_BOUNCE_POWER, 0.1, 4), v.z);
				e.hasImpulse = true;
				e.hurtMarked = true;
				e.fallDistance = 0;
				if (e instanceof ServerPlayer sp && (sp == p || Light.friend(p, sp))) Earth.safeFall(sp);
			});
		}
	}

	/** LivingFallEvent: whoever comes down on a Bounce Cap takes nothing. */
	public static boolean catches(LivingEntity e) {
		for (State s : STATES.values()) for (Cap c : s.caps) {
			if (c.kind == Kind.BOUNCE && c.level == e.level() && Math.abs(e.getX() - c.at.x) < 0.95 && Math.abs(e.getZ() - c.at.z) < 0.95 && Math.abs(e.getY() - c.at.y) < 1.3) return true;
		}
		return false;
	}

	static boolean rootNetwork(ServerPlayer p, long now) {
		if (!AuraAbilities.checkCooldown(p, Ability.PUFFBALL, Ability.PUFFBALL.cooldownTicks(), now)) return false;
		State s = state(p);
		if (s.root != null) return false;
		if (p.isPassenger()) return no(p, "Not from up here.");
		if (ground(s.level, p, p.position().add(0, 0.3, 0), 1.5) == null) return no(p, "You need ground under your feet.");
		double range = Math.max(4, AuraConfig.VERDANT_SPORE_ROOT_RANGE);
		List<Cap> ways = new ArrayList<>();
		for (Cap c : s.caps) if (c.exit() && c.at.distanceToSqr(p.position()) <= range * range && c.at.distanceToSqr(p.position()) > 1.6 * 1.6 && s.level.isLoaded(BlockPos.containing(c.at))) ways.add(c);
		if (ways.isEmpty()) return no(p, s.caps.stream().anyMatch(Cap::exit) ? "No mushroom of yours in reach." : "You have no mushroom out.");
		Cap c = ways.get(Flash.nearest(p.getEyePosition(), p.getLookAngle(), ways.stream().map(w -> w.at).toList()));
		Vec3 to = exit(p, c);
		if (to == null) return no(p, "No room at that mushroom.");
		Root r = s.root = new Root();
		r.cap = c;
		r.from = p.position();
		r.to = to;
		tell(p, p.position(), "root,in," + sink() + "," + xyz(to));
		spores(s.level, p.position(), 14, 0.4);
		sound(s.level, p.position(), AuraSounds.SPORE_ROOT_IN.value(), 0.9f, 1.0f);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_SPORE, 2);
		AuraAbilities.startCooldown(p, Ability.PUFFBALL, AuraConfig.VERDANT_SPORE_ROOT_COOLDOWN_TICKS, now);
		return true;
	}

	private static int sink() {
		return Math.max(1, AuraConfig.VERDANT_SPORE_ROOT_SINK_TICKS);
	}

	/** Where you come out: next to the mushroom, with room to stand, on ground, never past a wall or out of the ring; null = nowhere. */
	private static Vec3 exit(ServerPlayer p, Cap c) {
		Vec3 at = c.at.add(0, 0.4, 0);
		for (double far : new double[]{0.95, 0.6, 1.4, 0}) for (int i = 0; i < 8; i++) {
			Vec3 feet = ground(c.level, p, at.add(new Vec3(far, 0.7, 0).yRot(i * Mth.PI / 4)), 1.6);
			if (feet != null && Flash.stand(p, at, feet.add(0, 0.02, 0))) return feet.add(0, 0.02, 0);
			if (far == 0) break;
		}
		return null;
	}

	private static boolean rooting(ServerPlayer p) {
		State s = STATES.get(p.getUUID());
		return s != null && s.root != null;
	}

	private static void tickRoot(ServerPlayer p, State s, long now) {
		Root r = s.root;
		// ridden off, thrown away
		if (p.isPassenger() || p.position().distanceToSqr(r.from) > 9) {
			breakRoot(p, s);
			return;
		}
		p.setDeltaMovement(Vec3.ZERO);
		p.fallDistance = 0;
		if (++r.t < sink()) return;
		s.root = null;
		// the place may have changed on the way down
		if (!Flash.stand(p, r.to.add(0, 0.5, 0), r.to)) {
			Vec3 other = s.caps.contains(r.cap) ? exit(p, r.cap) : null;
			if (other == null) {
				tell(p, p.position(), "root,off,0," + xyz(r.to));
				no(p, "The way out is blocked.");
				return;
			}
			r.to = other;
		}
		Flash.move(p, r.to, p.getYRot(), p.getXRot());
		r.cap.bounced.put(p.getId(), now + 30);
		tell(p, r.to, "root,out," + RISE + "," + xyz(r.to));
		if (s.caps.contains(r.cap) && r.cap.kind != Kind.TRAP) tell(p, r.cap.at, "used," + r.cap.id);
		spores(s.level, r.to, 20, 0.4);
		sound(s.level, r.to, AuraSounds.SPORE_ROOT_OUT.value(), 1.0f, 1.0f);
	}

	private static void breakRoot(ServerPlayer p, State s) {
		if (s.root == null) return;
		tell(p, p.position(), "root,off,0," + xyz(s.root.to));
		s.root = null;
	}

	/** Stunned, frozen or hijacked: the ground lets you go again. */
	static void breakHolds(ServerPlayer p) {
		State s = STATES.get(p.getUUID());
		if (s != null) breakRoot(p, s);
	}

	// ---------------------------------------------------------------
	// Key 2: Sprout, Pop (Hijack is above)
	// ---------------------------------------------------------------

	private static List<Infection> within(ServerPlayer p, State s, double range) {
		List<Infection> out = new ArrayList<>();
		if (s != null) for (Infection i : s.ill.values()) if (i.e.isAlive() && i.e.level() == p.level() && i.e.distanceToSqr(p) <= range * range) out.add(i);
		return out;
	}

	static boolean sprout(ServerPlayer p, long now) {
		if (!AuraAbilities.checkCooldown(p, Ability.HIJACK, Ability.HIJACK.cooldownTicks(), now)) return false;
		State s = STATES.get(p.getUUID());
		List<Infection> all = within(p, s, Math.max(4, AuraConfig.VERDANT_SPORE_SPROUT_RANGE));
		if (all.isEmpty()) return no(p, "Nobody infected is near.");
		for (Infection i : all) {
			i.sprouted = now + Math.max(20, AuraConfig.VERDANT_SPORE_SPROUT_TICKS);
			i.caps = Math.max(0, AuraConfig.VERDANT_SPORE_SPROUT_CAPS);
			slow(i);
			show(i, now);
			spores(s.level, AuraFx.chest(i.e), 10, 0.35);
			if (all.size() <= 4) sound(s.level, i.e.position(), AuraSounds.SPORE_SPROUT.value(), 0.9f, 1.0f);
		}
		if (all.size() > 4) sound(s.level, p.position(), AuraSounds.SPORE_SPROUT.value(), 1.0f, 0.95f);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_SPORE, 4);
		AuraAbilities.startCooldown(p, Ability.HIJACK, AuraConfig.VERDANT_SPORE_SPROUT_COOLDOWN_TICKS, now);
		return true;
	}

	/** Pop: they burst one after the other, a moment after the key (so the chain that made it bigger is known). */
	static boolean pop(ServerPlayer p, long now) {
		if (!AuraAbilities.checkCooldown(p, Ability.HIJACK, Ability.HIJACK.cooldownTicks(), now)) return false;
		State s = STATES.get(p.getUUID());
		List<Infection> all = within(p, s, Math.max(4, AuraConfig.VERDANT_SPORE_POP_RANGE));
		if (all.isEmpty()) return no(p, "Nobody infected is near.");
		s.harvest = 0;
		all.sort(Comparator.comparingDouble(i -> i.e.distanceToSqr(p)));
		for (int n = 0; n < all.size(); n++) {
			Infection i = all.get(n);
			boolean loud = n < 4;
			AuraFx.later(p.getServer(), 1 + n, () -> {
				if (s.ill.get(i.e.getUUID()) == i) tell(p, i.e.position(), "pop," + i.e.getId() + "," + i.stage);
			});
			AuraFx.later(p.getServer(), 1 + SWELL + n, () -> burst(p, s, i, loud));
		}
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_SPORE, 5);
		AuraAbilities.startCooldown(p, Ability.HIJACK, AuraConfig.VERDANT_SPORE_POP_COOLDOWN_TICKS, now);
		return true;
	}

	/** Harvest: the Pop under way hits harder. */
	static void harvest(ServerPlayer p, double bonus) {
		State s = STATES.get(p.getUUID());
		if (s != null) s.harvest = Math.max(0, bonus);
	}

	private static void burst(ServerPlayer p, State s, Infection i, boolean loud) {
		// dropped, cured or dead in between
		if (STATES.get(p.getUUID()) != s || s.ill.get(i.e.getUUID()) != i || !i.e.isAlive() || p.isRemoved() || !mayInfect(p, i.e)) return;
		int stage = i.stage;
		Vec3 c = AuraFx.chest(i.e);
		// it dies infected (Contagion counts), or it has it behind it
		hurt(p, i.e, (float) ((AuraConfig.VERDANT_SPORE_POP_DAMAGE + (stage - 1) * AuraConfig.VERDANT_SPORE_POP_DAMAGE_STAGE) * (1 + s.harvest)), true);
		if (s.ill.get(i.e.getUUID()) == i) cure(s, i.e);
		spores(s.level, c, 16 + 10 * stage, 0.5);
		AuraFx.particles(s.level, ParticleTypes.POOF, c.x, c.y, c.z, 3 + 2 * stage, 0.3, 0.3, 0.3, 0.05);
		if (loud) sound(s.level, c, AuraSounds.SPORE_POP.value(), stage == 1 ? 0.6f : stage == 2 ? 0.8f : 1.0f, stage == 1 ? 1.12f : stage == 2 ? 1.0f : 0.9f);
	}

	// ---------------------------------------------------------------
	// Key 3: Trap Cap, Bad Trip, Overgrown
	// ---------------------------------------------------------------

	static boolean trapCap(ServerPlayer p, long now) {
		if (!AuraAbilities.checkCooldown(p, Ability.TRAP_CAP, Ability.TRAP_CAP.cooldownTicks(), now)) return false;
		Vec3 at = plot(p);
		if (at == null) return no(p, "No ground there.");
		plant(p, state(p), Kind.TRAP, at, AuraConfig.VERDANT_SPORE_TRAP_TICKS, AuraConfig.VERDANT_SPORE_TRAP_MAX, now);
		// only for you, or it gives the place away
		p.playNotifySound(AuraSounds.SPORE_SPROUT.value(), SoundSource.PLAYERS, 0.4f, 1.0f);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_SPORE, 6);
		AuraAbilities.startCooldown(p, Ability.TRAP_CAP, AuraConfig.VERDANT_SPORE_TRAP_COOLDOWN_TICKS, now);
		return true;
	}

	/** True = it went off and is gone. */
	private static boolean tickTrap(ServerPlayer p, State s, Cap c, long now) {
		if (now - c.born < Math.max(0, AuraConfig.VERDANT_SPORE_TRAP_ARM_TICKS)) return false;
		Vec3 at = c.at.add(0, 0.4, 0);
		if (near(p, s.level, at, Math.max(0.5, AuraConfig.VERDANT_SPORE_TRAP_TRIGGER)).isEmpty()) return false;
		for (LivingEntity e : near(p, s.level, at, Math.max(0.5, AuraConfig.VERDANT_SPORE_TRAP_RADIUS))) {
			HitOrigin.mark(e, at);
			infect(p, s, e, Math.max(1, AuraConfig.VERDANT_SPORE_TRAP_STAGES), 0);
			hurt(p, e, AuraConfig.VERDANT_SPORE_TRAP_DAMAGE, false);
		}
		spores(s.level, at, 30, 0.8);
		sound(s.level, at, AuraSounds.SPORE_TRAP.value(), 0.9f, 1.0f);
		return true;
	}

	static boolean badTrip(ServerPlayer p, long now) {
		if (!AuraAbilities.checkCooldown(p, Ability.TRAP_CAP, Ability.TRAP_CAP.cooldownTicks(), now)) return false;
		Vec3 at = plot(p);
		if (at == null) return no(p, "No ground there.");
		State s = state(p);
		plant(p, s, Kind.TRIP, at, AuraConfig.VERDANT_SPORE_TRIP_TICKS, 1, now);
		sound(s.level, at, AuraSounds.SPORE_TRIP.value(), 0.9f, 1.0f);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_SPORE, 7);
		AuraAbilities.startCooldown(p, Ability.TRAP_CAP, AuraConfig.VERDANT_SPORE_TRIP_COOLDOWN_TICKS, now);
		return true;
	}

	private static void tickTrip(ServerPlayer p, State s, Cap c, long now) {
		if (now - c.born < 12 || (now - c.born) % 10 != 0) return;
		double r = Math.max(1, AuraConfig.VERDANT_SPORE_TRIP_RADIUS);
		boolean any = false;
		for (Infection i : new ArrayList<>(s.ill.values())) {
			if (i.e.distanceToSqr(c.at) > r * r || TimeScale.isBoss(i.e) || i.hijacked > now) continue;
			boolean fresh = i.tripping <= now;
			int ticks = Math.max(20, AuraConfig.VERDANT_SPORE_TRIP_LAST_TICKS + (i.stage - 1) * AuraConfig.VERDANT_SPORE_TRIP_LAST_STAGE_TICKS);
			if (i.e instanceof ServerPlayer victim) {
				NetworkHandler.sendFx(victim, FxPacket.SPORE, p.getId(), "copies," + ticks);
			} else if (canLead(i.e) && !(i.e instanceof Creeper)) { // on a trip nobody holds it back: it would blow holes into the world
				Infection other = STEERED.putIfAbsent(i.e.getUUID(), i);
				if (other != null && other != i) continue;
			} else continue;
			i.tripping = now + ticks;
			show(i, now);
			if (!fresh) continue;
			any = true;
			spores(s.level, i.e.getEyePosition(), 10, 0.3);
			if (i.e instanceof ServerPlayer victim) victim.playNotifySound(AuraSounds.SPORE_TRIP.value(), SoundSource.PLAYERS, 0.9f, 1.0f);
		}
		if (any) tell(p, c.at, "used," + c.id);
	}

	static boolean overgrown(ServerPlayer p, long now, int held) {
		if (!AuraAbilities.checkCooldown(p, Ability.TRAP_CAP, Ability.TRAP_CAP.cooldownTicks(), now)) return false;
		State s = state(p);
		ServerPlayer friend = friendAt(p, Math.max(2, AuraConfig.VERDANT_SPORE_CRUST_RANGE)), wearer = friend == null ? p : friend;
		if (friend != null) {
			Long until = REFUSED.get(p.getUUID() + " " + friend.getUUID());
			if (until != null && until > now) return no(p, friend.getGameProfile().getName() + " doesn't want it right now.");
		}
		if (crustOf(wearer) != null) return no(p, wearer == p ? "You are already overgrown." : wearer.getGameProfile().getName() + " is already overgrown.");
		double min = AuraConfig.CAST_CHARGE_TICKS, share = Mth.clamp((held - min) / Math.max(1, AuraConfig.VERDANT_SPORE_CRUST_FULL_TICKS - min), 0, 1);
		Crust c = new Crust();
		c.wearer = wearer;
		c.left = c.full = Math.max(1, (float) Mth.lerp(share, AuraConfig.VERDANT_SPORE_CRUST_MIN, AuraConfig.VERDANT_SPORE_CRUST_MAX));
		c.thick = share >= 0.5;
		c.since = now;
		c.until = now + Math.max(20, AuraConfig.VERDANT_SPORE_CRUST_TICKS);
		c.lastHit = c.lastSneak = -1000;
		c.sneaking = wearer.isShiftKeyDown();
		s.crusts.add(c);
		slow(wearer, CRUST, Mth.lerp(share, AuraConfig.VERDANT_SPORE_CRUST_SLOW_MIN, AuraConfig.VERDANT_SPORE_CRUST_SLOW_MAX));
		show(p, c, now);
		spores(s.level, AuraFx.chest(wearer), 20, 0.4);
		sound(s.level, wearer.position(), AuraSounds.SPORE_CRUST_GROW.value(), 0.9f, c.thick ? 0.92f : 1.05f);
		if (friend != null) say(friend, p.getGameProfile().getName() + " covers you in a living crust. Sneak twice to shake it off.", ChatFormatting.GREEN);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_SPORE, 8);
		AuraAbilities.startCooldown(p, Ability.TRAP_CAP, AuraConfig.VERDANT_SPORE_CRUST_COOLDOWN_TICKS, now);
		return true;
	}

	private static ServerPlayer friendAt(ServerPlayer p, double range) {
		ServerPlayer best = null;
		double off = 0.8;
		for (ServerPlayer o : p.serverLevel().getEntitiesOfClass(ServerPlayer.class, p.getBoundingBox().inflate(range + 1), o -> o != p && o.isAlive() && !o.isSpectator() && Light.friend(p, o))) {
			double miss = miss(p, o, range);
			if (miss < 0 || miss >= off) continue;
			best = o;
			off = miss;
		}
		return best;
	}

	private record Worn(State state, ServerPlayer caster, Crust crust) {
	}

	private static Worn crustOf(ServerPlayer p) {
		for (var en : STATES.entrySet()) for (Crust c : en.getValue().crusts) {
			if (c.wearer == p) return new Worn(en.getValue(), p.getServer() == null ? null : Handhelds.player(p.getServer(), en.getKey()), c);
		}
		return null;
	}

	/** A hit on somebody (AuraPoints): what is left of it once the crust has had its share; below 0 = nothing comes through. */
	public static float soak(ServerPlayer victim, DamageSource source, float amount) {
		if (amount <= 0 || STATES.isEmpty() || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || source.is(DamageTypes.DROWN) || source.is(DamageTypes.STARVE)) return amount;
		Worn w = crustOf(victim);
		if (w == null || w.caster == null) return amount;
		Crust c = w.crust;
		long now = now(victim);
		// the same half second of grace a body gets: ten zombies or a lake of lava don't eat it in one go
		boolean grace = now - c.lastHit < 10;
		float take = grace ? Math.max(0, amount - c.lastAmount) : amount;
		if (take <= 0) return -1;
		if (!grace) c.lastHit = now;
		c.lastAmount = amount;
		float got = Math.min(c.left, take);
		c.left -= got;
		if (source.getEntity() instanceof LivingEntity attacker && attacker == source.getDirectEntity() && attacker != victim) infect(w.caster, w.state, attacker, 1, 0);
		if (c.left <= 0.001f) {
			breakCrust(w.caster, w.state, c, true);
			return take - got <= 0.001f ? -1 : take - got;
		}
		tell(w.caster, victim.position(), "crusthit," + victim.getId());
		show(w.caster, c, now);
		sound(victim.serverLevel(), victim.position(), AuraSounds.SPORE_CRUST_HIT.value(), 0.7f, 1.0f);
		return -1;
	}

	private static void breakCrust(ServerPlayer p, State s, Crust c, boolean cloud) {
		s.crusts.remove(c);
		unslow(c.wearer, CRUST);
		if (p == null) return;
		Vec3 at = AuraFx.chest(c.wearer);
		tell(p, at, "crust," + c.wearer.getId() + ",0,0,0");
		if (c.wearer.level() != s.level) return;
		sound(s.level, at, AuraSounds.SPORE_CRUST_BREAK.value(), 1.0f, 1.0f);
		if (cloud) AuraFx.later(p.getServer(), 2, () -> {
			if (STATES.get(p.getUUID()) != s || p.isRemoved()) return;
			cloud(p, s, at, Math.max(0.5, AuraConfig.VERDANT_SPORE_CRUST_CLOUD_RADIUS), AuraConfig.VERDANT_SPORE_CRUST_CLOUD_TICKS, now(p));
			sound(s.level, at, AuraSounds.SPORE_PUFF.value(), 0.7f, 1.0f);
		});
	}

	private static void tick(ServerPlayer p, State s, Crust c, long now) {
		if (!c.wearer.isAlive() || c.wearer.isRemoved() || c.wearer.level() != s.level || c.wearer != p && !Light.friend(p, c.wearer) || now >= c.until) {
			breakCrust(p, s, c, false);
			return;
		}
		boolean sneak = c.wearer.isShiftKeyDown();
		if (sneak && !c.sneaking && now - c.since > 5) {
			if (now - c.lastSneak <= 10) {
				if (c.wearer != p) REFUSED.put(p.getUUID() + " " + c.wearer.getUUID(), now + Math.max(0, AuraConfig.VERDANT_SPORE_CRUST_REFUSE_TICKS));
				breakCrust(p, s, c, false);
				return;
			}
			c.lastSneak = now;
		}
		c.sneaking = sneak;
	}

	// ---------------------------------------------------------------
	// Shroom Titan
	// ---------------------------------------------------------------

	static boolean titan(ServerPlayer p, long now) {
		if (!AuraAbilities.checkCooldown(p, Ability.SHROOM_TITAN, Ability.SHROOM_TITAN.cooldownTicks(), now)) return false;
		State s = state(p);
		if (s.titan != null) return false;
		if (p.isPassenger()) return no(p, "Get off first.");
		Vec3 at = ground(s.level, p, p.position().add(0, 0.3, 0), 3);
		if (at == null) return no(p, "It needs ground to grow on.");
		if (!s.level.noCollision(p, new AABB(at.x - 1.15, at.y + 1.15, at.z - 1.15, at.x + 1.15, at.y + ShroomTitan.SEAT + 1.9, at.z + 1.15))) return no(p, "No room for it here.");
		ShroomTitan t = AuraPoints.SHROOM_TITAN.get().create(s.level);
		if (t == null) return false;
		breakRoot(p, s);
		t.grow(p, at);
		s.titan = t;
		s.titanSince = now;
		s.titanUntil = now + ShroomTitan.GROW + Math.max(40, AuraConfig.VERDANT_SPORE_ULT_TICKS);
		s.nextStomp = now + ShroomTitan.GROW;
		s.stomped = false;
		s.level.addFreshEntity(t);
		p.startRiding(t, true);
		spores(s.level, at, 60, 1.2);
		sound(s.level, at, AuraSounds.SPORE_TITAN_GROW.value(), 2.5f, 1.0f);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_ULTIMATE, Ultimates.variant(Ability.SHROOM_TITAN));
		NetworkHandler.sendTitle(p, Component.empty(), Component.literal("❀ " + Ability.SHROOM_TITAN.displayName + " ❀").withStyle(x -> x.withColor(GREEN).withBold(true)), 3, 26, 8);
		AuraAbilities.markUsed(p, Ability.SHROOM_TITAN, now);
		return true;
	}

	/** Whom this one carries (or carried a moment ago), or null. */
	public static ServerPlayer riderOf(ShroomTitan t) {
		return t.getServer() == null || t.owner() == null ? null : Handhelds.player(t.getServer(), t.owner());
	}

	private static void tickTitan(ServerPlayer p, State s, long now) {
		ShroomTitan t = s.titan;
		// a fake player can't ride: the dev test's one walks alone
		boolean off = p.getVehicle() != t && Handhelds.devPlayer != p;
		if (t.isRemoved() || t.isDown() || off && now - s.titanSince > 5 || now >= s.titanUntil || !Flash.sameGround(p, t.position())) {
			endTitan(p, s);
			return;
		}
		// whoever is after the rider has to deal with the mushroom first
		if (now % 10 == 0) for (Mob m : s.level.getEntitiesOfClass(Mob.class, t.getBoundingBox().inflate(20), m -> m.getTarget() == p)) m.setTarget(t);
		if (now < s.nextStomp) return;
		double r = Math.max(1.5, AuraConfig.VERDANT_SPORE_ULT_RADIUS);
		if (feet(p, t, r).isEmpty()) return;
		s.nextStomp = now + Math.max(ShroomTitan.STOMP, AuraConfig.VERDANT_SPORE_ULT_STOMP_TICKS);
		t.stomp();
		AuraFx.later(p.getServer(), ShroomTitan.STOMP_HIT, () -> {
			if (s.titan != t || t.isRemoved() || t.isDown() || STATES.get(p.getUUID()) != s) return;
			for (LivingEntity e : feet(p, t, r)) {
				HitOrigin.mark(e, t.position());
				infect(p, s, e, 1, 0);
				hurt(p, e, AuraConfig.VERDANT_SPORE_ULT_DAMAGE, true);
				if (!e.isAlive() || TimeScale.isBoss(e)) continue;
				Vec3 v = e.getDeltaMovement();
				e.setDeltaMovement(v.x, Math.max(v.y, Mth.clamp(AuraConfig.VERDANT_SPORE_ULT_KNOCKUP, 0, 2)), v.z);
				e.hurtMarked = true;
			}
			Vec3 c = t.position();
			AuraFx.ring(s.level, c.x, c.y + 0.15, c.z, r * 0.6, AuraFx.dust(GREEN, 1.6f), 30);
			AuraFx.ring(s.level, c.x, c.y + 0.15, c.z, r, AuraFx.dust(GREEN, 1.3f), 44);
			if (!t.getBlockStateOn().isAir()) AuraFx.particles(s.level, new BlockParticleOption(ParticleTypes.BLOCK, t.getBlockStateOn()), c.x, c.y + 0.1, c.z, 40, r * 0.4, 0.1, r * 0.4, 0.1);
			sound(s.level, c, AuraSounds.SPORE_TITAN_STOMP.value(), 2.0f, 1.0f);
			// only its first stomp stops the picture
			if (!s.stomped) ImpactFeel.frame(p, c.add(0, 0.5, 0), r, GREEN, 60);
			s.stomped = true;
		});
	}

	/** Whoever stands round its feet (not high up on a tower next to it). */
	private static List<LivingEntity> feet(ServerPlayer p, ShroomTitan t, double r) {
		Vec3 c = t.position(), low = c.add(0, 1, 0);
		ServerLevel level = (ServerLevel) t.level();
		return level.getEntitiesOfClass(LivingEntity.class, new AABB(c.x - r, c.y - 1.5, c.z - r, c.x + r, c.y + 2.5, c.z + r), e -> {
			double reach = r + e.getBbWidth() / 2;
			return e.position().subtract(c).horizontalDistanceSqr() <= reach * reach && mayInfect(p, e) && (Flash.sees(level, p, low, AuraFx.chest(e)) || Flash.sees(level, p, low, e.getEyePosition()));
		});
	}

	/** Down, over, or the rider got off: it sinks back into the ground. */
	private static void endTitan(ServerPlayer p, State s) {
		ShroomTitan t = s.titan;
		s.titan = null;
		if (t == null) return;
		if (p.getVehicle() == t) p.stopRiding();
		Earth.safeFall(p);
		if (t.isRemoved()) return;
		for (Mob m : t.level().getEntitiesOfClass(Mob.class, t.getBoundingBox().inflate(24), m -> m.getTarget() == t)) m.setTarget(p.isAlive() ? p : null);
		t.sink();
		spores((ServerLevel) t.level(), t.position().add(0, 1, 0), 40, 1.0);
	}

	// ---------------------------------------------------------------
	// Ticks, leaving
	// ---------------------------------------------------------------

	public static void tickAll(MinecraftServer server) {
		long now = server.getTickCount();
		if (now % 200 == 0) REFUSED.values().removeIf(t -> t <= now);
		if (STATES.isEmpty()) return;
		for (UUID id : new ArrayList<>(STATES.keySet())) {
			State s = STATES.get(id);
			if (s == null) continue;
			ServerPlayer p = Handhelds.player(server, id);
			try {
				AuraPlayerData data = AuraState.get(server).getOrCreate(id);
				if (p == null || p.isRemoved() || !p.isAlive() || data.aura != AuraType.VERDANT || Branch.current(data) != Branch.SPORE || data.locked || AuraAbilities.allLocked
						|| p.serverLevel() != s.level || Duel.isIn(p) != s.duel) drop(p, id, s);
				else tick(p, s, now);
			} catch (Exception e) {
				AuraPoints.LOGGER.error("Spore failed", e);
				drop(p, id, s);
			}
		}
	}

	private static void tick(ServerPlayer p, State s, long now) {
		if (s.root != null) tickRoot(p, s, now);
		if (s.titan != null) tickTitan(p, s, now);
		for (Ball b : new ArrayList<>(s.balls)) {
			if (fly(p, s, b, now)) continue;
			s.balls.remove(b);
			tell(p, b.at, "gone," + b.id + ",1");
		}
		for (Cloud c : new ArrayList<>(s.clouds)) {
			if (now >= c.until) s.clouds.remove(c);
			else if (now % 5 == 0) tick(p, s, c, now);
		}
		for (Cap c : new ArrayList<>(s.caps)) if (s.caps.contains(c)) tick(p, s, c, now);
		for (Infection i : new ArrayList<>(s.ill.values())) {
			if (s.ill.get(i.e.getUUID()) != i || tick(p, s, i, now)) continue;
			if (s.ill.remove(i.e.getUUID(), i)) end(i, true);
		}
		for (Crust c : new ArrayList<>(s.crusts)) tick(p, s, c, now);
		// what lasts is repeated for whoever comes near later
		if (now % 20 == 0) {
			if (!s.caps.isEmpty()) NetworkHandler.sendFx(p, FxPacket.SPORE, p.getId(), "range," + num(AuraConfig.VERDANT_SPORE_ROOT_RANGE));
			for (Cap c : s.caps) show(p, c, now);
			for (Cloud c : s.clouds) show(p, c, now);
			for (Infection i : s.ill.values()) show(i, now);
			for (Crust c : s.crusts) show(p, c, now);
		}
		if (s.empty() && now - s.decomposed > AuraConfig.VERDANT_SPORE_DECOMPOSER_EVERY_TICKS) STATES.remove(p.getUUID(), s);
	}

	private static void tick(ServerPlayer p, State s, Cap c, long now) {
		// its time is up, or the ground it stood on is gone
		if (now >= c.until || (now + c.id) % 10 == 0 && s.level.isLoaded(BlockPos.containing(c.at)) && ground(s.level, p, c.at.add(0, 0.1, 0), 0.3) == null) {
			s.caps.remove(c);
			hide(p, c, false);
			return;
		}
		switch (c.kind) {
			case BOUNCE -> tickBounce(p, s, c, now);
			case TRAP -> {
				if (!tickTrap(p, s, c, now)) return;
				s.caps.remove(c);
				hide(p, c, true);
			}
			case TRIP -> tickTrip(p, s, c, now);
			case FEED, HEAL -> {
				if (now - c.born < 12) return;
				for (ServerPlayer o : s.level.getEntitiesOfClass(ServerPlayer.class, new AABB(c.at, c.at).inflate(0.8, 0.9, 0.8), o -> o.isAlive() && !o.isSpectator() && (o == p || Light.friend(p, o)))) {
					// it waits for somebody who needs it
					if (o.getHealth() >= o.getMaxHealth() && (c.food <= 0 || !o.getFoodData().needsFood())) continue;
					o.heal(Math.max(0, c.heal));
					if (c.food > 0) o.getFoodData().eat(c.food, 0.4f);
					s.caps.remove(c);
					hide(p, c, true);
					sound(s.level, c.at, AuraSounds.SPORE_CAP_EAT.value(), 0.8f, 1.0f);
					AuraFx.particles(s.level, ParticleTypes.HEART, o.getX(), o.getY() + 1.6, o.getZ(), 2, 0.3, 0.2, 0.3, 0);
					return;
				}
			}
		}
	}

	/** Dead, gone, another branch, another world, another fight: everything of this one goes. {@code p} may be null. */
	private static void drop(ServerPlayer p, UUID id, State s) {
		STATES.remove(id, s);
		for (Infection i : s.ill.values()) end(i, false);
		s.ill.clear();
		for (Crust c : s.crusts) unslow(c.wearer, CRUST);
		s.crusts.clear();
		s.root = null;
		if (s.titan != null) {
			if (p != null) endTitan(p, s);
			else s.titan.discard();
			s.titan = null;
		}
		if (p == null) return;
		tell(p, p.position(), "over");
		// those who stayed behind in the other world
		if (p.serverLevel() != s.level) for (ServerPlayer o : s.level.players()) NetworkHandler.sendFx(o, FxPacket.SPORE, p.getId(), "over");
	}

	/** A new round: nothing of theirs is left, and nothing on them. */
	public static void forget(ServerPlayer p) {
		State s = STATES.get(p.getUUID());
		if (s != null) drop(p, p.getUUID(), s);
		purify(p);
		Worn w = crustOf(p);
		if (w != null) breakCrust(w.caster, w.state, w.crust, false);
	}

	public static void logout(ServerPlayer p) {
		forget(p);
		REFUSED.keySet().removeIf(k -> k.contains(p.getUUID().toString()));
	}

	public static void clearAll() {
		STATES.clear();
		STEERED.clear();
		REFUSED.clear();
	}

	// ---------------------------------------------------------------
	// Dev test only
	// ---------------------------------------------------------------

	/** "ill 2, caps bounce 1 ..., balls 0, clouds 1, crusts 0, root false, titan false", or "nothing". */
	public static String devState(ServerPlayer p) {
		State s = STATES.get(p.getUUID());
		if (s == null || s.empty()) return "nothing";
		StringBuilder caps = new StringBuilder();
		for (Kind k : Kind.values()) caps.append(' ').append(k.id).append(' ').append(s.count(k));
		return "ill " + s.ill.size() + ", caps" + caps + ", balls " + s.balls.size() + ", clouds " + s.clouds.size() + ", crusts " + s.crusts.size() + ", root " + (s.root != null) + ", titan " + (s.titan != null);
	}

	/** This fake player's mushrooms tick as well. */
	public static void devPlayer(ServerPlayer p) {
		Handhelds.devPlayer = p;
	}

	/** The stage of what {@code p} gave {@code e}, 0 = healthy. */
	public static int devStage(ServerPlayer p, LivingEntity e) {
		State s = STATES.get(p.getUUID());
		Infection i = s == null ? null : s.ill.get(e.getUUID());
		return i == null ? 0 : i.stage;
	}

	/** Infects them afresh at this stage. */
	public static boolean devInfect(ServerPlayer p, LivingEntity e, int stage) {
		State s = state(p);
		cure(s, e);
		return infect(p, s, e, stage, 0);
	}

	public static List<Vec3> devCaps(ServerPlayer p, String kind) {
		State s = STATES.get(p.getUUID());
		return s == null ? List.of() : s.caps.stream().filter(c -> c.kind.id.equals(kind)).map(c -> c.at).toList();
	}

	public static float devCrust(ServerPlayer wearer) {
		Worn w = crustOf(wearer);
		return w == null ? 0 : w.crust.left;
	}

	public static ShroomTitan devTitan(ServerPlayer p) {
		State s = STATES.get(p.getUUID());
		return s == null ? null : s.titan;
	}

	/** The radius of the biggest cloud there is. */
	public static double devCloud(ServerPlayer p) {
		State s = STATES.get(p.getUUID());
		return s == null ? 0 : s.clouds.stream().mapToDouble(c -> c.radius).max().orElse(0);
	}

	/** Whom the spores send this one after, or null. */
	public static LivingEntity devPrey(LivingEntity e) {
		Infection i = STEERED.get(e.getUUID());
		return i == null ? null : i.prey;
	}
}
