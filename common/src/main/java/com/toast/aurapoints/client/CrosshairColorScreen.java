package com.toast.aurapoints.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.ClientTickEvent;
import com.toast.aurapoints.shim.neoforge.client.event.RegisterClientCommandsEvent;
import com.toast.aurapoints.shim.neoforge.client.event.RegisterKeyMappingsEvent;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

import java.util.List;

/**
 * CLIENT ONLY (5.85.0). The on-target crosshair (option aimHint, {@link AimAssist}): a colour picker like /stafflight's
 * (saturation/brightness square, hue bar, hex box, eyedropper, the shared last five colours), how strongly the colour
 * covers the vanilla crosshair, on/off, the style (5.85.1), a live preview over sky, grass and a dark wall, normal and on
 * target, and Filters... ({@link CrosshairFiltersScreen}).
 * Opened with /crosshair or the "Crosshair colour menu" key (unbound at first). Writes the client config as you drag.
 */
public class CrosshairColorScreen extends Screen {

	public static final KeyMapping OPEN = com.toast.aurapoints.shim.ClientPlatform.get().inGameKey("key.aurapoints.crosshair_color",
			InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), "key.categories.aurapoints");
	private static final ResourceLocation CROSSHAIR = ResourceLocation.withDefaultNamespace("hud/crosshair");
	private static final int PW = 170, SQ_H = 96, HUE_H = 10;
	/** Crosshair styles (option aimHintStyle): 0 = vanilla's own sprite, the rest are aurapoints:crosshair/<id>. */
	static final String[] STYLE_IDS = {"", "dot", "small_cross", "gap_cross", "circle", "corners"};
	static final String[] STYLE_NAMES = {"Vanilla", "Dot", "Small cross", "Cross with gap", "Circle", "Corners"};
	private static final ResourceLocation[] STYLE_SPRITES = new ResourceLocation[STYLE_IDS.length];

	static {
		STYLE_SPRITES[0] = CROSSHAIR;
		for (int i = 1; i < STYLE_IDS.length; i++) STYLE_SPRITES[i] = ResourceLocation.fromNamespaceAndPath("aurapoints", "crosshair/" + STYLE_IDS[i]);
	}

	/** The sprite of the picked style; {@code vanilla} (whatever the resource pack has) for style 0. */
	public static ResourceLocation styleSprite(ResourceLocation vanilla) {
		int i = AuraClientConfig.AIM_HINT_STYLE.get();
		return i <= 0 || i >= STYLE_SPRITES.length ? vanilla : STYLE_SPRITES[i];
	}

	/** Preview backgrounds: sky, grass, a dark wall. */
	private static final int[] BACKS = {0xFF86B1FF, 0xFF5E8C3A, 0xFF24222A};

	private static boolean openNextTick = false, openFilters = false;
	private final Screen parent;
	private float hue, sat, val;
	private EditBox hexBox;
	private boolean settingHex = false, pickMode = false;
	private int dragging = 0; // 1 = square, 2 = hue bar
	private int px, py, rx;

	public CrosshairColorScreen(Screen parent) {
		super(Component.literal("Crosshair on target"));
		this.parent = parent;
		this.looked = AimAssist.lastLooked();
		loadHsv(AuraClientConfig.aimHintRgb());
	}

	/** The mob last under the crosshair before this menu opened (for Filters' "ignore the mob you looked at"). */
	private final net.minecraft.world.entity.EntityType<?> looked;

	net.minecraft.world.entity.EntityType<?> looked() {
		return looked;
	}

	@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
	public static final class Events {
		private Events() {
		}

		@SubscribeEvent
		public static void onKeys(RegisterKeyMappingsEvent event) {
			event.register(OPEN);
		}

		@SubscribeEvent
		public static void onCommands(RegisterClientCommandsEvent event) {
			event.getDispatcher().register(net.minecraft.commands.Commands.literal("crosshair").executes(ctx -> {
				openNextTick = true;
				return 1;
			}).then(net.minecraft.commands.Commands.literal("filters").executes(ctx -> {
				openNextTick = true;
				openFilters = true;
				return 1;
			})));
		}

		@SubscribeEvent
		public static void onTick(ClientTickEvent.Post event) {
			Minecraft mc = Minecraft.getInstance();
			while (OPEN.consumeClick()) openNextTick = true;
			if (openNextTick && mc.player != null && (mc.screen == null || mc.screen instanceof net.minecraft.client.gui.screens.ChatScreen)) {
				openNextTick = false;
				CrosshairColorScreen colours = new CrosshairColorScreen(null);
				mc.setScreen(openFilters ? new CrosshairFiltersScreen(colours) : colours);
				openFilters = false;
			}
		}
	}

	/** Draws the crosshair at (x, y) as the game does: vanilla's inverting look, the colour on top when {@code onTarget}. */
	static void drawCrosshair(GuiGraphics g, int x, int y, boolean onTarget, int rgb, float strength) {
		ResourceLocation sprite = styleSprite(CROSSHAIR);
		RenderSystem.enableBlend();
		RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ONE_MINUS_DST_COLOR, GlStateManager.DestFactor.ONE_MINUS_SRC_COLOR,
				GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO);
		g.blitSprite(sprite, x, y, 15, 15);
		RenderSystem.defaultBlendFunc();
		if (onTarget) {
			g.setColor(((rgb >> 16) & 255) / 255f, ((rgb >> 8) & 255) / 255f, (rgb & 255) / 255f, strength);
			g.blitSprite(sprite, x, y, 15, 15);
			g.setColor(1f, 1f, 1f, 1f);
		}
	}

	// ---- colour maths (as in StaffLightScreen)

	private void loadHsv(int rgb) {
		float r = ((rgb >> 16) & 255) / 255f, g = ((rgb >> 8) & 255) / 255f, b = (rgb & 255) / 255f;
		float max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b)), d = max - min;
		val = max;
		sat = max <= 0 ? 0 : d / max;
		if (d > 1e-5f) {
			float h = max == r ? ((g - b) / d) % 6 : max == g ? (b - r) / d + 2 : (r - g) / d + 4;
			hue = ((h / 6f) % 1f + 1f) % 1f;
		}
	}

	private int rgb() {
		return Mth.hsvToRgb(hue, sat, val) & 0xFFFFFF;
	}

	private void apply(int rgb) {
		AuraClientConfig.AIM_HINT_RGB.set(AuraClientConfig.hex(rgb));
		if (hexBox != null) {
			settingHex = true;
			hexBox.setValue(String.format("%06X", rgb));
			settingHex = false;
		}
	}

	private void commit() {
		AuraClientConfig.pushLightHistory(rgb());
	}

	private static final class StrengthSlider extends AbstractSliderButton {
		StrengthSlider(int x, int y, int w) {
			super(x, y, w, 20, Component.empty(), (AuraClientConfig.AIM_HINT_STRENGTH.get() - 10) / 90.0);
			updateMessage();
		}

		int current() {
			return Mth.clamp(10 + (int) Math.round(value * 90), 10, 100);
		}

		@Override
		protected void updateMessage() {
			setMessage(Component.literal("Colour strength: " + current() + "%"));
		}

		@Override
		protected void applyValue() {
			AuraClientConfig.AIM_HINT_STRENGTH.set(current());
		}
	}

	// ---- layout

	@Override
	protected void init() {
		int top = Math.max(26, height / 2 - 100);
		px = width / 2 - PW - 10;
		py = top;
		rx = width / 2 + 10;
		loadHsv(AuraClientConfig.aimHintRgb());

		int hy = py + SQ_H + HUE_H + 12;
		hexBox = new EditBox(font, px + 12, hy, PW - 12 - 26, 20, Component.literal("hex"));
		hexBox.setMaxLength(6);
		hexBox.setFilter(t -> t.matches("[0-9a-fA-F]*"));
		hexBox.setValue(String.format("%06X", AuraClientConfig.aimHintRgb()));
		hexBox.setResponder(t -> {
			if (settingHex || t.length() != 6) return;
			int c = Integer.parseInt(t, 16);
			loadHsv(c);
			apply(c);
		});
		addRenderableWidget(hexBox);
		Button dropper = Button.builder(Component.literal("◉"), b -> pickMode = true).bounds(px + PW - 22, hy, 22, 20).build();
		dropper.setTooltip(Tooltip.create(Component.literal("Eyedropper: click anywhere in the world to take that colour (Esc cancels).")));
		addRenderableWidget(dropper);

		int sy = hy + 26;
		List<Integer> hist = AuraClientConfig.lightHistory();
		for (int i = 0; i < Math.min(5, hist.size()); i++) {
			int c = hist.get(i);
			Button sw = Button.builder(Component.empty(), b -> {
				loadHsv(c);
				apply(c);
				commit();
			}).bounds(px + i * 35, sy, 30, 18).build();
			sw.setTooltip(Tooltip.create(Component.literal(AuraClientConfig.hex(c))));
			addRenderableWidget(sw);
		}

		// right column: on/off, strength, (preview drawn in render), reset + done
		int ry = top;
		addRenderableWidget(Button.builder(onOff(), b -> {
			AuraClientConfig.AIM_HINT.set(!AuraClientConfig.AIM_HINT.get());
			b.setMessage(onOff());
		}).bounds(rx, ry, PW, 20).build());
		ry += 24;
		addRenderableWidget(Button.builder(styleText(), b -> {
			AuraClientConfig.AIM_HINT_STYLE.set((AuraClientConfig.AIM_HINT_STYLE.get() + 1) % STYLE_IDS.length);
			b.setMessage(styleText());
		}).bounds(rx, ry, PW, 20).build());
		ry += 24;
		addRenderableWidget(new StrengthSlider(rx, ry, PW));
		ry += 24 + PREVIEW_H + 14;
		Button filters = Button.builder(Component.literal("Filters..."), b -> {
			commit();
			minecraft.setScreen(new CrosshairFiltersScreen(this));
		}).bounds(rx, ry, PW, 20).build();
		filters.setTooltip(Tooltip.create(Component.literal("What the colour reacts to: range, players, friendly mobs, mobs to ignore.")));
		addRenderableWidget(filters);
		ry += 24;
		addRenderableWidget(Button.builder(Component.literal("Reset"), b -> {
			int c = Integer.parseInt(AuraClientConfig.DEFAULT_AIM_HINT_RGB.substring(1), 16);
			loadHsv(c);
			apply(c);
			AuraClientConfig.AIM_HINT_STRENGTH.set(AuraClientConfig.DEFAULT_AIM_HINT_STRENGTH);
			AuraClientConfig.AIM_HINT_STYLE.set(0);
			rebuildWidgets();
		}).bounds(rx, ry, PW / 2 - 2, 20).build());
		addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose()).bounds(rx + PW / 2 + 2, ry, PW / 2 - 2, 20).build());
	}

	private static final int PREVIEW_H = 44;

	private static Component styleText() {
		return Component.literal("Style: " + STYLE_NAMES[Mth.clamp(AuraClientConfig.AIM_HINT_STYLE.get(), 0, STYLE_NAMES.length - 1)]);
	}

	private static Component onOff() {
		return Component.literal("Colour on target: " + (AuraClientConfig.AIM_HINT.get() ? "ON" : "OFF"));
	}

	// ---- drawing

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
		if (pickMode) {
			g.drawCenteredString(font, "Click a colour in the world  (Esc cancels)", width / 2, 6, 0xFFFFFF);
			return;
		}
		super.render(g, mouseX, mouseY, partial);
		g.drawCenteredString(font, title, width / 2, py - 14, 0xFFFFFF);
		for (int i = 0; i < PW; i++) {
			float s = i / (float) (PW - 1);
			g.fillGradient(px + i, py, px + i + 1, py + SQ_H, 0xFF000000 | Mth.hsvToRgb(hue, s, 1f), 0xFF000000);
		}
		g.renderOutline(px - 1, py - 1, PW + 2, SQ_H + 2, 0xFF000000);
		int mx = px + Math.round(sat * (PW - 1)), my = py + Math.round((1f - val) * (SQ_H - 1));
		g.renderOutline(mx - 3, my - 3, 7, 7, 0xFF000000);
		g.renderOutline(mx - 2, my - 2, 5, 5, 0xFFFFFFFF);
		int hy = py + SQ_H + 4;
		for (int i = 0; i < PW; i++) g.fill(px + i, hy, px + i + 1, hy + HUE_H, 0xFF000000 | Mth.hsvToRgb(i / (float) PW, 1f, 1f));
		g.renderOutline(px - 1, hy - 1, PW + 2, HUE_H + 2, 0xFF000000);
		int hx = px + Math.round(hue * (PW - 1));
		g.fill(hx - 1, hy - 2, hx + 2, hy + HUE_H + 2, 0xFFFFFFFF);
		g.renderOutline(hx - 2, hy - 3, 5, HUE_H + 6, 0xFF000000);
		g.drawString(font, "#", px + 3, py + SQ_H + HUE_H + 18, 0xE0E0E0, false);
		int sy = py + SQ_H + HUE_H + 12 + 26;
		List<Integer> hist = AuraClientConfig.lightHistory();
		for (int i = 0; i < Math.min(5, hist.size()); i++) g.fill(px + i * 35 + 2, sy + 2, px + i * 35 + 28, sy + 16, 0xFF000000 | hist.get(i));

		// preview: three backgrounds, normal (top row) and on target (bottom row)
		int pyv = py + 72, cell = PW / 3;
		float strength = AuraClientConfig.AIM_HINT_STRENGTH.get() / 100f;
		boolean on = AuraClientConfig.AIM_HINT.get();
		for (int i = 0; i < 3; i++) {
			int cx = rx + i * cell;
			g.fill(cx, pyv, cx + cell - 2, pyv + PREVIEW_H, BACKS[i]);
			drawCrosshair(g, cx + (cell - 2) / 2 - 7, pyv + 4, false, rgb(), strength);
			drawCrosshair(g, cx + (cell - 2) / 2 - 7, pyv + 25, on, rgb(), strength);
		}
		g.renderOutline(rx - 1, pyv - 1, cell * 3, PREVIEW_H + 2, 0xFF000000);
		g.drawString(font, "top: normal · bottom: on a target", rx, pyv + PREVIEW_H + 3, 0xA0A0A0, false);
	}

	// ---- input

	private void dragTo(double mx, double my) {
		if (dragging == 1) {
			sat = Mth.clamp((float) (mx - px) / (PW - 1), 0f, 1f);
			val = 1f - Mth.clamp((float) (my - py) / (SQ_H - 1), 0f, 1f);
		} else if (dragging == 2) {
			hue = Mth.clamp((float) (mx - px) / (PW - 1), 0f, 0.9999f);
		} else return;
		apply(rgb());
	}

	@Override
	public boolean mouseClicked(double mx, double my, int button) {
		if (pickMode) {
			if (button == 0) pickFromWorld();
			return true;
		}
		if (button == 0) {
			int hy = py + SQ_H + 4;
			if (mx >= px && mx < px + PW && my >= py && my < py + SQ_H) dragging = 1;
			else if (mx >= px && mx < px + PW && my >= hy && my < hy + HUE_H) dragging = 2;
			if (dragging != 0) {
				dragTo(mx, my);
				return true;
			}
		}
		return super.mouseClicked(mx, my, button);
	}

	@Override
	public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
		if (dragging != 0) {
			dragTo(mx, my);
			return true;
		}
		return super.mouseDragged(mx, my, button, dx, dy);
	}

	@Override
	public boolean mouseReleased(double mx, double my, int button) {
		if (dragging != 0) {
			dragging = 0;
			commit();
			return true;
		}
		return super.mouseReleased(mx, my, button);
	}

	@Override
	public boolean keyPressed(int key, int scan, int mods) {
		if (pickMode && key == 256) {
			pickMode = false;
			return true;
		}
		return super.keyPressed(key, scan, mods);
	}

	@SuppressWarnings("deprecation")
	private void pickFromWorld() {
		Minecraft mc = Minecraft.getInstance();
		try (com.mojang.blaze3d.platform.NativeImage img = net.minecraft.client.Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
			int x = Mth.clamp((int) (mc.mouseHandler.xpos() * img.getWidth() / Math.max(1, mc.getWindow().getScreenWidth())), 0, img.getWidth() - 1);
			int y = Mth.clamp((int) (mc.mouseHandler.ypos() * img.getHeight() / Math.max(1, mc.getWindow().getScreenHeight())), 0, img.getHeight() - 1);
			int abgr = img.getPixelRGBA(x, y);
			int c = ((abgr & 255) << 16) | (abgr & 0xFF00) | ((abgr >> 16) & 255);
			loadHsv(c);
			apply(c);
			commit();
		} catch (RuntimeException ignored) {
		}
		pickMode = false;
		rebuildWidgets();
	}

	@Override
	public void onClose() {
		commit();
		AuraClientConfig.SPEC.save();
		minecraft.setScreen(parent);
	}
}
