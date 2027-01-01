package com.toast.aurapoints.classes.kits;

import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.classes.core.Aura;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.classes.core.MovesApi;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingEvent;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingShieldBlockEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** What a Bulwark does to others, who need neither the class nor the mod: hits taken for them, and their one free fall. */
@EventBusSubscriber(modid = ClassesAddon.ID)
final class BulwarkFriends {
	private BulwarkFriends() {
	}

	/** Every Bulwark at work. */
	static final List<Bulwark> ALL = new ArrayList<>();
	/** A hit is being handed on: it is never handed on again, so two who cover each other don't throw it back and forth. */
	private static boolean passing;

	/** Flung friends: when. The first landing after it is free, and that is all; it outlives the Bulwark on purpose, or that one's death would kill them. */
	private static final Map<UUID, Long> FLUNG = new HashMap<>();
	private static final Map<UUID, Long> LAST = new HashMap<>();

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onIncoming(LivingIncomingDamageEvent event) {
		LivingEntity e = event.getEntity();
		if (passing || ALL.isEmpty() || e.level().isClientSide || event.getAmount() <= 0) return;
		for (Bulwark b : List.copyOf(ALL)) {
			if (!b.covers(e, event.getSource())) continue;
			event.setCanceled(true);
			passing = true;
			try {
				b.take(e, event.getSource(), event.getAmount());
			} finally {
				passing = false;
			}
			return;
		}
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onBlock(LivingShieldBlockEvent event) {
		if (event.getBlocked() && event.getBlockedDamage() > 0 && event.getEntity() instanceof ServerPlayer p && Classes.kit(p) instanceof Bulwark b) b.blocked(passing);
	}

	/** What a covered friend reads right now, null = nobody covers them. */
	@Nullable
	static Component line(ServerPlayer o) {
		for (Bulwark b : ALL) if (b.ward == o) return Component.literal("Covered by " + b.player.getName().getString()).withStyle(s -> s.withColor(PlayerClass.BULWARK.color));
		return null;
	}

	/** Over the hotbar, where everybody can read it, with or without the mod. Over = wiped at once. */
	static void tell(ServerPlayer o) {
		if (o.hasDisconnected()) return;
		Component line = line(o);
		o.displayClientMessage(line == null ? Component.empty() : line, true);
	}

	// ---- springboard

	@SubscribeEvent
	public static void onJump(LivingEvent.LivingJumpEvent event) {
		if (ALL.isEmpty() || !(event.getEntity() instanceof ServerPlayer o)) return;
		for (Bulwark b : List.copyOf(ALL)) if (b.player.level() == o.level() && b.spring(o)) return;
	}

	private static long now(ServerPlayer p) {
		return p.server.getTickCount();
	}

	static boolean mayFly(ServerPlayer o) {
		return now(o) - LAST.getOrDefault(o.getUUID(), -1000L) >= Math.max(5, AuraConfig.BULWARK_SPRING_REST_TICKS) && !MovesApi.impl.held(o);
	}

	static void flung(ServerPlayer o) {
		LAST.put(o.getUUID(), now(o));
		FLUNG.put(o.getUUID(), now(o));
	}

	static boolean free(ServerPlayer o) {
		return FLUNG.containsKey(o.getUUID());
	}

	/** Before the class of whoever falls (a Freerunner need not roll). */
	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onFall(LivingFallEvent event) {
		if (!(event.getEntity() instanceof ServerPlayer o) || !free(o)) return;
		// the little jump that started it, with a long way to the client: not the landing yet
		if (now(o) - FLUNG.get(o.getUUID()) < 20 && event.getDistance() < 1.5f) return;
		FLUNG.remove(o.getUUID());
		if (event.getDistance() <= 3) return;
		event.setCanceled(true);
		o.level().playSound(null, o.getX(), o.getY(), o.getZ(), SoundEvents.WIND_CHARGE_BURST.value(), SoundSource.PLAYERS, 0.25f, 1.6f);
		Aura.particles(o.serverLevel(), ParticleTypes.POOF, o.getX(), o.getY() + 0.1, o.getZ(), 10, 0.4, 0.02, 0.4, 0.05);
	}

	@SubscribeEvent
	public static void onTick(ServerTickEvent.Post event) {
		if (FLUNG.isEmpty()) return;
		long now = event.getServer().getTickCount();
		for (UUID id : List.copyOf(FLUNG.keySet())) {
			ServerPlayer o = event.getServer().getPlayerList().getPlayer(id);
			long age = now - FLUNG.get(id);
			// down without a fall: a teleport puts them on the ground with the height still counted
			if (o != null && o.isAlive() && age > 20 && o.onGround()) {
				o.resetFallDistance();
				FLUNG.remove(id);
			}
			// down in water or on a ladder, or up there by other means
			else if (o == null || !o.isAlive() || age > AuraConfig.BULWARK_SPRING_FREE_TICKS || age > 20 && (o.isInWater() || o.onClimbable()) || o.isFallFlying() || o.isPassenger() || o.getAbilities().flying) FLUNG.remove(id);
		}
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onDeath(LivingDeathEvent event) {
		if (event.getEntity() instanceof ServerPlayer o) forget(o);
	}

	@SubscribeEvent
	public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
		if (event.getEntity() instanceof ServerPlayer o) forget(o);
	}

	@SubscribeEvent
	public static void onChanged(PlayerEvent.PlayerChangedDimensionEvent event) {
		if (event.getEntity() instanceof ServerPlayer o) forget(o);
	}

	private static void forget(ServerPlayer o) {
		FLUNG.remove(o.getUUID());
		LAST.remove(o.getUUID());
	}

	@SubscribeEvent
	public static void onStopped(ServerStoppedEvent event) {
		ALL.clear();
		FLUNG.clear();
		LAST.clear();
	}
}
