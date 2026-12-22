package com.toast.aurapoints.arena;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CopperBulbBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;

/**
 * The blocks of the seven maps added in 5.93 (RingLayout asks per column; x and dz count from the ring's centre, h = 1 is the
 * first block above the floor). Everything is a pure function of the place, so every round starts out the same; what moves
 * mid-fight is {@link RingMotion}'s. Kept clear in all of them: the pads, the match spawn circle (r 17), the wave gates' mouths.
 */
final class RingMaps {

	private RingMaps() {
	}

	// ---- helpers ----------------------------------------------------------------------------

	private static BlockState of(Block block) {
		return block.defaultBlockState();
	}

	/** 0..1, the same for a place every time. */
	private static double hash(int x, int z, int seed) {
		int n = x * 73856093 ^ z * 19349663 ^ seed * 83492791;
		n = (n ^ n >>> 13) * 1274126177;
		return ((n ^ n >>> 16) & 0xFFFF) / 65535.0;
	}

	/** Soft patches {@code size} blocks wide, 0..1. */
	private static double noise(int x, int z, double size, int seed) {
		double fx = x / size, fz = z / size;
		int x0 = (int) Math.floor(fx), z0 = (int) Math.floor(fz);
		double u = fx - x0, v = fz - z0;
		u = u * u * (3 - 2 * u);
		v = v * v * (3 - 2 * v);
		double top = hash(x0, z0, seed) * (1 - u) + hash(x0 + 1, z0, seed) * u, low = hash(x0, z0 + 1, seed) * (1 - u) + hash(x0 + 1, z0 + 1, seed) * u;
		return top * (1 - v) + low * v;
	}

	/** Degrees round the centre, 0..360: 0 = east, 90 = south (the blue pad), 270 = north (the red pad). */
	static double angle(int x, int dz) {
		double a = Math.toDegrees(Math.atan2(dz, x));
		return a < 0 ? a + 360 : a;
	}

	/** How far apart two directions are, 0..180. */
	static double apart(double a, double b) {
		return Math.abs(Math.IEEEremainder(a - b, 360));
	}

	private static double nearest(double a, double... to) {
		double best = 360;
		for (double t : to) best = Math.min(best, apart(a, t));
		return best;
	}

	/** Distance to the spot {@code r} blocks out at {@code deg} (rounded to a block, so small things stay symmetric). */
	private static double off(int x, int dz, double r, double deg) {
		return Math.hypot(x - Math.round(Math.cos(Math.toRadians(deg)) * r), dz - Math.round(Math.sin(Math.toRadians(deg)) * r));
	}

	static BlockState floor(RingLayout map, int x, int dz, double d) {
		return switch (map) {
			case OVERGROWTH -> mossy(x, dz) ? of(Blocks.MOSS_BLOCK) : of(hash(x, dz, 3) < 0.45 ? Blocks.MOSSY_COBBLESTONE : hash(x, dz, 4) < 0.6 ? Blocks.MOSSY_STONE_BRICKS : Blocks.STONE_BRICKS);
			case FROZEN_LAKE -> of(snowPath(x, dz, d) ? Blocks.SNOW_BLOCK : noise(x, dz, 5, 11) > 0.55 ? Blocks.BLUE_ICE : Blocks.PACKED_ICE);
			case UPDRAFT -> updraftFloor(x, dz, d);
			case LOW_TIDE -> {
				// the sea's floor, a little sand washed up round the bars
				// (a few lights set into it)
				if (d < Arena.RING_R - 4 && off(x, dz, 15, angle(x, dz)) < 0.5 && nearest(angle(x, dz), 22, 68, 112, 158, 202, 248, 292, 338) < 2) yield of(Blocks.SEA_LANTERN);
				yield of(bar(x, dz) < 1.2 + 0.25 * hash(x, dz, 21) ? Blocks.SAND : noise(x, dz, 6, 25) > 0.6 ? Blocks.DARK_PRISMARINE : hash(x, dz, 22) < 0.3 ? Blocks.PRISMARINE_BRICKS : Blocks.PRISMARINE);
			}
			case CLOCKWORK -> clockworkFloor(x, dz, d);
			case ERUPTION -> {
				if (glowing(x, dz, d)) yield of(hash(x, dz, 34) < 0.35 ? Blocks.RED_STAINED_GLASS : Blocks.ORANGE_STAINED_GLASS);
				yield of(noise(x, dz, 4, 32) > 0.5 ? Blocks.SMOOTH_BASALT : Blocks.BLACKSTONE);
			}
			case BLACKOUT -> blackoutFloor(x, dz, d);
			default -> null;
		};
	}

