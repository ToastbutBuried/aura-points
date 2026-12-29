package com.toast.aurapoints.ability;

import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.data.AuraPlayerData;
import com.toast.aurapoints.data.AuraState;
import net.minecraft.ChatFormatting;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/**
 * Aura branches (5.9.0): at Mastery V a player picks one of two branches of the aura they hold. A branch bends
 * the aura's kit (cooldowns, a passive, how an active behaves); it never adds a second aura. The pick is kept
 * per aura (like Mastery), the first pick is free and switching costs {@link AuraConfig#BRANCH_SWITCH_COST} Aura.
 * A player with no branch (or below the Mastery level) plays the base kit exactly as before.
 */
public enum Branch {

	BLUE_FLAME(AuraType.FIRE, "Blue Flame", ChatFormatting.AQUA, "Precision", Items.SOUL_CAMPFIRE,
			() -> List.of(
					"Fireball flies " + Math.round((AuraConfig.FIRE_BLUE_FLAME_FIREBALL_SPEED - 1) * 100) + "% faster and pierces the first target it hits.",
					"Fireball cooldown " + (AuraConfig.FIRE_BLUE_FLAME_FIREBALL_COOLDOWN_TICKS / 20) + "s (was " + (AuraConfig.FIREBALL_COOLDOWN_TICKS / 20) + "s).",
					"Scorch: burning targets take " + Math.round(AuraConfig.SCORCH_BONUS * 100) + "% more damage from you.",
					"Fire Bending shots hit for " + AuraAbilities.fmt(AuraConfig.FIRE_BLUE_FLAME_BENDING_DAMAGE_CLOSE) + " close up, "
							+ AuraAbilities.fmt(AuraConfig.FIRE_BLUE_FLAME_BENDING_DAMAGE_FAR) + " far away.",
					"Price: Heat Wave cooldown " + (AuraConfig.FIRE_BLUE_FLAME_HEAT_WAVE_COOLDOWN_TICKS / 20) + "s (was " + (AuraConfig.HEAT_WAVE_COOLDOWN_TICKS / 20) + "s).")) {
		@Override
		List<AuraAbilities.Ability> adds() {
			return List.of(AuraAbilities.Ability.SCORCH);
		}
	},

	MAGMA(AuraType.FIRE, "Magma", ChatFormatting.GOLD, "Zone control", Items.MAGMA_BLOCK,
			() -> List.of(
					"Fireball hits, Heat Wave and the Inferno Slam leave magma pools that burn and hurt enemies standing in them for "
							+ AuraAbilities.fmt(AuraConfig.FIRE_MAGMA_POOL_TICKS / 20f) + "s.",
					"Standing in your own pool gives you Resistance " + (AuraConfig.FIRE_MAGMA_RESISTANCE_AMPLIFIER + 1) + ".",
					"The pools are fire and heat only: no lava blocks, nothing to clean up.",
					"Price: Fireball cooldown " + (AuraConfig.FIRE_MAGMA_FIREBALL_COOLDOWN_TICKS / 20) + "s (was " + (AuraConfig.FIREBALL_COOLDOWN_TICKS / 20) + "s).")),

	PHANTOM(AuraType.SHADOW, "Phantom", ChatFormatting.LIGHT_PURPLE, "Evasion and tricks", Items.PHANTOM_MEMBRANE,
			() -> List.of(
					"Vanish and Dash cooldowns " + Math.round((1 - AuraConfig.PHANTOM_COOLDOWN_FACTOR) * 100) + "% shorter.",
					"Dash leaves a shadow clone where you started it for " + AuraAbilities.fmt(AuraConfig.PHANTOM_DECOY_TICKS / 20f)
							+ "s: mobs hunting you lose you.",
					"Phantom Step keeps you invisible " + Math.round((AuraConfig.PHANTOM_STEP_INVIS_FACTOR - 1) * 100) + "% longer, Vanish Step "
							+ AuraAbilities.fmt(AuraConfig.PHANTOM_VANISH_STEP_BONUS_TICKS / 20f) + "s longer.")),

	GLACIAL(AuraType.FROST, "Glacial", ChatFormatting.AQUA, "Defensive lockdown", Items.BLUE_ICE,
			() -> List.of(
					"Ice Spike freezes for " + AuraAbilities.fmt(AuraConfig.FROST_GLACIAL_FREEZE_TICKS / 20f) + "s (was " + AuraAbilities.fmt(AuraConfig.ICE_SPIKE_FREEZE_TICKS / 20f)
							+ "s) and its slow lasts " + Math.round((AuraConfig.FROST_GLACIAL_SLOW_FACTOR - 1) * 100) + "% longer.",
					"Ice Shell has " + AuraConfig.FROST_GLACIAL_SHELL_LAYERS + " layers (was " + AuraConfig.ICE_SHELL_LAYERS + ").",
					"Price: the shell rebuilds in " + (AuraConfig.FROST_GLACIAL_SHELL_REBUILD_TICKS / 20) + "s (was " + (AuraConfig.ICE_SHELL_REBUILD_TICKS / 20)
							+ "s) and Shatter needs " + AuraConfig.FROST_GLACIAL_SHATTER_HITS + " hits.")),

	FROSTBITE(AuraType.FROST, "Frostbite", ChatFormatting.DARK_AQUA, "Burst around the combo", Items.PRISMARINE_SHARD,
			() -> List.of(
					"Shatter needs only " + AuraConfig.FROST_BITE_SHATTER_HITS + " hits (was " + AuraConfig.SHATTER_HITS + ").",
					"Brittle: Chilled targets take " + Math.round(AuraConfig.BRITTLE_BONUS * 100) + "% more damage from you.",
					"Price: Ice Shell has " + AuraConfig.FROST_BITE_SHELL_LAYERS + " layers and Ice Spike freezes for "
							+ AuraAbilities.fmt(AuraConfig.FROST_BITE_FREEZE_TICKS / 20f) + "s.")) {
		@Override
		List<AuraAbilities.Ability> adds() {
			return List.of(AuraAbilities.Ability.BRITTLE);
		}
	},

	VENOMWEAVER(AuraType.VERDANT, "Venomweaver", ChatFormatting.GREEN, "Damage over time", Items.SPIDER_EYE,
			() -> List.of(
					"Virulence: poisoned targets take " + Math.round(AuraConfig.VERDANT_VENOM_VIRULENCE_BONUS * 100) + "% more damage from you (was "
							+ Math.round(AuraConfig.VIRULENCE_BONUS * 100) + "%).",
					"Poison stacks: a bite or a trap catch on a poisoned target raises its Poison level by one, up to " + (AuraConfig.VERDANT_VENOM_POISON_MAX_AMPLIFIER + 1) + ".",
					"Price: Verdant Viper cooldown " + (AuraConfig.VERDANT_VENOM_VIPER_COOLDOWN_TICKS / 20) + "s (was " + (AuraConfig.VIPER_COOLDOWN_TICKS / 20) + "s).")),

	GROVE_WARDEN(AuraType.VERDANT, "Grove Warden", ChatFormatting.DARK_GREEN, "Support and trapper", Items.OAK_SAPLING,
			() -> List.of(
					"While Bloom is on and you sneak, friends within " + AuraConfig.VERDANT_GROVE_HEAL_RADIUS + " blocks heal "
							+ AuraAbilities.fmt(AuraConfig.VERDANT_GROVE_HEAL) + " HP a second.",
					"Entanglement traps last " + (AuraConfig.VERDANT_GROVE_TRAP_TICKS / 20) + "s (was " + (AuraConfig.ENTANGLE_TRAP_TICKS / 20) + "s) and the roots need "
							+ AuraConfig.VERDANT_GROVE_MASH_PRESSES + " key presses to break (was " + AuraConfig.ENTANGLE_MASH_PRESSES + ").",
					"Price: no Virulence, and the Viper's poison is level " + (AuraConfig.VERDANT_GROVE_VIPER_POISON_AMPLIFIER + 1) + ".")) {
		@Override
		List<AuraAbilities.Ability> removes() {
			return List.of(AuraAbilities.Ability.VIRULENCE);
		}
	},

