package com.toast.aurapoints.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.toast.aurapoints.client.anim.PlayerAnimations;
import net.minecraft.client.model.ElytraModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.ElytraLayer;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** CLIENT ONLY. The elytra during our poses, as it has always been: with the pose's torso only (PAL adds the game's own lean, which the elytra already has). */
@Mixin(ElytraLayer.class)
public abstract class ElytraPoseMixin {

	@Unique
	private final Matrix4f aurapoints$base = new Matrix4f();
	@Unique
	private final Matrix3f aurapoints$normals = new Matrix3f();

	@Inject(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/LivingEntity;FFFFFF)V", at = @At("HEAD"))
	private void aurapoints$from(PoseStack pose, MultiBufferSource buffers, int light, LivingEntity entity, float a, float b, float c, float d, float e, float f, CallbackInfo ci) {
		aurapoints$base.set(pose.last().pose());
		aurapoints$normals.set(pose.last().normal());
	}

	@WrapOperation(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/LivingEntity;FFFFFF)V",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/ElytraModel;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;II)V"))
	private void aurapoints$torso(ElytraModel<?> model, PoseStack pose, VertexConsumer to, int light, int overlay, Operation<Void> original, @Local(argsOnly = true) LivingEntity entity) {
		if (entity instanceof AbstractClientPlayer p && PlayerAnimations.active(p)) PlayerAnimations.elytra(pose, aurapoints$base, aurapoints$normals, p);
		original.call(model, pose, to, light, overlay);
	}
}
