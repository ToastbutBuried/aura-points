package com.toast.aurapoints.client;

import com.mojang.math.Axis;
import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.network.CleanHud;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.RegisterGuiLayersEvent;
import com.toast.aurapoints.shim.neoforge.client.gui.VanillaGuiLayers;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.Locale;

/**
 * CLIENT ONLY. Your own screen as a soul: colder and paler, and round the crosshair a thin circle that runs out, with a small arrow that
 * points to where your body (or the lantern) is. No box, no bar.
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class SpiritHud {

	private SpiritHud() {
	}

	private static float cold;
	private static long last;
	private static int hurt = -100, struck = -100, struckTicks = 8, alive = -100;

	static void hurt() {
		hurt = SpiritFx.clock;
	}

	static void struck(int ticks) {
		struck = SpiritFx.clock;
		struckTicks = Math.max(8, ticks);
	}

	static void alive() {
		alive = SpiritFx.clock;
	}

	static void clear() {
		cold = 0;
		hurt = struck = alive = SpiritFx.clock - 1000;
	}

	@SubscribeEvent
	public static void onRegisterGuiLayers(RegisterGuiLayersEvent event) {
		event.registerAbove(VanillaGuiLayers.CAMERA_OVERLAYS, ResourceLocation.fromNamespaceAndPath("aurapoints", "spirit_cold"), SpiritHud::cold);
		event.registerAboveAll(ResourceLocation.fromNamespaceAndPath("aurapoints", "spirit_time"), SpiritHud::time);
	}

	/** The tint and the edges, under the whole HUD. */
	private static void cold(GuiGraphics g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null) return;
		int id = mc.player.getId(), w = g.guiWidth(), h = g.guiHeight();
		float now = SpiritFx.clock + delta.getGameTimeDeltaPartialTick(false);
		boolean out = SpiritFx.OUT.containsKey(id) || SpiritFx.STEERED.containsKey(id) || SpiritFx.SOULS.containsKey(id);
		long ms = System.currentTimeMillis();
		cold = Mth.clamp(cold + (out ? 1 : -1.6f) * Math.min(0.1f, (ms - last) / 1000f) * 3.2f, 0, 1);
		last = ms;
		if (!AuraClientConfig.STATUS_OVERLAYS.get()) return;
		float strength = (float) (double) AuraClientConfig.OVERLAY_STRENGTH.get(), c = SpiritDraw.ease(cold) * strength;
		if (c > 0.01f) {
			// grey over it takes the colour out, the dark cold edges close in a little
			g.fill(StatusOverlays.FX, 0, 0, w, h, HudColors.argb(0.13f * c, 0x7F9C9A));
			g.fill(StatusOverlays.FX, 0, 0, w, h, HudColors.argb(0.12f * c, 0x0E2A33));
			float breath = AuraClientConfig.calm() ? 0.5f : 0.5f + 0.5f * Mth.sin(now * Mth.TWO_PI / 60);
			StatusOverlays.edges(g, w, h, 0x08222B, 0.42f * c, Math.round(h * (0.14f + 0.03f * breath)));
			StatusOverlays.edges(g, w, h, SpiritGhosts.PALE, 0.13f * c, Math.round(h * 0.05f));
		}
		float t = (now - hurt) / 12;
		if (t >= 0 && t < 1) StatusOverlays.edges(g, w, h, 0xC8483C, 0.55f * (1 - t) * strength, Math.round(h * 0.16f));
		t = (now - struck) / struckTicks;
		if (t >= 0 && t < 1) {
			float dark = Math.min(1, (now - struck) / 2) * (1 - SpiritDraw.ease((t - 0.5f) * 2)) * strength;
			g.fill(StatusOverlays.FX, 0, 0, w, h, HudColors.argb(0.22f * dark, 0x9FC4BC));
			StatusOverlays.edges(g, w, h, 0x08222B, 0.75f * dark, Math.round(h * 0.26f));
		}
		t = (now - alive) / 22;
		if (t >= 0 && t < 1) g.fill(StatusOverlays.FX, 0, 0, w, h, HudColors.argb(0.34f * (1 - t) * (1 - t) * strength, 0xF2FFF2));
		float haunted = SpiritHaunt.strength(now) * strength;
		if (haunted > 0.01f) StatusOverlays.edges(g, w, h, 0x061A20, haunted * (0.4f + (AuraClientConfig.calm() ? 0 : 0.12f * Mth.sin(now * 0.21f))), Math.round(h * 0.17f));
	}

	private static final float RING = 11.5f;

	private static void time(GuiGraphics g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.options.hideGui) return;
		int id = mc.player.getId();
		float now = SpiritFx.clock + delta.getGameTimeDeltaPartialTick(false);
		SpiritFx.Out o = SpiritFx.OUT.get(id);
		SpiritFx.Steer steer = SpiritFx.STEERED.get(id);
		SpiritFx.Soul soul = SpiritFx.SOULS.get(id);
		if (o == null && steer == null && soul == null) return;
		float ends = soul != null ? soul.ends : steer != null ? steer.ends : o.ends, total = soul != null ? soul.total : steer != null ? steer.ends - steer.born : o.total;
		Vec3 to = o != null ? o.at : null;
		String hint = null;
		if (soul != null) {
			SpiritLanterns.Lantern l = soul.why == 1 ? SpiritLanterns.nearest(mc.player.position()) : null;
			to = l == null ? null : l.at;
			// after the server's title, and then out of the way of what you look at
			if (now - soul.born > 45 && now - soul.born < 110) hint = Component.translatable(soul.why == 1 ? "aurapoints.spirit.reach_lantern" : "aurapoints.spirit.unfinished").getString();
		}
		float left = Math.max(0, ends - now), part = left / Math.max(1, total), cx = Mth.floor(g.guiWidth() / 2f), cy = Mth.floor(g.guiHeight() / 2f);
		boolean blink = left < 60 && !AuraClientConfig.calm() && (int) (left / 5) % 2 == 0;
		int color = blink ? 0xFFFFFFFF : left < 60 ? 0xFFFF9C8C : 0xFF000000 | SpiritGhosts.PALE;
		boolean titled = soul != null && now - soul.born <= 45; // the server's title sits under the circle: the seconds go above it
		Vec3 target = to;
		String text = hint, seconds = left < 60 ? String.format(Locale.ROOT, "%.1f", left / 20) : String.valueOf(Mth.ceil(left / 20));
		g.drawManaged(() -> {
			CleanHud.track(g, cx, cy, RING, part, 0x66081E26, color);
			if (target != null) {
				var camera = mc.gameRenderer.getMainCamera();
				Vec3 way = target.subtract(camera.getPosition());
				if (way.horizontalDistanceSqr() > 1) arrow(g, cx, cy, Mth.wrapDegrees((float) (Mth.atan2(-way.x, way.z) * Mth.RAD_TO_DEG) - camera.getYRot()), 0xFF000000 | SpiritGhosts.WHITE);
			}
			CleanHud.tiny(g, mc.font, seconds, cx, titled ? cy - RING - 11 : cy + RING + 5, 0.75f, color);
			if (text != null) CleanHud.tiny(g, mc.font, text, cx, cy + RING + 13, 0.75f, 0xFFE6FFF8);
		});
	}

	/** Outside the circle, on the side you have to turn to; straight up = ahead. */
	private static void arrow(GuiGraphics g, float cx, float cy, float turn, int color) {
		g.pose().pushPose();
		g.pose().translate(cx, cy, 0);
		g.pose().mulPose(Axis.ZP.rotationDegrees(turn));
		g.pose().translate(0, -RING - 3, 0);
		g.pose().scale(0.5f, 0.5f, 1);
		for (int i = 0; i < 4; i++) g.fill(-i - 2, -5 + i * 2, i + 2, -2 + i * 2, 0x99081E26);
		for (int i = 0; i < 4; i++) g.fill(-i - 1, -4 + i * 2, i + 1, -2 + i * 2, color);
		g.pose().popPose();
	}
}
