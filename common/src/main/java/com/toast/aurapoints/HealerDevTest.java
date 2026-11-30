package com.toast.aurapoints;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.toast.aurapoints.AuraCurrency;
import com.toast.aurapoints.ability.Allies;
import com.toast.aurapoints.ability.AuraAbilities;
import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.ability.Branch;
import com.toast.aurapoints.ability.Healer;
import com.toast.aurapoints.ability.Mage;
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
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;

import java.util.UUID;

/**
 * DEV ONLY (aurapoints.devtest): /auradev healer - the Mage's Healer branch (5.72.0) and the arena ally rule on fake players:
 * the branch kit, heal rules (self half, Overflow), Mending Bolt damage x2 on undead, Purify (effects, lockdown penalty),
 * Spirit Tether share + mirror + multi weakening, the Bloom burst, the Sanctum reduction, and parties in a duel.
 * Logs [healertest] lines with "(must be X)".
 */
final class HealerDevTest {

	private HealerDevTest() {
	}

	private static final UUID HEALER = UUID.fromString("5d1e3c1a-0000-4000-8000-00000000c7b1");
	private static final UUID MATE = UUID.fromString("5d1e3c1a-0000-4000-8000-00000000c7b2");
	private static final UUID MATE2 = UUID.fromString("5d1e3c1a-0000-4000-8000-00000000c7b3");

