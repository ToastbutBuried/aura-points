package com.toast.aurapoints.client;

import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.ClientTickEvent;
import com.toast.aurapoints.shim.neoforge.client.event.InputEvent;
import com.toast.aurapoints.shim.neoforge.client.event.MovementInputUpdateEvent;
import com.toast.aurapoints.shim.neoforge.client.event.RegisterGuiLayersEvent;
import com.toast.aurapoints.shim.neoforge.client.event.ViewportEvent;
import com.toast.aurapoints.shim.neoforge.client.gui.VanillaGuiLayers;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * CLIENT ONLY. The Warden on your screen (FxPacket.WARDEN, 5.79.0):
 * <ul>
 * <li>Dazed by a Rune Boulder: the world blurs (the menu-background blur chain) and the view sways like after a blow to
 * the head, with a dark rim; it eases off over the daze. For the stagger part your bow and item use stop. Reduced
 * motion: a softer blur and no sway. Option effects.wardenDaze (off: only the rim).</li>
 * <li>Your own Slateskin: a stone-grey rim, and no sprint (the server slows you; sprint would fight it). Option
 * effects.slateskinScreen (the no-sprint stays).</li>
 * </ul>
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class WardenFx {

	private WardenFx() {
	}

	private static final int SLATE = 0x5E6670, DARK = 0x0E1014, RUNE = 0x5FD4C8;
	private static final float MAX_BLUR = 7f, CALM_BLUR = 3f;

	/** Daze: when it began and ends (ms). No item use until {@code staggerUntil}. */
	private static long dazeFrom = 0, dazeUntil = 0, staggerUntil = 0;
	private static boolean slate = false;
	private static long slateFrom = 0, slateUntil = 0;

	/** From ScreenFx: value = the Warden's entity id, text = "daze,TICKS,STAGGER" or "slate,on|off". */
	public static void onPacket(int id, String text) {
		String[] parts = text.split(",");
		long now = System.currentTimeMillis();
		switch (parts[0]) {
			case "daze" -> {
				int ticks = parts.length > 1 ? parse(parts[1]) : 0;
				int stagger = parts.length > 2 ? parse(parts[2]) : 0;
				if (now >= dazeUntil) dazeFrom = now;
				dazeUntil = Math.max(dazeUntil, now + ticks * 50L);
				staggerUntil = Math.max(staggerUntil, now + stagger * 50L);
			}
			case "slate" -> {
				boolean on = parts.length > 1 && parts[1].equals("on");
				if (on && !slate) slateFrom = now;
				if (!on && slate) slateUntil = now;
				slate = on;
			}
			default -> {
			}
		}
	}

	private static int parse(String s) {
		try {
			return Integer.parseInt(s.trim());
		} catch (NumberFormatException e) {
			return 0;
		}
	}

	/** 0..1: how strong the daze is now (a quick start, then it eases off to the end). */
	private static float daze() {
		long now = System.currentTimeMillis();
		if (now >= dazeUntil) return 0f;
		float in = Mth.clamp((now - dazeFrom) / 150f, 0f, 1f);
		float out = Mth.clamp((dazeUntil - now) / (float) Math.max(1, dazeUntil - dazeFrom), 0f, 1f);
		return in * (float) Math.sqrt(out);
	}

	private static boolean staggered() {
		return System.currentTimeMillis() < staggerUntil;
	}

	public static boolean slateskin() {
		return slate;
	}

	private static float slateStrength() {
		long now = System.currentTimeMillis();
		if (slate) return Mth.clamp((now - slateFrom) / 200f, 0f, 1f);
		return Mth.clamp(1f - (now - slateUntil) / 300f, 0f, 1f);
	}

	// ---------------------------------------------------------------
	// Controls: no sprint in Slateskin, no bow or item use while staggered
	// ---------------------------------------------------------------

	@SubscribeEvent
	public static void onMovementInput(MovementInputUpdateEvent event) {
		// sprinting needs a near-full forward push: just under it, the walk is the same and sprint never starts
		if (slate) event.getInput().forwardImpulse = Math.min(event.getInput().forwardImpulse, 0.79f);
	}

	@SubscribeEvent
	public static void onInteract(InputEvent.InteractionKeyMappingTriggered event) {
		if (!staggered()) return;
		event.setCanceled(true);
		event.setSwingHand(false);
	}

	@SubscribeEvent
	public static void onClientTick(ClientTickEvent.Pre event) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null) {
			slate = false;
			dazeUntil = staggerUntil = 0;
			return;
		}
		if (slate) mc.player.setSprinting(false);
		if (staggered() && mc.player.isUsingItem()) mc.player.stopUsingItem();
	}

	// ---------------------------------------------------------------
	// The swaying view
	// ---------------------------------------------------------------

	@SubscribeEvent
	public static void onAngles(ViewportEvent.ComputeCameraAngles event) {
		float d = daze();
		if (d <= 0 || !AuraClientConfig.WARDEN_DAZE.get() || AuraClientConfig.calm()) return;
		float t = System.currentTimeMillis() / 1000f;
		// slow and heavy, out of step: the head lolls rather than shakes
		event.setYaw(event.getYaw() + d * 2.4f * (Mth.sin(t * 2.1f) * 0.7f + Mth.sin(t * 3.7f + 1.1f) * 0.3f));
		event.setPitch(event.getPitch() + d * 1.6f * (Mth.sin(t * 1.7f + 0.6f) * 0.7f + Mth.sin(t * 4.3f) * 0.3f));
		event.setRoll(event.getRoll() + d * 3.2f * Mth.sin(t * 1.3f + 2.0f));
	}

	// ---------------------------------------------------------------
	// Blur and rims
	// ---------------------------------------------------------------

	@SubscribeEvent
	public static void onRegisterGuiLayers(RegisterGuiLayersEvent event) {
		event.registerAbove(VanillaGuiLayers.CAMERA_OVERLAYS, ResourceLocation.fromNamespaceAndPath("aurapoints", "warden"), WardenFx::render);
	}

	private static void render(GuiGraphics g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.options.hideGui) return;
		int w = g.guiWidth(), h = g.guiHeight();
		float d = daze();
		if (d > 0) {
			if (AuraClientConfig.WARDEN_DAZE.get()) blur(g, mc, d * (AuraClientConfig.calm() ? CALM_BLUR : MAX_BLUR), delta);
			StatusOverlays.edges(g, w, h, DARK, 0.55f * d, Math.round(h * 0.2f));
		}
		float s = slateStrength();
		if (s > 0 && AuraClientConfig.SLATESKIN_SCREEN.get()) {
			StatusOverlays.edges(g, w, h, SLATE, 0.5f * s, Math.round(h * 0.12f));
			StatusOverlays.edges(g, w, h, RUNE, 0.18f * s, Math.round(h * 0.03f));
		}
	}

	/** The world behind the HUD, blurred by {@code radius} (the menu-background blur chain; nothing if a pack removed it). */
	private static void blur(GuiGraphics g, Minecraft mc, float radius, DeltaTracker delta) {
		if (radius < 0.5f) return;
		PostChain chain = ((com.toast.aurapoints.mixin.GameRendererInvoker) mc.gameRenderer).aurapoints$blurEffect();
		if (chain == null) return;
		g.flush();
		chain.setUniform("Radius", radius);
		chain.process(delta.getGameTimeDeltaPartialTick(false));
		mc.getMainRenderTarget().bindWrite(false);
	}
}
