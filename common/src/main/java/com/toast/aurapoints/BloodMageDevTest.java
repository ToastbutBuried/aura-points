package com.toast.aurapoints;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.toast.aurapoints.ability.AuraAbilities;
import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.ability.AuraFx;
import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.ability.BloodMage;
import com.toast.aurapoints.ability.Branch;
import com.toast.aurapoints.ability.Mage;
import com.toast.aurapoints.ability.SpellMark;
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
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * DEV ONLY (aurapoints.devtest): /auradev bloodmage - the Mage's Blood Mage branch (5.89.0) on fake players and real
 * mobs: kit and staff look, Blood Lance (price, floor, charge), mana paid with health, Last Drop, Blood Boil, Blood Ward
 * (who heals it, caps, lockout), Blood Pact both ways, Borrowed Time, leaving the branch. Logs [bloodtest] lines with
 * "(must be X)". /auradev bloodmageshow plays the branch on you (aura-playtest).
 */
final class BloodMageDevTest {

	private BloodMageDevTest() {
	}

	private static final UUID MAGE = UUID.fromString("5d1e3c1a-0000-4000-8000-00000000b2a1");
	private static final UUID FOE = UUID.fromString("5d1e3c1a-0000-4000-8000-00000000b2a2");

	static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("auradev").then(Commands.literal("bloodmage").executes(ctx -> {
			run(ctx.getSource().getServer());
			return 1;
		})));
		dispatcher.register(Commands.literal("auradev").then(Commands.literal("bloodmageshow").executes(ctx -> show(ctx.getSource()))));
		dispatcher.register(Commands.literal("auradev").then(Commands.literal("boilshow").executes(ctx -> boil(ctx.getSource()))));
		dispatcher.register(Commands.literal("auradev").then(Commands.literal("spellmarks").executes(ctx -> marks(ctx.getSource()))));
	}

	/**
	 * /auradev bloodmageshow (aura-playtest): makes you a Blood Mage with three still zombies ahead. Ticks: lance 20, full
	 * lance 50, Boil 80 (bursts 130), Ward 160 with zombie hits at 180 and 200, Pact 250-350, Borrowed Time 380 with hits
	 * at 400/420, paid at 480.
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
		AuraPoints.LOGGER.info("[bloodshow] pick: {}", Branch.pick(p, Branch.BLOOD_MAGE).getString());
		com.toast.aurapoints.network.NetworkHandler.syncAura(p, data);
		com.toast.aurapoints.network.NetworkHandler.syncOwned(p, data);
		ServerLevel level = p.serverLevel();
		Vec3 look = Vec3.directionFromRotation(0, p.getYRot()), side = new Vec3(-look.z, 0, look.x);
		List<Zombie> zs = new ArrayList<>();
		for (int i = -1; i <= 1; i++) {
			Zombie z = new Zombie(EntityType.ZOMBIE, level);
			Vec3 at = p.position().add(look.scale(6)).add(side.scale(i * 2.2));
			z.moveTo(at.x, p.getY(), at.z, p.getYRot() + 180, 0);
			z.setNoAi(true);
			z.setPersistenceRequired();
			z.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(100);
			z.setHealth(100);
			level.addFreshEntity(z);
			zs.add(z);
		}
		Zombie mid = zs.get(1);
		Runnable aim = () -> {
			p.lookAt(EntityAnchorArgument.Anchor.EYES, mid.position().add(0, 1, 0));
			Mage.devReady(p);
		};
		AuraFx.later(server, 20, () -> {
			aim.run();
			BloodMage.devLance(p, 0, server.getTickCount());
		});
		AuraFx.later(server, 50, () -> {
			aim.run();
			BloodMage.devLance(p, 1, server.getTickCount());
		});
		AuraFx.later(server, 80, () -> {
			aim.run();
			BloodMage.devBoil(p, mid, server.getTickCount());
		});
		AuraFx.later(server, 160, () -> {
			aim.run();
			p.setHealth(8);
			Mage.devSetMana(p, 200);
			AuraPoints.LOGGER.info("[bloodshow] ward {}", BloodMage.devWard(p, server.getTickCount()));
		});
		for (int t : new int[]{180, 200}) AuraFx.later(server, t, () -> {
			p.invulnerableTime = 0;
			p.hurt(level.damageSources().mobAttack(mid), 8);
			AuraPoints.LOGGER.info("[bloodshow] hit in the ward, health {}", p.getHealth());
		});
		AuraFx.later(server, 250, () -> {
			aim.run();
			p.setHealth(6);
			Mage.devSetMana(p, 200);
			BloodMage.devBind(p, mid, false, server.getTickCount());
		});
		AuraFx.later(server, 380, () -> {
			aim.run();
			p.setHealth(p.getMaxHealth());
			Mage.devSetMana(p, 200);
			AuraPoints.LOGGER.info("[bloodshow] borrowed time {}", BloodMage.devBorrow(p, server.getTickCount()));
		});
		for (int t : new int[]{400, 420}) AuraFx.later(server, t, () -> {
			p.invulnerableTime = 0;
			p.hurt(level.damageSources().mobAttack(mid), 5);
			AuraPoints.LOGGER.info("[bloodshow] owed {}, health {}", BloodMage.devOwed(p), p.getHealth());
		});
		return 1;
	}

	/**
	 * /auradev boilshow (aura-playtest): Blood Boil on three real zombies at tick 20: one that can't move, one that walks at
	 * you and one that falls. Logs when each was hurt and for how much. Ends with the mark on your own screen (tick 90).
	 */
	private static int boil(CommandSourceStack src) {
		ServerPlayer p = src.getPlayer();
		if (p == null) return 0;
		MinecraftServer server = src.getServer();
		ServerLevel level = p.serverLevel();
		Vec3 look = Vec3.directionFromRotation(0, p.getYRot()), side = new Vec3(-look.z, 0, look.x);
		String[] names = {"still", "walking", "falling"};
		for (int i = 0; i < 3; i++) {
			String name = names[i];
			Zombie z = new Zombie(EntityType.ZOMBIE, level);
			Vec3 at = p.position().add(look.scale(i == 1 ? 13 : 8)).add(side.scale((i - 1) * 5));
			z.moveTo(at.x, p.getY() + (i == 2 ? 14 : 0), at.z, p.getYRot() + 180, 0);
			z.setNoAi(true);
			z.setPersistenceRequired();
			z.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(100);
			z.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.FOLLOW_RANGE).setBaseValue(40);
			z.setHealth(100);
			level.addFreshEntity(z);
			int kind = i;
			AuraFx.later(server, 110, z::discard);
			AuraFx.later(server, 20, () -> {
				if (kind > 0) z.setNoAi(false);
				if (kind == 1) z.setTarget(p);
				Vec3 from = z.position();
				BloodMage.devBoil(p, z, server.getTickCount());
				boolean[] told = {false};
				for (int t = 1; t <= 60; t++) {
					int tick = t;
					AuraFx.later(server, t, () -> {
						if (told[0] || z.getHealth() >= 100) return;
						told[0] = true;
						AuraPoints.LOGGER.info("[boilshow] {}: hurt {} after {} ticks, {} blocks from where it began", name, fmt(100 - z.getHealth()), tick, fmt((float) z.position().distanceTo(from)));
					});
				}
			});
		}
		AuraFx.later(server, 90, () -> SpellMark.put(p, SpellMark.Kind.BOIL, 50));
		return 1;
	}

	/** /auradev spellmarks (aura-playtest): every "you're being spelled" mark on you, two seconds each, then three at once. */
	private static int marks(CommandSourceStack src) {
		ServerPlayer p = src.getPlayer();
		if (p == null) return 0;
		int at = 10;
		for (SpellMark.Kind k : SpellMark.Kind.values()) {
			AuraFx.later(src.getServer(), at, () -> SpellMark.put(p, k, 40));
			at += 45;
		}
		AuraFx.later(src.getServer(), at, () -> {
			SpellMark.put(p, SpellMark.Kind.HEX, 80);
			SpellMark.put(p, SpellMark.Kind.SLOW, 60);
			SpellMark.put(p, SpellMark.Kind.BOIL, 50);
		});
		return 1;
	}

	private static void run(MinecraftServer server) {
		ServerLevel level = server.overworld();
		ServerPlayer c = FakePlayerFactory.get(level, new GameProfile(MAGE, "BloodMage"));
		ServerPlayer m = FakePlayerFactory.get(level, new GameProfile(FOE, "BloodFoe"));
		var spawn = level.getSharedSpawnPos();
		double sx = spawn.getX() + 0.5, sy = Math.min(level.getMaxBuildHeight() - 20, spawn.getY() + 60), sz = spawn.getZ() + 0.5;
		c.moveTo(sx, sy, sz, -90, 0);
		m.moveTo(sx, sy + 12, sz + 3, -90, 0);
		AuraState state = AuraState.get(server);
		AuraPlayerData data = state.getOrCreate(c.getUUID());
		AuraPlayerData mdata = state.getOrCreate(m.getUUID());
		boolean cooldownsBefore = state.cooldownsDisabled;
		state.cooldownsDisabled = false;
		List<Entity> spawned = new ArrayList<>();
		for (ServerPlayer f : new ServerPlayer[]{c, m}) BloodMage.TEST_PLAYERS.put(f.getUUID(), f);
		try {
			data.aura = AuraType.MAGE;
			data.mastery.put(AuraType.MAGE, Math.max(AuraConfig.BRANCH_MASTERY_REQUIRED, 5));
			data.branches.put(AuraType.MAGE, Branch.BLOOD_MAGE);
			data.owned.addAll(Branch.BLOOD_MAGE.abilities());
			data.awakened.add(AuraType.MAGE);
			data.mageLevel = 1;
			data.mageMana = -1;
			data.mageWandGiven = true;
			mdata.aura = AuraType.FIRE;
			c.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(AuraPoints.APPRENTICE_WAND.get()));
			long now = server.getTickCount();
			float max = c.getMaxHealth();

			log("branch " + Branch.current(data) + ", has Ward " + AuraAbilities.hasAbility(data, Ability.BLOOD_WARD) + ", Arcane Orb "
					+ AuraAbilities.hasAbility(data, Ability.ARCANE_ORB) + ", keys " + AuraType.MAGE.keySlots(Branch.BLOOD_MAGE) + ", ult "
					+ Ultimates.of(AuraType.MAGE, Branch.BLOOD_MAGE) + " (must be BLOOD_MAGE, true, false, [BLOOD_BOIL, BLOOD_WARD, BLOOD_PACT], BORROWED_TIME)");
			Mage.tickPassives(c, data, now - now % 20 + 27);
			var cmd = c.getMainHandItem().get(net.minecraft.core.component.DataComponents.CUSTOM_MODEL_DATA);
			log("staff look " + (cmd == null ? 0 : cmd.value()) + " (must be 8)");

			// ---- Blood Lance: health for damage, never the last of it
			Zombie z = zombie(level, sx + 5, sy, sz, spawned);
			c.lookAt(EntityAnchorArgument.Anchor.EYES, z.position().add(0, 1, 0));
			Mage.devSetMana(c, 50);
			c.setHealth(max);
			boolean paid = BloodMage.devLancePress(c);
			log("lance price: paid " + paid + ", health lost " + fmt(max - c.getHealth()) + ", mana " + fmt(Mage.mana(c)) + " (must be true, " + fmt(AuraConfig.MAGE_BLOOD_LANCE_HEALTH) + ", 50.00)");
			c.setHealth(max);
			BloodMage.devLance(c, 0, now);
			log("lance tap: " + fmt(100 - z.getHealth()) + " (must be " + vs(z, AuraConfig.MAGE_BLOOD_LANCE_DAMAGE) + ")");
			fresh(z);
			BloodMage.devLance(c, 1, now);
			log("lance full: " + fmt(100 - z.getHealth()) + " (must be " + vs(z, AuraConfig.MAGE_BLOOD_LANCE_CHARGED_DAMAGE) + ")");
			c.setHealth(2.5f);
			log("lance at 2.5 health: paid " + BloodMage.devLancePress(c) + ", health " + fmt(c.getHealth()) + " (must be false, 2.50)");

			// ---- the staff itself: press, hold past the charge time, release
			c.setHealth(max);
			fresh(z);
			Mage.devReady(c);
			boolean pressed = Mage.boltPress(c, now);
			for (int t = 1; t <= AuraConfig.MAGE_BOLT_HOLD_TICKS + 10; t++) Mage.devTick(c, now + t);
			float drained = max - c.getHealth();
			Mage.boltRelease(c, now + 30);
			log("staff held 10 ticks past the charge: pressed " + pressed + ", health paid " + fmt(drained) + ", hit " + fmt(100 - z.getHealth())
					+ " (must be true, about " + fmt(AuraConfig.MAGE_BLOOD_LANCE_HEALTH + 11 * AuraConfig.MAGE_BLOOD_LANCE_DRAIN_HEALTH) + ", between the two lances)");

			// ---- out of mana: the rest comes out of health
			c.setHealth(max);
			Mage.devSetMana(c, 4);
			boolean spent = BloodMage.devSpend(c, 14);
			log("14 mana with 4 left: " + spent + ", mana " + fmt(Mage.mana(c)) + ", health lost " + fmt(max - c.getHealth()) + " (must be true, 0.00, " + fmt(10 * AuraConfig.MAGE_BLOOD_HEALTH_PER_MANA) + ")");
			c.setHealth(3);
			Mage.devSetMana(c, 4);
			log("the same at 3 health: " + BloodMage.devSpend(c, 14) + ", mana " + fmt(Mage.mana(c)) + ", health " + fmt(c.getHealth()) + " (must be false, 4.00, 3.00)");

			// ---- Last Drop
			c.setHealth(max);
			float full = BloodMage.devPower(c);
			c.setHealth(max / 2);
			log("last drop: full " + fmt(full) + ", half " + fmt(BloodMage.devPower(c)) + " (must be 1.00, " + fmt(1 + AuraConfig.MAGE_BLOOD_LAST_DROP_BONUS / 2) + ")");
			c.setHealth(max);

			// ---- Blood Boil: holding still = half and no burst; moving too far (up and down here) = the full burst over it
			// and its neighbour, not one out of reach; the first moment is free; Purify stops it
			Zombie near = zombie(level, sx + 5, sy, sz + 2, spawned), far = zombie(level, sx + 5, sy, sz + 8, spawned);
			double zx = z.getX(), zy = z.getY(), zz = z.getZ(), hop = AuraConfig.MAGE_BLOOD_BOIL_MOB_MOVE_BLOCKS * 0.4, phop = AuraConfig.MAGE_BLOOD_BOIL_MOVE_BLOCKS * 0.4;
			fresh(z);
			BloodMage.devBoil(c, z, now - AuraConfig.MAGE_BLOOD_BOIL_TICKS + 1);
			BloodMage.devTickAll(server);
			log("boiling: " + BloodMage.devBoiling(z) + ", marked " + SpellMark.has(z, SpellMark.Kind.BOIL) + ", hurt " + fmt(100 - z.getHealth()) + " (must be true, true, 0.00)");
			BloodMage.endForTest(z);
			BloodMage.devTickAll(server);
			log("held still: target " + fmt(100 - z.getHealth()) + ", neighbour " + fmt(100 - near.getHealth()) + ", marked " + SpellMark.has(z, SpellMark.Kind.BOIL)
					+ " (must be " + vs(z, AuraConfig.MAGE_BLOOD_BOIL_STILL_DAMAGE) + ", 0.00, false)");
			fresh(z);
			BloodMage.devBoil(c, z, now - AuraConfig.MAGE_BLOOD_BOIL_GRACE_TICKS);
			for (int i = 1; i <= 2; i++) {
				z.setPos(zx, zy + (i % 2) * hop, zz);
				BloodMage.devTickAll(server);
			}
			log("moved 0.8 of the limit: boiling " + BloodMage.devBoiling(z) + ", hurt " + fmt(100 - z.getHealth()) + " (must be true, 0.00)");
			z.setPos(zx, zy + hop, zz);
			BloodMage.devTickAll(server);
			log("moved too far: target " + fmt(100 - z.getHealth()) + ", neighbour " + fmt(100 - near.getHealth()) + ", far " + fmt(100 - far.getHealth()) + ", boiling " + BloodMage.devBoiling(z) + ", marked "
					+ SpellMark.has(z, SpellMark.Kind.BOIL) + " (must be " + vs(z, AuraConfig.MAGE_BLOOD_BOIL_DAMAGE) + ", " + vs(z, AuraConfig.MAGE_BLOOD_BOIL_SPLASH) + ", 0.00, false, false)");
			fresh(z);
			BloodMage.devBoil(c, z, now);
			for (int i = 1; i <= 6; i++) {
				z.setPos(zx, zy + (i % 2) * hop, zz);
				BloodMage.devTickAll(server);
			}
			log("moved in the free first moment: boiling " + BloodMage.devBoiling(z) + ", hurt " + fmt(100 - z.getHealth()) + " (must be true, 0.00)");
			BloodMage.purify(z);
			z.setPos(zx, zy, zz);
			double my = m.getY();
			BloodMage.devBoil(c, m, now - AuraConfig.MAGE_BLOOD_BOIL_GRACE_TICKS);
			boolean[] boils = new boolean[3];
			for (int i = 1; i <= 3; i++) {
				m.setPos(m.getX(), my + (i % 2) * phop, m.getZ());
				BloodMage.devTickAll(server);
				boils[i - 1] = BloodMage.devBoiling(m);
			}
			log("a player's limit: boiling after 0.4, 0.8, 1.2 of it " + boils[0] + ", " + boils[1] + ", " + boils[2] + " (must be true, true, false)");
			m.setPos(m.getX(), my, m.getZ());
			BloodMage.devBoil(c, z, now);
			log("purified: " + BloodMage.purify(z) + ", boiling " + BloodMage.devBoiling(z) + " (must be true, false)");

			// ---- Blood Ward
			Mage.devSetMana(c, 100);
			Mage.devReady(c);
			c.setHealth(5);
			c.getFoodData().setFoodLevel(20);
			c.getFoodData().setSaturation(0);
			double manaBefore = Mage.mana(c);
			boolean up = BloodMage.devWard(c, now);
			log("ward up " + up + ", mana used " + fmt(manaBefore - Mage.mana(c)) + " (must be true, " + fmt(AuraConfig.MAGE_BLOOD_WARD_COST) + ")");
			var bite = level.damageSources().mobAttack(z);
			log("fall in the ward " + fmt(BloodMage.onWard(c, 5, level.damageSources().fall())) + ", own hit " + fmt(BloodMage.onWard(c, 5, level.damageSources().playerAttack(c)))
					+ ", a zombie's " + fmt(BloodMage.onWard(c, 6, bite)) + ", one right after " + fmt(BloodMage.onWard(c, 6, bite)) + " (must be 5.00, 5.00, 0.00, 0.00)");
			log("healed so far " + fmt(BloodMage.devWardHealed(c)) + " (must be " + fmt(Math.min(AuraConfig.MAGE_BLOOD_WARD_HIT_CAP, 6 * AuraConfig.MAGE_BLOOD_WARD_HEAL_SHARE)) + ")");
			for (int i = 0; i < 4; i++) {
				BloodMage.devWardGap(c);
				double healedBefore = BloodMage.devWardHealed(c);
				BloodMage.onWard(c, 100, bite);
				if (i == 0) log("a big hit heals " + fmt(BloodMage.devWardHealed(c) - healedBefore) + " (must be " + fmt(AuraConfig.MAGE_BLOOD_WARD_HIT_CAP) + ")");
			}
			log("after four big hits: still up " + BloodMage.warded(c) + ", next hit " + fmt(BloodMage.onWard(c, 5, bite)) + " (must be false, 5.00)");
			Mage.devReady(c);
			log("again at once " + BloodMage.devWard(c, now + 1) + " (must be false)");

			// ---- Blood Pact: both ways, nothing made or lost
			BloodMage.forget(c);
			c.setHealth(max / 4);
			fresh(z);
			BloodMage.devBind(c, z, false, now);
			float sum = c.getHealth() + z.getHealth();
			for (int i = 0; i < 10; i++) BloodMage.devTickAll(server);
			log("pact with a healthy zombie: took " + fmt(100 - z.getHealth()) + ", sum changed " + fmt(c.getHealth() + z.getHealth() - sum) + " (must be about " + fmt(AuraConfig.MAGE_BLOOD_PACT_FLOW)
					+ ", about 0.00)");
			for (int i = 0; i < 89 && BloodMage.devBound(c); i++) BloodMage.devTickAll(server);
			log("pact over: moved " + fmt(100 - z.getHealth()) + ", bound " + BloodMage.devBound(c) + " (must be at most " + fmt(AuraConfig.MAGE_BLOOD_PACT_MOB_CAP) + ")");
			BloodMage.forget(c);
			c.setHealth(max);
			z.setHealth(10);
			BloodMage.devBind(c, z, false, now);
			for (int i = 0; i < 10; i++) BloodMage.devTickAll(server);
			log("pact with a hurt zombie: gave " + fmt(max - c.getHealth()) + ", zombie " + fmt(z.getHealth()) + " (must be " + fmt(AuraConfig.MAGE_BLOOD_PACT_FLOW) + ", " + fmt(10 + AuraConfig.MAGE_BLOOD_PACT_FLOW) + ")");
			Mage.devReady(c);
			BloodMage.devPactPress(c, now + 5);
			log("pressed again: bound " + BloodMage.devBound(c) + " (must be false)");

			// ---- Borrowed Time
			c.setHealth(max);
			fresh(z);
			Mage.devSetMana(c, 100);
			Mage.devReady(c);
			boolean on = BloodMage.devBorrow(c, server.getTickCount());
			float a1 = BloodMage.onDebt(c, 8, bite), voidHit = BloodMage.onDebt(c, 8, level.damageSources().fellOutOfWorld());
			log("borrowed " + on + ": hit " + fmt(a1) + ", the void " + fmt(voidHit) + ", owed " + fmt(BloodMage.devOwed(c)) + " (must be true, 0.00, 8.00, 8.00)");
			BloodMage.devLance(c, 0, now);
			log("after a lance: owed " + fmt(BloodMage.devOwed(c)) + " (must be " + fmt(8 - AuraConfig.MAGE_BLOOD_LANCE_DAMAGE * AuraConfig.MAGE_BLOOD_TIME_PAYBACK) + ")");
			float owed = (float) BloodMage.devOwed(c);
			BloodMage.devEndBranch(c);
			log("left the branch: paid " + fmt(max - c.getHealth()) + ", owed " + fmt(BloodMage.devOwed(c)) + " (must be " + fmt(owed) + ", -1.00)");
			log("theft: a Black Mage can take a Blood Ward " + com.toast.aurapoints.ability.BlackMage.devStealable(Ability.BLOOD_WARD) + " (must be false)");
		} catch (Exception ex) {
			AuraPoints.LOGGER.error("[bloodtest] failed", ex);
		} finally {
			BloodMage.forget(c);
			for (Entity e : spawned) e.discard();
			BloodMage.TEST_PLAYERS.clear();
			state.cooldownsDisabled = cooldownsBefore;
			data.aura = null;
			data.branches.remove(AuraType.MAGE);
			mdata.aura = null;
			// the ward heals the tick after the hit: three of them (3, 6 and the last 1 of the 10)
			com.toast.aurapoints.ability.AuraFx.later(server, 2, () -> {
				log("saturation from the ward's three heals " + fmt(c.getFoodData().getSaturationLevel()) + " (must be " + fmt(3 * AuraConfig.MAGE_BLOOD_WARD_SATURATION) + ")");
				log("bloodtest done");
			});
		}
	}

	private static Zombie zombie(ServerLevel level, double x, double y, double z, List<Entity> spawned) {
		Zombie e = new Zombie(EntityType.ZOMBIE, level);
		e.moveTo(x, y, z, 90, 0);
		e.setNoAi(true);
		var attrs = net.minecraft.world.entity.ai.attributes.Attributes.ARMOR;
		if (e.getAttribute(attrs) != null) e.getAttribute(attrs).setBaseValue(0);
		e.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(100);
		e.setHealth(100);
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

	private static void log(String what) {
		AuraPoints.LOGGER.info("[bloodtest] {}", what);
	}
}
