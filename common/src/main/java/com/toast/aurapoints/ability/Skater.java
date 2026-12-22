package com.toast.aurapoints.ability;

import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.data.AuraPlayerData;
import com.toast.aurapoints.data.AuraState;
import com.toast.aurapoints.network.FxPacket;
import com.toast.aurapoints.network.NetworkHandler;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Skater, Frost's third branch: speed is the weapon. Glide puts ice skates on your feet and ice under them: you build up
 * speed while you skate and lose none in turns (Clean Edges). Momentum is that speed, 0..1: the faster, the harder you hit.
 * The moving itself is the player's own client (client/SkateDrive), so it never waits for the server; the server only
 * watches how fast they really go. The ice is drawn by the clients (client/SkateTrail): no block is ever placed.
 */
public final class Skater {

	private Skater() {
	}

	private static final ResourceLocation STEP = ResourceLocation.fromNamespaceAndPath("aurapoints", "frost_skater_step");
	/** Clients forget a skater they hear nothing of for {@code client/Skating.TIMEOUT}; whoever comes into view learns of them by this too. */
	private static final int RESEND_TICKS = 20;

	private static final class Skate {
		Vec3 last;
		/** Blocks a tick, smoothed (positions arrive unevenly). */
		double speed;
		int age;
		long spun = -100;
		/** Where they left ice, and when (server ticks): Trail Burst breaks it. */
		final ArrayDeque<Print> trail = new ArrayDeque<>();
	}

	private record Print(Vec3 at, long when) {
	}

	private static final Map<UUID, Skate> SKATES = new HashMap<>();

	public static boolean skating(ServerPlayer p) {
		return SKATES.containsKey(p.getUUID());
	}

	/**
	 * A sound of the skater's own, for everyone around: it travels with them (client/SkateSounds). Played at a spot in the world it would be
	 * ten blocks behind them before it is over.
	 */
	static void say(ServerPlayer p, Holder<SoundEvent> sound, double volume) {
		sound.unwrapKey().ifPresent(k -> NetworkHandler.sendFxTracking(p, FxPacket.SKATE, p.getId(), String.format(Locale.ROOT, "say,%s,%.2f", k.location().getPath(), volume)));
	}

	/** Glide: the skates on, or off again (the cooldown runs from there). */
	static boolean glide(ServerPlayer p, long now) {
		if (skating(p)) {
			stop(p, true);
			return true;
		}
		if (!AuraAbilities.checkCooldown(p, Ability.GLIDE, Ability.GLIDE.cooldownTicks(), now)) return false;
		return putOn(p);
	}

	/** The skates on, whatever Glide's cooldown says. */
	static boolean putOn(ServerPlayer p) {
		if (!canSkate(p)) return false;
		Skate s = new Skate();
		s.last = p.position();
		SKATES.put(p.getUUID(), s);
		SkateState.SERVER.add(p.getUUID());
		step(p, true);
		send(p);
		say(p, AuraSounds.SKATE_ON, 1);
		AuraFx.particles(p.serverLevel(), ParticleTypes.SNOWFLAKE, p.getX(), p.getY() + 0.15, p.getZ(), 14, 0.35, 0.08, 0.35, 0.03);
		return true;
	}

	private static boolean canSkate(ServerPlayer p) {
		return p.isAlive() && !p.isSpectator() && !p.getAbilities().flying && !p.isFallFlying() && !p.isPassenger() && !p.isSleeping()
				&& !p.isUnderWater() && !p.isInLava() && !com.toast.aurapoints.arena.Duel.holdsStill(p);
	}

	private static void stop(ServerPlayer p, boolean cooldown) {
		if (SKATES.remove(p.getUUID()) == null) return;
		SkateState.SERVER.remove(p.getUUID());
		Avalanche.leave(p);
		step(p, false);
		NetworkHandler.sendFxTracking(p, FxPacket.SKATE, p.getId(), "off");
		if (!cooldown || p.getServer() == null) return;
		say(p, AuraSounds.SKATE_OFF, 1);
		AuraFx.particles(p.serverLevel(), ParticleTypes.SNOWFLAKE, p.getX(), p.getY() + 0.15, p.getZ(), 10, 0.3, 0.08, 0.3, 0.03);
		// a longer wait from Hard Stop or Ramp stays
		long now = p.getServer().getTickCount();
		if (AuraAbilities.cooldownLeft(p, Ability.GLIDE, now) < Ability.GLIDE.cooldownTicks()) AuraAbilities.markUsed(p, Ability.GLIDE, now);
	}

	/** Skates climb a whole block without a jump, so hills are smooth. */
	private static void step(ServerPlayer p, boolean on) {
		var step = p.getAttribute(Attributes.STEP_HEIGHT);
		if (step == null) return;
		step.removeModifier(STEP);
		if (on) step.addTransientModifier(new AttributeModifier(STEP, AuraConfig.FROST_SKATER_STEP, AttributeModifier.Operation.ADD_VALUE));
	}

