package com.toast.aurapoints.classes.kits;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import java.util.List;
import java.util.function.Supplier;

/**
 * The classes: how you fight, next to the aura (your power). One at a time or none. Sent as its ordinal, saved by name.
 * Level 1 has the basic moves; each feat done in play opens the next level. No levels for damage.
 */
public enum PlayerClass {
	BULWARK("Bulwark", 0x8FB4E8, Items.SHIELD, "Nobody touches your friends while you stand.", "A shield, in either hand", Bulwark::new, Bulwark.FEATS),
	FREERUNNER("Freerunner", 0x7BE0B0, Items.LEATHER_BOOTS, "The world is your moveset.", "Nothing. Just run", Freerunner::new, Freerunner.FEATS),
	HUNTER("Monster Hunter", 0xE8A15B, Items.IRON_AXE, "Read the beast, then take it apart.", "An axe, a sword or a bow", Hunter::new, Hunter.FEATS),
	COOK("Field Cook", 0xF2C14E, Items.CAMPFIRE, "They fight better because you fed them.", "Food in your pockets", Cook::new, Cook.FEATS),
	GOBLIN("Loot Goblin", 0xA6D65C, Items.GOLD_NUGGET, "Finders keepers. Finders of your stuff.", "An empty hand and a quiet step", Goblin::new, Goblin.FEATS),
	DUELIST("Duelist", 0xE86A7A, Items.IRON_SWORD, "One clean cut.", "A sword", Duelist::new, Duelist.FEATS);

	/** Something to do once (or {@code goal} times) with this class; done = the next level, which opens {@code opens}. */
	public record Feat(String id, String text, int goal, String opens) {
	}

	public final String label, blurb, needs;
	public final int color;
	public final Item icon;
	public final Supplier<ClassKit> kit;
	/** In order: feats.get(0) leads to level 2, feats.get(1) to level 3. */
	public final List<Feat> feats;

	PlayerClass(String label, int color, Item icon, String blurb, String needs, Supplier<ClassKit> kit, List<Feat> feats) {
		this.label = label;
		this.color = color;
		this.icon = icon;
		this.blurb = blurb;
		this.needs = needs;
		this.kit = kit;
		this.feats = feats;
	}

	private static final PlayerClass[] ALL = values();

	public static PlayerClass of(int i) {
		return i < 0 || i >= ALL.length ? null : ALL[i];
	}

	public static PlayerClass of(String name) {
		for (PlayerClass c : ALL) if (c.name().equalsIgnoreCase(name)) return c;
		return null;
	}
}
