package com.toast.aurapoints.arena;

import com.toast.aurapoints.ability.AuraAbilities;
import com.toast.aurapoints.ability.AuraFx;
import com.toast.aurapoints.ability.AuraSounds;
import com.toast.aurapoints.ability.Mage;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.network.FxPacket;
import com.toast.aurapoints.network.NetworkHandler;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The rules of a Wave Survival run (5.88.0): the refill after every wave and what a checkpoint run pays. The other run
 * rules have their own classes: WaveRetry (buying a lost wave again), WaveProgress (best wave and checkpoints), WaveWeekly.
 */
final class WaveRunRules implements WaveModule {

	/** Checkpoint runs: the part of an Aura each player is still owed. */
	static final class Pay {
		final Map<UUID, Double> carry = new HashMap<>();
	}

	// ---------------------------------------------------------------
	// Wave end: cooldowns ready, mana full
	// ---------------------------------------------------------------

	/** The wave of light that runs out from the middle once a wave is cleared; the slots refill on each player's HUD. */
	@Override
	public void onBreakStart(ServerLevel arena, Waves.Run run, List<ServerPlayer> players, int seconds) {
		if (!AuraConfig.WAVES_REFILL_ENABLED || run.preparing()) return;
		boolean boss = run.bossWave();
		int rgb = boss ? 0xFFD76A : 0xBFF3FF;
		for (int i = 0; i <= 14; i++) {
			double r = 1 + i * (Arena.RING_R - 2) / 14.0;
			AuraFx.later(arena.getServer(), i, () -> {
				int points = (int) Math.round(8 + r * 1.9);
				for (int k = 0; k < points; k++) {
					double a = Math.PI * 2 * k / points, x = Math.cos(a) * r, dz = Math.sin(a) * r;
					double y = RingLayout.current.standY(x, dz) + 0.15;
					AuraFx.particles(arena, AuraFx.dust(rgb, 1.5f), 0.5 + x, y, Arena.RING_Z + 0.5 + dz, 1, 0, 0.05, 0, 0);
					if (k % 4 == 0) AuraFx.particles(arena, ParticleTypes.END_ROD, 0.5 + x, y + 0.1, Arena.RING_Z + 0.5 + dz, 1, 0, 0, 0, 0.02);
				}
			});
		}
		for (ServerPlayer p : players) AuraFx.sound(arena, p, AuraSounds.WAVE_REFILL.value(), 0.8f, boss ? 0.9f : 1f);
	}

	/** Abilities whose cooldown only began after the wave was over (a running Ultimate's) are ready for the next one too. */
	@Override
	public void onWaveStart(ServerLevel arena, Waves.Run run, List<ServerPlayer> players) {
		if (!AuraConfig.WAVES_REFILL_ENABLED || run.wave <= run.firstWave) return;
		for (ServerPlayer p : players) refill(p, Waves.isBossWave(run.wave - 1));
	}

	/** Cooldowns ready (an Ultimate's only with {@code ultimate}) and mana full. A running Ultimate runs on. */
	static void refill(ServerPlayer p, boolean ultimate) {
		if (!AuraConfig.WAVES_REFILL_ENABLED) {
			Arena.resetCooldowns(p);
			return;
		}
		if (ultimate) AuraAbilities.clearCooldowns(p);
		else AuraAbilities.clearNormalCooldowns(p);
		Mage.fillMana(p);
		// no aura sync: that would wipe the client's cooldowns at once, the Ultimate's too
		NetworkHandler.sendFx(p, FxPacket.WAVE_RUN, 1, ultimate ? "1" : "0");
	}

	// ---------------------------------------------------------------
	// What a checkpoint run pays
	// ---------------------------------------------------------------

	/** This player's Aura for the wave just cleared: the first waves after a checkpoint pay less, fractions are kept for the next wave. */
	static int pay(Waves.Run run, UUID player, int aura) {
		if (run.admin) return 0;
		if (run.firstWave <= 1) return aura;
		boolean less = run.wave < run.firstWave + Math.max(0, AuraConfig.WAVES_CHECKPOINT_PAY_WAVES);
		Map<UUID, Double> carry = run.state(Pay.class, Pay::new).carry;
		double due = carry.getOrDefault(player, 0.0) + aura * (less ? Math.max(0.0, Math.min(1.0, AuraConfig.WAVES_CHECKPOINT_PAY)) : 1.0);
		int paid = (int) Math.floor(due + 1.0e-9);
		carry.put(player, Math.max(0.0, due - paid));
		return paid;
	}

	/** No records: opened with a modifier, a hard twist was voted in, a wave was bought again, or it began at a checkpoint. */
	static boolean recordable(Waves.Run run) {
		return run != null && run.mod == Waves.Modifier.NONE && !run.retried && run.firstWave <= 1 && (run.weekly || !WaveTwists.hardTaken(run));
	}
}