	BULWARK(AuraType.EARTH, "Bulwark", ChatFormatting.DARK_GRAY, "Tank", Items.STONE_BRICKS,
			() -> List.of(
					"Stone Skin gives " + AuraAbilities.fmt((float) AuraConfig.EARTH_BULWARK_SKIN_ARMOR) + " armor and " + AuraAbilities.fmt((float) AuraConfig.EARTH_BULWARK_SKIN_TOUGHNESS)
							+ " toughness; Grounded resists " + Math.round(AuraConfig.EARTH_BULWARK_KNOCKBACK_RESISTANCE * 100) + "% knockback and "
							+ Math.round(AuraConfig.EARTH_BULWARK_FALL_REDUCTION * 100) + "% fall damage.",
					"Every enemy your Quake hits gives you " + AuraAbilities.fmt(AuraConfig.EARTH_BULWARK_QUAKE_ABSORB) + " absorption HP for "
							+ (AuraConfig.EARTH_BULWARK_QUAKE_ABSORB_TICKS / 20) + "s (up to " + AuraAbilities.fmt(AuraConfig.EARTH_BULWARK_QUAKE_ABSORB_MAX) + ").",
					"Price: Pillar Lift and Boulder Toss deal " + Math.round((1 - AuraConfig.EARTH_BULWARK_ATTACK_FACTOR) * 100) + "% less.")),

	TECTONIC(AuraType.EARTH, "Tectonic", ChatFormatting.GOLD, "Offense and terrain", Items.DEEPSLATE_BRICKS,
			() -> List.of(
					"Pillar Lift hits for " + AuraAbilities.fmt(AuraConfig.EARTH_TECTONIC_PILLAR_DAMAGE) + " and throws higher; Boulder Toss for "
							+ AuraAbilities.fmt(AuraConfig.EARTH_TECTONIC_BOULDER_DAMAGE) + " (splash " + AuraAbilities.fmt(AuraConfig.EARTH_TECTONIC_BOULDER_SPLASH) + ").",
					"Quake reaches " + AuraAbilities.fmt((float) AuraConfig.EARTH_TECTONIC_QUAKE_RADIUS) + " blocks and hits for " + AuraAbilities.fmt(AuraConfig.EARTH_TECTONIC_QUAKE_DAMAGE) + ".",
					"Price: Stone Skin gives only " + AuraAbilities.fmt((float) AuraConfig.EARTH_TECTONIC_SKIN_ARMOR) + " armor and Grounded resists "
							+ Math.round(AuraConfig.EARTH_TECTONIC_KNOCKBACK_RESISTANCE * 100) + "% knockback.")),

	RADIANT(AuraType.LIGHT, "Radiant", ChatFormatting.YELLOW, "Support", Items.SUNFLOWER,
			() -> List.of(
					"Radiant Pulse heals " + AuraAbilities.fmt(AuraConfig.LIGHT_RADIANT_PULSE_HEAL) + " (was " + AuraAbilities.fmt(AuraConfig.LIGHT_PULSE_HEAL) + ") and Sunburst "
							+ AuraAbilities.fmt(AuraConfig.LIGHT_RADIANT_SUN_HEAL) + " (was " + AuraAbilities.fmt(AuraConfig.LIGHT_SUN_HEAL) + ").",
					"Halo shines on friends within " + AuraConfig.LIGHT_RADIANT_HALO_RADIUS + " blocks: Resistance I, refreshed with every Halo pulse, day or night.",
					"Price: Prism Beam deals " + Math.round((1 - AuraConfig.LIGHT_RADIANT_BEAM_FACTOR) * 100) + "% less, Solar Flash cooldown "
							+ (AuraConfig.LIGHT_RADIANT_FLASH_COOLDOWN_TICKS / 20) + "s (was " + (AuraConfig.LIGHT_FLASH_COOLDOWN_TICKS / 20) + "s).")),

	PRISMATIC(AuraType.LIGHT, "Prismatic", ChatFormatting.GOLD, "Damage", Items.GLOWSTONE,
			() -> List.of(
					"Prism Beam deals " + AuraAbilities.fmt(AuraConfig.LIGHT_PRISM_BEAM_DAMAGE) + " (was " + AuraAbilities.fmt(AuraConfig.LIGHT_BEAM_DAMAGE) + ").",
					"Solar Flash marks what it hits for " + (AuraConfig.LIGHT_PRISM_MARK_TICKS / 20) + "s; the beam on a marked target chains to " + AuraConfig.LIGHT_PRISM_CHAIN_TARGETS
							+ " more enemies within " + AuraAbilities.fmt((float) AuraConfig.LIGHT_PRISM_CHAIN_RADIUS) + " blocks for " + Math.round(AuraConfig.LIGHT_PRISM_CHAIN_FACTOR * 100) + "% damage.",
					"Price: Radiant Pulse heals " + AuraAbilities.fmt(AuraConfig.LIGHT_PRISM_PULSE_HEAL) + " and Halo " + AuraAbilities.fmt(AuraConfig.LIGHT_PRISM_HALO_HEAL) + ".")),

	SANGUINE(AuraType.BLOOD, "Sanguine", ChatFormatting.RED, "Aggressive sustain", Items.REDSTONE,
			() -> List.of(
					"Hemorrhage heals you for " + Math.round(AuraConfig.BLOOD_SANGUINE_HEMO_LIFESTEAL * 100) + "% of its damage and every bleed tick for "
							+ Math.round(AuraConfig.BLOOD_SANGUINE_BLEED_LIFESTEAL * 100) + "% of the bleed damage.",
					"Bloodlust heals " + AuraAbilities.fmt(AuraConfig.BLOOD_SANGUINE_LUST_HEAL) + " per kill (was " + AuraAbilities.fmt(AuraConfig.BLOOD_LUST_HEAL) + "); the Blood bar fills "
							+ Math.round((AuraConfig.BLOOD_SANGUINE_BAR_FACTOR - 1) * 100) + "% faster.",
					"Price: Crimson Sacrifice only multiplies by " + AuraAbilities.fmt((float) AuraConfig.BLOOD_SANGUINE_SACRIFICE_MULTIPLIER) + ", Blood Moon costs "
							+ AuraConfig.BLOOD_SANGUINE_MOON_COST + " of the bar.")),

	SACRIFICIAL(AuraType.BLOOD, "Sacrificial", ChatFormatting.DARK_RED, "High risk, high reward", Items.NETHER_WART,
			() -> List.of(
					"Crimson Sacrifice costs a flat " + AuraAbilities.fmt(AuraConfig.BLOOD_SACRIFICIAL_SACRIFICE_COST) + " HP (the blood bar no longer takes any off) and multiplies your next " + AuraConfig.BLOOD_SACRIFICIAL_SACRIFICE_HITS
							+ " hits by " + AuraAbilities.fmt((float) AuraConfig.BLOOD_SACRIFICIAL_SACRIFICE_MULTIPLIER) + ".",
					"Blood Tether drains " + AuraAbilities.fmt(AuraConfig.BLOOD_SACRIFICIAL_TETHER_DRAIN) + " per pulse but costs you " + AuraAbilities.fmt(AuraConfig.BLOOD_SACRIFICIAL_TETHER_COST)
							+ " and no longer heals you. Blood Moon costs " + AuraConfig.BLOOD_SACRIFICIAL_MOON_COST + " of the bar.",
					"Price: Bloodlust heals " + AuraAbilities.fmt(AuraConfig.BLOOD_SACRIFICIAL_LUST_HEAL) + " and Thin Blood starts at " + Math.round(AuraConfig.BLOOD_SACRIFICIAL_THIN_THRESHOLD * 100) + "% health.")),

	TIDECALLER(AuraType.WATER, "Tidecaller", ChatFormatting.AQUA, "Support", Items.HEART_OF_THE_SEA,
			() -> List.of(
					"Healing Tide regenerates at level " + (AuraConfig.WATER_TIDECALLER_HEALING_AMPLIFIER + 1) + " over " + AuraAbilities.fmt((float) AuraConfig.WATER_TIDECALLER_HEALING_RADIUS)
							+ " blocks and soaks every enemy in range Wet (feeds Freeze and Conduct).",
					"Shockwave throws enemies back " + AuraAbilities.fmt((float) AuraConfig.WATER_TIDECALLER_SHOCKWAVE_KNOCKBACK) + " (was " + AuraAbilities.fmt((float) AuraConfig.SHOCKWAVE_KNOCKBACK) + ").",
					"Price: Iron Skin only " + Math.round(AuraConfig.WATER_TIDECALLER_IRON_SKIN_REDUCTION * 100) + "%, Abyssal Bubble cooldown "
							+ (AuraConfig.WATER_TIDECALLER_BUBBLE_COOLDOWN_TICKS / 20) + "s (was " + (AuraConfig.BUBBLE_COOLDOWN_TICKS / 20) + "s).")),

