package com.toast.aurapoints.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.toast.aurapoints.client.SpiritFx;
import com.toast.aurapoints.client.SpiritGhosts;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** CLIENT ONLY. The Spirit aura: souls and ghosts are drawn see-through (client/SpiritGhosts), and some bodies not at all while their eyes are yours. */
@Mixin(EntityRenderDispatcher.class)
public abstract class EntityRenderDispatcherMixin {

	@ModifyVariable(method = "render", at = @At("HEAD"), argsOnly = true)
	private MultiBufferSource aurapoints$ghost(MultiBufferSource buffers, Entity entity, double x, double y, double z, float yaw, float partial, PoseStack pose, MultiBufferSource same, int light) {
		return SpiritGhosts.dress(buffers, entity);
	}

	@Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
	private void aurapoints$elsewhere(Entity entity, Frustum frustum, double x, double y, double z, CallbackInfoReturnable<Boolean> cir) {
		if (SpiritFx.hidden(entity)) cir.setReturnValue(false);
	}
}
