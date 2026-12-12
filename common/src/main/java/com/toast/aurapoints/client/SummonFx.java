package com.toast.aurapoints.client;

import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.ClientTickEvent;
import com.toast.aurapoints.shim.neoforge.client.event.RegisterGuiLayersEvent;
import com.toast.aurapoints.shim.neoforge.client.gui.VanillaGuiLayers;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * CLIENT ONLY. The Summoner on your screen (FxPacket.SUMMON, 5.84.0):
 * <ul>
 * <li>The army badge, top right below the effect icons (draggable in /aurahud, option armyBadge): your orders as an
 * icon (Defend a shield, Attack a sword, Follow a lead), how many minions are out, the order's name below.</li>
 * <li>The minion picker above the hotbar, only for a moment after sneak + Summon: zombie, skeleton, spider, the one
 * Raise makes now ringed and named.</li>
 * </ul>
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class SummonFx {

	private SummonFx() {
	}

	public static final int SOUL = 0x4FE0D2;
	private static final long PICKER_MILLIS = 1600, PICKER_FADE = 300;
	private static final String[] MODES = {"DEFEND", "ATTACK", "FOLLOW"};
	private static final String[] MODE_NAMES = {"Defend", "Attack", "Follow"};
	private static final String[] KINDS = {"ZOMBIE", "SKELETON", "SPIDER"};
	private static final String[] KIND_NAMES = {"Zombie", "Skeleton", "Spider"};

	private static boolean on;
	private static int mode, kind, small, big, raised, giant;
	private static long pickedAt;

	/** From ScreenFx: value = your entity id, text = see FxPacket.SUMMON. */
	public static void onPacket(int id, String text) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.player.getId() != id) return;
		String[] p = text.split(",", -1);
		switch (p[0]) {
			case "state" -> {
				if (p.length < 7) return;
				on = true;
				mode = index(MODES, p[1]);
				kind = index(KINDS, p[2]);
				small = num(p[3]);
				big = num(p[4]);
				raised = num(p[5]);
				giant = num(p[6]);
			}
			case "scroll" -> {
				if (p.length > 1) kind = index(KINDS, p[1]);
				pickedAt = System.currentTimeMillis();
			}
			case "off" -> {
				on = false;
				pickedAt = 0;
			}
			default -> {
			}
		}
	}

	/** Shown in /aurahud only to a Summoner. */
	public static boolean active() {
		return on;
	}

	/** The live badge at {@code x, y} (the HUD editor's copy). */
	public static void badgeNow(GuiGraphics g, Font font, int x, int y) {
		badge(g, font, x, y, mode, small + big + raised + giant);
	}

	private static int index(String[] all, String name) {
		for (int i = 0; i < all.length; i++) if (all[i].equals(name)) return i;
		return 0;
	}

	private static int num(String s) {
		try {
			return Math.max(0, Integer.parseInt(s.trim()));
		} catch (NumberFormatException e) {
			return 0;
		}
	}

	@SubscribeEvent
	public static void onClientTick(ClientTickEvent.Pre event) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null) {
			on = false;
			pickedAt = 0;
		}
	}

	@SubscribeEvent
	public static void onRegisterGuiLayers(RegisterGuiLayersEvent event) {
		event.registerAbove(VanillaGuiLayers.CAMERA_OVERLAYS, ResourceLocation.fromNamespaceAndPath("aurapoints", "summoner"), SummonFx::render);
	}

	private static void render(GuiGraphics g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (!on || mc.options.hideGui || mc.player == null) return;
		int w = g.guiWidth(), h = g.guiHeight();
		// the editor draws the badge itself (with its outline), so it doesn't show twice
		if (AuraClientConfig.ARMY_BADGE.get() && !(mc.screen instanceof HudEditorScreen)) {
			int[] at = HudLayout.army(w, h);
			badge(g, mc.font, at[0], at[1], mode, small + big + raised + giant);
		}
		long since = System.currentTimeMillis() - pickedAt;
		if (pickedAt > 0 && since < PICKER_MILLIS) picker(g, mc.font, w, h, since);
	}

	/** The badge: a slot with the order's icon and the number out, its name below (also the editor's sample). */
	public static void badge(GuiGraphics g, Font font, int x, int y, int mode, int out) {
		int s = HudLayout.ARMY_W;
		g.fillGradient(x, y, x + s, y + s, HudColors.panelTop(), HudColors.panelBottom());
		g.fill(x + 1, y + 1, x + s - 1, y + s - 1, 0xFF101016);
		g.renderOutline(x, y, s, s, 0xFF000000 | SOUL);
		g.renderItem(modeIcon(mode), x + 3, y + 3);
		if (out > 0) {
			String n = Integer.toString(out);
			g.pose().pushPose();
			g.pose().translate(0, 0, 200); // above the item
			g.drawString(font, n, x + s - 2 - font.width(n), y + s - 9, 0xFFFFFFFF, true);
			g.pose().popPose();
		}
		String name = MODE_NAMES[Math.max(0, Math.min(MODE_NAMES.length - 1, mode))];
		g.pose().pushPose();
		g.pose().translate(x + s / 2f, y + s + 2, 0);
		g.pose().scale(0.75f, 0.75f, 1);
		g.drawString(font, name, -font.width(name) / 2, 0, 0xFF000000 | SOUL, true);
		g.pose().popPose();
	}

	private static ItemStack modeIcon(int mode) {
		return new ItemStack(switch (mode) {
			case 1 -> Items.IRON_SWORD;
			case 2 -> Items.LEAD;
			default -> Items.SHIELD;
		});
	}

	private static ItemStack kindIcon(int kind) {
		return new ItemStack(switch (kind) {
			case 1 -> Items.SKELETON_SKULL;
			case 2 -> Items.SPIDER_EYE;
			default -> Items.ZOMBIE_HEAD;
		});
	}

	/**
	 * The picker: three slots centred above the hotbar, clear of the action bar (h - 68) and the armour row (h - 49): its
	 * slots span h - 104 to h - 84, the name above them.
	 */
	private static void picker(GuiGraphics g, Font font, int w, int h, long since) {
		float a = since > PICKER_MILLIS - PICKER_FADE ? (PICKER_MILLIS - since) / (float) PICKER_FADE : 1f;
		int alpha = Math.max(8, Math.round(255 * a)) << 24;
		int n = KINDS.length, size = 20, gap = 4, total = n * size + (n - 1) * gap;
		int x0 = w / 2 - total / 2, y = h - 104;
		for (int i = 0; i < n; i++) {
			int x = x0 + i * (size + gap);
			boolean picked = i == kind;
			g.fill(x, y, x + size, y + size, (alpha & 0xFF000000) | 0x101016);
			g.renderOutline(x, y, size, size, (alpha & 0xFF000000) | (picked ? SOUL : 0x4A4A58));
			if (picked) g.renderOutline(x - 1, y - 1, size + 2, size + 2, (alpha & 0xFF000000) | SOUL);
			g.renderItem(kindIcon(i), x + 2, y + 2);
		}
		String name = KIND_NAMES[Math.max(0, Math.min(KIND_NAMES.length - 1, kind))];
		g.drawCenteredString(font, name, w / 2, y - 11, (alpha & 0xFF000000) | 0xFFFFFF);
	}
}
