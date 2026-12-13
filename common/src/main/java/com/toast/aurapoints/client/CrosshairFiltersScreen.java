package com.toast.aurapoints.client;

import com.toast.aurapoints.config.AuraClientConfig;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * CLIENT ONLY (5.85.1). What the on-target crosshair colour reacts to (Toast: "choose on what it reacts to"): range,
 * ignore players, ignore friendly mobs (everything not a monster) and an ignore list of mob types. Add a mob by typing
 * (name or id, up to three matches as buttons) or with "the mob you looked at" (the last one under the crosshair before
 * the menu opened). Own pets, party mates and teammates never colour it. Opened from /crosshair > Filters...
 */
public class CrosshairFiltersScreen extends Screen {

	private static final int W = 220, PER_PAGE_ROWS_MIN = 1;
	private final Screen parent;
	private final EntityType<?> looked;
	private EditBox search;
	private final Button[] suggest = new Button[3];
	private final List<EntityType<?>> matches = new ArrayList<>();
	private int page = 0;

	public CrosshairFiltersScreen(Screen parent) {
		super(Component.literal("Crosshair filters"));
		this.parent = parent;
		this.looked = parent instanceof CrosshairColorScreen c ? c.looked() : AimAssist.lastLooked();
	}

	private static final class RangeSlider extends AbstractSliderButton {
		RangeSlider(int x, int y, int w) {
			super(x, y, w, 20, Component.empty(), (AuraClientConfig.AIM_HINT_RANGE.get() - 4) / 60.0);
			updateMessage();
		}

		int current() {
			return Mth.clamp(4 + (int) Math.round(value * 60), 4, 64);
		}

		@Override
		protected void updateMessage() {
			setMessage(Component.literal("Range: " + current() + " blocks"));
		}

		@Override
		protected void applyValue() {
			AuraClientConfig.AIM_HINT_RANGE.set(current());
		}
	}

	private static String id(EntityType<?> t) {
		return BuiltInRegistries.ENTITY_TYPE.getKey(t).toString();
	}

	private static String name(String id) {
		ResourceLocation rl = ResourceLocation.tryParse(id);
		EntityType<?> t = rl == null ? null : BuiltInRegistries.ENTITY_TYPE.getOptional(rl).orElse(null);
		return t == null ? id : t.getDescription().getString();
	}

	/** Mob types (not items, arrows, players...) whose name or id contains the text. */
	private void findMatches(String text) {
		matches.clear();
		String q = text.trim().toLowerCase(Locale.ROOT);
		if (q.isEmpty()) return;
		var ignored = AuraClientConfig.aimIgnoredMobs();
		for (EntityType<?> t : BuiltInRegistries.ENTITY_TYPE) {
			if (t.getCategory() == MobCategory.MISC || t == EntityType.PLAYER || ignored.contains(id(t))) continue;
			String id = id(t), nm = t.getDescription().getString().toLowerCase(Locale.ROOT);
			if (nm.equals(q) || id.equals(q) || BuiltInRegistries.ENTITY_TYPE.getKey(t).getPath().equals(q)) matches.add(0, t);
			else if (nm.contains(q) || id.contains(q)) matches.add(t);
		}
	}

	private void add(EntityType<?> t) {
		var set = AuraClientConfig.aimIgnoredMobs();
		set.add(id(t));
		AuraClientConfig.setAimIgnoredMobs(set);
		rebuildWidgets();
	}

	private void refreshSuggestions() {
		for (int i = 0; i < suggest.length; i++) {
			boolean on = i < matches.size();
			suggest[i].visible = on;
			if (on) suggest[i].setMessage(Component.literal("+ " + matches.get(i).getDescription().getString()));
		}
	}

