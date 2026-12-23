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
 * resizes it. 5.85.2: the buttons live in one compact card in the middle (Tab folds it, it hides while dragging). Opened with /aurahud or the "Edit Aura HUD" key (unbound at first). Saved into the client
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
		NONE, PANEL, BAR, MANA, ARMY, STYLE, SHARDS, SPEED, HEAT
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

	// ---- the menu card (5.85.2 restyle, Toast): one compact card in the middle of the screen (no HUD part sits
	// there), folded away with Tab or its "-" button, hidden while you drag something
	private static boolean folded = false;
	private static final int PAD = 6, ROW = 18, BH = 16;
	private int cardX, cardY, cardW;

	/** An Ironbound gets their shards' buttons instead of the mana bar's, with one row more. */
	private static boolean iron() {
		return ClientAuraState.aura == AuraType.EARTH && ClientAuraState.branch == com.toast.aurapoints.ability.Branch.IRONBOUND;
	}

	/** A Skater gets the speed bar's button in the mana bar's place. */
	private static boolean skater() {
		return ClientAuraState.aura == AuraType.FROST && ClientAuraState.branch == com.toast.aurapoints.ability.Branch.SKATER;
	}

	/** An Incandescent gets the heat bar's button there. */
	private static boolean incandescent() {
		return ClientAuraState.aura == AuraType.LIGHT && ClientAuraState.branch == com.toast.aurapoints.ability.Branch.INCANDESCENT;
	}

	/** These two never see the charge bar: something of their own stands in its place. */
	private static boolean sideTaken() {
		return iron() || incandescent();
	}

	private static int cardH() {
		return iron() ? 172 + ROW : 172;
	}

	private int cardW() {
		return Math.min(width - 16, 252);
	}

	@Override
	protected void init() {
		cardW = cardW();
		cardX = width / 2 - cardW / 2;
		cardY = Math.max(4, (height - cardH()) / 2 - 10); // a little high: the hearts row stays free
		if (folded) {
			addRenderableWidget(tip(Button.builder(Component.literal("Show menu (Tab)"), b -> toggleFold()).bounds(width / 2 - 50, 4, 100, BH).build(),
					"The HUD editor's buttons. Tab folds and unfolds them."));
			return;
		}
		addRenderableWidget(tip(Button.builder(Component.literal("-"), b -> toggleFold()).bounds(cardX + cardW - PAD - 14, cardY + 4, 14, 12).build(),
				"Fold the menu away to see the whole HUD (Tab)."));
		int inner = cardW - 2 * PAD, half = (inner - 4) / 2, x0 = cardX + PAD, x1 = x0 + half + 4;

		// presets, 2 x 2
		ClientPresets.Preset[] presets = ClientPresets.Preset.values();
		int y = cardY + 30;
		for (int i = 0; i < presets.length; i++) {
			ClientPresets.Preset preset = presets[i];
			Button b = Button.builder(Component.literal(preset.label), x -> {
				ClientPresets.apply(preset);
				snapStored();
				rebuildWidgets();
			}).bounds(i % 2 == 0 ? x0 : x1, y + (i / 2) * ROW, half, BH).build();
			b.setTooltip(Tooltip.create(Component.literal(preset.tip)));
			addRenderableWidget(b);
		}
		y += ((presets.length + 1) / 2) * ROW + 14;

		// what goes where, and how it looks, 2 columns
		layoutY = y - 10;
		addRenderableWidget(tip(Button.builder(Component.literal("Style: " + pretty(AuraClientConfig.HUD_STYLE.get().name())), b -> {
			AuraClientConfig.HudStyle[] all = AuraClientConfig.HudStyle.values();
			AuraClientConfig.HUD_STYLE.set(all[(AuraClientConfig.HUD_STYLE.get().ordinal() + 1) % all.length]);
			rebuildWidgets();
		}).bounds(x0, y, half, BH).build(), "Clean: floating icons, living mana bar, charge ring. Legacy: the framed panel with the aura's name."));
		addRenderableWidget(tip(Button.builder(Component.literal("Panel: " + pretty(AuraClientConfig.HUD_ANCHOR.get().name())), b -> {
			AuraClientConfig.Anchor[] all = AuraClientConfig.Anchor.values();
			AuraClientConfig.HUD_ANCHOR.set(all[(AuraClientConfig.HUD_ANCHOR.get().ordinal() + 1) % all.length]);
			AuraClientConfig.HUD_OFFSET_X.set(0);
			AuraClientConfig.HUD_OFFSET_Y.set(0);
			rebuildWidgets();
		}).bounds(x1, y, half, BH).build(), "Where the ability panel starts from. Drag it for the fine placing."));
		y += ROW;
		addRenderableWidget(tip(Button.builder(Component.literal("Charge: " + pretty(AuraClientConfig.CHARGE_BAR.get().name())), b -> {
			AuraClientConfig.BarPlace[] all = AuraClientConfig.BarPlace.values();
			AuraClientConfig.CHARGE_BAR.set(all[(AuraClientConfig.CHARGE_BAR.get().ordinal() + 1) % all.length]);
			AuraClientConfig.CHARGE_OFFSET_X.set(0);
			AuraClientConfig.CHARGE_OFFSET_Y.set(0);
			rebuildWidgets();
		}).bounds(x0, y, half, BH).build(), "The charge bar of Fire Bending, Air Bending, Chidori... (the Clean HUD also rings the crosshair)."));
		if (iron()) {
			addRenderableWidget(tip(Button.builder(Component.literal("Shards: " + pretty(AuraClientConfig.SHARD_BAR.get().name())), b -> {
				next(AuraClientConfig.SHARD_BAR, AuraClientConfig.ManaBarPlace.values());
				AuraClientConfig.SHARD_OFFSET_X.set(0);
				AuraClientConfig.SHARD_OFFSET_Y.set(0);
				rebuildWidgets();
			}).bounds(x1, y, half, BH).build(), "Your iron shards: a screen edge, above the hearts, or off."));
			y += ROW;
			addRenderableWidget(tip(Button.builder(Component.literal("Tips: " + pretty(AuraClientConfig.SHARD_TIP.get().name())), b -> {
				next(AuraClientConfig.SHARD_TIP, AuraClientConfig.ShardTip.values());
				rebuildWidgets();
			}).bounds(x0, y, half, BH).build(), "Which way the shards point."));
			addRenderableWidget(tip(Button.builder(Component.literal("Shards in a " + AuraClientConfig.SHARD_LINE.get().name().toLowerCase(java.util.Locale.ROOT)), b -> {
				next(AuraClientConfig.SHARD_LINE, AuraClientConfig.ShardLine.values());
				rebuildWidgets();
			}).bounds(x1, y, half, BH).build(), "Row: side by side. Column: one above the other."));
		} else if (skater()) {
			addRenderableWidget(tip(Button.builder(Component.literal("Speed bar: " + (AuraClientConfig.SPEED_BAR.get() ? "On" : "Off")), b -> {
				AuraClientConfig.SPEED_BAR.set(!AuraClientConfig.SPEED_BAR.get());
				AuraClientConfig.SPEED_OFFSET_X.set(0);
				AuraClientConfig.SPEED_OFFSET_Y.set(0);
				rebuildWidgets();
			}).bounds(x1, y, half, BH).build(), "The arc under the crosshair that shows how fast you skate. Press Tab to fold this menu, then drag the arc."));
		} else if (incandescent()) {
			addRenderableWidget(tip(Button.builder(Component.literal("Heat bar: " + (AuraClientConfig.HEAT_BAR.get() ? "On" : "Off")), b -> {
				AuraClientConfig.HEAT_BAR.set(!AuraClientConfig.HEAT_BAR.get());
				AuraClientConfig.HEAT_OFFSET_X.set(0);
				AuraClientConfig.HEAT_OFFSET_Y.set(0);
				rebuildWidgets();
			}).bounds(x1, y, half, BH).build(), "The bar at the left edge that shows how hot you run, with the fires you caught beside it."));
		} else addRenderableWidget(tip(Button.builder(Component.literal("Mana: " + pretty(AuraClientConfig.MANA_BAR.get().name())), b -> {
			AuraClientConfig.ManaBarPlace[] all = AuraClientConfig.ManaBarPlace.values();
			AuraClientConfig.MANA_BAR.set(all[(AuraClientConfig.MANA_BAR.get().ordinal() + 1) % all.length]);
			AuraClientConfig.MANA_OFFSET_X.set(0);
			AuraClientConfig.MANA_OFFSET_Y.set(0);
			rebuildWidgets();
		}).bounds(x1, y, half, BH).build(), "The Arcane mana bar: a screen edge, above the hearts, or off."));
		y += ROW;
		addRenderableWidget(tip(Button.builder(Component.literal("Preview: " + (HudPreview.enabled ? "On" : "Off")), b -> {
			HudPreview.enabled = !HudPreview.enabled;
			rebuildWidgets();
		}).bounds(x0, y, half, BH).build(), "Runs made-up cooldowns (and mana spends for Arcane) through your real HUD, so you can judge it without a fight. Nothing real is touched."));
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
			AuraClientConfig.SHARD_BAR.set(AuraClientConfig.ManaBarPlace.LEFT);
			AuraClientConfig.SHARD_TIP.set(AuraClientConfig.ShardTip.UP);
			AuraClientConfig.SHARD_LINE.set(AuraClientConfig.ShardLine.ROW);
			AuraClientConfig.SHARD_OFFSET_X.set(0);
			AuraClientConfig.SHARD_OFFSET_Y.set(0);
			AuraClientConfig.SHARD_SCALE.set(1.0);
			AuraClientConfig.SPEED_BAR.set(true);
			AuraClientConfig.SPEED_OFFSET_X.set(0);
			AuraClientConfig.SPEED_OFFSET_Y.set(0);
			AuraClientConfig.SPEED_SCALE.set(1.0);
			AuraClientConfig.HEAT_BAR.set(true);
			AuraClientConfig.HEAT_OFFSET_X.set(0);
			AuraClientConfig.HEAT_OFFSET_Y.set(0);
			AuraClientConfig.HEAT_SCALE.set(1.0);
			AuraClientConfig.STYLE_OFFSET_X.set(0);
			AuraClientConfig.STYLE_OFFSET_Y.set(0);
			AuraClientConfig.STYLE_SCALE.set(1.0);
			rebuildWidgets();
		}).bounds(x1, y, half, BH).build(), "Panel, charge bar, mana bar, shards, speed bar, heat bar and style meter back to where and how big they start. Other options stay."));
		y += ROW + 6;

		// footer
		addRenderableWidget(tip(Button.builder(Component.literal("All settings..."), b -> {
			AuraClientConfig.SPEC.save();
			HudPreview.stop();
			minecraft.setScreen(com.toast.aurapoints.shim.ClientPlatform.get().configScreen(this));
		}).bounds(x0, y, half, BH + 2).build(), "Every client option of the mod, in six sections."));
		addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose()).bounds(x1, y, half, BH + 2).build());
	}

	private int layoutY;

	private void toggleFold() {
		folded = !folded;
		rebuildWidgets();
	}

	@Override
	public boolean keyPressed(int key, int scan, int mods) {
		if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_TAB) {
			toggleFold();
			return true;
		}
		return super.keyPressed(key, scan, mods);
	}

	/** The card behind the buttons: dark glass, an aura-coloured edge and title, section labels, the sizes. */
	private void drawCard(GuiGraphics g) {
		if (folded) return;
		int rgb = HudColors.of(aura()), x = cardX, y = cardY, w = cardW, h = cardH();
		// rounded by one pixel at the corners
		g.fill(x + 1, y, x + w - 1, y + h, 0xD8101016);
		g.fill(x, y + 1, x + 1, y + h - 1, 0xD8101016);
		g.fill(x + w - 1, y + 1, x + w, y + h - 1, 0xD8101016);
		int edge = 0xFF000000 | HudColors.mix(rgb, 0x000000, 0.25f);
		g.fill(x + 1, y, x + w - 1, y + 1, edge);
		g.fill(x + 1, y + h - 1, x + w - 1, y + h, 0x60000000 | rgb);
		g.fill(x, y + 1, x + 1, y + h - 1, 0x60000000 | rgb);
		g.fill(x + w - 1, y + 1, x + w, y + h - 1, 0x60000000 | rgb);
		// title bar
		g.fillGradient(x + 1, y + 1, x + w - 1, y + 20, 0x50000000 | rgb, 0x00000000 | rgb);
		g.drawString(font, "Aura HUD", x + PAD, y + 6, 0xFF000000 | HudColors.mix(rgb, 0xFFFFFF, 0.55f), true);
		String hint = "drag a part · wheel: size";
		g.drawString(font, hint, x + w - PAD - 18 - font.width(hint), y + 6, 0xFF8A8A96, false);
		// section labels
		int label = 0xFF000000 | HudColors.mix(rgb, 0xFFFFFF, 0.35f);
		g.drawString(font, "Presets", x + PAD, y + 20, label, false);
		g.drawString(font, "Layout", x + PAD, layoutY, label, false);
		// sizes, under the footer
		String sizes = "Panel " + Math.round(HudLayout.scale() * 100) + "%  ·  Charge " + Math.round(AuraClientConfig.CHARGE_SCALE.get() * 100)
				+ "%  ·  " + (iron() ? "Shards " + Math.round(HudLayout.shardScale() * 100) : skater() ? "Speed bar " + Math.round(HudLayout.speedScale() * 100) : incandescent() ? "Heat bar " + Math.round(HudLayout.heatScale() * 100) : "Mana " + Math.round(HudLayout.manaScale() * 100)) + "%";
		g.drawCenteredString(font, sizes, x + w / 2, y + h - 12, 0xFF8A8A96);
	}

	private static Button tip(Button b, String text) {
		b.setTooltip(Tooltip.create(Component.literal(text)));
		return b;
	}

	private static <E extends Enum<E>> void next(com.toast.aurapoints.shim.neoforge.common.ModConfigSpec.EnumValue<E> option, E[] all) {
		option.set(all[(option.get().ordinal() + 1) % all.length]);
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
		// with an aura: no veil at all, the card has its own background (5.85.2)
		if (ClientAuraState.aura == null) super.renderBackground(g, mouseX, mouseY, partialTick);
		if (dragging == Part.NONE) drawCard(g);
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
		long now = System.currentTimeMillis();
		boolean live = ClientAuraState.aura != null;
		if (live) HudPreview.tick(ClientAuraHud.shownAbilities(ClientAuraState.aura), now);
		boolean showMenu = dragging == Part.NONE;
		for (var c : children()) if (c instanceof net.minecraft.client.gui.components.AbstractWidget w) w.visible = showMenu;
		super.render(g, mouseX, mouseY, partialTick); // background + card (renderBackground), then the buttons
		int rgb = HudColors.of(aura());

		// the panel: the real one draws under this screen when you have an aura, else a still sample
		int[] p = panelRect();
		if (!live) drawSample(g, p, rgb);
		outline(g, p, inside(p, mouseX, mouseY) || dragging == Part.PANEL);

		// the charge bar, half full (it only shows in a fight; never for an Ironbound, whose shards sit there)
		if (!sideTaken()) {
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
		}

		// the mana bar (Mage): the live one draws under this screen
		if (manaShown()) {
			int[] m = manaRect();
			outline(g, m, inside(m, mouseX, mouseY) || dragging == Part.MANA);
			if (inside(m, mouseX, mouseY) && dragging == Part.NONE) g.renderTooltip(font, Component.literal("Mana bar (Arcane)"), mouseX, mouseY);
		}

		// the shards (Ironbound): the live ones draw under this screen, a sample when there are none
		if (IronHud.on()) {
			int[] sh = shardRect();
			outline(g, sh, inside(sh, mouseX, mouseY) || dragging == Part.SHARDS);
			if (inside(sh, mouseX, mouseY) && dragging == Part.NONE) g.renderTooltip(font, Component.literal("Iron shards"), mouseX, mouseY);
		}

		// the heat bar (Incandescent): drawn under this screen, as a sample while you are cold
		if (HeatHud.on()) {
			int[] he = heatRect();
			outline(g, he, inside(he, mouseX, mouseY) || dragging == Part.HEAT);
			if (inside(he, mouseX, mouseY) && dragging == Part.NONE) g.renderTooltip(font, Component.literal("Heat bar"), mouseX, mouseY);
		}

		// the speed bar (Skater): drawn under this screen, as a sample when you don't skate
		if (speedShown()) {
			int[] sp = speedRect();
			outline(g, sp, inside(sp, mouseX, mouseY) || dragging == Part.SPEED);
			if (inside(sp, mouseX, mouseY) && dragging == Part.NONE) g.renderTooltip(font, Component.literal("Speed bar"), mouseX, mouseY);
		}

		// the style meter, in a made-up fight
		if (StyleMeter.on()) {
			int[] st = styleRect();
			StyleMeter.sample(g, font, st[0], st[1], now);
			outline(g, st, inside(st, mouseX, mouseY) || dragging == Part.STYLE);
			if (inside(st, mouseX, mouseY) && dragging == Part.NONE) g.renderTooltip(font, Component.literal("Style meter"), mouseX, mouseY);
		}

		// the army badge (Summoner)
		if (armyShown()) {
			int[] a = armyRect();
			SummonFx.badgeNow(g, font, a[0], a[1]);
			outline(g, a, inside(a, mouseX, mouseY) || dragging == Part.ARMY);
			if (inside(a, mouseX, mouseY) && dragging == Part.NONE) g.renderTooltip(font, Component.literal("Army badge (Summoner)"), mouseX, mouseY);
		}
	}

	/** {x, y, w, h} of the room for a full set of shards. */
	private int[] shardRect() {
		float[] at = HudLayout.shards(width, height, IronHud.room());
		int[] size = HudLayout.shardSize(IronHud.room());
		float s = HudLayout.shardScale();
		return new int[]{Math.round(at[0]), Math.round(at[1]), Math.round(size[0] * s), Math.round(size[1] * s)};
	}

	/** The menu card lies over the middle of the screen, so the bar there can only be taken while it is folded away. */
	private static boolean speedShown() {
		return SpeedHud.on() && folded;
	}

	private int[] heatRect() {
		float[] at = HudLayout.heat(width, height);
		float s = HudLayout.heatScale();
		return new int[]{Math.round(at[0]), Math.round(at[1]), Math.round(HeatHud.W * s), Math.round(HeatHud.H * s)};
	}

	private int[] speedRect() {
		float[] at = HudLayout.speed(width, height);
		float s = HudLayout.speedScale();
		return new int[]{Math.round(at[0]), Math.round(at[1]), Math.round(SpeedHud.W * s), Math.round(SpeedHud.H * s)};
	}

	private int[] styleRect() {
		int[] at = HudLayout.style(width, height);
		float s = HudLayout.styleScale();
		return new int[]{at[0], at[1], Math.round(StyleMeter.W * s), Math.round(StyleMeter.H * s)};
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
		int[] am = armyRect(), st = styleRect(), sh = shardRect(), sp = speedRect(), he = heatRect();
		Part part = HeatHud.on() && inside(he, x, y) ? Part.HEAT : speedShown() && inside(sp, x, y) ? Part.SPEED : IronHud.on() && inside(sh, x, y) ? Part.SHARDS : StyleMeter.on() && inside(st, x, y) ? Part.STYLE : armyShown() && inside(am, x, y) ? Part.ARMY : manaShown() && inside(m, x, y) ? Part.MANA : !sideTaken() && inside(b, x, y) ? Part.BAR : inside(p, x, y) ? Part.PANEL : Part.NONE;
		if (part == Part.NONE) return false;
		int[] r = part == Part.HEAT ? he : part == Part.SPEED ? sp : part == Part.SHARDS ? sh : part == Part.STYLE ? st : part == Part.ARMY ? am : part == Part.MANA ? m : part == Part.BAR ? b : p;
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
		if (dragging == Part.STYLE) {
			int[] base = HudLayout.styleBase(width, height);
			AuraClientConfig.STYLE_OFFSET_X.set((int) Math.round(x - grabX) - base[0]);
			AuraClientConfig.STYLE_OFFSET_Y.set((int) Math.round(y - grabY) - base[1]);
			return true;
		}
		if (dragging == Part.ARMY) {
			int[] base = HudLayout.armyBase(width, height);
			AuraClientConfig.ARMY_OFFSET_X.set((int) Math.round(x - grabX) - base[0]);
			AuraClientConfig.ARMY_OFFSET_Y.set((int) Math.round(y - grabY) - base[1]);
			return true;
		}
		if (dragging == Part.SHARDS) {
			float[] base = HudLayout.shardBase(width, height, IronHud.room());
			AuraClientConfig.SHARD_OFFSET_X.set((int) Math.round(x - grabX - base[0]));
			AuraClientConfig.SHARD_OFFSET_Y.set((int) Math.round(y - grabY - base[1]));
			return true;
		}
		if (dragging == Part.HEAT) {
			float[] base = HudLayout.heatBase(width, height);
			AuraClientConfig.HEAT_OFFSET_X.set((int) Math.round(x - grabX - base[0]));
			AuraClientConfig.HEAT_OFFSET_Y.set((int) Math.round(y - grabY - base[1]));
			return true;
		}
		if (dragging == Part.SPEED) {
			float[] base = HudLayout.speedBase(width, height);
			AuraClientConfig.SPEED_OFFSET_X.set((int) Math.round(x - grabX - base[0]));
			AuraClientConfig.SPEED_OFFSET_Y.set((int) Math.round(y - grabY - base[1]));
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
		if (IronHud.on()) {
			float[] shard = HudLayout.shards(width, height, IronHud.room()), shardBase = HudLayout.shardBase(width, height, IronHud.room());
			AuraClientConfig.SHARD_OFFSET_X.set(Math.round(shard[0] - shardBase[0]));
			AuraClientConfig.SHARD_OFFSET_Y.set(Math.round(shard[1] - shardBase[1]));
		}
		if (HeatHud.on()) {
			float[] heat = HudLayout.heat(width, height), heatBase = HudLayout.heatBase(width, height);
			AuraClientConfig.HEAT_OFFSET_X.set(Math.round(heat[0] - heatBase[0]));
			AuraClientConfig.HEAT_OFFSET_Y.set(Math.round(heat[1] - heatBase[1]));
		}
		if (SpeedHud.on()) {
			float[] speed = HudLayout.speed(width, height), speedBase = HudLayout.speedBase(width, height);
			AuraClientConfig.SPEED_OFFSET_X.set(Math.round(speed[0] - speedBase[0]));
			AuraClientConfig.SPEED_OFFSET_Y.set(Math.round(speed[1] - speedBase[1]));
		}
		int[] army = HudLayout.army(width, height), armyBase = HudLayout.armyBase(width, height);
		AuraClientConfig.ARMY_OFFSET_X.set(army[0] - armyBase[0]);
		AuraClientConfig.ARMY_OFFSET_Y.set(army[1] - armyBase[1]);
		int[] style = HudLayout.style(width, height), styleBase = HudLayout.styleBase(width, height);
		AuraClientConfig.STYLE_OFFSET_X.set(style[0] - styleBase[0]);
		AuraClientConfig.STYLE_OFFSET_Y.set(style[1] - styleBase[1]);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		double step = scrollY > 0 ? 0.05 : -0.05;
		if (manaShown() && inside(manaRect(), x, y)) {
			AuraClientConfig.MANA_SCALE.set(clamp(AuraClientConfig.MANA_SCALE.get() + step));
			snapStored();
			return true;
		}
		if (IronHud.on() && inside(shardRect(), x, y)) {
			AuraClientConfig.SHARD_SCALE.set(clamp(AuraClientConfig.SHARD_SCALE.get() + step));
			snapStored();
			return true;
		}
		if (HeatHud.on() && inside(heatRect(), x, y)) {
			AuraClientConfig.HEAT_SCALE.set(clamp(AuraClientConfig.HEAT_SCALE.get() + step));
			snapStored();
			return true;
		}
		if (speedShown() && inside(speedRect(), x, y)) {
			AuraClientConfig.SPEED_SCALE.set(clamp(AuraClientConfig.SPEED_SCALE.get() + step));
			snapStored();
			return true;
		}
		if (StyleMeter.on() && inside(styleRect(), x, y)) {
			AuraClientConfig.STYLE_SCALE.set(clamp(AuraClientConfig.STYLE_SCALE.get() + step));
			snapStored();
			return true;
		}
		if (!sideTaken() && inside(barRect(), x, y)) {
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
