package com.toast.aurapoints;

import com.mojang.brigadier.CommandDispatcher;
import com.toast.aurapoints.ability.AuraFx;
import com.toast.aurapoints.ability.Ultimates;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * DEV ONLY (registered by DevTest), in a singleplayer dev client: /auradev impactfilm plays the big moments that get an
 * impact frame one after another for a recording: Phoenix from behind, Judgement, one heavy hit, the finishing blow on a boss.
 * Needs a flat world. Stands at x 0, z 0; whoever is left of the scene before is removed.
 */
public final class ImpactDevTest {

	private ImpactDevTest() {
	}

	private static final String TAG = "aura_impactfilm";

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("auradev").then(Commands.literal("impactfilm").executes(ctx -> {
			film(ctx.getSource().getPlayerOrException());
			return 1;
		})));
	}

	private static void run(ServerPlayer p, String command) {
		p.getServer().getCommands().performPrefixedCommand(p.createCommandSourceStack().withPermission(4).withSuppressedOutput(), command);
	}

	private static double floor(ServerLevel level, double x, double z) {
		return level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z));
	}

	private static LivingEntity put(ServerPlayer p, EntityType<? extends Mob> type, double x, double z, boolean still) {
		ServerLevel level = p.serverLevel();
		Mob m = type.spawn(level, BlockPos.containing(x, floor(level, x, z), z), MobSpawnType.COMMAND);
		if (m == null) return null;
		m.addTag(TAG);
		m.setPersistenceRequired();
		m.setNoAi(still);
		m.setYRot(180);
		m.setYHeadRot(180);
		m.setYBodyRot(180);
		return m;
	}

	private static void scene(ServerPlayer p, String aura, int camera, double y, float pitch) {
		run(p, "kill @e[tag=" + TAG + "]");
		run(p, "kill @e[type=item]");
		if (aura != null) {
			run(p, "aura setaura @s " + aura);
			run(p, "auradev own");
		}
		ServerLevel level = p.serverLevel();
		p.teleportTo(level, 0.5, floor(level, 0.5, 0.5) + y, 0.5, 0f, pitch);
		com.toast.aurapoints.client.DevShowcaseClient.camera(camera);
	}

	private static void ultimate(ServerPlayer p) {
		var data = com.toast.aurapoints.data.AuraState.get(p.getServer()).getOrCreate(p.getUUID());
		data.awakened.add(data.aura);
		Ultimates.press(p, p.getServer().getTickCount());
		AuraPoints.LOGGER.info("[impactfilm] Ultimate of {}", data.aura);
	}

	private static void hit(ServerPlayer p, LivingEntity e) {
		if (e == null) return;
		p.swing(InteractionHand.MAIN_HAND, true);
		float before = e.getHealth();
		p.attack(e);
		AuraPoints.LOGGER.info("[impactfilm] hit {} from {} to {}", e.getName().getString(), before, e.getHealth());
	}

	private static void film(ServerPlayer p) {
		MinecraftServer server = p.getServer();
		LivingEntity[] who = new LivingEntity[1];
		run(p, "gamemode survival");
		run(p, "difficulty normal");
		run(p, "time set 1500");
		run(p, "gamerule doDaylightCycle false");
		run(p, "gamerule doMobSpawning false");
		run(p, "effect give @s minecraft:resistance infinite 4 true");
		run(p, "aura cooldowns off");
		// Phoenix: up, forward and down into a crowd
		AuraFx.later(server, 20, () -> {
			scene(p, "fire", 1, 0, 6);
			for (int i = 0; i < 9; i++) put(p, EntityType.HUSK, -3.5 + i % 3 * 3.5, 12 + i / 3 * 3, true);
		});
		AuraFx.later(server, 70, () -> ultimate(p));
		// sneak = dive, right over the crowd
		AuraFx.later(server, 70 + 6 + 14, () -> p.setShiftKeyDown(true));
		AuraFx.later(server, 70 + 6 + 40, () -> p.setShiftKeyDown(false));
		// Judgement: the last strike where you look
		AuraFx.later(server, 220, () -> {
			scene(p, "thunder", 0, 0, 4);
			for (int i = 0; i < 6; i++) put(p, EntityType.HUSK, -3 + i % 3 * 3, 11 + i / 3 * 3, true);
		});
		AuraFx.later(server, 260, () -> ultimate(p));
		// one heavy hit
		AuraFx.later(server, 480, () -> {
			scene(p, null, 0, 0, 8);
			p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.NETHERITE_AXE));
			p.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 400, 5, true, false));
			who[0] = put(p, EntityType.RAVAGER, 0.5, 3.4, true);
		});
		AuraFx.later(server, 560, () -> hit(p, who[0]));
		// the finishing blow on a boss
		AuraFx.later(server, 640, () -> {
			scene(p, null, 0, 0, 2);
			who[0] = put(p, EntityType.WARDEN, 0.5, 3.2, true);
			if (who[0] != null) who[0].setHealth(12);
		});
		AuraFx.later(server, 720, () -> hit(p, who[0]));
		AuraFx.later(server, 800, () -> AuraPoints.LOGGER.info("[impactfilm] done"));
	}
}
