package com.toast.aurapoints.neoforge.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.toast.aurapoints.classes.client.kits.BulwarkShield;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** CLIENT ONLY. A thrown shield is not in the hand while it flies (first person: {@link BulwarkShield#onHand}). */
@Mixin(ItemInHandLayer.class)
public class ShieldInHandMixin {
	@Inject(method = "renderArmWithItem", at = @At("HEAD"), cancellable = true, require = 0)
	private void aurapoints$shieldOut(LivingEntity who, ItemStack stack, ItemDisplayContext context, HumanoidArm arm, PoseStack pose, MultiBufferSource buffer, int light, CallbackInfo ci) {
		if (BulwarkShield.away(who, arm, stack)) ci.cancel();
	}
}