	LEVIATHAN(AuraType.WATER, "Leviathan", ChatFormatting.DARK_AQUA, "Tank", Items.TRIDENT,
			() -> List.of(
					"Every hit you take adds " + Math.round(AuraConfig.WATER_LEVIATHAN_STACK_BONUS * 100) + "% to Iron Skin, up to " + AuraConfig.WATER_LEVIATHAN_MAX_STACKS
							+ " times; the stacks fade after " + (AuraConfig.WATER_LEVIATHAN_STACK_TICKS / 20) + "s without a hit.",
					"Abyssal Bubble drags enemies in harder.",
					"Price: Healing Tide regenerates at level " + (AuraConfig.WATER_LEVIATHAN_HEALING_AMPLIFIER + 1) + ", Shockwave deals "
							+ Math.round((1 - AuraConfig.WATER_LEVIATHAN_SHOCKWAVE_FACTOR) * 100) + "% less.")),

	SURGE(AuraType.THUNDER, "Surge", ChatFormatting.YELLOW, "High tempo", Items.LIGHTNING_ROD,
			() -> List.of(
					"Thunderbolt cooldown " + (AuraConfig.THUNDER_SURGE_THUNDERBOLT_COOLDOWN_TICKS / 20) + "s (was " + (AuraConfig.THUNDERBOLT_COOLDOWN_TICKS / 20) + "s); Chidori charges in "
							+ AuraAbilities.fmt(AuraConfig.THUNDER_SURGE_CHIDORI_CHARGE_TICKS / 20f) + "s.",
					"Static Charge fires every " + AuraConfig.THUNDER_SURGE_STATIC_HITS + "rd hit (was " + AuraConfig.STATIC_CHARGE_HITS + "th) but arcs to " + AuraConfig.THUNDER_SURGE_STATIC_ARC_TARGETS + " target.",
					"Price: Wrath of Zeus deals " + Math.round((1 - AuraConfig.THUNDER_SURGE_WRATH_FACTOR) * 100) + "% less, Chidori cooldown "
							+ (AuraConfig.THUNDER_SURGE_CHIDORI_COOLDOWN_TICKS / 20) + "s (was " + (AuraConfig.CHIDORI_COOLDOWN_TICKS / 20) + "s).")),

	CONDUCTOR(AuraType.THUNDER, "Conductor", ChatFormatting.GOLD, "Area", Items.COPPER_INGOT,
			() -> List.of(
					"Static Charge arcs to " + AuraConfig.THUNDER_CONDUCTOR_STATIC_ARC_TARGETS + " targets; Thunderbolt's chain reaches " + AuraAbilities.fmt((float) AuraConfig.THUNDER_CONDUCTOR_CHAIN_RADIUS)
							+ " blocks and " + AuraConfig.THUNDER_CONDUCTOR_CHAIN_TARGETS + " targets; Chidori arcs on to " + AuraConfig.THUNDER_CONDUCTOR_CHIDORI_ARC_TARGETS + " enemies.",
					"A Charged target you hurt spreads " + Math.round(AuraConfig.THUNDER_CONDUCTOR_SPREAD_FRACTION * 100) + "% of it to " + AuraConfig.THUNDER_CONDUCTOR_SPREAD_TARGETS
							+ " enemies within " + AuraAbilities.fmt((float) AuraConfig.THUNDER_CONDUCTOR_SPREAD_RADIUS) + " blocks.",
					"Price: Chidori has " + AuraConfig.THUNDER_CONDUCTOR_CHIDORI_CHARGES + " charge and Thunderbolt cooldown is " + (AuraConfig.THUNDER_CONDUCTOR_THUNDERBOLT_COOLDOWN_TICKS / 20) + "s.")),

	SKYRUNNER(AuraType.WIND, "Skyrunner", ChatFormatting.WHITE, "Mobility", Items.FEATHER,
			() -> List.of(
					"Dash and Double Jump have two charges: the first use does not start the cooldown, the second does (the first comes back after the normal cooldown, or when you land).",
					"Gale Rider's bonus lingers " + AuraAbilities.fmt(AuraConfig.WIND_SKYRUNNER_GALE_LINGER_TICKS / 20f) + "s after you stop gliding.",
					"Price: Super Wind Charge cooldown " + (AuraConfig.WIND_SKYRUNNER_WIND_CHARGE_COOLDOWN_TICKS / 20) + "s, Air Bending blast radius " + AuraAbilities.fmt((float) AuraConfig.WIND_SKYRUNNER_BLAST_RADIUS) + ".")),

	CYCLONE(AuraType.WIND, "Cyclone", ChatFormatting.GRAY, "Crowd control", Items.WIND_CHARGE,
			() -> List.of(
					"The Air Bending blast pulls enemies toward its centre instead of throwing them out (you are still thrown).",
					"Firestorm and Storm reactions you trigger hit " + Math.round((AuraConfig.WIND_CYCLONE_STORM_FACTOR - 1) * 100) + "% harder.",
					"Price: Dash cooldown " + (AuraConfig.WIND_CYCLONE_DASH_COOLDOWN_TICKS / 20) + "s (was " + (AuraConfig.DASH_COOLDOWN_TICKS / 20) + "s), Double Jump cooldown "
							+ (AuraConfig.WIND_CYCLONE_DOUBLE_JUMP_COOLDOWN_TICKS / 20) + "s (was " + (AuraConfig.DOUBLE_JUMP_COOLDOWN_TICKS / 20) + "s).")),

	DIRGE(AuraType.RESONANCE, "Dirge", ChatFormatting.LIGHT_PURPLE, "Ranged hunter", Items.NOTE_BLOCK,
			() -> List.of(
					"Sonic Blossom darts deal " + AuraAbilities.fmt(AuraConfig.RESONANCE_DIRGE_DART_DAMAGE) + " (was " + AuraAbilities.fmt(AuraConfig.BLOSSOM_DART_DAMAGE) + ") and deafen: the target is loud for "
							+ AuraAbilities.fmt(AuraConfig.RESONANCE_DIRGE_DEAF_TICKS / 20f) + "s and cannot hide by sneaking.",
					"Price: Listening Tree lasts " + (AuraConfig.RESONANCE_DIRGE_TREE_TICKS / 20) + "s (was " + (AuraConfig.LISTENING_TREE_TICKS / 20) + "s), Abyssal Grasp cooldown "
							+ (AuraConfig.RESONANCE_DIRGE_GRASP_COOLDOWN_TICKS / 20) + "s.")),

	CHORUS(AuraType.RESONANCE, "Chorus", ChatFormatting.DARK_PURPLE, "Plant zone control", Items.JUKEBOX,
			() -> List.of(
					"Listening Tree lasts " + (AuraConfig.RESONANCE_CHORUS_TREE_TICKS / 20) + "s and you can keep " + AuraConfig.RESONANCE_CHORUS_BLOSSOM_MAX + " blossoms (was " + AuraConfig.BLOSSOM_MAX + ").",
					"Echolocation outlines your friends too (same colour as enemies).",
					"Price: darts deal " + AuraAbilities.fmt(AuraConfig.RESONANCE_CHORUS_DART_DAMAGE) + ", Abyssal Grasp cooldown " + (AuraConfig.RESONANCE_CHORUS_GRASP_COOLDOWN_TICKS / 20) + "s.")),

