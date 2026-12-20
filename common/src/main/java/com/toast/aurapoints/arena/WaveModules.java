package com.toast.aurapoints.arena;

import com.toast.aurapoints.AuraPoints;
import com.toast.aurapoints.ability.AuraAbilities;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

import java.util.List;
import java.util.function.Consumer;

/** The Wave Survival features, in the order they are asked (see {@link WaveModule}). */
public final class WaveModules {

	private WaveModules() {
	}

	static final List<WaveModule> ALL = List.of(new WaveRunRules(), new WaveAuraPick(), new WaveBlessings(), new WaveEvents(), new WaveMobs(), new WaveBosses());

	/** Calls every module; one that throws is logged and never takes the run (or the server) down. */
	static void each(Consumer<WaveModule> call) {
		for (WaveModule m : ALL) {
			try {
				call.accept(m);
			} catch (RuntimeException e) {
				AuraPoints.LOGGER.error("[arena] wave module {} failed", m.getClass().getSimpleName(), e);
			}
		}
	}

	static boolean any(java.util.function.Predicate<WaveModule> ask) {
		for (WaveModule m : ALL) {
			try {
				if (ask.test(m)) return true;
			} catch (RuntimeException e) {
				AuraPoints.LOGGER.error("[arena] wave module {} failed", m.getClass().getSimpleName(), e);
			}
		}
		return false;
	}

	/** LivingDamageEvent.Pre: a run's player hitting a wave mob, or being hit. */
	public static float damage(LivingEntity victim, DamageSource source, float damage) {
		if (damage <= 0 || Match.waveRun() == null) return damage;
		Waves.Run run = Match.waveRun();
		if (victim instanceof Mob mob && Waves.isWaveMob(mob)) {
			for (WaveModule m : ALL) damage = m.onHurt(run, mob, source, damage);
		}
		if (source.getEntity() instanceof ServerPlayer attacker && Waves.isWaveMob(victim) && Match.inWaves(attacker)) {
			for (WaveModule m : ALL) damage = m.onDealt(attacker, run, victim, source, damage);
		}
		if (victim instanceof ServerPlayer hurt && Match.inWaves(hurt)) {
			for (WaveModule m : ALL) damage = m.onTaken(hurt, run, source, damage);
		}
		return Math.max(0f, damage);
	}

	/** LivingDeathEvent. */
	public static void death(Entity dead, DamageSource source) {
		Waves.Run run = Match.waveRun();
		if (run == null || !(dead instanceof Mob mob) || !Waves.isWaveMob(mob) || !(mob.level() instanceof net.minecraft.server.level.ServerLevel level)) return;
		each(m -> m.onMobDeath(level, run, mob, source));
	}

	/** Marks the running wave puts on everyone in the ring (Thunderstorm: Wet). Like a storm's, they are never used up. */
	public static boolean gives(LivingEntity e, com.toast.aurapoints.ability.Reactions.Mark mark) {
		if (mark != com.toast.aurapoints.ability.Reactions.Mark.WET || !WaveEvents.wet(Match.waveRun())) return false;
		return Waves.isWaveMob(e) || e instanceof ServerPlayer p && Match.inWaves(p);
	}

	static int cooldown(ServerPlayer player, AuraAbilities.Ability ability, int ticks) {
		Waves.Run run = Match.waveRun();
		if (run == null) return ticks;
		for (WaveModule m : ALL) ticks = m.cooldown(player, run, ability, ticks);
		return Math.max(0, ticks);
	}
}
