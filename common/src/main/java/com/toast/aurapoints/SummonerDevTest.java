package com.toast.aurapoints;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.toast.aurapoints.ability.AuraAbilities;
import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.ability.Branch;
import com.toast.aurapoints.ability.Mage;
import com.toast.aurapoints.ability.Summoner;
import com.toast.aurapoints.ability.Ultimates;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.data.AuraPlayerData;
import com.toast.aurapoints.data.AuraState;
import com.toast.aurapoints.shim.neoforge.common.util.FakePlayerFactory;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * DEV ONLY (aurapoints.devtest): /auradev summoner - the Mage's Summoner branch (5.84.0) on a fake player and real mobs:
 * kit and staff look, caps (small, big, total with raised), the price plus one, upkeep without a regen pause, heal
 * falloff and its reset, who minions may harm, raising (normal health, bosses and wardens never), the Ritual's minimum
 * and its Giant, 0 mana crumbling everything, leftovers, Theft, leaving the branch. Logs [summontest] lines with "(must be X)".
 */
final class SummonerDevTest {

	private SummonerDevTest() {
	}

	private static final UUID MAGE = UUID.fromString("5d1e3c1a-0000-4000-8000-00000000c0c0");

	static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("auradev").then(Commands.literal("summoner").executes(ctx -> {
			run(ctx.getSource().getServer());
			return 1;
		})));
		// client playtest: summon one of a kind in front of you (zombie|skeleton|spider|brute), and show the picker
		dispatcher.register(Commands.literal("auradev").then(Commands.literal("summonkind")
				.then(Commands.argument("kind", com.mojang.brigadier.arguments.StringArgumentType.word()).executes(ctx -> {
					ServerPlayer p = ctx.getSource().getPlayerOrException();
					String k = com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "kind");
					Mage.devSetMana(p, 999);
					if (k.equals("brute")) return Summoner.devSummon(p, true, p.getServer().getTickCount()) ? 1 : 0;
					Summoner.devSetKind(p, Summoner.Kind.valueOf(k.toUpperCase(java.util.Locale.ROOT)));
					return Summoner.devSummon(p, false, p.getServer().getTickCount()) ? 1 : 0;
				}))));
		dispatcher.register(Commands.literal("auradev").then(Commands.literal("summonpick").executes(ctx -> {
			Summoner.devScroll(ctx.getSource().getPlayerOrException());
			return 1;
		})));
		// client playtest: makes YOU a Summoner with the Bone Staff and full mana
		dispatcher.register(Commands.literal("auradev").then(Commands.literal("summonme").executes(ctx -> {
			ServerPlayer p = ctx.getSource().getPlayerOrException();
			AuraPlayerData d = AuraState.get(p.getServer()).getOrCreate(p.getUUID());
			setup(p, d);
			Mage.devSetMana(p, 999);
			com.toast.aurapoints.network.NetworkHandler.syncOwned(p, d);
			com.toast.aurapoints.network.NetworkHandler.syncAura(p, d);
			return 1;
		})));
	}

	private static void setup(ServerPlayer c, AuraPlayerData data) {
		data.aura = AuraType.MAGE;
		data.mastery.put(AuraType.MAGE, Math.max(AuraConfig.BRANCH_MASTERY_REQUIRED, 5));
		data.branches.put(AuraType.MAGE, Branch.SUMMONER);
		data.owned.addAll(Branch.SUMMONER.abilities());
		data.awakened.add(AuraType.MAGE);
		data.mageLevel = Math.max(1, data.mageLevel);
		data.mageWandGiven = true;
		c.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(AuraPoints.APPRENTICE_WAND.get()));
		long now = c.getServer().getTickCount();
		Mage.tickPassives(c, data, now - now % 20 + 27);
	}

	private static void run(MinecraftServer server) {
		ServerLevel level = server.overworld();
		ServerPlayer c = FakePlayerFactory.get(level, new GameProfile(MAGE, "Summoner"));
		var spawn = level.getSharedSpawnPos();
		double sx = spawn.getX() + 0.5, sy = Math.min(level.getMaxBuildHeight() - 20, spawn.getY() + 60), sz = spawn.getZ() + 0.5;
		c.moveTo(sx, sy, sz, -90, 0);
		AuraState state = AuraState.get(server);
		AuraPlayerData data = state.getOrCreate(c.getUUID());
		boolean cooldownsBefore = state.cooldownsDisabled;
		state.cooldownsDisabled = false;
		List<Entity> spawned = new ArrayList<>();
		Summoner.TEST_PLAYERS.put(c.getUUID(), c);
		try {
			data.mageMana = -1;
			setup(c, data);
			// the biggest pool, so the test's 200 mana fit (a level-1 pool holds MAGE_MANA_BASE)
			data.mageLevel = Math.max(1, AuraConfig.MAGE_LEVEL_MAX);
			long now = server.getTickCount();

			// ---- the kit and the staff
			log("branch " + Branch.current(data) + ", keys " + AuraType.MAGE.keySlots(Branch.SUMMONER) + ", ult " + Ultimates.of(AuraType.MAGE, Branch.SUMMONER)
					+ ", Soul Bolt " + AuraAbilities.hasAbility(data, Ability.SOUL_BOLT) + ", Arcane Bolt " + AuraAbilities.hasAbility(data, Ability.ARCANE_BOLT)
					+ " (must be SUMMONER, [POUNCE, BONE_WARD, RAISE], SOUL_RITUAL, true, false)");
			log("staff look " + staffLook(c) + " (must be " + Mage.staffLook(Branch.SUMMONER) + " = 7), name '" + c.getMainHandItem().getHoverName().getString() + "'");

			// ---- caps: 3 small, 1 big; each small costs SMALL_COST
			Mage.devSetMana(c, 200);
			double m0 = Mage.mana(c);
			Summoner.devSetKind(c, Summoner.Kind.ZOMBIE);
			boolean s1 = Summoner.devSummon(c, false, now);
			double m1 = Mage.mana(c);
			Summoner.devSetKind(c, Summoner.Kind.SKELETON);
			boolean s2 = Summoner.devSummon(c, false, now);
			Summoner.devSetKind(c, Summoner.Kind.SPIDER);
			boolean s3 = Summoner.devSummon(c, false, now);
			boolean s4 = Summoner.devSummon(c, false, now);
			log("small summons " + s1 + " " + s2 + " " + s3 + ", a 4th " + s4 + ", small out " + Summoner.devCount(c, "SMALL") + ", cost " + fmt(m0 - m1)
					+ " (must be true true true, false, 3, " + fmt(AuraConfig.MAGE_SUMMON_SMALL_COST) + ")");
			boolean b1 = Summoner.devSummon(c, true, now);
			boolean b2 = Summoner.devSummon(c, true, now);
			Mob brute = null;
			for (Mob m : Summoner.devMinions(c)) if (m.getType() == AuraPoints.SUMMON_BRUTE.get()) brute = m;
			log("brute " + b1 + ", a 2nd " + b2 + ", its health " + (brute == null ? "-" : fmt(brute.getMaxHealth())) + " (must be true, false, " + fmt(AuraConfig.MAGE_SUMMON_BRUTE_HEALTH) + ")");
			List<Mob> army = Summoner.devMinions(c);
			boolean typesOk = army.size() == 4 && army.get(0).getType() == AuraPoints.SUMMON_ZOMBIE.get() && army.get(1).getType() == AuraPoints.SUMMON_SKELETON.get()
					&& army.get(2).getType() == AuraPoints.SUMMON_SPIDER.get() && !army.get(1).getMainHandItem().isEmpty();
			log("army types zombie/skeleton (with bow)/spider/brute " + typesOk + ", all tagged " + army.stream().allMatch(m -> m.getTags().contains(Summoner.TAG))
					+ ", minion " + Summoner.isMinion(army.get(0)) + " (must be true, true, true)");

			// ---- sneak + empty hand on your own minion dismisses it (no mana change); with the staff in hand or not sneaking: nothing
			{
				Mob spider = army.get(2);
				double before = Mage.mana(c);
				c.setShiftKeyDown(false);
				c.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
				boolean standing = Summoner.dismiss(c, spider);
				c.setShiftKeyDown(true);
				c.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(AuraPoints.APPRENTICE_WAND.get()));
				boolean withStaff = Summoner.dismiss(c, spider);
				c.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
				ServerPlayer other = FakePlayerFactory.get(level, new GameProfile(java.util.UUID.nameUUIDFromBytes("summontest-other".getBytes()), "Other"));
				other.setShiftKeyDown(true);
				boolean stranger = Summoner.dismiss(other, spider);
				boolean own = Summoner.dismiss(c, spider);
				c.setShiftKeyDown(false);
				c.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(AuraPoints.APPRENTICE_WAND.get()));
				log("dismiss: standing " + standing + ", with the staff " + withStaff + ", someone else's " + stranger + ", own " + own
						+ ", gone " + !spider.isAlive() + ", army " + Summoner.devMinions(c).size() + ", mana kept " + (Mage.mana(c) == before)
						+ " (must be false, false, false, true, true, 3, true)");
				Summoner.devSetKind(c, Summoner.Kind.SPIDER);
				Summoner.devSummon(c, false, now);
			}

			// ---- the price plus one: a raise that would leave 0 mana is refused
			Mob first = army.get(0);
			first.discard();
			Summoner.devTick(server);
			Mage.devSetMana(c, AuraConfig.MAGE_SUMMON_SMALL_COST);
			Summoner.devSetKind(c, Summoner.Kind.ZOMBIE);
			boolean exact = Summoner.devSummon(c, false, now);
			log("summon with exactly its price " + exact + ", small out " + Summoner.devCount(c, "SMALL") + " (must be false, 2)");

			// ---- upkeep never pauses regen
			Mage.devSetMana(c, 30);
			Mage.devForgetSpend(c);
			double before = Mage.mana(c);
			double left = Mage.upkeep(c, 1.0);
			Mage.tickPassives(c, data, now + 1);
			double after = Mage.mana(c);
			log("upkeep 1.0: " + fmt(before) + " -> " + fmt(left) + ", regen right after " + (after > left) + " (must be 29.00, true)");

			// ---- heal falloff on one minion, and its reset
			Mage.devSetMana(c, 200);
			Mob z = Summoner.devMinions(c).get(0);
			StringBuilder gains = new StringBuilder();
			for (int i = 0; i < 6; i++) {
				z.setHealth(1f);
				float h0 = z.getHealth();
				Summoner.devHeal(c, z, now + i);
				gains.append(fmt(z.getHealth() - h0)).append(i < 5 ? " " : "");
			}
			float a = AuraConfig.MAGE_SUMMON_HEAL_AMOUNT;
			log("heals in a row: " + gains + " (must be " + fmt(a) + " " + fmt(a * AuraConfig.MAGE_SUMMON_HEAL_STEP_2) + " " + fmt(a * AuraConfig.MAGE_SUMMON_HEAL_STEP_3) + " "
					+ fmt(a * AuraConfig.MAGE_SUMMON_HEAL_STEP_4) + " " + fmt(a * AuraConfig.MAGE_SUMMON_HEAL_FLOOR) + " " + fmt(a * AuraConfig.MAGE_SUMMON_HEAL_FLOOR) + ")");
			z.setHealth(1f);
			Summoner.devHeal(c, z, now + 6 + AuraConfig.MAGE_SUMMON_HEAL_RESET_TICKS + 1);
			log("heal after a pause " + fmt(z.getHealth() - 1f) + " (must be " + fmt(a) + ")");

			// ---- who they may harm
			Zombie wild = zombie(level, sx + 4, sy, sz, spawned);
			Villager villager = new Villager(EntityType.VILLAGER, level);
			villager.moveTo(sx + 5, sy, sz);
			villager.setNoAi(true);
			level.addFreshEntity(villager);
			spawned.add(villager);
			Wolf wolf = new Wolf(EntityType.WOLF, level);
			wolf.moveTo(sx + 6, sy, sz);
			wolf.setNoAi(true);
			level.addFreshEntity(wolf);
			spawned.add(wolf);
			wolf.tame(c);
			var npc = AuraPoints.ARENA_NPC.get().create(level);
			npc.moveTo(sx + 7, sy, sz);
			log("may harm an arena NPC " + Summoner.mayHarm(c, npc) + " (must be false)");
			log("may harm: zombie " + Summoner.mayHarm(c, wild) + ", villager " + Summoner.mayHarm(c, villager) + ", tamed wolf " + Summoner.mayHarm(c, wolf)
					+ ", own minion " + Summoner.mayHarm(c, z) + ", yourself " + Summoner.mayHarm(c, c) + " (must be true, false, false, false, false)");
			log("minion takes a villager as target: " + !Summoner.refusesTarget(z, villager) + ", the zombie " + !Summoner.refusesTarget(z, wild) + " (must be false, true)");
			float hit = Summoner.onIncoming(z, level.damageSources().playerAttack(c), 4f);
			float bite = Summoner.onIncoming(villager, level.damageSources().mobAttack(z), 4f);
			log("owner hits own minion " + fmt(hit) + ", minion bites a villager " + fmt(bite) + " (must be -1.00, -1.00)");

			// ---- orders: Defend takes what the owner hit, Follow only what is right at you
			Summoner.onIncoming(wild, level.damageSources().playerAttack(c), 1f);
			Summoner.devSetMode(c, Summoner.Mode.DEFEND);
			var defend = Summoner.devWanted(c, z);
			// Follow (5.84.4): only a mob right at the owner (FOLLOW_RANGE), a far one is left alone
			Summoner.devSetMode(c, Summoner.Mode.FOLLOW);
			z.setTarget(null);
			wild.teleportTo(c.getX() + 10, c.getY(), c.getZ());
			var followFar = Summoner.devWanted(c, z);
			wild.teleportTo(c.getX() + 2, c.getY(), c.getZ());
			var followNear = Summoner.devWanted(c, z);
			Summoner.devSetMode(c, Summoner.Mode.DEFEND);
			wild.teleportTo(sx + 4, sy, sz);
			log("Defend after the owner hit the zombie: " + (defend == wild) + ", Follow far: " + (followFar == null) + ", Follow close: " + (followNear == wild)
					+ " (must be true, true, true)");

			// ---- the owner teleports 15 blocks (less than TELEPORT_RANGE): the army comes along at once (5.84.6)
			Summoner.devTick(server);
			double ox = c.getX(), oy = c.getY(), oz = c.getZ();
			c.teleportTo(ox + 15, oy, oz);
			Summoner.devTick(server);
			double stayed = 0;
			for (Mob m : Summoner.devMinions(c)) stayed = Math.max(stayed, m.distanceTo(c));
			c.teleportTo(ox, oy, oz);
			Summoner.devTick(server);
			log("after a 15 block teleport the farthest minion is " + (stayed < 6) + " within 6 (must be true)");

			// ---- raising: normal health, raised count toward the total, bosses/warden never
			Mage.devSetMana(c, 200);
			Zombie corpse = zombie(level, sx + 3, sy, sz + 2, spawned);
			corpse.kill();
			boolean raised = Summoner.devRaise(c, corpse, now);
			Mob risen = null;
			for (Mob m : Summoner.devMinions(c)) if (m.getType() == EntityType.ZOMBIE) risen = m;
			if (risen != null) spawned.add(risen);
			log("raise a killed zombie " + raised + ", its max health " + (risen == null ? "-" : fmt(risen.getMaxHealth())) + ", tagged " + (risen != null && risen.getTags().contains(Summoner.TAG))
					+ " (must be true, 20.00, true)");
			Mob warden = (Mob) EntityType.WARDEN.create(level);
			warden.moveTo(sx, sy, sz + 4);
			log("raise a warden " + Summoner.devRaise(c, warden, now) + " (must be false)");
			warden.discard();
			int raisedOk = 0;
			for (int i = 0; i < 6; i++) {
				Zombie zz = zombie(level, sx - 2 - i, sy, sz + 2, spawned);
				zz.kill();
				if (Summoner.devRaise(c, zz, now)) raisedOk++;
			}
			log("raised more " + raisedOk + ", army " + Summoner.devCount(c, null) + " (must be " + (AuraConfig.MAGE_SUMMON_TOTAL_MAX - 3 - 1) + ", " + AuraConfig.MAGE_SUMMON_TOTAL_MAX + ")");
			for (Mob m : Summoner.devMinions(c)) spawned.add(m);

			// ---- leftovers: a tagged mob no army holds goes
			Zombie stray = zombie(level, sx + 8, sy, sz, spawned);
			stray.addTag(Summoner.TAG);
			log("tagged stray is a leftover " + Summoner.isLeftover(stray) + ", a live minion " + Summoner.isLeftover(z) + " (must be true, false)");

			// ---- Theft can't take Summoner spells
			log("stealable Raise " + com.toast.aurapoints.ability.BlackMage.devStealableBy(c, Ability.RAISE) + " (must be false)");

			// ---- the Ritual: all minions go, a Giant comes
			Mage.devSetMana(c, 200);
			Mage.devReady(c);
			boolean rit = Summoner.devRitual(c, now);
			int afterRit = Summoner.devCount(c, null);
			for (int t = 0; t <= AuraConfig.MAGE_SUMMON_RITUAL_TICKS + 1; t++) Summoner.devTick(server);
			int giants = Summoner.devCount(c, "GIANT");
			Mob giant = null;
			for (Mob m : Summoner.devMinions(c)) if (m.getType() == AuraPoints.SUMMON_GIANT.get()) giant = m;
			if (giant != null) spawned.add(giant);
			log("ritual " + rit + ", minions right after " + afterRit + ", giants after " + giants + ", giant health " + (giant == null ? "-" : fmt(giant.getMaxHealth()))
					+ " (must be true, 0, 1, more than " + fmt(AuraConfig.MAGE_SUMMON_GIANT_HEALTH) + ")");
			Summoner.devSetKind(c, Summoner.Kind.ZOMBIE);
			Summoner.devSummon(c, false, now);
			Mage.devReady(c);
			boolean rit2 = Summoner.devRitual(c, now);
			log("ritual with 1 minion " + rit2 + " (must be false)");

			// ---- 0 mana: a summoned minion's death takes the rest down too
			Summoner.devSetKind(c, Summoner.Kind.SPIDER);
			Summoner.devSummon(c, false, now);
			int beforeDeath = Summoner.devCount(c, null);
			Mage.devSetMana(c, 1);
			Mob victim = null;
			for (Mob m : Summoner.devMinions(c)) if (m.getType() == AuraPoints.SUMMON_SPIDER.get()) victim = m;
			if (victim != null) victim.kill();
			log("army " + beforeDeath + ", after a death at 1 mana " + Summoner.devCount(c, null) + ", mana " + fmt(Mage.mana(c)) + " (must be 3, 0, 0.00)");

			// ---- fence gates: a minion paths through a closed gate (vanilla can't), opens it and shuts it behind
			gates(level, sx, sy, sz, spawned);

			// ---- leaving the branch: the army goes
			Mage.devSetMana(c, 200);
			Summoner.devSummon(c, false, now);
			data.branchUsed.add(AuraType.MAGE);
			AuraCurrency.set(c, 1000);
			String picked = Branch.pick(c, Branch.WARDEN).getString();
			log("pick Warden: '" + picked + "', army left " + Summoner.devCount(c, null) + " (must be 0)");
		} catch (Exception ex) {
			AuraPoints.LOGGER.error("[summontest] failed", ex);
		} finally {
			Summoner.onLogout(c);
			for (Entity e : spawned) if (e != null) e.discard();
			Summoner.TEST_PLAYERS.clear();
			state.cooldownsDisabled = cooldownsBefore;
			data.aura = null;
			data.branches.remove(AuraType.MAGE);
			log("summontest done");
		}
	}

	private static void gates(ServerLevel level, double sx, double sy, double sz, List<Entity> spawned) {
		int bx = (int) Math.floor(sx) + 24, by = (int) Math.floor(sy), bz = (int) Math.floor(sz);
		java.util.Map<net.minecraft.core.BlockPos, net.minecraft.world.level.block.state.BlockState> was = new java.util.HashMap<>();
		java.util.function.BiConsumer<net.minecraft.core.BlockPos, net.minecraft.world.level.block.state.BlockState> put = (pos, st) -> {
			was.putIfAbsent(pos, level.getBlockState(pos));
			level.setBlock(pos, st, 2);
		};
		var gatePos = new net.minecraft.core.BlockPos(bx, by, bz);
		try {
			for (int dx = -3; dx <= 3; dx++) {
				for (int dz = -3; dz <= 3; dz++) put.accept(new net.minecraft.core.BlockPos(bx + dx, by - 1, bz + dz), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
				var pos = new net.minecraft.core.BlockPos(bx + dx, by, bz);
				put.accept(pos, dx == 0
						? net.minecraft.world.level.block.Blocks.OAK_FENCE_GATE.defaultBlockState().setValue(net.minecraft.world.level.block.FenceGateBlock.FACING, net.minecraft.core.Direction.SOUTH)
						: net.minecraft.world.level.block.Blocks.OAK_FENCE.defaultBlockState());
			}
			for (int dx = -3; dx <= 3; dx++) {
				var pos = new net.minecraft.core.BlockPos(bx + dx, by, bz);
				level.setBlock(pos, level.getBlockState(pos).updateShape(net.minecraft.core.Direction.EAST, level.getBlockState(pos.east()), level, pos, pos.east()), 2);
			}
			var target = new net.minecraft.core.BlockPos(bx, by, bz + 2);
			Mob minion = AuraPoints.SUMMON_ZOMBIE.get().create(level);
			minion.moveTo(bx + 0.5, by, bz - 0.5, 0, 0);
			level.addFreshEntity(minion);
			spawned.add(minion);
			Zombie plain = zombie(level, bx + 0.5, by, bz - 2.5, spawned);
			minion.setOnGround(true);
			plain.setOnGround(true);
			var path = minion.getNavigation().createPath(target, 0);
			var vanilla = plain.getNavigation().createPath(target, 0);
			log("path through a closed gate: minion " + (path != null && path.canReach()) + ", vanilla zombie " + (vanilla != null && vanilla.canReach()) + " (must be true, false)");
			boolean opened = false, shut = false;
			if (path != null) {
				minion.getNavigation().moveTo(path, 1.0);
				var goal = new com.toast.aurapoints.entity.MinionNavigation.OpenGate(minion);
				if (goal.canUse()) {
					goal.start();
					opened = level.getBlockState(gatePos).getValue(net.minecraft.world.level.block.FenceGateBlock.OPEN);
					minion.moveTo(bx + 0.5, by, bz + 2.5, 0, 0);
					plain.moveTo(bx + 0.5, by, bz - 2.5, 0, 0);
					goal.stop();
					shut = !level.getBlockState(gatePos).getValue(net.minecraft.world.level.block.FenceGateBlock.OPEN);
				}
			}
			log("gate opened on the way " + opened + ", shut behind " + shut + " (must be true, true)");
		} finally {
			for (var e : was.entrySet()) level.setBlock(e.getKey(), e.getValue(), 2);
		}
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
		AuraPoints.LOGGER.info("[summontest] {}", what);
	}
}
