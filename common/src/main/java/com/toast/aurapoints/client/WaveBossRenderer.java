package com.toast.aurapoints.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.toast.aurapoints.arena.WaveBoss;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.model.DefaultedEntityGeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;

/** CLIENT ONLY. The wave bosses (arena/WaveBoss): their own pace of time, runes in the colour of their aura. */
public class WaveBossRenderer<T extends WaveBoss> extends GeoEntityRenderer<T> {

	public WaveBossRenderer(EntityRendererProvider.Context context, String model, float shadow) {
		super(context, new DefaultedEntityGeoModel<T>(ResourceLocation.fromNamespaceAndPath("aurapoints", model)) {
			/** The part of a tick goes by at the boss's pace too: a paused one stands perfectly still. */
			@Override
			public void handleAnimations(T boss, long id, AnimationState<T> state, float partialTick) {
				super.handleAnimations(boss, id, state, partialTick * boss.pace());
			}
		});
		shadowRadius = shadow;
		addRenderLayer(new AutoGlowingGeoLayer<>(this) {
			@Override
			public void render(PoseStack pose, T boss, BakedGeoModel baked, RenderType type, MultiBufferSource buffers, VertexConsumer buffer, float partialTick, int light, int overlay) {
				type = getRenderType(boss);
				if (type == null) return;
				// near white in the texture: here it takes the colour, kept bright enough to read as light
				int rgb = boss.glow(), r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255;
				double k = 0.82 + 0.18 * Math.sin((boss.tickCount + partialTick) * 0.12);
				int argb = 0xFF << 24 | lift(r, k) << 16 | lift(g, k) << 8 | lift(b, k);
				getRenderer().reRender(baked, pose, buffers, boss, type, buffers.getBuffer(type), partialTick, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, argb);
			}
		});
	}

	private static int lift(int c, double k) {
		return (int) ((70 + c * 185 / 255.0) * k);
	}

	/** The models face -Z; no vanilla death tilt, it has a clip for that. */
	@Override
	protected void applyRotations(T boss, PoseStack pose, float age, float yaw, float partialTick, float scale) {
		pose.mulPose(Axis.YP.rotationDegrees(180f - Mth.rotLerp(partialTick, boss.yRotO, boss.getYRot())));
	}

	/** Red when it is hit, not the whole time it dies. */
	@Override
	public int getPackedOverlay(T boss, float u, float partialTick) {
		return boss.deathTime > 0 ? OverlayTexture.NO_OVERLAY : super.getPackedOverlay(boss, u, partialTick);
	}

	/** Never lost in a Blackout. */
	@Override
	protected int getBlockLightLevel(T boss, BlockPos pos) {
		return Math.max(7, super.getBlockLightLevel(boss, pos));
	}
}
