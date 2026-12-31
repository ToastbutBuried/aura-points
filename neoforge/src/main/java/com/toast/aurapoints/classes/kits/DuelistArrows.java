package com.toast.aurapoints.classes.kits;

import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.classes.core.Aura;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.classes.core.Net;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.SpectralArrow;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Deflect: a parried arrow stands still at the blade for a blink, then flies back at whoever shot it (Toast 2026-12-29). From
 * then on it is the duelist's arrow, but who may pick it up stays as it was. What is no plain arrow (a trident comes home to its
 * owner), a friend's arrow and one without a shooter only stop and drop, as harmless as before.
 */
@EventBusSubscriber(modid = ClassesAddon.ID)
final class DuelistArrows {
	private DuelistArrows() {
	}

	/** Stopped ones, until when they are harmless (long on the ground by then). */
	private static final Map<UUID, Long> STOPPED = new HashMap<>();

	static boolean stopped(AbstractArrow a) {
		return STOPPED.containsKey(a.getUUID());
	}

	/** Only here, not at the damage: a hit that is refused there makes vanilla turn the arrow round. */
	@SubscribeEvent
	public static void onImpact(ProjectileImpactEvent event) {
		if (event.getEntity().level().isClientSide || !(event.getProjectile() instanceof AbstractArrow a) || !(event.getRayTraceResult() instanceof EntityHitResult hit)) return;
		if (stopped(a)) {
			event.setCanceled(true);
			return;
		}
		if (!(hit.getEntity() instanceof ServerPlayer p) || a.getOwner() == p) return;
		Duelist k = Classes.kit(p, Duelist.class);
		if (k == null || !k.parriesArrow(a)) return;
		event.setCanceled(true);
		Entity from = a.getOwner();
		Vec3 at = stop(a, p);
		k.parried(from, true);
		if ((a instanceof Arrow || a instanceof SpectralArrow) && from instanceof LivingEntity l && Aura.enemy(p, l))
			Aura.later(p.server, Math.max(1, AuraConfig.DUELIST_ARROW_REST), () -> back(a, p, l, at));
	}

	private static Vec3 stop(AbstractArrow a, ServerPlayer p) {
		long now = p.server.getTickCount();
		STOPPED.values().removeIf(t -> t < now);
		STOPPED.put(a.getUUID(), now + 200);
		Vec3 from = a.position(), v = a.getDeltaMovement();
		// at the blade, not behind it
		AABB body = p.getBoundingBox().inflate(0.45, 0, 0.45);
		Vec3 at = body.contains(from) ? from : body.clip(from, from.add(v)).orElse(from);
		a.setPos(at);
		a.setDeltaMovement(0, -0.02, 0);
		a.setCritArrow(false);
		a.hasImpulse = true;
		CompoundTag t = new CompoundTag();
		t.putInt("id", a.getId());
		t.putDouble("x", at.x);
		t.putDouble("y", at.y);
		t.putDouble("z", at.z);
		Net.sendTracking(p, "duelstop", t);
		return at;
	}

	/** Back to where it came from. Whoever is gone by now gets nothing: the arrow just falls. */
	private static void back(AbstractArrow a, ServerPlayer p, LivingEntity to, Vec3 at) {
		if (a.isRemoved() || !stopped(a) || p.isRemoved() || !p.isAlive() || p.level() != a.level() || to.level() != a.level() || !Aura.enemy(p, to)) return;
		float speed = Mth.clamp(AuraConfig.DUELIST_ARROW_SPEED, 0.5f, 5);
		Vec3 aim = to.position().add(0, to.getBbHeight() * 0.6, 0).subtract(at);
		// it drops on the way: that much higher
		double ticks = aim.length() / speed;
		aim = aim.add(0, 0.025 * ticks * ticks, 0);
		if (aim.lengthSqr() < 1.0E-4) return;
		STOPPED.remove(a.getUUID());
		// a new owner makes a skeleton's arrow one to pick up: not here
		AbstractArrow.Pickup pickup = a.pickup;
		a.setOwner(p);
		a.pickup = pickup;
		a.setPos(at);
		a.shoot(aim.x, aim.y, aim.z, speed, 0);
		a.hasImpulse = true;
		Vec3 v = a.getDeltaMovement();
		CompoundTag t = new CompoundTag();
		t.putInt("id", a.getId());
		t.putDouble("x", at.x);
		t.putDouble("y", at.y);
		t.putDouble("z", at.z);
		t.putDouble("vx", v.x);
		t.putDouble("vy", v.y);
		t.putDouble("vz", v.z);
		Net.sendTracking(p, "duelback", t);
		p.level().playSound(null, at.x, at.y, at.z, SoundEvents.TRIDENT_THROW.value(), SoundSource.PLAYERS, 0.7f, 1.5f);
	}

	@SubscribeEvent
	public static void onStopped(ServerStoppedEvent event) {
		STOPPED.clear();
	}
}
