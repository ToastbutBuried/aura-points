package com.toast.aurapoints.classes.kits;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/** What walls and edges a Freerunner can use. The client looks to move, the server looks to believe it. */
public final class FreerunnerGround {
	private FreerunnerGround() {
	}

	private static final Vec3[] SIDES = {new Vec3(1, 0, 0), new Vec3(-1, 0, 0), new Vec3(0, 0, 1), new Vec3(0, 0, -1)};

	private static boolean free(Player p, AABB box) {
		return p.level().noBlockCollision(p, box);
	}

	private static AABB standing(Player p) {
		return p.getDimensions(Pose.STANDING).makeBoundingBox(p.position()).deflate(1.0E-4, 0, 1.0E-4);
	}

	/** Is there room to stand up right here? */
	public static boolean roomToStand(Player p) {
		return p.level().noCollision(p, standing(p).deflate(1.0E-7));
	}

	/** On a block, not on something that moves (a Create train, a boat, somebody's head). */
	public static boolean onBlocks(Player p) {
		return !free(p, p.getBoundingBox().move(0, -0.3, 0));
	}

	private static boolean ladder(Player p, Vec3 side) {
		if (p.onClimbable()) return true;
		for (double y : new double[]{0.3, 1.3}) {
			for (double far : new double[]{0, 0.45}) {
				BlockState s = p.level().getBlockState(BlockPos.containing(p.getX() + side.x * far, p.getY() + y, p.getZ() + side.z * far));
				if (s.is(BlockTags.CLIMBABLE)) return true;
			}
		}
		return false;
	}

	/** A wall from the feet to the head, {@code reach} blocks to that side. */
	public static boolean wallAt(Player p, Vec3 side, double reach) {
		AABB b = standing(p);
		Vec3 to = side.scale(reach);
		return !free(p, new AABB(b.minX, b.minY + 0.15, b.minZ, b.maxX, b.minY + 0.6, b.maxZ).move(to)) && !free(p, new AABB(b.minX, b.minY + 1.1, b.minZ, b.maxX, b.minY + 1.6, b.maxZ).move(to));
	}

	/** The wall beside somebody on their way along {@code dir}, as the direction towards it. Null = nothing to run on. */
	@Nullable
	public static Vec3 wall(Player p, Vec3 dir, double reach) {
		Vec3 best = null;
		for (Vec3 side : SIDES) {
			double into = dir.dot(side);
			if (into < -0.26 || into > 0.8 || best != null && into < dir.dot(best) || !wallAt(p, side, reach)) continue;
			// a shaft or a narrow passage is no place to run up
			if (!free(p, standing(p).deflate(0, 0.3, 0).move(side.scale(-0.75))) || ladder(p, side)) continue;
			best = side;
		}
		return best;
	}

	/** Air under the feet and nothing in the way of the next steps along the wall. */
	public static boolean clear(Player p, Vec3 along) {
		return free(p, p.getBoundingBox().move(0, -0.45, 0)) && free(p, standing(p).deflate(0, 0.05, 0).move(along.scale(0.45)));
	}

	/** Any wall at arm's length, for the server's look at it: positions of a client are a little behind. */
	public static boolean beside(Player p) {
		for (Vec3 side : SIDES) if (wallAt(p, side, 0.75)) return true;
		return false;
	}

	/**
	 * The height (y) of the edge right ahead that can be vaulted, NaN = none: 1 to 2 blocks over {@code floor} (the last ground), free above,
	 * and not the first step of a staircase of whole blocks.
	 */
	public static double ledge(Player p, Vec3 dir, double reach, double floor) {
		Vec3 to = Vec3.atLowerCornerOf(Direction.getNearest(dir.x, 0, dir.z).getNormal());
		if (dir.dot(to) < 0.75) return Double.NaN;
		AABB me = standing(p), ahead = me.move(to.scale(reach));
		if (free(p, ahead)) return Double.NaN;
		double up = Double.NaN;
		for (int i = 1; i <= 34; i++) {
			if (free(p, ahead.move(0, i / 16.0, 0))) {
				up = i / 16.0;
				break;
			}
		}
		double top = p.getY() + up;
		if (Double.isNaN(up) || up < 0.2 || top - floor < 0.9 || top - floor > 2.07) return Double.NaN;
		if (!free(p, me.expandTowards(0, up + 0.05, 0))) return Double.NaN;
		// up a hill or a big stair: that is climbing, not vaulting
		// already over a higher step than the one they jumped from (jumping up stairs two at a time)
		if (p.getY() - floor > 0.2 && !free(p, new AABB(me.minX, floor + 0.05, me.minZ, me.maxX, p.getY() - 0.01, me.maxZ))) return Double.NaN;
		if (top - floor < 1.2) {
			if (!free(p, ahead.move(0, up, 0).move(to.scale(1.1)))) return Double.NaN;
			// the last step of one: the ground behind is lower already
			AABB behind = me.move(to.scale(-1.1));
			if (free(p, new AABB(behind.minX, floor - 0.4, behind.minZ, behind.maxX, floor - 0.05, behind.maxZ))) return Double.NaN;
		}
		BlockPos on = BlockPos.containing(p.getX() + to.x * (reach + 0.3), top - 0.3, p.getZ() + to.z * (reach + 0.3));
		BlockState s = p.level().getBlockState(on);
		if (s.is(BlockTags.CLIMBABLE) || s.is(Blocks.CACTUS) || s.is(Blocks.MAGMA_BLOCK) || s.is(BlockTags.CAMPFIRES)) return Double.NaN;
		return top;
	}

	/** Air between two bodies, 0 = they touch. */
	public static double gap(AABB a, AABB b) {
		double x = Math.max(0, Math.max(a.minX - b.maxX, b.minX - a.maxX)), y = Math.max(0, Math.max(a.minY - b.maxY, b.minY - a.maxY)), z = Math.max(0, Math.max(a.minZ - b.maxZ, b.minZ - a.maxZ));
		return Math.sqrt(x * x + y * y + z * z);
	}

	/** Something to vault within reach, for the server. */
	public static boolean edgeNear(Player p) {
		AABB b = standing(p).inflate(1, 0, 1);
		return !free(p, new AABB(b.minX, b.minY + 0.15, b.minZ, b.maxX, b.maxY, b.maxZ));
	}
}
