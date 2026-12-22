package com.toast.aurapoints.arena;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.toast.aurapoints.AuraPoints;
import com.toast.aurapoints.shim.neoforge.common.util.FakePlayerFactory;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static com.toast.aurapoints.arena.Arena.RING_FLOOR;
import static com.toast.aurapoints.arena.Arena.RING_R;
import static com.toast.aurapoints.arena.Arena.RING_Z;

/** /auradev ringmaps: every ring map is safe to start on, walkable and comes back as built; what moves in it does what it should. */
public final class RingMapsDevTest {

	private RingMapsDevTest() {
	}

	private static int checks, bad;
	private static ServerLevel arena;

	private static void check(String what, Object got, Object want) {
		checks++;
		boolean ok = String.valueOf(got).equals(String.valueOf(want));
		if (!ok) bad++;
		AuraPoints.LOGGER.info("[arenatest] {}{}: {}{}", ok ? "" : "BAD ", what, got, ok ? "" : " (must be " + want + ")");
	}

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("auradev").requires(s -> s.hasPermission(4)).then(Commands.literal("ringmaps").executes(ctx -> {
			arena = Arena.level(ctx.getSource().getServer());
			// no player keeps the ring loaded here, and a mob in a chunk that is being unloaded can't be found
			WaveMobsDevTest.hold(arena, true);
			com.toast.aurapoints.ability.AuraFx.later(arena.getServer(), 20, RingMapsDevTest::all);
			return 1;
		}).then(Commands.literal("show").then(Commands.argument("map", StringArgumentType.word()).then(Commands.argument("seconds", IntegerArgumentType.integer(0, 600)).executes(ctx -> {
			// /auradev ringmaps show <map> <seconds>: the map as it looks that far into a fight (for pictures)
			RingLayout l = RingLayout.byId(StringArgumentType.getString(ctx, "map"));
			arena = Arena.level(ctx.getSource().getServer());
			if (l == null || Duel.running() || Match.running()) return 0;
			start(l);
			run(0, IntegerArgumentType.getInteger(ctx, "seconds") * 20 + 1);
			RingMotion.stop();
			return 1;
		})))).then(Commands.literal("tour").executes(ctx -> {
			tour(ctx.getSource().getPlayerOrException());
			return 1;
		}))));
	}

	private static void all() {
		checks = bad = 0;
		RingLayout before = RingLayout.current;
		try {
			rolls();
			for (RingLayout l : RingLayout.values()) still(l);
			moving();
		} finally {
			Duel.TEST_PLAYERS.clear();
			RingMotion.stop();
			RingLayout.current = before;
			ArenaBuilder.resetRing(arena);
			WaveMobsDevTest.hold(arena, false);
		}
		AuraPoints.LOGGER.info("[arenatest] ringmaps: {} checks, {} wrong", checks, bad);
	}

	/** Ticks per stop of the tour. */
	private static final int STOP = 100;

	/** /auradev ringmaps tour: flies you round the new maps, five seconds each, some partway into a fight. For screenshots. */
	private static void tour(ServerPlayer p) {
		var server = p.getServer();
		arena = Arena.level(server);
		double[] stands = {20.5, Arena.FLOOR + 14, RING_Z + 20.5, 135, 40}, pad = {0.5, RING_FLOOR + 1.2, RING_Z + 21.5, 180, 4}, deck = {9, RING_FLOOR + 6.2, RING_Z + 9.5, 150, 14};
		record Stop(RingLayout map, int seconds, double[] at) {
		}
		List<Stop> stops = List.of(new Stop(RingLayout.OVERGROWTH, 0, stands), new Stop(RingLayout.OVERGROWTH, 0, pad), new Stop(RingLayout.FROZEN_LAKE, 0, stands),
				new Stop(RingLayout.UPDRAFT, 0, stands), new Stop(RingLayout.UPDRAFT, 0, deck), new Stop(RingLayout.LOW_TIDE, 0, stands), new Stop(RingLayout.LOW_TIDE, 28, stands),
				new Stop(RingLayout.CLOCKWORK, 0, stands), new Stop(RingLayout.ERUPTION, 0, stands), new Stop(RingLayout.ERUPTION, 75, stands),
				new Stop(RingLayout.BLACKOUT, 0, stands), new Stop(RingLayout.BLACKOUT, 31, pad));
		for (int i = 0; i < stops.size(); i++) {
			Stop s = stops.get(i);
			com.toast.aurapoints.ability.AuraFx.later(server, 1 + i * STOP, () -> {
				p.removeAllEffects();
				start(s.map);
				hover(p, s.at);
				run(0, s.seconds * 20 + 1);
				RingMotion.stop();
				AuraPoints.LOGGER.info("[ringmaps] tour: {} at {} s", s.map, s.seconds);
			});
			for (int t = 5; t < STOP; t += 5) com.toast.aurapoints.ability.AuraFx.later(server, 1 + i * STOP + t, () -> hover(p, s.at));
		}
	}

	private static void hover(ServerPlayer p, double[] at) {
		p.teleportTo(arena, at[0], at[1], at[2], (float) at[3], (float) at[4]);
		p.getAbilities().flying = true;
		p.onUpdateAbilities();
	}

	private static void rolls() {
		RandomSource random = RandomSource.create(5);
		List<Match.Mode> modes = new ArrayList<>(List.of(Match.Mode.values()));
		modes.add(null);
		for (Match.Mode mode : modes) {
			Set<RingLayout> seen = EnumSet.noneOf(RingLayout.class), want = EnumSet.noneOf(RingLayout.class);
			for (int i = 0; i < 2000; i++) seen.add(RingLayout.roll(random, mode));
			for (RingLayout l : RingLayout.values()) if (l.fits(mode)) want.add(l);
			check("maps of " + (mode == null ? "a duel" : mode), seen, want);
		}
		check("a map that doesn't fit is not used", RingLayout.roll(random, Match.Mode.WAVES, RingLayout.ERUPTION) != RingLayout.ERUPTION, true);
		List<RingLayout> offer = RingLayout.offer(random, 3);
		check("the vote offers three different ones", offer.size() + " " + Set.copyOf(offer).size(), "3 3");
	}

	private static BlockState at(int x, int h, int dz) {
		return arena.getBlockState(new BlockPos(x, RING_FLOOR + h, RING_Z + dz));
	}

	private static boolean blocked(int x, int h, int dz) {
		return !at(x, h, dz).getCollisionShape(arena, new BlockPos(x, RING_FLOOR + h, RING_Z + dz)).isEmpty();
	}

	/** Height above the floor you stand at when coming from height {@code from} with a jump at most; -1 = no way. */
	private static int step(int x, int dz, int from) {
		for (int h = from + 1; h >= 0; h--) {
			if (h > 0 && !blocked(x, h, dz)) continue;
			return blocked(x, h + 1, dz) || blocked(x, h + 2, dz) || at(x, h, dz).is(Blocks.LAVA) ? -1 : h;
		}
		return -1;
	}

	private static void still(RingLayout l) {
		RingLayout.current = l;
		ArenaBuilder.resetRing(arena);
		RingMotion.reset(arena, 0);
		int bump = 0;
		List<int[]> spots = new ArrayList<>();
		for (int s : new int[]{-1, 1}) for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) spots.add(new int[]{x, s * Arena.PAD_OFFSET + z});
		for (int i = 0; i < 72; i++) {
			double a = Math.toRadians(i * 5);
			for (double r : new double[]{16.7, 17, 17.3}) spots.add(new int[]{(int) Math.floor(0.5 + Math.cos(a) * r), (int) Math.floor(0.5 + Math.sin(a) * r)});
		}
		for (int i = 0; i < 4; i++) {
			Vec3 g = Waves.gate(i);
			spots.add(new int[]{(int) Math.floor(g.x), (int) Math.floor(g.z) - RING_Z});
		}
		for (int[] p : spots) if (blocked(p[0], 1, p[1]) || blocked(p[0], 2, p[1]) || at(p[0], 0, p[1]).is(Blocks.LAVA)) bump++;
		if (l != RingLayout.PILLARS && l != RingLayout.TERRACES && l != RingLayout.SHATTERED) check(l + ": pads, spawns and gates clear", bump, 0);
		// starting height where the wave party and the hill stand
		int stuck = 0;
		for (int x = -4; x <= 4; x++) for (int dz = -4; dz <= 4; dz++) {
			int h = l.standY(x, dz) - RING_FLOOR;
			if (x * x + dz * dz <= 16 && (blocked(x, h, dz) || blocked(x, h + 1, dz) || !blocked(x, h - 1, dz))) stuck++;
		}
		if (l != RingLayout.TERRACES) check(l + ": the middle's height is right", stuck, 0);
		// walk it, from the red pad
		int[][] height = new int[2 * RING_R + 3][2 * RING_R + 3];
		for (int[] row : height) java.util.Arrays.fill(row, -1);
		ArrayDeque<int[]> todo = new ArrayDeque<>();
		todo.add(new int[]{0, -Arena.PAD_OFFSET});
		height[RING_R + 1][RING_R + 1 - Arena.PAD_OFFSET] = 0;
		while (!todo.isEmpty()) {
			int[] p = todo.poll();
			for (int[] n : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
				int x = p[0] + n[0], dz = p[1] + n[1];
				if (x * x + dz * dz > (RING_R + 0.5) * (RING_R + 0.5) || height[x + RING_R + 1][dz + RING_R + 1] >= 0) continue;
				int h = step(x, dz, height[p[0] + RING_R + 1][p[1] + RING_R + 1]);
				if (h < 0) continue;
				height[x + RING_R + 1][dz + RING_R + 1] = h;
				todo.add(new int[]{x, dz});
			}
		}
		int cut = 0;
		for (int x = -RING_R; x <= RING_R; x++) for (int dz = -RING_R; dz <= RING_R; dz++) {
			if (x * x + dz * dz > RING_R * RING_R || height[x + RING_R + 1][dz + RING_R + 1] >= 0) continue;
			if (!blocked(x, 1, dz) && !blocked(x, 2, dz) && !at(x, 0, dz).is(Blocks.LAVA)) cut++;
		}
		check(l + ": floor nobody can walk to", cut, 0);
	}

	private static int count(Block block, int h) {
		int n = 0;
		for (int x = -RING_R - 5; x <= RING_R + 5; x++) for (int dz = -RING_R - 5; dz <= RING_R + 5; dz++) if (at(x, h, dz).is(block)) n++;
		return n;
	}

	private static List<BlockState> ring() {
		List<BlockState> all = new ArrayList<>();
		for (int h = -1; h <= 8; h++) for (int x = -RING_R; x <= RING_R; x++) for (int dz = -RING_R; dz <= RING_R; dz++) if (x * x + dz * dz <= RING_R * RING_R && !ArenaFx.isRingGlass(Math.sqrt(x * x + dz * dz))) all.add(at(x, h, dz));
		return all;
	}

	private static List<BlockState> start(RingLayout l) {
		RingLayout.current = l;
		ArenaBuilder.resetRing(arena);
		RingMotion.reset(arena, 0);
		return ring();
	}

	private static void run(int from, int to) {
		for (int t = from; t < to; t++) RingMotion.tick(arena, t);
	}

	private static void moving() {
		ServerPlayer p = FakePlayerFactory.get(arena, new GameProfile(UUID.fromString("5d1e3c1a-0000-4000-8000-00000000c003"), "Mover"));
		Duel.TEST_PLAYERS.put(p.getUUID(), p);
		p.setGameMode(net.minecraft.world.level.GameType.ADVENTURE);

		start(RingLayout.UPDRAFT);
		for (int[] v : RingMaps.VENTS) {
			p.moveTo(v[0] + 0.5, RING_FLOOR + 1, RING_Z + v[1] + 0.5);
			p.setDeltaMovement(Vec3.ZERO);
			RingMotion.reset(arena, 0);
			run(0, 1);
			check("vent " + v[0] + "/" + v[1] + " lifts", p.getDeltaMovement().y > 1, true);
		}
		// how high that is, with vanilla's gravity and drag
		double y = 0;
		for (double v = p.getDeltaMovement().y; v > 0; v = (v - 0.08) * 0.98) y += v;
		check("high enough for the deck, not much more (" + y + ")", y > RingMaps.DECK + 0.3 && y < RingMaps.DECK + 2, true);

		p.moveTo(0.5, RING_FLOOR + 2, RING_Z + 0.5);
		List<BlockState> built = start(RingLayout.LOW_TIDE);
		run(0, 499);
		check("tide: dry until it comes", count(Blocks.WATER, 1), 0);
		run(499, 560);
		int water = count(Blocks.WATER, 1);
		check("tide: in (" + water + ")", water > 1500, true);
		check("tide: the sandbars stay dry", at(0, 2, 0).isAir() && at(12, 2, 0).isAir() && at(0, 2, 11).isAir(), true);
		run(560, 800);
		check("tide: out again, as built", ring().equals(built), true);
		run(800, 1300);
		RingMotion.reset(arena, 0);
		check("tide: a wave that starts over is dry", ring().equals(built), true);

		built = start(RingLayout.CLOCKWORK);
		int wall = count(Blocks.WAXED_COPPER_BLOCK, 2);
		check("clock: gaps on the diagonals", at(12, 1, 0).isAir() + " " + at(8, 1, 8).isAir() + " " + at(9, 1, 8).isAir(), "false true true");
		// (fake players aren't in the level, a real mob is)
		var pig = net.minecraft.world.entity.EntityType.PIG.create(arena);
		pig.moveTo(8.5, RING_FLOOR + 1, RING_Z + 9.5);
		arena.addFreshEntity(pig);
		run(0, 370);
		check("clock: gaps turned to the pads", at(12, 1, 0).isAir() + " " + at(0, 1, -12).isAir() + " " + at(8, 1, 9).isAir(), "true true false");
		check("clock: about as much wall (" + wall + ")", Math.abs(count(Blocks.WAXED_COPPER_BLOCK, 2) - wall) <= 4, true);
		check("clock: whoever stood there is out of it", arena.noCollision(pig) && pig.getZ() != RING_Z + 9.5, true);
		pig.discard();
		run(370, 670);
		check("clock: half a turn on, as built", ring().equals(built), true);
		run(670, 930);
		RingMotion.reset(arena, 0);
		check("clock: a wave that starts over has it back", ring().equals(built), true);

		built = start(RingLayout.ERUPTION);
		run(0, 399);
		check("eruption: calm at first, the edge glows", count(Blocks.LAVA, 0) + " " + (count(Blocks.MAGMA_BLOCK, 0) > 100), "0 true");
		run(399, 402);
		check("eruption: the edge is lava", count(Blocks.LAVA, 0) > 100, true);
		run(402, 3000);
		int in = 0, out = 0;
		for (int x = -RING_R; x <= RING_R; x++) for (int dz = -RING_R; dz <= RING_R; dz++) {
			double d = Math.sqrt(x * x + dz * dz);
			if (d <= 7.5 && at(x, 0, dz).is(Blocks.LAVA)) in++;
			if (d > 7.5 && d <= RING_R && !at(x, 0, dz).is(Blocks.LAVA)) out++;
		}
		check("eruption: only the middle is left", in + " " + out + " " + count(Blocks.BASALT, 1), "0 0 0");
		check("eruption: the next round has its floor back", start(RingLayout.ERUPTION).equals(built), true);

		start(RingLayout.BLACKOUT);
		p.removeAllEffects();
		p.moveTo(3.5, RING_FLOOR + 1, RING_Z + 0.5);
		run(0, 600);
		check("blackout: light", p.hasEffect(MobEffects.DARKNESS), false);
		run(600, 605);
		check("blackout: dark", p.hasEffect(MobEffects.DARKNESS), true);
		p.removeAllEffects();
	}
}