	DARK(AuraType.SHADOW, "Dark", ChatFormatting.DARK_PURPLE, "Pull, rift and null", Items.ENDER_PEARL,
			() -> List.of(
					"Your actives become Void Pull, Rift Step and Null Orb; Dash and Vanish are given up.",
					"Event Horizon and Entropy come with it, and Singularity replaces Eclipse as your Ultimate.",
					"You deal more damage to Light and Wind auras. Bloodrush, Nightstalker and Phantom Step stay.",
					"The three Void actives are yours free when you pick it.")) {
	},
	// 5.72.0: the Mage's first branch, its own kit (ability/Healer)
	HEALER(AuraType.MAGE, "Healer", ChatFormatting.GREEN, "Support", Items.GLISTERING_MELON_SLICE,
			() -> List.of(
					"Your spells become Mending Bolt, Purify, Spirit Tether and Bloom Orb: heals, cleanses and links, all for mana.",
					"Sanctum replaces the Last Prism as your Ultimate. Overflow turns healing past full health into absorption.",
					"Heals on yourself count half; undead take double from every Healer spell. Focus stays.",
					"The new spells are yours free when you pick it.")) {
	},
	// 5.78.0: the Mage's second branch, time control (ability/Chronomancer, ability/TimeScale)
	CHRONOMANCER(AuraType.MAGE, "Chronomancer", ChatFormatting.GOLD, "Control", Items.CLOCK,
			() -> List.of(
					"Your spells become Chrono Bolt, Time Skip, Delay and Tempo Field: slow, stop and bend time, all for mana.",
					"Stopped Clock replaces the Last Prism as your Ultimate. Dilation gives mana back for bolts on slowed targets.",
					"Time Skip makes you fast and everyone else slow, but it strains you: overuse can kill. Focus stays.",
					"The new spells are yours free when you pick it.")) {
	},
	// 5.79.0: the Mage's third branch, the tank (ability/Warden): a rune-chain whip in place of the staff
	WARDEN(AuraType.MAGE, "Warden", ChatFormatting.DARK_AQUA, "Tank", Items.CHAIN,
			() -> List.of(
					"Your staff becomes a rune-chain whip: Rune Whip shackles or drags, War Cry taunts, Rune Wall and Slateskin block, Rune Boulder staggers.",
					"Aegis replaces the Last Prism as your Ultimate: hits on friends near you come to you. Stone Tithe gives mana for damage you block.",
					"Slateskin takes no damage at all but slows you, and you can't cast while it holds. Focus stays.",
					"The new spells are yours free when you pick it.")) {
	},
	// 5.81.0: the Mage's fourth branch, forbidden magic (ability/BlackMage): every spell breaks a rule, Corruption is the price
	BLACK_MAGE(AuraType.MAGE, "Black Mage", ChatFormatting.DARK_PURPLE, "Forbidden", Items.WITHER_ROSE,
			() -> List.of(
					"Your spells become Hex Bolt (no healing; hold: Drain Life), No-clip, Cheat Death (hold: Swap) and Theft: each one breaks a rule of the game.",
					"Forbidden Rite replaces the Last Prism as your Ultimate: pay half your health, spells are free for a while.",
					"Corruption: every forbidden spell fills it, and when it is full a random curse strikes you. Focus stays.",
					"The new spells are yours free when you pick it.")) {
	},
	// 5.82.0: the Mage's fifth branch (ability/Elementalist): rolls other auras' elemental abilities from a floating tome
	ELEMENTALIST(AuraType.MAGE, "Elementalist", ChatFormatting.GOLD, "Wild magic", Items.ENCHANTED_BOOK,
			() -> List.of(
					"Your Tome Bolt rolls a random ability of the elements (Fire, Water, Wind, Frost, Verdant, Thunder, Earth, Light); hold it to cast the roll at full power.",
					"Page, Keep and Conjure turn, bank (three slots) and cast your rolls. Wild Roll replaces the Last Prism as your Ultimate: three rolls cast in a row.",
					"Pity: bad rolls make a better one likelier. Focus stays.",
					"The new spells are yours free when you pick it.")) {
	},
	// 5.84.0: the Mage's sixth branch (ability/Summoner): an army of the dead, kept alive with mana
	SUMMONER(AuraType.MAGE, "Summoner", ChatFormatting.DARK_GREEN, "Army", Items.SKELETON_SKULL,
			() -> List.of(
					"Raise zombies, skeletons, spiders and a Brute that fight for you; each one drains a little mana, and at 0 mana they all crumble.",
					"Soul Bolt raises the mobs it kills for a while and heals your own minions. Pounce, Bone Ward and the Summon key (Defend, Follow) lead them.",
					"Soul Ritual replaces the Last Prism as your Ultimate: your minions give their souls for a Giant. Soul Harvest: their kills give mana. Focus stays.",
					"The new spells are yours free when you pick it.")) {
	},
	// 5.89.0: the Mage's seventh branch (ability/BloodMage): health is the currency
	BLOOD_MAGE(AuraType.MAGE, "Blood Mage", ChatFormatting.RED, "Risk", Items.REDSTONE,
			() -> List.of(
					"Blood Lance costs health, not mana, and when your mana runs out your spells take health too. They never take your last heart.",
					"Blood Boil bursts over your target and its friends if it keeps moving. Blood Ward: an enemy who hits you heals you. Blood Pact evens out your health with theirs.",
					"Borrowed Time replaces the Last Prism as your Ultimate: nothing hurts you for a moment, then you pay it all back. Last Drop: the lower your health, the harder you hit. Focus stays.",
					"The new spells are yours free when you pick it.")) {
	},
	// 5.94.0: Earth's third branch, metal control (ability/Ironbound)
	IRONBOUND(AuraType.EARTH, "Ironbound", ChatFormatting.WHITE, "Metal control", Items.IRON_INGOT,
			() -> List.of(
					"Your actives become Metal Cable, Shard Volley and Iron Grip; Pillar Lift, Boulder Toss, Quake and Stone Skin are given up.",
					"Living Metal: up to " + AuraConfig.EARTH_IRON_SHARDS_MAX + " metal shards rise out of the ground and circle you. Each one is armor, and every ability uses them.",
					"Magnetism: your abilities hit harder on enemies in metal armor. Thousand Blades replaces Tectonic Rift as your Ultimate; Grounded stays.",
					"Price: without shards you have no armor bonus and no abilities until new ones rise.",
					"The three metal actives are yours free when you pick it.")) {
	},
	// 5.97.0: Frost's third branch, ice skating (ability/Skater)
	SKATER(AuraType.FROST, "Skater", ChatFormatting.WHITE, "Speed", Items.IRON_BOOTS,
			() -> List.of(
					"Glide: ice skates on your feet and ice under them. You get faster and faster, over water and up hills too. Ice Spike, Ice Shell and Shatter are given up.",
					"Skate Slash: cut everyone you pass; or spin and kick them away, or spend all your speed on one hit with an ice lance.",
					"Slick: ice they slip on; or break the trail you left under their feet, or raise a wall you can ride along.",
					"Momentum: the faster you skate, the harder you hit, up to +" + Math.round(AuraConfig.FROST_SKATER_MOMENTUM_DAMAGE * 100) + "%.",
					"Clean Edges: turns cost no speed and landings never hurt. Sure-Footed stays.",
					"Avalanche replaces Permafrost as your Ultimate: ride a wall of snow that sweeps everyone along and buries them.",
					"Price: standing still you are weak, and a stun knocks you off your skates.",
					"The skating actives are yours free when you pick it.")) {
	},
	INCANDESCENT(AuraType.LIGHT, "Incandescent", ChatFormatting.WHITE, "White flame", Items.FIRE_CHARGE,
			() -> List.of(
					"Kindle: white fire on your weapon; or a stab that softens armor, or one wide sweep with a blade of light.",
					"Call Fire: tear the fire out of everything that burns around you; then throw it as a comet, or hand a burning weapon to a friend.",
					"Streak: shoot forward as a line of light; or blind whoever looks at you, or hang up a star that monsters chase and you can shoot to.",
					"White Heat: every cast makes you hotter, up to +" + Math.round(AuraConfig.LIGHT_INCANDESCENT_HEAT_DAMAGE * 100) + "% damage. Too hot, and each cast burns you.",
					"Unbowed: Blindness, Darkness, Wither and hexes wear off faster. Luminous stays.",
					"Nothing But Light replaces Sunburst as your Ultimate: a figure of white light that floats, burns arrows to ash and eats your health.",
					"Price: no healing at all, not for friends either. Radiant Pulse, Solar Flash, Prism Beam and Halo are given up.",
					"Its actives are yours free when you pick it.")) {
	},

	TRIGGER(AuraType.FIRE, "Trigger", ChatFormatting.GOLD, "Bombs", Items.TRIPWIRE_HOOK,
			() -> List.of(
					"Prime: touch something and it is a bomb only you see; or flick a coin that is one already. Hold the key: whoever touches it next sets it off, or, aimed at thin air, a bubble you steer.",
					"Click: your bomb goes off, wherever it is; or a smaller blast, and for " + AuraAbilities.fmt(AuraConfig.FIRE_TRIGGER_FACE_TICKS / 20f) + "s you look like whoever it was on.",
					"Seeker: a small tank hunts whoever is hottest; or warm up a spot to call it over, or catch the next hit and send it back.",
					"Quiet Life: out of a fight mobs notice you later and your next Click does +" + Math.round(AuraConfig.FIRE_TRIGGER_QUIET_BONUS * 100) + "% damage.",
					"Steady Hands: your own bombs never hurt you. Fireborn stays.",
					"One More Time replaces Phoenix as your Ultimate: keep a moment and go back to it, even from a killing blow.",
					"Price: no Fire Bending, Berserker or Executioner, one bomb at a time, nothing that moves you, and weak in an open brawl.",
					"Its actives are yours free when you pick it.")) {
	},

