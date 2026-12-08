package com.toast.aurapoints.ability;

import com.toast.aurapoints.config.AuraConfig;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractHurtingProjectile;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * Slowed and stopped time (5.78.0, the Chronomancer): every entity can have a time scale, 1 = normal, 0 = stopped,
 * from several sources at once (Time Skip, a Tempo Field bubble, a Chrono Bolt, Stasis, the Stopped Clock), each with its
 * own end. The lowest scale wins.
 * <ul>
 * <li>Living things: movement (and flying) speed scaled by a transient modifier, players also swing slower. Mobs run
 * their AI only on that share of ticks ({@code mixin/MobMixin} asks {@link #skipAi}), so they also attack and aim slower.
 * Players never go below MAGE_CHRONO_PLAYER_MIN_SCALE: nobody is fully frozen by time.</li>
 * <li>Projectiles: their speed scaled, gravity added by hand at the scaled rate; all put back when time runs again.</li>
 * <li>Stopped mobs hang in place; with a keeper ({@link #slow} {@code keepHits}) hits on them are kept, not dealt, and land
 * as one hit from the keeper when they run again (capped at MAGE_CHRONO_CLOCK_STORE_CAP).</li>
 * </ul>
 * Entities we took gravity from carry {@link #HELD_TAG}, so one saved while held (chunk unloaded) gets it back on load.
 */
public final class TimeScale {

	private TimeScale() {
	}

	private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("aurapoints", "time_scale");
	/** On entities whose gravity we switched off; AuraPoints' entity-join hook gives it back if one was saved like that. */
	public static final String HELD_TAG = "aurapoints_time_held";

	private static final class Src {
		double scale;
		long until;
		UUID by;
		boolean keep;
	}

	private static final class Entry {
		final Entity e;
		final Map<String, Src> srcs = new HashMap<>();
		/** The scale the entity is set to now. */
		double applied = 1;
		/** Mob AI: share of a tick owed. */
		double acc;
		/** Projectiles: gravity and push taken away, the velocity while stopped. */
		double gravity;
		boolean noGravity;
		double accel = -1;
		Vec3 held = Vec3.ZERO;
		/** Stopped mobs: gravity and facing kept. */
		boolean mobNoGravity;
		float yRot, xRot, headRot, bodyRot;
		/** Hits kept while stopped, for whom. */
		float stored;
		UUID keeper;

		Entry(Entity e) {
			this.e = e;
		}

		double min() {
			double m = 1;
			for (Src s : srcs.values()) m = Math.min(m, s.scale);
			return m;
		}

		Src keeping() {
			for (Src s : srcs.values()) if (s.keep && s.scale <= 0) return s;
			return null;
		}
	}

	/** Identity keys (Entity keeps Object's equals): only entities we touched, server side. */
	private static final Map<Entity, Entry> ENTRIES = new HashMap<>();
	/** True while kept hits land (they aren't kept again). */
	private static boolean releasing;

	public static boolean isBoss(Entity e) {
		return e.getType().is(com.toast.aurapoints.AuraTags.BOSS) || e.getType().is(com.toast.aurapoints.AuraTags.BOSSES);
	}

	/**
	 * Slows {@code e} to {@code scale} for {@code ticks} under {@code key} (the same key again refreshes it). Players are
	 * clamped to MAGE_CHRONO_PLAYER_MIN_SCALE. {@code keepHits} (scale 0 only, not players): hits are kept for {@code by}.
	 */
	public static void slow(Entity e, String key, double scale, int ticks, ServerPlayer by, boolean keepHits) {
		if (e == null || e.level().isClientSide() || e.isRemoved() || ticks <= 0 || e.getServer() == null) return;
		if (!(e instanceof LivingEntity) && !(e instanceof Projectile)) return;
		if (e instanceof Player && !(e instanceof ServerPlayer)) return;
		double s = Math.max(0, Math.min(1, scale));
		if (e instanceof Player) s = Math.max(s, Math.max(0.05, AuraConfig.MAGE_CHRONO_PLAYER_MIN_SCALE));
		if (s >= 0.999) return;
		long now = e.getServer().getTickCount();
		Entry entry = ENTRIES.computeIfAbsent(e, Entry::new);
		Src src = entry.srcs.computeIfAbsent(key, k -> new Src());
		src.scale = s;
		src.until = Math.max(src.until, now + ticks);
		src.by = by == null ? null : by.getUUID();
		src.keep = keepHits && s <= 0 && !(e instanceof Player);
		update(entry);
	}

	/** Ends one source now (a Time Skip that stops). */
	public static void clear(Entity e, String key) {
		Entry entry = ENTRIES.get(e);
		if (entry == null || entry.srcs.remove(key) == null) return;
		if (entry.srcs.isEmpty()) {
			restore(entry);
			ENTRIES.remove(e);
		} else {
			update(entry);
		}
	}

	/** Ends every source called {@code key}, on everything (a Time Skip's slow when it stops). */
	public static void clearKey(String key) {
		if (ENTRIES.isEmpty()) return;
		for (Entry entry : new ArrayList<>(ENTRIES.values())) clear(entry.e, key);
	}

	/** 1 = normal time, 0 = stopped. */
	public static double scale(Entity e) {
		Entry entry = ENTRIES.isEmpty() ? null : ENTRIES.get(e);
		return entry == null ? 1 : entry.applied;
	}

	public static boolean slowed(Entity e) {
		return scale(e) < 0.999;
	}

	public static boolean stopped(Entity e) {
		return scale(e) <= 0;
	}

	/** From mixin/MobMixin before a mob's AI step: true = skip this one (it runs on a share of ticks = its scale). */
	public static boolean skipAi(Mob mob) {
		if (ENTRIES.isEmpty()) return false;
		Entry entry = ENTRIES.get(mob);
		if (entry == null || entry.applied >= 0.999) return false;
		entry.acc += entry.applied;
		if (entry.acc >= 1) {
			entry.acc -= 1;
			return false;
		}
		return true;
	}

	/**
	 * A hit on a stopped mob with a keeper (AuraPoints.onIncomingDamage): kept instead of dealt. True = cancel the hit.
	 */
	public static boolean keepHit(LivingEntity victim, DamageSource source, float amount) {
		if (releasing || ENTRIES.isEmpty() || amount <= 0) return false;
		Entry entry = ENTRIES.get(victim);
		if (entry == null || entry.applied > 0 || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return false;
		Src keep = entry.keeping();
		if (keep == null) return false;
		float cap = Math.max(0, AuraConfig.MAGE_CHRONO_CLOCK_STORE_CAP);
		entry.stored = Math.min(cap, entry.stored + amount);
		entry.keeper = keep.by;
		if (victim.level() instanceof ServerLevel level) {
			Vec3 c = AuraFx.chest(victim);
			AuraFx.particles(level, AuraFx.dust(Chronomancer.AMBER, 0.8f), c.x, c.y, c.z, 6, 0.25, 0.3, 0.25, 0);
			AuraFx.particles(level, ParticleTypes.CRIT, c.x, c.y, c.z, 3, 0.2, 0.2, 0.2, 0.05);
			level.playSound(null, c.x, c.y, c.z, AuraSounds.AMETHYST_BLOCK_HIT.value(), net.minecraft.sounds.SoundSource.PLAYERS, 0.8f, 0.6f + entry.stored / Math.max(1f, cap));
		}
		return true;
	}

	/** Every server tick: sources run out, stopped things are held, slowed projectiles fall at their slow rate. */
	public static void tickAll(MinecraftServer server) {
		if (ENTRIES.isEmpty()) return;
		long now = server.getTickCount();
		for (Iterator<Map.Entry<Entity, Entry>> it = ENTRIES.entrySet().iterator(); it.hasNext(); ) {
			Entry entry = it.next().getValue();
			Entity e = entry.e;
			if (e.isRemoved() || e instanceof LivingEntity l && !l.isAlive()) {
				it.remove();
				continue;
			}
			boolean ended = entry.srcs.values().removeIf(s -> s.until <= now);
			if (entry.srcs.isEmpty()) {
				restore(entry);
				it.remove();
				continue;
			}
			if (ended) update(entry);
			hold(entry);
		}
	}

	/** The lowest scale of the sources, put on the entity if it changed. */
	private static void update(Entry entry) {
		double s = entry.min();
		if (Math.abs(s - entry.applied) < 1.0e-4) return;
		double was = entry.applied;
		Entity e = entry.e;
		if (e instanceof Projectile pr) {
			setProjectile(entry, pr, was, s);
		} else if (e instanceof LivingEntity l) {
			setLiving(entry, l, was, s);
		}
		entry.applied = s;
		// time runs again for a stopped mob: what was kept lands now
		if (was <= 0 && s > 0) release(entry);
	}

	/** Time back to normal: everything we changed goes back. */
	private static void restore(Entry entry) {
		Entity e = entry.e;
		double was = entry.applied;
		if (was < 0.999) {
			if (e instanceof Projectile pr) setProjectile(entry, pr, was, 1);
			else if (e instanceof LivingEntity l) setLiving(entry, l, was, 1);
		}
		entry.applied = 1;
		if (was <= 0) release(entry);
	}

	private static void setLiving(Entry entry, LivingEntity l, double was, double s) {
		modifier(l.getAttribute(Attributes.MOVEMENT_SPEED), s - 1);
		modifier(l.getAttribute(Attributes.FLYING_SPEED), s - 1);
		modifier(l.getAttribute(Attributes.JUMP_STRENGTH), s <= 0 ? -1 : 0);
		if (l instanceof Player) modifier(l.getAttribute(Attributes.ATTACK_SPEED), s - 1);
		if (s <= 0 && was > 0 && !(l instanceof Player)) {
			// stopped: it hangs where it is, facing where it looked
			entry.mobNoGravity = l.isNoGravity();
			l.setNoGravity(true);
			l.addTag(HELD_TAG);
			l.setDeltaMovement(Vec3.ZERO);
			entry.yRot = l.getYRot();
			entry.xRot = l.getXRot();
			entry.headRot = l.getYHeadRot();
			entry.bodyRot = l.yBodyRot;
			if (l instanceof Mob mob) mob.getNavigation().stop();
			l.stopUsingItem();
		} else if (was <= 0 && s > 0 && !(l instanceof Player)) {
			l.setNoGravity(entry.mobNoGravity);
			l.removeTag(HELD_TAG);
		}
	}

	private static void setProjectile(Entry entry, Projectile pr, double was, double s) {
		if (was >= 0.999) {
			// first slow: take its gravity (added back by hand, at the slow rate) and its push (fireballs)
			entry.gravity = pr.getGravity();
			entry.noGravity = pr.isNoGravity();
			pr.setNoGravity(true);
			pr.addTag(HELD_TAG);
			if (pr instanceof AbstractHurtingProjectile h) entry.accel = h.accelerationPower;
		}
		Vec3 v = pr.getDeltaMovement();
		Vec3 real = was <= 0 ? entry.held : was >= 0.999 ? v : v.scale(1 / was);
		if (s <= 0) {
			entry.held = real;
			pr.setDeltaMovement(Vec3.ZERO);
		} else {
			pr.setDeltaMovement(real.scale(Math.min(1, s)));
		}
		if (pr instanceof AbstractHurtingProjectile h && entry.accel >= 0) h.accelerationPower = entry.accel * Math.min(1, s);
		if (s >= 0.999) {
			pr.setNoGravity(entry.noGravity);
			pr.removeTag(HELD_TAG);
		}
		pr.hurtMarked = true;
	}

	private static void modifier(AttributeInstance attr, double amount) {
		if (attr == null) return;
		attr.removeModifier(ID);
		if (Math.abs(amount) > 1.0e-4) attr.addTransientModifier(new AttributeModifier(ID, amount, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
	}

	/** Every tick while slowed: stopped mobs stay put, projectiles fall at the slow rate. */
	private static void hold(Entry entry) {
		Entity e = entry.e;
		double s = entry.applied;
		if (e instanceof Projectile pr) {
			if (s <= 0) {
				pr.setDeltaMovement(Vec3.ZERO);
			} else if (!entry.noGravity && entry.gravity > 0) {
				// gravity per real tick at scale s: s (slower time) times s (the slowed speed it acts on)
				pr.setDeltaMovement(pr.getDeltaMovement().add(0, -entry.gravity * s * s, 0));
			}
			pr.hurtMarked = true;
			return;
		}
		if (s > 0 || !(e instanceof LivingEntity l) || l instanceof Player) return;
		l.setDeltaMovement(Vec3.ZERO);
		l.setYRot(entry.yRot);
		l.setXRot(entry.xRot);
		l.setYHeadRot(entry.headRot);
		l.setYBodyRot(entry.bodyRot);
		if (l instanceof Mob mob) {
			mob.getNavigation().stop();
			mob.setJumping(false);
		}
		if (l instanceof Creeper creeper) creeper.setSwellDir(-1);
	}

	/** The hits kept on a stopped mob land as one, from the keeper. */
	private static void release(Entry entry) {
		float amount = entry.stored;
		entry.stored = 0;
		if (amount <= 0 || !(entry.e instanceof LivingEntity victim) || !victim.isAlive() || victim.getServer() == null) return;
		ServerPlayer keeper = entry.keeper == null ? null : Chronomancer.online(victim.getServer(), entry.keeper);
		DamageSource source = keeper != null ? victim.damageSources().playerAttack(keeper) : victim.damageSources().generic();
		boolean was = releasing;
		releasing = true;
		int inv = victim.invulnerableTime;
		try {
			victim.invulnerableTime = 0;
			victim.hurt(source, amount);
		} finally {
			victim.invulnerableTime = Math.max(victim.invulnerableTime, inv);
			releasing = was;
		}
		if (victim.level() instanceof ServerLevel level) {
			Vec3 c = AuraFx.chest(victim);
			AuraFx.particles(level, ParticleTypes.FLASH, c.x, c.y, c.z, 1, 0, 0, 0, 0);
			AuraFx.particles(level, AuraFx.dust(Chronomancer.BRASS, 1.2f), c.x, c.y, c.z, 14, 0.35, 0.4, 0.35, 0);
			AuraFx.particles(level, ParticleTypes.CRIT, c.x, c.y, c.z, 12, 0.3, 0.3, 0.3, 0.3);
			level.playSound(null, c.x, c.y, c.z, AuraSounds.ANVIL_LAND.value(), net.minecraft.sounds.SoundSource.PLAYERS, 0.5f, 1.6f);
		}
	}

	/** A player logged out (or respawned): nothing of theirs is slowed any more. */
	public static void onLogout(ServerPlayer p) {
		Entry entry = ENTRIES.remove(p);
		if (entry != null) restore(entry);
	}

	/** Server stop: everything back as it was. */
	public static void clearAll() {
		for (Entry entry : new ArrayList<>(ENTRIES.values())) {
			entry.stored = 0;
			if (!entry.e.isRemoved()) restore(entry);
		}
		ENTRIES.clear();
		releasing = false;
	}

	// ---------------------------------------------------------------
	// Dev test hooks (ChronoDevTest)
	// ---------------------------------------------------------------

	public static float devStored(Entity e) {
		Entry entry = ENTRIES.get(e);
		return entry == null ? 0 : entry.stored;
	}

	public static int devCount() {
		return ENTRIES.size();
	}

	public static void devTick(MinecraftServer server) {
		tickAll(server);
	}
}
