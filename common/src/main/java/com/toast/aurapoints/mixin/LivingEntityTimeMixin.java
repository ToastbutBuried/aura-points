package com.toast.aurapoints.mixin;

import com.toast.aurapoints.ability.TimeScale;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Slowed time (5.82.2): a slowed mob's whole movement step runs in slow motion - jumps, leaps, knockback and gravity
 * too, not only its walking speed. {@link TimeScale#beforeTravel} / {@link TimeScale#afterTravel} wrap the travel call
 * (every override of travel is reached through it); EntityMixin scales the move in between.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityTimeMixin {

	@Inject(method = "aiStep", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;travel(Lnet/minecraft/world/phys/Vec3;)V"))
	private void aurapoints$beforeTravel(CallbackInfo ci) {
		TimeScale.beforeTravel((LivingEntity) (Object) this);
	}

	@Inject(method = "aiStep", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;travel(Lnet/minecraft/world/phys/Vec3;)V", shift = At.Shift.AFTER))
	private void aurapoints$afterTravel(CallbackInfo ci) {
		TimeScale.afterTravel((LivingEntity) (Object) this);
	}
}
