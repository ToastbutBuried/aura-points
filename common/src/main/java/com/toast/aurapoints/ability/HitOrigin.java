package com.toast.aurapoints.ability;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;

import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Where an ability hit came from (5.88.0). Ability damage is a plain player attack, so its source only knows where the
 * player stands, not that the meteor fell behind the target. Whoever deals it notes the real origin here just before
 * (Handhelds.enemies does it for every area), and a Shieldbearer (arena/WaveMobs) asks. A note is good for the tick it
 * was made in, and nothing is kept unless a Wave Survival run is on.
 */
public final class HitOrigin {

	private HitOrigin() {
	}

	private static final Map<Entity, Vec3> NOTES = new IdentityHashMap<>();
	private static long tick;

	/** The next hit on {@code target} this tick comes from {@code from}. */
	static void mark(Entity target, Vec3 from) {
		if (com.toast.aurapoints.arena.Match.waveRun() == null || target.getServer() == null) return;
		long now = target.getServer().getTickCount();
		if (now != tick) NOTES.clear();
		tick = now;
		NOTES.put(target, from);
	}

	/** The next hit on {@code target} flies along {@code dir}. */
	static void flying(LivingEntity target, Vec3 dir) {
		if (dir.lengthSqr() > 1.0e-6) mark(target, AuraFx.chest(target).subtract(dir.normalize().scale(2)));
	}

	/** Where this hit on {@code victim} came from; null = from nowhere (burning, poison, the void). */
	public static Vec3 of(LivingEntity victim, DamageSource source) {
		if (source.getDirectEntity() instanceof Projectile shot) {
			// a shot: the way it flies, not where it is (a fast one is already inside)
			Vec3 v = shot.getDeltaMovement();
			return v.lengthSqr() > 1.0e-4 ? AuraFx.chest(victim).subtract(v.normalize().scale(2)) : shot.position();
		}
		if (source.getEntity() == null) return source.getSourcePosition();
		// only a player's own hit: a minion striking in the same tick comes from where it stands
		if (source.getEntity() instanceof net.minecraft.server.level.ServerPlayer && victim.getServer() != null && victim.getServer().getTickCount() == tick) {
			Vec3 noted = NOTES.get(victim);
			if (noted != null) return noted;
		}
		return source.getDirectEntity() != null ? source.getDirectEntity().position() : source.getEntity().position();
	}

	/** Dev test: an area hit the way every ability does it. */
	public static int devArea(net.minecraft.server.level.ServerPlayer owner, Vec3 c, double r, float damage) {
		int n = 0;
		for (LivingEntity e : Handhelds.enemies(owner, (net.minecraft.server.level.ServerLevel) owner.level(), c, r)) if (Handhelds.hurt(owner, e, damage)) n++;
		return n;
	}

	public static void clear() {
		NOTES.clear();
	}
}
