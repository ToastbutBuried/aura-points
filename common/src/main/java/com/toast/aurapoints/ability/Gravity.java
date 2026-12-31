package com.toast.aurapoints.ability;

import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.data.AuraPlayerData;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;

/** The Gravity aura (skeleton: the moves follow). */
public final class Gravity {

	private Gravity() {
	}

	/** Blocks a tick at tick {@code age} of a Shift. The client moves its player by the same numbers. */
	public static double shiftSpeed(int age) {
		return Math.min(1.4, 0.35 + Math.max(0, age) * 0.07);
	}

	static boolean shift(ServerPlayer p, long now, CastMode mode) {
		return false;
	}

	static boolean wrongWay(ServerPlayer p, long now, CastMode mode) {
		return false;
	}

	static boolean moon(ServerPlayer p, long now, CastMode mode) {
		return false;
	}

	static boolean reEntry(ServerPlayer p, long now) {
		return false;
	}

	public static boolean pressed(ServerPlayer p, Ability a, boolean sneak) {
		return false;
	}

	static boolean refuses(ServerPlayer p) {
		return false;
	}

	public static void aim(ServerPlayer p, double dx, double dz) {
	}

	public static boolean drop(ServerPlayer p) {
		return false;
	}

	public static float onIncoming(LivingEntity victim, DamageSource source, float amount) {
		return amount;
	}

	static void breakHolds(ServerPlayer p) {
	}

	public static void tickPassives(ServerPlayer p, AuraPlayerData data, long now) {
	}

	public static void tickAll(MinecraftServer server) {
	}

	public static void forget(ServerPlayer p) {
	}

	public static void clearAll(MinecraftServer server) {
	}
}
