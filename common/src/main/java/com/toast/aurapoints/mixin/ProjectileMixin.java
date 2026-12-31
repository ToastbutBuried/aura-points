package com.toast.aurapoints.mixin;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileDeflection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A slowed or stopped projectile that gets deflected (shield, punched fireball) stays slowed on its new heading. */
@Mixin(Projectile.class)
public abstract class ProjectileMixin {

	/** Gravity: a shot the moon let go of, or a trident out of the Catch, only falls down. */
	@Inject(method = "canHitEntity", at = @At("HEAD"), cancellable = true)
	private void aurapoints$onlyFalls(Entity target, CallbackInfoReturnable<Boolean> cir) {
		if (com.toast.aurapoints.ability.GravityShots.harmless((Projectile) (Object) this)) cir.setReturnValue(false);
	}

	@Inject(method = "deflect", at = @At("HEAD"))
	private void aurapoints$deflectRealSpeed(ProjectileDeflection deflection, Entity by, Entity owner, boolean fromAttack, CallbackInfoReturnable<Boolean> cir) {
		com.toast.aurapoints.ability.TimeScale.beforeDeflect((Projectile) (Object) this);
	}

	@Inject(method = "deflect", at = @At("RETURN"))
	private void aurapoints$deflectedInSlowTime(ProjectileDeflection deflection, Entity by, Entity owner, boolean fromAttack, CallbackInfoReturnable<Boolean> cir) {
		com.toast.aurapoints.ability.TimeScale.onDeflect((Projectile) (Object) this);
	}
}
