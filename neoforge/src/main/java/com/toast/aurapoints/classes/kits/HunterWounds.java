package com.toast.aurapoints.classes.kits;

import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.classes.core.Aura;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.classes.core.MovesApi;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What a broken spot does to its owner, and the way from a real hit (weapon, arrow) to the spot it met.
 * Nothing is written to the entity: the slowness is an unsaved modifier, the weaker hits are only remembered here, and both
 * end with their time, with the hunter, or when the entity goes.
 */
@EventBusSubscriber(modid = ClassesAddon.ID)
final class HunterWounds {
	private HunterWounds() {
	}

	private static final class Wound {
		final LivingEntity e;
		final UUID by;
		long weakUntil, slowUntil;
		float weak;

		Wound(LivingEntity e, UUID by) {
			this.e = e;
			this.by = by;
		}
	}

	private record Swing(int target, long at, float strength) {
	}

	private static final ResourceLocation LEGS = ClassesAddon.id("hunter_legs");
	private static final Map<UUID, Wound> ALL = new HashMap<>();
	/** A clicked hit that is on its way to its damage. Abilities use the same kind of damage, but no click on somebody. */
	private static final Map<UUID, Swing> SWINGS = new HashMap<>();
	/** Read not long ago: not again before this tick. */
	private static final Map<UUID, Long> REST = new HashMap<>();

	private static long now(LivingEntity e) {
		return e.getServer() == null ? 0 : e.getServer().getTickCount();
	}

	static void rest(LivingEntity e) {
		REST.put(e.getUUID(), now(e) + AuraConfig.HUNTER_STUDY_REST_SECONDS * 20L);
	}

	static boolean resting(LivingEntity e) {
		return REST.getOrDefault(e.getUUID(), 0L) > now(e);
	}

	// ---- effects

	static void inflict(LivingEntity e, ServerPlayer by, int zone) {
		boolean boss = Aura.boss(e) || e.getTags().contains(MovesApi.TAG_UNBEATABLE), player = e instanceof Player;
		if (boss) {
			// they keep their feet, whatever breaks
			if (zone == HunterSpots.ARMS) weaken(e, by, AuraConfig.HUNTER_BOSS_EFFECT, AuraConfig.HUNTER_BOSS_TICKS);
			else slow(e, by, AuraConfig.HUNTER_BOSS_EFFECT, AuraConfig.HUNTER_BOSS_TICKS);
			return;
		}
		switch (zone) {
			case HunterSpots.HEAD -> MovesApi.impl.stagger(e, player ? AuraConfig.HUNTER_DAZE_PLAYER_TICKS : AuraConfig.HUNTER_DAZE_TICKS);
			case HunterSpots.ARMS -> weaken(e, by, AuraConfig.HUNTER_WEAK, player ? AuraConfig.HUNTER_PLAYER_TICKS : AuraConfig.HUNTER_WEAK_TICKS);
			default -> {
				MovesApi.impl.trip(e, by, player ? AuraConfig.HUNTER_DAZE_PLAYER_TICKS : AuraConfig.HUNTER_TRIP_TICKS);
				slow(e, by, AuraConfig.HUNTER_SLOW, player ? AuraConfig.HUNTER_PLAYER_TICKS : AuraConfig.HUNTER_LEGS_TICKS);
			}
		}
	}

	private static Wound of(LivingEntity e, ServerPlayer by) {
		Wound w = ALL.get(e.getUUID());
		if (w == null || w.e != e || !w.by.equals(by.getUUID())) {
			Wound fresh = new Wound(e, by.getUUID());
			if (w != null) end(w);
			ALL.put(e.getUUID(), fresh);
			return fresh;
		}
		return w;
	}

	private static void weaken(LivingEntity e, ServerPlayer by, float share, int ticks) {
		if (ticks <= 0 || share <= 0) return;
		Wound w = of(e, by);
		w.weak = Math.min(0.9f, share);
		w.weakUntil = now(e) + ticks;
	}

