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
import com.toast.aurapoints.ability.Incandescent;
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
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * DEV ONLY (aurapoints.devtest): /auradev incandescent - Light's Incandescent branch on a fake player, every cast, White Heat,
 * Unbowed, both chains and the Ultimate; logs [whitetest] lines with "(must be X)", about 25 s. /auradev whiteset = the branch
 * for whoever runs it, /auradev white NAME = one move of it with something to hit.
 */
final class IncandescentDevTest {

	private IncandescentDevTest() {
	}

	private static final UUID ID = UUID.fromString("5d1e3c1a-0000-4000-8000-00000000c1f7");
	private static boolean running;

	static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("auradev").requires(s -> s.hasPermission(4))
				.then(Commands.literal("incandescent").executes(ctx -> {
					run(ctx.getSource().getServer());
					return 1;
				}))
				.then(Commands.literal("whiteset").executes(ctx -> {
					ServerPlayer p = ctx.getSource().getPlayerOrException();
					AuraPlayerData d = kit(p);
					AuraState.get(p.getServer()).cooldownsDisabled = true;
					com.toast.aurapoints.network.NetworkHandler.syncAura(p, d);
					com.toast.aurapoints.network.NetworkHandler.syncOwned(p, d);
					return 1;
				}))
				.then(Commands.literal("white").then(Commands.argument("move", StringArgumentType.word()).executes(ctx ->
						show(ctx.getSource().getPlayerOrException(), StringArgumentType.getString(ctx, "move"))))));
	}

	private static AuraPlayerData kit(ServerPlayer p) {
		AuraPlayerData d = AuraState.get(p.getServer()).getOrCreate(p.getUUID());
		d.aura = AuraType.LIGHT;
		d.mastery.put(AuraType.LIGHT, Math.max(AuraConfig.BRANCH_MASTERY_REQUIRED, 5));
		d.branches.put(AuraType.LIGHT, Branch.INCANDESCENT);
		d.branchUsed.add(AuraType.LIGHT);
		d.awakened.add(AuraType.LIGHT);
		d.owned.addAll(Branch.INCANDESCENT.abilities());
		return d;
	}

	private static void log(String s) {
		AuraPoints.LOGGER.info("[whitetest] {}", s);
	}

	private static String f(double d) {
		return String.format(Locale.ROOT, "%.2f", d);
	}

	/** Something to hit {@code ahead} blocks in front and {@code right} to the side, looking at them. */
	private static Mob dummy(ServerPlayer p, double ahead, double right, boolean looks) {
		float yaw = (float) Math.toRadians(p.getYRot());
		Vec3 fwd = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw)), at = p.position().add(fwd.scale(ahead)).add(-fwd.z * right, 0, fwd.x * right);
		Mob e = EntityType.HUSK.create(p.serverLevel());
		e.moveTo(at.x, p.getY(), at.z, p.getYRot() + (looks ? 180 : 0), 0);
		e.setYHeadRot(e.getYRot());
		e.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200);
		e.getAttribute(Attributes.ARMOR).setBaseValue(0);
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

	private static int show(ServerPlayer p, String name) {
		List<Mob> mobs = new ArrayList<>();
		if (!name.equals("light") && !name.equals("star") && !name.equals("streak")) {
			mobs.add(dummy(p, name.equals("sear") ? 2.5 : 5, 0.6, true));
			mobs.add(dummy(p, 5.5, -2, true));
		}
		if (name.equals("call") || name.equals("comet")) for (Mob m : mobs) m.igniteForTicks(200);
		switch (name) {
			case "kindle" -> cast(p, Ability.KINDLE, CastMode.TAP);
			case "sear" -> cast(p, Ability.KINDLE, CastMode.SNEAK);
			case "blade" -> cast(p, Ability.KINDLE, CastMode.CHARGED);
			case "call" -> cast(p, Ability.CALL_FIRE, CastMode.TAP);
			case "comet" -> cast(p, Ability.CALL_FIRE, CastMode.CHARGED);
			case "glare" -> cast(p, Ability.STREAK, CastMode.SNEAK);
			case "star" -> cast(p, Ability.STREAK, CastMode.CHARGED);
			case "streak" -> cast(p, Ability.STREAK, CastMode.TAP);
			case "light" -> Ultimates.press(p, p.getServer().getTickCount());
			case "hot" -> Incandescent.devHeat(p, 1);
			default -> log("no move " + name);
		}
		AuraFx.later(p.getServer(), 200, () -> mobs.forEach(Mob::discard));
		return 1;
	}

	// ---------------------------------------------------------------

	private static void run(MinecraftServer server) {
		if (running) return;
		running = true;
		// an empty server stops moving entities (the arrow, the comet's targets): keep the chunks here awake for the test
		ServerLevel level = server.overworld();
		var spawn = level.getSharedSpawnPos();
		List<ChunkPos> all = new ArrayList<>(), forced = new ArrayList<>();
		for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) all.add(new ChunkPos((spawn.getX() >> 4) + x, (spawn.getZ() >> 4) + z));
		for (ChunkPos c : all) if (level.setChunkForced(c.x, c.z, true)) forced.add(c);
		whenAwake(server, level, all, forced, 0);
	}

	/** On a fresh world the chunks take a moment: until then nothing in them can be found or moves. */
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
		ServerPlayer p = FakePlayerFactory.get(level, new GameProfile(ID, "White"));
		AuraState state = AuraState.get(server);
		boolean before = state.cooldownsDisabled;
		state.cooldownsDisabled = true;
		var spawn = level.getSharedSpawnPos();
		Vec3 home = new Vec3(spawn.getX() + 0.5, 200, spawn.getZ() + 0.5);
		p.moveTo(home.x, home.y, home.z, -90, 0);
		p.setHealth(20);
		p.removeAllEffects();
		Incandescent.forget(p);
		AuraPlayerData data = kit(p);
		List<Mob> mobs = new ArrayList<>();
		// a fake player is not in the server's list: its ticks are ours to give; what a step throws must not end the rest
		int end = 520;
		for (int i = 1; i < end; i++) AuraFx.later(server, i, () -> Incandescent.tickPassives(p, data, server.getTickCount()));
		int[] t = {0};
		java.util.function.BiConsumer<Integer, Runnable> then = (wait, step) -> AuraFx.later(server, t[0] += wait, () -> {
			try {
				step.run();
			} catch (Exception e) {
				AuraPoints.LOGGER.error("[whitetest] step failed", e);
			}
		});
		Runnable clean = () -> {
			mobs.forEach(Mob::discard);
			mobs.clear();
			p.moveTo(home.x, home.y, home.z, -90, 0);
			p.setHealth(20);
			Incandescent.devHeat(p, 0);
		};

		log("kit " + Branch.current(data) + ", keys " + AuraType.LIGHT.keySlots(Branch.INCANDESCENT) + ", white heat " + AuraAbilities.hasAbility(data, Ability.WHITE_HEAT) + ", unbowed "
				+ AuraAbilities.hasAbility(data, Ability.UNBOWED) + ", luminous " + AuraAbilities.hasAbility(data, Ability.LUMINOUS) + " (must be INCANDESCENT, [KINDLE, CALL_FIRE, STREAK], true, true, true)");
		then.accept(2, () -> {
			boolean on = cast(p, Ability.KINDLE, CastMode.TAP);
			Mob e = dummy(p, 2, 0, true);
			mobs.add(e);
			log("kindle " + on + ": " + Incandescent.devState(p) + " (must be true: heat " + f(AuraConfig.LIGHT_INCANDESCENT_HEAT_CAST) + ", blade " + AuraConfig.LIGHT_INCANDESCENT_KINDLE_HITS + "x" + AuraConfig.LIGHT_INCANDESCENT_KINDLE_DAMAGE + ")");
			float hit = Incandescent.onHit(p, data, e, 10, true, false);
			log("a hit of 10: " + f(hit) + ", burning " + e.isOnFire() + " (must be " + f((10 + AuraConfig.LIGHT_INCANDESCENT_KINDLE_DAMAGE) * (1 + AuraConfig.LIGHT_INCANDESCENT_HEAT_DAMAGE * AuraConfig.LIGHT_INCANDESCENT_HEAT_CAST)) + ", true)");
			log("an ability's hit of 10: " + f(Incandescent.onHit(p, data, e, 10, false, true)) + " (must be " + f(10 * (1 + AuraConfig.LIGHT_INCANDESCENT_HEAT_DAMAGE * AuraConfig.LIGHT_INCANDESCENT_HEAT_CAST)) + ")");
			for (int i = 0; i < 4; i++) Incandescent.onHit(p, data, e, 10, true, false);
			log("after five hits: " + Incandescent.devState(p) + " (must be blade none)");
			Incandescent.devHeat(p, 1);
			log("white hot, a hit of 10: " + f(Incandescent.onHit(p, data, e, 10, true, false)) + " (must be " + f(10 * (1 + AuraConfig.LIGHT_INCANDESCENT_HEAT_DAMAGE)) + ")");
			boolean cast = cast(p, Ability.KINDLE, CastMode.TAP);
			log("a cast at full heat " + cast + ", health " + f(p.getHealth()) + " (must be true, " + f(20 - AuraConfig.LIGHT_INCANDESCENT_HEAT_COST) + ")");
			p.setHealth(AuraConfig.LIGHT_INCANDESCENT_HEAT_COST + 1);
			log("the same with " + f(p.getHealth()) + " health: " + cast(p, Ability.KINDLE, CastMode.TAP) + ", health " + f(p.getHealth()) + " (must be false, unchanged)");
			clean.run();
		});
		then.accept(2, () -> {
			Mob e = dummy(p, 2.5, 0, true);
			mobs.add(e);
			e.getAttribute(Attributes.ARMOR).setBaseValue(10);
			boolean on = cast(p, Ability.KINDLE, CastMode.SNEAK);
			double lost = lost(e);
			cast(p, Ability.KINDLE, CastMode.SNEAK);
			log("sear " + on + ", lost " + f(lost) + ", armor " + f(e.getAttributeValue(Attributes.ARMOR)) + " (must be true, over 0, " + f(10 * (1 - AuraConfig.LIGHT_INCANDESCENT_SEAR_ARMOR)) + " after two)");
		});
		then.accept(AuraConfig.LIGHT_INCANDESCENT_SEAR_TICKS + 3, () -> {
			log("sear over: armor " + f(mobs.get(0).getAttributeValue(Attributes.ARMOR)) + ", heat cooled to " + f(Incandescent.heat(p)) + " (must be 10.00, under 0.10)");
			clean.run();
			mobs.add(dummy(p, 6, 0, true));
			mobs.add(dummy(p, 3, 3, true));
			mobs.add(dummy(p, 3, -3, true));
			mobs.add(dummy(p, -3, 0, true));
			mobs.add(dummy(p, 11, 0, true));
			log("long blade " + cast(p, Ability.KINDLE, CastMode.CHARGED));
		});
		then.accept(14, () -> {
			log("ahead, right, left, behind, too far lost " + f(lost(mobs.get(0))) + " " + f(lost(mobs.get(1))) + " " + f(lost(mobs.get(2))) + " " + f(lost(mobs.get(3))) + " " + f(lost(mobs.get(4)))
					+ " (must be over " + f(AuraConfig.LIGHT_INCANDESCENT_BLADE_DAMAGE - 0.1) + " three times, then 0.00 0.00)");
			clean.run();
			Mob burning = dummy(p, 4, 0, true), cold = dummy(p, 4, 2, true);
			mobs.add(burning);
			mobs.add(cold);
			burning.igniteForTicks(200);
			BlockPos fire = BlockPos.containing(home).offset(2, 0, 3);
			level.setBlockAndUpdate(fire.below(), Blocks.NETHERRACK.defaultBlockState());
			level.setBlockAndUpdate(fire, Blocks.FIRE.defaultBlockState());
			boolean on = cast(p, Ability.CALL_FIRE, CastMode.TAP);
			log("call fire " + on + ": " + Incandescent.devState(p) + ", burning one lost " + f(lost(burning)) + " still burns " + burning.isOnFire() + ", cold one lost " + f(lost(cold)) + ", fire block "
					+ level.getBlockState(fire).is(Blocks.FIRE) + ", health " + f(p.getHealth()) + " (must be true: fire 2, over 3.9, false, 0.00, true, 20.00)");
			level.setBlockAndUpdate(fire, Blocks.AIR.defaultBlockState());
			level.setBlockAndUpdate(fire.below(), Blocks.AIR.defaultBlockState());
			log("again while holding: " + cast(p, Ability.CALL_FIRE, CastMode.TAP) + " (must be false)");
			boolean k = cast(p, Ability.KINDLE, CastMode.TAP);
			log("Forged " + k + ": " + Incandescent.devState(p) + " (must be true: fire 0, blade 6x3.0)");
			log("comet with none caught " + cast(p, Ability.CALL_FIRE, CastMode.CHARGED) + ", health " + f(p.getHealth()) + ", " + Incandescent.devState(p) + " (must be true, " + f(20 - AuraConfig.LIGHT_INCANDESCENT_CALL_OWN_COST) + ", comets 1)");
		});
		then.accept(10, () -> {
			log("comet hit: ahead lost " + f(lost(mobs.get(0))) + ", " + Incandescent.devState(p) + " (must be over 8, comets 0)");
			clean.run();
			p.setHealth(1.5f);
			log("own fire with 1.5 health: " + cast(p, Ability.CALL_FIRE, CastMode.TAP) + ", health " + f(p.getHealth()) + " (must be false, 1.50)");
			clean.run();
			mobs.add(dummy(p, 4, 0.4, true));
			mobs.add(dummy(p, 4, 4, true));
			log("streak " + cast(p, Ability.STREAK, CastMode.TAP));
		});
		// velocity does not move a fake player: pushed along by hand
		for (int i = 0; i < 4; i++) then.accept(1, () -> p.moveTo(p.getX() + AuraConfig.LIGHT_INCANDESCENT_STREAK_DISTANCE / 4, p.getY(), p.getZ(), -90, 0));
		then.accept(3, () -> {
			log("streak: crossed lost " + f(lost(mobs.get(0))) + " burns " + mobs.get(0).isOnFire() + ", beside it lost " + f(lost(mobs.get(1))) + " (must be over 3.9, true, 0.00)");
			clean.run();
			mobs.add(dummy(p, 5, 0, true));
			mobs.add(dummy(p, 5, 2, false));
			mobs.get(0).setTarget(p);
			boolean on = cast(p, Ability.STREAK, CastMode.SNEAK);
			log("glare " + on + ": looking " + mobs.get(0).hasEffect(MobEffects.BLINDNESS) + " target " + (mobs.get(0).getTarget() != null) + ", turned away " + mobs.get(1).hasEffect(MobEffects.BLINDNESS) + " (must be true: true false, false)");
			clean.run();
			mobs.add(dummy(p, 5, 0, true));
			Mob boss = EntityType.WITHER.create(level);
			boss.moveTo(p.getX() + 6, p.getY(), p.getZ() + 5);
			boss.setNoAi(true);
			level.addFreshEntity(boss);
			mobs.add(boss);
			mobs.forEach(m -> m.setTarget(p));
			log("lodestar " + cast(p, Ability.STREAK, CastMode.CHARGED) + ": " + Incandescent.devState(p) + " (must be true: star true)");
		});
		then.accept(12, () -> {
			log("lured: husk " + (mobs.get(0).getTarget() == null) + ", boss " + (mobs.get(1).getTarget() == null) + " (must be true, false)");
			log("press again " + cast(p, Ability.STREAK, CastMode.TAP) + ": " + Incandescent.devState(p) + " (must be true: star false)");
			clean.run();
			p.addEffect(new MobEffectInstance(MobEffects.WITHER, 200, 1));
			p.addEffect(new MobEffectInstance(MobEffects.POISON, 200, 0));
		});
		then.accept(3, () -> {
			var w = p.getEffect(MobEffects.WITHER);
			var poison = p.getEffect(MobEffects.POISON);
			log("unbowed: wither 200 -> " + (w == null ? -1 : w.getDuration()) + " level " + (w == null ? -1 : w.getAmplifier()) + ", poison " + (poison == null ? -1 : poison.getDuration()) + " (must be 95-100, 1, 195-200)");
			p.removeAllEffects();
		});
		// the chain that hits a moment later: the sweep alone, then out of a streak
		double[] plain = {0};
		then.accept(100, () -> {
			clean.run();
			mobs.add(dummy(p, 5, 0, true));
			cast(p, Ability.KINDLE, CastMode.CHARGED);
		});
		then.accept(14, () -> {
			plain[0] = lost(mobs.get(0));
			clean.run();
			mobs.add(dummy(p, 5, 0, true));
			cast(p, Ability.STREAK, CastMode.TAP);
			p.moveTo(home.x, home.y, home.z, -90, 0);
			Incandescent.devHeat(p, 0);
		});
		then.accept(8, () -> {
			mobs.get(0).setHealth(200);
			Incandescent.devHeat(p, 0);
			cast(p, Ability.KINDLE, CastMode.CHARGED);
		});
		then.accept(14, () -> {
			log("Shooting Star: sweep alone " + f(plain[0]) + ", out of a streak " + f(lost(mobs.get(0))) + " (must be about a third more)");
			clean.run();
			p.getAbilities().mayfly = false;
			mobs.add(dummy(p, 2, 0, true));
			Ultimates.press(p, server.getTickCount());
			log("ultimate: light " + Incandescent.isLight(p) + ", flies " + p.getAbilities().flying + " (must be true, true)");
			// pressed again in the light: the "may fly" check after the sneak below fails if this counts
			Ultimates.press(p, server.getTickCount());
			float strength = (float) p.getAttributeValue(Attributes.ATTACK_DAMAGE);
			log("fist: " + f(Incandescent.onHit(p, data, mobs.get(0), strength, true, false)) + " (must be " + f(AuraConfig.LIGHT_INCANDESCENT_ULT_FIST_DAMAGE) + "), kindle in it " + cast(p, Ability.KINDLE, CastMode.TAP) + " (must be false)");
			Arrow arrow = new Arrow(level, p.getX() + 6, p.getY() + 1, p.getZ(), new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ARROW), null);
			arrow.setNoGravity(true);
			arrow.setDeltaMovement(-1.5, 0, 0);
			level.addFreshEntity(arrow);
			AuraFx.later(server, 6, () -> log("the arrow is gone " + arrow.isRemoved() + ", at " + f(arrow.getX() - p.getX()) + " (must be true, over 1)"));
		});
		then.accept(41, () -> {
			log("two seconds in: health " + f(p.getHealth()) + " (must be " + f(20 - 2 * AuraConfig.LIGHT_INCANDESCENT_ULT_DRAIN) + ")");
			p.setHealth(AuraConfig.LIGHT_INCANDESCENT_ULT_FLOOR + 0.4f);
		});
		then.accept(22, () -> {
			log("near the floor: health " + f(p.getHealth()) + " (must be " + f(AuraConfig.LIGHT_INCANDESCENT_ULT_FLOOR) + ")");
			p.setShiftKeyDown(true);
		});
		then.accept(3, () -> {
			p.setShiftKeyDown(false);
			log("sneak ends it: light " + Incandescent.isLight(p) + ", may fly " + p.getAbilities().mayfly + ", kindle right after " + cast(p, Ability.KINDLE, CastMode.TAP) + " (must be false, false, false)");
		});
		then.accept(AuraConfig.LIGHT_INCANDESCENT_ULT_BURNT_TICKS + 2, () -> {
			log("burnt out no longer: kindle " + cast(p, Ability.KINDLE, CastMode.TAP) + " (must be true)");
			clean.run();
			mobs.add(dummy(p, 5, 0, true));
			data.branches.put(AuraType.LIGHT, Branch.RADIANT);
			data.borrowed = Ability.KINDLE;
			log("stolen: long blade " + cast(p, Ability.KINDLE, CastMode.CHARGED) + " (must be true)");
			data.borrowed = null;
		});
		then.accept(14, () -> {
			log("stolen long blade: lost " + f(lost(mobs.get(0))) + ", " + Incandescent.devState(p) + " (must be over 6.90, heat 0.00)");
			data.branches.put(AuraType.LIGHT, Branch.INCANDESCENT);
			clean.run();
			state.cooldownsDisabled = before;
			Incandescent.forget(p);
			state.setDirty();
			forced.forEach(c -> level.setChunkForced(c.x, c.z, false));
			running = false;
			log("done at tick " + t[0] + " (must be under " + end + ")");
		});
	}
}
