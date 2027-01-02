package com.toast.aurapoints.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * CLIENT ONLY. A player's head while they start or stop swimming. The game blends it from where it was the frame before; PAL puts it back to
 * 0 before every frame, so it rose to the horizon and then snapped to the view. Here it goes straight from the view to the swimming pose and back.
 */
@Mixin(HumanoidModel.class)
public abstract class SwimHeadMixin {

	@Shadow
	public float swimAmount;

	@ModifyExpressionValue(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V",
			at = {@At(value = "INVOKE", target = "Lnet/minecraft/client/model/HumanoidModel;rotlerpRad(FFF)F", ordinal = 0),
					@At(value = "INVOKE", target = "Lnet/minecraft/client/model/HumanoidModel;rotlerpRad(FFF)F", ordinal = 1)}, require = 2)
	private float aurapoints$head(float game, @Local(argsOnly = true) LivingEntity entity, @Local(argsOnly = true, ordinal = 4) float pitch) {
		return entity instanceof AbstractClientPlayer ? Mth.lerp(swimAmount, pitch * Mth.DEG_TO_RAD, -Mth.PI / 4) : game;
	}
}
