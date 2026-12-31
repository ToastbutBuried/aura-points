package com.toast.aurapoints.classes.kits;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/** The silly things in everybody's pockets. Only pictures: the item is what the client draws, nobody ever gets one. Saved by name. */
public enum GoblinTrinket {
	/** Drawn out of little blocks, vanilla has no rubber duck. */
	DUCK("Rubber Duck", Items.YELLOW_CONCRETE),
	CROWN("Paper Crown", Items.GOLDEN_HELMET), FISH("Pocket Fish", Items.TROPICAL_FISH), BOOT("Left Boot", Items.LEATHER_BOOTS), SPOON("Lucky Spoon", Items.IRON_SHOVEL),
	COOKIE("Emergency Cookie", Items.COOKIE), LETTER("Love Letter", Items.PAPER), BELL("Jingle Bell", Items.BELL), CLOCK("Broken Watch", Items.CLOCK),
	ROCK("Pet Rock", Items.COBBLESTONE), CARROT("Fancy Carrot", Items.GOLDEN_CARROT), BONE("Funny Bone", Items.BONE), EGG("Suspicious Egg", Items.TURTLE_EGG), KEY("Key to Nothing", Items.TRIPWIRE_HOOK);

	public final String label;
	public final Item item;

	GoblinTrinket(String label, Item item) {
		this.label = label;
		this.item = item;
	}

	private static final GoblinTrinket[] ALL = values();

	public static GoblinTrinket of(int i) {
		return i < 0 || i >= ALL.length ? null : ALL[i];
	}

	static GoblinTrinket of(String name) {
		for (GoblinTrinket t : ALL) if (t.name().equals(name)) return t;
		return DUCK;
	}

	static GoblinTrinket other(net.minecraft.util.RandomSource r, GoblinTrinket not) {
		GoblinTrinket t = ALL[r.nextInt(ALL.length)];
		return t == not ? ALL[(t.ordinal() + 1) % ALL.length] : t;
	}
}
