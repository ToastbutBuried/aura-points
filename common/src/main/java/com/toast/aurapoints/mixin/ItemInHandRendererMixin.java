package com.toast.aurapoints.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.toast.aurapoints.client.ImpactFx;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * CLIENT ONLY. Impact feel in first person (5.73): the cast recoil moves both hands, and a big hit's hit-stop holds
 * the swing still (client/ImpactFx). GameRenderer pushes the pose before this method and pops it after, so the
 * change at HEAD stays inside the hands. Vanilla's method, so one mixin covers NeoForge and Fabric.
 */
@Mixin(ItemInHandRenderer.class)
public abstract class ItemInHandRendererMixin {

	@Inject(method = "renderHandsWithItems", at = @At("HEAD"))
	private void aurapoints$recoil(float partialTick, PoseStack pose, MultiBufferSource.BufferSource buffers, LocalPlayer player, int light, CallbackInfo ci) {
		ImpactFx.applyHand(pose);
		com.toast.aurapoints.client.FateFx.renderHand(pose, buffers, player, light, partialTick);
	}

	/** Fate's Butterfingers: the weapon is lying about or flying somewhere (client/FateBodies), the hand is empty. */
	@Inject(method = "renderItem", at = @At("HEAD"), cancellable = true)
	private void aurapoints$butterfingers(net.minecraft.world.entity.LivingEntity entity, net.minecraft.world.item.ItemStack stack, net.minecraft.world.item.ItemDisplayContext how, boolean left, PoseStack pose, MultiBufferSource buffers, int light, CallbackInfo ci) {
		if (com.toast.aurapoints.client.FateBodies.handEmpty(entity, stack)) ci.cancel();
	}

	/** On ice skates your real arms swing in the view (client/SkateView): the empty hand steps aside. */
	@Inject(method = "renderPlayerArm", at = @At("HEAD"), cancellable = true)
	private void aurapoints$skatingArms(PoseStack pose, MultiBufferSource buffers, int light, float equip, float swing, net.minecraft.world.entity.HumanoidArm arm, CallbackInfo ci) {
		if (com.toast.aurapoints.client.SkateView.ownArms()) ci.cancel();
	}

	@WrapOperation(method = "renderHandsWithItems",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;getAttackAnim(F)F"))
	private float aurapoints$hitStop(LocalPlayer player, float partialTick, Operation<Float> original) {
		return ImpactFx.attackAnim(original.call(player, partialTick));
	}
}
