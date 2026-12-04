package com.toast.aurapoints;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.toast.aurapoints.ability.Mjolnir;
import com.toast.aurapoints.ability.MjolnirSummon;
import com.toast.aurapoints.shim.neoforge.common.util.FakePlayerFactory;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * DEV ONLY (aurapoints.devtest): Mjölnir Summon (5.71.0). /auradev mjsummontest = the server-side parts on a fake player
 * (bond + generations, a dropped hammer standing up, kept through death, who Unleash may hunt), lines "[mjsummon] ... (must be X)".
 * For a real client: /auradev mjdrop (drop the held hammer), mjsummon (the Summon key), mjunleash (the Unleash key).
 */
final class MjolnirSummonDevTest {
	private MjolnirSummonDevTest() {
	}

	private static final UUID ID = UUID.fromString("5d1e3c1a-0000-4000-8000-0000000071a1");

	private static void log(String s) {
		AuraPoints.LOGGER.info("[mjsummon] {}", s);
	}

	static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("auradev").then(Commands.literal("mjsummontest").executes(ctx -> {
			run(ctx.getSource().getServer());
			return 1;
		})));
		dispatcher.register(Commands.literal("auradev").then(Commands.literal("mjdrop").executes(ctx -> {
			ServerPlayer p = ctx.getSource().getPlayerOrException();
			ItemStack s = p.getMainHandItem().copy();
			p.getInventory().setItem(p.getInventory().selected, ItemStack.EMPTY);
			p.drop(s, false);
			return 1;
		})));
		// the held hammer set down 1.5 blocks behind and 1.6 to the left of the player (in view of the front camera)
		dispatcher.register(Commands.literal("auradev").then(Commands.literal("mjrest").executes(ctx -> {
			ServerPlayer p = ctx.getSource().getPlayerOrException();
			ItemStack s = p.getMainHandItem().copy();
			p.getInventory().setItem(p.getInventory().selected, ItemStack.EMPTY);
			double yaw = Math.toRadians(p.getYRot());
			net.minecraft.world.phys.Vec3 fwd = new net.minecraft.world.phys.Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
			net.minecraft.world.phys.Vec3 right = new net.minecraft.world.phys.Vec3(-fwd.z, 0, fwd.x);
			net.minecraft.world.phys.Vec3 at = p.position().subtract(fwd.scale(1.5)).add(right.scale(-1.6)).add(0, 1, 0);
			MjolnirSummon.rest(p.serverLevel(), BlockPos.containing(at), s);
			return 1;
		})));
		dispatcher.register(Commands.literal("auradev").then(Commands.literal("mjsummon").executes(ctx -> {
			MjolnirSummon.devSummon(ctx.getSource().getPlayerOrException());
			return 1;
		})));
		dispatcher.register(Commands.literal("auradev").then(Commands.literal("mjunleash").executes(ctx -> {
			log("unleash: " + Mjolnir.unleash(ctx.getSource().getPlayerOrException()));
			return 1;
		})));
	}

	private static void run(MinecraftServer server) {
		ServerLevel level = server.overworld();
		ServerPlayer p = FakePlayerFactory.get(level, new GameProfile(ID, "Thor"));
		BlockPos base = level.getSharedSpawnPos().offset(40, 0, 40).atY(150);
		for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) level.setBlockAndUpdate(base.offset(x, -1, z), Blocks.STONE.defaultBlockState());
		p.moveTo(base.getX() + 0.5, base.getY(), base.getZ() + 0.5);

		// bond + generations
		ItemStack a = MjolnirSummon.bindNew(p, new ItemStack(AuraPoints.MJOLNIR_ITEM.get()));
		ItemStack copy = a.copy();
		var bond = MjolnirSummon.bond(a);
		log("bond: owner " + (bond != null && bond.owner().equals(ID)) + " current " + MjolnirSummon.devCurrent(server, a) + " copy current "
				+ MjolnirSummon.devCurrent(server, copy) + " (must be true true true: a copy of the same generation)");
		ItemStack b = MjolnirSummon.bindNew(p, new ItemStack(AuraPoints.MJOLNIR_ITEM.get()));
		log("new hammer: old " + MjolnirSummon.devCurrent(server, a) + " copy " + MjolnirSummon.devCurrent(server, copy) + " new "
				+ MjolnirSummon.devCurrent(server, b) + " (must be false false true)");

		// a dropped hammer stands up where it lands
		int before = MjolnirSummon.restCount();
		ItemEntity item = new ItemEntity(level, base.getX() + 2.5, base.getY() + 3, base.getZ() + 0.5, b.copy());
		level.addFreshEntity(item);
		// an old copy dropped: it crumbles instead
		ItemEntity stale = new ItemEntity(level, base.getX() - 2.5, base.getY() + 3, base.getZ() + 0.5, a.copy());
		level.addFreshEntity(stale);

		// a death: it leaves the drops (no grave gets it) and stands up 3 blocks from the death point (ticket #20)
		List<ItemEntity> drops = new ArrayList<>(List.of(new ItemEntity(level, p.getX(), p.getY(), p.getZ(), b.copy()),
				new ItemEntity(level, p.getX(), p.getY(), p.getZ(), new ItemStack(net.minecraft.world.item.Items.DIRT))));
		BlockPos spot = MjolnirSummon.deathSpot(level, p.blockPosition());
		int restsBefore = MjolnirSummon.restCount();
		MjolnirSummon.onDrops(p, drops);
		var deathRest = spot == null ? null : MjolnirSummon.devRestAt(spot);
		log("death: drops left " + drops.size() + " kept " + MjolnirSummon.devKept(server, ID) + " rests +" + (MjolnirSummon.restCount() - restsBefore)
				+ " spot " + (spot == null ? "none" : (spot.getX() - base.getX()) + "," + (spot.getY() - base.getY()) + "," + (spot.getZ() - base.getZ()))
				+ " stands there " + (deathRest != null) + " (must be 1 0 +1 spot 3,0,0 stands there true: the dirt drops, the hammer stands beside)");
		if (deathRest != null) deathRest.discard();
		p.getInventory().clearContent();
		MjolnirSummon.onRespawn(p);
		log("respawn: hammer in hand " + p.getMainHandItem().is(AuraPoints.MJOLNIR_ITEM.get()) + " (must be false: it waits where they fell)");
		// nowhere to stand (deep in the void): it waits for the respawn as before
		log("void spot: " + MjolnirSummon.deathSpot(level, base.atY(level.getMinBuildHeight() - 10)) + " (must be null)");
		// kept in the saved player data (5.74.14: a restart before the respawn lost it), back on respawn
		MjolnirSummon.devKeep(p, b.copy());
		int keptSaved = MjolnirSummon.devKept(server, ID);
		p.getInventory().clearContent();
		MjolnirSummon.onRespawn(p);
		log("kept: saved " + keptSaved + " back in hand " + p.getMainHandItem().is(AuraPoints.MJOLNIR_ITEM.get()) + " left " + MjolnirSummon.devKept(server, ID)
				+ " (must be 1 true 0)");
		p.getInventory().clearContent();

		// Unleash prey
		var zombie = EntityType.ZOMBIE.create(level);
		var villager = EntityType.VILLAGER.create(level);
		var cow = EntityType.COW.create(level);
		for (var e : List.of(zombie, villager, cow)) {
			e.moveTo(base.getX() + 0.5, base.getY(), base.getZ() + 3.5);
			level.addFreshEntity(e);
		}
		log("prey: zombie " + Mjolnir.devIsPrey(p, zombie) + " villager " + Mjolnir.devIsPrey(p, villager) + " cow " + Mjolnir.devIsPrey(p, cow)
				+ " (must be true false false)");

		com.toast.aurapoints.ability.AuraFx.later(server, 40, () -> {
			log("dropped: rests " + (MjolnirSummon.restCount() - before) + " item gone " + item.isRemoved() + " stale gone " + stale.isRemoved()
					+ " (must be 1 true true: the current one stands, the old copy crumbled)");
			zombie.discard();
			villager.discard();
			cow.discard();
		});
	}
}
