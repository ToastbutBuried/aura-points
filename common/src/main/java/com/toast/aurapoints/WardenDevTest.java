package com.toast.aurapoints;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.toast.aurapoints.ability.AuraAbilities;
import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.ability.Branch;
import com.toast.aurapoints.ability.Mage;
import com.toast.aurapoints.ability.Stun;
import com.toast.aurapoints.ability.TimeScale;
import com.toast.aurapoints.ability.Ultimates;
import com.toast.aurapoints.ability.Warden;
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
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * DEV ONLY (aurapoints.devtest): /auradev warden - the Mage's Warden branch (5.79.0) on fake players and real mobs: the
 * kit and whip look, taunts, the whip's shackle and drag, Slateskin (immunity, soak, drain, lockout, burst), the Rune
 * Wall, the Rune Boulder's stagger, Rune Slam, War Cry, Aegis, Stone Tithe and branch switches. Logs [wardentest] lines
 * with "(must be X)". /auradev wardenshow plays the branch on you (aura-playtest).
 */
final class WardenDevTest {

	private WardenDevTest() {
	}

	private static final UUID WARDEN = UUID.fromString("5d1e3c1a-0000-4000-8000-00000000a7d1");
	private static final UUID MATE = UUID.fromString("5d1e3c1a-0000-4000-8000-00000000a7d2");