	FLASH(AuraType.THUNDER, "Flash", ChatFormatting.YELLOW, "Marked knives", Items.IRON_SWORD,
			() -> List.of(
					"Marked Knife: throw up to " + AuraConfig.THUNDER_FLASH_KNIFE_MAX + " knives that stick in walls and enemies; or secretly tag who you look at, or throw all of them at once.",
					"Flash: be at the knife nearest your crosshair; or switch places with whoever is marked, or cut your way through every knife in one go.",
					"Divert: the next hit on you comes out at one of your knives; or call them back through your enemies, or stretch lightning between them.",
					"Arrival: the first hit after a teleport does +" + Math.round(AuraConfig.THUNDER_FLASH_ARRIVAL_DAMAGE * 100) + "% damage.",
					"Knife Catch: pick a knife up by hand and your cooldowns get shorter. Stormborn stays.",
					"Everywhere at Once replaces Judgement as your Ultimate: an afterimage at every knife copies your hits and throws.",
					"Price: no Thunderbolt, Chidori or Static Charge, and without a knife out there is very little you can do.",
					"Its actives are yours free when you pick it.")) {
	},

	SPORE(AuraType.VERDANT, "Spore", ChatFormatting.DARK_GREEN, "Infection", Items.RED_MUSHROOM,
			() -> List.of(
					"Puffball: a cloud that infects; or a mushroom that bounces anyone, or sink into the ground and come out at any of your mushrooms.",
					"Hijack: an infected mob fights for you; or mushrooms sprout from the infected and slow them, or every infected enemy bursts at once.",
					"Trap Cap: a mushroom that waits for somebody; or a swirling one that confuses the infected, or a living crust that takes hits for you or a friend.",
					"Contagion: an infected enemy that dies infects up to " + AuraConfig.VERDANT_SPORE_CONTAGION_MAX + " others near it.",
					"Decomposer: your kills leave a mushroom that feeds and heals. Green Thumb stays.",
					"Shroom Titan replaces Overgrowth as your Ultimate: you ride a giant mushroom that stomps on your enemies.",
					"Price: little damage up front, and no Vine Hook, Entanglement, Viper, Bloom, Virulence, Well Fed or Thornless.",
					"Its actives are yours free when you pick it.")) {
	},

	DUNE(AuraType.SAND, "Dune", ChatFormatting.GOLD, "Control", Items.SAND,
			() -> List.of(
					"Quicksand is " + AuraAbilities.fmt((float) AuraConfig.SAND_BRANCH_DUNE_QUICK_RADIUS) + " blocks wide each way (was " + AuraAbilities.fmt((float) AuraConfig.SAND_QUICK_RADIUS)
							+ ") and lasts " + AuraAbilities.fmt(AuraConfig.SAND_BRANCH_DUNE_QUICK_TICKS / 20f) + "s (was " + AuraAbilities.fmt(AuraConfig.SAND_QUICK_TICKS / 20f) + "s).",
					"Tomb holds for " + AuraAbilities.fmt(AuraConfig.SAND_BRANCH_DUNE_TOMB_TICKS / 20f) + "s (was " + AuraAbilities.fmt(AuraConfig.SAND_TOMB_TICKS / 20f) + "s), players for "
							+ AuraAbilities.fmt(AuraConfig.SAND_BRANCH_DUNE_TOMB_PLAYER_TICKS / 20f) + "s (was " + AuraAbilities.fmt(AuraConfig.SAND_TOMB_PLAYER_TICKS / 20f) + "s).",
					"Price: your Sand abilities deal " + Math.round((1 - AuraConfig.SAND_BRANCH_DUNE_DAMAGE) * 100) + "% less damage.")),

	GLASS(AuraType.SAND, "Glass", ChatFormatting.AQUA, "Damage", Items.GLASS,
			() -> List.of(
					"Glass Spear hits " + Math.round((AuraConfig.SAND_BRANCH_GLASS_SPEAR - 1) * 100) + "% harder.",
					"It bursts into splinters that hit everyone within " + AuraAbilities.fmt((float) AuraConfig.SAND_BRANCH_GLASS_RADIUS) + " blocks for "
							+ Math.round(AuraConfig.SAND_BRANCH_GLASS_SPLINTERS * 100) + "% of its damage.",
					"Price: Crumble only takes " + Math.round(AuraConfig.SAND_BRANCH_GLASS_CRUMBLE * 100) + "% off a heavy hit (was " + Math.round(AuraConfig.SAND_CRUMBLE_REDUCTION * 100) + "%).")),

	SHEPHERD(AuraType.SPIRIT, "Shepherd", ChatFormatting.AQUA, "Team", Items.SOUL_LANTERN,
			() -> List.of(
					"Soul Lantern shines " + AuraAbilities.fmt((float) AuraConfig.SPIRIT_BRANCH_SHEPHERD_LANTERN_RADIUS) + " blocks far (was " + AuraAbilities.fmt((float) AuraConfig.SPIRIT_LANTERN_RADIUS)
							+ ") for " + AuraAbilities.fmt(AuraConfig.SPIRIT_BRANCH_SHEPHERD_LANTERN_TICKS / 20f) + "s (was " + AuraAbilities.fmt(AuraConfig.SPIRIT_LANTERN_TICKS / 20f) + "s).",
					"Friends it saves live on with " + Math.round(AuraConfig.SPIRIT_BRANCH_SHEPHERD_LANTERN_HEALTH * 100) + "% health (was " + Math.round(AuraConfig.SPIRIT_LANTERN_HEALTH * 100) + "%).",
					"Price: Soul Punch deals " + Math.round((1 - AuraConfig.SPIRIT_BRANCH_SHEPHERD_PUNCH) * 100) + "% less damage.")),

	POLTERGEIST(AuraType.SPIRIT, "Poltergeist", ChatFormatting.LIGHT_PURPLE, "Damage", Items.JACK_O_LANTERN,
			() -> List.of(
					"Haunt throws loose things at them too: every " + AuraAbilities.fmt(AuraConfig.SPIRIT_BRANCH_POLTERGEIST_THROW_EVERY_TICKS / 20f) + "s one, for "
							+ AuraAbilities.fmt(AuraConfig.SPIRIT_BRANCH_POLTERGEIST_THROW_DAMAGE) + " damage.",
					"Price: you can only leave your body for " + AuraAbilities.fmt(AuraConfig.SPIRIT_BRANCH_POLTERGEIST_BODY_TICKS / 20f) + "s (was " + AuraAbilities.fmt(AuraConfig.SPIRIT_BODY_TICKS / 20f) + "s)."));

	public final AuraType aura;
	public final String displayName;
	public final ChatFormatting color;
	/** One or two words on how the branch plays. */
	public final String role;
	/** The Aura Book's icon for the branch. */
	public final Item icon;
	private final Supplier<List<String>> lines;

	Branch(AuraType aura, String displayName, ChatFormatting color, String role, Item icon, Supplier<List<String>> lines) {
		this.aura = aura;
		this.displayName = displayName;
		this.color = color;
		this.role = role;
		this.icon = icon;
		this.lines = lines;
	}

	/** Passives (or abilities) the branch adds to the aura's kit, and ones it takes away. */
	List<AuraAbilities.Ability> adds() {
		return List.of();
	}

	List<AuraAbilities.Ability> removes() {
		return List.of();
	}

