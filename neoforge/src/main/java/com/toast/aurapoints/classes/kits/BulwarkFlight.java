package com.toast.aurapoints.classes.kits;

import com.toast.aurapoints.classes.core.Aura;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.classes.core.MovesApi;
import com.toast.aurapoints.classes.core.Net;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.HashSet;
import java.util.Set;

/**
 * A thrown shield: only numbers, nothing in the world. Out to whoever was aimed at, on to the next one, and home through
 * anything. The clients get one packet per leg ("bulfly") and fly it themselves by the same sums.
 */
final class BulwarkFlight {
	/** Ticks after which it is back whatever happened. */
	static final int LONGEST = 80;
	/** How a leg goes: straight on, at somebody, home, over. */
	static final int STRAIGHT = 0, AT = 1, HOME = 2, OVER = 3;

	private final Bulwark kit;
	private final ServerPlayer owner;
	private final InteractionHand hand;
	private Vec3 pos, dir;
	@Nullable
	private LivingEntity target;
	/** The one the crosshair was on: hit even if they are no foe by themselves (a player, a cow). */
	private final int aimed;
	private final Set<Integer> hit = new HashSet<>();
	private boolean home;
	private int age;
	private double flown;

	BulwarkFlight(Bulwark kit, ServerPlayer owner, InteractionHand hand) {
		this.kit = kit;
		this.owner = owner;
		this.hand = hand;
		Vec3 eye = owner.getEyePosition(), look = owner.getLookAngle();
		pos = eye.add(0, -0.25, 0);
		dir = look;
		double range = Math.max(2, AuraConfig.BULWARK_THROW_RANGE);
		// the foe nearest to the crosshair, however crowded it is with friends in between
		double best = Math.cos(Math.toRadians(14));
		for (LivingEntity e : owner.level().getEntitiesOfClass(LivingEntity.class, owner.getBoundingBox().inflate(range), kit::foe)) {
			Vec3 to = middle(e).subtract(eye);
			double dot = to.normalize().dot(look);
			if (to.lengthSqr() < range * range && dot > best && owner.hasLineOfSight(e)) {
				best = dot;
				target = e;
			}
		}
		if (target == null) {
			// none: then whoever is right under it, a cow or somebody to pick a fight with
			HitResult wall = clip(eye, eye.add(look.scale(range)));
			EntityHitResult at = ProjectileUtil.getEntityHitResult(owner.level(), owner, eye, wall.getLocation(), owner.getBoundingBox().expandTowards(look.scale(range)).inflate(1),
					e -> e instanceof LivingEntity && Aura.enemy(owner, e), 0);
			if (at != null) target = (LivingEntity) at.getEntity();
		}
		aimed = target == null ? -1 : target.getId();
		send(target != null ? AT : STRAIGHT);
	}

	private static Vec3 middle(LivingEntity e) {
		return e.position().add(0, e.getBbHeight() * 0.6, 0);
	}

	private BlockHitResult clip(Vec3 a, Vec3 b) {
		return owner.level().clip(new ClipContext(a, b, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, owner));
	}

	private void send(int how) {
		CompoundTag t = new CompoundTag();
		t.putInt("id", owner.getId());
		t.putInt("k", how);
		t.putBoolean("off", hand == InteractionHand.OFF_HAND);
		t.putDouble("x", pos.x);
		t.putDouble("y", pos.y);
		t.putDouble("z", pos.z);
		t.putDouble("dx", dir.x);
		t.putDouble("dy", dir.y);
		t.putDouble("dz", dir.z);
		t.putInt("t", target == null ? -1 : target.getId());
		t.putFloat("s", (float) speed());
		Net.sendTracking(owner, "bulfly", t);
	}

	private double speed() {
		return Mth.clamp(AuraConfig.BULWARK_THROW_SPEED, 0.3, 3);
	}

	/** Gone at once: caught, moved, or the kit stops. */
	void over() {
		target = null;
		send(OVER);
	}

