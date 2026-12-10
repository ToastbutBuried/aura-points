package com.toast.aurapoints.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.toast.aurapoints.ability.TimeScale;
import net.minecraft.world.entity.monster.Creeper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Slowed time (5.82.2): a slowed creeper's fuse burns only on its time scale's share of ticks. */
@Mixin(Creeper.class)
public abstract class CreeperTimeMixin {

	@ModifyExpressionValue(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/monster/Creeper;getSwellDir()I"))
	private int aurapoints$slowFuse(int dir) {
		return TimeScale.fuseStep((Creeper) (Object) this, dir);
	}
}
