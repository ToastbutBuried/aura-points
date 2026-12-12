package com.toast.aurapoints.mixin;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** A raised mob's goals are swapped for a minion's (5.84.0, ability/Summoner via entity/MinionGoals). */
@Mixin(Mob.class)
public interface MobAccessor {
	@Accessor("goalSelector")
	GoalSelector aurapoints$goals();

	@Accessor("targetSelector")
	GoalSelector aurapoints$targets();

	/** Minions get gate-aware navigation (entity/MinionNavigation). */
	@Accessor("navigation")
	void aurapoints$setNavigation(net.minecraft.world.entity.ai.navigation.PathNavigation navigation);
}
