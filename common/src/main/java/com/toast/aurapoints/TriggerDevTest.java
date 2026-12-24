package com.toast.aurapoints;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.toast.aurapoints.ability.Allies;
import com.toast.aurapoints.ability.AuraAbilities;
import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.ability.AuraFx;
import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.ability.Branch;
import com.toast.aurapoints.ability.CastMode;
import com.toast.aurapoints.ability.CombatTag;
import com.toast.aurapoints.ability.Stun;
import com.toast.aurapoints.ability.Trigger;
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
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * DEV ONLY (aurapoints.devtest): /auradev trigger - Fire's Trigger branch on a fake player: every cast, the passives, both chains, the
 * Ultimate and everything that has to clean up after itself; logs [triggertest] lines with "(must be X)", about 60 s. /auradev triggerset =
 * the branch for whoever runs it, /auradev triggermove NAME = one move of it with something to blow up.
 */
final class TriggerDevTest {

	private TriggerDevTest() {
	}

	private static final UUID ID = UUID.fromString("5d1e3c1a-0000-4000-8000-0000000b0b0b"), OTHER = UUID.fromString("5d1e3c1a-0000-4000-8000-0000000b0b0c");
	private static boolean running;

	static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("auradev").requires(s -> s.hasPermission(4))
				.then(Commands.literal("trigger").executes(ctx -> {
					run(ctx.getSource().getServer());
					return 1;
				}))
				.then(Commands.literal("triggerset").executes(ctx -> {
					ServerPlayer p = ctx.getSource().getPlayerOrException();
					AuraPlayerData d = kit(p);
					AuraState.get(p.getServer()).cooldownsDisabled = true;
					com.toast.aurapoints.network.NetworkHandler.syncAura(p, d);
					com.toast.aurapoints.network.NetworkHandler.syncOwned(p, d);
					return 1;
				}))
				.then(Commands.literal("triggermove").then(Commands.argument("move", StringArgumentType.word()).executes(ctx ->
						show(ctx.getSource().getPlayerOrException(), StringArgumentType.getString(ctx, "move"))))));
	}

	private static AuraPlayerData kit(ServerPlayer p) {
		AuraPlayerData d = AuraState.get(p.getServer()).getOrCreate(p.getUUID());
		d.aura = AuraType.FIRE;
		d.mastery.put(AuraType.FIRE, Math.max(AuraConfig.BRANCH_MASTERY_REQUIRED, 5));
		d.branches.put(AuraType.FIRE, Branch.TRIGGER);
		d.branchUsed.add(AuraType.FIRE);
		d.awakened.add(AuraType.FIRE);
		d.owned.addAll(Branch.TRIGGER.abilities());
		return d;
	}

	private static void log(String s) {
		AuraPoints.LOGGER.info("[triggertest] {}", s);
	}

	private static String f(double d) {
		return String.format(Locale.ROOT, "%.2f", d);
	}

	private static String at(Vec3 v, Vec3 home) {
		if (v == null) return "(nowhere)";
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
		// without the factors every ability has against monsters
		return (e.getMaxHealth() - e.getHealth()) / AuraAbilities.scaled(e, 1);
	}

	private static boolean cast(ServerPlayer p, Ability a, CastMode mode) {
		return AuraAbilities.tryActivate(p, a, p.getServer().getTickCount(), mode);
	}

	private static void look(ServerPlayer p, float yaw, float pitch) {
		p.setYRot(yaw);
		p.setXRot(pitch);
		p.setYHeadRot(yaw);
	}

	private static ServerPlayer other(ServerPlayer p) {
		return FakePlayerFactory.get(p.serverLevel(), new GameProfile(OTHER, "SomebodyElse"));
	}

	/** Primes them and takes their face. */
	private static void take(ServerPlayer p, LivingEntity from) {
		p.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, from.position().add(0, from.getBbHeight() * 0.6, 0));
		cast(p, Ability.PRIME, CastMode.TAP);
		cast(p, Ability.CLICK, CastMode.SNEAK);
		if (from instanceof Mob) from.discard();
	}

	private static final List<LivingEntity> SHOWN = new ArrayList<>();

	private static int show(ServerPlayer p, String name) {
		switch (name) {
			case "mobs" -> {
				SHOWN.forEach(LivingEntity::discard);
				SHOWN.clear();
				SHOWN.add(dummy(p, 2.6, 0));
				SHOWN.add(dummy(p, 7, 3));
				SHOWN.add(dummy(p, 8, -3));
			}
			case "cow" -> {
				SHOWN.forEach(LivingEntity::discard);
				SHOWN.clear();
				SHOWN.add(dummy(p, EntityType.COW, 2.6, 0));
			}
			case "nomobs" -> {
				SHOWN.forEach(LivingEntity::discard);
				SHOWN.clear();
			}
			case "prime" -> cast(p, Ability.PRIME, CastMode.TAP);
			case "coin" -> cast(p, Ability.PRIME, CastMode.SNEAK);
			case "hold" -> cast(p, Ability.PRIME, CastMode.CHARGED);
			case "release" -> Trigger.devRelease(p);
			case "click" -> cast(p, Ability.CLICK, CastMode.TAP);
			case "face" -> cast(p, Ability.CLICK, CastMode.SNEAK);
			case "seeker" -> cast(p, Ability.SEEKER, CastMode.TAP);
			case "warm" -> cast(p, Ability.SEEKER, CastMode.SNEAK);
			// the print on a wall
			case "wall", "nowall" -> {
				for (int x = -1; x <= 1; x++) for (int y = 0; y <= 2; y++) p.serverLevel().setBlockAndUpdate(p.blockPosition().offset(x, y, 3), (name.equals("wall") ? Blocks.SMOOTH_STONE : Blocks.AIR).defaultBlockState());
				if (name.equals("wall")) cast(p, Ability.SEEKER, CastMode.SNEAK);
			}
			case "catch" -> cast(p, Ability.SEEKER, CastMode.CHARGED);
			case "time" -> Ultimates.press(p, p.getServer().getTickCount());
			case "hit" -> {
				p.swing(InteractionHand.MAIN_HAND, true);
				Trigger.onAttack(p);
			}
			case "hurt" -> p.hurt(p.serverLevel().damageSources().mobAttack(SHOWN.isEmpty() ? dummy(p, 2, 0) : (Mob) SHOWN.get(0)), 6);
			case "clear" -> Trigger.forget(p);
			// a second player for one client: what others see of a New Face
			case "other" -> {
				ServerPlayer o = other(p);
				kit(o);
				Trigger.devPlayer(o);
				p.connection.send(net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket.createPlayerInitializing(List.of(o)));
				o.moveTo(p.getX(), p.getY(), p.getZ() + 3, 180, 0);
				p.serverLevel().addFreshEntity(o);
			}
			case "otherface" -> {
				other(p).moveTo(p.getX(), p.getY(), p.getZ() + 3, 180, 0);
				take(other(p), p);
			}
			case "othercow" -> take(other(p), dummy(other(p), EntityType.COW, 2.5, 1.5));
			case "otherhit" -> {
				other(p).swing(InteractionHand.MAIN_HAND, true);
				Trigger.onAttack(other(p));
			}
			case "takeface" -> {
				Trigger.forget(p);
				other(p).moveTo(p.getX(), p.getY(), p.getZ() + 3, 180, 0);
				take(p, other(p));
			}
			case "othergone" -> {
				Trigger.forget(other(p));
				other(p).discard();
				Trigger.devPlayer(null);
			}
			default -> log("no move " + name);
		}
		log("show " + name + ": " + Trigger.devState(p) + (name.startsWith("other") && !name.equals("othergone") ? "; the other one: " + Trigger.devState(other(p)) : ""));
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
		new Test(server, level, forced).start();
	}

	/** One run: rows of steps, each after the one before (AuraFx.later takes 1200 ticks at most, so there are several rows). */
	private static final class Test {
		final MinecraftServer server;
		final ServerLevel level;
		final List<ChunkPos> forced;
		final ServerPlayer p, friend;
		final AuraState state;
		final AuraPlayerData data;
		final boolean before;
		final BlockPos floor;
		final Vec3 home;
		final List<BlockPos> built = new ArrayList<>();
		final List<LivingEntity> mobs = new ArrayList<>();
		int t;

		Test(MinecraftServer server, ServerLevel level, List<ChunkPos> forced) {
			this.server = server;
			this.level = level;
			this.forced = forced;
			p = FakePlayerFactory.get(level, new GameProfile(ID, "Trigger"));
			friend = FakePlayerFactory.get(level, new GameProfile(OTHER, "SomebodyElse"));
			state = AuraState.get(server);
			before = state.cooldownsDisabled;
			var spawn = level.getSharedSpawnPos();
			floor = new BlockPos(spawn.getX(), 199, spawn.getZ());
			home = new Vec3(spawn.getX() + 0.5, 200, spawn.getZ() + 0.5);
			data = kit(p);
		}

		void then(int wait, Runnable step) {
			AuraFx.later(server, t += wait, () -> {
				try {
					step.run();
				} catch (Exception e) {
					AuraPoints.LOGGER.error("[triggertest] step failed", e);
				}
			});
		}

		void clean() {
			mobs.forEach(LivingEntity::discard);
			mobs.clear();
			level.getEntitiesOfClass(ItemEntity.class, new net.minecraft.world.phys.AABB(home, home).inflate(16)).forEach(ItemEntity::discard);
			Trigger.forget(p);
			p.moveTo(home.x, home.y, home.z, -90, 0);
			p.setHealth(20);
			p.clearFire();
			p.invulnerableTime = 0;
			// in a fight: Quiet Life would add to every number
			CombatTag.devMark(p);
		}

		Mob mob(double ahead, double right) {
			Mob e = dummy(p, ahead, right);
			mobs.add(e);
			return e;
		}

		String state() {
			return Trigger.devState(p);
		}

		String lostAll() {
			StringBuilder s = new StringBuilder();
			for (LivingEntity e : mobs) s.append(s.isEmpty() ? "" : " ").append(f(lost(e)));
			return s.toString();
		}

		void start() {
			Trigger.devPlayer(p);
			level.setWeatherParameters(12000, 0, false, false);
			level.setRainLevel(0);
			state.cooldownsDisabled = true;
			for (int x = -4; x <= 14; x++) for (int z = -6; z <= 6; z++) built.add(floor.offset(x, 0, z));
			for (int y = 1; y <= 5; y++) for (int z = -6; z <= 6; z++) built.add(floor.offset(12, y, z));
			built.forEach(b -> level.setBlockAndUpdate(b, Blocks.STONE.defaultBlockState()));
			clean();
			log("kit " + Branch.current(data) + ", keys " + AuraType.FIRE.keySlots(Branch.TRIGGER) + ", quiet life " + AuraAbilities.hasAbility(data, Ability.QUIET_LIFE) + ", steady hands "
					+ AuraAbilities.hasAbility(data, Ability.STEADY_HANDS) + ", fireborn " + AuraAbilities.hasAbility(data, Ability.FIREBORN) + ", berserker " + AuraAbilities.hasAbility(data, Ability.BERSERKER)
					+ ", executioner " + AuraAbilities.hasAbility(data, Ability.EXECUTIONER) + " (must be TRIGGER, [PRIME, CLICK, SEEKER], true, true, true, false, false)");
			log("nothing primed: click " + cast(p, Ability.CLICK, CastMode.TAP) + ", new face " + cast(p, Ability.CLICK, CastMode.SNEAK) + ", prime at thin air " + cast(p, Ability.PRIME, CastMode.TAP)
					+ " (must be false false false)");
			keyOne();
		}

		void keyOne() {
			t = 0;
			then(2, () -> {
				mob(2, 0);
				mob(3.6, 1.2);
				Wolf wolf = (Wolf) dummy(p, EntityType.WOLF, 3, -1);
				wolf.setOwnerUUID(p.getUUID());
				mobs.add(wolf);
				log("prime " + cast(p, Ability.PRIME, CastMode.TAP) + ": " + state() + " (must be true: bomb BODY)");
				log("click " + cast(p, Ability.CLICK, CastMode.TAP) + ": " + state() + " (must be true: bomb none)");
			});
			then(2, () -> {
				log("click on somebody: lost " + lostAll() + " (must be " + f(AuraConfig.FIRE_TRIGGER_CLICK_DAMAGE) + ", less but over " + f(AuraConfig.FIRE_TRIGGER_CLICK_DAMAGE * AuraConfig.FIRE_TRIGGER_EDGE)
						+ ", the friend 0.00); you " + f(p.getHealth()) + " (must be 20.00)");
				clean();
				mob(2, 0);
				CombatTag.forget(p.getUUID());
				cast(p, Ability.PRIME, CastMode.TAP);
				// the fake player is on no player list: nobody ticks its passives
				Trigger.tickPassives(p, data);
				mob(4, 3);
				Wolf theirs = (Wolf) dummy(p, EntityType.WOLF, 2.4, 0.8);
				theirs.setOwnerUUID(p.getUUID());
				mobs.add(theirs);
			});
			then(2, () -> {
				log("quiet life: visibility " + f(visible()) + " (must be " + f(AuraConfig.FIRE_TRIGGER_QUIET_VISIBILITY) + ")");
				cast(p, Ability.CLICK, CastMode.TAP);
			});
			then(2, () -> {
				log("quiet click: lost " + f(lost(mobs.get(0))) + " (must be " + f(AuraConfig.FIRE_TRIGGER_CLICK_DAMAGE * (1 + AuraConfig.FIRE_TRIGGER_QUIET_BONUS)) + "); in the fight now: visibility " + f(visibleNow()) + " (must be 1.00)");
				clean();
				// a block, and a wall in between
				look(p, -90, 50);
				log("prime a block " + cast(p, Ability.PRIME, CastMode.TAP) + ": " + state() + " at " + at(Trigger.devWhere(p), home) + " (must be true: bomb BLOCK, x about 1.4, y about 0)");
				mob(1.6, 0);
				mob(1.6, 2.5);
				for (int y = 1; y <= 3; y++) level.setBlockAndUpdate(floor.offset(1, y, 1), Blocks.STONE.defaultBlockState());
				for (int y = 1; y <= 3; y++) level.setBlockAndUpdate(floor.offset(2, y, 1), Blocks.STONE.defaultBlockState());
				cast(p, Ability.CLICK, CastMode.TAP);
			});
			then(2, () -> {
				log("click on a block: on it " + f(lost(mobs.get(0))) + ", behind a wall " + f(lost(mobs.get(1))) + ", the block is " + level.getBlockState(floor.offset(1, 0, 0)).getBlock() + ", the wall "
						+ level.getBlockState(floor.offset(1, 1, 1)).getBlock() + " (must be " + f(AuraConfig.FIRE_TRIGGER_CLICK_DAMAGE) + ", 0.00, stone stays)");
				for (int x = 1; x <= 2; x++) for (int y = 1; y <= 3; y++) level.setBlockAndUpdate(floor.offset(x, y, 1), Blocks.AIR.defaultBlockState());
				clean();
				// a dropped item: not destroyed; picked up it goes along, a friend's pocket ends it
				ItemEntity item = item();
				look(p, -90, 45);
				p.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, item.position().add(0, 0.1, 0));
				log("prime an item " + cast(p, Ability.PRIME, CastMode.TAP) + ": " + state() + " (must be true: bomb ITEM)");
				cast(p, Ability.CLICK, CastMode.TAP);
				log("the item is still there " + item.isAlive() + " (must be true)");
				p.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, item.position().add(0, 0.1, 0));
				cast(p, Ability.PRIME, CastMode.TAP);
				Mob taker = mob(2, 0.8);
				taker.setCanPickUpLoot(true);
				item.discard();
			});
			then(3, () -> {
				log("an enemy took it: " + state() + " (must be bomb BODY)");
				clean();
				ItemEntity item = item();
				p.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, item.position().add(0, 0.1, 0));
				cast(p, Ability.PRIME, CastMode.TAP);
				item.discard();
			});
			then(3, () -> {
				log("nobody hostile took it: " + state() + " (must be bomb none)");
				clean();
				log("loose change " + cast(p, Ability.PRIME, CastMode.SNEAK) + ": " + state() + " (must be true: bomb COIN flying)");
			});
			then(40, () -> {
				Vec3 lies = Trigger.devWhere(p);
				log("it lies: " + state() + " at " + at(lies, home) + " (must be COIN, not flying, y 0.03, x between 6 and 12)");
				Mob e = mob(2, 0);
				e.moveTo(lies.x, home.y, lies.z);
				cast(p, Ability.CLICK, CastMode.TAP);
			});
			then(2, () -> {
				log("coin on the ground: lost " + lostAll() + " (must be " + f(AuraConfig.FIRE_TRIGGER_COIN_DAMAGE) + ")");
				clean();
				mob(5, 0);
				cast(p, Ability.PRIME, CastMode.SNEAK);
			});
			then(5, () -> {
				log("Exact Change: the coin at " + at(Trigger.devWhere(p), home) + " " + state() + " (must be flying)");
				mobs.get(0).moveTo(Trigger.devWhere(p).x, home.y, home.z);
				cast(p, Ability.CLICK, CastMode.TAP);
			});
			then(2, () -> {
				double got = lost(mobs.get(0));
				log("Exact Change: lost " + f(got) + " (must be over " + f(AuraConfig.FIRE_TRIGGER_COIN_DAMAGE) + " and up to " + f(AuraConfig.FIRE_TRIGGER_COIN_DAMAGE * 1.35) + ")");
				clean();
				// Don't Touch on the floor
				look(p, -90, 40);
				log("don't touch " + cast(p, Ability.PRIME, CastMode.CHARGED) + ": " + state() + " (must be true: bomb BLOCK armed)");
				Vec3 spot = Trigger.devWhere(p);
				Wolf wolf = (Wolf) dummy(p, EntityType.WOLF, 3, 0);
				wolf.setOwnerUUID(p.getUUID());
				wolf.moveTo(spot.x, home.y, spot.z);
				mobs.add(wolf);
			});
			then(AuraConfig.FIRE_TRIGGER_TOUCH_ARM_TICKS + 5, () -> {
				log("a friend stands on it: " + state() + " (must be bomb BLOCK armed)");
				Trigger.onBlockTouched(p, BlockPos.containing(Trigger.devWhere(p).add(0, -0.2, 0)));
				log("you touch it yourself: " + state() + " (must be bomb BLOCK armed)");
				Vec3 spot = Trigger.devWhere(p);
				Mob e = mob(3, 0);
				e.moveTo(spot.x, home.y, spot.z);
			});
			then(3, () -> {
				log("an enemy steps on it: " + state() + ", lost " + lostAll() + " (must be bomb none, 0.00 " + f(AuraConfig.FIRE_TRIGGER_TOUCH_DAMAGE) + ")");
				clean();
				mob(2, 0);
				cast(p, Ability.PRIME, CastMode.CHARGED);
			});
			then(AuraConfig.FIRE_TRIGGER_TOUCH_ARM_TICKS + 3, () -> {
				log("armed on somebody, alone: " + state() + " (must be bomb BODY armed)");
				mob(2, 0.7);
			});
			then(3, () -> {
				log("another one touches them: " + state() + ", lost " + lostAll() + " (must be bomb none, " + f(AuraConfig.FIRE_TRIGGER_TOUCH_DAMAGE) + " and a little less)");
				clean();
				look(p, -90, 40);
				cast(p, Ability.PRIME, CastMode.CHARGED);
				mobs.add(friend);
				friend.moveTo(home.x + 2, home.y, home.z);
				
			});
			then(AuraConfig.FIRE_TRIGGER_TOUCH_ARM_TICKS + 1, () -> {
				Allies.TEST_PARTY.add(p.getUUID());
				Allies.TEST_PARTY.add(OTHER);
				BlockPos b = BlockPos.containing(Trigger.devWhere(p).add(0, -0.2, 0));
				Trigger.onBlockTouched(friend, b);
				String party = state();
				Allies.TEST_PARTY.remove(p.getUUID());
				Allies.TEST_PARTY.remove(OTHER);
				Trigger.onBlockTouched(friend, b);
				log("  a party member hits it: " + party + "; no party: " + state() + " (must be BLOCK armed; none)");
				mobs.clear();
				clean();
				// the Air Bomb: thin air
				mob(8, 0);
				log("air bomb " + cast(p, Ability.PRIME, CastMode.CHARGED) + ": " + state() + " (must be true: bubble true)");
			});
			then(12, () -> {
				log("it flies: " + at(Trigger.devWhere(p), home) + " (must be x about 7, y 1.62)");
				Trigger.devRelease(p);
				log("let go: " + state() + " (must be bubble false)");
			});
			then(2, () -> {
				log("lost " + lostAll() + " (must be over " + f(AuraConfig.FIRE_TRIGGER_AIR_DAMAGE * AuraConfig.FIRE_TRIGGER_EDGE) + ", at most " + f(AuraConfig.FIRE_TRIGGER_AIR_DAMAGE) + ")");
				clean();
				cast(p, Ability.PRIME, CastMode.CHARGED);
			});
			then(6, () -> {
				p.setYRot(-90 + 60);
			});
			then(6, () -> {
				log("steered: " + at(Trigger.devWhere(p), home) + " (must be z over 2)");
				look(p, -90, 0);
				Stun.stun(p, 5);
			});
			then(2, () -> {
				log("stunned: " + state() + " (must be bubble false)");
				Stun.onLogout(p);
				clean();
				cast(p, Ability.PRIME, CastMode.CHARGED);
			});
			then(AuraConfig.FIRE_TRIGGER_AIR_TICKS + 2, () -> {
				log("held too long: " + state() + " (must be bubble false)");
				clean();
				keyTwo();
			});
		}

		double visible() {
			return Trigger.visibility(p);
		}

		double visibleNow() {
			Trigger.tickPassives(p, data);
			return visible();
		}

		ItemEntity item() {
			ItemEntity item = new ItemEntity(level, home.x + 2, home.y, home.z, new ItemStack(Items.DIAMOND, 3), 0, 0, 0);
			item.setPickUpDelay(2000);
			level.addFreshEntity(item);
			return item;
		}

		/** Primes whoever is in front and takes their face. */
		void face(LivingEntity e) {
			p.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, e.position().add(0, e.getBbHeight() * 0.6, 0));
			cast(p, Ability.PRIME, CastMode.TAP);
			cast(p, Ability.CLICK, CastMode.SNEAK);
		}

		void keyTwo() {
			t = 0;
			then(5, () -> {
				Mob e = mob(2, 0);
				Mob hunter = mob(5, 2);
				hunter.setTarget(p);
				log("before: hunted " + (hunter.getTarget() == p) + " (must be true)");
				face(e);
				Mob boss = dummy(p, EntityType.WITHER, 9, 4);
				mobs.add(boss);
				log("new face: " + state() + ", the hunter lost you " + (hunter.getTarget() == null) + ", fooled " + Trigger.fools(hunter, p) + ", a boss " + Trigger.fools(boss, p) + " (must be mob Husk, true, true, false)");
				hunter.setTarget(p);
				log("it cannot find you again: " + (hunter.getTarget() == null) + " (must be true)");
			});
			then(2, () -> {
				log("new face: lost " + f(lost(mobs.get(0))) + " (must be " + f(AuraConfig.FIRE_TRIGGER_FACE_DAMAGE) + "), still " + state() + " (must be face mob Husk)");
				Trigger.onAttack(p);
				log("you attack: " + state() + ", two hits of 10: " + f(Trigger.onHit(p, mobs.get(0), 10)) + " " + f(Trigger.onHit(p, mobs.get(0), 10)) + " (must be face none, " + f(10 * (1 + AuraConfig.FIRE_TRIGGER_FACE_HIT_BONUS)) + " 10.00)");
				clean();
				face(mob(2, 0));
			});
			then(3, () -> {
				look(p, -90, 50);
				cast(p, Ability.PRIME, CastMode.TAP);
				log("you cast: " + state() + " (must be face none)");
				clean();
				face(mob(2, 0));
				Trigger.onDamaged(p, level.damageSources().mobAttack(mobs.get(0)), 1);
				log("you are hit: " + state() + " (must be face none); and no harder hit after that: " + f(Trigger.onHit(p, mobs.get(0), 10)) + " (must be 10.00)");
				clean();
				Mob wither = dummy(p, EntityType.WITHER, 2.5, 0);
				mobs.add(wither);
				face(wither);
				log("a boss: " + state() + " (must be bomb none, face none)");
				clean();
				look(p, -90, 50);
				cast(p, Ability.PRIME, CastMode.TAP);
				cast(p, Ability.CLICK, CastMode.SNEAK);
				log("a block has no face: " + state() + " (must be bomb none, face none)");
				clean();
				friend.moveTo(home.x + 2, home.y, home.z, 90, 0);
				level.addFreshEntity(friend);
				face(friend);
				log("another player: " + state() + " (must be face player SomebodyElse), mobs fooled " + Trigger.fools(dummyMob(), p) + " (must be false), your own name " + p.getGameProfile().getName() + " / "
						+ p.getDisplayName().getString() + " (must both be Trigger)");
				friend.discard();
				clean();
				face(mob(2, 0));
			});
			then(AuraConfig.FIRE_TRIGGER_FACE_TICKS - 5, () -> log("just before the end: " + state() + " (must be face mob)"));
			then(8, () -> {
				log("the time is up: " + state() + " (must be face none)");
				clean();
				keyThree();
			});
		}

		Mob dummyMob() {
			Mob e = mob(6, 3);
			return e;
		}

		void keyThree() {
			t = 0;
			double[] first = {0};
			then(5, () -> {
				mob(4, 1);
				Mob hot = mob(7, -2);
				hot.setRemainingFireTicks(400);
				log("seeker " + cast(p, Ability.SEEKER, CastMode.TAP) + ": " + state() + " (must be true: seeker " + AuraConfig.FIRE_TRIGGER_SEEKER_BLASTS + " left)");
			});
			then(75, () -> {
				log("the burning one first: " + state() + ", at " + at(Trigger.devWhere(p), home) + ", lost: cold " + f(lost(mobs.get(0))) + ", burning " + f(lost(mobs.get(1))) + " (must be cold 0.00, burning over "
						+ f(AuraConfig.FIRE_TRIGGER_SEEKER_DAMAGE) + " with the fire)");
				mobs.get(1).discard();
				first[0] = lost(mobs.get(0));
			});
			for (int i = 0; i < 6; i++) then(20, () -> log("  " + at(Trigger.devWhere(p), home) + " " + state() + ", lost " + f(lost(mobs.get(0)))));
			then(20, () -> {
				log("then the other: lost " + f(lost(mobs.get(0)) - first[0]) + " (must be once or twice at most " + f(AuraConfig.FIRE_TRIGGER_SEEKER_DAMAGE) + ": a bite that has begun is not taken back), " + state() + " (must be seeker none)");
				clean();
				// Warm Spot: past somebody burning
				Mob hot = mob(4, 3);
				hot.setRemainingFireTicks(400);
				mob(6, -2);
				p.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, new Vec3(home.x + 6, home.y, home.z - 2));
				log("warm spot " + cast(p, Ability.SEEKER, CastMode.SNEAK) + ": " + state() + " (must be true: warm true)");
			});
			then(3, () -> {
				p.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, new Vec3(home.x + 6, home.y, home.z - 2));
				look(p, -90, 0);
				cast(p, Ability.SEEKER, CastMode.TAP);
			});
			then(48, () -> {
				double cold = lost(mobs.get(1)), hot = lost(mobs.get(0));
				log("Look Over Here: in the spot " + f(cold) + ", burning outside " + f(hot) + " at " + at(Trigger.devWhere(p), home) + " (must be a multiple of " + f(AuraConfig.FIRE_TRIGGER_SEEKER_DAMAGE * 1.35)
						+ " or a little less, only fire damage)");
			});
			then(AuraConfig.FIRE_TRIGGER_WARM_TICKS, () -> {
				log("cold again: " + state() + " (must be warm false)");
				clean();
				p.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, new Vec3(floor.getX() + 12, home.y + 3, home.z));
				log("on a wall " + cast(p, Ability.SEEKER, CastMode.SNEAK) + " (must be true)");
				look(p, -90, -80);
				log("at the sky " + cast(p, Ability.SEEKER, CastMode.SNEAK) + " (must be false)");
				clean();
				// Catch
				Mob e = mob(5, 0);
				var hit = level.damageSources().mobAttack(e);
				log("catch " + cast(p, Ability.SEEKER, CastMode.CHARGED) + ": " + state() + " (must be true: catch true)");
				log("a fall " + Trigger.catches(p, level.damageSources().fall(), 6) + ", the void " + Trigger.catches(p, level.damageSources().fellOutOfWorld(), 6) + ", /kill "
						+ Trigger.catches(p, level.damageSources().genericKill(), 6) + ", your own " + Trigger.catches(p, level.damageSources().playerAttack(p), 6) + " (must be false every time)");
				Allies.TEST_PARTY.add(p.getUUID());
				Allies.TEST_PARTY.add(OTHER);
				friend.moveTo(home.x + 2, home.y, home.z);
				log("a party member " + Trigger.catches(p, level.damageSources().playerAttack(friend), 6) + " (must be false)");
				Allies.TEST_PARTY.remove(p.getUUID());
				Allies.TEST_PARTY.remove(OTHER);
				log("a hit of 6 " + Trigger.catches(p, hit, 6) + ", the next one " + Trigger.catches(p, hit, 6) + ": " + state() + " (must be true false: shots 1)");
			});
			then(16, () -> {
				log("it came back: lost " + lostAll() + ", " + state() + " (must be 6.00, shots 0)");
				mobs.get(0).setHealth(200);
				cast(p, Ability.SEEKER, CastMode.CHARGED);
				Trigger.catches(p, level.damageSources().mobAttack((Mob) mobs.get(0)), 90);
			});
			then(16, () -> {
				log("a hit of 90 came back: lost " + lostAll() + " (must be " + f(AuraConfig.FIRE_TRIGGER_CATCH_MAX) + ")");
				cast(p, Ability.SEEKER, CastMode.CHARGED);
			});
			then(AuraConfig.FIRE_TRIGGER_CATCH_TICKS + 1, () -> {
				log("too late " + Trigger.catches(p, level.damageSources().mobAttack((Mob) mobs.get(0)), 6) + " (must be false)");
				clean();
				ultimate();
			});
		}

		void plant() {
			Ultimates.press(p, server.getTickCount());
		}

		void ultimate() {
			t = 0;
			Mob[] boss = {null};
			then(5, () -> {
				mob(3, 0);
				mob(3, 3);
				boss[0] = dummy(p, EntityType.WITHER, 8, 4);
				boss[0].setNoGravity(true);
				mobs.add(boss[0]);
				p.setHealth(12);
				plant();
				log("one more time: " + state() + " (must be moment planted)");
			});
			then(20, () -> {
				p.moveTo(home.x + 7, home.y, home.z + 4, 0, 0);
				p.setHealth(3);
				mobs.get(0).moveTo(home.x + 9, home.y, home.z - 4);
				mobs.get(0).setHealth(120);
				mobs.get(1).setHealth(150);
				boss[0].moveTo(home.x + 2, home.y, home.z - 4);
				Trigger.onDamaged(p, level.damageSources().mobAttack(mobs.get(0)), 4);
				log("a small hit is not held back: " + f(Trigger.spared(p, 1, level.damageSources().mobAttack(mobs.get(0)))) + ", the void " + f(Trigger.spared(p, 100, level.damageSources().fellOutOfWorld())) + ", /kill "
						+ f(Trigger.spared(p, 100, level.damageSources().genericKill())) + ", " + state() + " (must be 1.00, 100.00, 100.00, planted)");
				plant();
				log("second press: " + state() + " (must be rewinding)");
			});
			then(Trigger.REWIND_TICKS + 1, () -> log("back: you " + at(p.position(), home) + " with " + f(p.getHealth()) + ", the one who hit you " + at(mobs.get(0).position(), home) + " with " + f(mobs.get(0).getHealth())
					+ ", the other " + f(mobs.get(1).getHealth()) + ", the boss " + at(boss[0].position(), home) + " (must be 0 0 0 with 12.00, 3 0 0 with 200.00, 200.00, (2 0 -4))"));
			then(10, () -> {
				log("whoever hit you went off: lost " + lostAll() + " (must be " + f(AuraConfig.FIRE_TRIGGER_ULT_DAMAGE) + " 0.00 and the boss 0.00), " + state() + " (must be moment none)");
				clean();
				Mob e = mob(3, 0);
				plant();
				p.moveTo(home.x + 7, home.y, home.z, -90, 0);
				p.setHealth(4);
				e.kill();
				Mob killer = mob(-1, 0);
				log("a killing blow of 50: " + f(Trigger.spared(p, 50, level.damageSources().mobAttack(killer))) + ", " + state() + " (must be 0.00, rewinding)");
				log("another one while it runs back: " + f(Trigger.spared(p, 50, level.damageSources().mobAttack(killer))) + " (must be 0.00)");
				// the old spot is walled in meanwhile
				for (int y = 1; y <= 2; y++) level.setBlockAndUpdate(floor.offset(0, y, 0), Blocks.STONE.defaultBlockState());
			});
			then(Trigger.REWIND_TICKS + 1, () -> {
				log("walled in meanwhile: you " + at(p.position(), home) + ", free " + level.noCollision(p) + ", health " + f(p.getHealth()) + ", the dead stay dead " + !mobs.get(0).isAlive()
						+ " (must be within 2.5 blocks, true, 20.00, true)");
				for (int y = 1; y <= 2; y++) level.setBlockAndUpdate(floor.offset(0, y, 0), Blocks.AIR.defaultBlockState());
			});
			then(12, () -> {
				log("the killer lost " + f(lost(mobs.get(1))) + " (must be " + f(AuraConfig.FIRE_TRIGGER_ULT_DAMAGE) + ")");
				clean();
				plant();
			});
			then(AuraConfig.FIRE_TRIGGER_ULT_TICKS + 2, () -> {
				log("the moment is gone: " + state() + ", a blow of 50 " + f(Trigger.spared(p, 50, level.damageSources().generic())) + " (must be nothing, 50.00)");
				cleanups();
			});
		}

		/** A coin, a face, a Seeker, a warm spot and a moment, all at once. */
		void everything() {
			clean();
			face(mob(2, 0));
			plant();
			cast(p, Ability.PRIME, CastMode.SNEAK);
			look(p, -90, 60);
			cast(p, Ability.SEEKER, CastMode.SNEAK);
			cast(p, Ability.SEEKER, CastMode.TAP);
			look(p, -90, 0);
		}

		void ends(String how, Runnable cause, Runnable back) {
			then(4, () -> {
				everything();
				cause.run();
			});
			then(3, () -> {
				log(how + ": " + state() + ", tanks left " + level.getEntitiesOfClass(com.toast.aurapoints.geo.SeekerTank.class, new net.minecraft.world.phys.AABB(home, home).inflate(20)).size() + " (must be nothing, 0)");
				back.run();
			});
		}

		void cleanups() {
			t = 0;
			then(2, () -> {
				everything();
				log("all of it: " + state() + " (must be COIN, seeker, warm true, moment planted)");
			});
			ends("another branch", () -> data.branches.put(AuraType.FIRE, Branch.MAGMA), () -> data.branches.put(AuraType.FIRE, Branch.TRIGGER));
			ends("another aura", () -> data.aura = AuraType.FROST, () -> data.aura = AuraType.FIRE);
			ends("aura locked", () -> data.locked = true, () -> data.locked = false);
			ends("dead", () -> p.setHealth(0), () -> p.setHealth(20));
			ends("another dimension", () -> p.setServerLevel(server.getLevel(Level.NETHER)), () -> p.setServerLevel(level));
			ends("logged out, or an arena or duel begins (forget)", () -> Trigger.forget(p), () -> {
			});
			for (String how : new String[]{"branch", "death", "dimension"}) {
				then(4, () -> {
					clean();
					face(mob(2, 0));
					log("a face: " + state() + " (must be face mob)");
					if (how.equals("branch")) data.branches.put(AuraType.FIRE, Branch.MAGMA);
					if (how.equals("death")) p.setHealth(0);
					if (how.equals("dimension")) p.setServerLevel(server.getLevel(Level.NETHER));
				});
				then(3, () -> {
					log("a face, then " + how + ": " + state() + " (must be nothing)");
					data.branches.put(AuraType.FIRE, Branch.TRIGGER);
					p.setHealth(20);
					p.setServerLevel(level);
				});
			}
			// cooldowns, as a player has them
			then(4, () -> {
				clean();
				state.cooldownsDisabled = false;
				long now = server.getTickCount();
				for (Ability a : Branch.TRIGGER.keySlots()) AuraAbilities.setCooldown(p, a, 0, now);
				look(p, -90, 50);
				cast(p, Ability.PRIME, CastMode.TAP);
				cast(p, Ability.CLICK, CastMode.TAP);
				cast(p, Ability.SEEKER, CastMode.TAP);
				log("cooldowns: " + AuraAbilities.cooldownTicksLeft(p, Ability.PRIME, now) + " " + AuraAbilities.cooldownTicksLeft(p, Ability.CLICK, now) + " " + AuraAbilities.cooldownTicksLeft(p, Ability.SEEKER, now) + " (must be 0.9 times, for the Mastery, "
						+ AuraConfig.FIRE_TRIGGER_PRIME_COOLDOWN_TICKS + " " + AuraConfig.FIRE_TRIGGER_CLICK_COOLDOWN_TICKS + " " + AuraConfig.FIRE_TRIGGER_SEEKER_COOLDOWN_TICKS + ")");
				log("warm spot with the Seeker out " + cast(p, Ability.SEEKER, CastMode.SNEAK) + ", again " + cast(p, Ability.SEEKER, CastMode.SNEAK) + " (must be true false)");
			});
			then(4, () -> {
				clean();
				built.forEach(b -> level.setBlockAndUpdate(b, Blocks.AIR.defaultBlockState()));
				state.cooldownsDisabled = before;
				Trigger.devPlayer(null);
				state.setDirty();
				forced.forEach(c -> level.setChunkForced(c.x, c.z, false));
				running = false;
				log("done");
			});
		}
	}
}