	static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("auradev").then(Commands.literal("healer").executes(ctx -> {
			run(ctx.getSource().getServer());
			return 1;
		})));
	}

	private static void run(MinecraftServer server) {
		ServerLevel level = server.overworld();
		ServerPlayer h = FakePlayerFactory.get(level, new GameProfile(HEALER, "Healer"));
		ServerPlayer m = FakePlayerFactory.get(level, new GameProfile(MATE, "Mate"));
		ServerPlayer m2 = FakePlayerFactory.get(level, new GameProfile(MATE2, "Mate2"));
		var spawn = level.getSharedSpawnPos();
		h.moveTo(spawn.getX() + 0.5, spawn.getY() + 1, spawn.getZ() + 0.5, 0, 10);
		m.moveTo(spawn.getX() + 2.5, spawn.getY() + 1, spawn.getZ() + 0.5, 0, 10);
		m2.moveTo(spawn.getX() + 0.5, spawn.getY() + 1, spawn.getZ() + 2.5, 0, 10);
		AuraState state = AuraState.get(server);
		AuraPlayerData data = state.getOrCreate(h.getUUID());
		boolean cooldownsBefore = state.cooldownsDisabled;
		state.cooldownsDisabled = false;
		Zombie z = null;
		for (ServerPlayer f : new ServerPlayer[]{h, m, m2}) Healer.TEST_PLAYERS.put(f.getUUID(), f);
		try {
			data.aura = AuraType.MAGE;
			data.mastery.put(AuraType.MAGE, Math.max(AuraConfig.BRANCH_MASTERY_REQUIRED, 5));
			data.branches.put(AuraType.MAGE, Branch.HEALER);
			data.owned.addAll(Branch.HEALER.abilities());
			data.awakened.add(AuraType.MAGE);
			data.mageLevel = 1;
			data.mageMana = -1;
			data.mageWandGiven = true;
			h.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(AuraPoints.APPRENTICE_WAND.get()));
			long now = server.getTickCount();

			// ---- 5.72.2: the staff wears the branch's look (refreshed on the tick where now % 20 == 7)
			long lookTick = now - now % 20 + 27;
			Mage.tickPassives(h, data, lookTick);
			int healerLook = staffLook(h);
			data.branches.remove(AuraType.MAGE);
			Mage.tickPassives(h, data, lookTick + 20);
			int plainLook = staffLook(h);
			data.branches.put(AuraType.MAGE, Branch.HEALER);
			Mage.tickPassives(h, data, lookTick + 40);
			log("staff look Healer " + healerLook + ", no branch " + plainLook + ", Healer again " + staffLook(h) + " (must be "
					+ Mage.staffLook(Branch.HEALER) + ", 0, " + Mage.staffLook(Branch.HEALER) + ")");

			// ---- 5.72.4: back to the default spells and to the Healer again (both cost a switch; the free pick stays used)
			data.branchUsed.add(AuraType.MAGE);
			AuraCurrency.set(h, 1000);
			String back = Branch.pickDefault(h).getString();
			log("to default: '" + back + "', branch " + Branch.current(h) + ", Aura " + AuraCurrency.get(h) + " (must be null, "
					+ (1000 - AuraConfig.BRANCH_SWITCH_COST) + ")");
			String again2 = Branch.pickDefault(h).getString();
			log("default again: '" + again2 + "' (must refuse), Aura " + AuraCurrency.get(h) + " (must be " + (1000 - AuraConfig.BRANCH_SWITCH_COST) + ")");
			String healerAgain = Branch.pick(h, Branch.HEALER).getString();
			log("Healer again: '" + healerAgain + "', branch " + Branch.current(h) + ", Aura " + AuraCurrency.get(h) + " (must be HEALER, "
					+ (1000 - 2 * AuraConfig.BRANCH_SWITCH_COST) + ")");
			AuraPlayerData copy = AuraPlayerData.readNbt(data.writeNbt());
			log("save round trip: branchUsed " + copy.branchUsed + ", branch " + copy.branches.get(AuraType.MAGE) + " (must be [MAGE], HEALER)");

			// ---- the kit
			log("branch " + Branch.current(data) + ", has Purify " + AuraAbilities.hasAbility(data, Ability.PURIFY) + ", Arcane Orb "
					+ AuraAbilities.hasAbility(data, Ability.ARCANE_ORB) + ", keys " + AuraType.MAGE.keySlots(Branch.HEALER) + ", ult "
					+ Ultimates.of(AuraType.MAGE, Branch.HEALER) + " (must be HEALER, true, false, [PURIFY, SPIRIT_TETHER, BLOOM_ORB], SANCTUM)");
			log("Sanctum is an ultimate of " + Ultimates.auraOf(Ability.SANCTUM) + ", costs " + fmt(Mage.cost(Ability.SANCTUM)) + " (must be MAGE, "
					+ fmt(AuraConfig.MAGE_HEALER_SANCTUM_COST) + ")");

			// ---- heals: a friend full amount, yourself half, Overflow past full
			m.setHealth(10);
			float healed = Healer.heal(h, m, 4);
			log("heal a friend 4: +" + fmt(healed) + " -> " + fmt(m.getHealth()) + " (must be +4 -> 14)");
			h.setHealth(10);
			healed = Healer.heal(h, h, 4);
			log("heal yourself 4: +" + fmt(healed) + " (must be " + fmt(4 * AuraConfig.MAGE_HEALER_SELF_HEAL_FACTOR) + ")");
			m.setHealth(m.getMaxHealth());
			m.setAbsorptionAmount(0);
			Healer.heal(h, m, 6);
			log("overflow on a full friend: absorption " + fmt(m.getAbsorptionAmount()) + " (must be 6)");
			Healer.heal(h, m, 20);
			log("overflow capped: absorption " + fmt(m.getAbsorptionAmount()) + " (must be " + fmt(AuraConfig.MAGE_HEALER_OVERFLOW_MAX_ABSORB) + ")");
			m.setAbsorptionAmount(0);

			// ---- undead take double from Healer spells
			z = new Zombie(EntityType.ZOMBIE, level);
			z.moveTo(spawn.getX() + 4.5, spawn.getY() + 1, spawn.getZ() + 4.5);
			z.setNoAi(true);
			level.addFreshEntity(z);
			float zBefore = z.getHealth();
			z.invulnerableTime = 0;
			Healer.devBloom(h, z.position().add(0, 1, 0), 0.0);
			float zLost = zBefore - z.getHealth();
			log("bloom (no charge) on a zombie: lost " + fmt(zLost) + " (must be >= " + fmt(AuraConfig.MAGE_HEALER_BLOOM_MIN_DAMAGE * AuraConfig.MAGE_HEALER_UNDEAD_FACTOR * 0.99) + ")");

			// ---- Purify: poison + fire off, frozen/stunned free with Slowness, nulled free with Weakness
			m.addEffect(new MobEffectInstance(MobEffects.POISON, 200, 0));
			m.igniteForSeconds(5);
			com.toast.aurapoints.ability.Stun.stun(m, 100);
			boolean took = Healer.cleanse(m);
			log("purify: took " + took + ", poison " + m.hasEffect(MobEffects.POISON) + ", burning " + m.isOnFire() + ", stunned " + com.toast.aurapoints.ability.Stun.isStunned(m)
					+ ", slowness after the stun " + m.hasEffect(MobEffects.MOVEMENT_SLOWDOWN) + " (must be true, false, false, false, true)");
			m.removeAllEffects();

			// ---- Spirit Tether: share, mirror, weaker with two links
			Healer.devLink(h, m, now);
			h.setHealth(20);
			m.setHealth(20);
			m.invulnerableTime = 0;
			h.invulnerableTime = 0;
			float after = Healer.onDamage(m, 8, null);
			// the healer's half lands through hurt(): fake players can't be hurt, so only the friend's side is checked here
			log("tether, 8 damage on the friend: they keep " + fmt(after) + " (must be " + fmt(8 * (1 - AuraConfig.MAGE_HEALER_TETHER_SHARE)) + ")");
			h.setHealth(10);
			m.setHealth(10);
			m.heal(4);
			log("tether mirror: friend healed 4, healer " + fmt(h.getHealth()) + " (must be " + fmt(10 + 4 * AuraConfig.MAGE_HEALER_TETHER_MIRROR) + ")");
			Healer.devLink(h, m2, now);
			m.setHealth(20);
			h.setHealth(20);
			m.invulnerableTime = 0;
			h.invulnerableTime = 0;
			after = Healer.onDamage(m, 8, null);
			double weak = AuraConfig.MAGE_HEALER_TETHER_SHARE * (1 - AuraConfig.MAGE_HEALER_TETHER_MULTI_WEAKEN);
			log("two links: " + Healer.devLinks(h) + ", friend keeps " + fmt(after) + " (must be 2, " + fmt(8 * (1 - weak)) + ")");
			m.setHealth(20);
			m.invulnerableTime = 0;
			after = Healer.onDamage(m, 10, level.damageSources().playerAttack(m2));
			log("two links, 10 from a player: friend keeps " + fmt(after) + " (must be "
					+ fmt(10 * (1 - AuraConfig.MAGE_HEALER_TETHER_PVP_SHARE * (1 - AuraConfig.MAGE_HEALER_TETHER_MULTI_WEAKEN))) + ")");
			Healer.devCut(h);
			log("cut: links " + Healer.devLinks(h) + " (must be 0)");
			log("Sanctum cooldown " + Ability.SANCTUM.cooldownTicks() + " (must be " + AuraConfig.ULTIMATE_COOLDOWN_SECONDS * 20 + ")");

			// ---- 5.72.6 fixes
			long t = now + 200;
			boolean pressed = Healer.devPurifyPress(h, t);
			com.toast.aurapoints.ability.Stun.stun(h, 60);
			log("purify charge, then stunned: pressed " + pressed + ", still held " + Healer.devPurifyHeld(h) + " (must be true, false)");
			com.toast.aurapoints.ability.Stun.purify(h);
			t += Math.max(1, AuraConfig.MAGE_CAST_DELAY_TICKS) + 5;
			pressed = Healer.devPurifyPress(h, t);
			Mage.prismRelease(h, t);
			log("purify charge, Ultimate key released: pressed " + pressed + ", still held " + Healer.devPurifyHeld(h) + " (must be true, true)");
			Healer.purifyRelease(h, t);
			Healer.devLink(h, m, t);
			m.setHealth(20);
			float killed = Healer.onDamage(m, 1000, level.damageSources().genericKill());
			log("tether, /kill on the friend: they keep " + fmt(killed) + " (must be 1000.00: nothing passed on)");
			Healer.devCut(h);
			AuraCurrency.set(h, 1000);
			data.mageMana = -1; // full again (the Purify casts above spent it)
			t += 40;
			boolean dome = Healer.devSanctum(h, t);
			boolean inBefore = Healer.devInDome(h);
			Branch.pickDefault(h);
			log("Sanctum, then /aura branch default: cast " + dome + ", inside before " + inBefore + ", inside after " + Healer.devInDome(h)
					+ " (must be true, true, false)");
			Branch.pick(h, Branch.HEALER);

			// ---- the ally rule: a party in a duel are enemies, outside they're friends
			Allies.TEST_PARTY.add(h.getUUID());
			Allies.TEST_PARTY.add(m.getUUID());
			log("party outside the arena: allied " + Allies.allied(h, m) + ", friendly " + Allies.friendly(h, m) + " (must be true, true)");
		} catch (Exception ex) {
			log("FAILED: " + ex);
			AuraPoints.LOGGER.error("[healertest]", ex);
		} finally {
			Allies.TEST_PARTY.clear();
			Healer.devCut(h);
			Healer.TEST_PLAYERS.clear();
			if (z != null) z.discard();
			state.cooldownsDisabled = cooldownsBefore;
			com.toast.aurapoints.ability.Mage.onLogout(h);
			data.aura = null;
			data.owned.clear();
			data.branches.clear();
			data.awakened.clear();
			log("healertest part 1 done");
		}
		duelRule(server);
	}

	/** Two party members in a duel: not allies, not friends, an ability hit isn't blocked by party protection. */
	private static void duelRule(MinecraftServer server) {
		ServerLevel arena = com.toast.aurapoints.arena.Arena.level(server);
		if (arena == null) {
			log("duel rule: no arena level, skipped");
			return;
		}
		ServerPlayer a = FakePlayerFactory.get(arena, new GameProfile(UUID.fromString("5d1e3c1a-0000-4000-8000-00000000c7c1"), "PartyA"));
		ServerPlayer b = FakePlayerFactory.get(arena, new GameProfile(UUID.fromString("5d1e3c1a-0000-4000-8000-00000000c7c2"), "PartyB"));
		AuraState state = AuraState.get(server);
		state.getOrCreate(a.getUUID()).aura = AuraType.FIRE;
		state.getOrCreate(b.getUUID()).aura = AuraType.FROST;
		try {
			Allies.TEST_PARTY.add(a.getUUID());
			Allies.TEST_PARTY.add(b.getUUID());
			for (ServerPlayer p : new ServerPlayer[]{a, b}) {
				com.toast.aurapoints.arena.Duel.devTestPlayer(p);
				p.moveTo(com.toast.aurapoints.arena.Arena.LOBBY.x, com.toast.aurapoints.arena.Arena.LOBBY.y, com.toast.aurapoints.arena.Arena.LOBBY.z);
			}
			log("party before the duel: allied " + Allies.allied(a, b) + " (must be true)");
			com.toast.aurapoints.arena.Duel.challenge(a, b, 1, 0);
			com.toast.aurapoints.arena.Duel.accept(b);
			log("party in a duel: in " + com.toast.aurapoints.arena.Duel.isIn(a) + ", allied " + Allies.allied(a, b) + ", party " + Allies.party(a, b)
					+ ", friendly " + Allies.friendly(a, b) + " (must be true, false, false, false)");
		} finally {
			com.toast.aurapoints.arena.Duel.stop(server);
			Allies.TEST_PARTY.clear();
			state.getOrCreate(a.getUUID()).aura = null;
			state.getOrCreate(b.getUUID()).aura = null;
			log("healertest done");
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
		AuraPoints.LOGGER.info("[healertest] {}", what);
	}
}