	/**
	 * The config field names (prefixes, or whole names) that belong to this branch: the Balance Tome groups them under
	 * the aura's Branches item. Dark has none of its own: its values are the Void kit's (the tome shows those).
	 */
	public List<String> configPrefixes() {
		return switch (this) {
			case BLUE_FLAME -> List.of("FIRE_BLUE_FLAME_", "SCORCH_");
			case MAGMA -> List.of("FIRE_MAGMA_");
			case PHANTOM -> List.of("PHANTOM_COOLDOWN_FACTOR", "PHANTOM_DECOY_TICKS", "PHANTOM_STEP_INVIS_FACTOR", "PHANTOM_VANISH_STEP_BONUS_TICKS");
			case DARK -> List.of();
			case HEALER -> List.of("MAGE_HEALER_");
			case CHRONOMANCER -> List.of("MAGE_CHRONO_");
			case WARDEN -> List.of("MAGE_WARDEN_");
			case BLACK_MAGE -> List.of("MAGE_BLACK_");
			case ELEMENTALIST -> List.of("MAGE_ELEM_");
			case SUMMONER -> List.of("MAGE_SUMMON_");
			case BLOOD_MAGE -> List.of("MAGE_BLOOD_");
			case GLACIAL -> List.of("FROST_GLACIAL_");
			case FROSTBITE -> List.of("FROST_BITE_", "BRITTLE_");
			case VENOMWEAVER -> List.of("VERDANT_VENOM_");
			case GROVE_WARDEN -> List.of("VERDANT_GROVE_");
			case BULWARK -> List.of("EARTH_BULWARK_");
			case TECTONIC -> List.of("EARTH_TECTONIC_");
			case IRONBOUND -> List.of("EARTH_IRON_");
			case SKATER -> List.of("FROST_SKATER_");
			case TRIGGER -> List.of("FIRE_TRIGGER_");
			case FLASH -> List.of("THUNDER_FLASH_");
			case SPORE -> List.of("VERDANT_SPORE_");
			case DUNE -> List.of("SAND_BRANCH_DUNE_");
			case GLASS -> List.of("SAND_BRANCH_GLASS_");
			case SHEPHERD -> List.of("SPIRIT_BRANCH_SHEPHERD_");
			case POLTERGEIST -> List.of("SPIRIT_BRANCH_POLTERGEIST_");
			case RADIANT -> List.of("LIGHT_RADIANT_");
			case PRISMATIC -> List.of("LIGHT_PRISM_");
			case INCANDESCENT -> List.of("LIGHT_INCANDESCENT_");
			case SANGUINE -> List.of("BLOOD_SANGUINE_");
			case SACRIFICIAL -> List.of("BLOOD_SACRIFICIAL_");
			case TIDECALLER -> List.of("WATER_TIDECALLER_");
			case LEVIATHAN -> List.of("WATER_LEVIATHAN_");
			case SURGE -> List.of("THUNDER_SURGE_");
			case CONDUCTOR -> List.of("THUNDER_CONDUCTOR_");
			case SKYRUNNER -> List.of("WIND_SKYRUNNER_");
			case CYCLONE -> List.of("WIND_CYCLONE_");
			case DIRGE -> List.of("RESONANCE_DIRGE_", "NOISE_DEAF_LEVEL");
			case CHORUS -> List.of("RESONANCE_CHORUS_");
		};
	}

	/**
	 * A branch's own kit (5.72.0: data per branch, was Dark-only): its abilities, key slots (Ability 1-3), Ultimate and
	 * matchups (null = the aura's own). Branches without one bend the base kit.
	 */
	public record Kit(List<AuraAbilities.Ability> abilities, List<AuraAbilities.Ability> keys, AuraAbilities.Ability ultimate, List<AuraType> strongAgainst) {
	}

	private static final Kit DARK_KIT = new Kit(
			List.of(AuraAbilities.Ability.VOID_PULL, AuraAbilities.Ability.RIFT_STEP, AuraAbilities.Ability.NULL_ORB,
					AuraAbilities.Ability.EVENT_HORIZON, AuraAbilities.Ability.ENTROPY,
					AuraAbilities.Ability.BLOODRUSH, AuraAbilities.Ability.NIGHTSTALKER, AuraAbilities.Ability.PHANTOM_STEP),
			List.of(AuraAbilities.Ability.RIFT_STEP, AuraAbilities.Ability.VOID_PULL, AuraAbilities.Ability.NULL_ORB),
			AuraAbilities.Ability.SINGULARITY, List.of(AuraType.LIGHT, AuraType.WIND));

	private static final Kit HEALER_KIT = new Kit(
			List.of(AuraAbilities.Ability.PURIFY, AuraAbilities.Ability.SPIRIT_TETHER, AuraAbilities.Ability.BLOOM_ORB,
					AuraAbilities.Ability.FOCUS, AuraAbilities.Ability.MENDING_BOLT, AuraAbilities.Ability.OVERFLOW),
			List.of(AuraAbilities.Ability.PURIFY, AuraAbilities.Ability.SPIRIT_TETHER, AuraAbilities.Ability.BLOOM_ORB),
			AuraAbilities.Ability.SANCTUM, null);

	private static final Kit CHRONO_KIT = new Kit(
			List.of(AuraAbilities.Ability.TIME_SKIP, AuraAbilities.Ability.DELAY, AuraAbilities.Ability.TEMPO_FIELD,
					AuraAbilities.Ability.FOCUS, AuraAbilities.Ability.CHRONO_BOLT, AuraAbilities.Ability.DILATION),
			List.of(AuraAbilities.Ability.TIME_SKIP, AuraAbilities.Ability.DELAY, AuraAbilities.Ability.TEMPO_FIELD),
			AuraAbilities.Ability.STOPPED_CLOCK, null);

	private static final Kit WARDEN_KIT = new Kit(
			List.of(AuraAbilities.Ability.WAR_CRY, AuraAbilities.Ability.RUNE_WALL, AuraAbilities.Ability.RUNE_BOULDER,
					AuraAbilities.Ability.FOCUS, AuraAbilities.Ability.RUNE_WHIP, AuraAbilities.Ability.STONE_TITHE),
			List.of(AuraAbilities.Ability.WAR_CRY, AuraAbilities.Ability.RUNE_WALL, AuraAbilities.Ability.RUNE_BOULDER),
			AuraAbilities.Ability.AEGIS, null);

	private static final Kit BLACK_KIT = new Kit(
			List.of(AuraAbilities.Ability.NO_CLIP, AuraAbilities.Ability.CHEAT_DEATH, AuraAbilities.Ability.THEFT,
					AuraAbilities.Ability.FOCUS, AuraAbilities.Ability.HEX_BOLT, AuraAbilities.Ability.CORRUPTION),
			List.of(AuraAbilities.Ability.NO_CLIP, AuraAbilities.Ability.CHEAT_DEATH, AuraAbilities.Ability.THEFT),
			AuraAbilities.Ability.FORBIDDEN_RITE, null);

	private static final Kit ELEMENT_KIT = new Kit(
			List.of(AuraAbilities.Ability.PAGE_TURN, AuraAbilities.Ability.KEEP, AuraAbilities.Ability.CONJURE,
					AuraAbilities.Ability.FOCUS, AuraAbilities.Ability.ELEMENT_BOLT, AuraAbilities.Ability.PITY),
			List.of(AuraAbilities.Ability.PAGE_TURN, AuraAbilities.Ability.KEEP, AuraAbilities.Ability.CONJURE),
			AuraAbilities.Ability.WILD_ROLL, null);

	private static final Kit SUMMON_KIT = new Kit(
			List.of(AuraAbilities.Ability.POUNCE, AuraAbilities.Ability.BONE_WARD, AuraAbilities.Ability.RAISE,
					AuraAbilities.Ability.FOCUS, AuraAbilities.Ability.SOUL_BOLT, AuraAbilities.Ability.SOUL_HARVEST),
			List.of(AuraAbilities.Ability.POUNCE, AuraAbilities.Ability.BONE_WARD, AuraAbilities.Ability.RAISE),
			AuraAbilities.Ability.SOUL_RITUAL, null);

	private static final Kit BLOOD_MAGE_KIT = new Kit(
			List.of(AuraAbilities.Ability.BLOOD_BOIL, AuraAbilities.Ability.BLOOD_WARD, AuraAbilities.Ability.BLOOD_PACT,
					AuraAbilities.Ability.FOCUS, AuraAbilities.Ability.BLOOD_LANCE, AuraAbilities.Ability.LAST_DROP),
			List.of(AuraAbilities.Ability.BLOOD_BOIL, AuraAbilities.Ability.BLOOD_WARD, AuraAbilities.Ability.BLOOD_PACT),
			AuraAbilities.Ability.BORROWED_TIME, null);

	private static final Kit IRON_KIT = new Kit(
			List.of(AuraAbilities.Ability.METAL_CABLE, AuraAbilities.Ability.SHARD_VOLLEY, AuraAbilities.Ability.IRON_GRIP,
					AuraAbilities.Ability.LIVING_METAL, AuraAbilities.Ability.MAGNETISM, AuraAbilities.Ability.GROUNDED),
			List.of(AuraAbilities.Ability.METAL_CABLE, AuraAbilities.Ability.SHARD_VOLLEY, AuraAbilities.Ability.IRON_GRIP),
			AuraAbilities.Ability.THOUSAND_BLADES, null);

