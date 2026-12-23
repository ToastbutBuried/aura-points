package com.toast.aurapoints.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.toast.aurapoints.ability.SkateState;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** CLIENT ONLY. A Skater's ice skates take the place of their armor boots while they are on (only to look at: the armor still counts). */
@Mixin(HumanoidArmorLayer.class)
public abstract class HumanoidArmorLayerMixin {

	@Unique
	private static boolean aurapoints$skates;

	@Inject(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/LivingEntity;FFFFFF)V", at = @At("HEAD"), cancellable = true)
	private void aurapoints$who(PoseStack pose, MultiBufferSource buffers, int light, LivingEntity entity, float a, float b, float c, float d, float e, float f, CallbackInfo ci) {
		// nothing but light: no armor to be seen on it
		if (com.toast.aurapoints.client.WhiteFire.isLight(entity)) ci.cancel();
		aurapoints$skates = entity instanceof Player p && SkateState.skating(p);
	}

	@Inject(method = "setPartVisibility", at = @At("TAIL"))
	private void aurapoints$noBoots(HumanoidModel<?> model, EquipmentSlot slot, CallbackInfo ci) {
		if (aurapoints$skates && slot == EquipmentSlot.FEET) model.setAllVisible(false);
	}
}
