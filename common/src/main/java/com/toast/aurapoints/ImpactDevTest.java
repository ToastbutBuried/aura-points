package com.toast.aurapoints;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.toast.aurapoints.ability.AuraAbilities;
import com.toast.aurapoints.ability.AuraFx;
import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.ability.CastMode;
import com.toast.aurapoints.ability.Chains;
import com.toast.aurapoints.ability.ImpactFeel;
import com.toast.aurapoints.arena.Arena;
import com.toast.aurapoints.arena.ComboTrainer;
import com.toast.aurapoints.data.AuraPlayerData;
import com.toast.aurapoints.data.AuraState;
import com.toast.aurapoints.shim.neoforge.common.util.FakePlayerFactory;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.UUID;

/**
 * DEV ONLY (registered by DevTest): /auradev impacttest - the 5.73 impact feel pack's server half. The ImpactFeel sizes
 * and hit-stops, the chain window the Training Hall readout shows after a press that starts a chain, the readout's feel
 * line, and the windup telegraph running without a viewer. The client half (camera, hand, numbers) is playtest-only.
 */
public final class ImpactDevTest {

	private ImpactDevTest() {
	}

	private static void log(String s) {
		AuraPoints.LOGGER.info("[impacttest] {}", s);
	}

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("auradev").then(Commands.literal("impacttest").executes(ctx -> {
			MinecraftServer server = ctx.getSource().getServer();
			// the formula
			log(String.format(java.util.Locale.ROOT, "size 1=%.2f 7=%.2f 20=%.2f 32=%.2f 99=%.2f (must be 0, 0.29, 0.70, 1, 1)",
					ImpactFeel.size(1), ImpactFeel.size(7), ImpactFeel.size(20), ImpactFeel.size(32), ImpactFeel.size(99)));
			log("hold 5=" + ImpactFeel.holdMillis(5, false) + " 5kill=" + ImpactFeel.holdMillis(5, true) + " 20=" + ImpactFeel.holdMillis(20, false)
					+ " 40kill=" + ImpactFeel.holdMillis(40, true) + " (must be 0, 56, 63, 100)");
			log("names " + ImpactFeel.sizeName(3) + ImpactFeel.sizeName(10) + ImpactFeel.sizeName(18) + ImpactFeel.sizeName(40) + " (must be SMLXL)");

			ServerLevel arena = Arena.level(server);
			if (arena == null) {
				log("no arena dimension (must not happen)");
				return 0;
			}
			AuraState state = AuraState.get(server);
			boolean cooldownsWere = state.cooldownsDisabled;
			ServerPlayer fake = FakePlayerFactory.get(arena, new GameProfile(UUID.fromString("5d1e3c1a-0000-4000-8000-00000000c573"), "ImpactTest"));
			AuraPlayerData data = state.getOrCreate(fake.getUUID());
			data.aura = AuraType.FIRE;
			data.rolled.add(AuraType.FIRE);
			data.mastery.put(AuraType.FIRE, 5);
			data.branches.remove(AuraType.FIRE);
			Chains.forget(fake.getUUID());
			state.cooldownsDisabled = false;
			try {
				fake.moveTo(Arena.HALL_ARRIVAL.x, Arena.HALL_ARRIVAL.y, Arena.HALL_ARRIVAL.z, 0, 0);
				log("chain window before a press " + Chains.windowLeft(fake) + " (must be 0)");
				List<Chains.Link> links = Chains.links(data);
				if (links.isEmpty()) {
					log("no Fire chain links in the table: window check skipped");
				} else {
					Chains.Link l = links.get(0);
					Chains.onPressed(fake, l.from(), l.fromMode() != null ? l.fromMode() : CastMode.TAP);
					int w = Chains.windowLeft(fake);
					log("chain window after " + l.from().displayName + " " + w + " ticks (must be > 0)");
				}
				ComboTrainer.devHit(fake, 20f);
				String text = ComboTrainer.devText(fake);
				log("readout: " + (text == null ? "null" : text.replace("\n", " | ")));
				log("feel line " + (text != null && text.contains("feel L · hit-stop ")) + ", chain open " + (text != null && !links.isEmpty() && !text.contains("chain -"))
						+ " (must be true true)");
				AuraFx.telegraph(fake, AuraType.FIRE.rgb, 2.2);
				log("telegraph ran without a viewer (true)");
			} finally {
				Chains.forget(fake.getUUID());
				AuraAbilities.clearCooldowns(fake);
				state.cooldownsDisabled = cooldownsWere;
				data.aura = null;
			}
			log("impacttest done");
			return 1;
		})));
	}
}
