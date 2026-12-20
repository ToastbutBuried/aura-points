package com.toast.aurapoints;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.toast.aurapoints.ability.AuraAbilities;
import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.ability.BlackMage;
import com.toast.aurapoints.ability.Branch;
import com.toast.aurapoints.ability.Mage;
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
import net.minecraft.world.entity.monster.Skeleton;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * DEV ONLY (aurapoints.devtest): /auradev blackmage - the Mage's Black Mage branch (5.81.0) on fake players and real
 * mobs: the kit and staff look, Hex Bolt (no healing), Drain Life, Cheat Death, Swap, Phase (walls, bedrock), Ghost (no
 * collision, push-out, flight restored), Corruption and each curse, Theft (steal, cast once without cooldown, mob moves,
 * bound spells), the Forbidden Rite and branch switches. Logs [blacktest] lines with "(must be X)". /auradev
 * blackmageshow plays the branch on you (aura-playtest).
 */
final class BlackMageDevTest {

	private BlackMageDevTest() {
	}

	private static final UUID MAGE = UUID.fromString("5d1e3c1a-0000-4000-8000-00000000b1a1");
	private static final UUID MARK = UUID.fromString("5d1e3c1a-0000-4000-8000-00000000b1a2");

	static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("auradev").then(Commands.literal("blackmage").executes(ctx -> {
			run(ctx.getSource().getServer());
			return 1;
		})));
		dispatcher.register(Commands.literal("auradev").then(Commands.literal("blackmageshow").executes(ctx -> show(ctx.getSource()))));
	}

	/**
	 * /auradev blackmageshow (aura-playtest): makes you a Black Mage (Mastery V, staff in hand, mana free) with three still
	 * zombies ahead behind a stone wall gap, then plays the kit on you. Ticks: Hex Bolt 20, Drain 50-110, Swap 140, Phase
	 * through the wall 180, Cheat Death armed + a killing blow 220, mark 260, the
	 * marked zombie hits you 275 (stolen: the snatch), cast it 290, Forbidden Rite 330, a curse 370.
	 */
	private static int show(CommandSourceStack src) {
		ServerPlayer p = src.getPlayer();
		if (p == null) return 0;
		MinecraftServer server = src.getServer();
		AuraState state = AuraState.get(server);
		AuraPlayerData data = state.getOrCreate(p.getUUID());
		data.aura = AuraType.MAGE;
		data.mastery.put(AuraType.MAGE, Math.max(AuraConfig.BRANCH_MASTERY_REQUIRED, 5));
		data.branches.remove(AuraType.MAGE);
		data.branchUsed.remove(AuraType.MAGE);
		data.awakened.add(AuraType.MAGE);
		data.mageWandGiven = true;
		state.setDirty();
		p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(AuraPoints.APPRENTICE_WAND.get()));
		AuraPoints.LOGGER.info("[blackshow] pick: {}", Branch.pick(p, Branch.BLACK_MAGE).getString());
		com.toast.aurapoints.network.NetworkHandler.syncAura(p, data);
		com.toast.aurapoints.network.NetworkHandler.syncOwned(p, data);
		ServerLevel level = p.serverLevel();
		Vec3 look = Vec3.directionFromRotation(0, p.getYRot()), side = new Vec3(-look.z, 0, look.x);
		List<Zombie> zs = new ArrayList<>();
		for (int i = -1; i <= 1; i++) {
			Zombie z = new Zombie(EntityType.ZOMBIE, level);
			Vec3 at = p.position().add(look.scale(7)).add(side.scale(i * 2.5));
			z.moveTo(at.x, p.getY(), at.z, p.getYRot() + 180, 0);
			z.setNoAi(true);
			z.setPersistenceRequired();
			level.addFreshEntity(z);
			zs.add(z);
		}
		// a thin wall between you and them, for the Phase
		BlockPos wall = BlockPos.containing(p.position().add(look.scale(3)));
		for (int s = -2; s <= 2; s++) for (int y = 0; y < 3; y++) {
			BlockPos at = BlockPos.containing(wall.getX() + side.x * s, wall.getY() + y, wall.getZ() + side.z * s);
			if (level.getBlockState(at).isAir()) level.setBlockAndUpdate(at, Blocks.STONE.defaultBlockState());
		}
		Zombie mid = zs.get(1);
		var later = (java.util.function.BiConsumer<Integer, Runnable>) (t, r) -> com.toast.aurapoints.ability.AuraFx.later(server, t, r);
		later.accept(20, () -> {
			p.lookAt(EntityAnchorArgument.Anchor.EYES, zs.get(0).position().add(0, 1, 0));
			BlackMage.devFireBolt(p, server.getTickCount());
			AuraPoints.LOGGER.info("[blackshow] hex bolt");
		});
		for (int t = 0; t <= 60; t++) {
			int k = t;
			later.accept(50 + t, () -> {
				p.lookAt(EntityAnchorArgument.Anchor.EYES, zs.get(2).position().add(0, 1, 0));
				if (!BlackMage.devDrainTick(p, k, server.getTickCount()) && k < 60) AuraPoints.LOGGER.info("[blackshow] drain stopped at {}", k);
				if (k == 60) BlackMage.devDrainEnd(p);
			});
		}
		later.accept(140, () -> {
			p.lookAt(EntityAnchorArgument.Anchor.EYES, mid.position().add(0, 1, 0));
			Mage.devReady(p);
			AuraPoints.LOGGER.info("[blackshow] swap {}", BlackMage.devSwap(p, server.getTickCount()));
		});
		later.accept(180, () -> {
			p.lookAt(EntityAnchorArgument.Anchor.EYES, p.getEyePosition().add(look.scale(-5)));
			Mage.devReady(p);
			AuraPoints.LOGGER.info("[blackshow] phase {}", BlackMage.devPhase(p, server.getTickCount()));
		});
		later.accept(220, () -> {
			Mage.devReady(p);
			AuraPoints.LOGGER.info("[blackshow] cheat death armed {}", BlackMage.devArm(p, server.getTickCount()));
			float left = BlackMage.cheatDeath(p, 999, level.damageSources().mobAttack(mid));
			AuraPoints.LOGGER.info("[blackshow] killing blow left {}", left);
		});
		later.accept(260, () -> {
			p.lookAt(EntityAnchorArgument.Anchor.EYES, mid.position().add(0, 1, 0));
			Mage.devReady(p);
			AuraPoints.LOGGER.info("[blackshow] mark {} -> {}", BlackMage.devTheftPress(p, server.getTickCount()), BlackMage.devMarked(p));
		});
		// the marked zombie hits you: its strike is stolen (the snatch)
		later.accept(275, () -> {
			mid.doHurtTarget(p);
			AuraPoints.LOGGER.info("[blackshow] stolen {}", BlackMage.devStolen(p));
		});
		later.accept(290, () -> {
			p.lookAt(EntityAnchorArgument.Anchor.EYES, zs.get(0).position().add(0, 1, 0));
			Mage.devReady(p);
			AuraPoints.LOGGER.info("[blackshow] stolen cast {}", BlackMage.devTheftPress(p, server.getTickCount()));
		});
		later.accept(330, () -> AuraPoints.LOGGER.info("[blackshow] rite {}", BlackMage.devRite(p, server.getTickCount())));
		later.accept(370, () -> {
			BlackMage.devForceCurse("BLACKOUT");
			BlackMage.devCorrupt(p, AuraConfig.MAGE_BLACK_CORRUPTION_MAX * 4, server.getTickCount());
			AuraPoints.LOGGER.info("[blackshow] curse {}", BlackMage.devLastCurse(p));
		});
		return 1;
	}

	private static void run(MinecraftServer server) {
		ServerLevel level = server.overworld();
		ServerPlayer c = FakePlayerFactory.get(level, new GameProfile(MAGE, "BlackMage"));
		ServerPlayer m = FakePlayerFactory.get(level, new GameProfile(MARK, "BlackMark"));
		var spawn = level.getSharedSpawnPos();
		// high above spawn: clean air for the walls
		double sx = spawn.getX() + 0.5, sy = Math.min(level.getMaxBuildHeight() - 20, spawn.getY() + 60), sz = spawn.getZ() + 0.5;
		c.moveTo(sx, sy, sz, -90, 0);
		m.moveTo(sx, sy, sz + 3, -90, 0);
		AuraState state = AuraState.get(server);
		AuraPlayerData data = state.getOrCreate(c.getUUID());
		AuraPlayerData mdata = state.getOrCreate(m.getUUID());
		boolean cooldownsBefore = state.cooldownsDisabled;
		state.cooldownsDisabled = false;
		List<Entity> spawned = new ArrayList<>();
		List<BlockPos> placed = new ArrayList<>();
		for (ServerPlayer f : new ServerPlayer[]{c, m}) BlackMage.TEST_PLAYERS.put(f.getUUID(), f);
		try {
			data.aura = AuraType.MAGE;
			data.mastery.put(AuraType.MAGE, Math.max(AuraConfig.BRANCH_MASTERY_REQUIRED, 5));
			data.branches.put(AuraType.MAGE, Branch.BLACK_MAGE);
			data.owned.addAll(Branch.BLACK_MAGE.abilities());
			data.awakened.add(AuraType.MAGE);
			data.mageLevel = 1;
			data.mageMana = -1;
			data.mageWandGiven = true;
			mdata.aura = AuraType.FIRE;
			c.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(AuraPoints.APPRENTICE_WAND.get()));
			long now = server.getTickCount();

			// ---- the kit and the staff
			log("branch " + Branch.current(data) + ", has Theft " + AuraAbilities.hasAbility(data, Ability.THEFT) + ", Arcane Orb "
					+ AuraAbilities.hasAbility(data, Ability.ARCANE_ORB) + ", keys " + AuraType.MAGE.keySlots(Branch.BLACK_MAGE) + ", ult "
					+ Ultimates.of(AuraType.MAGE, Branch.BLACK_MAGE) + " (must be BLACK_MAGE, true, false, [NO_CLIP, CHEAT_DEATH, THEFT], FORBIDDEN_RITE)");
			Mage.tickPassives(c, data, now - now % 20 + 27);
			log("staff look " + staffLook(c) + " (must be " + Mage.staffLook(Branch.BLACK_MAGE) + " = 5)");

			// ---- Hex Bolt: damage, and the target heals nothing until the hex runs out
			Zombie z = zombie(level, sx + 5, sy, sz, spawned);
			c.lookAt(EntityAnchorArgument.Anchor.EYES, z.position().add(0, 1, 0));
			Mage.devSetMana(c, 100);
			BlackMage.devFireBolt(c, now);
			float lost = z.getMaxHealth() - z.getHealth();
			z.heal(4);
			log("hex: zombie lost " + fmt(lost) + ", hexed " + BlackMage.hexed(z) + ", healed while hexed " + fmt(z.getMaxHealth() - z.getHealth() - lost)
					+ " (must be " + vs(z, AuraConfig.MAGE_BLACK_HEX_DAMAGE) + ", true, -0.00 or 0.00)");
			log("corruption after a hex " + fmt(BlackMage.corruption(c)) + " (must be " + fmt(AuraConfig.MAGE_BLACK_CORRUPTION_HEX) + ")");
			// a second bolt the zombie's hit immunity eats: mana yes, Corruption no (5.81.1)
			Mage.devReady(c);
			BlackMage.devFireBolt(c, now);
			log("hex into hit immunity: corruption " + fmt(BlackMage.corruption(c)) + " (must be " + fmt(AuraConfig.MAGE_BLACK_CORRUPTION_HEX) + ")");
			BlackMage.devRespawn(c);
			BlackMage.devHex(z, now - 100000);
			z.heal(4);
			log("hex over: hexed " + BlackMage.hexed(z) + ", healed " + (z.getHealth() > z.getMaxHealth() - lost) + " (must be false, true)");

			// ---- Drain Life: a pulse hurts the target and heals the mage
			fresh(z);
			c.setHealth(10);
			Mage.devSetMana(c, 100);
			double full = Mage.mana(c);
			int pulse = Math.max(1, AuraConfig.MAGE_BLACK_DRAIN_PULSE_TICKS);
			boolean draining = true;
			for (int t = 0; t <= pulse && draining; t++) draining = BlackMage.devDrainTick(c, t, now + t);
			float dl = z.getMaxHealth() - z.getHealth();
			log("drain: still on " + draining + ", zombie lost " + fmt(dl) + ", mage healed " + fmt(c.getHealth() - 10) + ", mana used " + fmt(full - Mage.mana(c))
					+ " (must be true, " + vs(z, AuraConfig.MAGE_BLACK_DRAIN_DAMAGE) + ", at least the same (heal bonuses), about " + fmt(AuraConfig.MAGE_BLACK_DRAIN_MANA * (pulse + 1)) + ")");
			BlackMage.devDrainEnd(c);
			z.teleportTo(sx + AuraConfig.MAGE_BLACK_DRAIN_RANGE + 6, sy, sz);
			log("drain out of range: on " + BlackMage.devDrainTick(c, 1, now + 30) + " (must be false)");
			BlackMage.devDrainEnd(c);
			c.setHealth(c.getMaxHealth());

			// ---- Cheat Death: a killing blow in the window misses; not twice; never the void; small hits pass
			z.teleportTo(sx + 4, sy, sz);
			Mage.devSetMana(c, 100);
			Mage.devReady(c);
			double beforeCheat = Mage.mana(c); // now, not from the start: the mage may have levelled up
			boolean armed = BlackMage.devArm(c, now);
			float small = BlackMage.cheatDeath(c, 2, level.damageSources().mobAttack(z));
			Vec3 before = c.position();
			float left = BlackMage.cheatDeath(c, 100, level.damageSources().mobAttack(z));
			Vec3 zToMe = c.position().subtract(z.position());
			Vec3 zFacing = Vec3.directionFromRotation(0, z.getYRot());
			log("cheat death: armed " + armed + ", mana " + fmt(Mage.mana(c)) + ", small hit " + fmt(small) + ", killing blow " + fmt(left) + ", health " + fmt(c.getHealth())
					+ ", moved " + (c.position().distanceTo(before) > 1) + ", behind the zombie " + (zToMe.dot(zFacing) < 0)
					+ " (must be true, " + fmt(beforeCheat - AuraConfig.MAGE_BLACK_CHEAT_COST) + ", 2.00, 0.00, " + fmt(AuraConfig.MAGE_BLACK_CHEAT_HEALTH) + ", true, true)");
			log("again at once: armed " + BlackMage.devArm(c, now + 1) + ", blow " + fmt(BlackMage.cheatDeath(c, 100, level.damageSources().mobAttack(z))) + " (must be false, 100.00)");
			BlackMage.devRespawn(c);
			c.setHealth(c.getMaxHealth());
			BlackMage.devArm(c, now + 2);
			log("the void: " + fmt(BlackMage.cheatDeath(c, 100, level.damageSources().fellOutOfWorld())) + ", window over: "
					+ fmt(blowAfter(c, level, z)) + " (must be 100.00, 100.00)");
			BlackMage.devRespawn(c);
			c.setHealth(c.getMaxHealth());

			// ---- Swap: places traded; a boss is refused
			c.moveTo(sx, sy, sz, -90, 0);
			z.teleportTo(sx + 6, sy, sz);
			c.lookAt(EntityAnchorArgument.Anchor.EYES, z.position().add(0, 1, 0));
			Mage.devSetMana(c, 100);
			boolean swapped = BlackMage.devSwap(c, now);
			log("swap " + swapped + ": mage at x+" + fmt(c.getX() - sx) + ", zombie at x+" + fmt(z.getX() - sx) + " (must be true, 6.00, 0.00)");

			// ---- Phase: through a 2-thick wall; not through bedrock; not through a thick one
			c.moveTo(sx, sy, sz, -90, 0);
			c.setYRot(-90);
			c.setXRot(0);
			z.teleportTo(sx, sy - 10, sz);
			wall(level, sx + 2, sy, sz, 2, Blocks.STONE.defaultBlockState(), placed);
			Mage.devSetMana(c, 100);
			Mage.devReady(c);
			double beforePhase = Mage.mana(c);
			boolean phased = BlackMage.devPhase(c, now);
			log("phase " + phased + ": mage at x+" + fmt(c.getX() - sx) + ", free " + level.noCollision(c, c.getBoundingBox()) + ", mana " + fmt(Mage.mana(c))
					+ " (must be true, past 4.00, true, " + fmt(beforePhase - AuraConfig.MAGE_BLACK_PHASE_COST) + ")");
			c.moveTo(sx, sy, sz, -90, 0);
			wall(level, sx + 2, sy, sz, 2, Blocks.BEDROCK.defaultBlockState(), placed);
			log("bedrock: spot " + BlackMage.devPhaseSpot(c, c.position(), new Vec3(1, 0, 0)) + " (must be null)");
			wall(level, sx + 2, sy, sz, (int) AuraConfig.MAGE_BLACK_PHASE_DEPTH + 2, Blocks.STONE.defaultBlockState(), placed);
			log("too thick: spot " + BlackMage.devPhaseSpot(c, c.position(), new Vec3(1, 0, 0)) + " (must be null)");
			log("open air: spot " + BlackMage.devPhaseSpot(c, c.position().add(0, 0, 6), new Vec3(1, 0, 0)) + " (must be null)");

			for (BlockPos pos : placed) level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
			placed.clear();
			wall(level, sx + 2, sy, sz, 2, Blocks.STONE.defaultBlockState(), placed);

			// ---- Ghost: held key 1; no collision, flight, pushed out of the wall at the end
			c.moveTo(sx, sy, sz, -90, 0);
			Mage.devSetMana(c, 100);
			Mage.devReady(c);
			boolean gp = BlackMage.devNoClipPress(c, now);
			for (int t = 1; t <= Math.max(1, AuraConfig.MAGE_BLACK_NOCLIP_HOLD_TICKS) + 1; t++) BlackMage.devTickAll(server, now + t);
			log("ghost: press " + gp + ", on " + BlackMage.devGhost(c) + ", ghosted " + BlackMage.ghosted(c) + ", noPhysics " + c.noPhysics + ", flying "
					+ c.getAbilities().flying + ", busy " + BlackMage.devBusy(c) + " (must be true, true, true, true, true, true)");
			c.moveTo(sx + 3.5, sy, sz, -90, 0);
			BlackMage.devTickAll(server, now + 20);
			log("inside stone: allowed, at x+" + fmt(c.getX() - sx) + " (must be 3.50)");
			BlockPos bed = BlockPos.containing(sx - 3, sy, sz);
			for (int y = 0; y < 2; y++) set(level, bed.above(y), Blocks.BEDROCK.defaultBlockState(), placed);
			c.moveTo(bed.getX() + 0.5, sy, sz, -90, 0);
			BlackMage.devTickAll(server, now + 21);
			log("into bedrock: snapped back to x+" + fmt(c.getX() - sx) + " (must be 3.50)");
			BlackMage.noClipRelease(c, now + 22);
			log("released inside stone: on " + BlackMage.devGhost(c) + ", pushed out " + level.noCollision(c, c.getBoundingBox()) + ", flying "
					+ c.getAbilities().flying + ", mayfly " + c.getAbilities().mayfly + ", noPhysics " + c.noPhysics + " (must be false, true, false, false, false)");
			Mage.devReady(c);
			BlackMage.devNoClipPress(c, now + 23);
			for (int t = 1; t <= Math.max(1, AuraConfig.MAGE_BLACK_NOCLIP_HOLD_TICKS) + 1; t++) BlackMage.devTickAll(server, now + 23 + t);
			log("ghost again inside the lockout: on " + BlackMage.devGhost(c) + " (must be false)");
			BlackMage.noClipRelease(c, now + 40);

			for (BlockPos pos : placed) level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
			placed.clear();

			// ---- Corruption: fills, decays, curses; nothing with cooldowns off
			BlackMage.devRespawn(c);
			BlackMage.devCorrupt(c, 30, now);
			BlackMage.devTickAll(server, now + 10);
			double held = BlackMage.corruption(c);
			BlackMage.devTickAll(server, 10 * ((now + AuraConfig.MAGE_BLACK_CORRUPTION_DECAY_DELAY_TICKS) / 10 + 2));
			log("corruption 30: held " + fmt(held) + ", after the delay " + fmt(BlackMage.corruption(c)) + " (must be 30.00, below 30.00)");
			state.cooldownsDisabled = true;
			BlackMage.devCorrupt(c, 30, now);
			double off = BlackMage.corruption(c);
			state.cooldownsDisabled = false;
			log("cooldowns off: still " + fmt(off) + " (must be " + fmt(BlackMage.corruption(c)) + ")");
			Mage.devSetMana(c, 80);
			BlackMage.devForceCurse("MANA_VOID");
			BlackMage.devCorrupt(c, AuraConfig.MAGE_BLACK_CORRUPTION_MAX, now);
			log("full: curse " + BlackMage.devLastCurse(c) + ", mana " + fmt(Mage.mana(c)) + ", meter " + fmt(BlackMage.corruption(c)) + " (must be MANA_VOID, 0.00, 0.00)");
			BlackMage.devForceCurse("RECOIL");
			BlackMage.devCorrupt(c, AuraConfig.MAGE_BLACK_CORRUPTION_MAX, now);
			c.moveTo(sx, sy, sz, -90, 0);
			z.teleportTo(sx + 5, sy, sz);
			fresh(z);
			c.lookAt(EntityAnchorArgument.Anchor.EYES, z.position().add(0, 1, 0));
			Mage.devSetMana(c, 100);
			BlackMage.devFakeHurt = true;
			BlackMage.devSelfHurt = 0;
			BlackMage.devFireBolt(c, now + 1);
			log("recoil: pending " + BlackMage.devRecoilPending(c) + ", zombie lost " + fmt(z.getMaxHealth() - z.getHealth()) + ", mage took " + fmt(BlackMage.devSelfHurt)
					+ " (must be false, 0.00, " + fmt(Math.min(AuraConfig.MAGE_BLACK_HEX_DAMAGE, c.getHealth() - 1)) + ")");
			BlackMage.devForceCurse("BLOOD_PRICE");
			BlackMage.devSelfHurt = 0;
			c.setHealth(3);
			BlackMage.devCorrupt(c, AuraConfig.MAGE_BLACK_CORRUPTION_MAX, now);
			log("blood price at 3 health: took " + fmt(BlackMage.devSelfHurt) + " (must be " + (AuraConfig.MAGE_BLACK_CURSE_BLOOD_PRICE_LETHAL ? fmt(AuraConfig.MAGE_BLACK_CURSE_BLOOD_PRICE_DAMAGE) : "2.00") + ")");
			BlackMage.devFakeHurt = false;
			c.setHealth(c.getMaxHealth());
			BlackMage.devForceCurse("BLACKOUT");
			BlackMage.devCorrupt(c, AuraConfig.MAGE_BLACK_CORRUPTION_MAX, now);
			Mage.devReady(c);
			log("blackout: out " + BlackMage.devBlackedOut(c, now + 1) + ", key 2 press " + BlackMage.devBarrierPress(c, now + 1) + " (must be true, false)");
			BlackMage.devRespawn(c);

			// ---- Theft: mark a player; their next stealable ability is stolen; cast it once without its cooldown
			c.moveTo(sx, sy, sz, -90, 0);
			m.moveTo(sx + 5, sy, sz, 90, 0);
			c.lookAt(EntityAnchorArgument.Anchor.EYES, m.position().add(0, 1, 0));
			z.teleportTo(sx, sy - 10, sz);
			Mage.devSetMana(c, 100);
			Mage.devReady(c);
			double pool = Mage.mana(c);
			boolean marked = BlackMage.devMarkFrom(c, m, now);
			log("mark: " + marked + ", on " + BlackMage.devMarked(c) + ", holds " + BlackMage.devStolen(c) + ", mana " + fmt(Mage.mana(c))
					+ " (must be true, BlackMark, none, " + fmt(pool - AuraConfig.MAGE_BLACK_STEAL_COST) + ")");
			Mage.devReady(c);
			log("press while waiting: " + BlackMage.devTheftPress(c, now + 1) + " (must be false)");
			BlackMage.devNoteUsed(m, Ability.AEGIS);
			log("mark casts an Ultimate: holds " + BlackMage.devStolen(c) + ", still marked " + BlackMage.devMarked(c) + ", stealable War Cry "
					+ BlackMage.devStealable(Ability.WAR_CRY) + ", Fireball " + BlackMage.devStealable(Ability.FIREBALL) + ", Arcane Ray "
					+ BlackMage.devStealable(Ability.ARCANE_RAY) + " (must be none, BlackMark, false, true, true)");
			BlackMage.devNoteUsed(m, Ability.FIREBALL);
			log("mark casts Fireball: holds " + BlackMage.devStolen(c) + ", mark " + BlackMage.devMarked(c) + ", corruption " + fmt(BlackMage.corruption(c))
					+ " (must be Fireball, none, " + fmt(AuraConfig.MAGE_BLACK_CORRUPTION_STEAL) + ")");
			Mage.devReady(c);
			boolean cast = BlackMage.devTheftPress(c, now + 5);
			log("stolen cast: " + cast + ", holds " + BlackMage.devStolen(c) + ", Fireball on cooldown " + AuraAbilities.onCooldown(c, Ability.FIREBALL, now + 6)
					+ ", borrowed " + data.borrowed + " (must be true, none, false, FIREBALL)");
			BlackMage.devTickAll(server, now + 5 + 100);
			log("borrow over: borrowing " + BlackMage.devBorrowing(c) + ", borrowed " + data.borrowed + ", has Fireball " + AuraAbilities.hasAbility(data, Ability.FIREBALL)
					+ " (must be false, null, false)");
			Mage.devReady(c);
			BlackMage.devMarkFrom(c, m, now + 120);
			BlackMage.devTickAll(server, now + 121 + AuraConfig.MAGE_BLACK_STEAL_MARK_TICKS);
			log("mark runs out: on " + BlackMage.devMarked(c) + " (must be none)");

			// ---- Mage branch spells: only at full Mastery (MAGE_BLACK_STEAL_MAGE_MASTERY)
			int maxM = AuraConfig.MAGE_BLACK_STEAL_MAGE_MASTERY;
			data.mastery.put(AuraType.MAGE, maxM - 1);
			boolean low = BlackMage.devStealableBy(c, Ability.WAR_CRY);
			data.mastery.put(AuraType.MAGE, maxM);
			log("War Cry stealable below / at Mastery " + maxM + ": " + low + ", " + BlackMage.devStealableBy(c, Ability.WAR_CRY) + ", Time Skip "
					+ BlackMage.devStealableBy(c, Ability.TIME_SKIP) + ", Purify " + BlackMage.devStealableBy(c, Ability.PURIFY) + ", Black's own No-clip "
					+ BlackMage.devStealableBy(c, Ability.NO_CLIP) + ", an Ultimate " + BlackMage.devStealableBy(c, Ability.AEGIS) + " (must be false, true, true, true, false, false)");
			Mage.devSetMana(c, 100);
			Mage.devReady(c);
			BlackMage.devMarkFrom(c, m, now + 400);
			BlackMage.devNoteUsed(m, Ability.WAR_CRY);
			log("mark casts War Cry: holds " + BlackMage.devStolen(c) + " (must be War Cry)");
			Zombie wz = zombie(level, sx + 4, sy, sz + 1, spawned);
			wz.setTarget(m);
			com.toast.aurapoints.ability.Warden.TEST_PLAYERS.put(c.getUUID(), c);
			Mage.devReady(c);
			boolean cry = BlackMage.devTheftPress(c, now + 405);
			BlackMage.theftRelease(c, now + 405);
			log("stolen War Cry: cast " + cry + ", zombie target " + (wz.getTarget() == null ? "none" : wz.getTarget().getName().getString()) + ", spent "
					+ BlackMage.devBorrowSpent(c, Ability.WAR_CRY) + ", again " + AuraAbilities.tryActivate(c, Ability.WAR_CRY, now + 410) + ", branch still "
					+ Branch.current(data) + " (must be true, BlackMage, true, false, BLACK_MAGE)");
			BlackMage.devTickAll(server, now + 405 + 250);
			log("borrow over: borrowing " + BlackMage.devBorrowing(c) + " (must be false)");
			com.toast.aurapoints.ability.Warden.TEST_PLAYERS.remove(c.getUUID());
			wz.discard();

			// ---- mob moves: a marked skeleton's next shot
			Skeleton sk = new Skeleton(EntityType.SKELETON, level);
			sk.moveTo(sx + 5, sy, sz);
			sk.setNoAi(true);
			level.addFreshEntity(sk);
			spawned.add(sk);
			m.moveTo(sx, sy - 10, sz + 3, 0, 0);
			log("moves: skeleton " + BlackMage.devMoveOf(sk) + ", blaze " + BlackMage.devMoveOf(new net.minecraft.world.entity.monster.Blaze(EntityType.BLAZE, level))
					+ ", creeper " + BlackMage.devMoveOf(new net.minecraft.world.entity.monster.Creeper(EntityType.CREEPER, level)) + ", zombie " + BlackMage.devMoveOf(z)
					+ ", cow " + BlackMage.devMoveOf(new net.minecraft.world.entity.animal.Cow(EntityType.COW, level))
					+ " (must be ARROW, FIREBALL, CREEPER_BLAST, BRUTE_STRIKE, none)");
			var cow = new net.minecraft.world.entity.animal.Cow(EntityType.COW, level);
			cow.moveTo(sx + 5, sy, sz - 3);
			level.addFreshEntity(cow);
			spawned.add(cow);
			Mage.devSetMana(c, 100);
			Mage.devReady(c);
			log("mark a cow: " + BlackMage.devMarkFrom(c, cow, now + 290) + " (must be false)");
			c.lookAt(EntityAnchorArgument.Anchor.EYES, sk.position().add(0, 1, 0));
			Mage.devReady(c);
			boolean skMarked = BlackMage.devTheftPress(c, now + 300);
			Arrow shot = new Arrow(EntityType.ARROW, level);
			shot.setOwner(sk);
			shot.moveTo(sk.getX(), sk.getY() + 1.5, sk.getZ() - 6);
			level.addFreshEntity(shot);
			spawned.add(shot);
			log("skeleton marked " + skMarked + ", it shoots: holds " + BlackMage.devStolen(c) + ", mark " + BlackMage.devMarked(c) + " (must be true, Arrow, none)");
			int arrows = level.getEntitiesOfClass(Arrow.class, new AABB(c.position(), c.position()).inflate(4)).size();
			Mage.devReady(c);
			boolean fired = BlackMage.devTheftPress(c, now + 301);
			List<Arrow> after = level.getEntitiesOfClass(Arrow.class, new AABB(c.position(), c.position()).inflate(4));
			spawned.addAll(after);
			log("stolen arrow: " + fired + ", arrows " + arrows + " -> " + after.size() + ", holds " + BlackMage.devStolen(c) + " (must be true, 0 -> 1, none)");
			Mage.devReady(c);
			BlackMage.devTheftPress(c, now + 310);
			sk.doHurtTarget(c);
			BlackMage.devRespawn(c);
			log("lost on death: holds " + BlackMage.devStolen(c) + ", mark " + BlackMage.devMarked(c) + " (must be none, none)");

			// ---- Forbidden Rite: half the health (never lethal), free spells, Corruption doubled
			c.setHealth(20);
			boolean rite = BlackMage.devRite(c, server.getTickCount());
			Mage.devSetMana(c, 5);
			BlackMage.devCorrupt(c, 10, server.getTickCount());
			log("rite " + rite + ": health " + fmt(c.getHealth()) + ", free " + BlackMage.devRiteFree(c) + ", corruption from 10 " + fmt(BlackMage.corruption(c))
					+ " (must be true, " + fmt(20 * (1 - AuraConfig.MAGE_BLACK_RITE_HEALTH_SHARE)) + ", true, " + fmt(10 * AuraConfig.MAGE_BLACK_RITE_CORRUPTION_FACTOR) + ")");
			log("curses in the rite: " + BlackMage.devPicks(c, 200, server.getTickCount()) + " (must have MANA_VOID=0)");
			c.lookAt(EntityAnchorArgument.Anchor.EYES, new Vec3(sx + 10, sy + 1, sz));
			Mage.devReady(c);
			boolean freeSwap = BlackMage.devArm(c, server.getTickCount());
			log("armed at 5 mana in the rite: " + freeSwap + ", mana " + fmt(Mage.mana(c)) + " (must be true, 5.00)");
			BlackMage.devRespawn(c);
			c.setHealth(1.5f);
			BlackMage.devRite(c, server.getTickCount());
			log("rite at 1.5 health: " + fmt(c.getHealth()) + " (must be at least 1.00)");
			BlackMage.devRespawn(c);
			log("curses outside the rite: " + BlackMage.devPicks(c, 200, server.getTickCount()) + " (must have MANA_VOID above 0)");
			c.setHealth(c.getMaxHealth());

			// ---- leaving the branch ends what it had running
			BlackMage.devRespawn(c);
			Mage.devSetMana(c, 100);
			BlackMage.devCorrupt(c, 40, server.getTickCount());
			m.moveTo(sx + 5, sy, sz, 90, 0);
			c.lookAt(EntityAnchorArgument.Anchor.EYES, m.position().add(0, 1, 0));
			Mage.devReady(c);
			BlackMage.devMarkFrom(c, m, server.getTickCount());
			BlackMage.devNoteUsed(m, Ability.FIREBALL);
			log("before the switch: holds " + BlackMage.devStolen(c) + " (must be Fireball)");
			data.branchUsed.add(AuraType.MAGE);
			AuraCurrency.set(c, 1000);
			String to = Branch.pick(c, Branch.WARDEN).getString();
			log("to Warden: '" + to + "', holds " + BlackMage.devStolen(c) + ", corruption " + fmt(BlackMage.corruption(c)) + ", staff look " + staffLookAfter(c, data, server)
					+ " (must be none, 0.00, 4)");
			String again = Branch.pick(c, Branch.BLACK_MAGE).getString();
			log("Black Mage again: '" + again + "', branch " + Branch.current(c) + " (must be BLACK_MAGE)");
		} catch (Exception ex) {
			AuraPoints.LOGGER.error("[blacktest] failed", ex);
		} finally {
			BlackMage.devFakeHurt = false;
			BlackMage.devForceCurse(null);
			BlackMage.devEndBranch(c);
			for (Entity e : spawned) if (e != null) e.discard();
			for (BlockPos pos : placed) level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
			BlackMage.TEST_PLAYERS.clear();
			state.cooldownsDisabled = cooldownsBefore;
			data.aura = null;
			data.borrowed = null;
			data.branches.remove(AuraType.MAGE);
			mdata.aura = null;
			log("blacktest done");
		}
	}

	/** A killing blow after the window ran out (armed in the past: the window is checked against the server clock). */
	private static float blowAfter(ServerPlayer c, ServerLevel level, Zombie z) {
		BlackMage.devRespawn(c);
		Mage.devSetMana(c, 100);
		Mage.devReady(c);
		BlackMage.devArm(c, c.getServer().getTickCount() - AuraConfig.MAGE_BLACK_CHEAT_WINDOW_TICKS - 5);
		return BlackMage.cheatDeath(c, 100, level.damageSources().mobAttack(z));
	}

	private static int staffLookAfter(ServerPlayer c, AuraPlayerData data, MinecraftServer server) {
		long t = server.getTickCount();
		Mage.tickPassives(c, data, t - t % 20 + 47);
		return staffLook(c);
	}

	/** A wall across +X at {@code x}, {@code thick} blocks thick, 3 high and 3 wide (replaces what is there; cleared after). */
	private static void wall(ServerLevel level, double x, double y, double z, int thick, BlockState state, List<BlockPos> placed) {
		BlockPos o = BlockPos.containing(x, y, z);
		for (int dx = 0; dx < Math.max(thick, 8); dx++)
			for (int dy = -1; dy < 3; dy++)
				for (int dz = -1; dz <= 1; dz++)
					set(level, o.offset(dx, dy, dz), dx < thick && dy >= 0 ? state : Blocks.AIR.defaultBlockState(), placed);
	}

	private static void set(ServerLevel level, BlockPos pos, BlockState state, List<BlockPos> placed) {
		level.setBlockAndUpdate(pos, state);
		if (!state.isAir()) placed.add(pos.immutable());
	}

	private static Zombie zombie(ServerLevel level, double x, double y, double z, List<Entity> spawned) {
		Zombie e = new Zombie(EntityType.ZOMBIE, level);
		e.moveTo(x, y, z, 90, 0);
		e.setNoAi(true);
		var armor = e.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ARMOR);
		if (armor != null) armor.setBaseValue(0);
		level.addFreshEntity(e);
		spawned.add(e);
		return e;
	}

	private static void fresh(Zombie z) {
		z.setHealth(z.getMaxHealth());
		z.invulnerableTime = 0;
		z.hurtTime = 0;
	}

	private static String vs(Entity e, double dmg) {
		return fmt(AuraAbilities.scaled(e, (float) dmg));
	}

	private static String fmt(double v) {
		return String.format(java.util.Locale.ROOT, "%.2f", v);
	}

	private static int staffLook(ServerPlayer p) {
		var cmd = p.getMainHandItem().get(net.minecraft.core.component.DataComponents.CUSTOM_MODEL_DATA);
		return cmd == null ? 0 : cmd.value();
	}

	private static void log(String what) {
		AuraPoints.LOGGER.info("[blacktest] {}", what);
	}
}