	void tick() {
		if (!kit.stillThere()) {
			over();
			Aura.particles(owner.serverLevel(), ParticleTypes.POOF, pos.x, pos.y, pos.z, 6, 0.1, 0.1, 0.1, 0.03);
			kit.land(false);
			return;
		}
		if (++age > LONGEST) {
			caught();
			return;
		}
		if (home) {
			Vec3 to = owner.position().add(0, 1.2, 0).subtract(pos);
			// faster and faster: nobody runs away from it
			double step = speed() * 1.2 + 0.03 * age;
			if (to.length() <= step + 0.5) caught();
			else pos = pos.add(to.normalize().scale(step));
			return;
		}
		if (target != null) {
			if (!target.isAlive() || target.isRemoved() || target.level() != owner.level() || target.distanceToSqr(owner) > 40 * 40) {
				onward();
				return;
			}
			Vec3 to = middle(target).subtract(pos);
			if (to.lengthSqr() > 1.0E-4) dir = to.normalize();
		}
		Vec3 next = pos.add(dir.scale(speed()));
		BlockHitResult wall = clip(pos, next);
		if (wall.getType() != HitResult.Type.MISS) next = wall.getLocation();
		LivingEntity met = null;
		double near = Double.MAX_VALUE;
		for (LivingEntity e : owner.level().getEntitiesOfClass(LivingEntity.class, new AABB(pos, next).inflate(1.2), e -> e != owner && !hit.contains(e.getId()))) {
			AABB box = e.getBoundingBox().inflate(0.4);
			if (!box.contains(pos) && box.clip(pos, next).isEmpty() || !(e.getId() == aimed || kit.foe(e))) continue;
			double d = e.distanceToSqr(pos);
			if (d < near) {
				near = d;
				met = e;
			}
		}
		flown += next.distanceTo(pos);
		if (met != null) {
			pos = middle(met);
			strike(met);
			onward();
		} else if (wall.getType() != HitResult.Type.MISS) {
			pos = next.subtract(dir.scale(0.3));
			kit.play(pos, SoundEvents.SHIELD_BLOCK, 0.7f, 1.5f);
			Aura.particles(owner.serverLevel(), ParticleTypes.CRIT, pos.x, pos.y, pos.z, 6, 0.1, 0.1, 0.1, 0.3);
			onward();
		} else {
			pos = next;
			if (target == null && flown >= AuraConfig.BULWARK_THROW_RANGE || flown >= AuraConfig.BULWARK_THROW_RANGE * 3) goHome();
		}
	}

	private void strike(LivingEntity e) {
		hit.add(e.getId());
		if (!MovesApi.impl.hit(owner, e, MovesApi.Kind.CLASS, Math.max(0, AuraConfig.BULWARK_THROW_DAMAGE), AuraConfig.BULWARK_THROW_BALANCE)) return;
		MovesApi.impl.shove(e, dir.multiply(1, 0, 1).scale(0.3).add(0, 0.12, 0));
		// a note higher with everybody it meets
		kit.play(pos, SoundEvents.SHIELD_BLOCK, 0.8f, 0.9f + 0.2f * hit.size());
		kit.play(pos, SoundEvents.PLAYER_ATTACK_STRONG, 0.6f, 0.9f + 0.1f * hit.size());
		Aura.particles(owner.serverLevel(), ParticleTypes.CRIT, pos.x, pos.y, pos.z, 10, 0.15, 0.15, 0.15, 0.4);
	}

	/** To the next foe in reach, else home. */
	private void onward() {
		target = null;
		if (hit.size() < AuraConfig.BULWARK_THROW_HITS) {
			double hop = Mth.clamp(AuraConfig.BULWARK_THROW_HOP, 0, 24), best = hop * hop;
			for (LivingEntity e : owner.level().getEntitiesOfClass(LivingEntity.class, new AABB(pos, pos).inflate(hop), e -> e.isAlive() && !hit.contains(e.getId()) && kit.foe(e))) {
				double d = middle(e).distanceToSqr(pos);
				if (d < best && clip(pos, middle(e)).getType() == HitResult.Type.MISS) {
					best = d;
					target = e;
				}
			}
		}
		if (target == null) goHome();
		else {
			dir = middle(target).subtract(pos).normalize();
			send(AT);
		}
	}

	private void goHome() {
		home = true;
		target = null;
		send(HOME);
	}

	private void caught() {
		over();
		kit.land(true);
	}
}
