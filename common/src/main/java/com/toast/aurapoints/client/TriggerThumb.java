package com.toast.aurapoints.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.toast.aurapoints.network.BendingAnimPacket;
import com.toast.aurapoints.network.ClientAuraState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.PlayerItemInHandLayer;
import net.minecraft.util.Mth;

/**
 * CLIENT ONLY. The thumb of Trigger's Click: up on the fist, then down. In the colours of their own hand (added by mixin/PlayerRendererMixin).
 * It is an item-in-hand layer only because those are the ones Player Animator also draws in first person.
 */
public final class TriggerThumb extends PlayerItemInHandLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {

	private static final ModelPart THUMB = thumb();

	public TriggerThumb(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
		super(parent, Minecraft.getInstance().getEntityRenderDispatcher().getItemInHandRenderer());
	}

	private static ModelPart thumb() {
		MeshDefinition mesh = new MeshDefinition();
		// painted with the hand's end of the right arm
		mesh.getRoot().addOrReplaceChild("thumb", CubeListBuilder.create().texOffs(44, 28).addBox(-0.5f, -0.1f, -0.5f, 1, 2, 1), PartPose.ZERO);
		return LayerDefinition.create(mesh, 64, 64).bakeRoot().getChild("thumb");
	}

	@Override
	public void render(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer player, float limbSwing, float limbSwingAmount, float partial, float age, float headYaw, float headPitch) {
		long[] s = ClientAuraState.bendState(player.getId());
		if (s == null || s[0] != BendingAnimPacket.GESTURE || s[2] != BendingAnimPacket.GESTURE_TRIGGER || s[3] != BendingAnimPacket.TRIGGER_CLICK || player.isInvisible() || player.isSpectator()) return;
		ModelPart arm = getParentModel().rightArm;
		if (!arm.visible) return;
		float t = (System.currentTimeMillis() - s[1]) / 50f, size = 1.55f * Mth.clamp(t * 2, 0, 1) * Mth.clamp((13 - t) / 2, 0, 1);
		if (size <= 0) return;
		// up, down within a tick, held, and up again while the fist is still there
		float down = Mth.clamp((t - TriggerGestures.PRESS + 0.5f) * 1.4f, 0, 1) * (1 - Mth.clamp((t - 5) / 1.5f, 0, 1));
		pose.pushPose();
		arm.translateAndRotate(pose);
		// on the upper side of the fist: the arm points along +y, its front (-z) is up once it is raised
		pose.translate(-1f / 16, 7.4f / 16, -2f / 16);
		pose.mulPose(Axis.XP.rotationDegrees(Mth.lerp(down, -105, -14)));
		pose.scale(size, size, size);
		THUMB.render(pose, buffers.getBuffer(RenderType.entityTranslucent(player.getSkin().texture())), light, LivingEntityRenderer.getOverlayCoords(player, 0));
		pose.popPose();
	}
}
