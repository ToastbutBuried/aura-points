package com.toast.aurapoints.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;

/** CLIENT ONLY. The Overgrown crust (ability/Spore, client/SporeFx): a plate a limb, it creeps outwards from the body and comes off piece by piece. */
public final class SporeLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {

	/** In the order they come off: the legs first, the body last. */
	static final int LEG_RIGHT = 0, LEG_LEFT = 1, ARM_RIGHT = 2, ARM_LEFT = 3, BODY = 4, PIECES = 5;

	public SporeLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
		super(parent);
	}

	@Override
	public void render(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer player, float limbSwing, float limbSwingAmount,
					   float partial, float age, float headYaw, float headPitch) {
		SporeFx.Crust c = SporeFx.crust(player.getId());
		if (c == null || player.isInvisible() || player.isSpectator()) return;
		int overlay = LivingEntityRenderer.getOverlayCoords(player, 0);
		var model = getParentModel();
		for (int i = 0; i < PIECES; i++) {
			SporeMotion.Moment m = c.moment(i, partial);
			if (m == null) continue;
			ModelPart limb = switch (i) {
				case LEG_RIGHT -> model.rightLeg;
				case LEG_LEFT -> model.leftLeg;
				case ARM_RIGHT -> model.rightArm;
				case ARM_LEFT -> model.leftArm;
				default -> model.body;
			};
			if (!limb.visible) continue;
			boolean arm = i == ARM_RIGHT || i == ARM_LEFT;
			pose.pushPose();
			limb.translateAndRotate(pose);
			// the end of the limb, the right way up again
			pose.translate(i == ARM_RIGHT ? -1 / 16f : i == ARM_LEFT ? 1 / 16f : 0, arm ? 0.625f : 0.75f, 0);
			pose.scale(-1, -1, 1);
			pose.translate(-0.5f, 0, -0.5f);
			SporeMotion.CRUST.draw((c.thick ? EffectModels.CRUST_THICK : EffectModels.CRUST_THIN)[i], pose, buffers, light, overlay, m);
			pose.popPose();
		}
	}
}
