package com.toast.aurapoints;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.toast.aurapoints.ability.AuraAbilities;
import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.ability.AuraFx;
import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.ability.Branch;
import com.toast.aurapoints.ability.CastMode;
import com.toast.aurapoints.ability.Flash;
import com.toast.aurapoints.ability.Ultimates;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.data.AuraPlayerData;
import com.toast.aurapoints.data.AuraState;
import com.toast.aurapoints.shim.neoforge.common.util.FakePlayerFactory;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * DEV ONLY (aurapoints.devtest): /auradev flash - Thunder's Flash branch on a fake player: the knives, every cast, the passives,
 * both chains and the Ultimate; logs [flashtest] lines with "(must be X)", about 25 s. /auradev flashset = the branch for whoever
 * runs it, /auradev flashmove NAME = one move of it with something to hit.
 */
final class FlashDevTest {

	private FlashDevTest() {
	}

	private static final UUID ID = UUID.fromString("5d1e3c1a-0000-4000-8000-00000000f1a5");
	private static boolean running;

	static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("auradev").requires(s -> s.hasPermission(4))
				.then(Commands.literal("flash").executes(ctx -> {
					run(ctx.getSource().getServer());
					return 1;
				}))
				.then(Commands.literal("flashset").executes(ctx -> {
					ServerPlayer p = ctx.getSource().getPlayerOrException();
					AuraPlayerData d = kit(p);
					AuraState.get(p.getServer()).cooldownsDisabled = true;
					com.toast.aurapoints.network.NetworkHandler.syncAura(p, d);
					com.toast.aurapoints.network.NetworkHandler.syncOwned(p, d);
					return 1;
				}))
				.then(Commands.literal("flashmove").then(Commands.argument("move", StringArgumentType.word()).executes(ctx ->
						show(ctx.getSource().getPlayerOrException(), StringArgumentType.getString(ctx, "move"))))));
	}

	private static AuraPlayerData kit(ServerPlayer p) {
		AuraPlayerData d = AuraState.get(p.getServer()).getOrCreate(p.getUUID());
		d.aura = AuraType.THUNDER;
		d.mastery.put(AuraType.THUNDER, Math.max(AuraConfig.BRANCH_MASTERY_REQUIRED, 5));
		d.branches.put(AuraType.THUNDER, Branch.FLASH);
		d.branchUsed.add(AuraType.THUNDER);
		d.awakened.add(AuraType.THUNDER);
		d.owned.addAll(Branch.FLASH.abilities());
		return d;
	}

	private static void log(String s) {
		AuraPoints.LOGGER.info("[flashtest] {}", s);
	}

	private static String f(double d) {
		return String.format(Locale.ROOT, "%.2f", d);
	}

	private static String at(Vec3 v, Vec3 home) {
		Vec3 d = v.subtract(home);
		return "(" + f(d.x) + " " + f(d.y) + " " + f(d.z) + ")";
	}

	private static Mob dummy(ServerPlayer p, double ahead, double right) {
		return dummy(p, EntityType.HUSK, ahead, right);
	}

	/** Something {@code ahead} blocks in front and {@code right} to the side, looking at them. */
	private static Mob dummy(ServerPlayer p, EntityType<? extends Mob> type, double ahead, double right) {
		float yaw = (float) Math.toRadians(p.getYRot());
		Vec3 fwd = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw)), at = p.position().add(fwd.scale(ahead)).add(-fwd.z * right, 0, fwd.x * right);
		Mob e = type.create(p.serverLevel());
		e.moveTo(at.x, p.getY(), at.z, p.getYRot() + 180, 0);
		e.setYHeadRot(e.getYRot());
		e.setYBodyRot(e.getYRot());
		e.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200);
		e.getAttribute(Attributes.ARMOR).setBaseValue(0);
		e.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
		e.setHealth(200);
		e.setNoAi(true);
		e.setSilent(true);
		p.serverLevel().addFreshEntity(e);
		return e;
	}

	private static double lost(LivingEntity e) {
		return e.getMaxHealth() - e.getHealth();
	}

	private static boolean cast(ServerPlayer p, Ability a, CastMode mode) {
		return AuraAbilities.tryActivate(p, a, p.getServer().getTickCount(), mode);
	}

	private static final List<Mob> SHOWN = new ArrayList<>();

	private static int show(ServerPlayer p, String name) {
		switch (name) {
			case "mobs" -> {
				SHOWN.forEach(Mob::discard);
				SHOWN.clear();
				SHOWN.add(dummy(p, 6, 3));
				SHOWN.add(dummy(p, 6.5, -3));
				SHOWN.add(dummy(p, 5, 0));
			}
			case "nomobs" -> {
				SHOWN.forEach(Mob::discard);
				SHOWN.clear();
			}
			case "knife" -> cast(p, Ability.MARKED_KNIFE, CastMode.TAP);
			case "tag" -> cast(p, Ability.MARKED_KNIFE, CastMode.SNEAK);
			case "fan" -> cast(p, Ability.MARKED_KNIFE, CastMode.CHARGED);
			case "flash" -> cast(p, Ability.FLASH, CastMode.TAP);
			case "switch" -> cast(p, Ability.FLASH, CastMode.SNEAK);
			case "circuit" -> cast(p, Ability.FLASH, CastMode.CHARGED);
			case "divert" -> cast(p, Ability.DIVERT, CastMode.TAP);
			case "recall" -> cast(p, Ability.DIVERT, CastMode.SNEAK);
			case "wire" -> cast(p, Ability.DIVERT, CastMode.CHARGED);
			case "all" -> Ultimates.press(p, p.getServer().getTickCount());
			case "hit" -> {
				p.swing(net.minecraft.world.InteractionHand.MAIN_HAND, true);
				Flash.onAttack(p);
			}
			case "hurt" -> p.hurt(p.serverLevel().damageSources().mobAttack(SHOWN.isEmpty() ? dummy(p, 2, 0) : SHOWN.get(0)), 6);
			case "clear" -> Flash.clearKey(p);
			default -> log("no move " + name);
		}
		return 1;
	}

	// ---------------------------------------------------------------

	private static void run(MinecraftServer server) {
		if (running) return;
		running = true;
		ServerLevel level = server.overworld();
		var spawn = level.getSharedSpawnPos();
		List<ChunkPos> all = new ArrayList<>(), forced = new ArrayList<>();
		for (int x = -2; x <= 3; x++) for (int z = -2; z <= 2; z++) all.add(new ChunkPos((spawn.getX() >> 4) + x, (spawn.getZ() >> 4) + z));
		for (ChunkPos c : all) if (level.setChunkForced(c.x, c.z, true)) forced.add(c);
		whenAwake(server, level, all, forced, 0);
	}

	private static void whenAwake(MinecraftServer server, ServerLevel level, List<ChunkPos> all, List<ChunkPos> forced, int waited) {
		boolean awake = all.stream().allMatch(c -> level.isPositionEntityTicking(c.getMiddleBlockPosition(200)));
		if (!awake && waited < 400) {
			AuraFx.later(server, 1, () -> whenAwake(server, level, all, forced, waited + 1));
			return;
		}
		log("chunks awake " + awake + " after " + waited + " ticks (must be true)");
		start(server, level, forced);
	}

	private static void start(MinecraftServer server, ServerLevel level, List<ChunkPos> forced) {
		ServerPlayer p = FakePlayerFactory.get(level, new GameProfile(ID, "Flash"));
		Flash.devPlayer(p);
		// rain makes everyone Wet, and Thunder on Wet is Conduct: it would add to every number below
		level.setWeatherParameters(12000, 0, false, false);
		level.setRainLevel(0);
		AuraState state = AuraState.get(server);
		boolean before = state.cooldownsDisabled;
		state.cooldownsDisabled = true;
		var spawn = level.getSharedSpawnPos();
		BlockPos floor = new BlockPos(spawn.getX(), 199, spawn.getZ());
		Vec3 home = new Vec3(spawn.getX() + 0.5, 200, spawn.getZ() + 0.5);
		// a floor, and a wall 12 blocks ahead (east)
		List<BlockPos> built = new ArrayList<>();
		for (int x = -4; x <= 14; x++) for (int z = -6; z <= 6; z++) built.add(floor.offset(x, 0, z));
		for (int y = 1; y <= 5; y++) for (int z = -6; z <= 6; z++) built.add(floor.offset(12, y, z));
		built.forEach(b -> level.setBlockAndUpdate(b, Blocks.STONE.defaultBlockState()));
		AuraPlayerData data = kit(p);
		List<Mob> mobs = new ArrayList<>();
		int[] t = {0};
		java.util.function.BiConsumer<Integer, Runnable> then = (wait, step) -> AuraFx.later(server, t[0] += wait, () -> {
			try {
				step.run();
			} catch (Exception e) {
				AuraPoints.LOGGER.error("[flashtest] step failed", e);
			}
		});
		Runnable clean = () -> {
			mobs.forEach(Mob::discard);
			mobs.clear();
			Flash.forget(p);
			p.moveTo(home.x, home.y, home.z, -90, 0);
			p.setHealth(20);
			p.invulnerableTime = 0;
		};
		clean.run();

		log("kit " + Branch.current(data) + " number " + Branch.FLASH.number() + ", keys " + AuraType.THUNDER.keySlots(Branch.FLASH) + ", arrival " + AuraAbilities.hasAbility(data, Ability.ARRIVAL) + ", catch "
				+ AuraAbilities.hasAbility(data, Ability.KNIFE_CATCH) + ", stormborn " + AuraAbilities.hasAbility(data, Ability.STORMBORN) + ", static charge " + AuraAbilities.hasAbility(data, Ability.STATIC_CHARGE)
				+ " (must be FLASH 3, [MARKED_KNIFE, FLASH, DIVERT], true, true, true, false)");
		log("without a knife: flash " + cast(p, Ability.FLASH, CastMode.TAP) + ", circuit " + cast(p, Ability.FLASH, CastMode.CHARGED) + ", divert " + cast(p, Ability.DIVERT, CastMode.TAP) + ", recall "
				+ cast(p, Ability.DIVERT, CastMode.SNEAK) + ", wire " + cast(p, Ability.DIVERT, CastMode.CHARGED) + ", switch " + cast(p, Ability.FLASH, CastMode.SNEAK) + ", summon key " + Flash.clearKey(p)
				+ " (must be false every time)");
		then.accept(2, () -> log("knife " + cast(p, Ability.MARKED_KNIFE, CastMode.TAP) + ": " + Flash.devState(p) + " (must be true: knives 1 (1 flying, 0 in somebody))"));
		then.accept(10, () -> {
			log("in the wall: " + Flash.devState(p) + " at " + at(Flash.devKnives(p).get(0), home) + " (must be 0 flying, x 11.50, y 1.62)");
			boolean on = cast(p, Ability.FLASH, CastMode.TAP);
			log("flash " + on + ": you at " + at(p.position(), home) + ", " + Flash.devState(p) + ", free " + level.noCollision(p) + " (must be true: x about 11, knives 0, true)");
			Mob e = dummy(p, 1, 0);
			mobs.add(e);
			log("arrival, two hits of 10: " + f(Flash.onHit(p, e, 10)) + " " + f(Flash.onHit(p, e, 10)) + " (must be " + f(10 * (1 + AuraConfig.THUNDER_FLASH_ARRIVAL_DAMAGE)) + " 10.00)");
			clean.run();
			Mob far = dummy(p, 8, 0);
			mobs.add(far);
			cast(p, Ability.MARKED_KNIFE, CastMode.TAP);
		});
		then.accept(8, () -> {
			log("in an enemy: lost " + f(lost(mobs.get(0))) + ", " + Flash.devState(p) + " (must be over " + f(AuraConfig.THUNDER_FLASH_KNIFE_DAMAGE - 0.1) + ", 1 in somebody)");
			mobs.get(0).moveTo(home.x + 5, home.y, home.z + 3, 90, 0);
			mobs.get(0).setYBodyRot(90);
			cast(p, Ability.FLASH, CastMode.TAP);
			log("flash behind it: " + at(p.position(), home) + ", yaw " + f(p.getYRot()) + " (must be x over 5.9, z 3, yaw 90)");
			clean.run();
			for (int i = 0; i < 4; i++) {
				p.setYRot(-90 + i * 8);
				cast(p, Ability.MARKED_KNIFE, CastMode.TAP);
			}
		});
		then.accept(12, () -> {
			log("four thrown: " + Flash.devState(p) + ", the oldest at " + at(Flash.devKnives(p).get(0), home) + " (must be knives 3, not at z 0)");
			p.setYRot(-90 + 16);
			Vec3 want = Flash.devKnives(p).get(1);
			cast(p, Ability.FLASH, CastMode.TAP);
			log("flash to the one looked at: " + f(p.position().distanceTo(want)) + " away from it, " + Flash.devState(p) + " (must be under 2.5, knives 2)");
			log("summon key " + Flash.clearKey(p) + ", again " + Flash.clearKey(p) + " (must be true, false)");
		});
		then.accept(AuraConfig.THUNDER_FLASH_CLEAR_TICKS - 5, () -> log("just before: " + Flash.devState(p) + " (must be knives 2)"));
		then.accept(8, () -> {
			log("after the countdown: " + Flash.devState(p) + " (must be knives 0)");
			clean.run();
			cast(p, Ability.MARKED_KNIFE, CastMode.TAP);
		});
		then.accept(10, () -> {
			Flash.devAge(p, AuraConfig.THUNDER_FLASH_KNIFE_IDLE_TICKS - 100);
			log("nearly five minutes: " + Flash.devState(p) + " (must be knives 1)");
		});
		then.accept(3, () -> {
			Flash.devAge(p, 100);
			AuraFx.later(server, 2, () -> log("five minutes: " + Flash.devState(p) + " (must be knives 0)"));
		});
		// Knife Catch, a broken block, somebody who dies with a knife in them
		then.accept(4, () -> {
			clean.run();
			cast(p, Ability.MARKED_KNIFE, CastMode.TAP);
		});
		then.accept(20, () -> {
			p.moveTo(home.x + 10.7, home.y, home.z, -90, 0);
			p.setShiftKeyDown(true);
		});
		then.accept(3, () -> {
			log("sneaking next to it: " + Flash.devState(p) + " (must be knives 1)");
			p.setShiftKeyDown(false);
		});
		then.accept(3, () -> {
			log("caught: " + Flash.devState(p) + " (must be knives 0)");
			clean.run();
			cast(p, Ability.MARKED_KNIFE, CastMode.TAP);
		});
		then.accept(10, () -> level.setBlockAndUpdate(floor.offset(12, 2, 0), Blocks.AIR.defaultBlockState()));
		then.accept(35, () -> {
			log("its block broken: " + Flash.devState(p) + " at " + at(Flash.devKnives(p).get(0), home) + " (must be 0 flying, y 0.00)");
			level.setBlockAndUpdate(floor.offset(12, 2, 0), Blocks.STONE.defaultBlockState());
			clean.run();
			mobs.add(dummy(p, 6, 0));
			cast(p, Ability.MARKED_KNIFE, CastMode.TAP);
		});
		then.accept(8, () -> mobs.get(0).kill());
		then.accept(30, () -> {
			log("who carried it died: " + Flash.devState(p) + " (must be knives 1 (0 flying, 0 in somebody))");
			clean.run();
			// Tag prefers a friend, Switch
			mobs.add(dummy(p, 8, 0));
			Mob wolf = dummy(p, EntityType.WOLF, 8, 1.2);
			((net.minecraft.world.entity.animal.Wolf) wolf).setOwnerUUID(p.getUUID());
			mobs.add(wolf);
			log("tag " + cast(p, Ability.MARKED_KNIFE, CastMode.SNEAK) + ": " + Flash.devState(p) + " (must be true: tag wolf, though the husk is closer to the crosshair)");
			wolf.discard();
			cast(p, Ability.MARKED_KNIFE, CastMode.SNEAK);
			log("without the wolf: " + Flash.devState(p) + " (must be tag husk)");
			log("switch " + cast(p, Ability.FLASH, CastMode.SNEAK) + ": you " + at(p.position(), home) + ", the husk " + at(mobs.get(0).position(), home) + " (must be true: (8.00 0.00 0.00), (0.00 0.00 0.00))");
			clean.run();
			Mob boss = dummy(p, EntityType.WITHER, 6, 0);
			mobs.add(boss);
			log("tag a boss " + cast(p, Ability.MARKED_KNIFE, CastMode.SNEAK) + " (must be false)");
			clean.run();
		});
		// Fan, Circuit, the chain between them
		double[] plain = {0};
		then.accept(70, () -> {
			mobs.add(dummy(p, 11, 1));
			cast(p, Ability.MARKED_KNIFE, CastMode.TAP);
		});
		then.accept(12, () -> cast(p, Ability.FLASH, CastMode.CHARGED));
		then.accept(12, () -> {
			plain[0] = lost(mobs.get(0));
			log("circuit through one knife: you " + at(p.position(), home) + ", lost " + f(plain[0]) + ", " + Flash.devState(p) + " (must be x about 11, over " + f(AuraConfig.THUNDER_FLASH_CIRCUIT_DAMAGE - 0.1) + ", knives 0)");
			clean.run();
		});
		then.accept(100, () -> {
			log("fan " + cast(p, Ability.MARKED_KNIFE, CastMode.CHARGED) + ": " + Flash.devState(p) + " (must be true: knives 3)");
		});
		then.accept(12, () -> {
			List<Vec3> k = Flash.devKnives(p);
			log("spread: " + at(k.get(0), home) + at(k.get(1), home) + at(k.get(2), home) + " (must be z about -3, 0, 3)");
			mobs.add(dummy(p, 11, 1));
			cast(p, Ability.FLASH, CastMode.CHARGED);
		});
		then.accept(18, () -> {
			log("Full Circle: lost " + f(lost(mobs.get(0))) + ", " + Flash.devState(p) + " (must be a multiple of " + f(plain[0] * 1.35) + " (one circuit alone " + f(plain[0]) + "), knives 0)");
			clean.run();
			cast(p, Ability.MARKED_KNIFE, CastMode.TAP);
		});
		// Divert, Recall, Live Wire
		then.accept(10, () -> {
			mobs.add(dummy(p, 10.5, 0.5));
			mobs.add(dummy(p, 2, 0));
			log("divert " + cast(p, Ability.DIVERT, CastMode.TAP) + ": " + Flash.devState(p) + " (must be true: divert true)");
			var hit = level.damageSources().mobAttack(mobs.get(1));
			log("a hit of 6 is turned away " + Flash.diverts(p, hit, 6) + ", the next one " + Flash.diverts(p, hit, 6) + " (must be true, false)");
			cast(p, Ability.DIVERT, CastMode.TAP);
			log("a fall is not " + Flash.diverts(p, level.damageSources().fall(), 6) + " (must be false)");
		});
		then.accept(3, () -> {
			log("it came out at the knife: " + f(lost(mobs.get(0))) + ", the attacker " + f(lost(mobs.get(1))) + " (must be about 6 times the PvE factor, 0.00)");
			mobs.get(0).setHealth(200);
			mobs.get(1).setHealth(200);
			log("recall " + cast(p, Ability.DIVERT, CastMode.SNEAK));
		});
		then.accept(12, () -> {
			log("recall: at the knife " + f(lost(mobs.get(0))) + ", in the way " + f(lost(mobs.get(1))) + ", " + Flash.devState(p) + " (must be both about " + f(AuraConfig.THUNDER_FLASH_RECALL_DAMAGE) + ", knives 0)");
			clean.run();
			log("wire with one knife " + cast(p, Ability.MARKED_KNIFE, CastMode.TAP) + " " + cast(p, Ability.DIVERT, CastMode.CHARGED) + " (must be true false)");
			clean.run();
			cast(p, Ability.MARKED_KNIFE, CastMode.CHARGED);
		});
		then.accept(12, () -> {
			mobs.add(dummy(p, 11.1, 1.5));
			mobs.add(dummy(p, 6, 0));
			// both in the line's height
			log("live wire " + cast(p, Ability.DIVERT, CastMode.CHARGED) + ": " + Flash.devState(p) + " (must be true: wire true)");
		});
		then.accept(AuraConfig.THUNDER_FLASH_WIRE_TICKS + 4, () -> {
			log("in the wire " + f(lost(mobs.get(0))) + ", outside " + f(lost(mobs.get(1))) + ", " + Flash.devState(p) + " (must be about " + f(AuraConfig.THUNDER_FLASH_WIRE_DAMAGE * AuraConfig.THUNDER_FLASH_WIRE_TICKS / AuraConfig.THUNDER_FLASH_WIRE_EVERY_TICKS)
					+ ", 0.00, wire false)");
			clean.run();
			log("ultimate without a knife: ");
			Ultimates.press(p, server.getTickCount());
			log(Flash.devState(p) + " (must be everywhere false)");
			cast(p, Ability.MARKED_KNIFE, CastMode.CHARGED);
		});
		then.accept(12, () -> {
			mobs.add(dummy(p, 10.3, 0));
			mobs.add(dummy(p, 4, 0));
			Ultimates.press(p, server.getTickCount());
			Flash.onAttack(p);
			Flash.onAttack(p);
			log("ultimate: " + Flash.devState(p) + ", next to an image lost " + f(lost(mobs.get(0))) + ", away from them " + f(lost(mobs.get(1))) + " (must be everywhere true, once about " + f(AuraConfig.THUNDER_FLASH_ULT_DAMAGE) + ", 0.00)");
			cast(p, Ability.FLASH, CastMode.TAP);
			log("flash in it: " + Flash.devState(p) + ", you " + at(p.position(), home) + " (must be knives 3, x about 11)");
			p.moveTo(home.x, home.y, home.z, -90, 0);
			mobs.get(1).setHealth(200);
			p.setYRot(90);
			cast(p, Ability.MARKED_KNIFE, CastMode.TAP);
		});
		then.accept(10, () -> {
			log("the images threw along: " + f(lost(mobs.get(0)) + lost(mobs.get(1))) + " (must be over 8)");
			log("still " + Flash.devState(p) + " (must be everywhere true)");
		});
		then.accept(AuraConfig.THUNDER_FLASH_ULT_TICKS, () -> {
			log("over: " + Flash.devState(p) + " (must be everywhere false)");
			data.branches.put(AuraType.THUNDER, Branch.SURGE);
		});
		then.accept(2, () -> {
			log("another branch: " + Flash.devState(p) + " (must be knives 0)");
			// a new row of steps: AuraFx.later takes 1200 ticks at most
			log("main part done at tick " + t[0] + " (must be under 1200)");
			t[0] = 0;
			data.branches.put(AuraType.THUNDER, Branch.FLASH);
			// Fan at your own feet, all three picked up: with the limit only the first one shortens the cooldowns
			int every = AuraConfig.THUNDER_FLASH_CATCH_EVERY_TICKS;
			for (int limit : new int[]{0, 100}) {
				then.accept(2, () -> {
					clean.run();
					AuraConfig.THUNDER_FLASH_CATCH_EVERY_TICKS = limit;
					state.cooldownsDisabled = false;
					AuraAbilities.setCooldown(p, Ability.MARKED_KNIFE, 0, server.getTickCount());
					p.setXRot(90);
					cast(p, Ability.MARKED_KNIFE, CastMode.CHARGED);
					AuraAbilities.setCooldown(p, Ability.DIVERT, 216, server.getTickCount());
				});
				then.accept(24, () -> {
					log("fan at the feet, limit " + limit + ": " + Flash.devState(p) + ", Divert " + AuraAbilities.cooldownTicksLeft(p, Ability.DIVERT, server.getTickCount())
							+ " ticks left (must be knives 0, " + (216 - 24 - (limit == 0 ? 3 : 1) * AuraConfig.THUNDER_FLASH_CATCH_TICKS) + ")");
					AuraConfig.THUNDER_FLASH_CATCH_EVERY_TICKS = every;
					state.cooldownsDisabled = true;
				});
			}
			then.accept(2, () -> {
				clean.run();
				built.forEach(b -> level.setBlockAndUpdate(b, Blocks.AIR.defaultBlockState()));
				state.cooldownsDisabled = before;
				Flash.devPlayer(null);
				state.setDirty();
				forced.forEach(c -> level.setChunkForced(c.x, c.z, false));
				running = false;
				log("done");
			});
		});
	}
}