	private static final Kit SKATER_KIT = new Kit(
			List.of(AuraAbilities.Ability.GLIDE, AuraAbilities.Ability.SKATE_SLASH, AuraAbilities.Ability.SLICK, AuraAbilities.Ability.MOMENTUM, AuraAbilities.Ability.CLEAN_EDGES, AuraAbilities.Ability.SURE_FOOTED),
			List.of(AuraAbilities.Ability.GLIDE, AuraAbilities.Ability.SKATE_SLASH, AuraAbilities.Ability.SLICK),
			AuraAbilities.Ability.AVALANCHE, null);

	private static final Kit INCANDESCENT_KIT = new Kit(
			List.of(AuraAbilities.Ability.KINDLE, AuraAbilities.Ability.CALL_FIRE, AuraAbilities.Ability.STREAK, AuraAbilities.Ability.WHITE_HEAT, AuraAbilities.Ability.UNBOWED, AuraAbilities.Ability.LUMINOUS),
			List.of(AuraAbilities.Ability.KINDLE, AuraAbilities.Ability.CALL_FIRE, AuraAbilities.Ability.STREAK),
			AuraAbilities.Ability.NOTHING_BUT_LIGHT, null);

	private static final Kit TRIGGER_KIT = new Kit(
			List.of(AuraAbilities.Ability.PRIME, AuraAbilities.Ability.CLICK, AuraAbilities.Ability.SEEKER, AuraAbilities.Ability.QUIET_LIFE, AuraAbilities.Ability.STEADY_HANDS, AuraAbilities.Ability.FIREBORN),
			List.of(AuraAbilities.Ability.PRIME, AuraAbilities.Ability.CLICK, AuraAbilities.Ability.SEEKER),
			AuraAbilities.Ability.ONE_MORE_TIME, null);

	private static final Kit FLASH_KIT = new Kit(
			List.of(AuraAbilities.Ability.MARKED_KNIFE, AuraAbilities.Ability.FLASH, AuraAbilities.Ability.DIVERT, AuraAbilities.Ability.ARRIVAL, AuraAbilities.Ability.KNIFE_CATCH, AuraAbilities.Ability.STORMBORN),
			List.of(AuraAbilities.Ability.MARKED_KNIFE, AuraAbilities.Ability.FLASH, AuraAbilities.Ability.DIVERT),
			AuraAbilities.Ability.EVERYWHERE_AT_ONCE, null);

	private static final Kit SPORE_KIT = new Kit(
			List.of(AuraAbilities.Ability.PUFFBALL, AuraAbilities.Ability.HIJACK, AuraAbilities.Ability.TRAP_CAP, AuraAbilities.Ability.CONTAGION, AuraAbilities.Ability.DECOMPOSER, AuraAbilities.Ability.GREEN_THUMB),
			List.of(AuraAbilities.Ability.PUFFBALL, AuraAbilities.Ability.HIJACK, AuraAbilities.Ability.TRAP_CAP),
			AuraAbilities.Ability.SHROOM_TITAN, null);

	/** The branch's own kit, or null for one that bends the base kit. */
	public Kit ownKit() {
		return switch (this) {
			case DARK -> DARK_KIT;
			case HEALER -> HEALER_KIT;
			case CHRONOMANCER -> CHRONO_KIT;
			case WARDEN -> WARDEN_KIT;
			case BLACK_MAGE -> BLACK_KIT;
			case ELEMENTALIST -> ELEMENT_KIT;
			case SUMMONER -> SUMMON_KIT;
			case BLOOD_MAGE -> BLOOD_MAGE_KIT;
			case IRONBOUND -> IRON_KIT;
			case SKATER -> SKATER_KIT;
			case INCANDESCENT -> INCANDESCENT_KIT;
			case TRIGGER -> TRIGGER_KIT;
			case FLASH -> FLASH_KIT;
			case SPORE -> SPORE_KIT;
			default -> null;
		};
	}

	/** True for a branch that replaces the aura's whole kit (Dark, Healer, Chronomancer); the others bend the base kit. */
	boolean kit() {
		return ownKit() != null;
	}

	public List<AuraAbilities.Ability> abilities() {
		return kit() ? ownKit().abilities() : null;
	}

	public List<AuraAbilities.Ability> keySlots() {
		return kit() ? ownKit().keys() : null;
	}

	public AuraAbilities.Ability ultimate() {
		return kit() ? ownKit().ultimate() : null;
	}

	public List<AuraType> strongAgainst() {
		return kit() ? ownKit().strongAgainst() : null;
	}


	/** Lowercase id used in commands, e.g. "blue_flame". */
	public String id() {
		return name().toLowerCase(Locale.ROOT);
	}

	/** What the branch changes, one line each (read live so config edits show). */
	public List<String> description() {
		return lines.get();
	}

	/** "Fire · Blue Flame". */
	public String label() {
		return aura.displayName + " · " + displayName;
	}

	/** 1 or 2: the place among its aura's branches (the {@code aura_branch} scoreboard value). */
	public int number() {
		return of(aura).indexOf(this) + 1;
	}

	/** The branches of an aura (empty for auras without any yet). */
	public static List<Branch> of(AuraType aura) {
		List<Branch> out = new ArrayList<>();
		for (Branch b : values()) if (b.aura == aura) out.add(b);
		return out;
	}

	/** The aura id plus ":" and the branch id, what the HUD packet carries ("fire", "shadow:dark"). */
	public static String wire(AuraType aura, Branch branch) {
		return aura == null ? "" : branch == null ? aura.id() : aura.id() + ":" + branch.id();
	}

	public static Branch byId(String id) {
		for (Branch b : values()) if (b.id().equals(id.toLowerCase(Locale.ROOT))) return b;
		return null;
	}

	/** The Mastery level the held aura needs before its branch counts. */
	public static boolean unlocked(AuraPlayerData data) {
		return data.aura != null && !of(data.aura).isEmpty()
				&& data.mastery.getOrDefault(data.aura, 0) >= AuraConfig.BRANCH_MASTERY_REQUIRED;
	}

	/** The branch in force for this player: the pick for the aura held now, only with the Mastery level, else null (base kit). */
	public static Branch current(AuraPlayerData data) {
		if (!AuraConfig.BRANCHES_ENABLED || !unlocked(data)) return null;
		return data.branches.get(data.aura);
	}

	public static Branch current(ServerPlayer player) {
		if (player.getServer() == null) return null;
		return current(AuraState.get(player.getServer()).getOrCreate(player.getUUID()));
	}

	public static boolean is(ServerPlayer player, Branch branch) {
		return current(player) == branch;
	}

