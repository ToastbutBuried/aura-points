package com.toast.aurapoints.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.toast.aurapoints.ability.TimeScale;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Slowed time (5.82.2): a slowed creeper's fuse burns only on its time scale's share of ticks. */
@Mixin(Creeper.class)
public abstract class CreeperTimeMixin {

	@ModifyExpressionValue(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/monster/Creeper;getSwellDir()I"))
	private int aurapoints$slowFuse(int dir) {
		return TimeScale.fuseStep((Creeper) (Object) this, dir);
	}

	/** Hijacked (Spore, 6.0.0): the blast hurts, the ground stays whole. */
	@ModifyArg(method = "explodeCreeper", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/level/Level;explode(Lnet/minecraft/world/entity/Entity;DDDFLnet/minecraft/world/level/Level$ExplosionInteraction;)Lnet/minecraft/world/level/Explosion;"))
	private Level.ExplosionInteraction aurapoints$tameBlast(Level.ExplosionInteraction how) {
		return com.toast.aurapoints.ability.Spore.tamesBlast((Creeper) (Object) this)
				|| com.toast.aurapoints.ability.Spirit.tame((Creeper) (Object) this) ? Level.ExplosionInteraction.NONE : how;
	}
}
