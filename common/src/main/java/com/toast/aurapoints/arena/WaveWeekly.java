package com.toast.aurapoints.arena;

import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.cosmetic.Weekly;
import com.toast.aurapoints.data.AuraState;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The weekly run of Wave Survival (5.88.0): until Monday everyone who opens one gets the same seed, so the same mobs,
 * champions, special waves and offers. It has its own solo and party board (AuraState), which start empty every week.
 * No modifiers, checkpoints or retries; hard twists are fine here, because everyone is offered the same ones.
 */
final class WaveWeekly {

	private WaveWeekly() {
	}

	/** This week's seed (WEEKLY_SEED changes it together with the weekly challenges). */
	static long seed() {
		// mixed well: neighbouring weeks must not look alike
		long z = Weekly.week() * 0x9E3779B97F4A7C15L + AuraConfig.WEEKLY_SEED * 0xD1B54A32D192ED03L + 0x57415645L;
		z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
		z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
		return z ^ (z >>> 31);
	}

	/** This week's board (last week's is emptied first). */
	static Map<UUID, AuraState.ArenaRecord> board(AuraState state, boolean party) {
		long week = Weekly.week();
		if (state.weeklyWaveWeek != week || state.weeklyWaveSeed != AuraConfig.WEEKLY_SEED) {
			state.weeklyWaveRecords.clear();
			state.weeklyPartyWaveRecords.clear();
			state.weeklyWaveWeek = week;
			state.weeklyWaveSeed = AuraConfig.WEEKLY_SEED;
			state.markDirty();
		}
		return party ? state.weeklyPartyWaveRecords : state.weeklyWaveRecords;
	}

	/** /aura arena match weekly: this week's boards in chat. */
	static int show(ServerPlayer player) {
		AuraState state = AuraState.get(player.getServer());
		player.sendSystemMessage(Component.literal("☠ Weekly wave run").withStyle(ChatFormatting.DARK_RED, ChatFormatting.BOLD)
				.append(Component.literal("  the same waves for everyone, new on Monday").withStyle(s -> s.withColor(ChatFormatting.GRAY).withBold(false))));
		for (boolean party : new boolean[]{false, true}) {
			List<AuraState.ArenaRecord> top = TrainingHall.top(board(state, party), r -> r.best);
			player.sendSystemMessage(Component.literal(party ? "  Party" : "  Solo").withStyle(ChatFormatting.YELLOW));
			if (top.isEmpty()) player.sendSystemMessage(Component.literal("    nobody yet").withStyle(ChatFormatting.DARK_GRAY));
			for (int i = 0; i < Math.min(5, top.size()); i++) {
				var r = top.get(i);
				player.sendSystemMessage(Component.literal("    " + (i + 1) + ". ").withStyle(ChatFormatting.GRAY)
						.append(Component.literal(r.name).withStyle(ChatFormatting.WHITE))
						.append(Component.literal("  wave " + (int) r.best + (party && !r.party.isEmpty() ? "  (" + r.party + ")" : "")).withStyle(ChatFormatting.GRAY)));
			}
		}
		return 1;
	}
}
