package com.toast.aurapoints.ability;

import com.toast.aurapoints.ability.AuraAbilities.Ability;
import net.minecraft.ChatFormatting;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * The auras a player can roll. Each one is a bundle of abilities; on top of
 * that every aura gets the {@link #GLOBAL} abilities. Saved by name, so
 * adding auras later never scrambles saved data.
 */
public enum AuraType {
	// Roles: Shadow fast and stealthy, Water sustain, Fire attack, Wind air, Frost control, Thunder burst. Three actives + two passives each
	// (Shadow: two actives, three passives; Frost: one active so far, three passives).
	SHADOW("Shadow", ChatFormatting.DARK_PURPLE, 0x7B2FBE,
			Ability.VANISH, Ability.DASH, Ability.PHANTOM_STEP, Ability.VANISH_STEP, Ability.BLOODRUSH, Ability.NIGHTSTALKER),
	WATER("Water", ChatFormatting.AQUA, 0x2E9BFF,
			Ability.SHOCKWAVE, Ability.HEALING_TIDE, Ability.ABYSSAL_BUBBLE, Ability.IRON_SKIN, Ability.FLOW),
	FIRE("Fire", ChatFormatting.RED, 0xFF5A1F,
			Ability.FIREBALL, Ability.HEAT_WAVE, Ability.FIRE_BENDING, Ability.BERSERKER, Ability.EXECUTIONER, Ability.FIREBORN),
	WIND("Wind", ChatFormatting.WHITE, 0xDDF3FF,
			Ability.DASH, Ability.SUPER_WIND_CHARGE, Ability.DOUBLE_JUMP, Ability.GALE_RIDER, Ability.FEATHERFALL),
	FROST("Frost", ChatFormatting.DARK_AQUA, 0xA8E4FF,
			Ability.ICE_SPIKE, Ability.SURE_FOOTED, Ability.ICE_SHELL, Ability.SHATTER),
	VERDANT("Verdant", ChatFormatting.GREEN, 0x4FB848,
			Ability.VINE_HOOK, Ability.ENTANGLEMENT, Ability.VERDANT_VIPER, Ability.BLOOM, Ability.VIRULENCE,
			Ability.GREEN_THUMB, Ability.WELL_FED, Ability.THORNLESS),
	THUNDER("Thunder", ChatFormatting.YELLOW, 0xFFE347,
			Ability.THUNDERBOLT, Ability.CHIDORI, Ability.STATIC_CHARGE, Ability.STORMBORN),
	RESONANCE("Resonance", ChatFormatting.DARK_PURPLE, 0xB01CE0,
			Ability.SONIC_BLOSSOM, Ability.LISTENING_TREE, Ability.ABYSSAL_GRASP, Ability.ECHOLOCATION),
	// started out owner only (secret); public and rollable since 4.87.0
	EARTH("Earth", ChatFormatting.GOLD, 0x9A7148,
			Ability.PILLAR_LIFT, Ability.BOULDER_TOSS, Ability.QUAKE, Ability.STONE_SKIN, Ability.GROUNDED),
	LIGHT("Light", ChatFormatting.YELLOW, 0xFFE9A8,
			Ability.RADIANT_PULSE, Ability.SOLAR_FLASH, Ability.PRISM_BEAM, Ability.HALO, Ability.LUMINOUS),
	BLOOD("Blood", ChatFormatting.DARK_RED, 0xB0121B,
			Ability.HEMORRHAGE, Ability.BLOOD_TETHER, Ability.CRIMSON_SACRIFICE, Ability.BLOODLUST, Ability.THIN_BLOOD),
	// "Arcane" to players since 5.94.0; the id stays "mage" (saves, configs, datapacks, quests)
	// 5.62.0: the mana aura (ability/Mage): no cooldowns, its spells spend mana; Focus = the mana passive, sneak to focus
	MAGE("Arcane", ChatFormatting.BLUE, 0x7A6CFF,
			Ability.ARCANE_RAY, Ability.ARCANE_BARRIER, Ability.ARCANE_ORB, Ability.FOCUS, Ability.ARCANE_BOLT),
	// the card aura (ability/Fate, FateCards): draw a card, then throw it or play it on yourself
	FATE("Fate", ChatFormatting.GOLD, 0xE2AC3C,
			Ability.DRAW, Ability.SLEEVE, Ability.PICK_A_CARD, Ability.LOADED_DICE, Ability.BAD_HAND),
	// slippery and blinding (ability/Sand)
	SAND("Sand", ChatFormatting.GOLD, 0xD9B36A,
			Ability.SAND_SLIP, Ability.SAND_BLAST, Ability.SAND_WALL, Ability.DESERT_BORN, Ability.CRUMBLE),
	// out of the body, and the dead (ability/Spirit, SpiritDeaths)
	SPIRIT("Spirit", ChatFormatting.GRAY, 0x8FE3CF,
			Ability.LEAVE_BODY, Ability.SOUL_PUNCH, Ability.LAST_KILL, Ability.SECOND_SIGHT, Ability.UNFINISHED_BUSINESS),
	// you wear the machine (ability/Redstone); no branches yet
	REDSTONE("Redstone", ChatFormatting.RED, 0xFF3A22,
			Ability.KICK_OFF, Ability.PISTON_FIST, Ability.VOLLEY, Ability.SPARE_PARTS, Ability.SHOCK_ABSORBERS),
	// down is wherever you say it is (ability/Gravity); no branches yet
	GRAVITY("Gravity", ChatFormatting.LIGHT_PURPLE, 0xFF7DB4,
			Ability.SHIFT, Ability.WRONG_WAY, Ability.MOON, Ability.SOFT_LANDING, Ability.INERTIA);
	// Void was an aura until 5.10.0: it is Shadow's Dark branch now (ability/Branch.DARK); old saves are migrated on load

	/** Abilities every aura has. */
	public static final Set<Ability> GLOBAL = EnumSet.of(Ability.LIFESTEAL);

	public final String displayName;
	public final ChatFormatting color;
	/** Particle color (0xRRGGBB) for this aura's effects. */
	public final int rgb;
	public final List<Ability> abilities;

	AuraType(String displayName, ChatFormatting color, int rgb, Ability... abilities) {
		this.displayName = displayName;
		this.color = color;
		this.rgb = rgb;
		this.abilities = List.of(abilities);
	}

	public boolean has(Ability ability) {
		return abilities.contains(ability) || GLOBAL.contains(ability);
	}

	/** The aura's abilities for a branch (a branch with its own kit replaces the list; null = the base kit). */
	public List<Ability> abilities(Branch branch) {
		if (branch == null || branch.aura != this) return abilities;
		if (branch.abilities() != null) return branch.abilities();
		if (branch.adds().isEmpty() && branch.removes().isEmpty()) return abilities;
		return ADJUSTED.computeIfAbsent(branch, b -> {
			List<Ability> out = new java.util.ArrayList<>(abilities);
			out.removeAll(b.removes());
			for (Ability a : b.adds()) if (!out.contains(a)) out.add(a);
			return List.copyOf(out);
		});
	}

	private static final java.util.Map<Branch, List<Ability>> ADJUSTED = new java.util.EnumMap<>(Branch.class);

	public boolean has(Ability ability, Branch branch) {
		return abilities(branch).contains(ability) || GLOBAL.contains(ability);
	}

	/** Lowercase id used in commands and predicates, e.g. "shadow". */
	public String id() {
		return name().toLowerCase(java.util.Locale.ROOT);
	}

	/** How many "Ability N" keys there are; every aura puts its keyed actives on them in this order. */
	public static final int KEY_SLOTS = 3;

	/** This aura's actives on the Ability 1/2/3 keys (movement first, like Wind and Shadow's Dash). */
	public java.util.List<Ability> keySlots() {
		return switch (this) {
			case SHADOW -> java.util.List.of(Ability.DASH, Ability.VANISH);
			case WATER -> java.util.List.of(Ability.SHOCKWAVE, Ability.HEALING_TIDE, Ability.ABYSSAL_BUBBLE);
			case FIRE -> java.util.List.of(Ability.FIREBALL, Ability.HEAT_WAVE, Ability.FIRE_BENDING);
			case WIND -> java.util.List.of(Ability.DASH, Ability.SUPER_WIND_CHARGE);
			case FROST -> java.util.List.of(Ability.ICE_SPIKE);
			case VERDANT -> java.util.List.of(Ability.VINE_HOOK, Ability.ENTANGLEMENT, Ability.VERDANT_VIPER);
			case THUNDER -> java.util.List.of(Ability.THUNDERBOLT, Ability.CHIDORI);
			case RESONANCE -> java.util.List.of(Ability.ABYSSAL_GRASP, Ability.LISTENING_TREE, Ability.SONIC_BLOSSOM);
			case EARTH -> java.util.List.of(Ability.PILLAR_LIFT, Ability.BOULDER_TOSS, Ability.QUAKE);
			case LIGHT -> java.util.List.of(Ability.RADIANT_PULSE, Ability.SOLAR_FLASH, Ability.PRISM_BEAM);
			case BLOOD -> java.util.List.of(Ability.HEMORRHAGE, Ability.BLOOD_TETHER, Ability.CRIMSON_SACRIFICE);
			case MAGE -> java.util.List.of(Ability.ARCANE_RAY, Ability.ARCANE_BARRIER, Ability.ARCANE_ORB);
			case FATE -> java.util.List.of(Ability.DRAW, Ability.SLEEVE, Ability.PICK_A_CARD);
			case SAND -> java.util.List.of(Ability.SAND_SLIP, Ability.SAND_BLAST, Ability.SAND_WALL);
			case SPIRIT -> java.util.List.of(Ability.LEAVE_BODY, Ability.SOUL_PUNCH, Ability.LAST_KILL);
			case REDSTONE -> java.util.List.of(Ability.KICK_OFF, Ability.PISTON_FIST, Ability.VOLLEY);
			case GRAVITY -> java.util.List.of(Ability.SHIFT, Ability.WRONG_WAY, Ability.MOON);
		};
	}

	/** The key slots for a branch (Dark has its own). */
	public java.util.List<Ability> keySlots(Branch branch) {
		return branch != null && branch.aura == this && branch.keySlots() != null ? branch.keySlots() : keySlots();
	}

	/** The ability on key slot {@code slot} (0-based), or null. */
	public Ability slot(int slot) {
		return slot(slot, null);
	}

	public Ability slot(int slot, Branch branch) {
		var slots = keySlots(branch);
		return slot >= 0 && slot < slots.size() ? slots.get(slot) : null;
	}

	/** Elemental matchups: the auras this one is strong against (it deals more damage to their players). */
	public java.util.List<AuraType> strongAgainst() {
		return switch (this) {
			case FIRE -> java.util.List.of(FROST, VERDANT);
			case WATER -> java.util.List.of(FIRE);
			case VERDANT -> java.util.List.of(WATER, THUNDER);
			case THUNDER -> java.util.List.of(WATER);
			case EARTH -> java.util.List.of(THUNDER);
			case LIGHT -> java.util.List.of(SHADOW);
			case BLOOD -> java.util.List.of(VERDANT);
			default -> java.util.List.of();
		};
	}

	/** The auras this one is strong against with a branch (Dark plays the old Void matchups). */
	public java.util.List<AuraType> strongAgainst(Branch branch) {
		return branch != null && branch.aura == this && branch.strongAgainst() != null ? branch.strongAgainst() : strongAgainst();
	}

	/** The auras strong against this one. */
	public java.util.List<AuraType> weakAgainst() {
		return weakAgainst(null);
	}

	/** The auras strong against this one with a branch: a kit branch (Dark) has matchups of its own, so nobody counters it as plain Shadow. */
	public java.util.List<AuraType> weakAgainst(Branch branch) {
		java.util.List<AuraType> out = new java.util.ArrayList<>();
		if (branch != null && branch.aura == this && branch.strongAgainst() != null) return out;
		for (AuraType t : values()) if (t.strongAgainst().contains(this)) out.add(t);
		return out;
	}

	/** True if an attacker holding {@code attacker}/{@code attackerBranch} is strong against a victim holding {@code victim}/{@code victimBranch}. */
	public static boolean beats(AuraType attacker, Branch attackerBranch, AuraType victim, Branch victimBranch) {
		if (!attacker.strongAgainst(attackerBranch).contains(victim)) return false;
		// a kit branch (Dark) has matchups of its own: the plain aura's counters (Light beats Shadow) don't reach it
		boolean victimKit = victimBranch != null && victimBranch.aura == victim && victimBranch.strongAgainst() != null;
		boolean attackerKit = attackerBranch != null && attackerBranch.aura == attacker && attackerBranch.strongAgainst() != null;
		return attackerKit || !victimKit;
	}

	/** Whether /aura roll can land on it (Frost only once FROST_ROLLABLE is on). */
	public boolean rollable() {
		return switch (this) {
			case FROST -> com.toast.aurapoints.config.AuraConfig.FROST_ROLLABLE;
			case VERDANT -> com.toast.aurapoints.config.AuraConfig.VERDANT_ROLLABLE;
			case THUNDER -> com.toast.aurapoints.config.AuraConfig.THUNDER_ROLLABLE;
			case RESONANCE -> com.toast.aurapoints.config.AuraConfig.RESONANCE_ROLLABLE;
			case EARTH -> com.toast.aurapoints.config.AuraConfig.EARTH_ROLLABLE;
			case LIGHT -> com.toast.aurapoints.config.AuraConfig.LIGHT_ROLLABLE;
			case BLOOD -> com.toast.aurapoints.config.AuraConfig.BLOOD_ROLLABLE;
			case SHADOW -> com.toast.aurapoints.config.AuraConfig.SHADOW_ROLLABLE;
			case WATER -> com.toast.aurapoints.config.AuraConfig.WATER_ROLLABLE;
			case FIRE -> com.toast.aurapoints.config.AuraConfig.FIRE_ROLLABLE;
			case WIND -> com.toast.aurapoints.config.AuraConfig.WIND_ROLLABLE;
			case MAGE -> com.toast.aurapoints.config.AuraConfig.MAGE_ROLLABLE;
			case FATE -> com.toast.aurapoints.config.AuraConfig.FATE_ROLLABLE;
			case SAND -> com.toast.aurapoints.config.AuraConfig.SAND_ROLLABLE;
			case SPIRIT -> com.toast.aurapoints.config.AuraConfig.SPIRIT_ROLLABLE;
			case REDSTONE -> com.toast.aurapoints.config.AuraConfig.REDSTONE_ROLLABLE;
			case GRAVITY -> com.toast.aurapoints.config.AuraConfig.GRAVITY_ROLLABLE;
		};
	}


	/** Null if there is no aura with that id. */
	/** An easter egg (Toast 2026-12-23): only an owner gives it, with /aura setaura. Nothing a player sees may name it before they hold it. */
	public boolean secret() {
		return this == FATE;
	}

	/** {@link #secret}, or not out yet (Gravity while GRAVITY_ROLLABLE is off): only owners see its name in suggestions and lists. */
	public boolean hidden() {
		return secret() || this == GRAVITY && !rollable();
	}

	private static final AuraType[] OPEN = java.util.Arrays.stream(values()).filter(a -> !a.secret()).toArray(AuraType[]::new);

	private static AuraType[] openBut(AuraType... out) {
		return java.util.Arrays.stream(OPEN).filter(a -> !java.util.List.of(out).contains(a)).toArray(AuraType[]::new);
	}

	private static AuraType[] rollableBut(AuraType... out) {
		return java.util.Arrays.stream(openBut(out)).filter(a -> a != SAND && a != SPIRIT && a != REDSTONE && a != GRAVITY || a.rollable()).toArray(AuraType[]::new);
	}

	private static final AuraType[] WITHOUT_SAND = openBut(SAND, SPIRIT, REDSTONE, GRAVITY);

	/** Every aura but the secret ones (and Sand, Spirit, Redstone and Gravity while their ..._ROLLABLE is off): for lists players see and for random picks (touched mobs, bosses, weekly challenges). */
	public static AuraType[] open() {
		return SAND.rollable() && SPIRIT.rollable() && REDSTONE.rollable() && GRAVITY.rollable() ? OPEN : rollableBut();
	}

	/** {@link #open} as it was before Sand (cosmetic/Weekly keeps the rolls of the weeks before it). */
	public static AuraType[] withoutSand() {
		return WITHOUT_SAND;
	}

	/** {@link #open} without Spirit and what came after it, whatever their switches say (cosmetic/Weekly: the week's rolls must not change when one opens). */
	public static AuraType[] withoutSpirit() {
		return rollableBut(SPIRIT, REDSTONE, GRAVITY);
	}

	/** {@link #open} without Redstone and Gravity, whatever their switches say. */
	public static AuraType[] withoutRedstone() {
		return rollableBut(REDSTONE, GRAVITY);
	}

	/** {@link #open} without Gravity, whatever its switch says. */
	public static AuraType[] withoutGravity() {
		return rollableBut(GRAVITY);
	}

	/** What commands suggest for it: the name players know. {@link #byId} takes this and the id. */
	public String typed() {
		return this == MAGE ? "arcane" : id();
	}

	public static AuraType byId(String id) {
		for (AuraType type : values()) {
			if (type.id().equals(id)) return type;
		}
		return "arcane".equals(id) ? MAGE : null; // its name since 5.94.0
	}
}
