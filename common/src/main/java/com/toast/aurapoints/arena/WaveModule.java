package com.toast.aurapoints.arena;

import com.toast.aurapoints.ability.AuraAbilities;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

import java.util.List;

/**
 * One feature of Wave Survival (5.88.0): blessings, special waves, mobs, bosses, run rules. Match and Waves call every
 * module in {@link WaveModules#ALL} at these points; a module keeps what belongs to a run in {@code run.state(...)},
 * never in static fields, so it ends with the run. Nothing ticks while the run is paused.
 */
interface WaveModule {

	/** A wave was rolled: the queue can be changed (same seed + wave = same result, use {@code random}). */
	default void onRoll(Waves.Run run, int players, java.util.Random random) {
	}

	/** Extra mob kinds this module adds to the pool. */
	default List<Waves.Kind> kinds() {
		return List.of();
	}

	/** The wave has begun (gates open, champion spawned). */
	default void onWaveStart(ServerLevel arena, Waves.Run run, List<ServerPlayer> players) {
	}

	/** Every tick of a wave. {@code fighters} = standing, {@code everyone} = the knocked out too. */
	default void onWaveTick(ServerLevel arena, Waves.Run run, List<ServerPlayer> fighters, List<ServerPlayer> everyone) {
	}

	/** True = the wave isn't cleared yet, even with every mob dead. */
	default boolean blocksClear(Waves.Run run) {
		return false;
	}

	/** Cleared, before anyone is paid or revived. */
	default void onWaveCleared(ServerLevel arena, Waves.Run run, List<ServerPlayer> players) {
	}

	/** The wave starts over or is dropped (a retry): everything that belongs to this wave only goes. */
	default void onWaveReset(ServerLevel arena, Waves.Run run) {
	}

	/** How long the break lasts ({@code seconds} = so far). */
	default int breakSeconds(Waves.Run run, int seconds) {
		return seconds;
	}

	default void onBreakStart(ServerLevel arena, Waves.Run run, List<ServerPlayer> players, int seconds) {
	}

	default void onBreakTick(ServerLevel arena, Waves.Run run, List<ServerPlayer> players, int ticksLeft) {
	}

	/** True = the next wave waits, even with the break's time up. Must end by itself (an AFK player!). */
	default boolean holdsBreak(Waves.Run run, List<ServerPlayer> players) {
		return false;
	}

	/** True = the twist vote of this break opens later. */
	default boolean holdsTwistVote(Waves.Run run) {
		return false;
	}

	/** A counted mob, an extra or a champion has spawned (in the level already). */
	default void onSpawn(ServerLevel arena, Waves.Run run, Mob mob, Waves.Kind kind) {
	}

	/** Spawns this boss wave's champion(s) instead of the default one. False = not mine. */
	default boolean spawnBoss(ServerLevel arena, Waves.Run run, int players) {
		return false;
	}

	/** A wave mob died. */
	default void onMobDeath(ServerLevel arena, Waves.Run run, Mob mob, DamageSource source) {
	}

	/** Damage a wave mob takes from anything: players (before onDealt), their minions, explosions, other mobs. */
	default float onHurt(Waves.Run run, Mob victim, DamageSource source, float damage) {
		return damage;
	}

	/** Damage a player of the run deals to a wave mob. */
	default float onDealt(ServerPlayer attacker, Waves.Run run, LivingEntity victim, DamageSource source, float damage) {
		return damage;
	}

	/** Damage a player of the run takes. */
	default float onTaken(ServerPlayer victim, Waves.Run run, DamageSource source, float damage) {
		return damage;
	}

	/** True = this killing blow does not knock the player out (the module has healed them). */
	default boolean saves(ServerPlayer player, Waves.Run run, DamageSource source) {
		return false;
	}

	/** An ability's cooldown in a run, after WAVES_COOLDOWN_MULTIPLIER. */
	default int cooldown(ServerPlayer player, Waves.Run run, AuraAbilities.Ability ability, int ticks) {
		return ticks;
	}

	/** Someone stepped in late (during a break). */
	default void onJoin(ServerPlayer player, Waves.Run run) {
	}

	/** Someone left for good (quit, left the arena, logged out). */
	default void onLeave(ServerPlayer player, Waves.Run run) {
	}

	default void onPause(ServerLevel arena, Waves.Run run, boolean on) {
	}

	/** The run is over for any reason: overrun, abandoned, stopped. {@code arena} may be null. */
	default void onEnd(MinecraftServer server, ServerLevel arena, Waves.Run run) {
	}

	/** Server stop / new world. */
	default void clearAll() {
	}
}
