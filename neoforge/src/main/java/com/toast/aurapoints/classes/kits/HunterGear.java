package com.toast.aurapoints.classes.kits;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.level.Level;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** What counts as a hunter's weapon, and whether an item has a right click of its own. Both sides. */
public final class HunterGear {
	private HunterGear() {
	}

	private static final Map<Class<?>, Boolean> OWN = new ConcurrentHashMap<>();

	/** Does this kind of item do something of its own on a right click (Mjolnir, a shield, a pearl ...)? */
	public static boolean ownUse(Item item) {
		return OWN.computeIfAbsent(item.getClass(), c -> {
			for (Class<?> k = c; k != null && k != Item.class; k = k.getSuperclass()) {
				try {
					k.getDeclaredMethod("use", Level.class, Player.class, InteractionHand.class);
					return true;
				} catch (NoSuchMethodException ignored) {
					// not here
				} catch (LinkageError | RuntimeException e) {
					return true;
				}
			}
			return false;
		});
	}

	/** Would a right click into the air use this item? Then the click is its own. */
	public static boolean acts(Player p, ItemStack s) {
		if (s.isEmpty()) return false;
		var food = s.getFoodProperties(p);
		return food != null && p.canEat(food.canAlwaysEat()) || ownUse(s.getItem());
	}

	/** Aura Points' weapons have their own clicks and keys: none of them is ours. */
	private static boolean plain(ItemStack s) {
		return !s.isEmpty() && !BuiltInRegistries.ITEM.getKey(s.getItem()).getNamespace().equals("aurapoints");
	}

	public static boolean axe(ItemStack s) {
		return plain(s) && (s.getItem() instanceof AxeItem || s.is(ItemTags.AXES)) && !ownUse(s.getItem());
	}

	/** Axe or sword: what can be sharpened. */
	public static boolean blade(ItemStack s) {
		return axe(s) || plain(s) && (s.getItem() instanceof SwordItem || s.is(ItemTags.SWORDS)) && !ownUse(s.getItem());
	}

	public static boolean bow(ItemStack s) {
		return plain(s) && s.getItem() instanceof ProjectileWeaponItem;
	}

	/** Ticks until a bow is fully drawn. */
	public static final int DRAWN = 20;

	/** A bow that is drawn and let go. A crossbow is not: it is loaded long before it shoots. */
	public static boolean longbow(ItemStack s) {
		return bow(s) && s.getItem() instanceof BowItem;
	}

	public static boolean any(ItemStack s) {
		return blade(s) || bow(s);
	}
}
