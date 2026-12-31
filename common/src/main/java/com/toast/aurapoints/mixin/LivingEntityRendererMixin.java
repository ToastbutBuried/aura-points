package com.toast.aurapoints.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.toast.aurapoints.client.SpiritPoses;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** CLIENT ONLY. The Spirit aura: a body with nobody in it hangs, whoever rides the Wild Hunt sits (client/SpiritPoses).
 * The Gravity aura: whoever falls sideways lies in the air that way (client/GravityPoses). */
@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin {

	@WrapOperation(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/EntityModel;setupAnim(Lnet/minecraft/world/entity/Entity;FFFFF)V"))
	private void aurapoints$spirit(EntityModel<?> model, Entity entity, float walk, float speed, float age, float headYaw, float headPitch, Operation<Void> original) {
		SpiritPoses.before(model, entity);
		original.call(model, entity, walk, speed, age, headYaw, headPitch);
		SpiritPoses.after(model, entity, age);
		com.toast.aurapoints.client.GravityPoses.after(model, entity, age);
	}

	@Inject(method = "setupRotations", at = @At("HEAD"))
	private void aurapoints$falls(LivingEntity entity, PoseStack pose, float bob, float yBodyRot, float partial, float scale, CallbackInfo ci) {
		com.toast.aurapoints.client.GravityPoses.turn(entity, pose, partial);
	}

	@Inject(method = "setupRotations", at = @At("TAIL"))
	private void aurapoints$limp(LivingEntity entity, PoseStack pose, float bob, float yBodyRot, float partial, float scale, CallbackInfo ci) {
		SpiritPoses.hang(entity, pose, partial);
	}
}
