package com.toast.aurapoints.ability;

import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.arena.AuraTrial;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.mixin.AbstractArrowAccessor;
import com.toast.aurapoints.network.BendingAnimPacket;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ThrownEnderpearl;
import net.minecraft.world.entity.projectile.ThrownExperienceBottle;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/**
 * Gravity's Catch (enemy shots stop in a ring in front of you and stay) and Return (they come down on somebody), and what the Moon does to shots:
 * one going round it doesn't tick at all (mixin/ServerLevelMixin), so it can't hit, explode or age; afterwards it falls and hits nobody (mixin/ProjectileMixin).
 * A trident, or anything else that is somebody's item, is never caught: it drops to the ground. A player's arrow comes back out as an item.
 */
public final class GravityShots {

	private GravityShots() {
	}

	/** Ticks from the Return until the first shot lands. */
	static final int RETURN_DELAY = 14;

	static final class Ring {
		int left, total;
	}

	/** One caught shot: what it was, and the arrow item that has to come out again (or null). */
	record Shot(String kind, ItemStack item) {
	}

	/** A Return on its way down. */
	static final class Rain {
		Vec3 at, top;
		List<Shot> shots;
		int t, done;
	}

	private static final Set<Projectile> HELD = Collections.newSetFromMap(new IdentityHashMap<>()), HARMLESS = Collections.newSetFromMap(new IdentityHashMap<>());

	// ---------------------------------------------------------------
	// Which shots
	// ---------------------------------------------------------------

	private static boolean stuck(Projectile s) {
		return s instanceof AbstractArrow && ((AbstractArrowAccessor) s).aurapoints$inGround();
	}

	/** An enemy's shot (or nobody's: a dispenser's) in full flight. No fishing hooks, pearls or xp bottles: those are no weapons. */
	static boolean enemyShot(ServerPlayer p, Projectile s) {
		if (s.isRemoved() || s.getDeltaMovement().lengthSqr() < 0.01 || HARMLESS.contains(s) || HELD.contains(s) || stuck(s)) return false;
		if (s instanceof FishingHook || s instanceof ThrownEnderpearl || s instanceof ThrownExperienceBottle) return false;
		if (s instanceof AbstractArrow a && a.isNoPhysics() || TimeScale.skipTick(s)) return false;
		Entity owner = s.getOwner();
		return owner == null || owner != p && Handhelds.enemy(p, owner);
	}

	/** Somebody's own thing, not ammunition. */
	private static boolean belonging(Projectile s) {
		return s instanceof ThrownTrident || s instanceof AbstractArrow a && a.pickup == AbstractArrow.Pickup.ALLOWED && !a.getPickupItemStackOrigin().is(ItemTags.ARROWS);
	}

	/** From mixin/ServerLevelMixin: a shot going round a moon doesn't tick by itself. */
	public static boolean holds(Entity e) {
		return !HELD.isEmpty() && e instanceof Projectile s && HELD.contains(s);
	}

	/** From mixin/ProjectileMixin: it only falls down now. */
	public static boolean harmless(Entity e) {
		return !HARMLESS.isEmpty() && e instanceof Projectile s && HARMLESS.contains(s);
	}

	static void hold(Projectile s) {
		HELD.add(s);
	}

	/** Let go: an arrow or trident falls to the ground, anything else goes out. */
	static void fall(Projectile s, Vec3 going) {
		HELD.remove(s);
		if (s.isRemoved()) return;
		if (!(s instanceof AbstractArrow)) {
			AuraFx.particles((ServerLevel) s.level(), AuraFx.dust(AuraType.GRAVITY.rgb, 1f), s.getX(), s.getY(), s.getZ(), 6, 0.1, 0.1, 0.1, 0);
			s.discard();
			return;
		}
		HARMLESS.add(s);
		s.setDeltaMovement(going);
		s.hasImpulse = true;
	}

	static void prune() {
		if (!HARMLESS.isEmpty()) HARMLESS.removeIf(s -> s.isRemoved() || stuck(s));
		if (!HELD.isEmpty()) HELD.removeIf(Entity::isRemoved);
	}

	static void clear() {
		HELD.clear();
		HARMLESS.clear();
	}

	static String devSizes() {
		return HELD.size() + " " + HARMLESS.size();
	}

