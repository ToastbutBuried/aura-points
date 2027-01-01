package com.toast.aurapoints.item;

import com.toast.aurapoints.AuraPoints;
import com.toast.aurapoints.ability.AuraAbilities.Ability;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomModelData;

import java.util.List;

/**
 * Icons drawn by the ability_icon item (models/item/ability_icon.json), safe on both sides: the HUD's ability icons
 * (custom_model_data = position in ORDER + 1, 1..) and the Balance Tome's section icons (5.69.0, TOME_BASE + position
 * in TOME). Only ever append to either list: the numbers are baked into the model. Old clients without a model for a
 * number show the last ability icon instead.
 */
public final class Icons {
	private Icons() {
	}

	/** The ability icons, in model order. */
	public static final List<Ability> ORDER = List.of(
			Ability.ECLIPSE,
			Ability.TIDAL_ASCENSION,
			Ability.PHOENIX,
			Ability.TEMPEST,
			Ability.PERMAFROST,
			Ability.OVERGROWTH,
			Ability.JUDGEMENT,
			Ability.TECTONIC_RIFT,
			Ability.PILLAR_LIFT,
			Ability.BOULDER_TOSS,
			Ability.QUAKE,
			Ability.SUNBURST,
			Ability.RADIANT_PULSE,
			Ability.SOLAR_FLASH,
			Ability.PRISM_BEAM,
			Ability.BLOOD_MOON,
			Ability.HEMORRHAGE,
			Ability.BLOOD_TETHER,
			Ability.CRIMSON_SACRIFICE,
			Ability.SINGULARITY,
			Ability.VOID_PULL,
			Ability.RIFT_STEP,
			Ability.NULL_ORB,
			Ability.SHOCKWAVE,
			Ability.HEALING_TIDE,
			Ability.ABYSSAL_BUBBLE,
			Ability.VANISH,
			Ability.DASH,
			Ability.FIREBALL,
			Ability.HEAT_WAVE,
			Ability.FIRE_BENDING,
			Ability.DOUBLE_JUMP,
			Ability.SUPER_WIND_CHARGE,
			Ability.ICE_SPIKE,
			Ability.VINE_HOOK,
			Ability.ENTANGLEMENT,
			Ability.VERDANT_VIPER,
			Ability.ICE_SHELL,
			Ability.THUNDERBOLT,
			Ability.CHIDORI,
			Ability.SONIC_BLOSSOM,
			Ability.LISTENING_TREE,
			Ability.ABYSSAL_GRASP,
			// index 43 = custom_model_data 44 is Wind's Dash (WIND_DASH_ICON): a placeholder keeps the numbers after it free
			Ability.DASH,
			Ability.ARCANE_BOLT,
			Ability.ARCANE_BARRIER,
			Ability.ARCANE_ORB,
			Ability.LAST_PRISM,
			Ability.ARCANE_RAY,
			// 5.72.0 Healer (Mage branch): custom_model_data 50-54
			Ability.MENDING_BOLT,
			Ability.PURIFY,
			Ability.SPIRIT_TETHER,
			Ability.BLOOM_ORB,
			Ability.SANCTUM,
			// 5.78.0 Chronomancer (Mage branch): custom_model_data 55-59
			Ability.CHRONO_BOLT,
			Ability.TIME_SKIP,
			Ability.DELAY,
			Ability.TEMPO_FIELD,
			Ability.STOPPED_CLOCK,
			// 5.79.0 Warden (Mage branch): custom_model_data 60-64
			Ability.RUNE_WHIP,
			Ability.WAR_CRY,
			Ability.RUNE_WALL,
			Ability.RUNE_BOULDER,
			Ability.AEGIS,
			// 5.81.0 Black Mage (Mage branch): custom_model_data 65-69
			Ability.HEX_BOLT,
			Ability.NO_CLIP,
			Ability.CHEAT_DEATH,
			Ability.THEFT,
			Ability.FORBIDDEN_RITE,
			// 5.82.0 Elementalist (Mage branch): custom_model_data 70-74
			Ability.ELEMENT_BOLT,
			Ability.PAGE_TURN,
			Ability.KEEP,
			Ability.CONJURE,
			Ability.WILD_ROLL,
			// 5.84.0 Summoner
			Ability.POUNCE,
			Ability.BONE_WARD,
			Ability.RAISE,
			Ability.SOUL_RITUAL,
			Ability.SOUL_BOLT,
			// 5.89.0 Blood Mage (Mage branch): custom_model_data 80-84
			Ability.BLOOD_BOIL,
			Ability.BLOOD_WARD,
			Ability.BLOOD_PACT,
			Ability.BORROWED_TIME,
			Ability.BLOOD_LANCE,
			// 5.94.0 Ironbound (Earth branch): custom_model_data 85-88
			Ability.METAL_CABLE,
			Ability.SHARD_VOLLEY,
			Ability.IRON_GRIP,
			Ability.THOUSAND_BLADES,
			// 5.97.0 Skater (Frost branch): custom_model_data 89-91
			Ability.GLIDE,
			Ability.SKATE_SLASH,
			Ability.SLICK,
			// its Ultimate: 92
			Ability.AVALANCHE,
			// Fate: 93-95
			Ability.DRAW, Ability.SLEEVE, Ability.PICK_A_CARD,
			// its Ultimate: 96
			Ability.HOUSE_RULES,
			// Incandescent (Light branch): 97-99, its Ultimate 100
			Ability.KINDLE, Ability.CALL_FIRE, Ability.STREAK, Ability.NOTHING_BUT_LIGHT,
			// Sand: 101-103
			Ability.SAND_SLIP, Ability.SAND_BLAST, Ability.SAND_WALL,
			// its Ultimate: 104
			Ability.SANDSTORM,
			// Flash (Thunder branch): 105-107, its Ultimate 108
			Ability.MARKED_KNIFE, Ability.FLASH, Ability.DIVERT, Ability.EVERYWHERE_AT_ONCE,
			// Spore (Verdant branch): 109-111, its Ultimate 112
			Ability.PUFFBALL, Ability.HIJACK, Ability.TRAP_CAP, Ability.SHROOM_TITAN,
			// Trigger (Fire branch), one block of four: 113-115, its Ultimate 116
			Ability.PRIME, Ability.CLICK, Ability.SEEKER, Ability.ONE_MORE_TIME,
			// Spirit: 117-119, its Ultimate 120
			Ability.LEAVE_BODY, Ability.SOUL_PUNCH, Ability.LAST_KILL, Ability.WILD_HUNT,
			// Redstone: 121-123, its Ultimate 124
			Ability.KICK_OFF, Ability.PISTON_FIST, Ability.VOLLEY, Ability.LAST_STOP,
			// Gravity: 125-127, its Ultimate 128
			Ability.SHIFT, Ability.WRONG_WAY, Ability.MOON, Ability.RE_ENTRY);

