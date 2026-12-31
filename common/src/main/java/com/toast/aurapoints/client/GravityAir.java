package com.toast.aurapoints.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/**
 * CLIENT ONLY. Everything of the Gravity aura you can see through: the air round the meteor, streaks, shadows on the ground.
 * It is drawn exactly as the game draws its see-through particles (same program, same moment), because that is the one way shader packs
 * keep blending on: Photon draws every half-transparent entity solid. Farthest first, always bright, it never hides anything.
 */
final class GravityAir {

	private GravityAir() {
	}

	/** Plain white, to be tinted. */
	private static final ResourceLocation WHITE = ResourceLocation.fromNamespaceAndPath("aurapoints", "textures/entity/incandescent_body.png");
	private static final ByteBufferBuilder ORDER = new ByteBufferBuilder(1 << 14);

	private static BufferBuilder open;
	private static ResourceLocation texture;

	static BufferBuilder open(ResourceLocation of) {
		texture = of;
		return open = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.PARTICLE);
	}

	static BufferBuilder white() {
		return open(WHITE);
	}

	static void close() {
		MeshData mesh = open.build();
		open = null;
		if (mesh == null) return;
		mesh.sortQuads(ORDER, RenderSystem.getVertexSorting());
		LightTexture light = Minecraft.getInstance().gameRenderer.lightTexture();
		light.turnOnLightLayer();
		RenderSystem.enableDepthTest();
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		RenderSystem.depthMask(false);
		RenderSystem.disableCull();
		RenderSystem.setShader(GameRenderer::getParticleShader);
		RenderSystem.setShaderTexture(0, texture);
		BufferUploader.drawWithShader(mesh);
		RenderSystem.enableCull();
		RenderSystem.depthMask(true);
		RenderSystem.disableBlend();
		light.turnOffLightLayer();
	}

	private static void corner(BufferBuilder to, double x, double y, double z, int argb) {
		to.addVertex((float) x, (float) y, (float) z).setUv(0.2f, 0.2f).setColor(argb).setLight(LightTexture.FULL_BRIGHT);
	}

	/** A long thin piece from a to b (already seen from the camera), always turned to it. It fades from one end's colour to the other's. */
	static void streak(BufferBuilder to, Vec3 a, Vec3 b, double wide, int argbA, int argbB) {
		Vec3 side = b.subtract(a).cross(a.add(b)).normalize().scale(wide / 2);
		if (side.lengthSqr() < 1.0e-9) return;
		corner(to, a.x - side.x, a.y - side.y, a.z - side.z, argbA);
		corner(to, a.x + side.x, a.y + side.y, a.z + side.z, argbA);
		corner(to, b.x + side.x, b.y + side.y, b.z + side.z, argbB);
		corner(to, b.x - side.x, b.y - side.y, b.z - side.z, argbB);
	}

	/** A small flat square on the ground. */
	static void tile(BufferBuilder to, double x, double y, double z, double size, int argb) {
		corner(to, x, y, z, argb);
		corner(to, x, y, z + size, argb);
		corner(to, x + size, y, z + size, argb);
		corner(to, x + size, y, z, argb);
	}

	static int argb(float alpha, int rgb) {
		return Math.round(Math.max(0, Math.min(1, alpha)) * 255) << 24 | rgb & 0xFFFFFF;
	}
}
