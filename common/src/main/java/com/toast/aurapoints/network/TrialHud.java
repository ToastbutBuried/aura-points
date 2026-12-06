package com.toast.aurapoints.network;

import com.toast.aurapoints.client.HudLayout;
import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.mixin.BossHealthOverlayAccessor;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.RegisterGuiLayersEvent;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

/**
 * CLIENT ONLY. The rift trial HUD (5.75, Z3; FxPacket.TRIAL_HUD from rift/Trials): a small panel under the boss bars
 * with the strikes (three skulls), the Rings timer ring, the stage dots and your role. Drawn in the Clean HUD's look
 * (its rounded backing, ring path and small text) whatever the HUD style, as Toast picked (2026-12-06).
 * Also lends that look to the skill check bar ({@link #backing}, {@link #text}).
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class TrialHud {

	private TrialHud() {
	}

	/** The Clean HUD's slot backing. */
	public static final int BACKING = 0x940A0A14;
	private static final int SKULL_ON = 0xFFFF5A5A, SKULL_OFF = 0x90FFFFFF, SKULL_FLASH = 0xFFFFD0D0, WARN = 0xFFFF9090;
	private static final String[] SKULL = {".#####.", "#######", "#..#..#", "#..#..#", "#######", ".##.##.", ".#.#.#."};
	private static final String[] BELL_NAMES = {"Blue", "Green", "Gold", "Red"};
	private static final int[] BELL_RGB = {0x5A8CFF, 0x6CD96C, 0xF2C43A, 0xE0303A};

	private static boolean shown;
	private static long lastPacket, flashUntil;
	private static int rgb, strikes, timerLeft, timerTotal, stagesDone, stages;
	/** When the timer value arrived, so it counts down smoothly between packets. */
	private static long timerAt;
	private static String role = "";

	/** value 0 = hide; text = see FxPacket.TRIAL_HUD. */
	public static void onPacket(int value, String text) {
		if (value <= 0) {
			shown = false;
			return;
		}
		String[] f = text.split("\u001F", -1);
		if (f.length < 7) return;
		try {
			int newStrikes = Integer.parseInt(f[1]);
			long now = System.currentTimeMillis();
			if (shown && newStrikes > strikes) flashUntil = now + 500;
			rgb = Integer.parseInt(f[0], 16);
			strikes = newStrikes;
			timerLeft = Integer.parseInt(f[2]);
			timerTotal = Integer.parseInt(f[3]);
			timerAt = now;
			stagesDone = Integer.parseInt(f[4]);
			stages = Integer.parseInt(f[5]);
			role = f[6];
			lastPacket = now;
			shown = true;
		} catch (NumberFormatException e) {
			shown = false;
		}
	}

	@SubscribeEvent
	public static void onRegisterGuiLayers(RegisterGuiLayersEvent event) {
		event.registerAboveAll(ResourceLocation.fromNamespaceAndPath("aurapoints", "trial_hud"), TrialHud::render);
	}

	// ---------------------------------------------------------------
	// Shared Clean-look pieces (the skill check bar uses them too)
	// ---------------------------------------------------------------

	/** The Clean HUD's rounded dark backing. */
	public static void backing(GuiGraphics g, int x, int y, int w, int h) {
		CleanHud.round(g, x, y, w, h, BACKING);
	}

	/** The outline of {@link #backing} (the skill check's good / missed flash). */
	public static void outline(GuiGraphics g, int x, int y, int w, int h, int color) {
		CleanHud.roundOutline(g, x, y, w, h, color);
	}

	/** The Clean HUD's small shadowed text, centred on x. */
	public static void text(GuiGraphics g, Font font, String s, float x, float y, float scale, int color) {
		CleanHud.small(g, font, s, x, y, scale, color);
	}

	// ---------------------------------------------------------------

	private static void render(GuiGraphics g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (!shown || mc.player == null || mc.options.hideGui || !AuraClientConfig.TRIAL_HUD.get()) return;
		long now = System.currentTimeMillis();
		if (now - lastPacket > 3000) {
			shown = false;
			return;
		}
		Font font = mc.font;
		int bosses = ((BossHealthOverlayAccessor) mc.gui.getBossOverlay()).aurapoints$events().size();
		boolean timer = timerTotal > 0, dots = stages > 0;
		// what goes on the top row: three skulls, then the timer ring or the stage dots
		int skullsW = 3 * 7 + 2 * 3, extraW = timer ? 6 + 21 : dots ? 6 + stages * 7 - 2 : 0;
		int rowW = skullsW + extraW, rowH = timer ? 21 : 11;
		String plainRole = roleText();
		float roleW = plainRole.isEmpty() ? 0 : font.width(plainRole) * 0.75f;
		int w = (int) Math.ceil(Math.max(rowW, roleW)) + 8, h = rowH + (plainRole.isEmpty() ? 0 : 8) + 2;
		int top = bosses > 0 ? 12 + 19 * bosses - 5 : 4;
		float scale = HudLayout.scale();

		g.pose().pushPose();
		g.pose().translate(g.guiWidth() / 2f, top, 0);
		g.pose().scale(scale, scale, 1);
		int x = -w / 2;
		backing(g, x, 0, w, h);
		int sx = x + (w - rowW) / 2, sy = (rowH - 7) / 2 + 1;
		boolean flash = now < flashUntil && !CleanHud.calm();
		for (int i = 0; i < 3; i++) skull(g, sx + i * 10, sy, i < strikes ? (flash && i == strikes - 1 ? SKULL_FLASH : SKULL_ON) : SKULL_OFF);
		int ex = sx + skullsW + 6;
		if (timer) {
			long left = Math.max(0, timerLeft - (now - timerAt) / 50);
			float cx = ex + 10.5f, cy = rowH / 2f + 0.5f;
			boolean warn = left < 100;
			int fill = warn ? WARN : 0xFF000000 | rgb;
			float frac = Math.min(1f, left / (float) timerTotal);
			CleanHud.ring(g, cx, cy, 9.5f, 0x50FFFFFF);
			// two rings thick so the time left reads at a glance
			CleanHud.arc(g, cx, cy, 9.5f, frac, fill);
			CleanHud.arc(g, cx, cy, 8.5f, frac, fill);
			// seconds inside the ring; three digits (the Rings' 120 s) get smaller type so they clear the ring
			String secs = Long.toString((left + 19) / 20);
			float ts = secs.length() >= 3 ? 0.5f : 0.75f;
			text(g, font, secs, cx, cy - 4 * ts, ts, warn ? WARN : 0xFFFFFFFF);
		} else if (dots) {
			for (int i = 0; i < stages; i++) dot(g, ex + 2 + i * 7, sy + 3, i < stagesDone);
		}
		if (!plainRole.isEmpty()) drawRole(g, font, 0, rowH + 1);
		g.pose().popPose();
	}

	private static void skull(GuiGraphics g, int x, int y, int color) {
		for (int j = 0; j < SKULL.length; j++)
			for (int i = 0; i < SKULL[j].length(); i++)
				if (SKULL[j].charAt(i) == '#') g.fill(x + i, y + j, x + i + 1, y + j + 1, color);
	}

	/** A 5x5 round dot in the trial's colour, or a hollow one for a stage still to come. */
	private static void dot(GuiGraphics g, int cx, int cy, boolean done) {
		int c = done ? 0xFF000000 | rgb : 0x90FFFFFF;
		g.fill(cx - 1, cy - 2, cx + 2, cy + 3, c);
		g.fill(cx - 2, cy - 1, cx + 3, cy + 2, c);
		if (!done) g.fill(cx - 1, cy - 1, cx + 2, cy + 2, 0xC00A0A14);
	}

	/** The role line as plain text (for its width). */
	private static String roleText() {
		if (role.equals("seer")) return "Seer";
		if (role.equals("walker")) return "Walker";
		if (role.startsWith("hear:")) {
			StringBuilder b = new StringBuilder("You hear: ");
			int mask = mask();
			boolean first = true;
			for (int i = 0; i < 4; i++) if ((mask & 1 << i) != 0) {
				if (!first) b.append(" · ");
				b.append(BELL_NAMES[i]);
				first = false;
			}
			return b.toString();
		}
		return "";
	}

	private static int mask() {
		try {
			return Integer.parseInt(role.substring(5));
		} catch (NumberFormatException e) {
			return 0;
		}
	}

	/** The role line, centred on x; bell names in their bell's colour. */
	private static void drawRole(GuiGraphics g, Font font, float x, float y) {
		if (!role.startsWith("hear:")) {
			text(g, font, roleText(), x, y, 0.75f, role.equals("seer") ? 0xFFFFFFFF : 0xFFC0C0C8);
			return;
		}
		float s = 0.75f;
		g.pose().pushPose();
		g.pose().translate(x - font.width(roleText()) * s / 2f, y, 0);
		g.pose().scale(s, s, 1);
		int px = g.drawString(font, "You hear: ", 0, 0, 0xFFC0C0C8, true);
		int mask = mask();
		boolean first = true;
		for (int i = 0; i < 4; i++) if ((mask & 1 << i) != 0) {
			if (!first) px = g.drawString(font, " · ", px, 0, 0xFFC0C0C8, true);
			px = g.drawString(font, BELL_NAMES[i], px, 0, 0xFF000000 | BELL_RGB[i], true);
			first = false;
		}
		g.pose().popPose();
	}
}
