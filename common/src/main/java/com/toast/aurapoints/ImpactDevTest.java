package com.toast.aurapoints;

import com.mojang.brigadier.CommandDispatcher;
import com.toast.aurapoints.ability.Allies;
import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.ability.AuraFx;
import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.ability.Branch;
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

import java.util.ArrayList;
import java.util.List;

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
		dispatcher.register(Commands.literal("auradev").then(Commands.literal("impactfilm2").executes(ctx -> {
			film2(ctx.getSource().getPlayerOrException(), 0);
			return 1;
		})));
		dispatcher.register(Commands.literal("auradev").requires(s -> s.hasPermission(4)).then(Commands.literal("impacttest").executes(ctx -> {
			test(ctx.getSource().getServer());
			return 1;
		})));
	}

	// ---------------------------------------------------------------
	// /auradev impacttest: every Ultimate shows exactly one impact frame (all at once, each on its own platform)
	// ---------------------------------------------------------------

	private static final int LONG = 460;

	private static final class Pad {
		SpiritDevTest.Fake fake, friend;
		AuraType aura;
		Branch branch;
		Ability ult;
		Vec3 home;
		int frames, first = -1;
	}

	private static void test(MinecraftServer server) {
		ServerLevel level = server.overworld();
		List<Pad> pads = new ArrayList<>();
		for (AuraType a : AuraType.values()) {
			if (Ultimates.of(a) != null) pads.add(pad(a, null));
			for (Branch b : Branch.values()) if (b.aura == a && b.ultimate() != null) pads.add(pad(a, b));
		}
		var spawn = level.getSharedSpawnPos();
		for (int i = 0; i < pads.size(); i++) {
			Pad d = pads.get(i);
			d.home = new Vec3(spawn.getX() + 200.5 + i % 6 * 80, 200, spawn.getZ() + 0.5 + i / 6 * 80);
			for (int x = -1; x <= 1; x++) for (int z = -1; z <= 2; z++) level.setChunkForced(((int) d.home.x >> 4) + x, ((int) d.home.z >> 4) + z, true);
		}
		AuraFx.later(server, 100, () -> {
			for (Pad d : pads) {
				BlockPos under = BlockPos.containing(d.home).below();
				for (int x = -9; x <= 9; x++) for (int z = -9; z <= 28; z++) level.setBlock(under.offset(x, 0, z), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 2);
				try {
					d.fake.join(level);
				} catch (Exception e) {
					AuraPoints.LOGGER.error("[impacttest] no player", e);
					return;
				}
				ServerPlayer p = d.fake.p;
				var data = com.toast.aurapoints.data.AuraState.get(server).getOrCreate(p.getUUID());
				data.aura = d.aura;
				data.awakened.add(d.aura);
				data.mastery.put(d.aura, 5);
				if (d.branch != null) data.branches.put(d.aura, d.branch);
				data.owned.addAll(d.aura.abilities);
				data.owned.add(Ability.MARKED_KNIFE);
				p.teleportTo(level, d.home.x, d.home.y, d.home.z, 0, 8);
				for (double[] e : new double[][]{{0, 3}, {1.5, 5}, {-1.5, 5.5}, {0, 9}}) {
					Mob m = EntityType.HUSK.create(level);
					m.moveTo(d.home.x + e[0], d.home.y, d.home.z + e[1], 180, 0);
					m.addTag(TAG);
					m.setSilent(true);
					m.setPersistenceRequired();
					m.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(500);
					m.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED).setBaseValue(0);
					m.setHealth(500);
					level.addFreshEntity(m);
				}
			}
			com.toast.aurapoints.data.AuraState.get(server).cooldownsDisabled = true;
			for (int t = 1; t <= LONG; t++) {
				int now = t;
				AuraFx.later(server, t, () -> pads.forEach(d -> tick(d, now)));
			}
			AuraFx.later(server, LONG + 5, () -> {
				for (Pad d : pads) {
					AuraPoints.LOGGER.info("[impacttest] {}: {} impact frame(s), the first after {} ticks (must be 1)", d.ult, d.frames, d.first);
					Allies.TEST_PARTY.remove(d.fake.p.getUUID());
					if (d.friend != null) {
						Allies.TEST_PARTY.remove(d.friend.p.getUUID());
						d.friend.p.connection.disconnect(net.minecraft.network.chat.Component.literal("done"));
					}
					d.fake.p.connection.disconnect(net.minecraft.network.chat.Component.literal("done"));
				}
				level.getEntities(net.minecraft.world.level.entity.EntityTypeTest.forClass(Mob.class), m -> m.getTags().contains(TAG)).forEach(net.minecraft.world.entity.Entity::discard);
				AuraPoints.LOGGER.info("[impacttest] done, {} Ultimates", pads.size());
			});
		});
	}

	private static void friend(Pad d) {
		ServerPlayer p = d.fake.p;
		d.friend = new SpiritDevTest.Fake(java.util.UUID.nameUUIDFromBytes("impactfriend".getBytes()).toString(), "i_friend");
		try {
			d.friend.join(p.serverLevel());
		} catch (Exception e) {
			AuraPoints.LOGGER.error("[impacttest] no friend", e);
			d.friend = null;
			return;
		}
		d.friend.p.teleportTo(p.serverLevel(), d.home.x, d.home.y, d.home.z - 2, 0, 0);
		Allies.TEST_PARTY.add(p.getUUID());
		Allies.TEST_PARTY.add(d.friend.p.getUUID());
	}

	private static Pad pad(AuraType a, Branch b) {
		Pad d = new Pad();
		d.aura = a;
		d.branch = b;
		d.ult = Ultimates.of(a, b);
		d.fake = new SpiritDevTest.Fake(java.util.UUID.nameUUIDFromBytes(("impact" + d.ult).getBytes()).toString(), ("i_" + d.ult).substring(0, Math.min(16, 2 + d.ult.name().length())));
		return d;
	}

	private static void tick(Pad d, int t) {
		ServerPlayer p = d.fake.p;
		long now = p.getServer().getTickCount();
		if (t == 30) d.fake.fx.clear();
		p.setHealth(p.getMaxHealth());
		if (t == 10 && d.ult == Ability.EVERYWHERE_AT_ONCE) com.toast.aurapoints.ability.AuraAbilities.tryActivate(p, Ability.MARKED_KNIFE, now, com.toast.aurapoints.ability.CastMode.TAP);
		if (t == 31 || t == 80 && d.ult == Ability.ONE_MORE_TIME) Ultimates.press(p, now);
		// something for the Aegis to store: a hit on a friend standing by
		if (d.ult == Ability.AEGIS && t == 5) friend(d);
		if (t > 40 && t % 15 == 0 && d.friend != null) d.friend.p.hurt(p.serverLevel().damageSources().generic(), 6);
		// the ritual takes minions
		if (d.ult == Ability.SOUL_RITUAL && t >= 5 && t < 25 && t % 4 == 0) com.toast.aurapoints.ability.Summoner.devSummon(p, false, now);
		// somebody has to ride
		if (t > 40 && t < 80 && d.ult == Ability.WILD_HUNT) p.setPos(p.getX(), p.getY(), p.getZ() + 0.3);
		d.fake.tick();
		if (d.friend != null) d.friend.tick();
		int n = (int) d.fake.fx.stream().filter(s -> s.contains(";")).count();
		if (n > 0 && d.first < 0) d.first = t - 31;
		d.frames = n;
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

	/** The Ultimates that got theirs later, one after the other: aura, branch, ticks, camera. */
	private static void film2(ServerPlayer p, int i) {
		Object[][] all = {
				{AuraType.SHADOW, null, 90, 1}, {AuraType.VERDANT, null, 90, 0}, {AuraType.BLOOD, null, 70, 1}, {AuraType.MAGE, null, 120, 0},
				{AuraType.MAGE, Branch.CHRONOMANCER, 90, 1}, {AuraType.MAGE, Branch.HEALER, 70, 1}, {AuraType.MAGE, Branch.BLACK_MAGE, 70, 1},
				{AuraType.FROST, Branch.SKATER, 110, 1}, {AuraType.FATE, null, 100, 0}, {AuraType.SAND, null, 80, 1},
				{AuraType.LIGHT, Branch.INCANDESCENT, 80, 1}, {AuraType.VERDANT, Branch.SPORE, 130, 1}, {AuraType.EARTH, Branch.IRONBOUND, 80, 1},
		};
		MinecraftServer server = p.getServer();
		if (i == 0) {
			run(p, "difficulty normal");
			run(p, "time set 1500");
			run(p, "aura cooldowns off");
			run(p, "effect give @s minecraft:resistance infinite 4 true");
			run(p, "gamemode survival");
		}
		if (i >= all.length) {
			AuraPoints.LOGGER.info("[impactfilm] done");
			return;
		}
		Object[] s = all[i];
		var data = com.toast.aurapoints.data.AuraState.get(server).getOrCreate(p.getUUID());
		AuraType aura = (AuraType) s[0];
		data.mastery.put(aura, 5);
		if (s[1] == null) data.branches.remove(aura);
		else data.branches.put(aura, (Branch) s[1]);
		scene(p, aura.name().toLowerCase(java.util.Locale.ROOT), (int) s[3], 0, 6);
		for (double[] e : new double[][]{{0.5, 3}, {2.5, 5}, {-1.5, 6}, {0.5, 9}, {3, 11}}) put(p, EntityType.HUSK, e[0], e[1], true);
		AuraFx.later(server, 30, () -> ultimate(p));
		AuraFx.later(server, 30 + (int) s[2], () -> {
			for (LivingEntity e : p.serverLevel().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(40), e -> e != p)) if (!(e instanceof Mob m && m.getTags().contains(TAG))) e.discard();
			film2(p, i + 1);
		});
	}
}
