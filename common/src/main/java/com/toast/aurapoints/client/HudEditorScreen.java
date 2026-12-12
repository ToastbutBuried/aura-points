package com.toast.aurapoints.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.network.ClientAuraHud;
import com.toast.aurapoints.network.ClientAuraState;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import com.toast.aurapoints.config.ClientPresets;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.ClientTickEvent;
import com.toast.aurapoints.shim.neoforge.client.event.RegisterClientCommandsEvent;
import com.toast.aurapoints.shim.neoforge.client.event.RegisterKeyMappingsEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * CLIENT ONLY. Drag the ability panel and the charge bar wherever you like; the mouse wheel over one
 * resizes it. Opened with /aurahud or the "Edit Aura HUD" key (unbound at first). Saved into the client
 * config as offsets from the chosen anchor, so it stays put across window sizes as well as it can.
 */
public class HudEditorScreen extends Screen {

	public static final KeyMapping OPEN = com.toast.aurapoints.shim.ClientPlatform.get().inGameKey("key.aurapoints.edit_hud",
			InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), "key.categories.aurapoints");

	/** Set by the command; opened on the next tick (the chat screen closes after a command). */
	private static boolean openNextTick = false;

	/** Opens the editor on the next tick with no screen up (the Aura Book's button, through FxPacket.OPEN_HUD). */
	public static void requestOpen() {
		openNextTick = true;
	}

	private enum Part {
		NONE, PANEL, BAR, MANA, ARMY
	}

	private Part dragging = Part.NONE;
	private double grabX, grabY;
	private final Screen parent;

	public HudEditorScreen() {
		this(null);
	}

	public HudEditorScreen(Screen parent) {
		super(Component.literal("Aura HUD"));
		this.parent = parent;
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
			event.getDispatcher().register(net.minecraft.commands.Commands.literal("aurahud").executes(ctx -> {
				openNextTick = true;
				return 1;
			}));
		}

		@SubscribeEvent
		public static void onTick(ClientTickEvent.Post event) {
			Minecraft mc = Minecraft.getInstance();
			com.toast.aurapoints.config.ClientConfigMigration.apply();
			while (OPEN.consumeClick()) openNextTick = true;
			if (openNextTick && mc.player != null && (mc.screen == null || mc.screen instanceof net.minecraft.client.gui.screens.ChatScreen)) {
				openNextTick = false;
				mc.setScreen(new HudEditorScreen());
			}
		}
	}

	@Override
	protected void init() {
		// presets along the top (5.68.0, Y9)
		ClientPresets.Preset[] presets = ClientPresets.Preset.values();
		int pw = Math.min(86, (width - 20) / presets.length - 4), px = width / 2 - (presets.length * (pw + 4) - 4) / 2;
		for (int i = 0; i < presets.length; i++) {
			ClientPresets.Preset preset = presets[i];
			Button b = Button.builder(Component.literal(preset.label), x -> {
				ClientPresets.apply(preset);
				snapStored();
				rebuildWidgets();
			}).bounds(px + i * (pw + 4), height / 2 - 62, pw, 20).build();
			b.setTooltip(Tooltip.create(Component.literal(preset.tip)));
			addRenderableWidget(b);
		}

		// what goes where, and how it looks
		// the controls sit in the middle band of the screen: no HUD anchor uses it, so nothing you drag hides under a button
		int bw = Math.min(80, (width - 20) / 5 - 4), bx = width / 2 - (5 * (bw + 4) - 4) / 2, y1 = height / 2 + 40, y2 = height / 2 + 64;
		addRenderableWidget(tip(Button.builder(Component.literal("Style: " + pretty(AuraClientConfig.HUD_STYLE.get().name())), b -> {
			AuraClientConfig.HudStyle[] all = AuraClientConfig.HudStyle.values();
			AuraClientConfig.HUD_STYLE.set(all[(AuraClientConfig.HUD_STYLE.get().ordinal() + 1) % all.length]);
			rebuildWidgets();
		}).bounds(bx, y1, bw, 20).build(), "Clean: floating icons, living mana bar, charge ring. Legacy: the framed panel with the aura's name."));
		addRenderableWidget(tip(Button.builder(Component.literal("Panel: " + pretty(AuraClientConfig.HUD_ANCHOR.get().name())), b -> {
			AuraClientConfig.Anchor[] all = AuraClientConfig.Anchor.values();
			AuraClientConfig.HUD_ANCHOR.set(all[(AuraClientConfig.HUD_ANCHOR.get().ordinal() + 1) % all.length]);
			AuraClientConfig.HUD_OFFSET_X.set(0);
			AuraClientConfig.HUD_OFFSET_Y.set(0);
			rebuildWidgets();
		}).bounds(bx + (bw + 4), y1, bw, 20).build(), "Where the ability panel starts from. Drag it for the fine placing."));
		addRenderableWidget(tip(Button.builder(Component.literal("Charge: " + pretty(AuraClientConfig.CHARGE_BAR.get().name())), b -> {
			AuraClientConfig.BarPlace[] all = AuraClientConfig.BarPlace.values();
			AuraClientConfig.CHARGE_BAR.set(all[(AuraClientConfig.CHARGE_BAR.get().ordinal() + 1) % all.length]);
			AuraClientConfig.CHARGE_OFFSET_X.set(0);
			AuraClientConfig.CHARGE_OFFSET_Y.set(0);
			rebuildWidgets();
		}).bounds(bx + 2 * (bw + 4), y1, bw, 20).build(), "The charge bar of Fire Bending, Air Bending, Chidori... (the Clean HUD also rings the crosshair)."));
		addRenderableWidget(tip(Button.builder(Component.literal("Mana: " + pretty(AuraClientConfig.MANA_BAR.get().name())), b -> {
			AuraClientConfig.ManaBarPlace[] all = AuraClientConfig.ManaBarPlace.values();
			AuraClientConfig.MANA_BAR.set(all[(AuraClientConfig.MANA_BAR.get().ordinal() + 1) % all.length]);
			AuraClientConfig.MANA_OFFSET_X.set(0);
			AuraClientConfig.MANA_OFFSET_Y.set(0);
			rebuildWidgets();
		}).bounds(bx + 3 * (bw + 4), y1, bw, 20).build(), "The Mage's mana bar: a screen edge, above the hearts, or off."));
		addRenderableWidget(tip(Button.builder(Component.literal("Preview: " + (HudPreview.enabled ? "On" : "Off")), b -> {
			HudPreview.enabled = !HudPreview.enabled;
			rebuildWidgets();
		}).bounds(bx + 4 * (bw + 4), y1, bw, 20).build(), "Runs made-up cooldowns (and mana spends for a Mage) through your real HUD, so you can judge it without a fight. Nothing real is touched."));

		int cw = Math.min(100, (width - 20) / 3 - 4), cx = width / 2 - (3 * (cw + 4) - 4) / 2;
		addRenderableWidget(tip(Button.builder(Component.literal("All settings..."), b -> {
			AuraClientConfig.SPEC.save();
			HudPreview.stop();
			minecraft.setScreen(com.toast.aurapoints.shim.ClientPlatform.get().configScreen(this));
		}).bounds(cx, y2, cw, 20).build(), "Every client option of the mod, in six sections."));
		addRenderableWidget(tip(Button.builder(Component.literal("Reset places"), b -> {
			AuraClientConfig.HUD_ANCHOR.set(AuraClientConfig.Anchor.HOTBAR);
			AuraClientConfig.HUD_OFFSET_X.set(0);
			AuraClientConfig.HUD_OFFSET_Y.set(0);
			AuraClientConfig.HUD_SCALE.set(1.0);
			AuraClientConfig.CHARGE_BAR.set(AuraClientConfig.BarPlace.LEFT);
			AuraClientConfig.CHARGE_OFFSET_X.set(0);
			AuraClientConfig.CHARGE_OFFSET_Y.set(0);
			AuraClientConfig.CHARGE_SCALE.set(1.0);
			AuraClientConfig.MANA_BAR.set(AuraClientConfig.ManaBarPlace.LEFT);
			AuraClientConfig.MANA_OFFSET_X.set(0);
			AuraClientConfig.MANA_OFFSET_Y.set(0);
			AuraClientConfig.MANA_SCALE.set(1.0);
			rebuildWidgets();
		}).bounds(cx + (cw + 4), y2, cw, 20).build(), "Panel, charge bar and mana bar back to where and how big they start. Other options stay."));
		addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose()).bounds(cx + 2 * (cw + 4), y2, cw, 20).build());
	}

	private static Button tip(Button b, String text) {
		b.setTooltip(Tooltip.create(Component.literal(text)));
		return b;
	}

	private static String pretty(String name) {
		String s = name.replace('_', ' ').toLowerCase(java.util.Locale.ROOT);
		return Character.toUpperCase(s.charAt(0)) + s.substring(1);
	}

	@Override
	public void onClose() {
		HudPreview.stop();
		AuraClientConfig.SPEC.save();
		minecraft.setScreen(parent);
	}

	@Override
	public void removed() {
		// closed any other way (disconnect, another screen): no made-up value may stay behind
		HudPreview.stop();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	/** What the panel would show (yours, or a sample if you own nothing yet). */
	private List<Ability> previewAbilities() {
		AuraType aura = aura();
		List<Ability> shown = new ArrayList<>(ClientAuraHud.shownAbilities(aura));
		if (shown.isEmpty()) shown.addAll(aura == ClientAuraState.aura ? ClientAuraState.keySlots() : aura.keySlots(ClientAuraState.branch));
		return shown;
	}

	private static AuraType aura() {
		return ClientAuraState.aura != null ? ClientAuraState.aura : AuraType.FIRE;
	}

	private String label() {
		return "✦ " + aura().displayName + " ✦";
	}

	/** {x, y, w, h} of the panel body on screen. */
	private int[] panelRect() {
		int w = ClientAuraHud.width(minecraft, label(), previewAbilities().size()), h = ClientAuraHud.height();
		int[] at = HudLayout.panel(minecraft, width, height, w, h);
		float s = HudLayout.scale();
		return new int[]{at[0], at[1], Math.round(w * s), Math.round(h * s)};
	}

	/** {x, y, w, h} of the charge bar with its icon and text. */
	private int[] barRect() {
		int[] at = HudLayout.bar(width, height);
		float s = HudLayout.chargeScale();
		return new int[]{at[0] - Math.round(4 * s), at[1] - Math.round(24 * s), Math.round((HudLayout.BAR_W + 8) * s), Math.round((HudLayout.BAR_H + 36) * s)};
	}

	/** {x, y, w, h} of the mana bar with room for its number above and below. */
	private int[] manaRect() {
		float[] at = HudLayout.mana(width, height);
		int[] size = HudLayout.manaSize();
		float s = HudLayout.manaScale();
		return new int[]{Math.round(at[0]) - 3, Math.round(at[1] - 11 * s), Math.round(size[0] * s) + 6, Math.round(size[1] * s + 22 * s)};
	}

	/** Only a Mage has a mana bar to place (for anyone else a sample would just sit on the charge bar). */
	private static boolean manaShown() {
		return ClientAuraState.mana >= 0 && AuraClientConfig.MANA_BAR.get() != AuraClientConfig.ManaBarPlace.OFF;
	}

	private static boolean inside(int[] r, double x, double y) {
		return x >= r[0] && y >= r[1] && x < r[0] + r[2] && y < r[1] + r[3];
	}

	/** With an aura the real HUD shows under this screen (live, through the preview): no blur, no dark veil over it. */
	@Override
	public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
		if (ClientAuraState.aura == null) super.renderBackground(g, mouseX, mouseY, partialTick);
		else {
			// only behind the text and the controls
			g.fillGradient(0, 0, width, 36, 0xA0000000, 0x00000000);
			g.fill(0, height / 2 - 78, width, height / 2 - 38, 0x60000000);
			g.fill(0, height / 2 + 36, width, height / 2 + 88, 0x60000000);
		}
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
		long now = System.currentTimeMillis();
		boolean live = ClientAuraState.aura != null;
		if (live) HudPreview.tick(ClientAuraHud.shownAbilities(ClientAuraState.aura), now);
		super.render(g, mouseX, mouseY, partialTick);
		int rgb = HudColors.of(aura());
		g.drawCenteredString(font, "Drag the panel and the bars. Mouse wheel over one: bigger / smaller.", width / 2, 8, 0xFFFFFFFF);
		g.drawCenteredString(font, "Panel " + Math.round(HudLayout.scale() * 100) + "%  ·  Charge bar " + Math.round(AuraClientConfig.CHARGE_SCALE.get() * 100)
				+ "%  ·  Mana bar " + Math.round(HudLayout.manaScale() * 100) + "%", width / 2, 22, 0xFFAAAAAA);
		g.drawCenteredString(font, "Presets", width / 2, height / 2 - 74, 0xFFFFE080);

		// the panel: the real one draws under this screen when you have an aura, else a still sample
		int[] p = panelRect();
		if (!live) drawSample(g, p, rgb);
		outline(g, p, inside(p, mouseX, mouseY) || dragging == Part.PANEL);

		// the charge bar, half full (it only shows in a fight)
		int[] b = barRect();
		int[] at = HudLayout.bar(width, height);
		float bs = HudLayout.chargeScale();
		g.pose().pushPose();
		g.pose().translate(at[0], at[1], 0);
		g.pose().scale(bs, bs, 1);
		g.fillGradient(-3, -3, HudLayout.BAR_W + 3, HudLayout.BAR_H + 3, HudColors.panelTop(), HudColors.panelBottom());
		g.renderOutline(-3, -3, HudLayout.BAR_W + 6, HudLayout.BAR_H + 6, 0xB0000000 | rgb);
		g.fill(0, 0, HudLayout.BAR_W, HudLayout.BAR_H, 0xFF101016);
		g.fillGradient(0, HudLayout.BAR_H / 2, HudLayout.BAR_W, HudLayout.BAR_H, 0xFF000000 | HudColors.mix(rgb, 0xFFFFFF, 0.4f), 0xFF000000 | rgb);
		g.pose().popPose();
		outline(g, b, inside(b, mouseX, mouseY) || dragging == Part.BAR);

		// the mana bar (Mage): the live one draws under this screen
		if (manaShown()) {
			int[] m = manaRect();
			outline(g, m, inside(m, mouseX, mouseY) || dragging == Part.MANA);
			if (inside(m, mouseX, mouseY) && dragging == Part.NONE) g.renderTooltip(font, Component.literal("Mana bar (Mage)"), mouseX, mouseY);
		}

		// the army badge (Summoner)
		if (armyShown()) {
			int[] a = armyRect();
			SummonFx.badgeNow(g, font, a[0], a[1]);
			outline(g, a, inside(a, mouseX, mouseY) || dragging == Part.ARMY);
			if (inside(a, mouseX, mouseY) && dragging == Part.NONE) g.renderTooltip(font, Component.literal("Army badge (Summoner)"), mouseX, mouseY);
		}
	}

	private static boolean armyShown() {
		return SummonFx.active() && AuraClientConfig.ARMY_BADGE.get();
	}

	private int[] armyRect() {
		int[] at = HudLayout.army(width, height);
		return new int[]{at[0], at[1], HudLayout.ARMY_W, HudLayout.ARMY_H};
	}

	/** A still panel for players without an aura yet (the live HUD has nothing to show). */
	private void drawSample(GuiGraphics g, int[] p, int rgb) {
		List<Ability> abilities = previewAbilities();
		float s = HudLayout.scale();
		int w = ClientAuraHud.width(minecraft, label(), abilities.size()), h = ClientAuraHud.height();
		g.pose().pushPose();
		g.pose().translate(p[0], p[1], 0);
		g.pose().scale(s, s, 1);
		if (!AuraClientConfig.clean()) ClientAuraHud.drawFrame(g, 0, 0, w, h, rgb);
		if (AuraClientConfig.HUD_LABEL.get() && !AuraClientConfig.clean()) {
			g.pose().pushPose();
			g.pose().translate(w / 2f, -8, 0);
			g.pose().scale(0.75f, 0.75f, 1);
			g.drawString(font, label(), -font.width(label()) / 2, 0, 0xFF000000 | rgb, true);
			g.pose().popPose();
		}
		int slotsWidth = abilities.size() * 22 + (abilities.size() - 1) * 3;
		for (int i = 0; i < abilities.size(); i++) {
			int sx = (w - slotsWidth) / 2 + i * 25, sy = 4;
			g.fill(sx, sy, sx + 22, sy + 22, 0xFF2C2C38);
			g.fill(sx + 1, sy + 1, sx + 21, sy + 21, 0xFF101016);
			g.renderItem(ClientAuraHud.icon(abilities.get(i)), sx + 3, sy + 3);
			g.renderOutline(sx, sy, 22, 22, 0xFF000000 | rgb);
		}
		g.pose().popPose();
	}

	private static void outline(GuiGraphics g, int[] r, boolean hot) {
		g.renderOutline(r[0] - 3, r[1] - 3, r[2] + 6, r[3] + 6, hot ? 0xFFFFFFFF : 0x80FFFFFF);
	}

	@Override
	public boolean mouseClicked(double x, double y, int button) {
		if (super.mouseClicked(x, y, button)) return true;
		if (button != 0) return false;
		int[] p = panelRect(), b = barRect(), m = manaRect();
		int[] am = armyRect();
		Part part = armyShown() && inside(am, x, y) ? Part.ARMY : manaShown() && inside(m, x, y) ? Part.MANA : inside(b, x, y) ? Part.BAR : inside(p, x, y) ? Part.PANEL : Part.NONE;
		if (part == Part.NONE) return false;
		int[] r = part == Part.ARMY ? am : part == Part.MANA ? m : part == Part.BAR ? b : p;
		dragging = part;
		grabX = x - r[0];
		grabY = y - r[1];
		return true;
	}

	@Override
	public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
		if (dragging == Part.PANEL) {
			int w = ClientAuraHud.width(minecraft, label(), previewAbilities().size()), h = ClientAuraHud.height();
			int[] base = HudLayout.panelBase(minecraft, width, height, w, h);
			AuraClientConfig.HUD_OFFSET_X.set((int) Math.round(x - grabX) - base[0]);
			AuraClientConfig.HUD_OFFSET_Y.set((int) Math.round(y - grabY) - base[1]);
			return true;
		}
		if (dragging == Part.BAR) {
			int[] base = HudLayout.barBase(width, height);
			float s = HudLayout.chargeScale();
			AuraClientConfig.CHARGE_OFFSET_X.set((int) Math.round(x - grabX + 4 * s) - base[0]);
			AuraClientConfig.CHARGE_OFFSET_Y.set((int) Math.round(y - grabY + 24 * s) - base[1]);
			return true;
		}
		if (dragging == Part.ARMY) {
			int[] base = HudLayout.armyBase(width, height);
			AuraClientConfig.ARMY_OFFSET_X.set((int) Math.round(x - grabX) - base[0]);
			AuraClientConfig.ARMY_OFFSET_Y.set((int) Math.round(y - grabY) - base[1]);
			return true;
		}
		if (dragging == Part.MANA) {
			float[] base = HudLayout.manaBase(width, height);
			float s = HudLayout.manaScale();
			AuraClientConfig.MANA_OFFSET_X.set((int) Math.round(x - grabX + 3 - base[0]));
			AuraClientConfig.MANA_OFFSET_Y.set((int) Math.round(y - grabY + 11 * s - base[1]));
			return true;
		}
		return super.mouseDragged(x, y, button, dx, dy);
	}

	@Override
	public boolean mouseReleased(double x, double y, int button) {
		if (dragging != Part.NONE) {
			dragging = Part.NONE;
			// whatever the drag ended on: the stored offset is where it really sits after keeping it on screen
			snapStored();
			return true;
		}
		return super.mouseReleased(x, y, button);
	}

	/** Stores the clamped positions, so an offset dragged past the edge doesn't keep counting. */
	private void snapStored() {
		int w = ClientAuraHud.width(minecraft, label(), previewAbilities().size()), h = ClientAuraHud.height();
		int[] at = HudLayout.panel(minecraft, width, height, w, h), base = HudLayout.panelBase(minecraft, width, height, w, h);
		AuraClientConfig.HUD_OFFSET_X.set(at[0] - base[0]);
		AuraClientConfig.HUD_OFFSET_Y.set(at[1] - base[1]);
		int[] bar = HudLayout.bar(width, height), barBase = HudLayout.barBase(width, height);
		AuraClientConfig.CHARGE_OFFSET_X.set(bar[0] - barBase[0]);
		AuraClientConfig.CHARGE_OFFSET_Y.set(bar[1] - barBase[1]);
		float[] mana = HudLayout.mana(width, height), manaBase = HudLayout.manaBase(width, height);
		AuraClientConfig.MANA_OFFSET_X.set(Math.round(mana[0] - manaBase[0]));
		AuraClientConfig.MANA_OFFSET_Y.set(Math.round(mana[1] - manaBase[1]));
		int[] army = HudLayout.army(width, height), armyBase = HudLayout.armyBase(width, height);
		AuraClientConfig.ARMY_OFFSET_X.set(army[0] - armyBase[0]);
		AuraClientConfig.ARMY_OFFSET_Y.set(army[1] - armyBase[1]);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		double step = scrollY > 0 ? 0.05 : -0.05;
		if (manaShown() && inside(manaRect(), x, y)) {
			AuraClientConfig.MANA_SCALE.set(clamp(AuraClientConfig.MANA_SCALE.get() + step));
			snapStored();
			return true;
		}
		if (inside(barRect(), x, y)) {
			AuraClientConfig.CHARGE_SCALE.set(clamp(AuraClientConfig.CHARGE_SCALE.get() + step));
			return true;
		}
		if (inside(panelRect(), x, y)) {
			AuraClientConfig.HUD_SCALE.set(clamp(AuraClientConfig.HUD_SCALE.get() + step));
			snapStored();
			return true;
		}
		return super.mouseScrolled(x, y, scrollX, scrollY);
	}

	private static double clamp(double v) {
		return Math.round(Math.max(0.5, Math.min(2.0, v)) * 100) / 100.0;
	}
}