	static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("auradev").then(Commands.literal("warden").executes(ctx -> {
			run(ctx.getSource().getServer());
			return 1;
		})));
		dispatcher.register(Commands.literal("auradev").then(Commands.literal("wardenshow").executes(ctx -> show(ctx.getSource()))));
	}

	/**
	 * /auradev wardenshow (aura-playtest): makes you a Warden (Mastery V, whip in hand, mana free) with three still husks
	 * ahead, then plays the kit on you. Ticks: whip shackle 20, drag 60, wall 100, boulder 140 (daze lands on nobody: watch
	 * the flight), Slateskin 170-230 (husks hit you twice), slam 260, War Cry 300, Aegis 330.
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
		state.cooldownsDisabled = true;
		state.setDirty();
		p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(AuraPoints.APPRENTICE_WAND.get()));
		AuraPoints.LOGGER.info("[wardenshow] pick: {}", Branch.pick(p, Branch.WARDEN).getString());
		com.toast.aurapoints.network.NetworkHandler.syncAura(p, data);
		com.toast.aurapoints.network.NetworkHandler.syncOwned(p, data);
		ServerLevel level = p.serverLevel();
		Vec3 look = Vec3.directionFromRotation(0, p.getYRot()), side = new Vec3(-look.z, 0, look.x);
		List<Zombie> husks = new ArrayList<>();
		for (int i = -1; i <= 1; i++) {
			Zombie z = new net.minecraft.world.entity.monster.Husk(EntityType.HUSK, level);
			Vec3 at = p.position().add(look.scale(7)).add(side.scale(i * 2.5));
			z.moveTo(at.x, p.getY(), at.z, p.getYRot() + 180, 0);
			z.setNoAi(true);
			z.setPersistenceRequired();
			level.addFreshEntity(z);
			husks.add(z);
		}
		Zombie mid = husks.get(1);
		var later = (java.util.function.BiConsumer<Integer, Runnable>) (t, r) -> com.toast.aurapoints.ability.AuraFx.later(server, t, r);
		later.accept(20, () -> {
			p.lookAt(EntityAnchorArgument.Anchor.EYES, mid.position().add(0, 1, 0));
			Warden.devWhip(p, false, server.getTickCount());
			AuraPoints.LOGGER.info("[wardenshow] shackle");
		});
		later.accept(60, () -> {
			p.lookAt(EntityAnchorArgument.Anchor.EYES, husks.get(0).position().add(0, 1, 0));
			Warden.devWhip(p, true, server.getTickCount());
			AuraPoints.LOGGER.info("[wardenshow] drag");
		});
		later.accept(100, () -> {
			p.lookAt(EntityAnchorArgument.Anchor.EYES, mid.position().add(0, 1, 0));
			Mage.devReady(p);
			Warden.devBarrierPress(p, server.getTickCount());
			Warden.barrierRelease(p, server.getTickCount());
			AuraPoints.LOGGER.info("[wardenshow] wall {}", Warden.devWalls());
		});
		later.accept(140, () -> {
			p.lookAt(EntityAnchorArgument.Anchor.EYES, husks.get(2).position().add(0, 1, 0));
			Mage.devReady(p);
			Warden.devOrbPress(p, server.getTickCount());
			Warden.orbRelease(p, server.getTickCount());
			AuraPoints.LOGGER.info("[wardenshow] boulder");
		});
		later.accept(170, () -> {
			Mage.devReady(p);
			AuraPoints.LOGGER.info("[wardenshow] slateskin press {}", Warden.devBarrierPress(p, server.getTickCount()));
		});
		later.accept(190, () -> mid.doHurtTarget(p));
		later.accept(205, () -> mid.doHurtTarget(p));
		later.accept(230, () -> {
			Warden.barrierRelease(p, server.getTickCount());
			AuraPoints.LOGGER.info("[wardenshow] slateskin released");
		});
		later.accept(260, () -> {
			Mage.devReady(p);
			Warden.devOrbPress(p, server.getTickCount());
		});
		later.accept(260 + AuraConfig.MAGE_WARDEN_ORB_HOLD_TICKS + 4, () -> {
			Warden.orbRelease(p, server.getTickCount());
			AuraPoints.LOGGER.info("[wardenshow] slam");
		});
		later.accept(300, () -> {
			Mage.devReady(p);
			Warden.devCryPress(p, server.getTickCount());
			Warden.cryRelease(p, server.getTickCount());
			AuraPoints.LOGGER.info("[wardenshow] war cry");
		});
		later.accept(330, () -> AuraPoints.LOGGER.info("[wardenshow] aegis {}", Warden.devAegisPress(p, server.getTickCount())));
		return 1;
	}

	private static void run(MinecraftServer server) {
		ServerLevel level = server.overworld();
		ServerPlayer c = FakePlayerFactory.get(level, new GameProfile(WARDEN, "Warden"));
		ServerPlayer m = FakePlayerFactory.get(level, new GameProfile(MATE, "WardenMate"));
		var spawn = level.getSharedSpawnPos();
		double sx = spawn.getX() + 0.5, sy = spawn.getY() + 1, sz = spawn.getZ() + 0.5;
		c.moveTo(sx, sy, sz, -90, 0);
		m.moveTo(sx, sy, sz + 2, -90, 0);
		AuraState state = AuraState.get(server);
		AuraPlayerData data = state.getOrCreate(c.getUUID());
		boolean cooldownsBefore = state.cooldownsDisabled;
		state.cooldownsDisabled = false;
		List<Entity> spawned = new ArrayList<>();
		for (ServerPlayer f : new ServerPlayer[]{c, m}) Warden.TEST_PLAYERS.put(f.getUUID(), f);
		try {
			data.aura = AuraType.MAGE;
			data.mastery.put(AuraType.MAGE, Math.max(AuraConfig.BRANCH_MASTERY_REQUIRED, 5));
			data.branches.put(AuraType.MAGE, Branch.WARDEN);
			data.owned.addAll(Branch.WARDEN.abilities());
			data.awakened.add(AuraType.MAGE);
			data.mageLevel = 1;
			data.mageMana = -1;
			data.mageWandGiven = true;
			c.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(AuraPoints.APPRENTICE_WAND.get()));
			long now = server.getTickCount();

			// ---- the kit and the whip
			log("branch " + Branch.current(data) + ", has War Cry " + AuraAbilities.hasAbility(data, Ability.WAR_CRY) + ", Arcane Orb "
					+ AuraAbilities.hasAbility(data, Ability.ARCANE_ORB) + ", keys " + AuraType.MAGE.keySlots(Branch.WARDEN) + ", ult "
					+ Ultimates.of(AuraType.MAGE, Branch.WARDEN) + " (must be WARDEN, true, false, [WAR_CRY, RUNE_WALL, RUNE_BOULDER], AEGIS)");
			log("Aegis is an ultimate of " + Ultimates.auraOf(Ability.AEGIS) + ", costs " + fmt(Mage.cost(Ability.AEGIS)) + ", cooldown "
					+ Ability.AEGIS.cooldownTicks() + "; whip costs " + fmt(Mage.cost(Ability.RUNE_WHIP)) + " (must be MAGE, " + fmt(AuraConfig.MAGE_WARDEN_AEGIS_COST)
					+ ", " + AuraConfig.ULTIMATE_COOLDOWN_SECONDS * 20 + "; " + fmt(AuraConfig.MAGE_WARDEN_WHIP_COST) + ")");
			Mage.tickPassives(c, data, now - now % 20 + 27);
			log("whip look " + staffLook(c) + ", name '" + c.getMainHandItem().getHoverName().getString() + "' (must be " + Mage.staffLook(Branch.WARDEN)
					+ " = 4, Rune Whip)");

			// ---- taunts hold a mob on the Warden, then let go
			Zombie z = zombie(level, sx + 4, sy, sz, spawned);
			z.setTarget(m);
			Warden.devTaunt(z, c, 40, now);
			log("taunt: target " + name(z.getTarget()) + " (must be Warden)");
			z.setTarget(m);
			Warden.devTickWorld(server, now + 5);
			log("taunt re-asserted: target " + name(z.getTarget()) + ", taunted " + Warden.devTaunted(z) + " (must be Warden, true)");
			Warden.devTickWorld(server, now + 45);
			log("taunt ran out: taunted " + Warden.devTaunted(z) + " (must be false)");

			// ---- the whip: shackle (damage, taunt, chain), leash pull-back
			fresh(z);
			c.lookAt(EntityAnchorArgument.Anchor.EYES, z.position().add(0, 1, 0));
			Mage.devSetMana(c, 60);
			Warden.devWhip(c, false, now + 50);
			for (int t = 0; t < 4; t++) Warden.devTickWorld(server, now + 51 + t);
			log("shackle: zombie lost " + fmt(z.getMaxHealth() - z.getHealth()) + ", shackled " + Warden.shackled(z) + ", taunted " + Warden.devTaunted(z)
					+ " (must be " + vs(z, AuraConfig.MAGE_WARDEN_WHIP_DAMAGE) + ", true, true)");
			log("whip in hand while the lash is out: look " + staffLook(c) + " (must be " + Mage.WHIP_OUT + ")");
			z.teleportTo(sx + AuraConfig.MAGE_WARDEN_SHACKLE_LEASH + 4, sy, sz);
			z.setDeltaMovement(Vec3.ZERO);
			Warden.devTickWorld(server, now + 56);
			log("past the leash: pulled toward the Warden " + (z.getDeltaMovement().x < 0) + " (must be true)");
			Warden.devTickWorld(server, now + 50 + AuraConfig.MAGE_WARDEN_SHACKLE_TICKS + 5);
			for (int t = 0; t < 6; t++) Warden.devTickWorld(server, now + 120 + t);
			log("shackle ran out: shackled " + Warden.shackled(z) + ", chains " + Warden.devLashes() + " (must be false, 0)");
			log("lash back: whip look " + staffLook(c) + " (must be 4)");
			Warden.purify(z);

			// ---- the drag: hooks the target and rolls it in (ticket #26), one hooked entity at a time
			Zombie z2 = zombie(level, sx + 8, sy, sz, spawned);
			c.lookAt(EntityAnchorArgument.Anchor.EYES, z2.position().add(0, 1, 0));
			Warden.devWhip(c, true, now + 130);
			for (int t = 0; t < 5; t++) Warden.devTickWorld(server, now + 131 + t);
			Vec3 v = z2.getDeltaMovement();
			log("drag: zombie lost " + fmt(z2.getMaxHealth() - z2.getHealth()) + ", hooked " + Warden.shackled(z2) + ", rolled toward " + (v.x < -0.2)
					+ " (must be " + vs(z2, AuraConfig.MAGE_WARDEN_DRAG_DAMAGE) + ", true, true)");
			// a second hook on another target lets the first go
			Zombie z3 = zombie(level, sx + 5, sy + 0.0, sz + 4, spawned);
			c.lookAt(EntityAnchorArgument.Anchor.EYES, z3.position().add(0, 1, 0));
			Warden.devWhip(c, false, now + 140);
			for (int t = 0; t < 5; t++) Warden.devTickWorld(server, now + 141 + t);
			log("one hooked entity: first " + Warden.shackled(z2) + ", second " + Warden.shackled(z3) + " (must be false, true)");
			Warden.purify(z3);
			for (int t = 0; t < 8; t++) Warden.devTickWorld(server, now + 150 + t);
			z2.discard();
			z3.discard();

			// ---- Slateskin: immune, soaks, drains, Tithe, burst, lockout
			z.teleportTo(sx + 2, sy, sz);
			fresh(z);
			Mage.devSetMana(c, 60);
			Mage.devReady(c);
			boolean press = Warden.devBarrierPress(c, now + 200);
			for (int t = 1; t <= AuraConfig.MAGE_WARDEN_BARRIER_HOLD_TICKS; t++) Warden.devTickPlayer(c, now + 200 + t);
			double afterStart = Mage.mana(c);
			log("Slateskin: press " + press + ", on " + Warden.slateskin(c) + ", mana " + fmt(afterStart) + ", slowed "
					+ (c.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED)
					.getModifier(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("aurapoints", "warden_slateskin")) != null)
					+ ", busy " + !Mage.boltPress(c, now + 210) + " (must be true, true, " + fmt(60 - AuraConfig.MAGE_WARDEN_SLATE_COST) + ", true, true)");
			Mage.devSetMana(c, 10);
			boolean cancelled = Warden.slateImmune(c, level.damageSources().playerAttack(m), 20);
			boolean voidHit = Warden.slateImmune(c, level.damageSources().fellOutOfWorld(), 5);
			log("hit of 20: cancelled " + cancelled + ", soaked " + fmt(Warden.devSoaked(c)) + ", Tithe mana " + fmt(Mage.mana(c) - 10) + "; the void " + voidHit
					+ " (must be true, 20.00, " + fmt(Math.min(AuraConfig.MAGE_WARDEN_TITHE_CAP_PER_SECOND, 20 * AuraConfig.MAGE_WARDEN_TITHE_MANA_PER_DAMAGE)) + "; false)");
			double m0 = Mage.mana(c);
			Warden.devTickPlayer(c, now + 212);
			log("drain grows: first tick " + fmt(m0 - Mage.mana(c)) + " (must be about " + fmt(AuraConfig.MAGE_WARDEN_SLATE_DRAIN_START) + ")");
			Mage.devSetMana(c, 0);
			Warden.devTickPlayer(c, now + 213);
			float burst = z.getMaxHealth() - z.getHealth();
			float want = (float) Math.min(AuraConfig.MAGE_WARDEN_BURST_DAMAGE_MAX, AuraConfig.MAGE_WARDEN_BURST_DAMAGE + 20 * AuraConfig.MAGE_WARDEN_BURST_SOAK_FACTOR);
			log("out of mana: on " + Warden.slateskin(c) + ", burst hit the zombie for " + fmt(burst) + ", locked out " + Warden.devLockedOut(c, now + 214)
					+ " (must be false, " + vs(z, want) + ", true)");
			Mage.devSetMana(c, 60);
			Mage.devReady(c);
			Warden.devBarrierPress(c, now + 220);
			for (int t = 1; t <= AuraConfig.MAGE_WARDEN_BARRIER_HOLD_TICKS + 1; t++) Warden.devTickPlayer(c, now + 220 + t);
			log("held in the lockout: on " + Warden.slateskin(c) + ", mana " + fmt(Mage.mana(c)) + " (must be false, 60.00)");
			Warden.barrierRelease(c, now + 230);
			log("released: walls " + Warden.devWalls() + " (must be 0)");

			// ---- Rune Wall: a tap; shots die in it, enemies are put back
			c.lookAt(EntityAnchorArgument.Anchor.EYES, new Vec3(sx + 10, sy + 1, sz));
			Mage.devReady(c);
			Warden.devBarrierPress(c, now + 240);
			Warden.barrierRelease(c, now + 240);
			Vec3 base = Warden.devWallBase(), fwd = Warden.devWallFwd();
			log("wall: " + Warden.devWalls() + ", mana " + fmt(Mage.mana(c)) + " (must be 1, " + fmt(60 - AuraConfig.MAGE_WARDEN_WALL_COST) + ")");
			if (base != null) {
				Arrow arrow = new Arrow(EntityType.ARROW, level);
				Vec3 a0 = base.add(fwd.scale(1.2)).add(0, 1.2, 0);
				arrow.moveTo(a0.x, a0.y, a0.z);
				arrow.setDeltaMovement(fwd.scale(-1.0));
				level.addFreshEntity(arrow);
				spawned.add(arrow);
				for (int t = 0; t < 8; t++) Warden.devTickWorld(server, now + 241 + t);
				log("arrow into the wall: gone " + arrow.isRemoved() + " (must be true)");
				z.teleportTo(base.x, base.y, base.z);
				Warden.devTickWorld(server, now + 250);
				Vec3 l = z.position().subtract(base);
				log("zombie inside the wall: put out " + (Math.abs(l.dot(fwd)) > 0.3) + " (must be true)");
			}

			// ---- Rune Boulder: a hit staggers (mob stops, then slow); a player is stunned
			z.teleportTo(sx + 5, sy, sz);
			fresh(z);
			c.lookAt(EntityAnchorArgument.Anchor.EYES, z.position().add(0, 1, 0));
			Mage.devSetMana(c, 60);
			Mage.devReady(c);
			Warden.devOrbPress(c, now + 300);
			Warden.orbRelease(c, now + 300);
			for (int t = 0; t < 10 && Warden.devRocks() > 0; t++) Warden.devTickWorld(server, now + 301 + t);
			log("boulder: zombie lost " + fmt(z.getMaxHealth() - z.getHealth()) + ", scale " + fmt(TimeScale.scale(z)) + " (must be "
					+ vs(z, AuraConfig.MAGE_WARDEN_BOULDER_DAMAGE) + ", 0.00)");
			TimeScale.clear(z, "stagger");
			log("stagger over: scale " + fmt(TimeScale.scale(z)) + " (must be " + fmt(AuraConfig.MAGE_WARDEN_STAGGER_SLOW_SCALE) + ")");
			TimeScale.clear(z, "stagger_slow");
			Warden.devStagger(c, m);
			log("player staggered: stunned " + Stun.isStunned(m) + " (must be true)");
			Stun.purify(m);
			TimeScale.clear(m, "stagger_slow");

			// ---- Rune Slam: a hold; damage, push, slow
			z.teleportTo(sx + 2, sy, sz);
			fresh(z);
			Mage.devSetMana(c, 60);
			Mage.devReady(c);
			Warden.devOrbPress(c, now + 340);
			for (int t = 1; t <= AuraConfig.MAGE_WARDEN_ORB_HOLD_TICKS + 1; t++) Warden.devTickPlayer(c, now + 340 + t);
			Warden.orbRelease(c, now + 360);
			log("slam: zombie lost " + fmt(z.getMaxHealth() - z.getHealth()) + ", scale " + fmt(TimeScale.scale(z)) + ", pushed out " + (z.getDeltaMovement().x > 0)
					+ ", mana " + fmt(Mage.mana(c)) + " (must be " + vs(z, AuraConfig.MAGE_WARDEN_SLAM_DAMAGE) + ", " + fmt(AuraConfig.MAGE_WARDEN_SLAM_SCALE) + ", true, "
					+ fmt(60 - AuraConfig.MAGE_WARDEN_SLAM_COST) + ")");
			TimeScale.clear(z, "slam");

			// ---- War Cry: tap taunts; hold gives Resistance
			z.setTarget(m);
			Mage.devSetMana(c, 60);
			Mage.devReady(c);
			Warden.devCryPress(c, now + 400);
			Warden.cryRelease(c, now + 400);
			log("War Cry tap: zombie target " + name(z.getTarget()) + ", mana " + fmt(Mage.mana(c)) + " (must be Warden, " + fmt(60 - AuraConfig.MAGE_WARDEN_CRY_COST) + ")");
			Mage.devReady(c);
			Warden.devCryPress(c, now + 410);
			for (int t = 1; t <= AuraConfig.MAGE_WARDEN_CRY_HOLD_TICKS + 12; t++) Warden.devTickPlayer(c, now + 410 + t);
			log("War Cry held: Resistance on the mate " + m.hasEffect(MobEffects.DAMAGE_RESISTANCE) + " (must be true)");
			Warden.cryRelease(c, now + 440);

			// ---- Aegis: a friend's hit comes to the Warden and is stored; the void stays
			Mage.devSetMana(c, 60);
			Mage.devReady(c);
			boolean aegis = Warden.devAegisPress(c, now + 500);
			float left = Warden.onDamage(m, 6, level.damageSources().mobAttack(z));
			float voidLeft = Warden.onDamage(m, 6, level.damageSources().fellOutOfWorld());
			float own = Warden.onDamage(c, 6, level.damageSources().mobAttack(z));
			log("Aegis " + aegis + ": mate takes " + fmt(left) + ", stored " + fmt(Warden.devStored(c)) + ", the void " + fmt(voidLeft) + ", the Warden's own hit " + fmt(own)
					+ " (must be true, 0.00, 6.00, 6.00, 6.00)");
			z.teleportTo(sx + 3, sy, sz);
			fresh(z);
			for (int t = 0; t <= AuraConfig.MAGE_WARDEN_AEGIS_TICKS; t++) Warden.devTickWorld(server, now + 501 + t);
			float rel = (float) Math.min(AuraConfig.MAGE_WARDEN_AEGIS_RELEASE_CAP, 6 * AuraConfig.MAGE_WARDEN_AEGIS_RELEASE_FACTOR);
			log("Aegis over: up " + Warden.devAegis(c) + ", shockwave hit the zombie for " + fmt(z.getMaxHealth() - z.getHealth()) + " (must be false, " + vs(z, rel) + ")");

			// ---- leaving the branch ends what it had running
			Mage.devSetMana(c, 100);
			Mage.devReady(c);
			Warden.devBarrierPress(c, now + 700);
			Warden.barrierRelease(c, now + 700);
			Mage.devReady(c);
			Warden.devAegisPress(c, now + 701);
			data.branchUsed.add(AuraType.MAGE);
			AuraCurrency.set(c, 1000);
			String to = Branch.pick(c, Branch.HEALER).getString();
			log("to Healer: '" + to + "', walls " + Warden.devWalls() + ", Aegis " + Warden.devAegis(c) + " (must be 0, false)");
			String again = Branch.pick(c, Branch.WARDEN).getString();
			log("Warden again: '" + again + "', branch " + Branch.current(c) + " (must be WARDEN)");
		} catch (Exception ex) {
			AuraPoints.LOGGER.error("[wardentest] failed", ex);
		} finally {
			Warden.devEndBranch(c);
			for (Entity e : spawned) if (e != null) e.discard();
			Warden.TEST_PLAYERS.clear();
			state.cooldownsDisabled = cooldownsBefore;
			data.aura = null;
			data.branches.remove(AuraType.MAGE);
			log("wardentest done");
		}
	}

	private static Zombie zombie(ServerLevel level, double x, double y, double z, List<Entity> spawned) {
		Zombie e = new Zombie(EntityType.ZOMBIE, level);
		e.moveTo(x, y, z);
		e.setNoAi(true);
		var armor = e.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ARMOR);
		if (armor != null) armor.setBaseValue(0);
		level.addFreshEntity(e);
		spawned.add(e);
		return e;
	}

	/** A fresh target: full health, no hit-immunity frames left from the last check. */
	private static void fresh(Zombie z) {
		z.setHealth(z.getMaxHealth());
		z.invulnerableTime = 0;
		z.hurtTime = 0;
	}

	/** What {@code dmg} does to that mob after the PvE multipliers. */
	private static String vs(Entity e, double dmg) {
		return fmt(AuraAbilities.scaled(e, (float) dmg));
	}

	private static String name(Entity e) {
		return e == null ? "none" : e.getName().getString();
	}

	private static String fmt(double v) {
		return String.format(java.util.Locale.ROOT, "%.2f", v);
	}

	private static int staffLook(ServerPlayer p) {
		var cmd = p.getMainHandItem().get(net.minecraft.core.component.DataComponents.CUSTOM_MODEL_DATA);
		return cmd == null ? 0 : cmd.value();
	}

	private static void log(String what) {
		AuraPoints.LOGGER.info("[wardentest] {}", what);
	}
}