	// ---------------------------------------------------------------
	// Catch
	// ---------------------------------------------------------------

	static boolean open(ServerPlayer p, long now) {
		Gravity.State s = Gravity.state(p);
		if (s.ring != null) return false;
		s.ring = new Ring();
		s.ring.left = s.ring.total = Math.max(5, AuraConfig.GRAVITY_CATCH_TICKS);
		// nobody shoots in the Training Hall: the Aura Trial hands out arrows, or there would be nothing to return
		if (AuraTrial.running(p) && s.caught.isEmpty()) {
			for (int i = 0; i < 3; i++) s.caught.add(new Shot("minecraft:arrow", null));
			s.keepUntil = now + Math.max(20, AuraConfig.GRAVITY_CATCH_KEEP_TICKS);
			tellCaught(p, s);
		}
		tellRing(p, s);
		Gravity.gesture(p, BendingAnimPacket.GRAVITY_CATCH);
		Gravity.sound(s.level, p.position(), AuraSounds.GRAVITY_CATCH_OPEN.value(), 1f, 1f);
		Casts.used(p, Ability.WRONG_WAY, now, AuraConfig.GRAVITY_CATCH_COOLDOWN_FACTOR);
		return true;
	}

	private static void tellRing(ServerPlayer p, Gravity.State s) {
		Gravity.tell(p, s.level, p.position(), "catch," + s.ring.left + "," + s.ring.total);
	}

	static void close(ServerPlayer p, Gravity.State s) {
		if (s.ring == null) return;
		s.ring.left = 0;
		tellRing(p, s);
		s.ring = null;
	}

	private static void tellCaught(ServerPlayer p, Gravity.State s) {
		StringBuilder kinds = new StringBuilder();
		for (Shot c : s.caught) kinds.append(kinds.isEmpty() ? "" : ";").append(c.kind);
		Gravity.tell(p, s.level, p.position(), "caught," + s.caught.size() + "," + kinds);
	}

	static void tick(ServerPlayer p, Gravity.State s, long now) {
		if (s.ring != null) {
			if (--s.ring.left <= 0) close(p, s);
			else {
				if (s.ring.left % 20 == 0) tellRing(p, s);
				reach(p, s, now);
			}
		}
		if (!s.caught.isEmpty()) {
			if (now >= s.keepUntil) {
				letGo(p, s);
				tellCaught(p, s);
			} else if (now % 20 == 0) tellCaught(p, s);
		}
		if (!s.rains.isEmpty()) s.rains.removeIf(r -> rain(p, s, r));
	}

	/** Whatever flies into the ring this tick or the next: a fast arrow must not slip through between two. */
	private static void reach(ServerPlayer p, Gravity.State s, long now) {
		double r = Math.max(0.5, AuraConfig.GRAVITY_CATCH_RADIUS);
		Vec3 look = p.getLookAngle(), eye = p.getEyePosition(), c = eye.add(look.scale(1.2)).add(0, -0.3, 0);
		boolean more = false;
		for (Projectile shot : s.level.getEntitiesOfClass(Projectile.class, new AABB(c, c).inflate(r + 4), x -> enemyShot(p, x))) {
			Vec3 at = shot.position(), v = shot.getDeltaMovement();
			// the nearest it gets to the middle until the next tick
			double along = net.minecraft.util.Mth.clamp(c.subtract(at).dot(v) / v.lengthSqr(), 0, 1);
			Vec3 near = at.add(v.scale(along));
			if (near.distanceToSqr(c) > r * r || at.subtract(eye).dot(look) < 0) continue;
			if (belonging(shot)) {
				shot.setPos(near.x, near.y, near.z);
				fall(shot, new Vec3(0, -0.1, 0));
				continue;
			}
			if (s.caught.size() >= Math.max(1, AuraConfig.GRAVITY_CATCH_MAX)) continue;
			ItemStack item = shot instanceof AbstractArrow a && a.pickup == AbstractArrow.Pickup.ALLOWED ? a.getPickupItemStackOrigin().copy() : null;
			s.caught.add(new Shot(BuiltInRegistries.ENTITY_TYPE.getKey(shot.getType()).toString(), item));
			shot.discard();
			more = true;
		}
		if (!more) return;
		s.keepUntil = now + Math.max(20, AuraConfig.GRAVITY_CATCH_KEEP_TICKS);
		tellCaught(p, s);
		if (now - s.lastCatchSound >= 2 || now < s.lastCatchSound) {
			s.lastCatchSound = (int) now;
			Gravity.sound(s.level, c, AuraSounds.GRAVITY_CATCH_SHOT.value(), 1f, 1f);
		}
	}

