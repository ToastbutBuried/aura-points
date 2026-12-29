package com.toast.aurapoints.ability;

import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.network.BendingAnimPacket;
import com.toast.aurapoints.network.FxPacket;
import com.toast.aurapoints.network.NetworkHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The Mage's Chronomancer branch (5.78.0): time control, every spell paid in mana like the rest of the Mage
 * ({@link Mage} holds the pool, the staff and the shared bolt machinery; {@link TimeScale} slows and stops things).
 * <ul>
 * <li>Chrono Bolt (staff right-click, Mage's Bolt hold): damage and a slow; charged = Stasis, the target stops.</li>
 * <li>Time Skip (key 1): you get fast, enemies and their shots near you crawl. Spells cost more meanwhile, one crit per
 * MAGE_CHRONO_SKIP_CRIT_TICKS, slowed after, and strain that hurts (and can kill) once full.</li>
 * <li>Delay / Rewind (key 2): tap = hits you take are held back and land later; hold = walk back along your path.</li>
 * <li>Tempo Field (key 3): tap = a slow-time bubble where you aim; hold = a Haste field at your feet for friends.</li>
 * <li>Stopped Clock (Ultimate): enemies near you stop; hits on them are kept and land at once.</li>
 * <li>Dilation (passive): a Chrono Bolt on a slowed target gives some of its mana back.</li>
 * </ul>
 */
public final class Chronomancer {

	private Chronomancer() {
	}

	public static final int BRASS = 0xC8963C, AMBER = 0xFFB347, PALE_GOLD = 0xFFE9A8, TEAL = 0x4FD1C5;

	private static final ResourceLocation SKIP_ID = ResourceLocation.fromNamespaceAndPath("aurapoints", "chrono_skip");
	private static final ResourceLocation HASTE_ID = ResourceLocation.fromNamespaceAndPath("aurapoints", "chrono_haste");
	public static final ResourceKey<DamageType> TIME_STRAIN = ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath("aurapoints", "time_strain"));
	public static final ResourceKey<DamageType> DELAYED = ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath("aurapoints", "delayed"));

	/** Dev test: fake players aren't in the player list, so lookups check here first (ChronoDevTest). */
	public static final Map<UUID, ServerPlayer> TEST_PLAYERS = new HashMap<>();

	static ServerPlayer online(MinecraftServer server, UUID id) {
		ServerPlayer t = TEST_PLAYERS.isEmpty() ? null : TEST_PLAYERS.get(id);
		return t != null ? t : server.getPlayerList().getPlayer(id);
	}

	private static void sound(ServerLevel level, Vec3 at, Holder<SoundEvent> sound, float volume, float pitch) {
		level.playSound(null, at.x, at.y, at.z, sound, SoundSource.PLAYERS, volume, pitch);
	}

	private static boolean isChrono(ServerPlayer p) {
		// a Black Mage casting a stolen Chronomancer spell counts as one while it runs (BlackMage.borrowedBranch)
		return p.getServer() != null && (Branch.is(p, Branch.CHRONOMANCER) || BlackMage.borrowedBranch(p) == Branch.CHRONOMANCER) && Mage.data(p).aura == AuraType.MAGE;
	}

	private static DamageSource source(LivingEntity e, ResourceKey<DamageType> type, Entity attacker) {
		Holder<DamageType> holder = e.level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(type);
		return attacker == null ? new DamageSource(holder) : new DamageSource(holder, attacker);
	}

	// ---------------------------------------------------------------
	// Shared: what the Chronomancer pays and gets
	// ---------------------------------------------------------------

	/** A running Time Skip makes every other spell dearer (Mage.spend/drain). */
	static double costFactor(ServerPlayer p) {
		return SKIPS.isEmpty() || !SKIPS.containsKey(p.getUUID()) ? 1.0 : Math.max(1.0, AuraConfig.MAGE_CHRONO_SKIP_SPELL_COST_FACTOR);
	}

	/** Mana regen inside a friendly Haste field (Mage.tickPassives). */
	static double regenFactor(ServerPlayer p) {
		return HASTED.isEmpty() || !HASTED.containsKey(p.getUUID()) ? 1.0 : Math.max(1.0, AuraConfig.MAGE_CHRONO_HASTE_MANA_FACTOR);
	}

	/** Mana doesn't come back while a Time Skip or a Rewind runs (Mage.tickPassives). */
	static boolean channeling(ServerPlayer p) {
		UUID id = p.getUUID();
		Key2 k = KEY2.get(id);
		return SKIPS.containsKey(id) || k != null && k.rewinding;
	}

	/** Dilation: a cast on a target that was already slowed gives REFUND of {@code cost} back. */
	private static void dilation(ServerPlayer p, boolean wasSlowed, double cost) {
		if (!wasSlowed || WaveEcho.on() || !AuraAbilities.hasAbility(Mage.data(p), Ability.DILATION)) return;
		double back = cost * costFactor(p) * Mth.clamp(AuraConfig.MAGE_CHRONO_DILATION_REFUND, 0, 1);
		if (back <= 0) return;
		Mage.addMana(p, back);
		Vec3 c = AuraFx.chest(p);
		AuraFx.particles(p.serverLevel(), AuraFx.dust(Mage.CYAN, 0.7f), c.x, c.y, c.z, 6, 0.3, 0.4, 0.3, 0);
	}

	/** A clock face lying flat: a ring, twelve marks, two hands at {@code turn} (0..1 = a full turn of the long hand). */
	private static void clockFace(ServerLevel level, Vec3 c, double r, double turn, float size) {
		AuraFx.ring(level, c.x, c.y, c.z, r, AuraFx.dust(BRASS, size), (int) (r * 10) + 10);
		for (int k = 0; k < 12; k++) {
			double a = k * Math.PI / 6;
			AuraFx.particles(level, AuraFx.dust(k % 3 == 0 ? PALE_GOLD : AMBER, size * 1.2f), c.x + Math.cos(a) * r * 0.85, c.y, c.z + Math.sin(a) * r * 0.85, 1, 0, 0, 0, 0);
		}
		double longA = turn * Math.PI * 2 - Math.PI / 2, shortA = turn * Math.PI * 2 / 12 - Math.PI / 2;
		for (int i = 1; i <= 6; i++) {
			double t = i / 6.0;
			AuraFx.particles(level, AuraFx.dust(PALE_GOLD, size), c.x + Math.cos(longA) * r * 0.75 * t, c.y, c.z + Math.sin(longA) * r * 0.75 * t, 1, 0, 0, 0, 0);
			AuraFx.particles(level, AuraFx.dust(AMBER, size), c.x + Math.cos(shortA) * r * 0.45 * t, c.y, c.z + Math.sin(shortA) * r * 0.45 * t, 1, 0, 0, 0, 0);
		}
	}

	/** A small clock ring round a slowed or stopped target. */
	private static void markTarget(ServerLevel level, LivingEntity e, boolean stop) {
		Vec3 c = AuraFx.chest(e);
		AuraFx.ring(level, c.x, c.y, c.z, e.getBbWidth() * 0.8 + 0.3, AuraFx.dust(stop ? PALE_GOLD : AMBER, 0.9f), 14);
		AuraFx.particles(level, ParticleTypes.ENCHANT, c.x, c.y + 0.4, c.z, stop ? 20 : 8, 0.3, 0.4, 0.3, 0.6);
	}

	// ---------------------------------------------------------------
	// Chrono Bolt (staff, Mage's Bolt): tap = damage + slow, held = Stasis
	// ---------------------------------------------------------------

	/** Charging Stasis on the crystal: two motes circling like clock hands. */
	static void chargeFx(ServerLevel level, Vec3 tip, int t) {
		double a = t * 0.5, b = t * 0.5 / 12;
		AuraFx.particles(level, AuraFx.dust(PALE_GOLD, 0.6f), tip.x + Math.cos(a) * 0.22, tip.y + Math.sin(a) * 0.22, tip.z, 1, 0, 0, 0, 0);
		AuraFx.particles(level, AuraFx.dust(BRASS, 0.7f), tip.x + Math.cos(b) * 0.14, tip.y + Math.sin(b) * 0.14, tip.z, 1, 0, 0, 0, 0);
		if (t % 4 == 0) AuraFx.particles(level, ParticleTypes.ENCHANT, tip.x, tip.y, tip.z, 2, 0.1, 0.1, 0.1, 0.3);
	}

	/** A brass-gold line of motes from the crystal to the target. */
	private static void streak(ServerLevel level, Vec3 from, Vec3 to, float size) {
		AuraFx.line(level, from, to, AuraFx.dust(AMBER, size), 5);
		AuraFx.line(level, from, to, AuraFx.dust(PALE_GOLD, size * 0.6f), 3);
		AuraFx.particles(level, ParticleTypes.ENCHANT, to.x, to.y, to.z, 10, 0.2, 0.2, 0.2, 0.8);
	}

	static void fireBolt(ServerPlayer p, boolean charged, Vec3 tip, long now) {
		ServerLevel level = p.serverLevel();
		double range = Math.max(4, AuraConfig.MAGE_BOLT_RANGE);
		LivingEntity target = Mage.lockOn(p, range);
		float boost = AuraFx.boost;
		AuraFx.boost = Mastery.particleBoost(p);
		try {
			if (target == null) {
				Vec3 eye = p.getEyePosition();
				Vec3 to = level.clip(new ClipContext(eye, eye.add(p.getLookAngle().scale(range)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getLocation();
				streak(level, tip, to, charged ? 1.0f : 0.7f);
			} else {
				boolean wasSlowed = TimeScale.slowed(target);
				Vec3 c = AuraFx.chest(target);
				streak(level, tip, c, charged ? 1.1f : 0.7f);
				if (!charged) {
					Mage.hit(p, target, AuraConfig.MAGE_CHRONO_BOLT_DAMAGE);
					if (target.isAlive()) TimeScale.slow(target, "bolt", AuraConfig.MAGE_CHRONO_BOLT_SCALE, AuraConfig.MAGE_CHRONO_BOLT_SLOW_TICKS, p, false);
				} else {
					Mage.hit(p, target, AuraConfig.MAGE_CHRONO_STASIS_DAMAGE);
					// players and bosses only slow down a lot; anything else stops (hits on it still land)
					boolean soft = target instanceof Player || TimeScale.isBoss(target);
					if (target.isAlive()) TimeScale.slow(target, "stasis", soft ? AuraConfig.MAGE_CHRONO_STASIS_PLAYER_SCALE : 0, AuraConfig.MAGE_CHRONO_STASIS_TICKS, p, false);
					AuraFx.particles(level, ParticleTypes.FLASH, c.x, c.y, c.z, 1, 0, 0, 0, 0);
				}
				if (target.isAlive()) {
					markTarget(level, target, charged);
					SpellMark.put(target, charged ? SpellMark.Kind.STASIS : SpellMark.Kind.SLOW, charged ? AuraConfig.MAGE_CHRONO_STASIS_TICKS : AuraConfig.MAGE_CHRONO_BOLT_SLOW_TICKS);
				}
				dilation(p, wasSlowed, AuraConfig.MAGE_CHRONO_BOLT_COST);
			}
		} finally {
			AuraFx.boost = boost;
		}
		sound(level, tip, charged ? AuraSounds.CHRONO_STASIS : AuraSounds.CHRONO_BOLT, 1.0f, 0.95f + level.random.nextFloat() * 0.1f);
		NetworkHandler.sendBendAnim(p, BendingAnimPacket.NONE);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_MAGE, charged ? 1 : 0);
		flipStaff(p);
		AuraAbilities.markUsed(p, Ability.CHRONO_BOLT, now);
	}

	// ---------------------------------------------------------------
	// Time Skip (key 1): you fast, everyone else slow; strain
	// ---------------------------------------------------------------

	private static final class Skip {
		int t;
		/** The skip tick the next strain hit lands on (0 = none due yet). */
		int hurtAt;
		/** The tick it ends at: MAX while the key is held, TAP for a quick tap, now when let go after a hold. */
		int endAt;
	}

	private static final Map<UUID, Skip> SKIPS = new HashMap<>();
	/** 0..1 per player: fills while a Time Skip runs, empties slowly. Not saved (a relog after 40 s is the same). */
	private static final Map<UUID, Float> STRAIN = new HashMap<>();
	/** The tick a Time Skipper's next crit counts at full strength. */
	private static final Map<UUID, Long> CRIT_READY = new HashMap<>();
	/** What the client was last told of the strain (permille), so it is sent on change only. */
	private static final Map<UUID, Integer> STRAIN_SENT = new HashMap<>();

	public static float strain(ServerPlayer p) {
		return STRAIN.getOrDefault(p.getUUID(), 0f);
	}

	public static boolean skipping(ServerPlayer p) {
		return SKIPS.containsKey(p.getUUID());
	}

	static boolean skipPress(ServerPlayer p, long now) {
		UUID id = p.getUUID();
		if (SKIPS.containsKey(id) || !isChrono(p)) return false;
		// no staff needed: a Time Skip is for your blade (weapon swings are free)
		if (!Mage.castReady(p, now) || !Mage.spendFlat(p, Mage.price(p, Ability.TIME_SKIP, AuraConfig.MAGE_CHRONO_SKIP_COST))) return false;
		Mage.casted(p, now);
		Skip s = new Skip();
		s.endAt = AuraAbilities.holdLimit(p, Math.max(1, AuraConfig.MAGE_CHRONO_SKIP_MAX_TICKS));
		SKIPS.put(id, s);
		// the slow after an earlier skip ends: you are fast now
		TimeScale.clear(p, "after");
		skipModifiers(p, true);
		ServerLevel level = p.serverLevel();
		Vec3 c = AuraFx.chest(p);
		sound(level, c, AuraSounds.CHRONO_SKIP_IN, 1.0f, 0.95f + level.random.nextFloat() * 0.1f);
		// a ring at the hips, a block out: a burst at the chest fills your own first-person view
		AuraFx.ring(level, p.getX(), p.getY() + 0.4, p.getZ(), 1.1, AuraFx.dust(TEAL, 1.0f), 22);
		AuraFx.particles(level, ParticleTypes.ENCHANT, c.x, c.y, c.z, 30, 0.4, 0.8, 0.4, 1.2);
		sendSkip(p, true);
		flipStaff(p);
		AuraAbilities.markUsed(p, Ability.TIME_SKIP, now);
		return true;
	}

	public static void skipRelease(ServerPlayer p, long now) {
		Skip s = SKIPS.get(p.getUUID());
		if (s == null) return;
		int hold = Math.max(1, AuraConfig.MAGE_CHRONO_SKIP_HOLD_TICKS);
		// a tap runs its burst out; let go after a hold and it stops now
		s.endAt = s.t < hold ? Math.max(s.t + 1, AuraConfig.MAGE_CHRONO_SKIP_TAP_TICKS) : s.t;
	}

	private static void skipModifiers(ServerPlayer p, boolean on) {
		AttributeInstance speed = p.getAttribute(Attributes.MOVEMENT_SPEED), attack = p.getAttribute(Attributes.ATTACK_SPEED);
		if (speed != null) speed.removeModifier(SKIP_ID);
		if (attack != null) attack.removeModifier(SKIP_ID);
		if (!on) return;
		if (speed != null && AuraConfig.MAGE_CHRONO_SKIP_SPEED != 0) {
			speed.addTransientModifier(new AttributeModifier(SKIP_ID, AuraConfig.MAGE_CHRONO_SKIP_SPEED, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
		if (attack != null && AuraConfig.MAGE_CHRONO_SKIP_ATTACK_SPEED != 0) {
			attack.addTransientModifier(new AttributeModifier(SKIP_ID, AuraConfig.MAGE_CHRONO_SKIP_ATTACK_SPEED, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
	}

	/** Returns false once the Time Skip is over. */
	private static boolean tickSkip(ServerPlayer p, Skip s, long now) {
		if (!p.isAlive() || !isChrono(p)) return false;
		s.t++;
		int max = AuraAbilities.holdLimit(p, Math.max(1, AuraConfig.MAGE_CHRONO_SKIP_MAX_TICKS));
		if (s.t > Math.min(s.endAt, max)) return false;
		if (!Mage.drainFlat(p, Mage.price(p, Ability.TIME_SKIP, AuraConfig.MAGE_CHRONO_SKIP_DRAIN))) return false;
		UUID id = p.getUUID();
		// strain builds while it runs; from HURT_AT on it hurts at once and then every second, and that can kill (Toast 2026-12-08).
		// Cooldowns off (/aura cooldowns off, or the arena's free cooldowns): no wear at all, no strain and no slow after (5.79.2)
		boolean free = AuraAbilities.cooldownsDisabled(p);
		float strain = free ? STRAIN.getOrDefault(id, 0f) : Math.min(1f, STRAIN.getOrDefault(id, 0f) + 1f / Math.max(1, AuraConfig.MAGE_CHRONO_STRAIN_FILL_TICKS));
		STRAIN.put(id, strain);
		boolean hurts = !free && strain >= Math.min(1f, AuraConfig.MAGE_CHRONO_STRAIN_HURT_AT) - 1.0e-6f;
		if (!hurts) s.hurtAt = 0;
		else if (s.hurtAt == 0) s.hurtAt = s.t;
		if (hurts && s.t >= s.hurtAt && AuraConfig.MAGE_CHRONO_STRAIN_DAMAGE_PER_SECOND > 0) {
			s.hurtAt = s.t + 20;
			devStrainHits++;
			int inv = p.invulnerableTime;
			p.invulnerableTime = 0;
			p.hurt(source(p, TIME_STRAIN, null), AuraConfig.MAGE_CHRONO_STRAIN_DAMAGE_PER_SECOND);
			p.invulnerableTime = Math.max(p.invulnerableTime, inv);
			if (!p.isAlive()) return false;
		}
		ServerLevel level = p.serverLevel();
		double r = Math.max(1, AuraConfig.MAGE_CHRONO_SKIP_RADIUS);
		if (s.t % 5 == 1) {
			String key = "skip:" + id;
			for (LivingEntity e : Handhelds.enemies(p, level, p.position(), r)) {
				// ticket #30 (5.84.7): Time Skippers share the fast time - two of them in each other's skip move normally
				if (e instanceof ServerPlayer other && SKIPS.containsKey(other.getUUID())) {
					TimeScale.clear(other, key);
					continue;
				}
				TimeScale.slow(e, key, skipScale(e), 8, p, false);
				// ticket #29: a slowed player is told, for the "caught in a Time Skip" rim (ChronoFx)
				if (e instanceof ServerPlayer caught) NetworkHandler.sendFx(caught, FxPacket.CHRONO, p.getId(), "caught,0");
				if (confuse(e, now) && s.t % 10 == 1) {
					AuraFx.particles(level, AuraFx.dust(TEAL, 0.6f), e.getX(), e.getY() + e.getBbHeight() + 0.25, e.getZ(), 2, 0.25, 0.05, 0.25, 0);
				}
			}
			slowShots(p, level, p.position(), r, key, -1, 8);
		}
		// afterimages for everyone without the mod's client: a faint teal trace at the feet
		if (s.t % 3 == 0 && !p.isInvisible()) {
			AuraFx.particles(level, AuraFx.dust(TEAL, 0.8f), p.getX(), p.getY() + 0.9, p.getZ(), 3, 0.2, 0.5, 0.2, 0);
		}
		if (s.t % 10 == 0) sendStrain(p, false);
		return true;
	}

	// Confused (5.82.4, Toast 2026-12-10): mobs in a Time Skip miss. NEVER players.
	/** Mob UUID -> the server tick its confusion wears off (refreshed every 5 ticks while it stays in a Time Skip). */
	private static final Map<UUID, Long> CONFUSED = new HashMap<>();

	/** Confuses {@code e} until CONFUSE_TICKS from now. Only mobs: players are never confused. True if it is now. */
	private static boolean confuse(Entity e, long now) {
		if (!(e instanceof Mob) || e instanceof Player) return false;
		CONFUSED.put(e.getUUID(), now + Math.max(6, AuraConfig.MAGE_CHRONO_SKIP_CONFUSE_TICKS));
		return true;
	}

	/** A mob still confused by a Time Skip (never a player). */
	public static boolean confused(Entity e) {
		if (CONFUSED.isEmpty() || !(e instanceof Mob) || e instanceof Player || e.getServer() == null) return false;
		Long until = CONFUSED.get(e.getUUID());
		return until != null && e.getServer().getTickCount() <= until;
	}

	/**
	 * A confused mob's melee hit (AuraPoints.onIncomingDamage): misses with CONFUSE_MISS_CHANCE, a whoosh and a teal
	 * blur where it would have landed. True = cancel the hit. Only a mob's own melee: shots and explosions are not hits.
	 */
	public static boolean confusedMiss(LivingEntity victim, DamageSource source) {
		if (CONFUSED.isEmpty() || !source.is(DamageTypes.MOB_ATTACK) && !source.is(DamageTypes.MOB_ATTACK_NO_AGGRO)) return false;
		Entity attacker = source.getDirectEntity();
		if (attacker == null || attacker != source.getEntity() || !confused(attacker)) return false;
		if (attacker.level().random.nextDouble() >= AuraConfig.MAGE_CHRONO_SKIP_CONFUSE_MISS_CHANCE) return false;
		devMisses++;
		if (victim.level() instanceof ServerLevel level) {
			level.playSound(null, victim.getX(), victim.getY(), victim.getZ(), net.minecraft.sounds.SoundEvents.PLAYER_ATTACK_NODAMAGE, SoundSource.HOSTILE, 0.8f, 1.3f + level.random.nextFloat() * 0.2f);
			AuraFx.particles(level, AuraFx.dust(TEAL, 0.8f), victim.getX(), victim.getY() + victim.getBbHeight() * 0.6, victim.getZ(), 6, 0.3, 0.3, 0.3, 0);
		}
		return true;
	}

	/**
	 * A new shot of a confused mob (AuraPoints.onFrozenShoots): its flight turns CONFUSE_SPREAD_DEGREES off target (half to
	 * full, any side). Speed stays; the shot faces where it now flies.
	 */
	public static void confusedShot(Projectile pr) {
		if (CONFUSED.isEmpty() || !confused(pr.getOwner())) return;
		double max = Math.toRadians(AuraConfig.MAGE_CHRONO_SKIP_CONFUSE_SPREAD_DEGREES);
		Vec3 v = pr.getDeltaMovement();
		double speed = v.length();
		if (max <= 0 || speed < 1.0e-4) return;
		Vec3 dir = v.scale(1 / speed);
		// two axes square to the flight, then a random side and a random angle in [max/2, max]
		Vec3 a = dir.cross(Math.abs(dir.y) < 0.9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0)).normalize();
		Vec3 b = dir.cross(a);
		double side = pr.level().random.nextDouble() * Math.PI * 2;
		double angle = max * (0.5 + 0.5 * pr.level().random.nextDouble());
		Vec3 off = a.scale(Math.cos(side)).add(b.scale(Math.sin(side)));
		Vec3 nd = dir.scale(Math.cos(angle)).add(off.scale(Math.sin(angle)));
		pr.setDeltaMovement(nd.scale(speed));
		pr.setYRot((float) (Mth.atan2(nd.x, nd.z) * Mth.RAD_TO_DEG));
		pr.setXRot((float) (Mth.atan2(nd.y, nd.horizontalDistance()) * Mth.RAD_TO_DEG));
		pr.yRotO = pr.getYRot();
		pr.xRotO = pr.getXRot();
	}

	/** Time Skip: mobs crawl at MOB_SCALE, players at PLAYER_SCALE (5.82.1: only mobs got slower, Toast 2026-12-10). */
	public static double skipScale(Entity e) {
		return e instanceof Player ? AuraConfig.MAGE_CHRONO_SKIP_PLAYER_SCALE : AuraConfig.MAGE_CHRONO_SKIP_MOB_SCALE;
	}

	/** Projectiles in the radius that aren't the caster's or a friend's crawl at {@code scale} (below 0: the Time Skip scale of their owner, a player's or a mob's). */
	private static void slowShots(ServerPlayer p, ServerLevel level, Vec3 c, double r, String key, double scale, int ticks) {
		for (Projectile pr : level.getEntitiesOfClass(Projectile.class, new AABB(c, c).inflate(r), e -> !e.isRemoved() && e.position().distanceToSqr(c) <= r * r)) {
			Entity owner = pr.getOwner();
			// yours and your friends' shots fly on; anything else (players, mobs, dispensers) crawls
			if (owner == p || owner != null && !Handhelds.enemy(p, owner)) continue;
			if (pr.getDeltaMovement().lengthSqr() < 1.0e-4 && !TimeScale.slowed(pr)) continue; // stuck in the ground
			TimeScale.slow(pr, key, scale >= 0 ? scale : skipScale(owner), ticks, p, false);
		}
	}

	private static void endSkip(ServerPlayer p, Skip s) {
		skipModifiers(p, false);
		TimeScale.clearKey("skip:" + p.getUUID());
		boolean full = s.t >= Math.max(1, AuraConfig.MAGE_CHRONO_SKIP_MAX_TICKS);
		int after = full ? AuraConfig.MAGE_CHRONO_SKIP_AFTER_FULL_TICKS : AuraConfig.MAGE_CHRONO_SKIP_AFTER_TICKS;
		// no slow after it with cooldowns off (5.79.2, like the strain)
		if (p.isAlive() && after > 0 && !AuraAbilities.cooldownsDisabled(p)) TimeScale.slow(p, "after", AuraConfig.MAGE_CHRONO_SKIP_AFTER_SCALE, after, p, false);
		if (p.isAlive()) {
			ServerLevel level = p.serverLevel();
			Vec3 c = AuraFx.chest(p);
			sound(level, c, AuraSounds.CHRONO_SKIP_OUT, 0.9f, 0.95f + level.random.nextFloat() * 0.1f);
			AuraFx.ring(level, p.getX(), p.getY() + 0.4, p.getZ(), 1.1, AuraFx.dust(TEAL, 0.9f), 16);
		}
		sendSkip(p, false);
	}

	/** Tells the Chronomancer (screen) and everyone near (afterimages). */
	private static void sendSkip(ServerPlayer p, boolean on) {
		int permille = Math.round(strain(p) * 1000);
		STRAIN_SENT.put(p.getUUID(), permille);
		String text = (on ? "skip," : "off,") + permille;
		NetworkHandler.sendFx(p, FxPacket.CHRONO, p.getId(), text);
		if (p.getServer() == null) return;
		for (ServerPlayer other : p.serverLevel().players()) {
			if (other != p && other.distanceToSqr(p) < 64 * 64) NetworkHandler.sendFx(other, FxPacket.CHRONO, p.getId(), text);
		}
	}

	/** The strain meter on the Chronomancer's mana bar (only when it changed, unless {@code force}). */
	private static void sendStrain(ServerPlayer p, boolean force) {
		int permille = Math.round(strain(p) * 1000);
		Integer was = STRAIN_SENT.get(p.getUUID());
		if (!force && was != null && Math.abs(was - permille) < 5) return;
		STRAIN_SENT.put(p.getUUID(), permille);
		NetworkHandler.sendFx(p, FxPacket.CHRONO, p.getId(), "strain," + permille);
	}

	/**
	 * A melee hit by a Time Skipper (AuraPoints.onIncomingDamage): one crit per MAGE_CHRONO_SKIP_CRIT_TICKS; a crit sooner
	 * lands as a normal hit (vanilla crits are x1.5). Returns the damage to deal.
	 */
	public static float onMeleeHit(ServerPlayer attacker, DamageSource source, float amount) {
		if (SKIPS.isEmpty() || !SKIPS.containsKey(attacker.getUUID()) || source.getDirectEntity() != attacker
				|| !source.is(DamageTypes.PLAYER_ATTACK) || !com.toast.aurapoints.ScreenFxHooks.meleeCrit(attacker)) return amount;
		long now = attacker.getServer() == null ? 0 : attacker.getServer().getTickCount();
		Long ready = CRIT_READY.get(attacker.getUUID());
		if (ready != null && now < ready) return amount / 1.5f;
		CRIT_READY.put(attacker.getUUID(), now + Math.max(0, AuraConfig.MAGE_CHRONO_SKIP_CRIT_TICKS));
		return amount;
	}

	// ---------------------------------------------------------------
	// Delay (key 2 tap) and Rewind (key 2 hold)
	// ---------------------------------------------------------------

	private static final class Key2 {
		int t;
		boolean rewinding;
		int stepped;
		Snap last;
	}

	private record Snap(ResourceKey<net.minecraft.world.level.Level> dim, double x, double y, double z, float yRot, float xRot, float health) {
	}

	private record Owed(UUID victim, Entity attacker, float amount, long due) {
	}

	private static final Map<UUID, Key2> KEY2 = new HashMap<>();
	/** The last MAGE_CHRONO_REWIND_TICKS ticks of a Chronomancer's path (newest last). */
	private static final Map<UUID, ArrayDeque<Snap>> HISTORY = new HashMap<>();
	/** player -> the tick their Delay window closes. */
	private static final Map<UUID, Long> DELAYING = new HashMap<>();
	private static final List<Owed> OWED = new ArrayList<>();
	/** True while held-back damage lands (it isn't held back again). */
	private static boolean landing;

	static boolean delayPress(ServerPlayer p, long now) {
		if (KEY2.containsKey(p.getUUID()) || Mage.busy(p) || !isChrono(p)) return false;
		if (!Mage.castReady(p, now) || !Mage.wandReady(p)) return false;
		// paid on the release (Delay) or once it turns into a Rewind: here only "could you pay either"
		double need = Math.min(AuraConfig.MAGE_CHRONO_DELAY_COST, AuraConfig.MAGE_CHRONO_REWIND_COST) * costFactor(p);
		if (!Mage.free(p) && Mage.mana(p) + 1.0e-6 < need) {
			p.displayClientMessage(Component.literal(String.format("Not enough mana: %d / %d", (int) Math.floor(Mage.mana(p)), (int) Math.ceil(need)))
					.withStyle(ChatFormatting.BLUE), true);
			return false;
		}
		Mage.casted(p, now);
		KEY2.put(p.getUUID(), new Key2());
		return true;
	}

	public static void delayRelease(ServerPlayer p, long now) {
		Key2 k = KEY2.remove(p.getUUID());
		if (k == null) return;
		if (k.rewinding) endRewind(p, k);
		else fireDelay(p, now);
	}

	private static void fireDelay(ServerPlayer p, long now) {
		if (!Mage.spend(p, Mage.price(p, Ability.DELAY, AuraConfig.MAGE_CHRONO_DELAY_COST))) return;
		DELAYING.put(p.getUUID(), now + Math.max(1, AuraConfig.MAGE_CHRONO_DELAY_WINDOW_TICKS));
		ServerLevel level = p.serverLevel();
		Vec3 c = AuraFx.chest(p);
		AuraFx.ring(level, p.getX(), p.getY() + 0.1, p.getZ(), 1.2, AuraFx.dust(AMBER, 1.0f), 20);
		AuraFx.ring(level, c.x, c.y, c.z, 0.9, AuraFx.dust(PALE_GOLD, 0.8f), 16);
		sound(level, c, AuraSounds.CHRONO_DELAY, 1.0f, 0.95f + level.random.nextFloat() * 0.1f);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_MAGE, 0);
		flipStaff(p);
		AuraAbilities.markUsed(p, Ability.DELAY, now);
	}

	/** Returns false once the key-2 hold is over (a Rewind ran out). */
	private static boolean tickKey2(ServerPlayer p, Key2 k, long now) {
		if (!p.isAlive() || !isChrono(p) || !Mage.holdsStaff(p)) {
			if (k.rewinding) endRewind(p, k);
			return false;
		}
		k.t++;
		if (!k.rewinding) {
			if (k.t < Math.max(1, AuraConfig.MAGE_CHRONO_DELAY_HOLD_TICKS)) return true;
			if (!Mage.spend(p, Mage.price(p, Ability.DELAY, AuraConfig.MAGE_CHRONO_REWIND_COST))) return false;
			k.rewinding = true;
			p.stopRiding();
			// your own client plays your path back smoothly (client/RewindFx); the server follows your movement
			if (!TEST_PLAYERS.containsKey(p.getUUID())) NetworkHandler.sendFx(p, FxPacket.CHRONO, p.getId(), "rewind," + Math.max(1, AuraConfig.MAGE_CHRONO_REWIND_SPEED) * 100);
			flipStaff(p);
			NetworkHandler.sendBendAnim(p, BendingAnimPacket.WAND_RAISE);
			sound(p.serverLevel(), p.position(), AuraSounds.CHRONO_REWIND, 0.9f, 1.0f);
			AuraAbilities.markUsed(p, Ability.DELAY, now);
		}
		ArrayDeque<Snap> path = HISTORY.get(p.getUUID());
		int max = Math.max(1, AuraConfig.MAGE_CHRONO_REWIND_TICKS);
		if (path == null || path.isEmpty() || k.stepped >= max || !Mage.drain(p, Mage.price(p, Ability.DELAY, AuraConfig.MAGE_CHRONO_REWIND_DRAIN))) {
			endRewind(p, k);
			return false;
		}
		Snap to = null;
		for (int i = 0; i < Math.max(1, AuraConfig.MAGE_CHRONO_REWIND_SPEED) && !path.isEmpty() && k.stepped < max; i++) {
			to = path.pollLast();
			k.stepped++;
		}
		if (to == null || to.dim() != p.level().dimension()) {
			endRewind(p, k);
			return false;
		}
		ServerLevel level = p.serverLevel();
		Vec3 from = AuraFx.chest(p);
		// a real player is moved by its own client, along the same path (no teleport each tick: that stepped and felt cheap);
		// fake players (dev tests) have no client, they are moved here
		if (TEST_PLAYERS.containsKey(p.getUUID())) p.moveTo(to.x(), to.y(), to.z(), to.yRot(), to.xRot());
		p.fallDistance = 0;
		k.last = to;
		// the trail it walks back along
		AuraFx.particles(level, AuraFx.dust(k.stepped % 4 < 2 ? TEAL : PALE_GOLD, 0.9f), from.x, from.y, from.z, 3, 0.2, 0.4, 0.2, 0);
		// the clock runs backwards: ticks that sink as the rewind goes on
		if (k.stepped % 6 == 0) sound(level, from, AuraSounds.CHRONO_TICK, 0.45f, Math.max(0.6f, 1.3f - k.stepped * 0.01f));
		return true;
	}

	/** The Rewind stops: health goes back up to what it was at the spot reached (never down). */
	private static void endRewind(ServerPlayer p, Key2 k) {
		NetworkHandler.sendBendAnim(p, BendingAnimPacket.NONE);
		boolean real = !TEST_PLAYERS.containsKey(p.getUUID());
		if (real) NetworkHandler.sendFx(p, FxPacket.CHRONO, p.getId(), "rewound,0");
		if (!p.isAlive() || k.last == null) return;
		// the client played the path itself: only if it ended far from where the server got to (no client path, a lost
		// packet) is it put there
		if (real && k.last.dim() == p.level().dimension() && p.position().distanceToSqr(k.last.x(), k.last.y(), k.last.z()) > 4 * 4) {
			p.connection.teleport(k.last.x(), k.last.y(), k.last.z(), k.last.yRot(), k.last.xRot());
		}
		// at most REWIND_HEAL_MAX back (Toast 2026-12-08: a full undo of 3 s of damage was too strong)
		if (k.last.health() > p.getHealth())
			p.setHealth(Math.min(p.getMaxHealth(), Math.min(k.last.health(), p.getHealth() + Math.max(0f, AuraConfig.MAGE_CHRONO_REWIND_HEAL_MAX))));
		p.fallDistance = 0;
		ServerLevel level = p.serverLevel();
		Vec3 c = AuraFx.chest(p);
		AuraFx.ring(level, p.getX(), p.getY() + 0.4, p.getZ(), 1.1, AuraFx.dust(TEAL, 1.0f), 18);
		AuraFx.particles(level, ParticleTypes.REVERSE_PORTAL, c.x, c.y, c.z, 20, 0.3, 0.6, 0.3, 0.05);
		sound(level, c, AuraSounds.CHORUS_FRUIT_TELEPORT, 0.5f, 1.4f);
		sound(level, c, AuraSounds.CHRONO_TOCK, 0.9f, 1.0f);
		// what was walked back is gone from the path
		ArrayDeque<Snap> path = HISTORY.get(p.getUUID());
		if (path != null) path.clear();
	}

	/** Records the Chronomancers' paths (every tick, not while rewinding). */
	private static void record(MinecraftServer server) {
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			UUID id = p.getUUID();
			if (!p.isAlive() || p.isSpectator() || !isChrono(p)) {
				HISTORY.remove(id);
				continue;
			}
			Key2 k = KEY2.get(id);
			if (k != null && k.rewinding) continue;
			ArrayDeque<Snap> path = HISTORY.computeIfAbsent(id, x -> new ArrayDeque<>());
			Snap last = path.peekLast();
			// a teleport or another dimension starts a new path
			if (last != null && (last.dim() != p.level().dimension() || p.position().distanceToSqr(last.x(), last.y(), last.z()) > 8 * 8)) path.clear();
			path.addLast(new Snap(p.level().dimension(), p.getX(), p.getY(), p.getZ(), p.getYRot(), p.getXRot(), p.getHealth()));
			while (path.size() > Math.max(1, AuraConfig.MAGE_CHRONO_REWIND_TICKS)) path.pollFirst();
		}
	}

	/**
	 * Damage on a player (after armor, from AuraPoints.onDamagePre): inside a Delay window it is held back and lands
	 * MAGE_CHRONO_DELAY_TICKS later. Returns what lands now.
	 */
	public static float onDamage(ServerPlayer victim, float damage, DamageSource source) {
		if (landing || damage <= 0 || DELAYING.isEmpty() || victim.getServer() == null) return damage;
		Long until = DELAYING.get(victim.getUUID());
		long now = victim.getServer().getTickCount();
		if (until == null || now >= until) return damage;
		// /kill and the void go through everything
		if (source != null && source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return damage;
		Entity attacker = source == null ? null : source.getEntity();
		OWED.add(new Owed(victim.getUUID(), attacker, damage, now + Math.max(1, AuraConfig.MAGE_CHRONO_DELAY_TICKS)));
		ServerLevel level = victim.serverLevel();
		Vec3 c = AuraFx.chest(victim);
		AuraFx.particles(level, AuraFx.dust(AMBER, 0.9f), c.x, c.y, c.z, 8, 0.3, 0.4, 0.3, 0);
		sound(level, c, AuraSounds.CHRONO_TOCK, 0.7f, 1.2f);
		return 0;
	}

	private static void tickOwed(MinecraftServer server, long now) {
		if (OWED.isEmpty()) return;
		List<Owed> due = new ArrayList<>();
		for (Iterator<Owed> it = OWED.iterator(); it.hasNext(); ) {
			Owed o = it.next();
			if (now < o.due()) continue;
			ServerPlayer p = online(server, o.victim());
			// logged out: it waits for them (no dodging it by leaving)
			if (p == null) continue;
			it.remove();
			if (p.isAlive()) due.add(o);
		}
		for (Owed o : due) {
			ServerPlayer p = online(server, o.victim());
			if (p == null || !p.isAlive()) continue;
			Entity attacker = o.attacker() != null && !o.attacker().isRemoved() ? o.attacker() : null;
			landing = true;
			int inv = p.invulnerableTime;
			try {
				p.invulnerableTime = 0;
				p.hurt(source(p, DELAYED, attacker), o.amount());
			} finally {
				p.invulnerableTime = Math.max(p.invulnerableTime, inv);
				landing = false;
			}
			Vec3 c = AuraFx.chest(p);
			AuraFx.particles(p.serverLevel(), AuraFx.dust(AMBER, 1.1f), c.x, c.y, c.z, 10, 0.3, 0.4, 0.3, 0);
			sound(p.serverLevel(), c, AuraSounds.CHRONO_DELAY_LAND, 0.8f, 1.0f);
		}
	}

	// ---------------------------------------------------------------
	// Tempo Field (key 3): tap = slow bubble where you aim, hold = Haste field at your feet
	// ---------------------------------------------------------------

	private static final class Charge {
		int t;
	}

	private static final class Zone {
		final UUID owner;
		final ServerLevel level;
		final Vec3 c;
		final double r;
		final int ticks;
		final boolean haste;
		int t;

		Zone(UUID owner, ServerLevel level, Vec3 c, double r, int ticks, boolean haste) {
			this.owner = owner;
			this.level = level;
			this.c = c;
			this.r = r;
			this.ticks = ticks;
			this.haste = haste;
		}

		boolean inside(Vec3 at) {
			double dx = at.x - c.x, dy = at.y - c.y, dz = at.z - c.z;
			return dx * dx + dy * dy + dz * dz <= r * r;
		}
	}

	private static final Map<UUID, Charge> FIELD_CHARGE = new HashMap<>();
	private static final List<Zone> ZONES = new ArrayList<>();
	/** Players inside a friendly Haste field -> the tick it stops counting. */
	private static final Map<UUID, Long> HASTED = new HashMap<>();

	static boolean fieldPress(ServerPlayer p, long now) {
		if (FIELD_CHARGE.containsKey(p.getUUID()) || Mage.busy(p) || !isChrono(p)) return false;
		if (!Mage.castReady(p, now) || !Mage.wandReady(p)) return false;
		double need = Math.min(AuraConfig.MAGE_CHRONO_BUBBLE_COST, AuraConfig.MAGE_CHRONO_HASTE_COST) * costFactor(p);
		if (!Mage.free(p) && Mage.mana(p) + 1.0e-6 < need) {
			p.displayClientMessage(Component.literal(String.format("Not enough mana: %d / %d", (int) Math.floor(Mage.mana(p)), (int) Math.ceil(need)))
					.withStyle(ChatFormatting.BLUE), true);
			return false;
		}
		Mage.casted(p, now);
		FIELD_CHARGE.put(p.getUUID(), new Charge());
		NetworkHandler.sendBendAnim(p, BendingAnimPacket.WAND_POINT);
		return true;
	}

	public static void fieldRelease(ServerPlayer p, long now) {
		Charge ch = FIELD_CHARGE.remove(p.getUUID());
		if (ch == null) return;
		NetworkHandler.sendBendAnim(p, BendingAnimPacket.NONE);
		if (ch.t < Math.max(1, AuraConfig.MAGE_CHRONO_FIELD_HOLD_TICKS)) bubble(p, now);
		else haste(p, now);
	}

	private static boolean tickCharge(ServerPlayer p, Charge ch) {
		if (!p.isAlive() || !isChrono(p) || !Mage.holdsStaff(p)) {
			NetworkHandler.sendBendAnim(p, BendingAnimPacket.NONE);
			return false;
		}
		ch.t++;
		int hold = Math.max(1, AuraConfig.MAGE_CHRONO_FIELD_HOLD_TICKS);
		if (ch.t == hold) {
			NetworkHandler.sendBendAnim(p, BendingAnimPacket.WAND_RAISE);
			sound(p.serverLevel(), p.position(), AuraSounds.CHRONO_TICK, 0.7f, 1.5f);
		}
		// held: the Haste field's ring shows where it will stand
		if (ch.t >= hold && ch.t % 3 == 0) {
			double grow = Math.min(1.0, (ch.t - hold + 3) / 15.0);
			AuraFx.ring(p.serverLevel(), p.getX(), p.getY() + 0.1, p.getZ(), Math.max(0.5, AuraConfig.MAGE_CHRONO_HASTE_RADIUS) * grow, AuraFx.dust(TEAL, 0.9f), 24);
		}
		return true;
	}

	private static void bubble(ServerPlayer p, long now) {
		if (!Mage.spend(p, Mage.price(p, Ability.TEMPO_FIELD, AuraConfig.MAGE_CHRONO_BUBBLE_COST))) return;
		ServerLevel level = p.serverLevel();
		Vec3 eye = p.getEyePosition();
		double range = Math.max(2, AuraConfig.MAGE_CHRONO_BUBBLE_RANGE);
		Vec3 at = level.clip(new ClipContext(eye, eye.add(p.getLookAngle().scale(range)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getLocation();
		Zone z = new Zone(p.getUUID(), level, at, Math.max(1, AuraConfig.MAGE_CHRONO_BUBBLE_RADIUS), Math.max(20, AuraConfig.MAGE_CHRONO_BUBBLE_TICKS), false);
		ZONES.add(z);
		streak(level, Mage.tipPointed(p), at, 0.8f);
		sound(level, at, AuraSounds.CHRONO_BUBBLE, 1.0f, 0.95f + level.random.nextFloat() * 0.1f);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_MAGE, 0);
		flipStaff(p);
		AuraAbilities.markUsed(p, Ability.TEMPO_FIELD, now);
	}

	private static void haste(ServerPlayer p, long now) {
		if (!Mage.spend(p, Mage.price(p, Ability.TEMPO_FIELD, AuraConfig.MAGE_CHRONO_HASTE_COST))) return;
		ServerLevel level = p.serverLevel();
		Zone z = new Zone(p.getUUID(), level, p.position(), Math.max(1, AuraConfig.MAGE_CHRONO_HASTE_RADIUS), Math.max(20, AuraConfig.MAGE_CHRONO_HASTE_TICKS), true);
		ZONES.add(z);
		sound(level, z.c, AuraSounds.CHRONO_HASTE, 1.0f, 0.95f + level.random.nextFloat() * 0.1f);
		AuraFx.particles(level, ParticleTypes.FLASH, z.c.x, z.c.y + 0.5, z.c.z, 1, 0, 0, 0, 0);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_MAGE, 1);
		flipStaff(p);
		AuraAbilities.markUsed(p, Ability.TEMPO_FIELD, now);
	}

	/** Returns false once the field is gone. */
	private static boolean tickZone(MinecraftServer server, Zone z, long now) {
		z.t++;
		ServerPlayer owner = online(server, z.owner);
		if (owner == null || z.t > z.ticks) return false;
		ServerLevel level = z.level;
		var rnd = level.getRandom();
		if (!z.haste) {
			// the bubble: motes on its skin, a slow clock face at its heart
			for (int i = 0; i < 5; i++) {
				double a = rnd.nextDouble() * Math.PI * 2, up = rnd.nextDouble() * Math.PI - Math.PI / 2;
				AuraFx.particles(level, AuraFx.dust(i % 2 == 0 ? AMBER : BRASS, 0.9f), z.c.x + Math.cos(a) * Math.cos(up) * z.r,
						z.c.y + Math.sin(up) * z.r, z.c.z + Math.sin(a) * Math.cos(up) * z.r, 1, 0, 0, 0, 0);
			}
			if (z.t % 4 == 0) clockFace(level, z.c.add(0, 0.1, 0), Math.min(2.0, z.r * 0.4), z.t / 160.0, 0.8f);
			if (z.t % 5 == 1) {
				String key = "bubble";
				for (LivingEntity e : Handhelds.enemies(owner, level, z.c, z.r)) {
					if (!z.inside(AuraFx.chest(e))) continue;
					TimeScale.slow(e, key, AuraConfig.MAGE_CHRONO_BUBBLE_SCALE, 8, owner, false);
					SpellMark.put(e, SpellMark.Kind.SLOW, 12);
				}
				slowShots(owner, level, z.c, z.r, key, AuraConfig.MAGE_CHRONO_BUBBLE_SCALE, 8);
			}
			if (z.t % 20 == 0) sound(level, z.c, AuraSounds.CHRONO_TOCK, 0.6f, 0.7f);
		} else {
			// the Haste field: a quick ring at the feet, motes rising fast
			if (z.t % 2 == 0) {
				double a = z.t * 0.3;
				AuraFx.ring(level, z.c.x, z.c.y + 0.1, z.c.z, z.r, AuraFx.dust(TEAL, 0.9f), (int) (z.r * 8) + 8);
				for (int k = 0; k < 4; k++) {
					double b = a + k * Math.PI / 2;
					AuraFx.particles(level, ParticleTypes.END_ROD, z.c.x + Math.cos(b) * z.r * 0.7, z.c.y + 0.2, z.c.z + Math.sin(b) * z.r * 0.7, 0, 0, 1, 0, 0.12);
				}
			}
			if (z.t % 5 == 1) {
				for (ServerPlayer mate : level.players()) {
					if (!z.inside(mate.position()) || !mate.isAlive() || mate.isSpectator()) continue;
					if (mate != owner && !Allies.friendly(owner, mate)) continue;
					HASTED.put(mate.getUUID(), now + 8);
					hasteModifier(mate, true);
				}
				for (ServerPlayer mate : TEST_PLAYERS.values()) {
					if (mate.level() == level && z.inside(mate.position())) HASTED.put(mate.getUUID(), now + 8);
				}
			}
			if (z.t % 20 == 0) sound(level, z.c, AuraSounds.CHRONO_TICK, 0.5f, 1.5f);
		}
		return true;
	}

	private static void hasteModifier(ServerPlayer p, boolean on) {
		AttributeInstance speed = p.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed == null) return;
		boolean has = speed.getModifier(HASTE_ID) != null;
		if (on == has) return;
		if (on) speed.addTransientModifier(new AttributeModifier(HASTE_ID, AuraConfig.MAGE_CHRONO_HASTE_SPEED, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		else speed.removeModifier(HASTE_ID);
	}

	/** Once a second for everyone in a Haste field: their running cooldowns lose HASTE_COOLDOWN_FACTOR of a second (not Ultimates). */
	static void hasteCooldowns(ServerPlayer p, long now) {
		int cut = (int) Math.round(20 * Math.max(0, AuraConfig.MAGE_CHRONO_HASTE_COOLDOWN_FACTOR));
		if (cut <= 0) return;
		for (Ability a : AuraAbilities.KEY_ORDER) {
			int left = AuraAbilities.cooldownTicksLeft(p, a, now);
			if (left > 0) AuraAbilities.setCooldown(p, a, left - cut, now);
		}
	}

	private static void tickHasted(MinecraftServer server, long now) {
		if (HASTED.isEmpty()) return;
		for (Iterator<Map.Entry<UUID, Long>> it = HASTED.entrySet().iterator(); it.hasNext(); ) {
			var e = it.next();
			ServerPlayer p = online(server, e.getKey());
			if (p == null || now > e.getValue()) {
				it.remove();
				if (p != null) hasteModifier(p, false);
				continue;
			}
			if (now % 20 == 0) hasteCooldowns(p, now);
		}
	}

	// ---------------------------------------------------------------
	// Stopped Clock (Ultimate, tap)
	// ---------------------------------------------------------------

	private static final class Clock {
		final UUID owner;
		final ServerLevel level;
		Vec3 c;
		final double r;
		final int ticks;
		/** Windup ticks in all, and how many are left (0 = time stands still). */
		final int wind;
		int windLeft;
		/** The windup tick the next (faster and faster) tick sound plays on. */
		int nextTick;
		int t;

		Clock(UUID owner, ServerLevel level, Vec3 c, double r, int ticks, int wind) {
			this.owner = owner;
			this.level = level;
			this.c = c;
			this.r = r;
			this.ticks = ticks;
			this.wind = wind;
			this.windLeft = wind;
		}
	}

	private static final Map<UUID, Clock> CLOCKS = new HashMap<>();

	/**
	 * The Ultimate key: mana now, then a windup (MAGE_CHRONO_CLOCK_WINDUP_TICKS, 5.79.1: Toast wanted one) - the pose, a clock
	 * face that spreads out round you while its hands spin and slow down, ticks that come faster - and then time stops.
	 * Stunned, frozen or dead in the windup: it fizzles (the mana is gone, no cooldown).
	 */
	static boolean stoppedClock(ServerPlayer p, long now) {
		if (CLOCKS.containsKey(p.getUUID())) {
			p.displayClientMessage(Component.literal(CLOCKS.get(p.getUUID()).windLeft > 0 ? "Your clock is already winding." : "Your clock still stands still.")
					.withStyle(ChatFormatting.GOLD), true);
			return false;
		}
		if (Mage.busy(p) || !Mage.spend(p, Mage.price(p, Ability.STOPPED_CLOCK, AuraConfig.MAGE_CHRONO_CLOCK_COST))) return false;
		ServerLevel level = p.serverLevel();
		double r = Math.max(2, AuraConfig.MAGE_CHRONO_CLOCK_RADIUS);
		int ticks = Math.max(20, AuraConfig.MAGE_CHRONO_CLOCK_TICKS);
		int wind = Math.max(0, AuraConfig.MAGE_CHRONO_CLOCK_WINDUP_TICKS);
		Clock clock = new Clock(p.getUUID(), level, p.position(), r, ticks, wind);
		CLOCKS.put(p.getUUID(), clock);
		// the pose (UltimateGestures 13): everyone near sees it wind up
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_ULTIMATE, Ultimates.variant(Ability.STOPPED_CLOCK));
		flipStaff(p);
		if (wind == 0) {
			stopTime(p, clock, now);
			return true;
		}
		sound(level, p.position(), AuraSounds.CHRONO_TICK, 1.2f, 0.7f);
		AuraFx.ring(level, p.getX(), p.getY() + 0.1, p.getZ(), 1.2, AuraFx.dust(AMBER, 1.0f), 16);
		return true;
	}

	/** Every cast turns the staff's hourglass over once, seen by everyone near (client/StaffHourglass; 5.79.1, Toast). */
	static void flipStaff(ServerPlayer p) {
		if (p.getServer() == null || TEST_PLAYERS.containsKey(p.getUUID())) return;
		for (ServerPlayer other : p.serverLevel().players()) {
			if (other == p || other.distanceToSqr(p) < 48 * 48) NetworkHandler.sendFx(other, FxPacket.CHRONO, p.getId(), "flip");
		}
	}

	/** The windup is over: everything in the radius stops. */
	private static void stopTime(ServerPlayer p, Clock clock, long now) {
		ServerLevel level = clock.level;
		clock.c = p.position();
		clock.windLeft = 0;
		double r = clock.r;
		int ticks = clock.ticks;
		int stopped = 0;
		for (LivingEntity e : Handhelds.enemies(p, level, p.position(), r)) {
			if (e instanceof Player) {
				TimeScale.slow(e, "clock", AuraConfig.MAGE_CHRONO_CLOCK_PLAYER_SCALE, ticks, p, false);
			} else if (TimeScale.isBoss(e)) {
				TimeScale.slow(e, "clock", AuraConfig.MAGE_CHRONO_CLOCK_BOSS_SCALE, ticks, p, false);
			} else {
				TimeScale.slow(e, "clock", 0, ticks, p, true);
			}
			markTarget(level, e, true);
			stopped++;
		}
		slowShots(p, level, p.position(), r, "clock", 0, ticks);
		NetworkHandler.sendTitle(p, Component.empty(), Component.literal("✦ Stopped Clock ✦").withStyle(s -> s.withColor(AMBER).withBold(true)), 3, 26, 8);
		for (ServerPlayer other : level.players()) {
			if (other.distanceToSqr(p) <= (r + 8) * (r + 8)) NetworkHandler.sendFx(other, FxPacket.CHRONO, p.getId(), "clock," + ticks);
		}
		Vec3 c = p.position();
		clockFace(level, c.add(0, 0.1, 0), r, 0, 1.4f);
		AuraFx.particles(level, ParticleTypes.FLASH, c.x, c.y + 1, c.z, 1, 0, 0, 0, 0);
		// volume 2: an Ultimate is heard further away (32 blocks)
		sound(level, c, AuraSounds.CHRONO_CLOCK_STOP, 2.0f, 1.0f);
		ImpactFeel.frame(p, c.add(0, 1, 0), r, AMBER, 60);
		com.toast.aurapoints.AuraPoints.LOGGER.info("[ultimate] {} used Stopped Clock ({} stopped)", p.getGameProfile().getName(), stopped);
		AuraAbilities.markUsed(p, Ability.STOPPED_CLOCK, now);
	}

	/** Returns false once the clock runs again (or the windup fizzled). */
	private static boolean tickClock(MinecraftServer server, Clock k, long now) {
		if (k.windLeft > 0) {
			ServerPlayer p = online(server, k.owner);
			if (p == null || !p.isAlive() || !isChrono(p) || p.level() != k.level) return false;
			k.windLeft--;
			k.c = p.position();
			// 0..1 through the windup: the face spreads out from your feet to the full radius, its hands spin and slow to a halt
			float f = 1f - k.windLeft / (float) k.wind;
			double ease = 1 - (1 - f) * (1 - f);
			if (k.windLeft % 2 == 0) clockFace(k.level, k.c.add(0, 0.1, 0), 1.2 + (k.r - 1.2) * ease, 2.5 * ease, 0.8f + 0.4f * f);
			// the ticks come faster as it winds: every 6 ticks at first, every 2 at the end
			int t = k.wind - k.windLeft;
			if (t >= k.nextTick) {
				sound(k.level, k.c, AuraSounds.CHRONO_TICK, 0.9f + 0.5f * f, 0.8f + 0.6f * f);
				k.nextTick = t + Math.max(2, Math.round(6 - 4 * f));
			}
			if (k.windLeft == 0) stopTime(p, k, now);
			return true;
		}
		k.t++;
		if (k.t > k.ticks) {
			sound(k.level, k.c, AuraSounds.CHRONO_CLOCK_RESUME, 1.5f, 1.0f);
			AuraFx.ring(k.level, k.c.x, k.c.y + 0.2, k.c.z, k.r, AuraFx.dust(PALE_GOLD, 1.4f), (int) (k.r * 14));
			return false;
		}
		// shots that fly in while time stands still stop too (the mobs were caught when it stopped)
		if (k.t % 5 == 0) {
			ServerPlayer p = online(server, k.owner);
			if (p != null && p.level() == k.level) slowShots(p, k.level, k.c, k.r, "clock", 0, k.ticks - k.t + 1);
		}
		// the face stays still: only a faint shimmer on its marks, and one tick of the long hand each second
		if (k.t % 5 == 0) clockFace(k.level, k.c.add(0, 0.1, 0), k.r, (k.t / 20) / 60.0, 1.0f);
		if (k.t % 20 == 0) sound(k.level, k.c, AuraSounds.CHRONO_TOCK, 1.0f, 0.6f);
		return true;
	}

	/** A windup that is cut short (stunned, frozen, dead): it fizzles with a dull tock. */
	private static void fizzleClock(ServerPlayer p) {
		Clock k = CLOCKS.get(p.getUUID());
		if (k == null || k.windLeft <= 0) return;
		CLOCKS.remove(p.getUUID());
		sound(k.level, p.position(), AuraSounds.CHRONO_TOCK, 0.8f, 0.5f);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_ULTIMATE, -1);
	}

	// ---------------------------------------------------------------
	// Holds and lifecycle
	// ---------------------------------------------------------------

	/** A Chronomancer hold running (key 2 or 3 held down). A Time Skip is not one: spells can be cast during it. */
	static boolean busy(ServerPlayer p) {
		UUID id = p.getUUID();
		Clock clock = CLOCKS.get(id);
		return KEY2.containsKey(id) || FIELD_CHARGE.containsKey(id) || clock != null && clock.windLeft > 0;
	}

	static byte heldPose(ServerPlayer p) {
		UUID id = p.getUUID();
		Key2 k = KEY2.get(id);
		if (k != null && k.rewinding) return BendingAnimPacket.WAND_RAISE;
		Charge ch = FIELD_CHARGE.get(id);
		if (ch != null) return ch.t >= Math.max(1, AuraConfig.MAGE_CHRONO_FIELD_HOLD_TICKS) ? BendingAnimPacket.WAND_RAISE : BendingAnimPacket.WAND_POINT;
		return BendingAnimPacket.NONE;
	}

	/** Frozen, stunned, dead: a Time Skip ends, a Rewind stops where it is, a field charge fizzles. */
	static void dropHeld(ServerPlayer p) {
		UUID id = p.getUUID();
		Key2 k = KEY2.remove(id);
		if (k != null && k.rewinding) endRewind(p, k);
		if (FIELD_CHARGE.remove(id) != null) NetworkHandler.sendBendAnim(p, BendingAnimPacket.NONE);
		Skip s = SKIPS.remove(id);
		if (s != null) endSkip(p, s);
		fizzleClock(p);
	}

	static void tickAll(MinecraftServer server) {
		long now = server.getTickCount();
		TimeScale.tickAll(server);
		if (!SKIPS.isEmpty()) {
			for (var e : new ArrayList<>(SKIPS.entrySet())) {
				ServerPlayer p = online(server, e.getKey());
				if (p == null) {
					SKIPS.remove(e.getKey());
					continue;
				}
				boolean alive;
				try {
					alive = tickSkip(p, e.getValue(), now);
				} catch (Exception ex) {
					com.toast.aurapoints.AuraPoints.LOGGER.error("Time Skip failed", ex);
					alive = false;
				}
				if (!alive && SKIPS.remove(e.getKey()) != null) endSkip(p, e.getValue());
			}
		}
		// strain empties while no Time Skip runs
		if (!STRAIN.isEmpty()) {
			float down = 1f / Math.max(1, AuraConfig.MAGE_CHRONO_STRAIN_EMPTY_TICKS);
			for (Iterator<Map.Entry<UUID, Float>> it = STRAIN.entrySet().iterator(); it.hasNext(); ) {
				var e = it.next();
				if (SKIPS.containsKey(e.getKey())) continue;
				float v = e.getValue() - down;
				ServerPlayer p = online(server, e.getKey());
				if (v <= 0) {
					it.remove();
					if (p != null) sendStrain(p, true);
					STRAIN_SENT.remove(e.getKey());
				} else {
					e.setValue(v);
					if (p != null && now % 10 == 0) sendStrain(p, false);
				}
			}
		}
		if (!KEY2.isEmpty()) {
			for (var e : new ArrayList<>(KEY2.entrySet())) {
				ServerPlayer p = online(server, e.getKey());
				if (p == null || !tickKey2(p, e.getValue(), now)) KEY2.remove(e.getKey());
			}
		}
		record(server);
		if (!DELAYING.isEmpty()) DELAYING.values().removeIf(until -> now >= until);
		tickOwed(server, now);
		if (!FIELD_CHARGE.isEmpty()) {
			for (var e : new ArrayList<>(FIELD_CHARGE.entrySet())) {
				ServerPlayer p = online(server, e.getKey());
				if (p == null || !tickCharge(p, e.getValue())) FIELD_CHARGE.remove(e.getKey());
			}
		}
		if (!ZONES.isEmpty()) ZONES.removeIf(z -> {
			try {
				return !tickZone(server, z, now);
			} catch (Exception ex) {
				com.toast.aurapoints.AuraPoints.LOGGER.error("Tempo Field failed", ex);
				return true;
			}
		});
		tickHasted(server, now);
		if (!CLOCKS.isEmpty()) CLOCKS.values().removeIf(k -> !tickClock(server, k, now));
		if (now % 200 == 0 && !CRIT_READY.isEmpty()) CRIT_READY.values().removeIf(t -> now - t > 200);
		if (now % 40 == 0 && !CONFUSED.isEmpty()) CONFUSED.values().removeIf(t -> now > t);
	}

	/** Logged out: their holds and Time Skip end, the path is forgotten. Held-back damage waits for them. */
	static void onLogout(ServerPlayer p) {
		UUID id = p.getUUID();
		KEY2.remove(id);
		FIELD_CHARGE.remove(id);
		Skip s = SKIPS.remove(id);
		if (s != null) {
			skipModifiers(p, false);
			TimeScale.clearKey("skip:" + id);
		}
		hasteModifier(p, false);
		HASTED.remove(id);
		HISTORY.remove(id);
		CRIT_READY.remove(id);
		STRAIN_SENT.remove(id);
		TimeScale.onLogout(p);
	}

	/** Respawned: as a logout, and what was held back is gone with the old life. */
	static void onRespawn(ServerPlayer p) {
		onLogout(p);
		DELAYING.remove(p.getUUID());
		OWED.removeIf(o -> o.victim().equals(p.getUUID()));
		STRAIN.remove(p.getUUID());
		sendStrain(p, true);
	}

	/** The Chronomancer branch was left: everything it had running ends now (fields, the clock, the Delay window). */
	static void endBranch(ServerPlayer p) {
		UUID id = p.getUUID();
		Skip s = SKIPS.remove(id);
		if (s != null) endSkip(p, s);
		Key2 k = KEY2.remove(id);
		if (k != null && k.rewinding) endRewind(p, k);
		FIELD_CHARGE.remove(id);
		ZONES.removeIf(z -> z.owner.equals(id));
		CLOCKS.remove(id);
		DELAYING.remove(id);
		HISTORY.remove(id);
	}

	static void clearAll() {
		SKIPS.clear();
		CONFUSED.clear();
		STRAIN.clear();
		STRAIN_SENT.clear();
		CRIT_READY.clear();
		KEY2.clear();
		HISTORY.clear();
		DELAYING.clear();
		OWED.clear();
		FIELD_CHARGE.clear();
		ZONES.clear();
		HASTED.clear();
		CLOCKS.clear();
		landing = false;
		TimeScale.clearAll();
	}

	// ---------------------------------------------------------------
	// Dev test hooks (ChronoDevTest)
	// ---------------------------------------------------------------

	public static boolean devDelaying(ServerPlayer p) {
		return DELAYING.containsKey(p.getUUID());
	}

	public static int devOwed(ServerPlayer p) {
		int n = 0;
		for (Owed o : OWED) if (o.victim().equals(p.getUUID())) n++;
		return n;
	}

	public static int devHistory(ServerPlayer p) {
		ArrayDeque<Snap> path = HISTORY.get(p.getUUID());
		return path == null ? 0 : path.size();
	}

	/** Dev: a path for a fake player (they don't tick), oldest first. */
	public static void devRecord(ServerPlayer p, Vec3 at, float health) {
		ArrayDeque<Snap> path = HISTORY.computeIfAbsent(p.getUUID(), x -> new ArrayDeque<>());
		path.addLast(new Snap(p.level().dimension(), at.x, at.y, at.z, p.getYRot(), p.getXRot(), health));
	}

	public static void devSetStrain(ServerPlayer p, float v) {
		STRAIN.put(p.getUUID(), v);
	}

	public static boolean devHasted(ServerPlayer p) {
		return HASTED.containsKey(p.getUUID());
	}

	public static int devZones() {
		return ZONES.size();
	}

	public static boolean devClock(ServerPlayer p) {
		return CLOCKS.containsKey(p.getUUID());
	}

	/** Dev: tick one fake player's holds (they aren't in the player list). */
	public static void devTick(ServerPlayer p, long now) {
		UUID id = p.getUUID();
		Skip s = SKIPS.get(id);
		if (s != null && !tickSkip(p, s, now)) {
			SKIPS.remove(id);
			endSkip(p, s);
		}
		Key2 k = KEY2.get(id);
		if (k != null && !tickKey2(p, k, now)) KEY2.remove(id);
		Charge ch = FIELD_CHARGE.get(id);
		if (ch != null && !tickCharge(p, ch)) FIELD_CHARGE.remove(id);
	}

	public static void devHaste(ServerPlayer p, long now) {
		hasteCooldowns(p, now);
	}

	public static int devMisses;

	/** Dev: confuse {@code e} as a Time Skip would (players refused). */
	public static boolean devConfuse(Entity e) {
		return e.getServer() != null && confuse(e, e.getServer().getTickCount());
	}

	public static boolean devSkipPress(ServerPlayer p, long now) {
		return skipPress(p, now);
	}

	public static boolean devDelayPress(ServerPlayer p, long now) {
		return delayPress(p, now);
	}

	public static boolean devFieldPress(ServerPlayer p, long now) {
		return fieldPress(p, now);
	}

	/** Dev: strain hits dealt so far (test players can't take damage, so ChronoDevTest counts these). */
	public static int devStrainHits;

	public static boolean devStoppedClock(ServerPlayer p, long now) {
		return stoppedClock(p, now);
	}

	/** Dev: true while a Stopped Clock is still winding up. */
	public static boolean devClockWinding(ServerPlayer p) {
		Clock k = CLOCKS.get(p.getUUID());
		return k != null && k.windLeft > 0;
	}

	/** Dev: runs a winding clock to the moment time stops. */
	public static void devWindClock(ServerPlayer p, long now) {
		Clock k = CLOCKS.get(p.getUUID());
		for (int i = 0; k != null && k.windLeft > 0 && i < 1000; i++) {
			if (!tickClock(p.getServer(), k, now + i)) CLOCKS.remove(p.getUUID());
		}
	}

	public static void devBolt(ServerPlayer p, boolean charged, long now) {
		fireBolt(p, charged, AuraFx.chest(p), now);
	}

	public static double devCostFactor(ServerPlayer p) {
		return costFactor(p);
	}

	public static double devRegenFactor(ServerPlayer p) {
		return regenFactor(p);
	}

	public static boolean devRewinding(ServerPlayer p) {
		Key2 k = KEY2.get(p.getUUID());
		return k != null && k.rewinding;
	}

	/** Dev: run the server-wide part once (zones, clocks, owed damage, strain) without the player list. */
	public static void devTickAll(MinecraftServer server) {
		tickAll(server);
	}

	public static void devTickZones(MinecraftServer server, long now) {
		ZONES.removeIf(z -> !tickZone(server, z, now));
		tickHasted(server, now);
	}

	public static void devTickOwed(MinecraftServer server, long now) {
		tickOwed(server, now);
	}

	public static void devEndBranch(ServerPlayer p) {
		endBranch(p);
	}
}
