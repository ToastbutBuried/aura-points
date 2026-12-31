package com.toast.aurapoints.classes.kits;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.ItemLore;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** /class: pick one. A plain chest menu, so nothing new to register; its items can only be looked at. */
final class ClassMenu extends ChestMenu {
	private static final int WHITE = 0xFFFFFF, GREY = 0xA9B0BC, GREEN = 0x7BD389, GOLD = 0xFFC83D, DARK = 0x707682;

	private final ServerPlayer player;
	private final SimpleContainer box;
	private final Map<Integer, Runnable> clicks = new HashMap<>();
	private int pressed = -100;

	private ClassMenu(int id, Inventory inv, SimpleContainer box, ServerPlayer p) {
		super(MenuType.GENERIC_9x3, id, inv, box, 3);
		this.player = p;
		this.box = box;
		fill();
	}

	static void open(ServerPlayer p) {
		p.openMenu(new SimpleMenuProvider((id, inv, who) -> new ClassMenu(id, inv, new SimpleContainer(27), p), Component.literal("Your class")));
	}

	private void fill() {
		box.clearContent();
		clicks.clear();
		PlayerClass mine = Classes.of(player);
		int[] at = {10, 11, 12, 14, 15, 16};
		for (PlayerClass c : PlayerClass.values()) {
			int level = Classes.level(player, c);
			List<Component> lore = new ArrayList<>();
			lore.add(line(c.blurb, GREY));
			lore.add(line("Needs: " + c.needs, GREY));
			lore.add(Component.empty());
			for (String m : c.kit.get().moves()) {
				String[] a = m.split("\\|");
				int from = Integer.parseInt(a[2]);
				lore.add(from > level ? line("Level " + from + ": " + a[1], DARK) : line(a[0], GOLD).copy().append(line("  " + a[1], WHITE)));
			}
			PlayerClass.Feat f = Classes.next(player, c);
			lore.add(Component.empty());
			lore.add(line("Level " + level + (f == null ? ", all learned" : ""), GREEN));
			// on a line of its own: together they were wider than the screen at a big GUI scale
			if (f != null) lore.add(line((f.goal() > 1 ? Classes.have(player, c) + "/" + f.goal() + "  " : "") + f.text(), WHITE));
			lore.add(line(c == mine ? "This is you" : "Click to pick", c == mine ? GREEN : WHITE));
			ItemStack s = icon(c.icon, c.label, c.color, lore);
			if (c == mine) s.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
			put(at[c.ordinal()], s, c == mine ? null : () -> choose(c));
		}
		// Field Cook: the recipe book
		if (mine == PlayerClass.COOK) {
			List<Component> lines = new ArrayList<>();
			for (String x : Cook.book(player)) {
				String[] a = x.split("\\|", 2);
				lines.add(a[1].isEmpty() ? line(a[0], DARK) : line(a[0], GOLD).copy().append(line("  " + a[1], GREY)));
			}
			put(24, icon(Items.WRITTEN_BOOK, "Recipe book", PlayerClass.COOK.color, lines), null);
		}
		if (mine != null) put(22, icon(Items.BARRIER, "No class", GREY, List.of(line("Put it down. Levels stay.", GREY))), () -> choose(null));
		// Loot Goblin: the list, and everybody's own switch
		List<Component> rich = new ArrayList<>();
		for (String s : GoblinPockets.richest(player.server)) rich.add(line(s, WHITE));
		if (rich.isEmpty()) rich.add(line("Nobody has stolen anything yet", GREY));
		put(26, icon(Items.GOLD_NUGGET, "Richest goblins", 0xA6D65C, rich), null);
		boolean closed = GoblinPockets.closed(player);
		put(18, icon(closed ? Items.STRING : Items.LEATHER, closed ? "Pockets closed" : "Pockets open", closed ? GREY : 0xA6D65C,
				List.of(line(closed ? "Nobody can steal your trinket, and you cannot steal" : "Goblins can steal your trinket (a joke, never an item)", GREY), line(closed ? "Click to open" : "Click to close", WHITE))), () -> {
			GoblinPockets.pockets(player, closed);
			fill();
		});
		broadcastChanges();
	}

	private void choose(PlayerClass c) {
		String no = Classes.locked(player);
		if (no != null) {
			player.displayClientMessage(line(no, 0xFF6B5E), true);
			player.sendSystemMessage(line(no, 0xFF6B5E));
		} else Classes.pick(player, c);
		player.closeContainer();
	}

	private void put(int slot, ItemStack s, Runnable click) {
		box.setItem(slot, s);
		if (click != null) clicks.put(slot, click);
	}

	private static Component line(String s, int rgb) {
		return Component.literal(s).withStyle(st -> st.withColor(rgb).withItalic(false));
	}

	private static ItemStack icon(Item item, String name, int rgb, List<Component> lore) {
		ItemStack s = new ItemStack(item);
		s.set(DataComponents.CUSTOM_NAME, line(name, rgb).copy().withStyle(st -> st.withBold(true)));
		s.set(DataComponents.LORE, new ItemLore(lore));
		s.set(DataComponents.HIDE_ADDITIONAL_TOOLTIP, net.minecraft.util.Unit.INSTANCE);
		// taken away, armour would show its own values
		s.set(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY.withTooltip(false));
		CustomData.update(DataComponents.CUSTOM_DATA, s, t -> t.putBoolean("aurapoints_class_menu", true));
		return s;
	}

	@Override
	public void clicked(int slot, int button, ClickType type, Player who) {
		int now = player.server.getTickCount();
		Runnable r = clicks.get(slot);
		if (r != null && type != ClickType.PICKUP_ALL && now - pressed > 3) {
			pressed = now;
			r.run();
		}
		sendAllDataToRemote();
	}

	@Override
	public ItemStack quickMoveStack(Player p, int i) {
		return ItemStack.EMPTY;
	}

	@Override
	public boolean stillValid(Player p) {
		return true;
	}
}
