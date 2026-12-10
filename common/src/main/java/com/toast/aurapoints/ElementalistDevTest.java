package com.toast.aurapoints;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.toast.aurapoints.ability.AuraAbilities;
import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.ability.BlackMage;
import com.toast.aurapoints.ability.Branch;
import com.toast.aurapoints.ability.CastMode;
import com.toast.aurapoints.ability.Elementalist;
import com.toast.aurapoints.ability.Mage;
import com.toast.aurapoints.ability.Ultimates;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.data.AuraPlayerData;
import com.toast.aurapoints.data.AuraState;
import com.toast.aurapoints.shim.neoforge.common.util.FakePlayerFactory;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * DEV ONLY (aurapoints.devtest): /auradev elementalist - the Mage's Elementalist branch (5.82.0) on a fake player and
 * real mobs: kit and staff look, the pool, roll costs and the reroll step, Pity, Conjure (a borrowed cast: no cooldown,
 * the roll used up), full power (charged cast or more damage), Keep and Page, Wild Roll, leaving the branch. Logs
 * [elemtest] lines with "(must be X)".
 */
final class ElementalistDevTest {

	private ElementalistDevTest() {
	}

	private static final UUID MAGE = UUID.fromString("5d1e3c1a-0000-4000-8000-00000000e1e1");

