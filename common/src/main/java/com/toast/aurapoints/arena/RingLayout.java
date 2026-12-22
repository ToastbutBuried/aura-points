package com.toast.aurapoints.arena;

import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The duel ring's floor plans. ArenaBuilder.resetRing builds the current one (pads, centre plate and glass
 * ring stay the same in all); a duel or a group match rolls one at its start and keeps it for every round.
 * Every layout keeps the pads (±PAD_OFFSET), the match spawn circle (r ~17), the Wave start (r 4) and the
 * wave gates' mouths (r 25 on the diagonals) clear to stand on.
 * <ul>
 * <li>PILLARS - the two shifting pillar sets (RingPillars), low cover arcs round the middle and near the rim.</li>
 * <li>SHATTERED - three rings of lava trenches, each crossed by four bridges set off from the last ring's.</li>
 * <li>TERRACES - a raised dais in the middle (ramps from all four sides) and a stepped ring round it.</li>
 * <li>OVERGROWTH, FROZEN_LAKE, UPDRAFT, LOW_TIDE, CLOCKWORK, ERUPTION, BLACKOUT - their blocks are in {@link RingMaps}, what
 * moves in {@link RingMotion}.</li>
 * </ul>
 */
public enum RingLayout {
	PILLARS("Pillars"), SHATTERED("Shattered"), TERRACES("Terraces"),
	OVERGROWTH("Overgrowth"), FROZEN_LAKE("Frozen Lake"), UPDRAFT("Updraft"), LOW_TIDE("Low Tide"), CLOCKWORK("Clockwork"),
	ERUPTION("Eruption"), BLACKOUT("Blackout");

	final String displayName;

	RingLayout(String displayName) {
		this.displayName = displayName;
	}

	/** One line for the vote buttons' hover. */
	String blurb() {
		return switch (this) {
			case PILLARS -> "Pillars rise and fall in the ring";
			case SHATTERED -> "A broken floor over lava";
			case TERRACES -> "A raised dais in the middle";
			case OVERGROWTH -> "Mossy ruins to hide behind";
			case FROZEN_LAKE -> "Slippery ice, snow paths to stand on";
			case UPDRAFT -> "Wind vents throw you up to the platforms";
			case LOW_TIDE -> "The tide comes in, the sandbars stay dry";
			case CLOCKWORK -> "A ring wall whose gaps keep turning";
			case ERUPTION -> "Lava eats the ring from the edge in";
			case BLACKOUT -> "Every now and then the light goes out";
		};
	}

	/** What the ring is built as right now. */
	static RingLayout current = PILLARS;
	/** /aura arena layout: every match uses this one until set back to random (null). */
	static RingLayout forced;

	public String id() {
		return name().toLowerCase(Locale.ROOT);
	}

	public static RingLayout byId(String id) {
		for (RingLayout l : values()) if (l.id().equals(id)) return l;
		return null;
	}

	/**
	 * Does this map work for the mode (null = a duel)? The waves' mobs can't cross lava or get up to the platforms; the ring
	 * closing in or going dark is for duels and Free-for-All only.
	 */
	boolean fits(Match.Mode mode) {
		return switch (this) {
			case SHATTERED, UPDRAFT -> mode == null || !mode.together();
			case ERUPTION, BLACKOUT -> mode == null || mode == Match.Mode.FFA;
			default -> true;
		};
	}

	/** {@code n} different maps for a duel's vote. */
	static List<RingLayout> offer(RandomSource random, int n) {
		List<RingLayout> all = new ArrayList<>();
		for (RingLayout l : values()) if (l.fits(null)) all.add(l);
		while (all.size() > n) all.remove(random.nextInt(all.size()));
		return all;
	}

	/** A layout for a new duel ({@code mode} null) or match (the forced one if it fits), made current. */
	static RingLayout roll(RandomSource random, Match.Mode mode) {
		return roll(random, mode, null);
	}

	/** Same, but {@code wanted} (a vote's winner) is used when no layout is forced and it fits. */
	static RingLayout roll(RandomSource random, Match.Mode mode, RingLayout wanted) {
		RingLayout pick = forced != null ? forced : wanted;
		while (pick == null || !pick.fits(mode)) pick = values()[random.nextInt(values().length)];
		current = pick;
		return pick;
	}

	boolean hasPillars() {
		return this == PILLARS;
	}

	private static final double DAIS_R = 5.5;

