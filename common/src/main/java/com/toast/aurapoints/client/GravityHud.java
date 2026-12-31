package com.toast.aurapoints.client;

import com.toast.aurapoints.network.CleanHud;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.RegisterGuiLayersEvent;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

import java.util.Locale;

/**
 * CLIENT ONLY. The Gravity aura beside your crosshair: how much Inertia your next hit has (right), how many shots you hold (left), and from above
 * the time you have left to aim. No box, no bar.
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class GravityHud {

	private GravityHud() {
	}

	private static float inertia;
	private static int inertiaAt = -100, aimed = -1;
	private static final int PINK = 0xFFFFB4D3;

	static void clear() {
		inertia = 0;
		aimed = -1;
	}

	static void range(double blocks) {
		GravityReentry.range(blocks);
	}

	static void inertia(float damage) {
		inertia = damage;
		inertiaAt = GravityFx.clock;
	}

	@SubscribeEvent
	public static void onRegisterGuiLayers(RegisterGuiLayersEvent event) {
		event.registerAboveAll(ResourceLocation.fromNamespaceAndPath("aurapoints", "gravity"), GravityHud::draw);
	}

	private static void draw(GuiGraphics g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null || mc.options.hideGui) return;
		float partial = delta.getGameTimeDeltaPartialTick(false);
		// the server says it again while it lasts
		if (GravityFx.clock - inertiaAt > 60) inertia = 0;
		float[] aim = GravityReentry.aiming(partial);
		GravityFx.Rig rig = GravityFx.RIGS.get(mc.player.getId());
		int caught = rig == null ? 0 : rig.shots.size();
		if (aim == null) aimed = -1;
		if (aim == null && caught == 0 && inertia < 1) return;
		float cx = Mth.floor(g.guiWidth() / 2f), cy = Mth.floor(g.guiHeight() / 2f);
		if (aim != null) {
			if (aimed < 0) aimed = GravityFx.clock;
			float left = aim[0];
			int color = left < 40 ? 0xFFFF9C8C : PINK;
			boolean hint = GravityFx.clock - aimed < 70;
			g.drawManaged(() -> {
				CleanHud.track(g, cx, cy, 11.5f, left / aim[1], 0x661A1020, color);
				CleanHud.tiny(g, mc.font, String.format(Locale.ROOT, "%.1f", left / 20), cx, cy + 16.5f, 0.75f, color);
				if (hint) CleanHud.tiny(g, mc.font, Component.translatable("aurapoints.gravity.aim").getString(), cx, cy + 25, 0.75f, 0xFFFFEAF3);
			});
			return;
		}
		g.drawManaged(() -> {
			// 1.0 and more: it is worth a hit now
			if (inertia >= 1) CleanHud.tiny(g, mc.font, String.format(Locale.ROOT, "+%.1f", inertia), cx + 17, cy - 3, 0.75f, 0xFF000000 | HudColors.mix(0xFFEAF3, GravityFx.PINK, inertia / 6));
			if (caught > 0) CleanHud.tiny(g, mc.font, Component.translatable("aurapoints.gravity.caught", caught).getString(), cx, cy + 14, 0.75f, PINK);
		});
	}
}
