package com.toast.aurapoints.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.toast.aurapoints.entity.CollisionPlatform;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * Draws aurapoints:platform as its real hitbox: an opaque purpur slab (axis-aligned like the collision box) with a dark
 * arrow on top pointing where it faces. Invisible (the effect) = nothing at all; the dispatcher already drops the
 * shadow and the F3+B box for invisible entities. Opaque on purpose: half-transparent faces break under shaders.
 */
public class CollisionPlatformRenderer extends EntityRenderer<CollisionPlatform> {

	private static final ResourceLocation TEXTURE = ResourceLocation.withDefaultNamespace("textures/block/purpur_block.png");

	public CollisionPlatformRenderer(EntityRendererProvider.Context context) {
		super(context);
		shadowRadius = 0f;
	}

	@Override
	public ResourceLocation getTextureLocation(CollisionPlatform entity) {
		return TEXTURE;
	}

	@Override
	public void render(CollisionPlatform entity, float yaw, float partialTick, PoseStack poseStack, MultiBufferSource buffers, int light) {
		if (entity.isInvisible()) return;
		VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
		float r = entity.getBbWidth() / 2f, h = entity.getBbHeight();
		PoseStack.Pose pose = poseStack.last();
		int c = 255;
		// top, bottom
		quad(vc, pose, light, c, -r, h, -r, -r, h, r, r, h, r, r, h, -r, 0, 1, 0);
		quad(vc, pose, light, c, -r, 0, r, -r, 0, -r, r, 0, -r, r, 0, r, 0, -1, 0);
		// sides, a little darker like block shading
		int s = 204;
		quad(vc, pose, light, s, -r, 0, -r, -r, h, -r, r, h, -r, r, 0, -r, 0, 0, -1);
		quad(vc, pose, light, s, r, 0, r, r, h, r, -r, h, r, -r, 0, r, 0, 0, 1);
		quad(vc, pose, light, s, -r, 0, r, -r, h, r, -r, h, -r, -r, 0, -r, -1, 0, 0);
		quad(vc, pose, light, s, r, 0, -r, r, h, -r, r, h, r, r, 0, r, 1, 0, 0);

		// facing arrow: yaw 0 = +Z (south), same turn as the seats
		poseStack.pushPose();
		poseStack.translate(0, h + 0.005, 0);
		poseStack.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(partialTick, entity.yRotO, entity.getYRot())));
		PoseStack.Pose top = poseStack.last();
		float len = r * 0.8f, half = Math.max(0.03f, r * 0.06f), head = Math.max(0.08f, r * 0.2f);
		int d = 70;
		quad(vc, top, light, d, -half, 0, 0, -half, 0, len - head, half, 0, len - head, half, 0, 0, 0, 1, 0);
		quad(vc, top, light, d, -head, 0, len - head, 0, 0, len, 0, 0, len, head, 0, len - head, 0, 1, 0);
		poseStack.popPose();

		super.render(entity, yaw, partialTick, poseStack, buffers, light);
	}

	/** One textured quad, corners in order (u,v) = (0,1) (0,0) (1,0) (1,1); {@code shade} greys the texture. */
	private static void quad(VertexConsumer vc, PoseStack.Pose pose, int light, int shade,
			float x1, float y1, float z1, float x2, float y2, float z2, float x3, float y3, float z3, float x4, float y4, float z4,
			float nx, float ny, float nz) {
		vertex(vc, pose, light, shade, x1, y1, z1, 0, 1, nx, ny, nz);
		vertex(vc, pose, light, shade, x2, y2, z2, 0, 0, nx, ny, nz);
		vertex(vc, pose, light, shade, x3, y3, z3, 1, 0, nx, ny, nz);
		vertex(vc, pose, light, shade, x4, y4, z4, 1, 1, nx, ny, nz);
	}

	private static void vertex(VertexConsumer vc, PoseStack.Pose pose, int light, int shade, float x, float y, float z, float u, float v,
			float nx, float ny, float nz) {
		vc.addVertex(pose, x, y, z).setColor(shade, shade, shade, 255).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
				.setLight(light).setNormal(pose, nx, ny, nz);
	}
}