	private static void give(ServerLevel level, Vec3 at, ItemStack item) {
		if (item == null || item.isEmpty()) return;
		ItemEntity drop = new ItemEntity(level, at.x, at.y + 0.3, at.z, item);
		drop.setDefaultPickUpDelay();
		level.addFreshEntity(drop);
	}

	/** Everything caught is gone; the arrows that were somebody's items lie at their feet. {@code p} may be null. */
	static void letGo(ServerPlayer p, Gravity.State s) {
		Vec3 at = p == s.who && p.serverLevel() == s.level ? p.position() : s.at;
		for (Shot c : s.caught) give(s.level, at, c.item);
		s.caught.clear();
		for (Rain r : s.rains) for (int i = r.done; i < r.shots.size(); i++) give(s.level, r.at, r.shots.get(i).item);
		s.rains.clear();
	}

	// ---------------------------------------------------------------
	// Return
	// ---------------------------------------------------------------

	/** No cooldown, neither asked for nor started. */
	static boolean giveBack(ServerPlayer p) {
		Gravity.State s = Gravity.has(p);
		if (s == null || s.caught.isEmpty()) return Spirit.no(p, "Nothing caught.");
		double range = Math.max(4, AuraConfig.GRAVITY_RETURN_RANGE);
		LivingEntity e = Gravity.look(p, range, 0.5f);
		Vec3 eye = p.getEyePosition();
		Vec3 at = e != null ? e.position() : Gravity.clip(p, eye, eye.add(p.getLookAngle().scale(range))).getLocation();
		// from the ceiling if there is one
		Vec3 low = at.add(0, e != null ? e.getBbHeight() * 0.9 : 0.3, 0), high = at.add(0, Math.max(2, AuraConfig.GRAVITY_RETURN_HEIGHT), 0);
		var ceiling = Gravity.clip(p, low, high);
		Rain r = new Rain();
		r.at = at;
		r.top = ceiling.getType() == net.minecraft.world.phys.HitResult.Type.MISS ? high : ceiling.getLocation().add(0, -0.3, 0);
		r.shots = new ArrayList<>(s.caught);
		s.caught.clear();
		s.rains.add(r);
		tellCaught(p, s);
		Gravity.tell(p, "return," + Gravity.xyz(r.top) + "," + r.shots.size() + "," + RETURN_DELAY);
		Gravity.gesture(p, BendingAnimPacket.GRAVITY_RETURN);
		Gravity.sound(s.level, r.top, AuraSounds.GRAVITY_RETURN.value(), 1f, 1f);
		return true;
	}

	/** Shot i lands RETURN_DELAY + i * GRAVITY_RETURN_TICKS / count ticks after the press, on one enemy near the spot. True: all down. */
	private static boolean rain(ServerPlayer p, Gravity.State s, Rain r) {
		r.t++;
		int n = r.shots.size();
		boolean hit = false;
		double wide = Math.max(0.5, AuraConfig.GRAVITY_RETURN_RADIUS);
		while (r.done < n && r.t >= RETURN_DELAY + r.done * Math.max(0, AuraConfig.GRAVITY_RETURN_TICKS) / n) {
			List<LivingEntity> there = s.level.getEntitiesOfClass(LivingEntity.class, new AABB(r.at, r.at).inflate(wide, 3, wide),
					e -> Handhelds.enemy(p, e) && e.position().subtract(r.at).multiply(1, 0, 1).lengthSqr() <= (wide + e.getBbWidth() / 2) * (wide + e.getBbWidth() / 2));
			// one after the other, so that everybody under it gets some
			if (!there.isEmpty()) Gravity.burst(p, there.get(r.done % there.size()), AuraConfig.GRAVITY_RETURN_DAMAGE, r.top);
			give(s.level, r.at, r.shots.get(r.done).item);
			r.done++;
			hit = true;
		}
		if (hit) Gravity.sound(s.level, r.at, AuraSounds.GRAVITY_RETURN_HIT.value(), 0.8f, 1f);
		return r.done >= n;
	}
}
