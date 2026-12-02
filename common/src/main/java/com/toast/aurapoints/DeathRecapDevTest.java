package com.toast.aurapoints;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.toast.aurapoints.arena.Arena;
import com.toast.aurapoints.shim.neoforge.common.util.FakePlayerFactory;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;

import java.util.UUID;

/**
 * DEV ONLY (registered by DevTest): /auradev deathrecap - the 5.74 combat feedback server half. The death recap
 * merges runs of the same source, keeps the newest lines, formats "who|rgb|kind|tenths|count|ago"; the kill chain
 * needs 3 mob kills in 6 s; no Wave Survival run = no "last wave mob". Client cards and flourishes are playtest-only.
 */
public final class DeathRecapDevTest {

	private DeathRecapDevTest() {
	}

	private static void log(String s) {
		AuraPoints.LOGGER.info("[deathrecap] {}", s);
	}

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("auradev").then(Commands.literal("deathrecap").executes(ctx -> {
			MinecraftServer server = ctx.getSource().getServer();
			ServerLevel level = Arena.level(server) != null ? Arena.level(server) : server.overworld();
			ServerPlayer victim = FakePlayerFactory.get(level, new GameProfile(UUID.fromString("5d1e3c1a-0000-4000-8000-00000000d574"), "RecapVictim"));
			ServerPlayer hitter = FakePlayerFactory.get(level, new GameProfile(UUID.fromString("5d1e3c1a-0000-4000-8000-00000000d575"), "RecapHitter"));
			DeathRecap.forget(victim.getUUID());
			try {
				Zombie zombie = EntityType.ZOMBIE.create(level);
				DeathRecap.onHurt(victim, victim.damageSources().fall(), 3f);
				DeathRecap.onHurt(victim, victim.damageSources().mobAttack(zombie), 2f);
				DeathRecap.onHurt(victim, victim.damageSources().mobAttack(zombie), 2.5f);
				DeathRecap.onHurt(victim, victim.damageSources().mobAttack(zombie), 1f);
				DeathRecap.onHurt(victim, victim.damageSources().playerAttack(hitter), 7f);
				String text = DeathRecap.devText(victim);
				log("recap: " + text.replace("\n", " || "));
				String[] lines = text.split("\n");
				log("lines " + lines.length + " (must be 3), first is fall " + lines[0].startsWith("fall|") + ", zombie merged "
						+ (lines.length > 1 && lines[1].contains("|m|55|3|")) + ", last is the player melee " + (lines.length > 2 && lines[2].startsWith("RecapHitter|")
						&& lines[2].contains("|m|70|1|")) + " (must be true true true)");
				for (int i = 0; i < 10; i++) DeathRecap.onHurt(victim, victim.damageSources().generic(), 1f);
				for (int i = 0; i < 10; i++) DeathRecap.onHurt(victim, i % 2 == 0 ? victim.damageSources().fall() : victim.damageSources().mobAttack(zombie), 1f);
				int n = DeathRecap.devText(victim).split("\n").length;
				log("capped at " + n + " lines (must be " + DeathRecap.MAX_LINES + ")");
				if (zombie != null) zombie.discard();

				// the kill chain: three mob kills within 6 s
				long t = 1000;
				boolean k1 = ScreenFxHooks.chainKill(hitter, t), k2 = ScreenFxHooks.chainKill(hitter, t + 20), k3 = ScreenFxHooks.chainKill(hitter, t + 40);
				boolean late = ScreenFxHooks.chainKill(hitter, t + 40 + ScreenFxHooks.KILL_CHAIN_TICKS + 1);
				log("chain " + k1 + " " + k2 + " " + k3 + ", after a long gap " + late + " (must be false false true, false)");
				log("last wave mob with no run " + com.toast.aurapoints.arena.Waves.isLastOfWave(hitter) + " (must be false)");
			} finally {
				DeathRecap.forget(victim.getUUID());
			}
			log("deathrecap done");
			return 1;
		})));
	}
}
