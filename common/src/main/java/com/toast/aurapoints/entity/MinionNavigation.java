package com.toast.aurapoints.entity;

import com.toast.aurapoints.mixin.MobAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.ai.navigation.WallClimberNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.PathfindingContext;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.AABB;

/**
 * Minions path through fence gates (Toast 2026-12-12; trapdoors not needed): a closed gate counts as a closed wooden
 * door to their pathfinder, and {@link OpenGate} opens it on the way and shuts it behind them. Vanilla sees a closed
 * gate as a fence (a wall).
 */
public final class MinionNavigation {

	private MinionNavigation() {
	}

	/** Gives the mob gate-aware navigation when it walks with the plain vanilla kind (a drowned's swimming kind stays). */
	public static void apply(Mob mob, Level level) {
		var nav = mob.getNavigation();
		if (nav instanceof Ground || nav instanceof Climber) return;
		if (nav.getClass() == GroundPathNavigation.class) ((MobAccessor) mob).aurapoints$setNavigation(new Ground(mob, level));
		else if (nav.getClass() == WallClimberNavigation.class) ((MobAccessor) mob).aurapoints$setNavigation(new Climber(mob, level));
	}

	static final class Gates extends WalkNodeEvaluator {
		@Override
		public PathType getPathType(PathfindingContext context, int x, int y, int z) {
			PathType t = super.getPathType(context, x, y, z);
			if (t == PathType.FENCE) {
				BlockState s = context.getBlockState(new BlockPos(x, y, z));
				if (s.getBlock() instanceof FenceGateBlock && !s.getValue(FenceGateBlock.OPEN)) return PathType.DOOR_WOOD_CLOSED;
			}
			return t;
		}
	}

	static final class Ground extends GroundPathNavigation {
		Ground(Mob mob, Level level) {
			super(mob, level);
		}

		@Override
		protected PathFinder createPathFinder(int maxVisited) {
			nodeEvaluator = new Gates();
			nodeEvaluator.setCanPassDoors(true);
			return new PathFinder(nodeEvaluator, maxVisited);
		}
	}

	static final class Climber extends WallClimberNavigation {
		Climber(Mob mob, Level level) {
			super(mob, level);
		}

		@Override
		protected PathFinder createPathFinder(int maxVisited) {
			nodeEvaluator = new Gates();
			nodeEvaluator.setCanPassDoors(true);
			return new PathFinder(nodeEvaluator, maxVisited);
		}
	}

	/** Opens a closed fence gate on the minion's path; shuts it again about 1.5 s later, unless someone stands in it. */
	public static final class OpenGate extends Goal {
		private final Mob mob;
		private BlockPos gate;
		private int closeIn;

		public OpenGate(Mob mob) {
			this.mob = mob;
		}

		@Override
		public boolean canUse() {
			if (!(mob.getNavigation() instanceof GroundPathNavigation nav) || !nav.canOpenDoors()) return false;
			Path path = nav.getPath();
			if (path == null || path.isDone()) return false;
			for (int i = path.getNextNodeIndex(); i < Math.min(path.getNextNodeIndex() + 2, path.getNodeCount()); i++) {
				Node node = path.getNode(i);
				BlockPos pos = node.asBlockPos();
				if (mob.distanceToSqr(pos.getX() + 0.5, mob.getY(), pos.getZ() + 0.5) > 3.0) continue;
				if (closed(pos)) {
					gate = pos;
					return true;
				}
			}
			return false;
		}

		private boolean closed(BlockPos pos) {
			BlockState s = mob.level().getBlockState(pos);
			return s.getBlock() instanceof FenceGateBlock && !s.getValue(FenceGateBlock.OPEN);
		}

		@Override
		public void start() {
			closeIn = 30;
			set(true);
		}

		@Override
		public boolean canContinueToUse() {
			return closeIn > 0;
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void tick() {
			closeIn--;
		}

		@Override
		public void stop() {
			if (gate != null && mob.level().getEntitiesOfClass(LivingEntity.class, new AABB(gate)).isEmpty()) set(false);
			gate = null;
		}

		private void set(boolean open) {
			if (gate == null || !(mob.level() instanceof ServerLevel level)) return;
			BlockState s = level.getBlockState(gate);
			if (!(s.getBlock() instanceof FenceGateBlock) || s.getValue(FenceGateBlock.OPEN) == open) return;
			if (open) {
				Direction d = mob.getDirection();
				if (s.getValue(FenceGateBlock.FACING) == d.getOpposite()) s = s.setValue(FenceGateBlock.FACING, d);
			}
			level.setBlock(gate, s.setValue(FenceGateBlock.OPEN, open), 10);
			level.playSound(null, gate, open ? SoundEvents.FENCE_GATE_OPEN : SoundEvents.FENCE_GATE_CLOSE, SoundSource.BLOCKS, 1f,
					level.getRandom().nextFloat() * 0.1f + 0.9f);
			level.gameEvent(mob, open ? GameEvent.BLOCK_OPEN : GameEvent.BLOCK_CLOSE, gate);
		}
	}
}
