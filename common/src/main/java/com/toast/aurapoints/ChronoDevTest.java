package com.toast.aurapoints;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.toast.aurapoints.ability.AuraAbilities;
import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.ability.Branch;
import com.toast.aurapoints.ability.Chronomancer;
import com.toast.aurapoints.ability.Mage;
import com.toast.aurapoints.ability.TimeScale;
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
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * DEV ONLY (aurapoints.devtest): /auradev chrono - the Mage's Chronomancer branch (5.78.0) on fake players and real mobs:
 * the kit and staff look, branch switches, TimeScale (sources, mob AI share, projectiles slowed and restored, kept hits),
 * the Time Skip price (x2 spells, crit limit, strain, the slow after), Delay, Rewind, the Haste field and the Stopped Clock.
 * Logs [chronotest] lines with "(must be X)".
 */
final class ChronoDevTest {

	private ChronoDevTest() {
	}

	private static final UUID CHRONO = UUID.fromString("5d1e3c1a-0000-4000-8000-00000000c8b1");
	private static final UUID MATE = UUID.fromString("5d1e3c1a-0000-4000-8000-00000000c8b2");

	static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("auradev").then(Commands.literal("chrono").executes(ctx -> {
			run(ctx.getSource().getServer());
			return 1;
		})));
		dispatcher.register(Commands.literal("auradev").then(Commands.literal("chronoshow").executes(ctx -> show(ctx.getSource()))));
		dispatcher.register(Commands.literal("auradev").then(Commands.literal("chronocaught").executes(ctx -> caught(ctx.getSource()))));
	}

	/**
	 * /auradev chronocaught (aura-playtest, tickets #29/#31): for 6 s you are caught in a Time Skip as an enemy is - the
	 * same slow (player scale, refreshed every 5 ticks) and the same "caught" packet, so the rim, FOV and gravity show.
	 */
	private static int caught(CommandSourceStack src) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
		ServerPlayer p = src.getPlayerOrException();
		MinecraftServer server = src.getServer();
		for (int t = 0; t <= 120; t += 5) {
			com.toast.aurapoints.ability.AuraFx.later(server, Math.max(1, t), () -> {
				if (!p.isAlive()) return;
				TimeScale.slow(p, "devcaught", Chronomancer.skipScale(p), 8, p, false);
				com.toast.aurapoints.network.NetworkHandler.sendFx(p, com.toast.aurapoints.network.FxPacket.CHRONO, p.getId() + 1, "caught,0");
			});
		}
		AuraPoints.LOGGER.info("[chronocaught] start, speed x{}", p.getAttributeValue(Attributes.MOVEMENT_SPEED));
		return 1;
	}

	/**
	 * /auradev chronoshow (aura-playtest): makes you a Chronomancer (Mastery V, staff in hand, mana free) and plays the
	 * branch on you: three still husks ahead (they don't burn in the showcase daylight), a 4 s Time Skip with you sliding sideways (afterimages) from strain 0.45 so the
	 * glitch shows, then a Tempo Field bubble on the zombies and the Stopped Clock. Ticks: skip 20-100, bubble 140, clock 220.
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
		AuraPoints.LOGGER.info("[chronoshow] pick: {}", Branch.pick(p, Branch.CHRONOMANCER).getString());
		com.toast.aurapoints.network.NetworkHandler.syncAura(p, data);
		com.toast.aurapoints.network.NetworkHandler.syncOwned(p, data);
		ServerLevel level = p.serverLevel();
		Vec3 look = Vec3.directionFromRotation(0, p.getYRot()), side = new Vec3(-look.z, 0, look.x);
		for (int i = -1; i <= 1; i++) {
			Zombie z = new net.minecraft.world.entity.monster.Husk(EntityType.HUSK, level);
			Vec3 at = p.position().add(look.scale(7)).add(side.scale(i * 2.5));
			z.moveTo(at.x, p.getY(), at.z, p.getYRot() + 180, 0);
			z.setNoAi(true);
			z.setPersistenceRequired();
			level.addFreshEntity(z);
		}
		// cooldowns are off here, so strain doesn't build (5.79.2): start past half so the glitch shows
		Chronomancer.devSetStrain(p, 0.6f);
		long t0 = server.getTickCount();
		AuraPoints.LOGGER.info("[chronoshow] start");
		com.toast.aurapoints.ability.AuraFx.later(server, 20, () -> AuraPoints.LOGGER.info("[chronoshow] skip {}", Chronomancer.devSkipPress(p, server.getTickCount())));
		for (int t = 21; t < 100; t++) {
			final int k = t;
			com.toast.aurapoints.ability.AuraFx.later(server, t, () -> {
				Vec3 step = side.scale(k < 60 ? 0.12 : -0.12);
				p.connection.teleport(p.getX() + step.x, p.getY(), p.getZ() + step.z, p.getYRot(), p.getXRot());
			});
		}
		com.toast.aurapoints.ability.AuraFx.later(server, 100, () -> {
			Chronomancer.skipRelease(p, server.getTickCount());
			AuraPoints.LOGGER.info("[chronoshow] skip released, strain {}", Chronomancer.strain(p));
		});
		com.toast.aurapoints.ability.AuraFx.later(server, 140, () -> AuraPoints.LOGGER.info("[chronoshow] field {}", Chronomancer.devFieldPress(p, server.getTickCount())));
		com.toast.aurapoints.ability.AuraFx.later(server, 142, () -> Chronomancer.fieldRelease(p, server.getTickCount()));
		com.toast.aurapoints.ability.AuraFx.later(server, 220, () -> AuraPoints.LOGGER.info("[chronoshow] clock {}", Chronomancer.devStoppedClock(p, server.getTickCount())));
		return 1;
	}

	private static void run(MinecraftServer server) {
		ServerLevel level = server.overworld();
		ServerPlayer c = FakePlayerFactory.get(level, new GameProfile(CHRONO, "Chrono"));
		ServerPlayer m = FakePlayerFactory.get(level, new GameProfile(MATE, "ChronoMate"));
		var spawn = level.getSharedSpawnPos();
		c.moveTo(spawn.getX() + 0.5, spawn.getY() + 1, spawn.getZ() + 0.5, 0, 10);
		m.moveTo(spawn.getX() + 2.5, spawn.getY() + 1, spawn.getZ() + 0.5, 0, 10);
		AuraState state = AuraState.get(server);
		AuraPlayerData data = state.getOrCreate(c.getUUID());
		boolean cooldownsBefore = state.cooldownsDisabled;
		state.cooldownsDisabled = false;
		Zombie z = null, z2 = null;
		Arrow arrow = null;
		for (ServerPlayer f : new ServerPlayer[]{c, m}) Chronomancer.TEST_PLAYERS.put(f.getUUID(), f);
		try {
			data.aura = AuraType.MAGE;
			data.mastery.put(AuraType.MAGE, Math.max(AuraConfig.BRANCH_MASTERY_REQUIRED, 5));
			data.branches.put(AuraType.MAGE, Branch.CHRONOMANCER);
			data.owned.addAll(Branch.CHRONOMANCER.abilities());
			data.awakened.add(AuraType.MAGE);
			data.mageLevel = 1;
			data.mageMana = -1;
			data.mageWandGiven = true;
			c.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(AuraPoints.APPRENTICE_WAND.get()));
			long now = server.getTickCount();

			// ---- the kit and the staff
			log("branch " + Branch.current(data) + ", has Time Skip " + AuraAbilities.hasAbility(data, Ability.TIME_SKIP) + ", Arcane Orb "
					+ AuraAbilities.hasAbility(data, Ability.ARCANE_ORB) + ", keys " + AuraType.MAGE.keySlots(Branch.CHRONOMANCER) + ", ult "
					+ Ultimates.of(AuraType.MAGE, Branch.CHRONOMANCER) + " (must be CHRONOMANCER, true, false, [TIME_SKIP, DELAY, TEMPO_FIELD], STOPPED_CLOCK)");
			log("Stopped Clock is an ultimate of " + Ultimates.auraOf(Ability.STOPPED_CLOCK) + ", costs " + fmt(Mage.cost(Ability.STOPPED_CLOCK))
					+ ", cooldown " + Ability.STOPPED_CLOCK.cooldownTicks() + " (must be MAGE, " + fmt(AuraConfig.MAGE_CHRONO_CLOCK_COST) + ", "
					+ AuraConfig.ULTIMATE_COOLDOWN_SECONDS * 20 + ")");
			long lookTick = now - now % 20 + 27;
			Mage.tickPassives(c, data, lookTick);
			log("staff look " + staffLook(c) + " (must be " + Mage.staffLook(Branch.CHRONOMANCER) + " = 3)");

			// ---- TimeScale on a mob: movement modifier, AI share, sources stacking and ending
			z = new Zombie(EntityType.ZOMBIE, level);
			z.moveTo(spawn.getX() + 4.5, spawn.getY() + 1, spawn.getZ() + 0.5);
			level.addFreshEntity(z);
			double speed0 = z.getAttributeValue(Attributes.MOVEMENT_SPEED);
			TimeScale.slow(z, "a", 0.4, 40, c, false);
			TimeScale.slow(z, "b", 0.6, 80, c, false);
			double speed1 = z.getAttributeValue(Attributes.MOVEMENT_SPEED);
			int runs = 0;
			for (int i = 0; i < 10; i++) if (!TimeScale.skipAi(z)) runs++;
			log("zombie slowed 0.4 + 0.6: scale " + fmt(TimeScale.scale(z)) + ", speed attribute x" + fmt(speed1 / speed0) + ", AI ran " + runs
					+ "/10 (must be 0.40, 1.00 (mobs slow in their travel step since 5.82.2), 4)");
			// ---- slow motion (5.82.2): a launched mob flies its arc slowly - gravity, drag and the push itself
			{
				Zombie fast = new Zombie(EntityType.ZOMBIE, level), slow = new Zombie(EntityType.ZOMBIE, level);
				fast.moveTo(spawn.getX() + 30.5, spawn.getY() + 40, spawn.getZ() + 0.5);
				slow.moveTo(spawn.getX() + 30.5, spawn.getY() + 40, spawn.getZ() + 6.5);
				level.addFreshEntity(fast);
				level.addFreshEntity(slow);
				TimeScale.slow(slow, "phys", 0.1, 200, c, false);
				Vec3 launch = new Vec3(0.5, 0.4, 0);
				fast.setDeltaMovement(launch);
				slow.setDeltaMovement(launch);
				Vec3 f0 = fast.position(), s0 = slow.position();
				for (int i = 0; i < 10; i++) {
					fast.tick();
					slow.tick();
				}
				Vec3 fd = fast.position().subtract(f0), sd = slow.position().subtract(s0);
				log("launched 10 ticks: normal moved x " + fmt(fd.x) + " y " + fmt(fd.y) + ", slowed 0.1 moved x " + fmt(sd.x) + " y " + fmt(sd.y)
						+ ", slowed still rising " + (slow.getDeltaMovement().y > 0) + " (must be: slowed x and y far smaller than normal, true)");
				// the same slowed mob for 100 ticks = about the normal 10
				for (int i = 0; i < 90; i++) slow.tick();
				Vec3 sd100 = slow.position().subtract(s0);
				log("slowed 100 ticks: moved x " + fmt(sd100.x) + " y " + fmt(sd100.y) + " (must be within ~0.4 of the normal 10 ticks: " + fmt(fd.x) + ", " + fmt(fd.y) + ")");
				fast.discard();
				slow.discard();
			}
			// ---- a slowed creeper's fuse burns slowly too (5.82.2)
			{
				var fast = new net.minecraft.world.entity.monster.Creeper(EntityType.CREEPER, level);
				var slow = new net.minecraft.world.entity.monster.Creeper(EntityType.CREEPER, level);
				fast.moveTo(spawn.getX() + 40.5, spawn.getY() + 1, spawn.getZ() + 0.5);
				slow.moveTo(spawn.getX() + 40.5, spawn.getY() + 1, spawn.getZ() + 8.5);
				level.addFreshEntity(fast);
				level.addFreshEntity(slow);
				TimeScale.slow(slow, "fuse", 0.1, 200, c, false);
				fast.ignite();
				slow.ignite();
				for (int i = 0; i < 20; i++) {
					fast.tick();
					slow.tick();
				}
				log("creeper fuse after 20 ticks: normal " + fmt(fast.getSwelling(1f)) + ", slowed 0.1 " + fmt(slow.getSwelling(1f)) + " (must be about 0.75, under 0.1)");
				fast.discard();
				slow.discard();
			}
			TimeScale.clear(z, "a");
			log("source a ended: scale " + fmt(TimeScale.scale(z)) + " (must be 0.60)");
			TimeScale.clear(z, "b");
			log("all ended: scale " + fmt(TimeScale.scale(z)) + ", speed x" + fmt(z.getAttributeValue(Attributes.MOVEMENT_SPEED) / speed0) + " (must be 1.00, 1.00)");

			// ---- players are never stopped
			TimeScale.slow(m, "stop", 0, 40, c, true);
			log("player stopped -> scale " + fmt(TimeScale.scale(m)) + " (must be " + fmt(AuraConfig.MAGE_CHRONO_PLAYER_MIN_SCALE) + ")");
			TimeScale.clear(m, "stop");

			// ---- a projectile: slowed, then its speed comes back
			arrow = new Arrow(EntityType.ARROW, level);
			arrow.moveTo(spawn.getX() + 0.5, spawn.getY() + 20, spawn.getZ() + 0.5);
			arrow.setDeltaMovement(new Vec3(1.0, 0, 0));
			level.addFreshEntity(arrow);
			TimeScale.slow(arrow, "t", 0.4, 40, c, false);
			double slowed = arrow.getDeltaMovement().x;
			boolean grav = arrow.isNoGravity();
			TimeScale.clear(arrow, "t");
			log("arrow slowed: x speed " + fmt(slowed) + ", gravity off " + grav + ", after " + fmt(arrow.getDeltaMovement().x) + ", gravity off "
					+ arrow.isNoGravity() + " (must be 0.40, true, 1.00, false)");
			TimeScale.slow(arrow, "stop", 0, 40, c, false);
			double held = arrow.getDeltaMovement().length();
			TimeScale.clear(arrow, "stop");
			log("arrow stopped: speed " + fmt(held) + ", after " + fmt(arrow.getDeltaMovement().x) + " (must be 0.00, 1.00)");

			// ---- 5.80.x projectile fixes: no tick while stopped, deflects, scaled drag, saved while held
			arrow.setDeltaMovement(new Vec3(1.0, 0, 0));
			TimeScale.slow(arrow, "stop", 0, 40, c, false);
			boolean noTick = TimeScale.skipTick(arrow);
			arrow.deflect(net.minecraft.world.entity.projectile.ProjectileDeflection.REVERSE, null, null, false);
			double heldAfterShield = arrow.getDeltaMovement().length();
			TimeScale.clear(arrow, "stop");
			log("stopped arrow: no tick " + noTick + ", speed after a shield " + fmt(heldAfterShield) + ", after " + fmt(arrow.getDeltaMovement().x)
					+ " (must be true, 0.00, -0.50)");
			arrow.setDeltaMovement(new Vec3(1.0, 0, 0));
			TimeScale.slow(arrow, "t", 0.4, 40, c, false);
			arrow.deflect(net.minecraft.world.entity.projectile.ProjectileDeflection.REVERSE, null, null, false);
			double shieldSlow = arrow.getDeltaMovement().x;
			boolean tickSlow = TimeScale.skipTick(arrow);
			TimeScale.clear(arrow, "t");
			log("slowed arrow: x after a shield " + fmt(shieldSlow) + ", ticks " + !tickSlow + ", after " + fmt(arrow.getDeltaMovement().x)
					+ " (must be -0.20, true, -0.50)");
			Vec3 drag = TimeScale.scaledChange(new Vec3(0.4, 0, 0), new Vec3(0.396, 0, 0), 0.4);
			Vec3 bounce = TimeScale.scaledChange(new Vec3(0.4, 0, 0), new Vec3(-0.04, 0, 0), 0.4);
			log("drag at 0.4: " + fmt(drag.x * 10000) + "e-4, bounce " + fmt(bounce.x) + " (must be 3984.00e-4, -0.04)");
			arrow.setNoGravity(true);
			arrow.setDeltaMovement(new Vec3(1.0, 0, 0));
			TimeScale.slow(arrow, "stop", 0, 40, c, false);
			Arrow loaded = new Arrow(EntityType.ARROW, level);
			for (String t : arrow.getTags()) loaded.addTag(t);
			loaded.setNoGravity(true);
			loaded.setDeltaMovement(Vec3.ZERO);
			TimeScale.onLoad(loaded);
			log("saved while stopped, loaded: speed " + fmt(loaded.getDeltaMovement().x) + ", gravity off " + loaded.isNoGravity() + ", tags left "
					+ loaded.getTags().size() + " (must be 1.00, true, 0)");
			TimeScale.clear(arrow, "stop");
			log("after: gravity off " + arrow.isNoGravity() + ", tags left " + arrow.getTags().size() + " (must be true, 0)");
			arrow.setNoGravity(false);
			arrow.setDeltaMovement(new Vec3(1.0, 0, 0));
			TimeScale.slow(arrow, "t", 0.25, 40, c, false);
			Arrow loaded2 = new Arrow(EntityType.ARROW, level);
			for (String t : arrow.getTags()) loaded2.addTag(t);
			loaded2.setNoGravity(true);
			loaded2.setDeltaMovement(arrow.getDeltaMovement());
			TimeScale.onLoad(loaded2);
			TimeScale.clear(arrow, "t");
			log("saved while slowed, loaded: speed " + fmt(loaded2.getDeltaMovement().x) + ", gravity off " + loaded2.isNoGravity()
					+ " (must be 1.00, false)");
			arrow.setDeltaMovement(new Vec3(1.0, 0, 0));
			TimeScale.slow(arrow, "t", 0.4, 40, c, false);
			arrow.setDeltaMovement(arrow.getDeltaMovement().scale(0.99)); // what its own tick does: air drag
			TimeScale.devTick(server);
			double dragged = arrow.getDeltaMovement().x;
			var bullet = new net.minecraft.world.entity.projectile.ShulkerBullet(EntityType.SHULKER_BULLET, level);
			bullet.moveTo(spawn.getX() + 0.5, spawn.getY() + 30, spawn.getZ() + 0.5);
			level.addFreshEntity(bullet);
			bullet.setDeltaMovement(new Vec3(0.3, 0, 0));
			TimeScale.slow(bullet, "t", 0.5, 40, c, false);
			bullet.setDeltaMovement(new Vec3(0.5, 0, 0)); // steering towards a heading
			TimeScale.devTick(server);
			double bulletX = bullet.getDeltaMovement().x;
			bullet.discard();
			TimeScale.clear(arrow, "t");
			log("ticked at 0.4: arrow x " + fmt(dragged * 1000) + "e-3, bullet x " + fmt(bulletX) + " (must be 398.40e-3, 0.32)");

			// ---- kept hits on a stopped mob land as one when time runs again
			z.setHealth(z.getMaxHealth());
			TimeScale.slow(z, "clock", 0, 80, c, true);
			boolean kept = TimeScale.keepHit(z, level.damageSources().playerAttack(c), 3);
			TimeScale.keepHit(z, level.damageSources().playerAttack(c), 4);
			float stored = TimeScale.devStored(z);
			float before = z.getHealth();
			log("stopped zombie: kept " + kept + ", stored " + fmt(stored) + ", hurt now " + fmt(z.getMaxHealth() - before) + ", AI runs "
					+ (TimeScale.skipAi(z) ? "no" : "yes") + " (must be true, 7.00, 0.00, no)");
			TimeScale.keepHit(z, level.damageSources().playerAttack(c), 100);
			log("store cap: " + fmt(TimeScale.devStored(z)) + " (must be " + fmt(AuraConfig.MAGE_CHRONO_CLOCK_STORE_CAP) + ")");
			z.setHealth(z.getMaxHealth());
			TimeScale.clear(z, "clock");
			log("time runs: zombie lost " + fmt(z.getMaxHealth() - z.getHealth()) + " (must be > 0), stored " + fmt(TimeScale.devStored(z))
					+ " (must be 0.00), gravity off " + z.isNoGravity() + " (must be false)");
			z.setHealth(z.getMaxHealth());

			// ---- Time Skip: x2 spells, the crit limit, strain, the slow after
			Mage.devSetMana(c, 60);
			Mage.devReady(c);
			boolean skip = Chronomancer.devSkipPress(c, now);
			double afterSkip = Mage.mana(c);
			log("Time Skip press " + skip + ", mana " + fmt(afterSkip) + ", spell factor " + fmt(Chronomancer.devCostFactor(c)) + ", fast "
					+ (c.getAttribute(Attributes.MOVEMENT_SPEED).getModifier(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("aurapoints", "chrono_skip")) != null)
					+ " (must be true, " + fmt(60 - AuraConfig.MAGE_CHRONO_SKIP_COST) + ", " + fmt(AuraConfig.MAGE_CHRONO_SKIP_SPELL_COST_FACTOR) + ", " + (AuraConfig.MAGE_CHRONO_SKIP_SPEED != 0) + ")");
			// 5.82.1: mobs crawl slower than players in a skip
			TimeScale.slow(z, "skiptest", Chronomancer.skipScale(z), 8, c, false);
			TimeScale.slow(m, "skiptest", Chronomancer.skipScale(m), 8, c, false);
			log("Time Skip slow: mob " + fmt(TimeScale.scale(z)) + ", player " + fmt(TimeScale.scale(m)) + " (must be "
					+ fmt(AuraConfig.MAGE_CHRONO_SKIP_MOB_SCALE) + ", " + fmt(Math.max(AuraConfig.MAGE_CHRONO_SKIP_PLAYER_SCALE, AuraConfig.MAGE_CHRONO_PLAYER_MIN_SCALE)) + ")");
			// ticket #31 (5.84.7): a slowed player falls at SLOWED_PLAYER_GRAVITY, the jump cut to its square root (same height)
			double g = AuraConfig.MAGE_CHRONO_SLOWED_PLAYER_GRAVITY;
			log("slowed player: gravity x" + fmt(m.getAttributeValue(Attributes.GRAVITY) / m.getAttributeBaseValue(Attributes.GRAVITY))
					+ ", jump x" + fmt(m.getAttributeValue(Attributes.JUMP_STRENGTH) / m.getAttributeBaseValue(Attributes.JUMP_STRENGTH))
					+ ", zombie gravity x" + fmt(z.getAttributeValue(Attributes.GRAVITY) / z.getAttributeBaseValue(Attributes.GRAVITY))
					+ " (must be " + fmt(g) + ", " + fmt(Math.sqrt(g)) + ", 1.00)");
			TimeScale.clear(z, "skiptest");
			TimeScale.clear(m, "skiptest");
			log("time runs again: player gravity x" + fmt(m.getAttributeValue(Attributes.GRAVITY) / m.getAttributeBaseValue(Attributes.GRAVITY))
					+ ", jump x" + fmt(m.getAttributeValue(Attributes.JUMP_STRENGTH) / m.getAttributeBaseValue(Attributes.JUMP_STRENGTH)) + " (must be 1.00, 1.00)");
			// 5.82.4: Confused (mobs miss, never players)
			{
				double chanceBefore = AuraConfig.MAGE_CHRONO_SKIP_CONFUSE_MISS_CHANCE;
				AuraConfig.MAGE_CHRONO_SKIP_CONFUSE_MISS_CHANCE = 1.0;
				try {
					boolean zc = Chronomancer.devConfuse(z), mc = Chronomancer.devConfuse(m);
					log("confuse: zombie " + zc + "/" + Chronomancer.confused(z) + ", player " + mc + "/" + Chronomancer.confused(m) + " (must be true/true, false/false)");
					boolean miss = Chronomancer.confusedMiss(m, level.damageSources().mobAttack(z));
					boolean shotNoMiss = Chronomancer.confusedMiss(m, level.damageSources().arrow(new Arrow(EntityType.ARROW, level), z));
					Zombie victim = new Zombie(EntityType.ZOMBIE, level);
					victim.moveTo(spawn.getX() + 0.5, spawn.getY() + 1, spawn.getZ() + 4.5, 0, 0);
					level.addFreshEntity(victim);
					victim.hurt(level.damageSources().mobAttack(z), 4);
					float victimLost = victim.getMaxHealth() - victim.getHealth();
					victim.discard();
					log("confused swing: misses " + miss + ", a shot is no swing " + !shotNoMiss + ", real hit took " + fmt(victimLost) + " (must be true, true, 0.00)");
					// a confused zombie's shot turns off; an unconfused owner's flies straight
					double[] angles = new double[2];
					for (int i = 0; i < 2; i++) {
						Arrow shot = new Arrow(EntityType.ARROW, level);
						shot.setOwner(i == 0 ? z : m);
						shot.moveTo(spawn.getX() + 0.5, spawn.getY() + 3, spawn.getZ() + 0.5, 0, 0);
						shot.setDeltaMovement(1.5, 0, 0);
						level.addFreshEntity(shot);
						Vec3 v = shot.getDeltaMovement();
						angles[i] = Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, v.x / v.length())))) + (Math.abs(v.length() - 1.5) > 1.0e-6 ? 1000 : 0);
						shot.discard();
					}
					log("confused shot off by " + fmt(angles[0]) + " deg (must be " + fmt(AuraConfig.MAGE_CHRONO_SKIP_CONFUSE_SPREAD_DEGREES / 2) + ".."
							+ fmt(AuraConfig.MAGE_CHRONO_SKIP_CONFUSE_SPREAD_DEGREES) + "), a player's shot " + fmt(angles[1]) + " (must be 0.00)");
				} finally {
					AuraConfig.MAGE_CHRONO_SKIP_CONFUSE_MISS_CHANCE = chanceBefore;
				}
			}
			Mage.devReady(c);
			Mage.boltPress(c, now + 1);
			log("Chrono Bolt during the skip cost " + fmt(afterSkip - Mage.mana(c)) + " (must be " + fmt(AuraConfig.MAGE_CHRONO_BOLT_COST * AuraConfig.MAGE_CHRONO_SKIP_SPELL_COST_FACTOR) + ")");
			Mage.boltRelease(c, now + 1);
			c.fallDistance = 1.5f;
			c.setOnGround(false);
			c.setSprinting(false);
			var hit = level.damageSources().playerAttack(c);
			float crit1 = Chronomancer.onMeleeHit(c, hit, 9), crit2 = Chronomancer.onMeleeHit(c, hit, 9);
			log("crits in a skip: first " + fmt(crit1) + ", second " + fmt(crit2) + " (must be 9.00, 6.00)");
			c.fallDistance = 0;
			c.setOnGround(true);
			Chronomancer.devSetStrain(c, 0.5f);
			Chronomancer.devTick(c, now + 2);
			log("strain grows: " + String.format(java.util.Locale.ROOT, "%.4f", Chronomancer.strain(c)) + " (must be "
					+ String.format(java.util.Locale.ROOT, "%.4f", 0.5 + 1.0 / AuraConfig.MAGE_CHRONO_STRAIN_FILL_TICKS) + ")");
			// strain hurts from HURT_AT on (5.79.1): the first hit the tick it gets there, the next a second later
			// (fake players take no damage: the hits are counted)
			Chronomancer.devSetStrain(c, AuraConfig.MAGE_CHRONO_STRAIN_HURT_AT - 3.5f / AuraConfig.MAGE_CHRONO_STRAIN_FILL_TICKS);
			int h0 = Chronomancer.devStrainHits;
			for (int t = 0; t < 3; t++) Chronomancer.devTick(c, now + 2);
			int h1 = Chronomancer.devStrainHits;
			Chronomancer.devTick(c, now + 2);
			int h2 = Chronomancer.devStrainHits;
			for (int t = 0; t < 19; t++) Chronomancer.devTick(c, now + 2);
			int h3 = Chronomancer.devStrainHits;
			Chronomancer.devTick(c, now + 2);
			int h4 = Chronomancer.devStrainHits;
			log("strain hits: below " + Math.round(AuraConfig.MAGE_CHRONO_STRAIN_HURT_AT * 100) + "% " + (h1 - h0) + ", on reaching it " + (h2 - h1)
					+ ", the next 19 ticks " + (h3 - h2) + ", a second after the first " + (h4 - h3) + " (must be 0, 1, 0, 1; each "
					+ fmt(AuraConfig.MAGE_CHRONO_STRAIN_DAMAGE_PER_SECOND) + ")");
			// cooldowns off (command or arena): no wear - strain stays, no hits (5.79.2)
			state.cooldownsDisabled = true;
			Chronomancer.devSetStrain(c, 0.95f);
			int f0 = Chronomancer.devStrainHits;
			for (int t = 0; t < 21; t++) Chronomancer.devTick(c, now + 2);
			log("cooldowns off: strain " + String.format(java.util.Locale.ROOT, "%.2f", Chronomancer.strain(c)) + ", hits " + (Chronomancer.devStrainHits - f0)
					+ " (must be 0.95, 0)");
			state.cooldownsDisabled = false;
			Chronomancer.devSetStrain(c, 0.5f);
			Chronomancer.skipRelease(c, now + 2);
			for (int t = 0; t < AuraConfig.MAGE_CHRONO_SKIP_TAP_TICKS + 2; t++) Chronomancer.devTick(c, now + 3 + t);
			log("tap ran out: skipping " + Chronomancer.skipping(c) + ", factor " + fmt(Chronomancer.devCostFactor(c)) + ", slowed after "
					+ fmt(TimeScale.scale(c)) + " (must be false, 1.00, " + fmt(Math.max(AuraConfig.MAGE_CHRONO_SKIP_AFTER_SCALE, AuraConfig.MAGE_CHRONO_PLAYER_MIN_SCALE)) + ")");
			TimeScale.clear(c, "after");
			// and no slow after a skip with cooldowns off
			state.cooldownsDisabled = true;
			Mage.devReady(c);
			Chronomancer.devSkipPress(c, now + 34 + AuraConfig.MAGE_CHRONO_SKIP_TAP_TICKS);
			Chronomancer.skipRelease(c, now + 34 + AuraConfig.MAGE_CHRONO_SKIP_TAP_TICKS);
			for (int t = 0; t < AuraConfig.MAGE_CHRONO_SKIP_TAP_TICKS + 2; t++) Chronomancer.devTick(c, now + 35 + AuraConfig.MAGE_CHRONO_SKIP_TAP_TICKS + t);
			log("cooldowns off, tap ran out: skipping " + Chronomancer.skipping(c) + ", slowed after " + fmt(TimeScale.scale(c)) + " (must be false, 1.00)");
			// ticket #25: no time limit either - held past MAX_TICKS it keeps running until you let go
			Mage.devReady(c);
			Mage.devSetMana(c, 60);
			Chronomancer.devSkipPress(c, now + 400);
			for (int t = 0; t < AuraConfig.MAGE_CHRONO_SKIP_MAX_TICKS + 40; t++) Chronomancer.devTick(c, now + 401 + t);
			boolean still = Chronomancer.skipping(c);
			Chronomancer.skipRelease(c, now + 600);
			for (int t = 0; t < AuraConfig.MAGE_CHRONO_SKIP_TAP_TICKS + 2; t++) Chronomancer.devTick(c, now + 601 + t);
			log("cooldowns off, held past the limit: still skipping " + still + ", after release " + Chronomancer.skipping(c) + " (must be true, false)");
			state.cooldownsDisabled = false;
			TimeScale.clear(c, "after");

			// ---- Delay: a hit inside the window is held back, then lands
			Mage.devSetMana(c, 60);
			Mage.devReady(c);
			boolean d = Chronomancer.devDelayPress(c, now + 40);
			Chronomancer.delayRelease(c, now + 40);
			float now0 = Chronomancer.onDamage(c, 5, level.damageSources().magic());
			log("Delay press " + d + ", window " + Chronomancer.devDelaying(c) + ", a hit of 5 lands now " + fmt(now0) + ", owed " + Chronomancer.devOwed(c)
					+ " (must be true, true, 0.00, 1)");
			float kill = Chronomancer.onDamage(c, 5, level.damageSources().fellOutOfWorld());
			log("the void is never held back: " + fmt(kill) + " (must be 5.00)");
			Chronomancer.devTickOwed(server, server.getTickCount() + AuraConfig.MAGE_CHRONO_DELAY_TICKS + 1);
			log("after the delay: owed " + Chronomancer.devOwed(c) + " (must be 0)");

			// ---- Rewind: back along the path, health back up (never down)
			Vec3 start = c.position();
			for (int i = 10; i >= 1; i--) Chronomancer.devRecord(c, start.add(i, 0, 0), 15f);
			c.setHealth(5);
			Mage.devSetMana(c, 60);
			Mage.devReady(c);
			Chronomancer.devDelayPress(c, now + 60);
			for (int t = 0; t < AuraConfig.MAGE_CHRONO_DELAY_HOLD_TICKS + 2; t++) Chronomancer.devTick(c, now + 60 + t);
			boolean rewinding = Chronomancer.devRewinding(c);
			Chronomancer.delayRelease(c, now + 70);
			double back = c.position().x - start.x;
			log("Rewind: rewinding " + rewinding + ", moved back " + fmt(back) + " blocks, health " + fmt(c.getHealth()) + " (must be true, > 0, " + fmt(Math.min(15f, 5f + AuraConfig.MAGE_CHRONO_REWIND_HEAL_MAX)) + ": capped)");
			c.moveTo(start.x, start.y, start.z);
			c.setHealth(18);
			for (int i = 3; i >= 1; i--) Chronomancer.devRecord(c, start.add(i, 0, 0), 4f);
			Mage.devReady(c);
			Chronomancer.devDelayPress(c, now + 80);
			for (int t = 0; t < AuraConfig.MAGE_CHRONO_DELAY_HOLD_TICKS + 2; t++) Chronomancer.devTick(c, now + 80 + t);
			Chronomancer.delayRelease(c, now + 90);
			log("Rewind to a hurt spot: health " + fmt(c.getHealth()) + " (must be 18.00: never down)");
			c.moveTo(start.x, start.y, start.z);

			// ---- Haste: running cooldowns tick faster, Ultimates don't
			AuraAbilities.setCooldown(c, Ability.FIREBALL, 100, now);
			AuraAbilities.setCooldown(c, Ability.SANCTUM, 100, now);
			Chronomancer.devHaste(c, now);
			int cut = (int) Math.round(20 * AuraConfig.MAGE_CHRONO_HASTE_COOLDOWN_FACTOR);
			log("haste: Fireball " + AuraAbilities.cooldownTicksLeft(c, Ability.FIREBALL, now) + ", Sanctum " + AuraAbilities.cooldownTicksLeft(c, Ability.SANCTUM, now)
					+ " (must be " + (100 - cut) + ", 100)");
			AuraAbilities.setCooldown(c, Ability.FIREBALL, 0, now);
			AuraAbilities.setCooldown(c, Ability.SANCTUM, 0, now);
			Mage.devSetMana(c, 60);
			Mage.devReady(c);
			Chronomancer.devFieldPress(c, now + 100);
			for (int t = 0; t < AuraConfig.MAGE_CHRONO_FIELD_HOLD_TICKS + 1; t++) Chronomancer.devTick(c, now + 100 + t);
			Chronomancer.fieldRelease(c, now + 110);
			Chronomancer.devTickZones(server, now + 111);
			log("Haste field: zones " + Chronomancer.devZones() + ", hasted " + Chronomancer.devHasted(c) + ", regen x" + fmt(Chronomancer.devRegenFactor(c))
					+ " (must be 1, true, " + fmt(AuraConfig.MAGE_CHRONO_HASTE_MANA_FACTOR) + ")");

			// ---- Chrono Bolt slows, Dilation pays back on a slowed target; Stasis stops a mob
			c.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, z.position().add(0, 1, 0));
			Mage.devSetMana(c, 40);
			Chronomancer.devBolt(c, false, now + 120);
			log("Chrono Bolt on the zombie: scale " + fmt(TimeScale.scale(z)) + " (must be " + fmt(AuraConfig.MAGE_CHRONO_BOLT_SCALE) + ")");
			double manaBefore = Mage.mana(c);
			Chronomancer.devBolt(c, true, now + 121);
			log("Stasis on a slowed zombie: scale " + fmt(TimeScale.scale(z)) + ", Dilation mana back " + fmt(Mage.mana(c) - manaBefore)
					+ " (must be 0.00, " + fmt(AuraConfig.MAGE_CHRONO_BOLT_COST * AuraConfig.MAGE_CHRONO_DILATION_REFUND) + ")");
			TimeScale.clear(z, "bolt");
			TimeScale.clear(z, "stasis");

			// ---- Stopped Clock: mobs near stop and keep hits
			z2 = new Zombie(EntityType.ZOMBIE, level);
			z2.moveTo(spawn.getX() + 0.5, spawn.getY() + 1, spawn.getZ() + 5.5);
			level.addFreshEntity(z2);
			Mage.devSetMana(c, 60);
			Mage.devReady(c);
			boolean clock = Chronomancer.devStoppedClock(c, now + 140);
			log("Stopped Clock " + clock + " winds up first: winding " + Chronomancer.devClockWinding(c) + ", zombie scale " + fmt(TimeScale.scale(z2))
					+ " (must be true, true, 1.00)");
			Chronomancer.devWindClock(c, now + 141);
			log("after the windup: zombie scale " + fmt(TimeScale.scale(z2)) + ", clock up " + Chronomancer.devClock(c) + ", winding " + Chronomancer.devClockWinding(c)
					+ " (must be 0.00, true, false)");

			// ---- leaving the branch ends what it had running
			Chronomancer.devSkipPress(c, now + 160);
			data.branchUsed.add(AuraType.MAGE);
			AuraCurrency.set(c, 1000);
			String back2 = Branch.pick(c, Branch.HEALER).getString();
			log("to Healer: '" + back2 + "', skipping " + Chronomancer.skipping(c) + ", zones " + Chronomancer.devZones() + ", clock " + Chronomancer.devClock(c)
					+ " (must be false, 0, false)");
			String again = Branch.pick(c, Branch.CHRONOMANCER).getString();
			log("Chronomancer again: '" + again + "', branch " + Branch.current(c) + " (must be CHRONOMANCER)");
		} catch (Exception ex) {
			AuraPoints.LOGGER.error("[chronotest] failed", ex);
		} finally {
			Chronomancer.devEndBranch(c);
			for (var e : new net.minecraft.world.entity.Entity[]{z, z2, arrow}) {
				if (e != null) e.discard();
			}
			Chronomancer.TEST_PLAYERS.clear();
			state.cooldownsDisabled = cooldownsBefore;
			data.aura = null;
			data.branches.remove(AuraType.MAGE);
			log("chronotest done");
		}
	}

	private static String fmt(double v) {
		return String.format(java.util.Locale.ROOT, "%.2f", v);
	}

	private static int staffLook(ServerPlayer p) {
		var cmd = p.getMainHandItem().get(net.minecraft.core.component.DataComponents.CUSTOM_MODEL_DATA);
		return cmd == null ? 0 : cmd.value();
	}

	private static void log(String what) {
		AuraPoints.LOGGER.info("[chronotest] {}", what);
	}
}
