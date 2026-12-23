package com.toast.aurapoints.client;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.ClientTickEvent;
import com.toast.aurapoints.shim.neoforge.client.event.RegisterGuiLayersEvent;
import com.toast.aurapoints.shim.neoforge.client.event.ViewportEvent;
import com.toast.aurapoints.shim.neoforge.client.gui.VanillaGuiLayers;

/**
 * CLIENT ONLY. Inside a Sandstorm (FxPacket.SANDSTORM, sent again as long as you stand in it): the fog turns to sand and
 * closes in, sand streams past, and the edges of the screen are gone. Thin for whoever made it and their friends.
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class SandstormSky {

	private SandstormSky() {
	}

	private static final long FADE = 700;
	private static long from = 0, until = 0;
	private static float most = 1;

	public static void start(int ticks, String whose) {
		long now = System.currentTimeMillis();
		if (now > until + FADE) from = now;
		until = now + ticks * 50L;
		most = "own".equals(whose) ? 0.35f : 1f;
	}

	/** 0..1, how thick it is now. */
	private static float strength() {
		long now = System.currentTimeMillis();
		if (until == 0 || now >= until + FADE) return 0f;
		float in = Mth.clamp((now - from) / (float) FADE, 0f, 1f), out = Mth.clamp((until + FADE - now) / (float) FADE, 0f, 1f);
		return Math.min(in, out) * most;
	}

	@SubscribeEvent
	public static void onFogColor(ViewportEvent.ComputeFogColor event) {
		// sand all the way, thin storm or thick: half sand, half sky is grey
		float s = Math.min(1, strength() / most);
		if (s <= 0) return;
		event.setRed(Mth.lerp(s * 0.9f, event.getRed(), 0.78f));
		event.setGreen(Mth.lerp(s * 0.9f, event.getGreen(), 0.62f));
		event.setBlue(Mth.lerp(s * 0.9f, event.getBlue(), 0.36f));
	}

	@SubscribeEvent
	public static void onFog(ViewportEvent.RenderFog event) {
		float s = strength();
		if (s <= 0) return;
		// caught: about 5 blocks of sight; your own: about 30
		float far = most < 1 ? 32 : 5.5f, k = Math.min(1, s / most);
		event.setNearPlaneDistance(Mth.lerp(k, event.getNearPlaneDistance(), far * 0.1f));
		event.setFarPlaneDistance(Math.min(event.getFarPlaneDistance(), Mth.lerp(k, event.getFarPlaneDistance(), far)));
		event.setCanceled(true);
	}

	/** Sand driving past the camera, round and round. */
	@SubscribeEvent
	public static void onClientTick(ClientTickEvent.Post event) {
		float s = strength();
		Minecraft mc = Minecraft.getInstance();
		if (s <= 0 || mc.level == null || mc.player == null || mc.isPaused()) return;
		var r = mc.level.random;
		var grain = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SAND.defaultBlockState());
		for (int i = 0, n = Math.round(18 * s); i < n; i++) {
			double a = r.nextDouble() * Math.PI * 2, far = 1 + r.nextDouble() * 7;
			mc.level.addParticle(grain, mc.player.getX() + Math.cos(a) * far, mc.player.getY() + r.nextDouble() * 3.5, mc.player.getZ() + Math.sin(a) * far,
					-Math.sin(a) * 6, 0.3, Math.cos(a) * 6);
		}
	}

	@SubscribeEvent
	public static void onRegisterGuiLayers(RegisterGuiLayersEvent event) {
		event.registerAbove(VanillaGuiLayers.CAMERA_OVERLAYS, ResourceLocation.fromNamespaceAndPath("aurapoints", "sandstorm"), SandstormSky::render);
	}

	private static void render(GuiGraphics g, DeltaTracker delta) {
		float s = strength();
		if (s <= 0 || Minecraft.getInstance().options.hideGui) return;
		int w = g.guiWidth(), h = g.guiHeight();
		g.fill(StatusOverlays.FX, 0, 0, w, h, HudColors.argb(0.2f * s, 0xC79A52));
		StatusOverlays.edges(g, w, h, 0x9A6E34, 0.6f * s, Math.round(h * 0.22f));
	}
}
