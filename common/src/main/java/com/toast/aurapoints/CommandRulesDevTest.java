package com.toast.aurapoints;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.toast.aurapoints.config.CommandRules;
import com.toast.aurapoints.shim.neoforge.common.util.FakePlayerFactory;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;

/**
 * DEV ONLY (registered by DevTest): /auradev cmdrules - a plain player (permission level 0, not an owner) may not use
 * the admin commands whose own requirement is op 2 or owner, whatever aurapoints-commands.json says (5.74.14), but may
 * still use the open ones.
 */
public final class CommandRulesDevTest {

	private CommandRulesDevTest() {
	}

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("auradev").then(Commands.literal("cmdrules").executes(ctx -> {
			ServerPlayer p = FakePlayerFactory.get(ctx.getSource().getServer().overworld(),
					new GameProfile(UUID.fromString("5d1e3c1a-0000-4000-8000-00000000c574"), "RulesPlain"));
			CommandSourceStack src = p.createCommandSourceStack().withPermission(0);
			StringBuilder sb = new StringBuilder();
			for (String key : new String[]{"aura set", "aura mana", "aura touched", "aura rift skip", "aura give", "aura info", "aura nightvision"}) {
				sb.append(key).append('=').append(CommandRules.allows(key, src)).append("; ");
			}
			AuraPoints.LOGGER.info("[cmdrules] plain player: {}(must be false x5, true x2)", sb);
			AuraPoints.LOGGER.info("[cmdrules] console set={} skip={} (must be true true)",
					CommandRules.allows("aura set", ctx.getSource().getServer().createCommandSourceStack()),
					CommandRules.allows("aura rift skip", ctx.getSource().getServer().createCommandSourceStack()));
			AuraPoints.LOGGER.info("[cmdrules] cmdrules done");
			return 1;
		})));
	}
}