	@Override
	protected void init() {
		int x = width / 2 - W / 2, y = 20;
		addRenderableWidget(new RangeSlider(x, y, W));
		y += 24;
		addRenderableWidget(Button.builder(toggle("Players", AuraClientConfig.AIM_IGNORE_PLAYERS.get()), b -> {
			AuraClientConfig.AIM_IGNORE_PLAYERS.set(!AuraClientConfig.AIM_IGNORE_PLAYERS.get());
			b.setMessage(toggle("Players", AuraClientConfig.AIM_IGNORE_PLAYERS.get()));
		}).bounds(x, y, W / 2 - 2, 20).tooltip(Tooltip.create(Component.literal("Ignore players: the colour never shows on a player."))).build());
		addRenderableWidget(Button.builder(toggle("Friendly mobs", AuraClientConfig.AIM_IGNORE_FRIENDLY.get()), b -> {
			AuraClientConfig.AIM_IGNORE_FRIENDLY.set(!AuraClientConfig.AIM_IGNORE_FRIENDLY.get());
			b.setMessage(toggle("Friendly mobs", AuraClientConfig.AIM_IGNORE_FRIENDLY.get()));
		}).bounds(x + W / 2 + 2, y, W / 2 - 2, 20).tooltip(Tooltip.create(Component.literal("Ignore friendly mobs: animals, villagers, golems... (everything that is not a monster)."))).build());
		y += 36;

		// ignore list: type a name, or take the mob you looked at
		String keep = search == null ? "" : search.getValue();
		search = new EditBox(font, x, y, W - 50, 18, Component.literal("mob"));
		search.setHint(Component.literal("type a mob to ignore..."));
		search.setValue(keep);
		search.setResponder(t -> {
			findMatches(t);
			refreshSuggestions();
		});
		addRenderableWidget(search);
		addRenderableWidget(Button.builder(Component.literal("Add"), b -> {
			if (!matches.isEmpty()) {
				search.setValue("");
				add(matches.get(0));
			}
		}).bounds(x + W - 46, y - 1, 46, 20).build());
		y += 22;
		for (int i = 0; i < suggest.length; i++) {
			int idx = i;
			suggest[i] = Button.builder(Component.empty(), b -> {
				if (idx < matches.size()) {
					EntityType<?> t = matches.get(idx);
					search.setValue("");
					add(t);
				}
			}).bounds(x + i * (W / 3), y, W / 3 - 2, 16).build();
			addRenderableWidget(suggest[i]);
		}
		findMatches(keep);
		refreshSuggestions();
		y += 20;
		boolean canLook = looked != null && looked != EntityType.PLAYER && !AuraClientConfig.aimIgnoredMobs().contains(id(looked));
		Button look = Button.builder(Component.literal(canLook ? "Ignore the mob you looked at: " + looked.getDescription().getString() : "Ignore the mob you looked at"),
				b -> add(looked)).bounds(x, y, W, 18).build();
		look.active = canLook;
		look.setTooltip(Tooltip.create(Component.literal("Look at a mob, then open /crosshair: it shows up here.")));
		addRenderableWidget(look);
		y += 28;

		// the list, two columns, paged
		List<String> list = new ArrayList<>(AuraClientConfig.aimIgnoredMobs());
		int rows = Math.max(PER_PAGE_ROWS_MIN, (height - 30 - y) / 18), per = rows * 2;
		int pages = Math.max(1, (list.size() + per - 1) / per);
		page = Mth.clamp(page, 0, pages - 1);
		listTop = y;
		for (int i = 0; i < per && page * per + i < list.size(); i++) {
			String id = list.get(page * per + i);
			Button rm = Button.builder(Component.literal("✕ " + name(id)), b -> {
				var set = AuraClientConfig.aimIgnoredMobs();
				set.remove(id);
				AuraClientConfig.setAimIgnoredMobs(set);
				rebuildWidgets();
			}).bounds(x + (i % 2) * (W / 2 + 2), y + (i / 2) * 18, W / 2 - 2, 16).build();
			rm.setTooltip(Tooltip.create(Component.literal(id + "  (click to stop ignoring it)")));
			addRenderableWidget(rm);
		}
		listEmpty = list.isEmpty();
		int by = height - 26;
		if (pages > 1) {
			addRenderableWidget(Button.builder(Component.literal("<"), b -> {
				page = (page + pages - 1) % pages;
				rebuildWidgets();
			}).bounds(x, by, 20, 20).build());
			addRenderableWidget(Button.builder(Component.literal(">"), b -> {
				page = (page + 1) % pages;
				rebuildWidgets();
			}).bounds(x + 24, by, 20, 20).build());
		}
		addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose()).bounds(x + W - 80, by, 80, 20).build());
	}

	private int listTop;
	private boolean listEmpty;

	private static Component toggle(String what, boolean ignored) {
		return Component.literal(what + ": " + (ignored ? "ignored" : "react"));
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
		super.render(g, mouseX, mouseY, partial);
		int x = width / 2 - W / 2;
		g.drawCenteredString(font, title, width / 2, 7, 0xFFFFFF);
		g.drawString(font, "Ignored mobs", x, 20 + 24 + 25, 0xE0E0E0, false);
		if (listEmpty) g.drawString(font, "none yet", x, listTop + 4, 0x808080, false);
	}

	@Override
	public void onClose() {
		AuraClientConfig.SPEC.save();
		minecraft.setScreen(parent);
	}
}