	/** Height a player stands at on this column (the floor's top + 1). */
	int standY(double x, double dz) {
		if (this == TERRACES && x * x + dz * dz <= DAIS_R * DAIS_R) return Arena.RING_FLOOR + 3;
		if (ordinal() > TERRACES.ordinal()) {
			// the first two free blocks from the floor up (under a platform, on a sandbar or a wall)
			int bx = (int) Math.floor(x + 0.5), bz = (int) Math.floor(dz + 0.5), h = 1;
			while (h < 8 && (blocked(bx, bz, h) || blocked(bx, bz, h + 1))) h++;
			return Arena.RING_FLOOR + h;
		}
		return Arena.RING_FLOOR + 1;
	}

	private boolean blocked(int x, int dz, int h) {
		BlockState state = above(x, dz, Math.sqrt(x * x + dz * dz), h);
		return state != null && state.blocksMotion();
	}

	/** The floor block (at RING_FLOOR) where the layout has its own; null = the ring's usual pattern. */
	BlockState floor(int x, int dz, double d) {
		if (this == SHATTERED && trench(x, dz, d)) return Blocks.LAVA.defaultBlockState();
		if (this == SHATTERED && bridge(x, dz, d)) return Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState();
		return RingMaps.floor(this, x, dz, d);
	}

	/** The block {@code h} (1..) above the floor; null = air. Pillars are RingPillars' business. */
	BlockState above(int x, int dz, double d, int h) {
		switch (this) {
			case PILLARS -> {
				// cover arcs, one block high: inner ones open to the pads' line, outer ones on the diagonals
				if (h != 1) return null;
				int inQuarter = Math.floorMod((int) Math.round(Math.toDegrees(Math.atan2(dz, x))), 90);
				if (d > 5.5 && d <= 6.5 && inQuarter >= 18 && inQuarter <= 72) return Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState();
				// (with a gap on the diagonal itself, where the wave gates' mobs come through)
				if (d > 21.5 && d <= 22.5 && inQuarter >= 30 && inQuarter <= 60 && Math.abs(inQuarter - 45) >= 5) {
					return Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState();
				}
				return null;
			}
			case TERRACES -> {
				if (d <= DAIS_R) return h == 1 ? Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState()
						: h == 2 ? (d <= 2.5 ? Blocks.CHISELED_POLISHED_BLACKSTONE : Blocks.POLISHED_BLACKSTONE).defaultBlockState() : null;
				BlockState ramp = ramp(x, dz, h);
				if (ramp != null) return ramp;
				// the stepped ring: a half step, a block, a half step
				if (h == 1 && d > 10.5 && d <= 13.5) {
					if (d > 11.5 && d <= 12.5) return Blocks.POLISHED_DEEPSLATE.defaultBlockState();
					return Blocks.POLISHED_DEEPSLATE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
				}
				return null;
			}
			default -> {
				return RingMaps.above(this, x, dz, d, h);
			}
		}
	}

	/** The dais' four ramps (3 wide, two steps up toward the middle). */
	private static BlockState ramp(int x, int dz, int h) {
		for (Direction side : Direction.Plane.HORIZONTAL) {
			int along = x * side.getStepX() + dz * side.getStepZ();
			int across = x * side.getStepZ() + dz * side.getStepX();
			if (Math.abs(across) > 1) continue;
			BlockState stair = Blocks.POLISHED_BLACKSTONE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, side.getOpposite());
			if (along == 6) return h == 1 ? Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState() : h == 2 ? stair : null;
			if (along == 7) return h == 1 ? stair : null;
		}
		return null;
	}

	// SHATTERED: lava rings at these radii; each crossed by four 3-wide bridges, turned 30 degrees per ring
	private static final double[] TRENCH = {9, 14, 21};

	private static int trenchAt(double d) {
		for (int i = 0; i < TRENCH.length; i++) if (d > TRENCH[i] - 0.5 && d <= TRENCH[i] + 0.5) return i;
		return -1;
	}

	private static boolean onBridge(int x, int dz, double d, int ring) {
		double a = Math.atan2(dz, x);
		for (int k = 0; k < 4; k++) {
			double b = Math.toRadians(15 + ring * 30 + k * 90);
			double diff = Math.IEEEremainder(a - b, Math.PI * 2);
			if (Math.abs(Math.sin(diff) * d) <= 1.6 && Math.cos(diff) > 0) return true;
		}
		return false;
	}

	private static boolean trench(int x, int dz, double d) {
		int ring = trenchAt(d);
		return ring >= 0 && !onBridge(x, dz, d, ring);
	}

	private static boolean bridge(int x, int dz, double d) {
		int ring = trenchAt(d);
		return ring >= 0 && onBridge(x, dz, d, ring);
	}
}