	/** An ability's cooldown after the branch's change (before Mastery and Flow). */
	public static int cooldown(ServerPlayer player, AuraAbilities.Ability ability, int ticks) {
		Branch b = current(player);
		if (b == null) return ticks;
		return switch (b) {
			case BLUE_FLAME -> switch (ability) {
				case FIREBALL -> AuraConfig.FIRE_BLUE_FLAME_FIREBALL_COOLDOWN_TICKS;
				case HEAT_WAVE -> AuraConfig.FIRE_BLUE_FLAME_HEAT_WAVE_COOLDOWN_TICKS;
				default -> ticks;
			};
			case MAGMA -> ability == AuraAbilities.Ability.FIREBALL ? AuraConfig.FIRE_MAGMA_FIREBALL_COOLDOWN_TICKS : ticks;
			case PHANTOM -> ability == AuraAbilities.Ability.VANISH || ability == AuraAbilities.Ability.DASH
					? Math.max(1, (int) Math.round(ticks * AuraConfig.PHANTOM_COOLDOWN_FACTOR)) : ticks;
			case RADIANT -> ability == AuraAbilities.Ability.SOLAR_FLASH ? AuraConfig.LIGHT_RADIANT_FLASH_COOLDOWN_TICKS : ticks;
			case TIDECALLER -> ability == AuraAbilities.Ability.ABYSSAL_BUBBLE ? AuraConfig.WATER_TIDECALLER_BUBBLE_COOLDOWN_TICKS : ticks;
			case SURGE -> ability == AuraAbilities.Ability.THUNDERBOLT ? AuraConfig.THUNDER_SURGE_THUNDERBOLT_COOLDOWN_TICKS
					: ability == AuraAbilities.Ability.CHIDORI ? AuraConfig.THUNDER_SURGE_CHIDORI_COOLDOWN_TICKS : ticks;
			case CONDUCTOR -> ability == AuraAbilities.Ability.THUNDERBOLT ? AuraConfig.THUNDER_CONDUCTOR_THUNDERBOLT_COOLDOWN_TICKS : ticks;
			case SKYRUNNER -> ability == AuraAbilities.Ability.SUPER_WIND_CHARGE ? AuraConfig.WIND_SKYRUNNER_WIND_CHARGE_COOLDOWN_TICKS : ticks;
			case CYCLONE -> ability == AuraAbilities.Ability.DASH ? AuraConfig.WIND_CYCLONE_DASH_COOLDOWN_TICKS
					: ability == AuraAbilities.Ability.DOUBLE_JUMP ? AuraConfig.WIND_CYCLONE_DOUBLE_JUMP_COOLDOWN_TICKS : ticks;
			case DIRGE -> ability == AuraAbilities.Ability.ABYSSAL_GRASP ? AuraConfig.RESONANCE_DIRGE_GRASP_COOLDOWN_TICKS : ticks;
			case CHORUS -> ability == AuraAbilities.Ability.ABYSSAL_GRASP ? AuraConfig.RESONANCE_CHORUS_GRASP_COOLDOWN_TICKS : ticks;
			case VENOMWEAVER -> ability == AuraAbilities.Ability.VERDANT_VIPER ? AuraConfig.VERDANT_VENOM_VIPER_COOLDOWN_TICKS : ticks;
			case DARK, IRONBOUND, SKATER, INCANDESCENT, FLASH, SPORE, TRIGGER, HEALER, CHRONOMANCER, WARDEN, BLACK_MAGE, ELEMENTALIST, SUMMONER, BLOOD_MAGE, GLACIAL, FROSTBITE, GROVE_WARDEN, BULWARK, TECTONIC, PRISMATIC, SANGUINE, SACRIFICIAL, LEVIATHAN, DUNE, GLASS, SHEPHERD, POLTERGEIST -> ticks;
		};
	}

	/**
	 * Picks (or switches to) a branch of the aura held now. The first pick on an aura is free, a switch costs
	 * BRANCH_SWITCH_COST Aura. Returns the message to show the player.
	 */
	public static net.minecraft.network.chat.Component pick(ServerPlayer player, Branch branch) {
		if (player.getServer() == null) return fail("Not now.");
		AuraState state = AuraState.get(player.getServer());
		AuraPlayerData data = state.getOrCreate(player.getUUID());
		String blocker = blocker(data);
		if (blocker != null) return fail(blocker);
		if (com.toast.aurapoints.arena.Arena.in(player) && !com.toast.aurapoints.arena.Match.branchSwitchOpen(player)) return fail("Pick your branch outside the arena, or in the break after a Wave Survival boss.");
		if (branch.aura != data.aura) return fail(branch.displayName + " belongs to the " + branch.aura.displayName + " aura.");
		Branch old = data.branches.get(data.aura);
		if (old == branch) return fail("You already walk the " + branch.displayName + " branch.");
		boolean free = old == null && !data.branchUsed.contains(data.aura);
		if (!free) {
			if (!com.toast.aurapoints.AuraCurrency.take(player, AuraConfig.BRANCH_SWITCH_COST)) {
				return fail("Switching branches costs " + AuraConfig.BRANCH_SWITCH_COST + " Aura (you have " + com.toast.aurapoints.AuraCurrency.get(player) + ").");
			}
		}
		data.branches.put(data.aura, branch);
		if (old != null) Mage.endBranch(player, old);
		data.branchUsed.add(data.aura);
		// a branch with its own kit (Dark) hands over its actives, so the pick is never a shop trip
		if (branch.kit()) for (AuraAbilities.Ability a : branch.abilities()) if (a.active) data.owned.add(a);
		state.markDirty();
		com.toast.aurapoints.network.NetworkHandler.syncAura(player, data);
		com.toast.aurapoints.network.NetworkHandler.syncOwned(player, data);
		// a Mage's HUD shows the branch's spell prices
		if (data.aura == AuraType.MAGE) Mage.sync(player, data, true);
		SwitchFx.play(player, SwitchFx.rgb(data.aura, old), SwitchFx.rgb(data.aura, branch));
		com.toast.aurapoints.arena.Match.branchPicked(player);
		return net.minecraft.network.chat.Component.literal(free ? "Branch chosen: " : "Branch switched: ").withStyle(ChatFormatting.GRAY)
				.append(net.minecraft.network.chat.Component.literal(branch.label()).withStyle(branch.color, ChatFormatting.BOLD));
	}

	/** The id that means "no branch, the aura's own kit" in /aura branch (5.72.4, Mage only). */
	public static final String DEFAULT_ID = "default";

	/** Auras whose base kit can be picked back like a branch: the Mage's own spells (its branches replace the whole kit). */
	public static boolean hasDefault(AuraType aura) {
		return aura == AuraType.MAGE;
	}

	/** True when the free first branch pick is still unused for the held aura. */
	public static boolean firstPickFree(AuraPlayerData data) {
		return data.aura != null && data.branches.get(data.aura) == null && !data.branchUsed.contains(data.aura);
	}

	/**
	 * Back to the aura's own kit (5.72.4, Toast: "a way to switch back to the default branch of mage"). Costs like any
	 * switch, and the free first pick stays used up. Ends what the old branch had running (a Healer's tethers, Sanctum).
	 */
	public static net.minecraft.network.chat.Component pickDefault(ServerPlayer player) {
		if (player.getServer() == null) return fail("Not now.");
		AuraState state = AuraState.get(player.getServer());
		AuraPlayerData data = state.getOrCreate(player.getUUID());
		String blocker = blocker(data);
		if (blocker != null) return fail(blocker);
		if (!hasDefault(data.aura)) return fail("The " + data.aura.displayName + " aura has no default branch to go back to.");
		if (com.toast.aurapoints.arena.Arena.in(player) && !com.toast.aurapoints.arena.Match.branchSwitchOpen(player)) return fail("Pick your branch outside the arena, or in the break after a Wave Survival boss.");
		if (data.branches.get(data.aura) == null) return fail("You already use the default " + data.aura.displayName + " spells.");
		if (Mage.busy(player)) return fail("Finish your spell first.");
		if (!com.toast.aurapoints.AuraCurrency.take(player, AuraConfig.BRANCH_SWITCH_COST)) {
			return fail("Switching branches costs " + AuraConfig.BRANCH_SWITCH_COST + " Aura (you have " + com.toast.aurapoints.AuraCurrency.get(player) + ").");
		}
		Branch old = data.branches.remove(data.aura);
		data.branchUsed.add(data.aura);
		Mage.endBranch(player, old);
		state.markDirty();
		com.toast.aurapoints.network.NetworkHandler.syncAura(player, data);
		com.toast.aurapoints.network.NetworkHandler.syncOwned(player, data);
		Mage.sync(player, data, true);
		SwitchFx.play(player, SwitchFx.rgb(data.aura, old), Mage.CYAN);
		com.toast.aurapoints.arena.Match.branchPicked(player);
		return net.minecraft.network.chat.Component.literal("Branch switched: ").withStyle(ChatFormatting.GRAY)
				.append(net.minecraft.network.chat.Component.literal(data.aura.displayName + " · Default").withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD));
	}

	/** The default kit's spells for the book and /aura branch: the keys and the Ultimate. */
	public static String defaultKit(AuraType aura) {
		List<String> names = new ArrayList<>();
		for (AuraAbilities.Ability a : aura.keySlots(null)) names.add(a.displayName);
		AuraAbilities.Ability ult = Ultimates.of(aura, null);
		return String.join(", ", names) + (ult == null ? "" : "; Ultimate " + ult.displayName);
	}

	private static net.minecraft.network.chat.Component fail(String text) {
		return net.minecraft.network.chat.Component.literal(text).withStyle(ChatFormatting.RED);
	}

	/** Why a player cannot pick yet, or null. */
	public static String blocker(AuraPlayerData data) {
		if (!AuraConfig.BRANCHES_ENABLED) return "Branches are switched off on this server.";
		if (data.aura == null) return "You have no aura yet.";
		if (of(data.aura).isEmpty()) return "The " + data.aura.displayName + " aura has no branches yet.";
		if (!unlocked(data)) return "Branches unlock at " + data.aura.displayName + " Mastery " + Mastery.roman(AuraConfig.BRANCH_MASTERY_REQUIRED) + ".";
		return null;
	}
}
