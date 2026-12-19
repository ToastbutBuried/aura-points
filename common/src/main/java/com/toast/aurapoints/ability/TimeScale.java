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
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.AbstractHurtingProjectile;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.entity.projectile.ShulkerBullet;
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
 * <li>Players: movement (and flying) speed and swing speed scaled by a transient modifier; never below
 * MAGE_CHRONO_PLAYER_MIN_SCALE: nobody is fully frozen by time.</li>
 * <li>Other living things (5.82.2): real slow motion. Their velocity stays the real one, but each travel step moves them
 * only the scale's share of it and every change to it (gravity, drag, walking push, climbing) counts only that share
 * ({@link #beforeTravel}, {@link #scaleMove}, {@link #afterTravel}); jumps, leaps and knockback keep their real arc,
 * flown slowly. Their AI runs only on that share of ticks ({@code mixin/MobMixin} asks {@link #skipAi}).</li>
 * <li>Projectiles: their speed scaled, gravity added by hand at the scaled rate; all put back when time runs again.</li>
 * <li>Stopped mobs hang in place; with a keeper ({@link #slow} {@code keepHits}) hits on them are kept, not dealt, and land
 * as one hit from the keeper when they run again (capped at MAGE_CHRONO_CLOCK_STORE_CAP).</li>
 * </ul>
 * Entities we took gravity from carry {@link #HELD_TAG}, so one saved while held (chunk unloaded) gets it back on load:
 * {@link #NOGRAV_TAG} = it had no gravity before, and projectiles keep their scale, push and stopped velocity in tags
 * ({@link #onLoad}). Stopped projectiles don't tick at all ({@code mixin/ServerLevelMixin} asks {@link #skipTick}).
 */
public final class TimeScale {

	private TimeScale() {
	}

	/** The speed modifier on slowed things (public: the client FOV mixin looks for it). */
	public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("aurapoints", "time_scale");
	/** On entities whose gravity we switched off; AuraPoints' entity-join hook gives it back if one was saved like that. */
	public static final String HELD_TAG = "aurapoints_time_held";
	/** With HELD_TAG: it had no gravity of its own (fireballs, wind charges, no-gravity mobs). */
	public static final String NOGRAV_TAG = "aurapoints_time_nograv";
	/** Projectiles, with HELD_TAG: "s:" the scale it is at, "a:" its push before, "v:x,y,z" its velocity while stopped. */
	private static final String SCALE_TAG = "aurapoints_time_s:", ACCEL_TAG = "aurapoints_time_a:", VEL_TAG = "aurapoints_time_v:";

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
		/** A creeper's fuse: share of a tick owed (5.82.2). */
		double fuseAcc;
		/** Projectiles: gravity and push taken away, the velocity while stopped. */
		double gravity;
		boolean noGravity;
		double accel = -1;
		Vec3 held = Vec3.ZERO;
		/** Projectiles: the velocity we left it with last tick (its own change since then is scaled, see hold). */
		Vec3 last = Vec3.ZERO;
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
		return e instanceof com.toast.aurapoints.arena.WaveBoss || e.getType().is(com.toast.aurapoints.AuraTags.BOSS) || e.getType().is(com.toast.aurapoints.AuraTags.BOSSES);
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

	// ---- slow motion for mobs (5.82.2): wraps one travel step (mixin/LivingEntityTimeMixin + EntityMixin)
	/** The mob in its slowed travel step right now (server thread only), its scale, its velocity before, and around its move. */
	private static Entity moving;
	private static double movingScale;
	private static Vec3 travelStart, movePre, movePost;

	/** Before a living thing's travel step: a slowed (not stopped) mob, not a player, gets slow motion for this step. */
	public static void beforeTravel(LivingEntity l) {
		moving = null;
		if (ENTRIES.isEmpty() || l instanceof Player || l.level().isClientSide()) return;
		Entry entry = ENTRIES.get(l);
		if (entry == null || entry.applied <= 0 || entry.applied >= 0.999) return;
		moving = l;
		movingScale = entry.applied;
		travelStart = l.getDeltaMovement();
		movePre = movePost = null;
	}

	/** From Entity.move: the slowed mob in its travel step moves only its scale's share of its velocity. */
	public static Vec3 scaleMove(Entity e, Vec3 movement) {
		if (e != moving || moving == null) return movement;
		movePre = e.getDeltaMovement();
		return movement.scale(movingScale);
	}

	public static void afterMove(Entity e) {
		if (e == moving && moving != null && movePre != null) movePost = e.getDeltaMovement();
	}

	/**
	 * After the travel step: of what it did to the velocity, only the scale's share is kept, so gravity, drag and pushes act
	 * slowly. What a collision did in the move (stopped by a wall, landed, bounced) stays whole.
	 */
	public static void afterTravel(LivingEntity l) {
		if (moving != l || l == null) {
			moving = null;
			return;
		}
		moving = null;
		double s = movingScale;
		Vec3 v0 = travelStart, v1 = l.getDeltaMovement();
		Vec3 pre = movePre, post = movePost;
		double x = axis(v0.x, v1.x, pre == null ? 0 : pre.x, post == null ? 0 : post.x, pre != null && post != null, s);
		double y = axis(v0.y, v1.y, pre == null ? 0 : pre.y, post == null ? 0 : post.y, pre != null && post != null, s);
		double z = axis(v0.z, v1.z, pre == null ? 0 : pre.z, post == null ? 0 : post.z, pre != null && post != null, s);
		l.setDeltaMovement(x, y, z);
	}

	private static double axis(double v0, double v1, double pre, double post, boolean moved, double s) {
		// the move changed this axis: a collision (or a bounce, a slowing block) - that part stays whole
		if (moved && Math.abs(post - pre) > 1.0e-9) return post + (v1 - post) * s;
		return v0 + (v1 - v0) * s;
	}

	/** From mixin/CreeperTimeMixin: a slowed creeper's fuse moves only on its share of ticks (a stopped one is handled by hold). */
	public static int fuseStep(Creeper creeper, int dir) {
		if (dir == 0 || ENTRIES.isEmpty() || creeper.level().isClientSide()) return dir;
		Entry entry = ENTRIES.get(creeper);
		if (entry == null || entry.applied <= 0 || entry.applied >= 0.999) return dir;
		entry.fuseAcc += entry.applied;
		if (entry.fuseAcc >= 1) {
			entry.fuseAcc -= 1;
			return dir;
		}
		return 0;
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
		// mobs are slowed in their travel step (beforeTravel) instead: a speed modifier on top would slow their walk twice
		boolean player = l instanceof Player;
		modifier(l.getAttribute(Attributes.MOVEMENT_SPEED), player ? s - 1 : 0);
		modifier(l.getAttribute(Attributes.FLYING_SPEED), player ? s - 1 : 0);
		// ticket #31 (5.84.7): a slowed player falls slowly too - gravity x SLOWED_PLAYER_GRAVITY, the jump cut to its square
		// root so a jump still reaches the same height, only slower (low gravity alone made them jump far higher)
		double grav = player && s < 0.999 ? Math.max(0.05, Math.min(1.0, AuraConfig.MAGE_CHRONO_SLOWED_PLAYER_GRAVITY)) : 1.0;
		modifier(l.getAttribute(Attributes.GRAVITY), grav - 1);
		modifier(l.getAttribute(Attributes.JUMP_STRENGTH), s <= 0 ? -1 : Math.sqrt(grav) - 1);
		if (l instanceof Player) modifier(l.getAttribute(Attributes.ATTACK_SPEED), s - 1);
		if (s <= 0 && was > 0 && !(l instanceof Player)) {
			// stopped: it hangs where it is, facing where it looked
			entry.mobNoGravity = l.isNoGravity();
			l.setNoGravity(true);
			l.addTag(HELD_TAG);
			if (entry.mobNoGravity) l.addTag(NOGRAV_TAG);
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
			l.removeTag(NOGRAV_TAG);
		}
	}

	private static void setProjectile(Entry entry, Projectile pr, double was, double s) {
		if (was >= 0.999) {
			// first slow: take its gravity (added back by hand, at the slow rate) and its push (fireballs)
			entry.gravity = pr.getGravity();
			entry.noGravity = pr.isNoGravity();
			pr.setNoGravity(true);
			pr.addTag(HELD_TAG);
			if (entry.noGravity) pr.addTag(NOGRAV_TAG);
			if (pr instanceof AbstractHurtingProjectile h) {
				entry.accel = h.accelerationPower;
				pr.addTag(ACCEL_TAG + entry.accel);
			}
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
		removeTags(pr, SCALE_TAG, VEL_TAG);
		if (s >= 0.999) {
			pr.setNoGravity(entry.noGravity);
			pr.removeTag(HELD_TAG);
			pr.removeTag(NOGRAV_TAG);
			removeTags(pr, ACCEL_TAG);
		} else {
			// saved with the chunk like this? onLoad puts it back from these
			pr.addTag(SCALE_TAG + (float) s);
			if (s <= 0) pr.addTag(VEL_TAG + (float) real.x + "," + (float) real.y + "," + (float) real.z);
		}
		entry.last = pr.getDeltaMovement();
		pr.hurtMarked = true;
	}

	private static void removeTags(Entity e, String... prefixes) {
		if (e.getTags().isEmpty()) return;
		for (String t : new ArrayList<>(e.getTags())) {
			for (String pre : prefixes) {
				if (t.startsWith(pre)) {
					e.removeTag(t);
					break;
				}
			}
		}
	}

	private static String tagValue(Entity e, String prefix) {
		for (String t : e.getTags()) if (t.startsWith(prefix)) return t.substring(prefix.length());
		return null;
	}

	/**
	 * An entity joins a level carrying HELD_TAG but no time on it (saved while held, chunk unloaded): its gravity,
	 * full speed and push come back. From AuraPoints.onTimeHeldLoads.
	 */
	public static void onLoad(Entity e) {
		if (!e.getTags().contains(HELD_TAG) || slowed(e)) return;
		e.setNoGravity(e.getTags().contains(NOGRAV_TAG));
		if (e instanceof Projectile pr) {
			try {
				String vel = tagValue(pr, VEL_TAG), sc = tagValue(pr, SCALE_TAG), acc = tagValue(pr, ACCEL_TAG);
				if (vel != null) {
					String[] xyz = vel.split(",");
					pr.setDeltaMovement(Double.parseDouble(xyz[0]), Double.parseDouble(xyz[1]), Double.parseDouble(xyz[2]));
				} else if (sc != null) {
					double s = Double.parseDouble(sc);
					if (s > 0 && s < 1) pr.setDeltaMovement(pr.getDeltaMovement().scale(1 / s));
				}
				if (acc != null && pr instanceof AbstractHurtingProjectile h) h.accelerationPower = Double.parseDouble(acc);
			} catch (RuntimeException ignored) {
				// a broken tag: it keeps what it was saved with
			}
			removeTags(pr, SCALE_TAG, VEL_TAG, ACCEL_TAG);
		}
		e.removeTag(HELD_TAG);
		e.removeTag(NOGRAV_TAG);
	}

	/** From mixin/ServerLevelMixin before an entity's tick: a stopped projectile doesn't tick (no flight, no hits, no aging). */
	public static boolean skipTick(Entity e) {
		if (ENTRIES.isEmpty() || !(e instanceof Projectile)) return false;
		Entry entry = ENTRIES.get(e);
		return entry != null && entry.applied <= 0;
	}

	/**
	 * From mixin/ProjectileMixin just before a projectile is deflected: it gets its real velocity and push back for the
	 * moment, so the deflection (a shield halves and turns it, a punch aims it) works on those; {@link #onDeflect} slows the result.
	 */
	public static void beforeDeflect(Projectile pr) {
		if (ENTRIES.isEmpty() || pr.level().isClientSide()) return;
		Entry entry = ENTRIES.get(pr);
		if (entry == null || entry.applied >= 0.999) return;
		double s = entry.applied;
		pr.setDeltaMovement(s <= 0 ? entry.held : pr.getDeltaMovement().scale(1 / s));
		if (pr instanceof AbstractHurtingProjectile h && entry.accel >= 0) h.accelerationPower = entry.accel;
	}

	/** From mixin/ProjectileMixin after a deflection: the new real velocity and push are slowed (or held) like the old ones. */
	public static void onDeflect(Projectile pr) {
		if (ENTRIES.isEmpty() || pr.level().isClientSide()) return;
		Entry entry = ENTRIES.get(pr);
		if (entry == null || entry.applied >= 0.999) return;
		double s = entry.applied;
		Vec3 real = pr.getDeltaMovement();
		if (pr instanceof AbstractHurtingProjectile h && entry.accel >= 0) {
			// onDeflection set a new push (0.1, or half): that is the real one now
			entry.accel = h.accelerationPower;
			removeTags(pr, ACCEL_TAG);
			pr.addTag(ACCEL_TAG + entry.accel);
			h.accelerationPower = entry.accel * s;
		}
		if (s <= 0) {
			entry.held = real;
			pr.setDeltaMovement(Vec3.ZERO);
			removeTags(pr, VEL_TAG);
			pr.addTag(VEL_TAG + (float) real.x + "," + (float) real.y + "," + (float) real.z);
		} else {
			pr.setDeltaMovement(real.scale(s));
		}
		entry.last = pr.getDeltaMovement();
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
			} else {
				Vec3 v = pr.getDeltaMovement();
				if (!(pr instanceof AbstractArrow a && ((com.toast.aurapoints.mixin.AbstractArrowAccessor) a).aurapoints$inGround()) && !(pr instanceof FishingHook)) {
					v = scaledChange(entry.last, v, s);
					if (pr instanceof ShulkerBullet b) {
						// it steers itself to a full-speed heading: never faster than that heading at this scale
						var acc = (com.toast.aurapoints.mixin.ShulkerBulletAccessor) b;
						double cap = Math.sqrt(acc.aurapoints$tdx() * acc.aurapoints$tdx() + acc.aurapoints$tdy() * acc.aurapoints$tdy() + acc.aurapoints$tdz() * acc.aurapoints$tdz()) * s;
						if (cap > 0 && v.lengthSqr() > cap * cap) v = v.scale(cap / v.length());
					}
				}
				if (!entry.noGravity && entry.gravity > 0) {
					// gravity per real tick at scale s: s (slower time) times s (the slowed speed it acts on)
					v = v.add(0, -entry.gravity * s * s, 0);
				}
				pr.setDeltaMovement(v);
			}
			entry.last = pr.getDeltaMovement();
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

	/**
	 * What the projectile did to its own velocity this tick (drag, water, a rocket's boost, steering, a push) happened in a
	 * full tick, but only {@code s} of a tick passed for it: only that share of the change is kept. A sudden drop (it hit
	 * something and bounced, or ran into a wall) is a collision, not a force over time, and is kept whole.
	 */
	public static Vec3 scaledChange(Vec3 last, Vec3 now, double s) {
		Vec3 d = now.subtract(last);
		double lastLen = last.length();
		boolean collision = d.length() > 0.45 * lastLen + 0.02 && now.length() <= lastLen * 1.1;
		return collision ? now : last.add(d.scale(s));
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