	static BlockState above(RingLayout map, int x, int dz, double d, int h) {
		if (h > 8) return null;
		return switch (map) {
			case OVERGROWTH -> overgrowth(x, dz, d, h);
			case FROZEN_LAKE -> frozenLake(x, dz, d, h);
			case UPDRAFT -> updraft(x, dz, d, h);
			case LOW_TIDE -> lowTide(x, dz, h);
			case CLOCKWORK -> clockwork(x, dz, d, h);
			case ERUPTION -> eruption(x, dz, h);
			case BLACKOUT -> blackout(x, dz, d, h);
			default -> null;
		};
	}

	private static boolean offPads(int x, int dz) {
		return Math.hypot(x, Math.abs(dz) - Arena.PAD_OFFSET) > 3;
	}

	// ---- Overgrowth: ruined walls to hide behind ------------------------------------------------

	private static boolean mossy(int x, int dz) {
		return noise(x, dz, 5, 1) > 0.42;
	}

	private static BlockState ruin(int x, int dz, int h) {
		double n = hash(x * 7 + h, dz * 5 - h, 5);
		return of(h == 1 && n < 0.6 ? Blocks.MOSSY_COBBLESTONE : n < 0.45 ? Blocks.MOSSY_STONE_BRICKS : n < 0.65 ? Blocks.CRACKED_STONE_BRICKS : Blocks.STONE_BRICKS);
	}

