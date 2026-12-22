package com.toast.aurapoints.client;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * CLIENT ONLY. The ground as a skater feels it: Minecraft's hills are stairs, the ice laid over them is a ramp. Read off the
 * blocks along the way they are heading: {@link #mean} runs through the middle of the steps (for the eyes), {@link #ice} lies on
 * their edges and never dips into a block (for the ice and the skates).
 */
final class SkateGround {

	private SkateGround() {
	}

	private static final float STEP = 0.25f;
	private static final int REACH = 10;
	/** Half the length of a ramp over a single step, in samples: 1 block. */
	private static final int ICE = 4;

	private static final float[] H = new float[2 * REACH + 1];
	static float mean, ice;

	/** The top of what carries a skater at this spot, from a step above {@code near} to a step below; NaN = nothing there, or a wall. */
	static float height(Level level, double x, double z, double near) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		double lx = x - Mth.floor(x), lz = z - Mth.floor(z);
		for (int y = Mth.floor(near + 1.1); y >= Mth.floor(near - 1.2) - 1; y--) {
			pos.set(Mth.floor(x), y, Mth.floor(z));
			BlockState state = level.getBlockState(pos);
			double top = Double.NEGATIVE_INFINITY;
			if (!state.isAir()) {
				VoxelShape shape = state.getCollisionShape(level, pos);
				if (!shape.isEmpty()) top = shape.max(Direction.Axis.Y, lz, lx);
			}
			if (state.getFluidState().is(FluidTags.WATER)) top = Math.max(top, state.getFluidState().getHeight(level, pos));
			if (top == Double.NEGATIVE_INFINITY) continue;
			top += y;
			return top > near + 1.1 || top < near - 1.2 ? Float.NaN : (float) top;
		}
		return Float.NaN;
	}

	/** Works out {@link #mean} and {@link #ice} at (x, y, z), both as an offset to y; (dx, dz) = the way ahead, length 1. */
	static void read(Level level, double x, double y, double z, double dx, double dz) {
		float mid = height(level, x, z, y);
		H[REACH] = Float.isNaN(mid) ? 0 : (float) (mid - y);
		// outwards both ways; a wall or a drop ends it, the ground is taken as going on level there
		for (int way = -1; way <= 1; way += 2) {
			float last = H[REACH];
			boolean open = true;
			for (int i = 1; i <= REACH; i++) {
				if (open) {
					float h = height(level, x + dx * i * way * STEP, z + dz * i * way * STEP, y + last);
					if (Float.isNaN(h)) open = false;
					else last = (float) (h - y);
				}
				H[REACH + i * way] = last;
			}
		}
		float sum = 0;
		for (float h : H) sum += h;
		mean = sum / H.length;
		sum = 0;
		for (int i = -ICE; i <= ICE; i++) {
			float top = Float.NEGATIVE_INFINITY;
			for (int j = -ICE; j <= ICE; j++) top = Math.max(top, H[REACH + i + j]);
			sum += top;
		}
		ice = sum / (2 * ICE + 1);
	}
}
