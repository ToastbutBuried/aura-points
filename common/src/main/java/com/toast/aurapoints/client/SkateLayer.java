package com.toast.aurapoints.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;

/** CLIENT ONLY. The ice skates on a Skater's feet, one model per leg, moving with it (added by mixin/PlayerRendererMixin). */
public final class SkateLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {

	public SkateLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
		super(parent);
	}

	@Override
	public void render(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer player, float limbSwing, float limbSwingAmount,
					   float partial, float age, float headYaw, float headPitch) {
		Skating.Rider r = Skating.of(player.getId());
		if (r == null || r.weight <= 0 && r.weightO <= 0 || player.isInvisible() || player.isSpectator()) return;
		SkatingAnimation anim = SkatingAnimation.of(player);
		SkatingPose p = anim == null ? null : anim.pose(r, partial);
		float size = Math.max(0.01f, r.weightO + (r.weight - r.weightO) * partial);
		int overlay = LivingEntityRenderer.getOverlayCoords(player, 0);
		skate(pose, buffers, light, overlay, getParentModel().rightLeg, EffectModels.SKATE_RIGHT, p == null ? 0 : p.skateR, size);
		skate(pose, buffers, light, overlay, getParentModel().leftLeg, EffectModels.SKATE_LEFT, p == null ? 0 : p.skateL, size);
	}

	static void skate(PoseStack pose, MultiBufferSource buffers, int light, int overlay, ModelPart leg, net.minecraft.client.resources.model.ModelResourceLocation model,
							  float tilt, float size) {
		if (!leg.visible) return;
		pose.pushPose();
		leg.translateAndRotate(pose);
		// the sole of the foot, the right way up again
		pose.translate(0, 0.75f, 0);
		pose.scale(-size, -size, size);
		pose.mulPose(Axis.XP.rotationDegrees(tilt));
		pose.translate(-0.5f, -SkatingPose.BLADE / 16f, -0.5f);
		EffectModels.render(model, pose, buffers, light, overlay);
		pose.popPose();
	}
}