	private static BlockState overgrowth(int x, int dz, double d, int h) {
		double a = angle(x, dz);
		// the inner ruin: four arcs with a breach in each, ragged on top and lower toward their ends
		double inner = nearest(a, 20, 110, 200, 290);
		int wall = 0;
		if (d > 9.5 && d <= 10.7 && inner <= 27) wall = inner < 4 ? 1 : inner > 23 ? 1 : 2 + (noise(x, dz, 2, 6) > 0.45 ? 1 : 0);
		// the outer walls, off the pads and the gates
		double outer = Math.min(nearest(a, 0, 180) - 14, nearest(a, 68, 112, 248, 292) - 7);
		if (d > 22.9 && d <= 24.1 && outer <= 0) wall = 2 + (noise(x, dz, 2, 7) > 0.5 ? 1 : 0);
		if (h <= wall) return ruin(x, dz, h);
		// a lantern in each breach
		if (wall == 1 && h == 2 && inner < 1.5 && d <= 10.7 && d > 9.8) return of(Blocks.LANTERN);
		if (wall > 0) return h == wall + 1 && hash(x, dz, 8) < 0.35 ? of(Blocks.MOSS_CARPET) : null;
		// broken columns round the middle
		if (Math.abs(x) == 5 && Math.abs(dz) == 5) {
			int tall = x > 0 ? dz > 0 ? 4 : 2 : dz > 0 ? 3 : 4;
			if (h <= tall) return h == tall && tall == 4 ? of(Blocks.CHISELED_STONE_BRICKS) : ruin(x, dz, h);
			if (h == tall + 1 && tall < 4) return of(Blocks.LANTERN);
		}
		// an arch to the east and to the west, roots hanging in it
		if (Math.abs(x) == 14 && Math.abs(dz) <= 3) {
			if (Math.abs(dz) == 3 && h <= 5 || h == 5) return ruin(x, dz, h);
			if (h == 4 && Math.abs(dz) == 2) return Blocks.MOSSY_STONE_BRICK_STAIRS.defaultBlockState().setValue(StairBlock.HALF, Half.TOP).setValue(StairBlock.FACING, dz > 0 ? Direction.SOUTH : Direction.NORTH);
			if (h == 4) return dz == 0 ? Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true) : of(Blocks.HANGING_ROOTS);
			return h == 6 && hash(x, dz, 9) < 0.5 ? of(Blocks.MOSS_CARPET) : null;
		}
		// bushes
		double bush = 9;
		for (double b : new double[]{38, 145, 218, 325}) bush = Math.min(bush, off(x, dz, 14, b));
		if (bush <= 1.5 && h == 1 || bush < 0.5 && h == 2) {
			return (hash(x, dz, 10) < 0.35 ? Blocks.FLOWERING_AZALEA_LEAVES : Blocks.AZALEA_LEAVES).defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
		}
		if (h == 1 && d > 3 && d < Arena.RING_R - 3 && offPads(x, dz) && mossy(x, dz)) {
			double n = hash(x, dz, 12);
			return n < 0.09 ? of(Blocks.SHORT_GRASS) : n < 0.13 ? of(Blocks.FERN) : n < 0.145 ? of(Blocks.AZURE_BLUET) : n < 0.16 ? of(Blocks.OXEYE_DAISY) : null;
		}
		return null;
	}

	// ---- Frozen Lake: ice to slide on, snow to stand on ----------------------------------------

	private static boolean snowPath(int x, int dz, double d) {
		if (d <= 4.5 || Math.abs(d - 17) <= 1.4 || !offPads(x, dz)) return true;
		// the spokes from the gates to the middle
		return d < 28 && Math.abs(Math.abs(x) - Math.abs(dz)) <= 1;
	}

	private static final double[][] SPIKES = {{12.5, 20, 5}, {12.5, 110, 4}, {12.5, 200, 5}, {12.5, 290, 4}, {24, 0, 6}, {24, 180, 6}, {24, 67, 4}, {24, 113, 5}, {24, 247, 5}, {24, 293, 4}};

	private static BlockState frozenLake(int x, int dz, double d, int h) {
		for (double[] s : SPIKES) {
			// the tall ones by the wall carry a light
			if (s[0] > 20 && h == s[2] && off(x, dz, s[0], s[1]) < 0.5) return of(Blocks.SEA_LANTERN);
			double wide = 1.5 * (1 - (h - 1) / s[2]);
			if (h <= s[2] && off(x, dz, s[0], s[1]) <= wide) return of(h == 1 && hash(x, dz, 13) < 0.4 ? Blocks.SNOW_BLOCK : h >= s[2] - 1 ? Blocks.BLUE_ICE : Blocks.PACKED_ICE);
		}
		// snowbanks round the middle
		double a = nearest(angle(x, dz), 0, 90, 180, 270);
		if (d > 7.9 && d <= 9.4 && a <= 22 && (h == 1 || h == 2 && a <= 12 && d > 8.4)) return of(Blocks.SNOW_BLOCK);
		if (h == 3 && a < 1 && Math.abs(d - 9) < 0.1) return of(Blocks.SOUL_LANTERN);
		return null;
	}

	// ---- Updraft: two levels, vents to get up ---------------------------------------------------

	/** The platforms' deck is this many blocks above the floor. */
	static final int DECK = 5;
	/** The wind vents, {x, dz}: 3x3 grates in the floor. */
	static final int[][] VENTS = {{5, 5}, {5, -5}, {-5, 5}, {-5, -5}, {14, 4}, {14, -4}, {-14, 4}, {-14, -4}};

	private static boolean vent(int x, int dz) {
		for (int[] v : VENTS) if (Math.abs(x - v[0]) <= 1 && Math.abs(dz - v[1]) <= 1) return true;
		return false;
	}

	private static BlockState updraftFloor(int x, int dz, double d) {
		for (int[] v : VENTS) if (v[0] == x && v[1] == dz) return of(Blocks.SEA_LANTERN);
		if (vent(x, dz)) return of(Blocks.LIGHT_BLUE_STAINED_GLASS);
		if (Math.abs(d - 9) < 0.6 || Math.abs(d - 17) < 0.6) return of(Blocks.WAXED_OXIDIZED_CUT_COPPER);
		return of((x + dz & 1) == 0 ? Blocks.POLISHED_ANDESITE : Blocks.SMOOTH_STONE);
	}

	/** 0 = no deck here, 1 = its edge, 2 = inside. */
	private static int deck(int x, int dz, double d) {
		int ax = Math.abs(x), az = Math.abs(dz);
		double main = Math.hypot(ax - 8, az - 8), side = Math.hypot(ax - 22, az);
		boolean bridge = az <= 7 && d > 10.4 && d <= 12.6, spur = az <= 1 && ax >= 12 && ax <= 20;
		if (main <= 2.5 || side <= 1.6 || bridge && d > 10.9 && d <= 12.1 || spur && az == 0) return 2;
		return main <= 3.5 || side <= 2.6 || bridge || spur ? 1 : 0;
	}

	private static BlockState updraft(int x, int dz, double d, int h) {
		int ax = Math.abs(x), az = Math.abs(dz), deck = deck(x, dz, d);
		if (h == DECK && deck > 0) return of(deck == 1 ? Blocks.QUARTZ_BRICKS : Blocks.SMOOTH_QUARTZ);
		// one column under each platform
		if (h < DECK && (ax == 8 && az == 8 || ax == 22 && az == 0)) return of(h == DECK - 1 ? Blocks.CHISELED_QUARTZ_BLOCK : Blocks.QUARTZ_PILLAR);
		// a parapet on the platforms' outer edge
		if (h == DECK + 1 && deck == 1 && Math.hypot(ax - 8, az - 8) > 2.5 && Math.hypot(ax - 8, az - 8) <= 3.5 && d > 13.2) return of(Blocks.WAXED_OXIDIZED_CUT_COPPER);
		// lanterns on the parapets and hanging under the decks
		if (h == DECK + 2 && ax == az && Math.hypot(ax - 8, az - 8) > 2.5 && Math.hypot(ax - 8, az - 8) <= 3.5 && d > 13.2) return of(Blocks.LANTERN);
		if (h == DECK - 1 && (ax == 12 && az == 0 || ax == 8 && az == 10)) return Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true);
		return null;
	}

	// ---- Low Tide: sandbars that stay dry -------------------------------------------------------

	/** Below 1 = on a sandbar, small = its middle. */
	private static double bar(int x, int dz) {
		int ax = Math.abs(x), az = Math.abs(dz);
		double best = Math.hypot(x, dz) / 4.7;
		best = Math.min(best, Math.hypot((ax - 11.5) / 2.8, az / 4.4));
		best = Math.min(best, Math.hypot(ax / 4.4, (az - 11) / 2.4));
		return Math.min(best, Math.hypot(ax - 22, az - 9) / 2.4);
	}

	private static BlockState lowTide(int x, int dz, int h) {
		int ax = Math.abs(x), az = Math.abs(dz);
		double bar = bar(x, dz);
		if (h == 1 && bar <= 1) {
			if (bar > 0.78) return Blocks.SMOOTH_SANDSTONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
			return of(hash(x, dz, 23) < 0.25 ? Blocks.SMOOTH_SANDSTONE : Blocks.SAND);
		}
		// rocks to hide behind on the east and west bars, coral on the others
		if ((ax == 11 || ax == 12) && az == 2 && h >= 2 && h <= (ax == 11 ? 4 : 3)) return of(h == 4 ? Blocks.SEA_LANTERN : hash(x, dz + h, 24) < 0.5 ? Blocks.DARK_PRISMARINE : Blocks.PRISMARINE_BRICKS);
		if (az == 11 && ax == 2 && h >= 2 && h <= 3) return of(x > 0 == dz > 0 ? Blocks.BRAIN_CORAL_BLOCK : Blocks.TUBE_CORAL_BLOCK);
		// two palms and two coral rocks by the wall
		if (x > 0 == dz > 0) {
			if (ax == 22 && az == 9 && h >= 2 && h <= 6) return of(Blocks.JUNGLE_LOG);
			int px = Math.abs(ax - 22), pz = Math.abs(az - 9);
			boolean crown = h == 7 && px + pz <= 1 || h == 6 && (px == 0 || pz == 0) && px + pz <= 2 || h == 5 && (px == 0 && pz == 3 || pz == 0 && px == 3);
			if (crown) return Blocks.JUNGLE_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
		} else if (ax == 22 && az == 9 && h >= 2 && h <= 4) return of(h == 4 ? x > 0 ? Blocks.FIRE_CORAL_BLOCK : Blocks.HORN_CORAL_BLOCK : Blocks.DARK_PRISMARINE);
		return null;
	}

	// ---- Clockwork: the ring wall that turns ----------------------------------------------------

	static final int WALL_H = 3;
	/** Half a gap, in degrees: about five blocks wide. */
	private static final double GAP = 13;

	/** The turning wall's track. */
	static boolean track(double d) {
		return d > 11.4 && d <= 12.6;
	}

	/** Does the wall stand at this angle with its gaps turned to {@code turn} (and every 90 degrees on)? */
	static boolean wall(double angle, double turn) {
		return nearest(angle, turn, turn + 90, turn + 180, turn + 270) > GAP;
	}

	static BlockState wallBlock(int h) {
		return of(h == WALL_H ? Blocks.WAXED_CHISELED_COPPER : h == 2 ? Blocks.WAXED_COPPER_BLOCK : Blocks.WAXED_CUT_COPPER);
	}

	private static BlockState clockworkFloor(int x, int dz, double d) {
		double a = angle(x, dz);
		if (track(d)) return of(Blocks.WAXED_OXIDIZED_CUT_COPPER);
		// the small gear in the middle and the big one round it, their teeth facing each other
		boolean tooth = Math.floorMod((int) Math.floor((a + 7.5) / 15), 2) == 0;
		// bulbs set into the small gear
		if (Math.abs(x) == 5 && Math.abs(dz) == 5) return Blocks.WAXED_COPPER_BULB.defaultBlockState().setValue(CopperBulbBlock.LIT, true);
		if (d > 5.5 && d <= 7.6 || d > 7.6 && d <= 9.2 && tooth) return of(Blocks.WAXED_CUT_COPPER);
		if (d > 21.4 && d <= 23.6 || d > 19.9 && d <= 21.4 && Math.floorMod((int) Math.floor((a + 3.75) / 7.5), 2) == 0) return of(Blocks.WAXED_EXPOSED_CUT_COPPER);
		if (d <= 5.5 && (x == 0 || dz == 0)) return of(Blocks.WAXED_CUT_COPPER);
		return of(hash(x, dz, 41) < 0.15 ? Blocks.CRACKED_DEEPSLATE_TILES : Blocks.DEEPSLATE_TILES);
	}

	private static BlockState clockwork(int x, int dz, double d, int h) {
		if (track(d) && h <= WALL_H && wall(angle(x, dz), RingMotion.FIRST_TURN)) return wallBlock(h);
		// lit posts by the pit wall
		for (double b : new double[]{0, 180, 65, 115, 245, 295}) {
			if (off(x, dz, 25, b) > 0.4) continue;
			if (h <= 2) return of(Blocks.WAXED_CUT_COPPER);
			if (h == 3) return Blocks.WAXED_COPPER_BULB.defaultBlockState().setValue(CopperBulbBlock.LIT, true);
			if (h == 4) return of(Blocks.LIGHTNING_ROD);
		}
		return null;
	}

	// ---- Eruption: basalt that lava takes -------------------------------------------------------

	private static final double[][] BASALT = {{10, 25, 4}, {10, 115, 3}, {10, 205, 4}, {10, 295, 3}, {14, 70, 3}, {14, 160, 4}, {14, 250, 3}, {14, 340, 4}, {25, 0, 3}, {25, 180, 3}};

	/** The cracks the light comes up through (glass over shroomlight: hot to look at, safe to stand on). */
	static boolean glowing(int x, int dz, double d) {
		return d > 3.5 && offPads(x, dz) && Math.abs(noise(x, dz, 7, 31) - 0.5) < 0.045;
	}

	private static BlockState eruption(int x, int dz, int h) {
		for (double[] c : BASALT) {
			double at = off(x, dz, c[0], c[1]);
			if (at > 1.1) continue;
			// a tall column in the middle, stumps of different height round it
			int tall = at < 0.5 ? (int) c[2] : 1 + (int) (hash(x, dz, 33) * (c[2] - 1));
			// embers on the tall ones
			if (h <= tall) return of(at < 0.5 && h == tall ? Blocks.SHROOMLIGHT : Blocks.BASALT);
		}
		return null;
	}

	// ---- Blackout: a dark sun with its corona ----------------------------------------------------

	/** The crystals, {r, degrees, height}. */
	static final double[][] CRYSTALS = {{13, 0, 4}, {13, 60, 4}, {13, 120, 4}, {13, 180, 4}, {13, 240, 4}, {13, 300, 4}, {24, 18, 3}, {24, 162, 3}, {24, 198, 3}, {24, 342, 3}};

	private static BlockState blackoutFloor(int x, int dz, double d) {
		double a = angle(x, dz);
		if (d <= 7.5) return of(Blocks.BLACK_CONCRETE);
		if (d <= 8.6) return of(Blocks.END_STONE_BRICKS);
		// the corona: long and short rays
		double ray = nearest(a, 0, 45, 90, 135, 180, 225, 270, 315), small = nearest(a, 22.5, 67.5, 112.5, 157.5, 202.5, 247.5, 292.5, 337.5);
		if (ray < 9 * (1 - (d - 8.6) / 7) || small < 7 * (1 - (d - 8.6) / 3.5)) return of(Blocks.END_STONE);
		if (Math.abs(d - 17) < 0.6) return of(Blocks.PURPUR_BLOCK);
		double n = noise(x, dz, 5, 51);
		return of(n > 0.62 ? Blocks.OBSIDIAN : n > 0.57 ? Blocks.CRYING_OBSIDIAN : Blocks.POLISHED_BLACKSTONE);
	}

	private static BlockState blackout(int x, int dz, double d, int h) {
		for (double[] c : CRYSTALS) {
			double at = off(x, dz, c[0], c[1]);
			if (at < 0.5 && h <= c[2]) return of(h == c[2] ? Blocks.PEARLESCENT_FROGLIGHT : h == 1 ? Blocks.OBSIDIAN : Blocks.AMETHYST_BLOCK);
			if (at < 1.1 && h == 1) return of(Blocks.OBSIDIAN);
			// small crystals at its foot
			if (at < 1.1 && h == 2 && hash(x, dz, 52) < 0.5) return of(Blocks.AMETHYST_CLUSTER);
			// a purpur screen behind each inner crystal
			if (c[0] < 20 && d > 14.4 && d <= 15.4 && apart(angle(x, dz), c[1]) <= 9 && h <= 2) return of(h == 1 ? Blocks.PURPUR_BLOCK : Blocks.PURPUR_PILLAR);
		}
		return null;
	}
}
