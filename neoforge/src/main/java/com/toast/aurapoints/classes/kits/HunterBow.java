package com.toast.aurapoints.classes.kits;

import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.classes.core.Aura;
import com.toast.aurapoints.config.AuraConfig;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.ArrowLooseEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Power Shot: the player's own arrow out of their own bow, only faster and remembered in here. Nothing is written to the arrow or
 * the bow, so what is picked up again is the arrow it was. When it may happen is up to {@link Hunter#loosed}.
 */
@EventBusSubscriber(modid = ClassesAddon.ID)
final class HunterBow {
	private HunterBow() {
	}

	private static final class Shot {
		final AbstractArrow arrow;
		final UUID by;
		final float speed, damage;
		Vec3 last;

		Shot(AbstractArrow arrow, UUID by, float speed, float damage) {
			this.arrow = arrow;
			this.by = by;
			this.speed = speed;
			this.damage = damage;
			this.last = arrow.position();
		}
	}

	private static final Map<UUID, Shot> ALL = new HashMap<>();

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onLoose(ArrowLooseEvent event) {
		if (!(event.getEntity() instanceof ServerPlayer p)) return;
		Hunter own = Classes.kit(p, Hunter.class);
		if (own != null) own.loosed();
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onJoin(EntityJoinLevelEvent event) {
		if (event.getLevel().isClientSide || event.loadedFromDisk() || !(event.getEntity() instanceof AbstractArrow a) || a instanceof ThrownTrident || !(a.getOwner() instanceof ServerPlayer p)) return;
		Hunter own = Classes.kit(p, Hunter.class);
		if (own == null || !own.strong(a)) return;
		float speed = Math.max(0.1f, AuraConfig.HUNTER_BOW_SPEED);
		a.setDeltaMovement(a.getDeltaMovement().scale(speed));
		ALL.put(a.getUUID(), new Shot(a, p.getUUID(), speed, Math.max(0, AuraConfig.HUNTER_BOW_DAMAGE)));
	}

	/** Its mark, as long as it is still this hunter's arrow (a Duelist sends one back as their own). */
	@Nullable
	private static Shot of(AbstractArrow a, @Nullable net.minecraft.world.entity.Entity by) {
		Shot s = ALL.isEmpty() ? null : ALL.get(a.getUUID());
		return s == null || by == null || !s.by.equals(by.getUUID()) ? null : s;
	}

	/** An arrow's damage grows with its speed: that part is taken out again. */
	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onIncoming(LivingIncomingDamageEvent event) {
		if (ALL.isEmpty() || !(event.getSource().getDirectEntity() instanceof AbstractArrow a)) return;
		Shot s = of(a, event.getSource().getEntity());
		if (s != null) event.setAmount(event.getAmount() * s.damage / s.speed);
	}

	/** It hurt somebody: was it a strong one of this player's? Good for one hit. */
	static boolean landed(AbstractArrow a, ServerPlayer by) {
		if (of(a, by) == null) return false;
		ALL.remove(a.getUUID());
		return true;
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onImpact(ProjectileImpactEvent event) {
		if (ALL.isEmpty() || event.getEntity().level().isClientSide || !(event.getProjectile() instanceof AbstractArrow a)) return;
		Shot s = ALL.get(a.getUUID());
		if (s == null) return;
		trail(s, event.getRayTraceResult().getLocation());
		if (event.getRayTraceResult() instanceof BlockHitResult) ALL.remove(a.getUUID());
	}

	@SubscribeEvent
	public static void onTick(ServerTickEvent.Post event) {
		if (ALL.isEmpty()) return;
		for (Shot s : new ArrayList<>(ALL.values())) {
			AbstractArrow a = s.arrow;
			// not moved for the first time yet
			if (!a.isRemoved() && a.tickCount == 0) continue;
			// stopped, turned away or in water: nothing special any more
			if (a.isRemoved() || a.position().distanceToSqr(s.last) < 1) ALL.remove(a.getUUID());
			else trail(s, a.position());
		}
	}

	private static void trail(Shot s, Vec3 to) {
		if (!(s.arrow.level() instanceof ServerLevel l)) return;
		Vec3 way = to.subtract(s.last);
		int n = (int) Math.min(12, Math.ceil(way.length() / 0.5));
		for (int i = 0; i < n; i++) {
			Vec3 at = s.last.add(way.scale((i + 0.5) / n));
			Aura.particles(l, i % 2 == 0 ? ParticleTypes.WAX_ON : ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, 1, 0.02, 0.02, 0.02, 0);
		}
		s.last = to;
	}

	/** The hunter is gone: what still flies is a normal arrow. */
	static void endBy(UUID hunter) {
		ALL.values().removeIf(s -> {
			if (!s.by.equals(hunter)) return false;
			s.arrow.setDeltaMovement(s.arrow.getDeltaMovement().scale(1 / s.speed));
			s.arrow.hasImpulse = true;
			return true;
		});
	}

	/** Tests: how many are in the air. */
	static int flying() {
		return ALL.size();
	}

	@SubscribeEvent
	public static void onStopped(ServerStoppedEvent event) {
		ALL.clear();
	}
}
