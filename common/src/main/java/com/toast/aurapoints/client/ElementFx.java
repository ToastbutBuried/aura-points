package com.toast.aurapoints.client;

import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.ClientTickEvent;
import com.toast.aurapoints.shim.neoforge.client.event.RegisterGuiLayersEvent;
import com.toast.aurapoints.shim.neoforge.client.gui.VanillaGuiLayers;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.List;

/**
 * CLIENT ONLY. The Elementalist on your screen (FxPacket.ELEMENT, 5.82.0):
 * <ul>
 * <li>The held roll: the Conjure slot shows the rolled ability's icon instead of its own (both HUDs), the Page slot the
 * next kept page's.</li>
 * <li>The kept pages: one small square per Keep slot along the bottom of the Keep slot, filled in the page's element
 * colour.</li>
 * <li>A roll: the pages turn (a soft flicker at the screen edges in the element colour); the slam: a short rune flash
 * from the edges in that colour (option effects.elementRunes; reduced motion: no flicker, a softer flash).</li>
 * </ul>
 * Solid rims only, never half-transparent world overlays (shader packs).
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class ElementFx {

	private ElementFx() {
	}

	/** How many Keep slots the squares show (the server's default MAGE_ELEM_KEEP_SLOTS; more kept pages widen it). */
	private static final int KEEP_SLOTS = 3;
	private static final int GOLD = 0xFFC857;
	private static final long ROLL_MILLIS = 1400, SLAM_MILLIS = 650;

	private static Ability held;
	private static final List<Ability> KEPT = new ArrayList<>();
	private static final List<Integer> KEPT_RGB = new ArrayList<>();
	private static long rollAt = 0, slamAt = 0;
	private static int rollRgb = GOLD, slamRgb = GOLD;

	/** From ScreenFx: value = the Elementalist's entity id, text = see FxPacket.ELEMENT. */
	public static void onPacket(int id, String text) {
		Minecraft mc = Minecraft.getInstance();
		String[] parts = text.split(",", -1);
		// every Elementalist's tome swoops and slams (roll/slam reach everyone tracking them); the rest is yours only
		if (parts[0].equals("roll") || parts[0].equals("slam")) ElementTome.onPacket(id, parts[0], parts.length > 1 ? parse(parts[1], GOLD) : GOLD);
		if (mc.player == null || mc.player.getId() != id) return;
		long now = System.currentTimeMillis();
		switch (parts[0]) {
			case "roll" -> {
				rollAt = now;
				rollRgb = parts.length > 1 ? parse(parts[1], GOLD) : GOLD;
			}
			case "slam" -> {
				slamAt = now;
				rollAt = 0;
				slamRgb = parts.length > 1 ? parse(parts[1], GOLD) : GOLD;
			}
			case "held" -> held = parts.length > 1 ? ability(parts[1]) : null;
			case "keep" -> {
				KEPT.clear();
				KEPT_RGB.clear();
				if (parts.length > 1 && !parts[1].isEmpty()) {
					for (String n : parts[1].split("\\|")) {
						Ability a = ability(n);
						if (a == null) continue;
						KEPT.add(a);
						KEPT_RGB.add(rgbOf(a));
					}
				}
			}
			default -> {
			}
		}
	}

	private static Ability ability(String name) {
		if (name == null || name.isEmpty() || name.equals("none")) return null;
		try {
			return Ability.valueOf(name.trim());
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	private static int parse(String s, int fallback) {
		try {
			return Integer.parseInt(s.trim()) & 0xFFFFFF;
		} catch (NumberFormatException e) {
			return fallback;
		}
	}

	/** The colour of the element an ability belongs to (the same rule as the server's Elementalist.color). */
	private static int rgbOf(Ability a) {
		for (com.toast.aurapoints.ability.AuraType t : com.toast.aurapoints.ability.AuraType.values()) {
			if (t == com.toast.aurapoints.ability.AuraType.MAGE) continue;
			if (t.keySlots().contains(a)) return t.rgb;
		}
		return GOLD;
	}

	/** The rolled ability you hold, or null. */
	public static Ability held() {
		return held;
	}

	/**
	 * What an Elementalist slot shows instead of its own icon (ClientAuraHud.icon): Conjure the held roll, Page the next
	 * kept page. Null = its own icon.
	 */
	public static Ability shown(Ability slot) {
		if (slot == Ability.CONJURE) return held;
		if (slot == Ability.PAGE_TURN) return KEPT.isEmpty() ? null : KEPT.get(0);
		return null;
	}

	/**
	 * Over a slot's icon (both HUDs): the Keep slot's squares, one per Keep slot, filled in the kept page's colour; the
	 * Conjure slot a thin edge in the held roll's colour. {@code x0, y0, size} = the slot's square in the current pose.
	 */
	public static void decorate(GuiGraphics g, Ability slot, int x0, int y0, int size) {
		if (slot != Ability.KEEP && (slot != Ability.CONJURE || held == null)) return;
		g.pose().pushPose();
		g.pose().translate(0, 0, 250); // above the item icon
		decorateTop(g, slot, x0, y0, size);
		g.pose().popPose();
	}

	private static void decorateTop(GuiGraphics g, Ability slot, int x0, int y0, int size) {
		if (slot == Ability.KEEP) {
			int n = Math.max(KEEP_SLOTS, KEPT.size());
			int sq = 3, gap = 1, w = n * sq + (n - 1) * gap;
			int sx = x0 + (size - w) / 2, sy = y0 + size - sq - 2;
			for (int i = 0; i < n; i++) {
				int x = sx + i * (sq + gap);
				g.fill(x - 1, sy - 1, x + sq + 1, sy + sq + 1, 0xC0000000);
				g.fill(x, sy, x + sq, sy + sq, i < KEPT.size() ? 0xFF000000 | KEPT_RGB.get(i) : 0xFF2A2A36);
			}
		} else if (slot == Ability.CONJURE && held != null) {
			int rgb = rgbOf(held);
			g.fill(x0 + 1, y0 + size - 2, x0 + size - 1, y0 + size - 1, 0xFF000000 | rgb);
		}
	}

	@SubscribeEvent
	public static void onClientTick(ClientTickEvent.Pre event) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null) {
			held = null;
			KEPT.clear();
			KEPT_RGB.clear();
			rollAt = slamAt = 0;
		}
	}

	@SubscribeEvent
	public static void onRegisterGuiLayers(RegisterGuiLayersEvent event) {
		event.registerAbove(VanillaGuiLayers.CAMERA_OVERLAYS, ResourceLocation.fromNamespaceAndPath("aurapoints", "elementalist"), ElementFx::render);
	}

	private static void render(GuiGraphics g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.options.hideGui || !AuraClientConfig.ELEMENT_RUNES.get()) return;
		int w = g.guiWidth(), h = g.guiHeight();
		long now = System.currentTimeMillis();
		boolean calm = AuraClientConfig.calm();
		// the roll: the pages turning, a thin flicker at the edges until the slam
		long sinceRoll = now - rollAt;
		if (rollAt > 0 && sinceRoll < ROLL_MILLIS && !calm) {
			float in = Mth.clamp(sinceRoll / 200f, 0f, 1f);
			float flick = 0.5f + 0.5f * Mth.sin(sinceRoll / 45f);
			StatusOverlays.edges(g, w, h, rollRgb, 0.18f * in * flick, Math.round(h * 0.02f) + 1);
		}
		// the slam: runes burst in from the edges in the element's colour and fade
		long sinceSlam = now - slamAt;
		if (slamAt > 0 && sinceSlam < SLAM_MILLIS) {
			float f = 1f - sinceSlam / (float) SLAM_MILLIS;
			float strength = calm ? 0.3f : 0.55f;
			StatusOverlays.edges(g, w, h, slamRgb, strength * f, Math.round(h * (calm ? 0.06f : 0.04f + 0.14f * f)) + 2);
			StatusOverlays.edges(g, w, h, 0xFFFFFF, 0.25f * f * f, Math.round(h * 0.012f) + 1);
		}
	}
}