	/** Everything the skater's own client needs to move by, and the others to draw it. Order: client/Skating.Params. */
	private static void send(ServerPlayer p) {
		boolean edges = p.getServer() != null && AuraAbilities.hasAbility(AuraState.get(p.getServer()).getOrCreate(p.getUUID()), Ability.CLEAN_EDGES);
		NetworkHandler.sendFxTracking(p, FxPacket.SKATE, p.getId(), String.format(Locale.ROOT, "on,%.3f,%.3f,%.3f,%d,%.2f,%.2f,%.3f,%d,%d,%.3f,%.3f,%.3f,%.3f,%.3f,%.3f,%d,%.1f,%.3f,%.3f",
				AuraConfig.FROST_SKATER_START_SPEED, AuraConfig.FROST_SKATER_TOP_SPEED, AuraConfig.FROST_SKATER_DOWNHILL_SPEED, AuraConfig.FROST_SKATER_BUILD_TICKS,
				AuraConfig.FROST_SKATER_TURN_SLOW, AuraConfig.FROST_SKATER_TURN_FAST, AuraConfig.FROST_SKATER_SPIN_AT, AuraConfig.FROST_SKATER_TRAIL_TICKS, edges ? 1 : 0,
				AuraConfig.FROST_SKATER_TUCK_SPEED, AuraConfig.FROST_SKATER_TUCK_TURN, AuraConfig.FROST_SKATER_TUCK_MAX, AuraConfig.FROST_SKATER_UPHILL,
				AuraConfig.FROST_SKATER_HOP_GAIN, AuraConfig.FROST_SKATER_HOP_MAX, AuraConfig.FROST_SKATER_HOP_WINDOW, AuraConfig.FROST_SKATER_HOP_ANGLE,
				AuraConfig.FROST_SKATER_HOP_PERFECT, AuraConfig.FROST_SKATER_HOP_DROP));
	}

	/** Momentum, 0 (walking pace or slower) .. 1 (full speed): how fast they skate right now. */
	public static double momentum(ServerPlayer p) {
		Skate s = SKATES.get(p.getUUID());
		if (s == null) return 0;
		double start = AuraConfig.FROST_SKATER_START_SPEED / 20, top = AuraConfig.FROST_SKATER_TOP_SPEED / 20;
		return Mth.clamp((s.speed - start) / Math.max(0.01, top - start), 0, 1);
	}

	/** Momentum's share of a hit. */
	public static float hit(ServerPlayer p, AuraPlayerData data, float amount) {
		if (!skating(p) || !AuraAbilities.hasAbility(data, Ability.MOMENTUM)) return amount;
		return (float) (amount * (1 + AuraConfig.FROST_SKATER_MOMENTUM_DAMAGE * momentum(p)));
	}

	/** Clean Edges: the ice is always there when a skater lands. */
	public static boolean softLanding(ServerPlayer p, AuraPlayerData data) {
		return skating(p) && AuraAbilities.hasAbility(data, Ability.CLEAN_EDGES);
	}

	/** Their client says the jump they just took is the spin jump: everybody sees it. */
	public static void spin(ServerPlayer p) {
		Skate s = SKATES.get(p.getUUID());
		if (s == null || p.getServer() == null || !Float.isFinite((float) s.speed)) return;
		long now = p.getServer().getTickCount();
		if (now - s.spun < 8 || momentum(p) < AuraConfig.FROST_SKATER_SPIN_AT * 0.6) return;
		s.spun = now;
		NetworkHandler.sendFxTracking(p, FxPacket.SKATE, p.getId(), "spin");
	}

	public static void tickPassives(ServerPlayer p, AuraPlayerData data) {
		Skate s = SKATES.get(p.getUUID());
		if (s == null) return;
		if (!canSkate(p) || !AuraAbilities.hasAbility(data, Ability.GLIDE)) {
			stop(p, p.isAlive());
			return;
		}
		Vec3 at = p.position();
		double moved = at.subtract(s.last).horizontalDistance();
		s.last = at;
		// a teleport is no speed
		if (moved < 3) s.speed += (moved - s.speed) * 0.25;
		if (++s.age % RESEND_TICKS == 0) send(p);
		long now = p.getServer().getTickCount();
		while (!s.trail.isEmpty() && now - s.trail.peekFirst().when > AuraConfig.FROST_SKATER_TRAIL_TICKS) s.trail.removeFirst();
		if (moved < 3 && (p.onGround() || p.level().getFluidState(p.blockPosition().below()).is(net.minecraft.tags.FluidTags.WATER))
				&& (s.trail.isEmpty() || s.trail.peekLast().at.distanceToSqr(at) > 0.36)) s.trail.addLast(new Print(at, now));
		// over water nothing ever counts as landing, so the fall would add up
		if (!p.onGround() && p.level().getFluidState(p.blockPosition().below()).is(net.minecraft.tags.FluidTags.WATER)
				|| p.level().getFluidState(p.blockPosition()).is(net.minecraft.tags.FluidTags.WATER)) p.resetFallDistance();
	}

	/** The ice they left that has not melted yet; it is used up. */
	static java.util.List<Vec3> takeTrail(ServerPlayer p, long now) {
		Skate s = SKATES.get(p.getUUID());
		if (s == null) return java.util.List.of();
		var out = s.trail.stream().filter(t -> now - t.when <= AuraConfig.FROST_SKATER_TRAIL_TICKS).map(Print::at).toList();
		s.trail.clear();
		return out;
	}

	/** Stunned or frozen: off the skates. */
	static void breakHolds(ServerPlayer p) {
		stop(p, true);
	}

	public static void forget(ServerPlayer p) {
		SKATES.remove(p.getUUID());
		SkateState.SERVER.remove(p.getUUID());
	}

	public static void clearAll() {
		SKATES.clear();
		SkateState.SERVER.clear();
	}
}
