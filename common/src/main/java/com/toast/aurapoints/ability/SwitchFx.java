package com.toast.aurapoints.ability;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * The look of changing aura or branch (5.89.0), the same wherever it happens and on purpose small: the old colour drops off
 * you, a ring in the new one sweeps from your feet to your head, and a ripple on the ground ends it. Half a second.
 */
public final class SwitchFx {

	private SwitchFx() {
	}

	private static final int SWEEP_TICKS = 9;

	public static void play(ServerPlayer player, int fromRgb, int toRgb) {
		if (player.getServer() == null) return;
		ServerLevel level = player.serverLevel();
		AuraFx.particles(level, AuraFx.dust(fromRgb, 0.9f), player.getX(), player.getY() + 0.9, player.getZ(), 12, 0.35, 0.5, 0.35, 0);
		AuraFx.sound(level, player, AuraSounds.AMETHYST_BLOCK_CHIME.value(), 0.7f, 0.8f);
		for (int i = 0; i <= SWEEP_TICKS; i++) {
			int step = i;
			AuraFx.later(player.getServer(), 2 + step, () -> {
				// gone, dead or in another world: nothing to finish
				if (!AuraFx.alive(player) || player.serverLevel() != level) return;
				AuraFx.ring(level, player.getX(), player.getY() + 0.1 + 2.0 * step / SWEEP_TICKS, player.getZ(), 0.75, AuraFx.dust(toRgb, 0.9f), 14);
				if (step == SWEEP_TICKS) AuraFx.sound(level, player, AuraSounds.AMETHYST_BLOCK_CHIME.value(), 0.9f, 1.5f);
			});
		}
		for (int i = 0; i < 3; i++) {
			double radius = 0.8 + 0.45 * i;
			AuraFx.later(player.getServer(), 3 + SWEEP_TICKS + i, () -> {
				if (AuraFx.alive(player) && player.serverLevel() == level) AuraFx.ring(level, player.getX(), player.getY() + 0.1, player.getZ(), radius, AuraFx.dust(toRgb, 1.1f), 20);
			});
		}
	}

	/** The colour of a branch, or of the aura's own kit. */
	static int rgb(AuraType aura, Branch branch) {
		if (branch == null) return aura.rgb;
		Integer c = branch.color.getColor();
		return c == null ? aura.rgb : c;
	}
}
