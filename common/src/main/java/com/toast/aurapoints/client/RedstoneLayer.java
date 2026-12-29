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
import net.minecraft.client.renderer.texture.OverlayTexture;

/** CLIENT ONLY. The machine a Redstone player wears (client/RedstoneFx knows which parts are out): boots, the piston on the right arm, the pack with its small gun. A part that was knocked off is missing. */
public final class RedstoneLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {

	public RedstoneLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
		super(parent);
	}

	@Override
	public void render(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer player, float limbSwing, float limbSwingAmount,
					   float partial, float age, float headYaw, float headPitch) {
		RedstoneFx.Rig r = RedstoneFx.RIGS.get(player.getId());
		if (r == null || player.isInvisible() || player.isSpectator()) return;
		int overlay = LivingEntityRenderer.getOverlayCoords(player, 0);
		float now = RedstoneFx.clock + partial;
		var model = getParentModel();
		float boots = r.out(0, partial), arm = r.out(1, partial), pack = r.out(2, partial);
		on(pose, buffers, light, overlay, model.rightLeg, "rig_boot", 0, 0.75f, 0, boots);
		on(pose, buffers, light, overlay, model.leftLeg, "rig_boot", 0, 0.75f, 0, boots);
		on(pose, buffers, light, overlay, model.rightArm, "rig_arm", -1 / 16f, 0.64f, 0, arm);
		on(pose, buffers, light, overlay, model.body, "rig_pack", 0, 0.75f, 2.1f / 16, pack);
		float gun = r.gun(now) * pack;
		if (gun > 0.01f && model.body.visible) {
			pose.pushPose();
			model.body.translateAndRotate(pose);
			// on the frame of the pack, beside the head
			pose.translate(-6.2f / 16, 0.02f, 3.4f / 16);
			pose.scale(-gun, -gun, gun);
			pose.mulPose(Axis.YP.rotationDegrees(r.gunYaw(now)));
			pose.translate(-0.5f, 0, -0.5f + r.recoil(now) * 0.16f);
			EffectModels.render(EffectModels.REDSTONE.get("rig_gun"), pose, buffers, light, overlay);
			pose.popPose();
		}
	}

	/** On the end of a limb, the right way up again; it grows out of it. */
	private static void on(PoseStack pose, MultiBufferSource buffers, int light, int overlay, ModelPart limb, String what, float x, float y, float z, float size) {
		if (size < 0.02f || !limb.visible) return;
		pose.pushPose();
		limb.translateAndRotate(pose);
		pose.translate(x, y, z);
		pose.scale(-size, -size, size);
		pose.translate(-0.5f, 0, -0.5f);
		EffectModels.render(EffectModels.REDSTONE.get(what), pose, buffers, light, overlay);
		pose.popPose();
	}

	/** Your own bare hand in first person (mixin/PlayerRendererMixin). */
	public static void hand(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer player, ModelPart arm) {
		RedstoneFx.Rig r = RedstoneFx.RIGS.get(player.getId());
		if (r != null) on(pose, buffers, light, OverlayTexture.NO_OVERLAY, arm, "rig_arm", -1 / 16f, 0.64f, 0, r.out(1, 1));
	}
}