	/** Wind's Dash (5.46.0): its own model number after the ability icons' placeholder at 44. */
	public static final int WIND_DASH = 44;

	/** The Tome's section icons start at this custom_model_data. */
	public static final int TOME_BASE = 1001;

	/** Tome icon names (textures/item/tome_icon/NAME.png), in model order: TOME_BASE + index. */
	public static final List<String> TOME = List.of("fire", "water", "blood", "shadow", "wind", "thunder", "frost", "verdant", "earth", "light",
			"resonance", "mage", "void", "general", "handhelds", "ultimates", "reactions", "combos", "arena", "weather", "touched", "weekly",
			"chains", "search", "rifts", "shrines", "relics", "mastery", "loadouts", "branches",
			"redstone", "fate", "sand", "spirit", "gravity", "classes");

	/** The ability's HUD icon, or EMPTY if it has none (passives). */
	public static ItemStack ability(Ability ability) {
		int n = ORDER.indexOf(ability);
		return n < 0 ? ItemStack.EMPTY : stack(n + 1);
	}

	/**
	 * The ability's icon in a server menu (Aura Book, Balance Tome): BOOK_BASE + its HUD number. The client shows a
	 * plain book, or with the client option "Book & Tome icons: REWORKED" the HUD icon (models/item/ability_icon.json,
	 * item property aurapoints:reworked). EMPTY if it has none.
	 */
	public static ItemStack bookAbility(Ability ability) {
		int n = ORDER.indexOf(ability);
		return n < 0 ? ItemStack.EMPTY : stack(BOOK_BASE + n + 1);
	}

	/** The books' ability icons: BOOK_BASE + the HUD's custom_model_data. */
	public static final int BOOK_BASE = 2000;

	/** The model property: 1 = draw the reworked icons in menus, 0 = vanilla items (the default). */
	public static final net.minecraft.resources.ResourceLocation REWORKED = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("aurapoints", "reworked");

	public static boolean hasIcon(Ability ability) {
		return ORDER.contains(ability);
	}

	/**
	 * A section icon by name ("fire", "rifts" ...; the gear for an unknown name). The client draws a vanilla item for it
	 * (blaze powder for fire ...), or the drawn icon with "Book & Tome icons: REWORKED".
	 */
	public static ItemStack tome(String name) {
		int n = TOME.indexOf(name);
		return stack(TOME_BASE + (n < 0 ? TOME.indexOf("general") : n));
	}

	public static ItemStack stack(int modelData) {
		ItemStack stack = new ItemStack(AuraPoints.ABILITY_ICON.get());
		stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(modelData));
		return stack;
	}
}