	static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("auradev").then(Commands.literal("elementalist").executes(ctx -> {
			run(ctx.getSource().getServer());
			return 1;
		})));
		// client playtest of the tome (5.82.0): "auradev tome" makes YOU an Elementalist with the tome in hand (offhand with
		// "auradev tome off"), "auradev tome roll" rolls for real (the slam follows ROLL_ANIM_TICKS later)
		dispatcher.register(Commands.literal("auradev").then(Commands.literal("tome")
				.executes(ctx -> tomeSetup(ctx.getSource().getPlayerOrException(), InteractionHand.MAIN_HAND))
				.then(Commands.literal("off").executes(ctx -> tomeSetup(ctx.getSource().getPlayerOrException(), InteractionHand.OFF_HAND)))
				.then(Commands.literal("roll").executes(ctx -> tomeRoll(ctx.getSource().getPlayerOrException())))
				// a known roll for a cast playtest: "auradev tome set FIREBALL" (then the Conjure key casts it)
				.then(Commands.literal("set").then(Commands.argument("ability", com.mojang.brigadier.arguments.StringArgumentType.word())
						.executes(ctx -> {
							ServerPlayer p = ctx.getSource().getPlayerOrException();
							Mage.devSetMana(p, 200);
							Elementalist.devSet(p, com.toast.aurapoints.ability.AuraAbilities.Ability.valueOf(
									com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "ability").toUpperCase(java.util.Locale.ROOT)));
							return 1;
						})))
				// two rolls, 6 s and 14 s from now (a recorded playtest starts filming at the last command)
				.then(Commands.literal("demo").executes(ctx -> {
					ServerPlayer p = ctx.getSource().getPlayerOrException();
					java.util.Timer timer = new java.util.Timer("auradev-tome", true);
					for (long ms : new long[]{6000, 14000}) {
						timer.schedule(new java.util.TimerTask() {
							@Override
							public void run() {
								p.getServer().execute(() -> tomeRoll(p));
							}
						}, ms);
					}
					return 1;
				}))));
	}

	private static int tomeRoll(ServerPlayer p) {
		Mage.devSetMana(p, 200);
		Elementalist.devRoll(p, p.getServer().getTickCount());
		return 1;
	}

	private static int tomeSetup(ServerPlayer p, InteractionHand hand) {
		AuraPlayerData data = AuraState.get(p.getServer()).getOrCreate(p.getUUID());
		data.aura = AuraType.MAGE;
		data.mastery.put(AuraType.MAGE, Math.max(AuraConfig.BRANCH_MASTERY_REQUIRED, 5));
		data.branches.put(AuraType.MAGE, Branch.ELEMENTALIST);
		data.owned.addAll(Branch.ELEMENTALIST.abilities());
		data.awakened.add(AuraType.MAGE);
		data.mageLevel = Math.max(1, data.mageLevel);
		data.mageWandGiven = true;
		p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		p.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
		p.setItemInHand(hand, new ItemStack(AuraPoints.APPRENTICE_WAND.get()));
		long now = p.getServer().getTickCount();
		Mage.tickPassives(p, data, now - now % 20 + 27); // sets the staff's look (6)
		Mage.devSetMana(p, 200);
		return 1;
	}

	private static void run(MinecraftServer server) {
		ServerLevel level = server.overworld();
		ServerPlayer c = FakePlayerFactory.get(level, new GameProfile(MAGE, "Elementalist"));
		var spawn = level.getSharedSpawnPos();
		double sx = spawn.getX() + 0.5, sy = Math.min(level.getMaxBuildHeight() - 20, spawn.getY() + 60), sz = spawn.getZ() + 0.5;
		c.moveTo(sx, sy, sz, -90, 0);
		AuraState state = AuraState.get(server);
		AuraPlayerData data = state.getOrCreate(c.getUUID());
		boolean cooldownsBefore = state.cooldownsDisabled;
		state.cooldownsDisabled = false;
		List<Entity> spawned = new ArrayList<>();
		BlackMage.TEST_PLAYERS.put(c.getUUID(), c);
		try {
			data.aura = AuraType.MAGE;
			data.mastery.put(AuraType.MAGE, Math.max(AuraConfig.BRANCH_MASTERY_REQUIRED, 5));
			data.branches.put(AuraType.MAGE, Branch.ELEMENTALIST);
			data.owned.addAll(Branch.ELEMENTALIST.abilities());
			data.awakened.add(AuraType.MAGE);
			data.mageLevel = 1;
			data.mageMana = -1;
			data.mageWandGiven = true;
			c.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(AuraPoints.APPRENTICE_WAND.get()));
			long now = server.getTickCount();

			// ---- the kit and the staff
			log("branch " + Branch.current(data) + ", has Conjure " + AuraAbilities.hasAbility(data, Ability.CONJURE) + ", Arcane Orb "
					+ AuraAbilities.hasAbility(data, Ability.ARCANE_ORB) + ", Fireball " + AuraAbilities.hasAbility(data, Ability.FIREBALL) + ", keys "
					+ AuraType.MAGE.keySlots(Branch.ELEMENTALIST) + ", ult " + Ultimates.of(AuraType.MAGE, Branch.ELEMENTALIST)
					+ " (must be ELEMENTALIST, true, false, false, [PAGE_TURN, KEEP, CONJURE], WILD_ROLL)");
			Mage.tickPassives(c, data, now - now % 20 + 27);
			log("staff look " + staffLook(c) + " (must be " + Mage.staffLook(Branch.ELEMENTALIST) + " = 6), name '" + c.getMainHandItem().getHoverName().getString() + "'");

			// ---- the pool: the 8 elements' keyed actives, no Ultimates, no Shadow/Blood/Mage spells
			List<Ability> pool = Elementalist.pool();
			boolean clean = true;
			for (Ability a : pool) if (Ultimates.auraOf(a) != null || Elementalist.elementOf(a) == null || !a.active) clean = false;
			log("pool " + pool.size() + " " + pool + ", clean " + clean + ", Vanish in it " + pool.contains(Ability.VANISH) + ", Hemorrhage " + pool.contains(Ability.HEMORRHAGE)
					+ " (must be 20, true, false, false)");

			// ---- rolls: base cost, each reroll in a row a step more, capped; never the same twice in a row
			Mage.devSetMana(c, 200);
			double m0 = Mage.mana(c);
			boolean r1 = Elementalist.devRoll(c, now);
			Ability first = Elementalist.devHeld(c);
			double m1 = Mage.mana(c);
			Mage.devReady(c);
			boolean early = Elementalist.devRoll(c, now + 1);
			boolean r2 = Elementalist.devRoll(c, now + Elementalist.ROLL_ANIM_TICKS);
			Ability second = Elementalist.devHeld(c);
			double m2 = Mage.mana(c);
			Mage.devReady(c);
			Elementalist.devRoll(c, now + 2L * Elementalist.ROLL_ANIM_TICKS);
			double m3 = Mage.mana(c);
			log("roll " + r1 + " -> " + first + ", reroll during the slam " + early + ", reroll " + r2 + " -> " + second + " (must be true, an ability, false, true, a different one: "
					+ (first != second) + ")");
			log("roll costs " + fmt(m0 - m1) + ", " + fmt(m1 - m2) + ", " + fmt(m2 - m3) + " (must be " + fmt(AuraConfig.MAGE_ELEM_ROLL_COST) + ", "
					+ fmt(AuraConfig.MAGE_ELEM_ROLL_COST + AuraConfig.MAGE_ELEM_ROLL_STEP) + ", " + fmt(Math.min(AuraConfig.MAGE_ELEM_ROLL_MAX, AuraConfig.MAGE_ELEM_ROLL_COST + 2 * AuraConfig.MAGE_ELEM_ROLL_STEP)) + ")");
			log("roll cost after a long pause " + fmt(Elementalist.rollCost(c, now + 2L * Elementalist.ROLL_ANIM_TICKS + AuraConfig.MAGE_ELEM_ROLL_RESET_TICKS + 1))
					+ " (must be " + fmt(AuraConfig.MAGE_ELEM_ROLL_COST) + ")");

			// ---- Pity: strong rolls come more often the more pity there is
			log("strong share at pity 0: " + strongShare(pool, 0) + "%, at pity 4: " + strongShare(pool, 4) + "% (must be clearly higher)");

			// ---- Conjure: a borrowed cast, no cooldown, the roll used up, mana paid
			Zombie z = zombie(level, sx + 6, sy, sz, spawned);
			c.lookAt(EntityAnchorArgument.Anchor.EYES, z.position().add(0, 1, 0));
			Mage.devSetMana(c, 200);
			Mage.devReady(c);
			Elementalist.devSet(c, Ability.FIREBALL);
			double before = Mage.mana(c);
			boolean cast = Elementalist.devConjure(c, false, now + 200);
			log("conjure Fireball " + cast + ", roll left " + Elementalist.devHeld(c) + ", mana " + fmt(before - Mage.mana(c)) + ", Fireball on cooldown "
					+ AuraAbilities.onCooldown(c, Ability.FIREBALL, now + 201) + " (must be true, null, " + fmt(AuraConfig.MAGE_ELEM_CONJURE_COST) + ", false)");
			Mage.devReady(c);
			log("conjure with nothing rolled " + Elementalist.devConjure(c, false, now + 210) + " (must be false)");

			// ---- full power: the charged cast where there is one, else more damage
			Ability noCharged = null;
			for (Ability a : pool) if (!CastMode.has(a, CastMode.CHARGED) && Elementalist.STRONG_FOR_TEST.contains(a)) noCharged = a;
			Mage.devSetMana(c, 200);
			Mage.devReady(c);
			Elementalist.devSet(c, Ability.SHOCKWAVE);
			before = Mage.mana(c);
			boolean fullCast = Elementalist.devConjure(c, true, now + 300);
			log("full Shockwave " + fullCast + " (charged cast " + CastMode.has(Ability.SHOCKWAVE, CastMode.CHARGED) + "), mana " + fmt(before - Mage.mana(c)) + ", empowered "
					+ Elementalist.empower(c) + " (must be true, true, " + fmt(AuraConfig.MAGE_ELEM_CONJURE_COST * AuraConfig.MAGE_ELEM_FULL_FACTOR) + ", 1.0)");
			if (noCharged != null) {
				Mage.devReady(c);
				Elementalist.devSet(c, noCharged);
				boolean f2 = Elementalist.devConjure(c, true, server.getTickCount());
				log("full " + noCharged + " " + f2 + ", empowered " + Elementalist.empower(c) + " (must be true if it fired, then " + AuraConfig.MAGE_ELEM_FULL_DAMAGE_FACTOR + ")");
			}

			// ---- Keep and Page
			Mage.devSetMana(c, 200);
			Mage.devReady(c);
			Elementalist.devSet(c, Ability.QUAKE);
			boolean kept = Elementalist.devKeep(c, now + 400);
			log("keep " + kept + ", kept " + Elementalist.devKept(c) + ", roll " + Elementalist.devHeld(c) + " (must be true, 1, null)");
			Mage.devReady(c);
			Elementalist.devSet(c, Ability.DASH);
			boolean page = Elementalist.devPage(c, now + 410);
			log("page " + page + ", roll " + Elementalist.devHeld(c) + ", kept " + Elementalist.devKept(c) + " (must be true, QUAKE, 1)");
			for (int i = 0; i < AuraConfig.MAGE_ELEM_KEEP_SLOTS + 1; i++) {
				Mage.devReady(c);
				Elementalist.devSet(c, Ability.FIREBALL);
				Elementalist.devKeep(c, now + 420 + i);
			}
			log("kept after filling " + Elementalist.devKept(c) + ", roll " + Elementalist.devHeld(c) + " (must be " + AuraConfig.MAGE_ELEM_KEEP_SLOTS + ", FIREBALL)");

			// ---- Wild Roll: mana, three casts, the Ultimate cooldown
			Mage.devSetMana(c, 200);
			Mage.devReady(c);
			before = Mage.mana(c);
			long w0 = server.getTickCount();
			boolean wild = Elementalist.devWild(c, w0);
			int steps = 0;
			for (int t = 1; t <= Elementalist.ROLL_ANIM_TICKS + AuraConfig.MAGE_ELEM_WILD_GAP_TICKS * (AuraConfig.MAGE_ELEM_WILD_CASTS + 1); t++) {
				Elementalist.devTick(server, w0 + t);
			}
			log("wild " + wild + ", mana " + fmt(before - Mage.mana(c)) + ", still running " + Elementalist.devWildRunning(c) + ", Wild Roll on cooldown "
					+ AuraAbilities.onCooldown(c, Ability.WILD_ROLL, w0 + 1) + " (must be true, " + fmt(AuraConfig.MAGE_ELEM_WILD_COST) + ", false, true)");

			// ---- leaving the branch: the roll and the pages are gone, borrowed abilities don't stay
			data.branchUsed.add(AuraType.MAGE);
			AuraCurrency.set(c, 1000);
			String picked = Branch.pick(c, Branch.WARDEN).getString();
			log("pick Warden: '" + picked + "', branch " + Branch.current(data));
			log("left: roll " + Elementalist.devHeld(c) + ", kept " + Elementalist.devKept(c) + ", Fireball " + AuraAbilities.hasAbility(data, Ability.FIREBALL)
					+ " (must be null, 0, false)");
		} catch (Exception ex) {
			AuraPoints.LOGGER.error("[elemtest] failed", ex);
		} finally {
			BlackMage.borrowEnd(c);
			for (Entity e : spawned) if (e != null) e.discard();
			BlackMage.TEST_PLAYERS.clear();
			state.cooldownsDisabled = cooldownsBefore;
			data.aura = null;
			data.borrowed = null;
			data.branches.remove(AuraType.MAGE);
			log("elemtest done");
		}
	}

	private static String strongShare(List<Ability> pool, double pity) {
		int strong = 0, n = 20000;
		for (int i = 0; i < n; i++) if (Elementalist.STRONG_FOR_TEST.contains(Elementalist.devPick(pool, pity))) strong++;
		return fmt(100.0 * strong / n);
	}

	private static Zombie zombie(ServerLevel level, double x, double y, double z, List<Entity> spawned) {
		Zombie e = new Zombie(EntityType.ZOMBIE, level);
		e.moveTo(x, y, z, 90, 0);
		e.setNoAi(true);
		level.addFreshEntity(e);
		spawned.add(e);
		return e;
	}

	private static String fmt(double v) {
		return String.format(java.util.Locale.ROOT, "%.2f", v);
	}

	private static int staffLook(ServerPlayer p) {
		var cmd = p.getMainHandItem().get(net.minecraft.core.component.DataComponents.CUSTOM_MODEL_DATA);
		return cmd == null ? 0 : cmd.value();
	}

	private static void log(String what) {
		AuraPoints.LOGGER.info("[elemtest] {}", what);
	}
}
