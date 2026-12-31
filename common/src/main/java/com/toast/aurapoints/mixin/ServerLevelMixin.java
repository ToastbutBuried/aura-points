package com.toast.aurapoints.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Stopped time: a stopped projectile doesn't tick at all, so it can't fly, hit anything or age. */
@Mixin(ServerLevel.class)
public abstract class ServerLevelMixin {

	@Inject(method = "tickNonPassenger", at = @At("HEAD"), cancellable = true)
	private void aurapoints$stoppedProjectile(Entity entity, CallbackInfo ci) {
		if (com.toast.aurapoints.ability.TimeScale.skipTick(entity) || com.toast.aurapoints.ability.GravityShots.holds(entity)) ci.cancel();
	}
}