	private static void slow(LivingEntity e, ServerPlayer by, float share, int ticks) {
		var speed = e.getAttribute(Attributes.MOVEMENT_SPEED);
		if (ticks <= 0 || share <= 0 || speed == null) return;
		of(e, by).slowUntil = now(e) + ticks;
		speed.addOrUpdateTransientModifier(new AttributeModifier(LEGS, -Math.min(0.9f, share), AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
	}

	private static void end(Wound w) {
		w.weakUntil = w.slowUntil = 0;
		var speed = w.e.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) speed.removeModifier(LEGS);
	}

	/** The hunter is gone: so is what they did. */
	static void endBy(UUID hunter) {
		ALL.values().removeIf(w -> {
			if (!w.by.equals(hunter)) return false;
			end(w);
			return true;
		});
	}

	static boolean weak(LivingEntity e) {
		Wound w = ALL.get(e.getUUID());
		return w != null && w.e == e && w.weakUntil > now(e);
	}

	static boolean slowed(LivingEntity e) {
		var speed = e.getAttribute(Attributes.MOVEMENT_SPEED);
		return speed != null && speed.hasModifier(LEGS);
	}

	@SubscribeEvent
	public static void onTick(ServerTickEvent.Post event) {
		long now = event.getServer().getTickCount();
		if (now % 100 == 0) {
			REST.values().removeIf(t -> t <= now);
			SWINGS.values().removeIf(s -> s.at < now - 5);
		}
		if (ALL.isEmpty()) return;
		for (Wound w : new ArrayList<>(ALL.values())) {
			boolean weak = w.weakUntil > now, slow = w.slowUntil > now;
			if (w.e.isRemoved() || !w.e.isAlive() || !weak && !slow) {
				end(w);
				ALL.remove(w.e.getUUID(), w);
				continue;
			}
			if (!slow && w.slowUntil > 0) {
				w.slowUntil = 0;
				var speed = w.e.getAttribute(Attributes.MOVEMENT_SPEED);
				if (speed != null) speed.removeModifier(LEGS);
			}
			if (now % 8 == 0 && w.e.level() instanceof ServerLevel l) {
				double x = w.e.getX(), y = w.e.getY(), z = w.e.getZ(), r = w.e.getBbWidth() * 0.35;
				if (slow) Aura.particles(l, ParticleTypes.POOF, x, y + 0.1, z, 1, r, 0.05, r, 0.01);
				if (weak) Aura.particles(l, ParticleTypes.SMOKE, x, y + w.e.getBbHeight() * 0.6, z, 2, r, 0.1, r, 0.01);
			}
		}
	}

	@SubscribeEvent
	public static void onIncoming(LivingIncomingDamageEvent event) {
		if (ALL.isEmpty() || !(event.getSource().getEntity() instanceof LivingEntity by) || by == event.getEntity() || by.level().isClientSide || !weak(by)) return;
		event.setAmount(event.getAmount() * (1 - ALL.get(by.getUUID()).weak));
	}

	// ---- which spot a hit met

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onAttack(AttackEntityEvent event) {
		if (!(event.getEntity() instanceof ServerPlayer p) || !(event.getTarget() instanceof LivingEntity e)) return;
		Hunter own = Classes.kit(p, Hunter.class);
		if (own != null && own.cleaving()) event.setCanceled(true);
		else SWINGS.put(p.getUUID(), new Swing(e.getId(), p.server.getTickCount(), p.getAttackStrengthScale(0.5f)));
	}

	@SubscribeEvent
	public static void onDamage(LivingDamageEvent.Post event) {
		LivingEntity e = event.getEntity();
		if (e.level().isClientSide || event.getNewDamage() <= 0 || !(event.getSource().getEntity() instanceof ServerPlayer p) || p == e) return;
		long now = p.server.getTickCount();
		var direct = event.getSource().getDirectEntity();
		Hunter own = Classes.kit(p, Hunter.class);
		if (direct instanceof AbstractArrow a && !(a instanceof ThrownTrident)) {
			if (a.getWeaponItem() != null && !HunterGear.bow(a.getWeaponItem())) return;
			Vec3 v = a.getDeltaMovement();
			if (v.lengthSqr() < 0.01 || own == null) return;
			boolean strong = HunterBow.landed(a, p);
			if (strong) MovesApi.impl.addBalance(e, p, AuraConfig.HUNTER_BOW_BALANCE);
			if (!reads(own, e)) {
				own.noted(e);
				return;
			}
			int zone = own.study().at(a.position().subtract(v), v.normalize(), 0.15);
			if (zone >= 0) own.bite(zone, strong ? 1 : a.isCritArrow() ? AuraConfig.HUNTER_BITE_ARROW : AuraConfig.HUNTER_BITE_BLUNT);
			return;
		}
		if (direct != p) return;
		Swing s = SWINGS.get(p.getUUID());
		if (s == null || s.target != e.getId() || s.at != now) return;
		SWINGS.remove(p.getUUID());
		// half a swing breaks nothing and wears nothing down
		if (s.strength < 0.8f) return;
		if (reads(own, e)) {
			int zone = own.claimed(e);
			if (zone < 0) zone = own.study().at(p.getEyePosition(), p.getLookAngle(), 0.05);
			if (zone >= 0 && HunterGear.blade(p.getMainHandItem())) own.bite(zone, own.sharpBite());
		} else if (own != null && HunterGear.blade(p.getMainHandItem())) own.noted(e);
		if (own != null) own.wear(e);
	}

	/** Only the hunter who studied it breaks its spots, friends do not (Toast 2026-12-26). */
	private static boolean reads(@Nullable Hunter own, LivingEntity e) {
		return own != null && own.study() != null && own.study().target == e;
	}

	@SubscribeEvent
	public static void onTrack(PlayerEvent.StartTracking event) {
		if (event.getEntity() instanceof ServerPlayer p && event.getTarget() instanceof ServerPlayer o) {
			Hunter h = Classes.kit(o, Hunter.class);
			if (h != null) h.sendTrophy(p);
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onStopping(ServerStoppingEvent event) {
		ALL.values().forEach(HunterWounds::end);
		ALL.clear();
	}

	@SubscribeEvent
	public static void onStopped(ServerStoppedEvent event) {
		ALL.clear();
		SWINGS.clear();
		REST.clear();
	}
}
