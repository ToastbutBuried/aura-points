package com.toast.aurapoints.client;

import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.RegisterGuiLayersEvent;
import com.toast.aurapoints.shim.neoforge.client.gui.VanillaGuiLayers;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * CLIENT ONLY. A Mage's spell is on YOU (FxPacket.SPELLED, 5.89.0, ability/SpellMark): the screen edges flash in its
 * colour when it lands and stay faintly tinted while it lasts, with its name and a shrinking bar under the crosshair.
 * Option effects.spellMarks; strength follows the status overlays' slider. Reduced motion: no pulse, a steady tint.
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class SpellMarks {

	private SpellMarks() {
	}

	/** {@code open} = the spell keeps renewing itself (a channel, a field): no telling when it ends, so no bar. */
	private record Mark(int rgb, String label, long from, long until, boolean open) {
	}

	private static final Map<String, Mark> MARKS = new LinkedHashMap<>();
	private static long hitAt = 0;
	private static int hitRgb = 0xFFFFFF;
	private static final int MAX_LINES = 3;

	/** value = ticks it lasts (0 = over), text = "rgb hex,id,label"; id HIT = a hit only. */
	public static void onPacket(int ticks, String text) {
		String[] p = text.split(",", 3);
		if (p.length < 3) return;
		int rgb;
		try {
			rgb = Integer.parseInt(p[0], 16);
		} catch (NumberFormatException e) {
			return;
		}
		long now = System.currentTimeMillis();
		if (p[1].equals("HIT")) {
			hitAt = now;
			hitRgb = rgb;
			return;
		}
		if (ticks <= 0) {
			MARKS.remove(p[1]);
			return;
		}
		Mark was = MARKS.get(p[1]);
		boolean running = was != null && now < was.until;
		if (!running) {
			hitAt = now;
			hitRgb = rgb;
		}
		MARKS.put(p[1], new Mark(rgb, p[2], running ? was.from : now, now + ticks * 50L,
				running && ticks <= 12));
	}

	@SubscribeEvent
	public static void onRegisterGuiLayers(RegisterGuiLayersEvent event) {
		event.registerAbove(VanillaGuiLayers.CAMERA_OVERLAYS, ResourceLocation.fromNamespaceAndPath("aurapoints", "spell_marks"), SpellMarks::render);
	}

	private static void render(GuiGraphics g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			MARKS.clear();
			return;
		}
		long now = System.currentTimeMillis();
		MARKS.values().removeIf(m -> now >= m.until);
		if (!mc.player.isAlive()) MARKS.clear();
		if (!AuraClientConfig.SPELL_MARKS.get() || mc.options.hideGui) return;
		float strength = (float) (double) AuraClientConfig.OVERLAY_STRENGTH.get();
		boolean calm = AuraClientConfig.calm();
		int w = g.guiWidth(), h = g.guiHeight();

		long since = now - hitAt;
		if (since < 400) {
			float out = 1f - since / 400f;
			StatusOverlays.edges(g, w, h, hitRgb, (calm ? 0.25f : 0.45f) * out * strength, Math.round(h * 0.1f));
		}
		int line = 0;
		for (Mark m : MARKS.values()) {
			if (line >= MAX_LINES) break;
			float in = Mth.clamp((now - m.from) / 150f, 0f, 1f), out = Mth.clamp((m.until - now) / 250f, 0f, 1f);
			float a = in * out;
			if (line == 0) {
				float pulse = calm ? 0.8f : 0.75f + 0.25f * Mth.sin(now / 260f);
				StatusOverlays.edges(g, w, h, m.rgb, 0.24f * a * pulse * strength, Math.round(h * 0.08f));
			}
			if (a > 0.05f) {
				int tw = mc.font.width(m.label), y = h / 2 + 18 + line * 14;
				g.drawString(mc.font, m.label, (w - tw) / 2, y, HudColors.argb(a, HudColors.mix(m.rgb, 0xFFFFFF, 0.45f)), true);
				line++;
				if (m.open) continue;
				float left = Mth.clamp((m.until - now) / (float) Math.max(1, m.until - m.from), 0f, 1f);
				int bw = 40, bx = (w - bw) / 2;
				g.fill(bx, y + 10, bx + bw, y + 11, HudColors.argb(0.5f * a, 0x000000));
				g.fill(bx, y + 10, bx + Math.round(bw * left), y + 11, HudColors.argb(a, m.rgb));
			}
		}
	}
}
