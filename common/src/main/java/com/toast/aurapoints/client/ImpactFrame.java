package com.toast.aurapoints.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.toast.aurapoints.AuraPoints;
import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.mixin.GameRendererInvoker;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.neoforge.client.event.RegisterGuiLayersEvent;
import com.toast.aurapoints.shim.neoforge.client.gui.VanillaGuiLayers;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * CLIENT ONLY. Impact frames (6.2): for the rare big moments the picture stands still for about an eighth of a second,
 * first in hard black and white with lines towards the hit, then turned round in the aura's colour (or the one picked in
 * {@link ImpactColorScreen}). Only the picture
 * stands: the game runs on, and the HUD stays on top. One pass of shaders/core/impact_frame over a copy of the last
 * finished picture, so it works over shader packs too.
 * Asked for by the server (FxPacket.IMPACT, ability/ImpactFeel.frame) for Ultimates, and by {@link ImpactFx} for heavy
 * hits and finishers. Never flickers: two pictures once, and heavy hits wait {@link #REST} between two.
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class ImpactFrame {

	private ImpactFrame() {
	}

	/** Milliseconds: the black and white one, both together, and the rest between two that are not {@code always}. */
	private static final int FIRST = 75, TOTAL = 140, REST = 6000;
	/** Even an Ultimate that peaks twice, or two players' at once, never flash quicker than this. */
	private static final int LEAST = 900;

	private static Vec3 focus;
	private static int rgb = 0xFFFFFF;
	private static float seed = 0;
	private static long askedFor = 0, drawnAt = 0, shown = 0, lastAt = 0;
	/** 0 nothing, 1 waiting for its moment, 2 on the screen */
	private static int phase = 0;
	private static float fx = 0.5f, fy = 0.5f;
	private static RenderTarget held;
	private static ShaderInstance shader;
	private static boolean broken = false;

	/** One impact frame at {@code at} in {@code delay} ms. {@code always} = an Ultimate or a finisher: no long rest needed. */
	public static void show(Vec3 at, int colour, int delay, boolean always) {
		long now = System.currentTimeMillis();
		if (broken || AuraClientConfig.IMPACT_FRAMES.get() == AuraClientConfig.ImpactFrames.OFF || AuraClientConfig.calm()
				|| AuraClientConfig.FLASH_INTENSITY.get() <= 0) return;
		if (phase != 0 || now - lastAt < (always ? LEAST : REST)) return;
		focus = at;
		rgb = colour;
		askedFor = now + delay;
		seed = (now % 1000) / 1000f;
		phase = 1;
		lastAt = now;
	}

	/** FxPacket.IMPACT: value = the colour, text = "x;y;z;delay ms". */
	static void onPacket(int colour, String text) {
		String[] f = text.split(";");
		if (f.length < 4) return;
		try {
			show(new Vec3(Double.parseDouble(f[0]), Double.parseDouble(f[1]), Double.parseDouble(f[2])), colour, Integer.parseInt(f[3]), true);
		} catch (NumberFormatException ignored) {
			// a broken packet shows nothing
		}
	}

	/** ImpactFx: one of your hits. 24+ damage, or it finished a player, a boss or a wave. */
	static void onHit(Entity victim, float damage, int flags) {
		boolean kill = (flags & 2) != 0, player = (flags & 1) != 0, lastOfWave = (flags & 16) != 0;
		boolean boss = victim instanceof net.minecraft.world.entity.LivingEntity l && l.getMaxHealth() >= 150;
		boolean finisher = kill && (player || boss || lastOfWave);
		if (!finisher && damage < 24) return;
		show(victim.position().add(0, victim.getBbHeight() * 0.55, 0), HudColors.of(com.toast.aurapoints.network.ClientAuraState.aura), 0, finisher);
	}

	@SubscribeEvent
	public static void onRegister(RegisterGuiLayersEvent event) {
		event.registerAbove(VanillaGuiLayers.CAMERA_OVERLAYS, ResourceLocation.fromNamespaceAndPath("aurapoints", "impact_frame"), ImpactFrame::render);
	}

	private static void render(GuiGraphics g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (phase == 0) {
			// loaded once on joining a world, not in the middle of the first big hit
			if (shader == null && !broken && AuraClientConfig.IMPACT_FRAMES.get() != AuraClientConfig.ImpactFrames.OFF) load(mc);
			return;
		}
		long now = System.currentTimeMillis();
		if (mc.level == null || phase == 1 && now - askedFor > 1000) {
			phase = 0;
			return;
		}
		if (phase == 1) {
			if (now < askedFor) return;
			g.flush();
			if (!load(mc)) return;
			keep(mc);
			aim(mc, delta);
			shown = 0;
			phase = 2;
		} else {
			// a stuttering game must not swallow it: one slow frame counts as a short one
			shown += Math.min(30, now - drawnAt);
		}
		drawnAt = now;
		if (shown >= TOTAL) {
			phase = 0;
			CameraFx.punch(0.9f, 0.05f);
			return;
		}
		g.flush();
		draw(mc, shown >= FIRST);
	}

	private static boolean load(Minecraft mc) {
		if (shader != null) return true;
		try {
			shader = new ShaderInstance(mc.getResourceManager(), "aurapoints:impact_frame", DefaultVertexFormat.POSITION_TEX);
			return true;
		} catch (Exception e) {
			AuraPoints.LOGGER.warn("No impact frames: the shader does not load", e);
			broken = true;
			phase = 0;
			return false;
		}
	}

	/** A copy of the picture as it is now: world, hand and camera overlays, no HUD. */
	private static void keep(Minecraft mc) {
		RenderTarget main = mc.getMainRenderTarget();
		if (held == null || held.width != main.width || held.height != main.height) {
			if (held != null) held.destroyBuffers();
			held = new TextureTarget(main.width, main.height, false, Minecraft.ON_OSX);
		}
		GlStateManager._glBindFramebuffer(36008, main.frameBufferId);
		GlStateManager._glBindFramebuffer(36009, held.frameBufferId);
		GlStateManager._glBlitFrameBuffer(0, 0, main.width, main.height, 0, 0, main.width, main.height, 16384, 9728);
		main.bindWrite(false);
	}

	/** Where the hit is on the screen (0..1 from the lower left); behind the camera = the middle. */
	private static void aim(Minecraft mc, DeltaTracker delta) {
		fx = fy = 0.5f;
		if (focus == null) return;
		Camera camera = mc.gameRenderer.getMainCamera();
		Vec3 rel = focus.subtract(camera.getPosition());
		Vector3f v = new Vector3f((float) rel.x, (float) rel.y, (float) rel.z).rotate(new Quaternionf(camera.rotation()).conjugate());
		if (v.z > -0.1f) return;
		double fov = ((GameRendererInvoker) mc.gameRenderer).aurapoints$getFov(camera, delta.getGameTimeDeltaPartialTick(true), true);
		double t = Math.tan(Math.toRadians(fov) / 2) * -v.z;
		fx = (float) Math.max(0.08, Math.min(0.92, 0.5 + 0.5 * v.x / (t * held.width / held.height)));
		fy = (float) Math.max(0.08, Math.min(0.92, 0.5 + 0.5 * v.y / t));
	}

	private static void draw(Minecraft mc, boolean turned) {
		boolean full = AuraClientConfig.IMPACT_FRAMES.get() == AuraClientConfig.ImpactFrames.FULL;
		shader.safeGetUniform("Focus").set(fx, fy);
		int tint = AuraClientConfig.impactTint(rgb);
		shader.safeGetUniform("Tint").set((tint >> 16 & 255) / 255f, (tint >> 8 & 255) / 255f, (tint & 255) / 255f);
		shader.safeGetUniform("Shape").set(turned ? 1f : 0f, (full ? 1f : 0.45f) * (float) (double) AuraClientConfig.FLASH_INTENSITY.get(),
				held.width / (float) held.height, seed);
		RenderSystem.setShader(() -> shader);
		RenderSystem.setShaderTexture(0, held.getColorTextureId());
		RenderSystem.disableBlend();
		RenderSystem.disableDepthTest();
		RenderSystem.depthMask(false);
		BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
		b.addVertex(-1, -1, 0).setUv(0, 0);
		b.addVertex(1, -1, 0).setUv(1, 0);
		b.addVertex(1, 1, 0).setUv(1, 1);
		b.addVertex(-1, 1, 0).setUv(0, 1);
		BufferUploader.drawWithShader(b.buildOrThrow());
		RenderSystem.depthMask(true);
		RenderSystem.enableDepthTest();
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
	}
}
