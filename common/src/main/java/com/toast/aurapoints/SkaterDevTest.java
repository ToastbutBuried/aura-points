package com.toast.aurapoints;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.toast.aurapoints.ability.AuraAbilities;
import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.ability.AuraFx;
import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.ability.Branch;
import com.toast.aurapoints.ability.CastMode;
import com.toast.aurapoints.ability.SkateState;
import com.toast.aurapoints.ability.Skater;
import com.toast.aurapoints.ability.Stun;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.data.AuraPlayerData;
import com.toast.aurapoints.data.AuraState;
import com.toast.aurapoints.shim.neoforge.common.util.FakePlayerFactory;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;

import java.util.Locale;
import java.util.UUID;

/**
 * DEV ONLY (aurapoints.devtest): /auradev skater - Frost's Skater branch on a fake player: the kit, skates on and off, the step
 * height, Momentum from real movement, a teleport that must not count, the soft landing, a stun. Logs [skatertest] lines with
 * "(must be X)". /auradev skaterset: the branch for whoever runs it.
 */
final class SkaterDevTest {

	private SkaterDevTest() {
	}

	private static final UUID ID = UUID.fromString("5d1e3c1a-0000-4000-8000-00000000b5f7");

	static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("auradev").requires(s -> s.hasPermission(4))
				.then(Commands.literal("skater").executes(ctx -> {
					run(ctx.getSource().getServer());
					return 1;
				}))
				.then(Commands.literal("skaterset").executes(ctx -> {
					ServerPlayer p = ctx.getSource().getPlayerOrException();
					AuraPlayerData d = kit(p);
					d.awakened.add(AuraType.FROST);
					AuraState.get(p.getServer()).cooldownsDisabled = true;
					com.toast.aurapoints.network.NetworkHandler.syncAura(p, d);
					com.toast.aurapoints.network.NetworkHandler.syncOwned(p, d);
					return 1;
				}))
				.then(Commands.literal("skatermove").then(Commands.argument("move", com.mojang.brigadier.arguments.StringArgumentType.word()).executes(ctx ->
						move(ctx.getSource().getPlayerOrException(), com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "move"))))));
	}

	/** One of the moves for whoever runs it, with two targets where it should hit; a second and a half later: what it did to them. */
	private static int move(ServerPlayer p, String name) {
		if (name.startsWith("avalanche") || name.equals("leap")) return avalanche(p);
		ServerLevel level = p.serverLevel();
		if (name.equals("bury")) {
			for (int i = -1; i <= 1; i++) {
				var e = (i == 0 ? net.minecraft.world.entity.EntityType.COW : net.minecraft.world.entity.EntityType.ZOMBIE).create(level);
				e.moveTo(p.getX() + i * 2.5, p.getY(), p.getZ() + 5, 180, 0);
				if (i != 0) e.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.LEATHER_HELMET));
				level.addFreshEntity(e);
				com.toast.aurapoints.ability.Avalanche.devBury(e);
				int which = i;
				AuraFx.later(p.getServer(), 45, () -> {
					log("bury " + which + " at " + e.position() + " buried " + com.toast.aurapoints.ability.Avalanche.buried(e));
					e.discard();
				});
			}
			return 1;
		}
		AuraState state = AuraState.get(p.getServer());
		Ability ability = switch (name) {
			case "stop", "ramp" -> Ability.GLIDE;
			case "drop", "sweep", "slash", "whirl", "lance", "lancekill" -> Ability.SKATE_SLASH;
			default -> Ability.SLICK;
		};
		CastMode mode = switch (name) {
			case "stop", "whirl", "burst" -> CastMode.SNEAK;
			case "ramp", "lance", "lancekill", "wall" -> CastMode.CHARGED;
			default -> CastMode.TAP;
		};
		// {ahead, to the side} of the two
		double[][] spots = switch (name) {
			case "stop" -> new double[][]{{4, 0.5}, {-3, 0}};
			case "slash" -> new double[][]{{3, 1.3}, {4.5, -1.3}};
			case "drop" -> new double[][]{{9, 2}, {12, -2}, {15, 2}, {18, -2}};
			// one on the slick, one just as near but beside it
			case "sweep" -> new double[][]{{5, 1.2}, {5, -1.6}, {9.5, 1.2}};
			case "whirl" -> new double[][]{{1.5, 1.2}, {-1, -1.5}};
			case "lance", "lancekill" -> new double[][]{{6, 0}, {8, 0.3}, {10.5, -0.3}};
			case "slick" -> new double[][]{{9, 0.5}, {9, 5}};
			case "burst" -> new double[][]{{-5, 0}, {-5, 3}};
			case "wall" -> new double[][]{{8.2, 0.8}, {9, -1}};
			default -> new double[0][];
		};
		float yaw = (float) Math.toRadians(p.getYRot());
		var fwd = new net.minecraft.world.phys.Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
		var mobs = new java.util.ArrayList<net.minecraft.world.entity.monster.Husk>();
		var from = new java.util.ArrayList<net.minecraft.world.phys.Vec3>();
		for (double[] s : spots) {
			var e = net.minecraft.world.entity.EntityType.HUSK.create(level);
			var at = p.position().add(fwd.scale(s[0])).add(-fwd.z * s[1], 0, fwd.x * s[1]);
			e.moveTo(at.x, Math.floor(p.getY() + 0.1), at.z, p.getYRot() + 180, 0);
			double health = name.equals("lancekill") ? 10 : 200;
			e.getAttribute(Attributes.MAX_HEALTH).setBaseValue(health);
			e.getAttribute(Attributes.ARMOR).setBaseValue(0);
			e.getAttribute(Attributes.FOLLOW_RANGE).setBaseValue(0);
			if (!name.equals("slick")) e.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
			e.setHealth((float) health);
			e.setSilent(true);
			level.addFreshEntity(e);
			mobs.add(e);
			from.add(e.position());
		}
		state.cooldownsDisabled = true;
		double m = Skater.momentum(p);
		// the chains: their first half now, the slash a moment later
		int wait = name.equals("drop") ? 8 : 0;
		if (name.equals("drop")) AuraAbilities.tryActivate(p, Ability.GLIDE, p.getServer().getTickCount(), CastMode.CHARGED);
		if (name.equals("sweep")) com.toast.aurapoints.ability.SkateMoves.devSlick(p, p.position().add(fwd.scale(5)));
		boolean[] fired = {false};
		Runnable cast = () -> {
			fired[0] = AuraAbilities.tryActivate(p, ability, p.getServer().getTickCount(), mode);
			if (name.equals("drop") || name.equals("sweep")) log(name + ": chain " + com.toast.aurapoints.ability.Chains.active(p) + ", going: " + com.toast.aurapoints.ability.SkateMoves.devState(p));
		};
		if (wait == 0) cast.run();
		else AuraFx.later(p.getServer(), wait, cast);
		AuraFx.later(p.getServer(), 30, () -> {
			StringBuilder out = new StringBuilder();
			for (int i = 0; i < mobs.size(); i++) {
				var e = mobs.get(i);
				out.append(String.format(Locale.ROOT, " | target %d lost %.1f, moved %.1f, frozen %d", i, e.getMaxHealth() - e.getHealth(), e.position().distanceTo(from.get(i)), e.getTicksFrozen()));
				e.discard();
			}
			log("move " + name + " fired " + fired[0] + ", momentum " + fmt(m) + " -> " + fmt(Skater.momentum(p)) + ", standing: " + com.toast.aurapoints.ability.SkateMoves.devState(p) + out);
		});
		return 1;
	}

	/** The Ultimate through its key, with a crowd in its way; every second and at the end: where they are and what it did. */
	private static int avalanche(ServerPlayer p) {
		ServerLevel level = p.serverLevel();
		kit(p).awakened.add(AuraType.FROST);
		AuraState.get(p.getServer()).cooldownsDisabled = true;
		float yaw = (float) Math.toRadians(p.getYRot());
		var fwd = new net.minecraft.world.phys.Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
		var mobs = new java.util.ArrayList<net.minecraft.world.entity.Mob>();
		double[][] spots = {{18, 0.3}, {22, -3}, {26, 3.5}, {30, -1.5}, {34, 1.5}, {38, 0}, {46, 12}, {44, -1}};
		for (int i = 0; i < spots.length; i++) {
			// the sixth is a boss: only damage
			var e = i == 5 ? net.minecraft.world.entity.EntityType.ELDER_GUARDIAN.create(level) : net.minecraft.world.entity.EntityType.ZOMBIE.create(level);
			var at = p.position().add(fwd.scale(spots[i][0])).add(-fwd.z * spots[i][1], 0, fwd.x * spots[i][1]);
			e.moveTo(at.x, Math.floor(p.getY() + 0.1), at.z, p.getYRot() + 180, 0);
			if (i == 5) e.setNoAi(true);
			else {
				e.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
				e.setHealth(100);
				e.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.LEATHER_HELMET));
			}
			level.addFreshEntity(e);
			mobs.add(e);
		}
		com.toast.aurapoints.ability.Ultimates.press(p, p.getServer().getTickCount());
		for (int t = 10; t <= 260; t += 10) {
			int now = t;
			AuraFx.later(p.getServer(), t, () -> {
				StringBuilder out = new StringBuilder();
				for (var e : mobs) {
					out.append(String.format(Locale.ROOT, " | %.0f away, lost %.1f%s", e.distanceTo(p), e.getMaxHealth() - e.getHealth(), com.toast.aurapoints.ability.Avalanche.buried(e) ? " buried" : ""));
					if (now == 260) e.discard();
				}
				log("avalanche " + now + ": " + com.toast.aurapoints.ability.Avalanche.devState(p) + String.format(Locale.ROOT, ", rider %.1f %.1f %.1f, health %.1f", p.getX(), p.getY(), p.getZ(), p.getHealth()) + out);
			});
		}
		return 1;
	}

	private static AuraPlayerData kit(ServerPlayer p) {
		AuraPlayerData d = AuraState.get(p.getServer()).getOrCreate(p.getUUID());
		d.aura = AuraType.FROST;
		d.mastery.put(AuraType.FROST, Math.max(AuraConfig.BRANCH_MASTERY_REQUIRED, 5));
		d.branches.put(AuraType.FROST, Branch.SKATER);
		d.branchUsed.add(AuraType.FROST);
		d.owned.addAll(Branch.SKATER.abilities());
		return d;
	}

	private static void log(String s) {
		AuraPoints.LOGGER.info("[skatertest] {}", s);
	}

	private static String fmt(double d) {
		return String.format(Locale.ROOT, "%.2f", d);
	}

	private static boolean glide(ServerPlayer p) {
		return AuraAbilities.tryActivate(p, Ability.GLIDE, p.getServer().getTickCount(), CastMode.TAP);
	}

	/** Moves them so many blocks a tick for a while, as their client would. */
	private static void move(ServerPlayer p, AuraPlayerData data, double perTick, int ticks) {
		for (int i = 0; i < ticks; i++) {
			p.setPos(p.getX() + perTick, p.getY(), p.getZ());
			Skater.tickPassives(p, data);
		}
	}

	private static void run(MinecraftServer server) {
		ServerLevel level = server.overworld();
		ServerPlayer p = FakePlayerFactory.get(level, new GameProfile(ID, "Skater"));
		AuraState state = AuraState.get(server);
		boolean cooldownsBefore = state.cooldownsDisabled;
		state.cooldownsDisabled = true;
		var spawn = level.getSharedSpawnPos();
		p.moveTo(spawn.getX() + 0.5, 200, spawn.getZ() + 0.5, -90, 0);
		p.setHealth(p.getMaxHealth());
		AuraPlayerData data = kit(p);
		double top = AuraConfig.FROST_SKATER_TOP_SPEED / 20, start = AuraConfig.FROST_SKATER_START_SPEED / 20, step = p.getAttributeValue(Attributes.STEP_HEIGHT);
		log("kit " + Branch.current(data) + ", keys " + AuraType.FROST.keySlots(Branch.SKATER) + ", momentum " + AuraAbilities.hasAbility(data, Ability.MOMENTUM) + ", clean edges "
				+ AuraAbilities.hasAbility(data, Ability.CLEAN_EDGES) + " (must be SKATER, [GLIDE, SKATE_SLASH, SLICK], true, true)");
		log("hit without skates " + fmt(Skater.hit(p, data, 10)) + ", soft landing " + Skater.softLanding(p, data) + " (must be 10.00, false)");
		boolean on = glide(p);
		log("glide " + on + ", skating " + Skater.skating(p) + "/" + SkateState.skating(p) + ", step +" + fmt(p.getAttributeValue(Attributes.STEP_HEIGHT) - step)
				+ " (must be true, true/true, +" + fmt(AuraConfig.FROST_SKATER_STEP) + ")");
		move(p, data, 0, 5);
		log("standing: momentum " + fmt(Skater.momentum(p)) + ", hit " + fmt(Skater.hit(p, data, 10)) + " (must be 0.00, 10.00)");
		move(p, data, top, 40);
		log("full speed: momentum " + fmt(Skater.momentum(p)) + ", hit " + fmt(Skater.hit(p, data, 10)) + ", soft landing " + Skater.softLanding(p, data)
				+ " (must be 1.00, " + fmt(10 * (1 + AuraConfig.FROST_SKATER_MOMENTUM_DAMAGE)) + ", true)");
		move(p, data, (top + start) / 2, 40);
		log("half speed: momentum " + fmt(Skater.momentum(p)) + " (must be 0.50)");
		move(p, data, 0, 40);
		move(p, data, 100, 1);
		log("teleport: momentum " + fmt(Skater.momentum(p)) + " (must be 0.00)");
		boolean off = glide(p);
		log("glide again " + off + ", skating " + Skater.skating(p) + "/" + SkateState.skating(p) + ", step +" + fmt(p.getAttributeValue(Attributes.STEP_HEIGHT) - step)
				+ " (must be true, false/false, +0.00)");
		AuraFx.later(server, 5, () -> {
			glide(p);
			boolean before = Skater.skating(p);
			Stun.stun(p, 20);
			log("stunned: skating " + before + " -> " + Skater.skating(p) + " (must be true -> false)");
			state.cooldownsDisabled = false;
			boolean early = glide(p);
			log("glide right after: " + early + " (must be false, stunned or cooling down)");
			state.cooldownsDisabled = cooldownsBefore;
			Skater.forget(p);
			state.setDirty();
			log("done");
		});
	}
}
