package com.toast.aurapoints.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.toast.aurapoints.client.anim.PlayerAnimations;
import com.zigythebird.playeranim.mixin.PlayerModelAccessor;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.CapeLayer;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** CLIENT ONLY. The cape during our poses, the way it has always hung: flat on the back (PAL lets it swing on top of the pose). */
@Mixin(CapeLayer.class)
public abstract class CapePoseMixin {

	@Unique
	private final Matrix4f aurapoints$base = new Matrix4f();
	@Unique
	private final Matrix3f aurapoints$normals = new Matrix3f();

	@Inject(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/client/player/AbstractClientPlayer;FFFFFF)V", at = @At("HEAD"))
	private void aurapoints$from(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer player, float a, float b, float c, float d, float e, float f, CallbackInfo ci) {
		aurapoints$base.set(pose.last().pose());
		aurapoints$normals.set(pose.last().normal());
	}

	@WrapOperation(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/client/player/AbstractClientPlayer;FFFFFF)V",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/PlayerModel;renderCloak(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;II)V"))
	private void aurapoints$flat(PlayerModel<?> model, PoseStack pose, VertexConsumer to, int light, int overlay, Operation<Void> original, @Local(argsOnly = true) AbstractClientPlayer player) {
		if (PlayerAnimations.active(player)) PlayerAnimations.cape(pose, aurapoints$base, aurapoints$normals, model.body, ((PlayerModelAccessor) model).getCloak());
		original.call(model, pose, to, light, overlay);
	}
}
