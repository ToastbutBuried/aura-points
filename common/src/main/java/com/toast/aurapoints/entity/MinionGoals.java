package com.toast.aurapoints.entity;

import com.toast.aurapoints.ability.Summoner;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.ai.goal.LeapAtTargetGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.OpenDoorGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.ZombieAttackGoal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/**
 * The goals of a Summoner's minion (5.84.0): the summoned ones (SummonZombie ...) and raised vanilla mobs alike. No
 * target goals: ability/Summoner picks every minion's target (mode, owner, mayHarm) and MobMixin refuses any other.
 * Wooden doors and fence gates open (MinionNavigation); nothing breaks blocks.
 */
public final class MinionGoals {

	private MinionGoals() {
	}

	/**
	 * Replaces the mob's goals. {@code constructing}: called from registerGoals inside the constructor (a skeleton's own
	 * constructor adds its bow goal afterwards); false for a raised mob (its bow goal is put back here).
	 */
	public static void install(Mob mob, GoalSelector goals, GoalSelector targets, boolean constructing) {
		goals.removeAllGoals(g -> true);
		targets.removeAllGoals(g -> true);
		goals.addGoal(0, new FloatGoal(mob));
		if (mob instanceof PathfinderMob pm) {
			if (mob instanceof AbstractSkeleton skeleton) {
				if (!constructing) skeleton.reassessWeaponGoal();
			} else if (mob instanceof Zombie zombie) {
				goals.addGoal(2, new ZombieAttackGoal(zombie, 1.2, true));
			} else {
				goals.addGoal(2, new MeleeAttackGoal(pm, 1.2, true));
			}
			if (mob instanceof Spider) goals.addGoal(1, new LeapAtTargetGoal(mob, 0.4f));
			goals.addGoal(3, new FollowOwner(pm));
		}
		MinionNavigation.apply(mob, mob.level());
		if (mob.getNavigation() instanceof GroundPathNavigation nav) {
			nav.setCanOpenDoors(true);
			goals.addGoal(4, new OpenDoorGoal(mob, true));
			goals.addGoal(4, new MinionNavigation.OpenGate(mob));
		}
		goals.addGoal(6, new LookAtPlayerGoal(mob, Player.class, 8f));
		goals.addGoal(7, new RandomLookAroundGoal(mob));
	}

	/** Back to the owner (or to its slot in a Bone Ward ring) when it has nothing to fight, or always in Follow mode. */
	static final class FollowOwner extends Goal {
		private final PathfinderMob mob;
		private ServerPlayer owner;
		private int recalc;

		FollowOwner(PathfinderMob mob) {
			this.mob = mob;
			setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
		}

		@Override
		public boolean canUse() {
			owner = Summoner.ownerOf(mob);
			if (owner == null || owner.level() != mob.level() || !Summoner.mayWander(mob)) return false;
			double start = Summoner.followStart(mob);
			return Summoner.followSpot(mob, owner).distanceToSqr(mob.position()) > start * start;
		}

		@Override
		public boolean canContinueToUse() {
			return owner != null && owner.isAlive() && owner.level() == mob.level() && Summoner.mayWander(mob)
					&& Summoner.followSpot(mob, owner).distanceToSqr(mob.position()) > Summoner.followStop(mob) * Summoner.followStop(mob)
					&& !mob.getNavigation().isDone();
		}

		@Override
		public void start() {
			recalc = 0;
		}

		@Override
		public void stop() {
			owner = null;
			mob.getNavigation().stop();
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void tick() {
			if (owner == null) return;
			mob.getLookControl().setLookAt(owner, 10f, mob.getMaxHeadXRot());
			if (--recalc <= 0) {
				recalc = adjustedTickDelay(10);
				Vec3 to = Summoner.followSpot(mob, owner);
				mob.getNavigation().moveTo(to.x, to.y, to.z, 1.2);
			}
		}
	}
}
