package com.toast.aurapoints;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.toast.aurapoints.ability.AuraAbilities;
import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.ability.AuraFx;
import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.ability.Branch;
import com.toast.aurapoints.ability.CastMode;
import com.toast.aurapoints.ability.Ironbound;
import com.toast.aurapoints.ability.Reactions;
import com.toast.aurapoints.ability.Ultimates;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.data.AuraPlayerData;
import com.toast.aurapoints.data.AuraState;
import com.toast.aurapoints.shim.neoforge.common.util.FakePlayerFactory;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * DEV ONLY (aurapoints.devtest): /auradev ironbound - the Ironbound branch on a fake player: kit, refill, armor, every cast,
 * both orders of the Shackle, the dome, Magnetism, Thousand Blades, and that nothing is left over. Logs [irontest] lines
 * with "(must be X)", over about 30 s. /auradev ironset [n]: the branch and n shards for whoever runs it (for screenshots).
 */
final class IronboundDevTest {

	private IronboundDevTest() {
	}

	private static final UUID ID = UUID.fromString("5d1e3c1a-0000-4000-8000-00000000b5f1");
	private static final List<Entity> SPAWNED = new ArrayList<>();

	static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("auradev").requires(s -> s.hasPermission(4))
				.then(Commands.literal("ironbound").executes(ctx -> {
					run(ctx.getSource().getServer());
					return 1;
				}))
				.then(Commands.literal("ironset").executes(ctx -> {
					ServerPlayer p = ctx.getSource().getPlayerOrException();
					AuraPlayerData d = kit(p);
					com.toast.aurapoints.network.NetworkHandler.syncAura(p, d);
					com.toast.aurapoints.network.NetworkHandler.syncOwned(p, d);
					Ironbound.devShards(p, 6);
					return 1;
				}))
				.then(Commands.literal("ironworn").executes(ctx -> {
					ServerPlayer p = ctx.getSource().getPlayerOrException();
					AuraPlayerData d = kit(p);
					com.toast.aurapoints.network.NetworkHandler.syncAura(p, d);
					com.toast.aurapoints.network.NetworkHandler.syncOwned(p, d);
					Ironbound.devWorn(p, 0, 0, 1, 1, 2, 2);
					return 1;
				}))
				.then(Commands.literal("irontour").executes(ctx -> {
					tour(ctx.getSource().getPlayerOrException());
					return 1;
				}))
				.then(Commands.literal("ironcast").then(Commands.argument("ability", com.mojang.brigadier.arguments.StringArgumentType.word())
						.then(Commands.argument("mode", com.mojang.brigadier.arguments.StringArgumentType.word()).executes(ctx -> {
							ServerPlayer p = ctx.getSource().getPlayerOrException();
							String a = com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "ability").toUpperCase(java.util.Locale.ROOT);
							if (a.equals("ULT")) return Ironbound.devBlades(p) ? 1 : 0;
							if (a.equals("SWING")) {
								p.swing(InteractionHand.MAIN_HAND, true);
								return 1;
							}
							return AuraAbilities.tryActivate(p, Ability.valueOf(a), p.getServer().getTickCount(),
									CastMode.valueOf(com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "mode").toUpperCase(java.util.Locale.ROOT))) ? 1 : 0;
						})))));
	}

	/** Every cast once in front of a real player's eyes, for a recording (aura-playtest "record"): about 36 s, facing east. */
	private static void tour(ServerPlayer p) {
		MinecraftServer server = p.getServer();
		ServerLevel level = p.serverLevel();
		AuraPlayerData d = kit(p);
		com.toast.aurapoints.network.NetworkHandler.syncAura(p, d);
		com.toast.aurapoints.network.NetworkHandler.syncOwned(p, d);
		BlockPos o = p.blockPosition();
		double x = o.getX() + 0.5, y = o.getY(), z = o.getZ() + 0.5;
		for (BlockPos b : BlockPos.betweenClosed(o.offset(13, 0, -5), o.offset(13, 6, 5))) level.setBlockAndUpdate(b, Blocks.STONE_BRICKS.defaultBlockState());
		p.teleportTo(level, x, y, z, -90, 5);
		Zombie mob = zombie(level, x + 6, y, z);
		mob.setNoAi(true);
		Vec3 chest = new Vec3(x + 6, y + 1.1, z), wall = new Vec3(o.getX() + 13, y + 1.5, z + 3.5);
		AuraState.get(server).cooldownsDisabled = true;
		record Step(int at, String what, Runnable run) {
		}
		Runnable home = () -> {
			p.teleportTo(level, x, y, z, -90, 5);
			mob.setPos(x + 6, y, z);
			mob.setHealth(100);
			Ironbound.devShards(p, 6);
		};
		for (Step s : List.of(
				new Step(1, "orbit", () -> Ironbound.devShards(p, 6)),
				new Step(60, "volley", () -> {
					look(p, chest);
					for (int i = 0; i < 6; i++) AuraFx.later(server, 1 + i * AuraConfig.EARTH_IRON_SHOT_COOLDOWN_TICKS, () -> cast(p, Ability.SHARD_VOLLEY, CastMode.TAP));
				}),
				new Step(110, "recall", () -> cast(p, Ability.SHARD_VOLLEY, CastMode.SNEAK)),
				new Step(130, "lance", () -> cast(p, Ability.SHARD_VOLLEY, CastMode.CHARGED)),
				new Step(150, "recall the lance", () -> cast(p, Ability.SHARD_VOLLEY, CastMode.SNEAK)),
				new Step(180, "grip and crush", () -> {
					home.run();
					cast(p, Ability.IRON_GRIP, CastMode.CHARGED);
				}),
				new Step(240, "shackle, the enemy", () -> {
					home.run();
					look(p, chest);
					cast(p, Ability.METAL_CABLE, CastMode.SNEAK);
				}),
				new Step(265, "shackle, the block", () -> {
					look(p, wall);
					cast(p, Ability.METAL_CABLE, CastMode.SNEAK);
				}),
				new Step(370, "dome", () -> {
					home.run();
					cast(p, Ability.IRON_GRIP, CastMode.SNEAK);
				}),
				new Step(450, "cable", () -> {
					home.run();
					look(p, new Vec3(o.getX() + 13, y + 4.5, z + 2));
					cast(p, Ability.METAL_CABLE, CastMode.TAP);
				}),
				new Step(520, "thousand blades", () -> {
					home.run();
					look(p, chest);
					Ironbound.devBlades(p);
				}),
				new Step(570, "swing", () -> p.swing(InteractionHand.MAIN_HAND, true)),
				new Step(585, "swing", () -> p.swing(InteractionHand.MAIN_HAND, true)),
				new Step(600, "swing", () -> p.swing(InteractionHand.MAIN_HAND, true)),
				new Step(740, "tour over", () -> {
					mob.discard();
					AuraState.get(server).cooldownsDisabled = false;
				}))) AuraFx.later(server, s.at, () -> {
			log("tour " + s.what);
			s.run.run();
		});
	}

	private static AuraPlayerData kit(ServerPlayer p) {
		AuraPlayerData d = AuraState.get(p.getServer()).getOrCreate(p.getUUID());
		d.aura = AuraType.EARTH;
		d.mastery.put(AuraType.EARTH, Math.max(AuraConfig.BRANCH_MASTERY_REQUIRED, 5));
		d.branches.put(AuraType.EARTH, Branch.IRONBOUND);
		d.branchUsed.add(AuraType.EARTH);
		d.owned.addAll(Branch.IRONBOUND.abilities());
		d.awakened.add(AuraType.EARTH);
		return d;
	}

	private static void log(String s) {
		AuraPoints.LOGGER.info("[irontest] {}", s);
	}

	private static String fmt(double d) {
		return String.format(java.util.Locale.ROOT, "%.2f", d);
	}

	private static Zombie zombie(ServerLevel level, double x, double y, double z) {
		Zombie e = EntityType.ZOMBIE.create(level);
		e.setPos(x, y, z);
		e.setPersistenceRequired();
		e.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
		e.getAttribute(Attributes.ARMOR).setBaseValue(0);
		e.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
		e.setHealth(100);
		e.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET)); // no burning, no metal
		level.addFreshEntity(e);
		SPAWNED.add(e);
		return e;
	}

	private static float lost(Zombie z) {
		float l = 100 - z.getHealth();
		z.setHealth(100);
		z.invulnerableTime = 0;
		return l;
	}

	private static void look(ServerPlayer p, Vec3 at) {
		p.lookAt(EntityAnchorArgument.Anchor.EYES, at);
	}

	private static boolean cast(ServerPlayer p, Ability a, CastMode mode) {
		AuraState.get(p.getServer()).cooldownsDisabled = true;
		return AuraAbilities.tryActivate(p, a, p.getServer().getTickCount(), mode);
	}

	/** The three cooldowns of Shard Volley with cooldowns on: a tap's, the Recall's, and the lance's that a Recall must not shorten. */
	private static void cooldowns(ServerPlayer p) {
		AuraState state = AuraState.get(p.getServer());
		Ability a = Ability.SHARD_VOLLEY;
		// long after the casts before: those left their cooldowns behind
		long now = p.getServer().getTickCount() + 1000;
		state.cooldownsDisabled = false;
		boolean tap = AuraAbilities.tryActivate(p, a, now, CastMode.TAP);
		int shot = AuraAbilities.cooldownLeft(p, a, now);
		boolean early = AuraAbilities.tryActivate(p, a, now + shot - 1, CastMode.TAP), second = AuraAbilities.tryActivate(p, a, now + shot, CastMode.TAP);
		boolean back = AuraAbilities.tryActivate(p, a, now + shot, CastMode.SNEAK);
		int recall = AuraAbilities.cooldownLeft(p, a, now + shot);
		boolean blocked = AuraAbilities.tryActivate(p, a, now + shot + 20, CastMode.TAP);
		log("cooldowns: tap " + tap + " " + shot + ", a tick too early " + early + ", then " + second + "; recall " + back + " " + recall + ", tap after it " + blocked
				+ " (must be true 1-" + AuraConfig.EARTH_IRON_SHOT_COOLDOWN_TICKS + ", false, true; true, over " + AuraConfig.EARTH_IRON_VOLLEY_COOLDOWN_TICKS / 2 + ", false)");
		Ironbound.forget(p);
		Ironbound.devShards(p, 6);
		long later = now + 1000;
		boolean lance = AuraAbilities.tryActivate(p, a, later, CastMode.CHARGED);
		int full = AuraAbilities.cooldownLeft(p, a, later);
		boolean home = AuraAbilities.tryActivate(p, a, later + 5, CastMode.SNEAK);
		int kept = AuraAbilities.cooldownLeft(p, a, later + 5);
		log("lance " + lance + " " + full + ", recall " + home + " leaves " + kept + " (must be true, more than " + recall + ", true, " + (full - 5) + ")");
		state.cooldownsDisabled = true;
		Ironbound.forget(p);
		Ironbound.devShards(p, 6);
	}

	private static void run(MinecraftServer server) {
		ServerLevel level = server.overworld();
		ServerPlayer p = FakePlayerFactory.get(level, new GameProfile(ID, "Ironbound"));
		AuraState state = AuraState.get(server);
		boolean cooldownsBefore = state.cooldownsDisabled;
		var spawn = level.getSharedSpawnPos();
		int y = 180, x0 = spawn.getX(), z0 = spawn.getZ();
		// a dirt floor with an iron wall 12 blocks away
		for (BlockPos b : BlockPos.betweenClosed(x0 - 6, y - 1, z0 - 8, x0 + 16, y - 1, z0 + 8)) level.setBlockAndUpdate(b, Blocks.DIRT.defaultBlockState());
		for (BlockPos b : BlockPos.betweenClosed(x0 + 14, y, z0 - 8, x0 + 14, y + 7, z0 + 8)) level.setBlockAndUpdate(b, Blocks.STONE.defaultBlockState());
		double sx = x0 + 0.5, sz = z0 + 0.5;
		p.moveTo(sx, y, sz, -90, 0);
		p.setHealth(p.getMaxHealth());
		AuraPlayerData data = kit(p);
		int[] at = {0};
		java.util.function.BiConsumer<Integer, Runnable> step = (wait, what) -> {
			at[0] += wait;
			Runnable run = () -> {
				try {
					what.run();
				} catch (Exception ex) {
					AuraPoints.LOGGER.error("[irontest] a step failed", ex);
				}
			};
			// AuraFx.later runs anything more than 1200 ticks ahead at once: late steps are queued in two goes
			if (at[0] <= 1000) AuraFx.later(server, at[0], run);
			else AuraFx.later(server, at[0] - 1000, () -> AuraFx.later(server, 1000, run));
		};
		log("kit " + Branch.current(data) + ", keys " + AuraType.EARTH.keySlots(Branch.IRONBOUND) + ", ult " + Ultimates.of(AuraType.EARTH, Branch.IRONBOUND) + ", stone skin "
				+ AuraAbilities.hasAbility(data, Ability.STONE_SKIN) + ", grounded " + AuraAbilities.hasAbility(data, Ability.GROUNDED)
				+ " (must be IRONBOUND, [METAL_CABLE, SHARD_VOLLEY, IRON_GRIP], THOUSAND_BLADES, false, true)");
		Ironbound.forget(p);
		// ---- the refill: the passive tick by hand (a fake player is not in the player list)
		p.setOnGround(true);
		long now = server.getTickCount();
		for (int i = 0; i < AuraConfig.EARTH_IRON_REFILL_TICKS * 3; i++) Ironbound.tickPassives(p, data, now + i);
		log("three refills on dirt: " + Ironbound.shards(p) + " shards, armor " + fmt(Ironbound.devArmor(p)) + " (must be 3, " + fmt(3 * AuraConfig.EARTH_IRON_SHARD_ARMOR) + ")");
		for (int i = 0; i < AuraConfig.EARTH_IRON_REFILL_TICKS * 20; i++) Ironbound.tickPassives(p, data, now + i);
		log("full: " + Ironbound.shards(p) + ", forms " + Ironbound.devForms(p) + " (must be " + AuraConfig.EARTH_IRON_SHARDS_MAX + ", 1)");
		Ironbound.devShards(p, 0);
		log("no shards: cable " + cast(p, Ability.METAL_CABLE, CastMode.TAP) + ", volley " + cast(p, Ability.SHARD_VOLLEY, CastMode.TAP) + ", grip " + cast(p, Ability.IRON_GRIP, CastMode.TAP) + " (must be false, false, false)");

		// ---- volley: a tap throws one, six taps hit and stick, then the recall cuts and brings them home
		Zombie z = zombie(level, sx + 7, y, sz);
		step.accept(5, () -> {
			Ironbound.devShards(p, 6);
			look(p, z.position().add(0, 1, 0));
			log("one tap: " + cast(p, Ability.SHARD_VOLLEY, CastMode.TAP) + ", left " + Ironbound.shards(p) + ", out " + Ironbound.out(p) + " (must be true, 5, 1)");
			for (int i = 0; i < 5; i++) cast(p, Ability.SHARD_VOLLEY, CastMode.TAP);
			log("six taps: left " + Ironbound.shards(p) + ", out " + Ironbound.out(p) + ", a seventh " + cast(p, Ability.SHARD_VOLLEY, CastMode.TAP) + " (must be 0, 6, false)");
		});
		step.accept(14, () -> {
			log("volley hit: " + fmt(lost(z)) + ", still out " + Ironbound.out(p) + " (must be " + fmt(6 * AuraConfig.EARTH_IRON_VOLLEY_DAMAGE) + " x the mob damage factor, 6)");
			log("recall: " + cast(p, Ability.SHARD_VOLLEY, CastMode.SNEAK) + " (must be true)");
		});
		step.accept(20, () -> {
			log("recall hit: " + fmt(lost(z)) + ", back " + Ironbound.shards(p) + ", out " + Ironbound.out(p) + " (must be about " + fmt(6 * AuraConfig.EARTH_IRON_RECALL_DAMAGE) + ", 6, 0)");
			log("recall with none out: " + cast(p, Ability.SHARD_VOLLEY, CastMode.SNEAK) + " (must be false)");
			cooldowns(p);
		});
		// ---- the lance goes through both
		Zombie[] second = new Zombie[1];
		step.accept(1, () -> {
			z.setPos(sx + 7, y, sz);
			second[0] = zombie(level, sx + 10, y, sz);
			look(p, z.position().add(0, 1, 0));
			cast(p, Ability.SHARD_VOLLEY, CastMode.CHARGED);
		});
		step.accept(12, () -> {
			String must = fmt(AuraConfig.EARTH_IRON_LANCE_DAMAGE + 6 * AuraConfig.EARTH_IRON_LANCE_DAMAGE_PER_SHARD);
			log("lance: " + fmt(lost(z)) + " and " + fmt(lost(second[0])) + ", out " + Ironbound.out(p) + " (must be about " + must + " twice, 6)");
			cast(p, Ability.SHARD_VOLLEY, CastMode.SNEAK);
		});
		// ---- grip and crush, with and without iron on
		step.accept(20, () -> {
			lost(z);
			lost(second[0]);
			second[0].discard();
			z.setPos(sx + 7, y, sz);
			look(p, z.position().add(0, 1, 0));
			log("grip: " + cast(p, Ability.IRON_GRIP, CastMode.TAP) + ", rooted " + Reactions.isRooted(z) + ", hit " + fmt(lost(z)) + ", shards " + Ironbound.shards(p) + " (must be true, true, about "
					+ fmt(AuraConfig.EARTH_IRON_GRIP_DAMAGE) + ", " + (6 - AuraConfig.EARTH_IRON_GRIP_SHARDS) + ")");
		});
		step.accept(AuraConfig.EARTH_IRON_GRIP_TICKS + 3, () -> {
			log("grip over: rooted " + Reactions.isRooted(z) + " (must be false)");
			Ironbound.devShards(p, 6);
			look(p, z.position().add(0, 1, 0));
			cast(p, Ability.IRON_GRIP, CastMode.CHARGED);
		});
		step.accept(18, () -> {
			log("crush: " + fmt(lost(z)) + " (must be about " + fmt(AuraConfig.EARTH_IRON_GRIP_DAMAGE + AuraConfig.EARTH_IRON_CRUSH_DAMAGE) + ")");
			z.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
			z.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.NETHERITE_CHESTPLATE));
			z.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.DIAMOND_LEGGINGS));
			log("metal worn: " + Ironbound.metalWorn(z) + ", 10 becomes " + fmt(Ironbound.magnetism(data, z, 10)) + " (must be 2, " + fmt(10 * (1 + 2 * AuraConfig.EARTH_IRON_MAGNETISM_PER_PIECE)) + ")");
			for (EquipmentSlot s : new EquipmentSlot[]{EquipmentSlot.CHEST, EquipmentSlot.LEGS}) z.setItemSlot(s, ItemStack.EMPTY);
			z.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
		});
		// ---- the Shackle: enemy first, then block
		step.accept(25, () -> {
			Ironbound.devShards(p, 6);
			look(p, z.position().add(0, 1, 0));
			boolean a = cast(p, Ability.METAL_CABLE, CastMode.SNEAK), waiting = Ironbound.chainWaiting(p);
			boolean again = cast(p, Ability.METAL_CABLE, CastMode.SNEAK); // still at the enemy: needs a block (the wall behind is one)
			log("shackle, enemy first: " + a + ", waiting " + waiting + ", shards " + Ironbound.shards(p) + ", second press " + again + ", chained " + Ironbound.chained(z) + " (must be true, true, 3, true, true)");
			z.setPos(sx + 2, y, sz);
		});
		step.accept(12, () -> log("dragged to the block: " + fmt(z.getX() - sx) + " (must be over 8, the wall is at 13.5)"));
		step.accept(AuraConfig.EARTH_IRON_CHAIN_TICKS, () -> log("after the hold: chained " + Ironbound.chained(z) + ", shards " + Ironbound.shards(p) + " (must be false, 6)"));
		// block first, then enemy
		step.accept(2, () -> {
			z.setPos(sx + 7, y, sz);
			look(p, new Vec3(x0 + 14, y + 1, sz + 4));
			boolean a = cast(p, Ability.METAL_CABLE, CastMode.SNEAK);
			boolean wrong = cast(p, Ability.METAL_CABLE, CastMode.SNEAK);
			look(p, z.position().add(0, 1, 0));
			boolean b = cast(p, Ability.METAL_CABLE, CastMode.SNEAK);
			log("shackle, block first: " + a + ", a second block " + wrong + ", then the enemy " + b + ", chained " + Ironbound.chained(z) + " (must be true, false, true, true)");
			Ironbound.forget(p);
			Ironbound.devShards(p, 6);
			look(p, new Vec3(x0 + 14, y + 1, sz + 4));
			cast(p, Ability.METAL_CABLE, CastMode.SNEAK);
		});
		step.accept(AuraConfig.EARTH_IRON_CHAIN_WAIT_TICKS + 12, () -> log("first end left waiting: " + Ironbound.chainWaiting(p) + ", shards " + Ironbound.shards(p) + " (must be false, 6)"));
		// ---- the dome eats an arrow
		Arrow[] arrow = new Arrow[1];
		step.accept(1, () -> {
			z.setPos(sx + 7, y, sz);
			cast(p, Ability.IRON_GRIP, CastMode.SNEAK);
			arrow[0] = new Arrow(level, z, new ItemStack(Items.ARROW), null);
			arrow[0].setPos(sx + 6, y + 1.2, sz);
			arrow[0].shoot(-1, 0, 0, 2.5f, 0);
			level.addFreshEntity(arrow[0]);
		});
		step.accept(8, () -> log("arrow at the dome: gone " + arrow[0].isRemoved() + " (must be true)"));
		// ---- the cable: the fake player is moved by its own speed here
		step.accept(AuraConfig.EARTH_IRON_DOME_TICKS + 14, () -> {
			z.setPos(sx + 7, y, sz + 6);
			Ironbound.devShards(p, 6);
			p.moveTo(sx, y, sz, -90, 0);
			look(p, new Vec3(x0 + 14, y + 5, sz));
			log("cable: " + cast(p, Ability.METAL_CABLE, CastMode.TAP) + ", shards " + Ironbound.shards(p) + " (must be true, 0)");
		});
		for (int i = 0; i < 40; i++) step.accept(1, () -> {
			if (Ironbound.shards(p) == 0) p.setPos(p.position().add(p.getDeltaMovement()));
		});
		step.accept(1, () -> {
			log("pulled to: " + fmt(p.getX() - sx) + ", " + fmt(p.getY() - y) + ", shards " + Ironbound.shards(p) + " (must be 11-14, 2-7, 6)");
			p.moveTo(sx, y, sz, -90, 0);
			p.setDeltaMovement(Vec3.ZERO);
		});
		// ---- the end of the pull: over the edge of the wall (its top is 8 up), but not from far below it. With gravity and collisions
		Runnable fall = () -> {
			p.move(net.minecraft.world.entity.MoverType.SELF, p.getDeltaMovement());
			Vec3 v = p.getDeltaMovement();
			boolean ground = p.onGround();
			p.setDeltaMovement(v.x * (ground ? 0.55 : 0.91), (v.y - 0.08) * 0.98, v.z * (ground ? 0.55 : 0.91));
		};
		record Climb(String name, double aim, CastMode mode, String must) {
		}
		for (Climb k : List.of(new Climb("near the top", 7.4, CastMode.TAP, "8.00 or more, over 13.7, 8.00: on top"), new Climb("two below", 6.2, CastMode.TAP, "8.00 or more, over 13.7, 8.00: on top"),
				new Climb("far below", 2.5, CastMode.TAP, "under 7, under 13.8, 0"), new Climb("slingshot", 6.5, CastMode.CHARGED, "8.00 or more, over 16, any: flung over it"))) {
			double[] best = {0, 0};
			step.accept(2, () -> {
				z.setPos(sx + 2, y, sz + 7);
				Ironbound.forget(p);
				Ironbound.devShards(p, 6);
				p.moveTo(sx + 3, y, sz, -90, 0);
				p.setDeltaMovement(Vec3.ZERO);
				look(p, new Vec3(x0 + 14, y + k.aim, sz));
				if (!cast(p, Ability.METAL_CABLE, k.mode)) log("climb, " + k.name + ": the cast FAILED");
			});
			for (int i = 0; i < 45; i++) step.accept(1, () -> {
				fall.run();
				best[0] = Math.max(best[0], p.getY() - y);
				best[1] = Math.max(best[1], p.getX() - x0);
			});
			step.accept(1, () -> {
				log("climb, " + k.name + ": highest " + fmt(best[0]) + ", furthest " + fmt(best[1]) + ", now " + fmt(p.getY() - y) + " (must be " + k.must + ")");
				Ironbound.forget(p);
				Ironbound.devShards(p, 6);
				p.moveTo(sx, y, sz, -90, 0);
				p.setDeltaMovement(Vec3.ZERO);
			});
		}
		// ---- the jump key: hooked 2.5 up a wall that is 8 high, off the chain mid-pull, right after it, and never twice
		for (String when : List.of("mid-pull", "right after", "too late")) {
			double[] best = {0, 0};
			int press = when.equals("mid-pull") ? 9 : 0;
			int[] over = {-1};
			step.accept(2, () -> {
				z.setPos(sx + 2, y, sz + 7);
				Ironbound.forget(p);
				Ironbound.devShards(p, 6);
				p.moveTo(sx + 3, y, sz, -90, 0);
				p.setDeltaMovement(Vec3.ZERO);
				look(p, new Vec3(x0 + 14, y + 2.5, sz));
				Ironbound.jump(p);
				if (p.getDeltaMovement().y > 0.1 || !cast(p, Ability.METAL_CABLE, CastMode.TAP)) log("jump, " + when + ": the start FAILED");
			});
			for (int i = 0; i < 45; i++) {
				int tick = i;
				step.accept(1, () -> {
					if (over[0] < 0 && tick > 4 && !Ironbound.pulling(p)) over[0] = tick;
					if (press > 0 ? tick == press || tick == press + 3 : over[0] >= 0 && tick == over[0] + (when.equals("too late") ? 16 : 3)) Ironbound.jump(p);
					fall.run();
					best[0] = Math.max(best[0], p.getY() - y);
					best[1] = Math.max(best[1], p.getX() - x0);
				});
			}
			step.accept(1, () -> log("jump, " + when + ": highest " + fmt(best[0]) + ", furthest " + fmt(best[1]) + " (must be " + (when.equals("too late") ? "about 3.0" : "4 to 6") + ")"));
		}
		step.accept(1, () -> {
			Ironbound.forget(p);
			Ironbound.devShards(p, 6);
			p.moveTo(sx, y, sz, -90, 0);
			p.setDeltaMovement(Vec3.ZERO);
		});
		// ---- cooldowns off: a block about 100 blocks away, out of reach otherwise
		BlockPos far = new BlockPos(x0 + 80, y + 60, z0);
		step.accept(2, () -> {
			for (int cx = (x0 - 16) >> 4; cx <= (x0 + 96) >> 4; cx++) for (int cz = (z0 - 16) >> 4; cz <= (z0 + 16) >> 4; cz++) level.setChunkForced(cx, cz, true);
			level.setBlockAndUpdate(far, Blocks.STONE.defaultBlockState());
			Ironbound.forget(p);
			Ironbound.devShards(p, 6);
			look(p, Vec3.atCenterOf(far));
			long later = server.getTickCount() + 2000;
			state.cooldownsDisabled = false;
			boolean on = AuraAbilities.tryActivate(p, Ability.METAL_CABLE, later, CastMode.TAP);
			state.cooldownsDisabled = true;
			log("100 blocks: with cooldowns " + on + ", without " + cast(p, Ability.METAL_CABLE, CastMode.TAP) + " (must be false, true)");
		});
		for (int i = 0; i < 110; i++) step.accept(1, () -> {
			if (Ironbound.shards(p) == 0) p.setPos(p.position().add(p.getDeltaMovement()));
		});
		step.accept(1, () -> {
			log("pulled all the way: " + fmt(p.position().distanceTo(Vec3.atCenterOf(far))) + " from the block, shards " + Ironbound.shards(p) + " (must be under 4, 6)");
			p.moveTo(sx, y, sz, -90, 0);
			p.setDeltaMovement(Vec3.ZERO);
			z.setPos(sx + 7, y, sz);
			look(p, z.position().add(0, 1, 0));
			boolean enemy = cast(p, Ability.METAL_CABLE, CastMode.SNEAK);
			look(p, Vec3.atCenterOf(far));
			log("long shackle: " + enemy + ", " + cast(p, Ability.METAL_CABLE, CastMode.SNEAK) + ", chained " + Ironbound.chained(z) + " (must be true, true, true)");
		});
		step.accept(10, () -> {
			log("still chained after 10 ticks: " + Ironbound.chained(z) + ", pulled " + fmt(z.position().distanceTo(new Vec3(sx + 7, y, sz))) + " (must be true, over 2)");
			Ironbound.forget(p);
			Ironbound.devShards(p, 6);
			z.setDeltaMovement(Vec3.ZERO);
		});
		// ---- pressed again during the pull: on to a block the other way, then the let-go (with cooldowns on)
		BlockPos behind = new BlockPos(x0 - 10, y + 50, z0);
		Runnable fly = () -> {
			if (Ironbound.shards(p) == 0) p.setPos(p.position().add(p.getDeltaMovement()));
		};
		step.accept(1, () -> {
			level.setBlockAndUpdate(behind, Blocks.STONE.defaultBlockState());
			p.moveTo(sx, y, sz, -90, 0);
			p.setDeltaMovement(Vec3.ZERO);
			look(p, Vec3.atCenterOf(far));
			cast(p, Ability.METAL_CABLE, CastMode.TAP);
		});
		for (int i = 0; i < 25; i++) step.accept(1, fly);
		step.accept(1, () -> {
			look(p, Vec3.atCenterOf(far));
			boolean same = cast(p, Ability.METAL_CABLE, CastMode.TAP);
			look(p, Vec3.atCenterOf(behind));
			log("mid-pull: the same block " + same + ", another " + cast(p, Ability.METAL_CABLE, CastMode.TAP) + ", pulling " + Ironbound.pulling(p) + ", shards " + Ironbound.shards(p) + " (must be false, true, true, 0)");
		});
		for (int i = 0; i < 80; i++) step.accept(1, fly);
		step.accept(1, () -> {
			log("went to the second: " + fmt(p.position().distanceTo(Vec3.atCenterOf(behind))) + " from it, shards " + Ironbound.shards(p) + ", forms " + Ironbound.devForms(p) + " (must be under 4, 6, 0 or 1)");
			p.moveTo(sx, y, sz, -90, 0);
			p.setDeltaMovement(Vec3.ZERO);
			look(p, new Vec3(x0 + 14, y + 5, sz));
			long later = server.getTickCount() + 4000;
			state.cooldownsDisabled = false;
			boolean first = AuraAbilities.tryActivate(p, Ability.METAL_CABLE, later, CastMode.TAP);
			look(p, new Vec3(x0 + 14, y + 3, sz + 3));
			boolean other = AuraAbilities.tryActivate(p, Ability.METAL_CABLE, later + 4, CastMode.TAP), still = Ironbound.pulling(p);
			p.setXRot(-90);
			boolean cancel = AuraAbilities.tryActivate(p, Ability.METAL_CABLE, later + 5, CastMode.TAP);
			state.cooldownsDisabled = true;
			log("cooldowns on: cable " + first + ", another block " + other + ", still pulling " + still + ", at the sky " + cancel + ", pulling " + Ironbound.pulling(p) + " (must be true, false, true, true, false)");
		});
		step.accept(8, () -> {
			log("let go: shards " + Ironbound.shards(p) + " (must be 6)");
			Ironbound.forget(p);
			Ironbound.devShards(p, 6);
			p.moveTo(sx, y, sz, -90, 0);
			p.setDeltaMovement(Vec3.ZERO);
			for (BlockPos b : List.of(far, behind)) level.setBlockAndUpdate(b, Blocks.AIR.defaultBlockState());
			for (int cx = (x0 - 16) >> 4; cx <= (x0 + 96) >> 4; cx++) for (int cz = (z0 - 16) >> 4; cz <= (z0 + 16) >> 4; cz++) level.setChunkForced(cx, cz, false);
		});
		// ---- wear: the most worn go first, the third throw of a shard is its last (written for EARTH_IRON_SHARD_THROWS 3)
		step.accept(2, () -> {
			z.setPos(sx + 7, y, sz);
			z.setDeltaMovement(Vec3.ZERO);
			Ironbound.forget(p);
			Ironbound.devShards(p, 6);
			p.moveTo(sx, y, sz, -90, 0);
		});
		for (int i = 1; i <= 2; i++) {
			int times = i;
			step.accept(1, () -> {
				z.setPos(sx + 7, y, sz);
				look(p, z.position().add(0, 1, 0));
				for (int k = 0; k < 2; k++) cast(p, Ability.SHARD_VOLLEY, CastMode.TAP);
			});
			step.accept(12, () -> cast(p, Ability.SHARD_VOLLEY, CastMode.SNEAK));
			step.accept(18, () -> log("wear, two thrown " + times + " times: " + Ironbound.devThrown(p) + " (must be [0, 0, 0, 0, " + times + ", " + times + "])"));
		}
		step.accept(1, () -> {
			z.setPos(sx + 7, y, sz);
			look(p, z.position().add(0, 1, 0));
			lost(z);
			cast(p, Ability.SHARD_VOLLEY, CastMode.CHARGED);
		});
		step.accept(12, () -> {
			log("wear, the lance: hit " + fmt(lost(z)) + ", out " + Ironbound.out(p) + " (must be over 10, 4: two shattered)");
			cast(p, Ability.SHARD_VOLLEY, CastMode.SNEAK);
		});
		step.accept(20, () -> {
			log("wear, the lance back: " + Ironbound.devThrown(p) + " (must be [1, 1, 1, 1])");
			Ironbound.devWorn(p, 0, 2);
			z.setPos(sx + 7, y, sz);
			look(p, z.position().add(0, 1, 0));
			lost(z);
			cast(p, Ability.SHARD_VOLLEY, CastMode.TAP);
		});
		step.accept(12, () -> {
			log("wear, a last throw: hit " + fmt(lost(z)) + ", out " + Ironbound.out(p) + ", left " + Ironbound.devThrown(p) + ", recall " + cast(p, Ability.SHARD_VOLLEY, CastMode.SNEAK)
					+ " (must be over 1, 0, [0], false)");
			Ironbound.devWorn(p, 2);
			look(p, new Vec3(sx, y + 40, sz + 1));
			cast(p, Ability.SHARD_VOLLEY, CastMode.TAP);
		});
		step.accept(4, () -> log("wear, called back in the air: " + cast(p, Ability.SHARD_VOLLEY, CastMode.SNEAK) + " (must be true)"));
		step.accept(20, () -> {
			log("wear, it broke on the way home: shards " + Ironbound.shards(p) + ", out " + Ironbound.out(p) + " (must be 0, 0)");
			Ironbound.forget(p);
			Ironbound.devShards(p, 6);
			lost(z);
		});
		// ---- Shard Burst: evenly round, one at the nearest enemy (behind them here), not at the cow that is nearer
		net.minecraft.world.entity.animal.Cow cow = net.minecraft.world.entity.EntityType.COW.create(level);
		for (int count : new int[]{1, 3, 4, 6}) {
			step.accept(2, () -> {
				Ironbound.forget(p);
				Ironbound.devShards(p, count);
				p.moveTo(sx, y, sz, -90, 80);
				z.setPos(sx - 3, y, sz + 5);
				z.setDeltaMovement(Vec3.ZERO);
				cow.setNoAi(true);
				cow.setPos(sx + 2, y, sz - 2);
				if (!SPAWNED.contains(cow)) {
					SPAWNED.add(cow);
					level.addFreshEntity(cow);
				}
				lost(z);
				boolean ok = cast(p, Ability.SHARD_VOLLEY, CastMode.CHARGED);
				int to = Math.floorMod((int) Math.round(Math.toDegrees(Math.atan2(5, -3))), 360);
				log("burst of " + count + ": " + ok + ", headings " + Ironbound.devHeadings(p) + " (must be true, from about " + to + " in steps of " + 360 / count + ")");
			});
			// it runs: the one shard steers after it
			step.accept(1, () -> z.setPos(sx - 4, y, sz + 4));
			step.accept(12, () -> log("burst of " + count + ": hit " + fmt(lost(z)) + ", out " + Ironbound.out(p) + " (must be about " + fmt(AuraConfig.EARTH_IRON_BURST_DAMAGE) + " x the mob damage factor, " + count + ")"));
		}
		step.accept(1, () -> {
			cow.discard();
			cast(p, Ability.SHARD_VOLLEY, CastMode.SNEAK);
		});
		step.accept(30, () -> {
			log("burst, called back: " + Ironbound.devThrown(p) + " (must be [1, 1, 1, 1, 1, 1])");
			Ironbound.forget(p);
			Ironbound.devShards(p, 6);
			p.moveTo(sx, y, sz, -90, 0);
			lost(z);
		});
		// ---- a shard in the hand: taking, hitting, breaking, throwing, putting away
		var inv = p.getInventory();
		Runnable tick = () -> Ironbound.tickPassives(p, data, server.getTickCount());
		java.util.function.Supplier<String> hand = () -> p.getMainHandItem().is(AuraPoints.IRON_SHARD.get()) ? "shard " + p.getMainHandItem().getDamageValue() : p.getMainHandItem().isEmpty() ? "empty" : p.getMainHandItem().getItem().toString();
		step.accept(2, () -> {
			inv.clearContent();
			inv.selected = 0;
			ItemStack sword = new ItemStack(Items.IRON_SWORD);
			inv.setItem(0, sword);
			Ironbound.devWorn(p, 0, 0, 0, 0, 1, 2);
			Ironbound.takeInHand(p, 4);
			tick.run();
			log("hand, the fifth: " + hand.get() + ", left " + Ironbound.devThrown(p) + ", sword kept " + inv.contains(sword) + " (must be shard " + AuraConfig.EARTH_IRON_SHARD_MELEE_HITS + ", [0, 0, 0, 0, 2], true)");
			Ironbound.takeInHand(p, 0);
			tick.run();
			log("hand, another: " + hand.get() + ", left " + Ironbound.devThrown(p) + " (must be shard 0, [0, 0, 0, 1, 2])");
			inv.selected = 3;
			tick.run();
			log("hand, slot changed: " + hand.get() + ", left " + Ironbound.devThrown(p) + ", first slot " + inv.getItem(0).getItem() + " (must be empty, [0, 0, 0, 0, 1, 2], minecraft:iron_sword)");
			inv.selected = 0;
			Ironbound.takeInHand(p, 0);
			ItemStack moved = p.getMainHandItem();
			inv.setItem(0, ItemStack.EMPTY);
			inv.setItem(20, moved);
			tick.run();
			log("hand, moved to a bag slot: " + hand.get() + ", left " + Ironbound.devThrown(p).size() + ", copies " + inv.countItem(AuraPoints.IRON_SHARD.get()) + " (must be minecraft:iron_sword, 6, 0)");
			Ironbound.takeInHand(p, 0);
			p.drop(true);
			tick.run();
			int lying = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, p.getBoundingBox().inflate(8)).size();
			log("hand, dropped: " + hand.get() + ", left " + Ironbound.devThrown(p).size() + ", on the floor " + lying + " (must be minecraft:iron_sword, 6, 0)");
			for (int i = 1; i < 36; i++) inv.setItem(i, new ItemStack(Items.DIRT, 64));
			Ironbound.takeInHand(p, 0);
			tick.run();
			log("hand, inventory full: " + hand.get() + ", left " + Ironbound.devThrown(p).size() + " (must be minecraft:iron_sword, 6)");
			inv.clearContent();
			ItemStack stray = com.toast.aurapoints.item.IronShardItem.of(0, 6);
			inv.setItem(5, stray);
			stray.inventoryTick(level, p, 5, false);
			log("hand, a stray copy: " + inv.countItem(AuraPoints.IRON_SHARD.get()) + " (must be 0)");
			inv.setItem(0, sword);
			inv.offhand.set(0, new ItemStack(Items.SHIELD));
			Ironbound.devShards(p, 6);
			Ironbound.takeInHand(p, 0);
			z.setPos(sx + 2, y, sz);
			look(p, z.position().add(0, 1, 0));
			lost(z);
		});
		int hits = AuraConfig.EARTH_IRON_SHARD_THROWS * AuraConfig.EARTH_IRON_SHARD_MELEE_HITS;
		for (int i = 1; i <= hits; i++) {
			int hit = i;
			step.accept(2, () -> {
				// a fake player doesn't tick: its weapon's attributes by hand
				p.getMainHandItem().forEachModifier(EquipmentSlot.MAINHAND, (a, m) -> p.getAttribute(a).addOrUpdateTransientModifier(m));
				p.attack(z);
				float hurt = lost(z);
				String before = hand.get();
				tick.run();
				if (hit == 1 || hit == hits) log("hand, hit " + hit + ": " + fmt(hurt) + ", " + before + ", then " + hand.get() + ", left " + Ironbound.devThrown(p).size() + ", shield kept " + p.getOffhandItem().is(Items.SHIELD)
						+ " (must be about " + fmt(AuraConfig.EARTH_IRON_SHARD_MELEE_DAMAGE * 0.2) + " - a fake player never winds up, a real one does 5 x that -, shard " + hit + ", then " + (hit == hits ? "minecraft:iron_sword" : "shard 1") + ", 5, true)");
			});
		}
		step.accept(2, () -> {
			inv.offhand.set(0, ItemStack.EMPTY);
			z.setPos(sx + 7, y, sz);
			look(p, z.position().add(0, 1, 0));
			Ironbound.devWorn(p, 0, 1);
			Ironbound.takeInHand(p, 1);
			var used = p.getMainHandItem().use(level, p, InteractionHand.MAIN_HAND);
			log("hand, thrown: " + used.getResult() + ", " + hand.get() + ", left " + Ironbound.devThrown(p) + ", out " + Ironbound.out(p) + " (must be CONSUME, minecraft:iron_sword, [0], 1)");
		});
		step.accept(12, () -> {
			log("hand, the throw hit: " + fmt(lost(z)) + " (must be over 1)");
			cast(p, Ability.SHARD_VOLLEY, CastMode.SNEAK);
		});
		step.accept(20, () -> {
			log("hand, called back: " + Ironbound.devThrown(p) + " (must be [0, 2])");
			Ironbound.takeInHand(p, 0);
			Ironbound.forget(p);
			log("hand, all gone: " + hand.get() + " (must be minecraft:iron_sword)");
			inv.clearContent();
			for (var a : List.of(Attributes.ATTACK_DAMAGE, Attributes.ATTACK_SPEED)) {
				p.getAttribute(a).removeModifier(net.minecraft.world.item.Item.BASE_ATTACK_DAMAGE_ID);
				p.getAttribute(a).removeModifier(net.minecraft.world.item.Item.BASE_ATTACK_SPEED_ID);
			}
			Ironbound.devShards(p, 6);
			lost(z);
		});
		// ---- the Ultimate: swings throw, the rest rains
		step.accept(2, () -> {
			z.setPos(sx + 7, y, sz);
			lost(z);
			look(p, z.position().add(0, 1, 0));
			log("ultimate: " + Ironbound.devBlades(p) + ", blades " + Ironbound.bladesLeft(p) + " (must be true, " + AuraConfig.EARTH_IRON_BLADES_COUNT + ")");
		});
		step.accept(20, () -> {
			p.swinging = true;
			p.swingTime = 0;
		});
		step.accept(1, () -> p.swinging = false);
		step.accept(14, () -> log("one swing: left " + Ironbound.bladesLeft(p) + ", hit " + fmt(lost(z)) + " (must be " + (AuraConfig.EARTH_IRON_BLADES_COUNT - AuraConfig.EARTH_IRON_BLADES_PER_SWING) + ", about "
				+ fmt(AuraConfig.EARTH_IRON_BLADES_PER_SWING * AuraConfig.EARTH_IRON_BLADES_DAMAGE) + ")"));
		step.accept(AuraConfig.EARTH_IRON_BLADES_TICKS - 10, () -> log("rain: left " + Ironbound.bladesLeft(p) + ", hit " + fmt(lost(z)) + " (must be 0, over 10)"));
		// ---- leaving the branch cleans up
		step.accept(30, () -> {
			data.branches.remove(AuraType.EARTH);
			Ironbound.tickPassives(p, data, server.getTickCount());
			log("left the branch: forms " + Ironbound.devForms(p) + ", armor " + fmt(Ironbound.devArmor(p)) + ", shards " + Ironbound.shards(p) + " (must be 0, 0.00, 0)");
			for (Entity e : SPAWNED) e.discard();
			SPAWNED.clear();
			for (BlockPos b : BlockPos.betweenClosed(x0 - 6, y - 1, z0 - 8, x0 + 16, y + 7, z0 + 8)) level.setBlockAndUpdate(b, Blocks.AIR.defaultBlockState());
			state.cooldownsDisabled = cooldownsBefore;
			log("done");
		});
	}
}
