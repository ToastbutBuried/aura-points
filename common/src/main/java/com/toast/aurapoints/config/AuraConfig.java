package com.toast.aurapoints.config;

/**
 * Every tunable number for the mod lives here. Nothing in the rest of the
 * mod should hardcode a balance number directly.
 *
 * HOT RELOAD: every non-final field below is a balance value. The value written
 * here is only the default - the live value comes from
 * config/aurapoints-general.json and one file per aura (see AuraBalance; created on first start) and
 * is re-read by /aura reload or /reload, no restart needed. Fields that must
 * never change at runtime (scoreboard names, the wipe version, Puffish
 * categories) stay final and are not in the file.
 *
 * Economy in one paragraph: Aura (a scoreboard, {@link #CURRENCY_OBJECTIVE})
 * comes from quests and bosses - datapacks add to it with plain
 * "scoreboard players add". It is spent on rerolling your aura (/aura roll)
 * and on skill points for the Puffish trees (/aura redeem). Your aura decides
 * which abilities you have.
 */
public final class AuraConfig {

	private AuraConfig() {
	}

	/** Hard cap (blocks) on aimed traces whose range comes from the config, so a typo can't search the whole world. Not a balance value. */
	public static final double MAX_TRACE_RANGE = 256.0;

	// ---------------------------------------------------------------
	// Aura currency (scoreboard)
	// ---------------------------------------------------------------

	/** Scoreboard objective holding each player's Aura. Created by the mod if missing. */
	public static final String CURRENCY_OBJECTIVE = "aura_points";

	/**
	 * Folder (in the server directory, next to mods/ and config/) for /aura progress export and import:
	 * players/ holds one editable file per player, backups/ a copy taken before every import.
	 */
	public static String PROGRESS_FOLDER = "aura-progress";


	/** Every player's first roll is free; each reroll after that costs this much Aura. A roll never gives an aura the player had. */
	public static int REROLL_COST = 500;

	/** Switching back to an aura you already had (/aura switch) costs this much Aura. */
	public static int SWITCH_COST = 150;

	// ---- Sneak and hold casts (CastMode / Casts) ----
	/** Master switch for the sneak and charged casts of abilities. */
	public static boolean CAST_VARIANTS_ENABLED = true;
	/** Mastery level of the aura that unlocks its sneak casts (sneak + key). */
	public static int CAST_SNEAK_MASTERY = 2;
	/** Mastery level that unlocks its charged casts (hold the key). */
	public static int CAST_CHARGED_MASTERY = 3;
	/** Ticks the key must stay down for a charged cast; a shorter press is the normal cast, fired on the release. */
	public static int CAST_CHARGE_TICKS = 10;
	/** A key kept down longer than this drops the charge (nothing fires). */
	public static int CAST_CHARGE_MAX_TICKS = 200;
	/** Cooldown multipliers of the sneak and charged casts (1 = the ability's normal cooldown). */
	public static double CAST_SNEAK_COOLDOWN_FACTOR = 1.0;
	public static double CAST_CHARGED_COOLDOWN_FACTOR = 1.25;

	// ---- Ability chains (Chains; the links are in aurapoints-chains.json) ----
	/** Master switch for ability chains (use A, then B soon after: B is chained). */
	public static boolean CHAINS_ENABLED = true;
	/** Mastery level of the aura from which its chains work. */
	public static int CHAINS_MASTERY = 1;
	/** Ticks after an ability in which the next one still chains. */
	public static int CHAINS_WINDOW_TICKS = 60;
	/** Ticks a chain's damage bonus and hit effect last, from the second ability's key press. */
	public static int CHAINS_EMPOWER_TICKS = 100;
	/** Ability hits one chain can empower. */
	public static int CHAINS_MAX_HITS = 6;
	/** The most extra damage a chain can give (0.5 = +50%), whatever the link says. */
	public static double CHAINS_MAX_BONUS = 0.5;
	/** Stack cap for chained hits (off by default): when on, a chained ability hit does at most CHAINS_STACK_CAP times its damage
	 * before any bonus (chain, passives, branch bonuses, reactions and matchups all together). Measured with /auradev chainstack. */
	public static boolean CHAINS_STACK_CAP_ENABLED = false;
	/** The cap's multiplier (2.0 = a chained hit does at most double its base damage). */
	public static double CHAINS_STACK_CAP = 2.0;

	// Fire casts
	/** Spread Shot (sneak + Fireball): this many small fireballs in a fan, this many degrees apart, each dealing this share of a fireball's damage. */
	public static int FIREBALL_SPREAD_COUNT = 3;
	public static double FIREBALL_SPREAD_DEGREES = 10;
	public static float FIREBALL_SPREAD_DAMAGE_FACTOR = 0.5f;
	/** Meteor (hold Fireball): damage and speed factors, and the blast radius that burns and hurts everything around the impact. */
	public static float FIREBALL_CHARGED_DAMAGE_FACTOR = 1.6f;
	public static double FIREBALL_CHARGED_SPEED_FACTOR = 0.7;
	public static double FIREBALL_CHARGED_BLAST_RADIUS = 2.5;
	/** Flame Ward (sneak + Heat Wave): a ring of fire this far around you, no knockback, this share of a Heat Wave's damage. */
	public static double HEAT_WAVE_WARD_RADIUS = 2.5;
	public static float HEAT_WAVE_WARD_DAMAGE_FACTOR = 0.5f;
	/** Inferno Wave (hold Heat Wave): radius, damage and burn-time factors. */
	public static double HEAT_WAVE_CHARGED_RADIUS_FACTOR = 1.5;
	public static float HEAT_WAVE_CHARGED_DAMAGE_FACTOR = 1.25f;
	public static float HEAT_WAVE_CHARGED_BURN_FACTOR = 2.0f;
	/** Flame Cloak (sneak + Fire Bending): Fire Resistance for this long; enemies this close catch fire for this many seconds. */
	public static int FIRE_BENDING_CLOAK_TICKS = 100;
	/** Forge: a running Flame Cloak smelts dropped items within this many blocks (ore, raw food, sand...), at most this many items per cloak (0 = off). */
	public static double FIRE_BENDING_CLOAK_SMELT_RADIUS = 2.5;
	public static int FIRE_BENDING_CLOAK_SMELT_ITEMS = 16;
	public static double FIRE_BENDING_CLOAK_RADIUS = 2.0;
	public static float FIRE_BENDING_CLOAK_BURN_SECONDS = 2.0f;

	// Water casts
	/** Undertow (sneak + Shockwave): pulls enemies in this hard instead of pushing, with this share of the damage, and soaks them (Wet). */
	public static double SHOCKWAVE_PULL_STRENGTH = 1.2;
	public static float SHOCKWAVE_PULL_DAMAGE_FACTOR = 0.5f;
	/** Tidal Slam (hold Shockwave): radius, knockback and damage factors. */
	public static double SHOCKWAVE_CHARGED_RADIUS_FACTOR = 1.5;
	public static double SHOCKWAVE_CHARGED_KNOCKBACK_FACTOR = 1.6;
	public static float SHOCKWAVE_CHARGED_DAMAGE_FACTOR = 1.25f;
	/** Mending Tide (sneak + Healing Tide): allies only (not you), one Regeneration level higher, wider by this factor. */
	public static double HEALING_TIDE_MENDING_RADIUS_FACTOR = 1.3;
	/** Spring (hold Healing Tide): a healing pool at your feet for this long and this wide, Regeneration I to friends inside every second. */
	public static int HEALING_TIDE_SPRING_TICKS = 160;
	public static double HEALING_TIDE_SPRING_RADIUS = 3.0;
	/** Diver's Bubble (sneak + Abyssal Bubble): Water Breathing and Slow Falling for this long; this share of the bubble's cooldown. */
	public static int BUBBLE_SELF_TICKS = 600;
	public static double BUBBLE_SELF_COOLDOWN_FACTOR = 0.5;

	// Shadow casts
	/** Backstep (sneak + Dash): a dash backwards at this share of the strength, invisible this many ticks, this share of the cooldown. */
	public static double DASH_BACKSTEP_FACTOR = 0.7;
	public static int DASH_BACKSTEP_INVIS_TICKS = 20;
	public static double DASH_BACKSTEP_COOLDOWN_FACTOR = 0.6;
	/** Phase Dash (hold Dash): strength factor; for this many ticks, enemies you pass through take this damage and are blinded this long. */
	public static double DASH_PHASE_STRENGTH_FACTOR = 1.5;
	public static float DASH_PHASE_DAMAGE = 3.0f;
	public static int DASH_PHASE_TICKS = 8;
	public static int DASH_PHASE_BLIND_TICKS = 30;
	/** Decoy (sneak + Vanish): also leaves a shadow clone standing where you were, for this long. */
	public static int VANISH_DECOY_TICKS = 80;
	/** Deep Vanish (hold Vanish): lasts this many times longer, but gives no Speed. */
	public static double VANISH_CHARGED_DURATION_FACTOR = 1.6;

	// Wind casts (Wind's keys hold already, so only sneak casts)
	/** Tailwind (sneak + Dash, Wind): Speed this strong (0 = Speed I) for this long; this share of the Dash cooldown. */
	public static int WIND_TAILWIND_AMPLIFIER = 1;
	public static int WIND_TAILWIND_TICKS = 100;
	public static double WIND_TAILWIND_COOLDOWN_FACTOR = 0.6;
	/** Gust (sneak + Super Wind Charge): a push on yourself (or the boat you ride, or your glide) along your look, this strong; no fall damage from it. */
	public static double WIND_GUST_PUSH = 1.3;
	public static double WIND_GUST_COOLDOWN_FACTOR = 0.5;

	// Frost casts
	/** Frost Path (sneak + Ice Spike): for this long, still water this far around your feet freezes under you (frosted ice, it melts again). */
	public static int FROST_PATH_TICKS = 200;
	public static int FROST_PATH_RADIUS = 1;
	public static double FROST_PATH_COOLDOWN_FACTOR = 0.5;
	/** Frost Path also puts out fire blocks this many blocks around you, and yourself (0 = off). */
	public static int FROST_PATH_DOUSE_RADIUS = 2;

	// Thunder casts
	/** Static Rush (sneak + Thunderbolt): Speed this strong (0 = Speed I) for this long. */
	public static int THUNDERBOLT_RUSH_AMPLIFIER = 1;
	public static int THUNDERBOLT_RUSH_TICKS = 100;
	public static double THUNDERBOLT_RUSH_COOLDOWN_FACTOR = 0.5;
	/** Static Rush while riding: your minecart is pushed along its way every tick by this much, your boat is kept at least this fast x 10 along your look (0 = off). */
	public static double THUNDERBOLT_RUSH_VEHICLE_PUSH = 0.06;
	/** Chain Lightning (hold Thunderbolt): a bolt at the first enemy in this range that jumps on to this many more within this radius, this damage each, no leap. */
	public static double THUNDERBOLT_CHAIN_RANGE = 24;
	public static int THUNDERBOLT_CHAINBOLT_TARGETS = 4;
	public static double THUNDERBOLT_CHAINBOLT_RADIUS = 6;
	public static float THUNDERBOLT_CHAIN_DAMAGE = 6f;
	/** Lightning Step (sneak + Chidori): a blink this far along your look (it stops short of blocks). */
	public static double CHIDORI_STEP_DISTANCE = 6;
	public static double CHIDORI_STEP_COOLDOWN_FACTOR = 0.5;

	// Verdant casts
	/** Harvest Hook (sneak + Vine Hook): dropped items and animals within this range in front of you are drawn to you. */
	public static double VINE_HOOK_HARVEST_RANGE = 12;
	public static double VINE_HOOK_HARVEST_COOLDOWN_FACTOR = 0.5;
	/** Long Hook (hold Vine Hook): range and damage factors. */
	public static double VINE_HOOK_CHARGED_RANGE_FACTOR = 1.6;
	public static float VINE_HOOK_CHARGED_DAMAGE_FACTOR = 1.25f;
	/** Overgrowth (sneak + Entanglement): crops, saplings and the like within this radius of the aimed spot grow as if bonemealed, each with this chance. */
	public static int ENTANGLE_GROW_RADIUS = 4;
	public static double ENTANGLE_GROW_CHANCE = 0.6;
	public static double ENTANGLE_GROW_COOLDOWN_FACTOR = 0.5;
	/** Thicket (hold Entanglement): this many extra traps beside the aimed one, this far apart. */
	public static int ENTANGLE_CHARGED_EXTRA_TRAPS = 2;
	public static double ENTANGLE_CHARGED_SPREAD = 2.5;
	/** Venom Spit (sneak + Verdant Viper): a quick spit at the first enemy in this range: this damage and Poison for this long; you stay free to move. */
	public static double VIPER_SPIT_RANGE = 16;
	public static float VIPER_SPIT_DAMAGE = 2f;
	public static int VIPER_SPIT_POISON_TICKS = 100;
	public static double VIPER_SPIT_COOLDOWN_FACTOR = 0.5;

	// Earth casts
	/** Catapult (sneak + Pillar Lift): a pillar under yourself only, launching you this many times higher; this share of the cooldown. */
	public static double EARTH_CATAPULT_LAUNCH_FACTOR = 1.6;
	public static double EARTH_CATAPULT_COOLDOWN_FACTOR = 0.5;
	/** Titan Pillar (hold Pillar Lift): this tall, standing this long, with damage and launch factors. */
	public static float EARTH_PILLAR_CHARGED_HEIGHT = 3.8f;
	public static int EARTH_PILLAR_CHARGED_HOLD_TICKS = 60;
	public static float EARTH_PILLAR_CHARGED_DAMAGE_FACTOR = 1.4f;
	public static double EARTH_PILLAR_CHARGED_LAUNCH_FACTOR = 1.3;
	/** Great Boulder (hold Boulder Toss): this many times bigger, with damage and splash-radius factors. */
	public static float EARTH_BOULDER_CHARGED_SCALE = 1.5f;
	public static float EARTH_BOULDER_CHARGED_DAMAGE_FACTOR = 1.5f;
	public static double EARTH_BOULDER_CHARGED_SPLASH_FACTOR = 1.5;
	/** Tunnel (sneak + Quake): a 3x3 passage this many blocks ahead through plain stone, dirt, sand and gravel; drops only if set; never in the arena. */
	public static int EARTH_TUNNEL_LENGTH = 6;
	public static boolean EARTH_TUNNEL_DROPS = false;
	/** Rubble Spray (sneak + Boulder Toss, 5.28): EARTH_RUBBLE_COUNT small rocks thrown at once in a fan EARTH_RUBBLE_SPREAD_DEGREES apart,
	 * no pick-up; each hits for EARTH_RUBBLE_DAMAGE_FACTOR of a boulder (no splash) and flies EARTH_RUBBLE_RANGE blocks at most. */
	public static int EARTH_RUBBLE_COUNT = 3;
	public static double EARTH_RUBBLE_SPREAD_DEGREES = 12;
	public static float EARTH_RUBBLE_DAMAGE_FACTOR = 0.4f;
	public static float EARTH_RUBBLE_SCALE = 0.45f;
	public static double EARTH_RUBBLE_RANGE = 16;
	public static double EARTH_RUBBLE_COOLDOWN_FACTOR = 0.6;
	public static double EARTH_TUNNEL_COOLDOWN_FACTOR = 0.5;
	/** Great Quake (hold Quake): radius and damage factors. */
	public static double EARTH_QUAKE_CHARGED_RADIUS_FACTOR = 1.5;
	public static float EARTH_QUAKE_CHARGED_DAMAGE_FACTOR = 1.25f;

	// Light casts
	/** Guiding Light (sneak + Radiant Pulse): Night Vision for you and every friend within the pulse's radius, this long. */
	public static int LIGHT_GUIDING_TICKS = 600;
	public static double LIGHT_GUIDING_COOLDOWN_FACTOR = 0.5;
	/** Radiant Burst (hold Radiant Pulse): the pulse's radius, heal and undead damage times this. */
	public static double LIGHT_PULSE_CHARGED_FACTOR = 1.5;
	/** Spotlight (sneak + Solar Flash): no damage or blindness, but Glowing this many times longer. */
	public static double LIGHT_SPOTLIGHT_GLOW_FACTOR = 3.0;
	public static double LIGHT_SPOTLIGHT_COOLDOWN_FACTOR = 0.5;
	/** Nova (hold Solar Flash): cone-angle, blindness and damage factors. */
	public static double LIGHT_FLASH_CHARGED_ANGLE_FACTOR = 1.5;
	public static double LIGHT_FLASH_CHARGED_BLIND_FACTOR = 2.0;
	public static float LIGHT_FLASH_CHARGED_DAMAGE_FACTOR = 1.25f;
	/** Mending Beam (sneak + Prism Beam): the first ally in your sights (beam range) is healed this much and given Regeneration this long. */
	public static float LIGHT_MEND_HEAL = 6f;
	public static int LIGHT_MEND_REGEN_TICKS = 100;
	public static double LIGHT_MEND_COOLDOWN_FACTOR = 0.5;

	// Blood casts
	/** Transfusion (sneak + Hemorrhage): every bleeding enemy within this radius stops bleeding, takes this damage and heals you this much, each. */
	public static double BLOOD_TRANSFUSION_RADIUS = 8;
	public static float BLOOD_TRANSFUSION_DAMAGE = 3f;
	public static float BLOOD_TRANSFUSION_HEAL = 2f;
	public static double BLOOD_TRANSFUSION_COOLDOWN_FACTOR = 0.5;
	/** Deep Cut (hold Hemorrhage): damage and bleed-length factors. */
	public static float BLOOD_HEMO_CHARGED_DAMAGE_FACTOR = 1.5f;
	public static double BLOOD_HEMO_CHARGED_BLEED_FACTOR = 2.0;
	/** Lifeline (sneak + Blood Tether): the ally in your sights gets Regeneration (this level, 0 = I) and Resistance I, this long. */
	public static int BLOOD_LIFELINE_TICKS = 160;
	public static int BLOOD_LIFELINE_REGEN_AMPLIFIER = 1;
	public static double BLOOD_LIFELINE_COOLDOWN_FACTOR = 0.5;
	/** Lifeline also works on your own tamed animals. */
	public static boolean BLOOD_LIFELINE_PETS = true;
	/** Leech (hold Blood Tether): drain and heal-share factors. */
	public static float BLOOD_TETHER_CHARGED_DRAIN_FACTOR = 1.5f;
	public static double BLOOD_TETHER_CHARGED_HEAL_FACTOR = 1.5;
	/** Pinprick (sneak + Crimson Sacrifice): this share of the health cost for this share of the empowered hits; this share of the cooldown. */
	public static double BLOOD_PINPRICK_COST_FACTOR = 0.5;
	public static double BLOOD_PINPRICK_HITS_FACTOR = 0.5;
	public static double BLOOD_PINPRICK_COOLDOWN_FACTOR = 0.5;

	/** Aura price of the first skill point bought with /aura redeem. */
	public static int SKILL_POINT_BASE_COST = 20;

	/** Each skill point already bought raises the price of the next one by this much. */
	public static int SKILL_POINT_COST_STEP = 1;

	/** /aura shop (active abilities): price of the first one on your aura, and how much each active you already own on it adds. */
	public static int SHOP_BASE_PRICE = 200;
	public static int SHOP_PRICE_STEP = 50;

	// ---------------------------------------------------------------
	// Bosses
	// ---------------------------------------------------------------

	/**
	 * Aura handed to every nearby player when a boss in #aurapoints:bosses dies.
	 * 0 = the mod pays nothing and the boss datapack pays per boss instead.
	 */
	public static int BOSS_AURA_PER_KILL = 0;

	/** Players within this many blocks of a dying boss share the reward and unlock the PvP tree. */
	public static double BOSS_REWARD_RADIUS = 64.0;

	/** Scoreboard objective the Boss Sigil sets to 0 for its user (read by the boss datapack). */
	public static final String BOSS_OBJECTIVE = "aura_boss";

	/** Boss Sigil cooldown, so holding right-click doesn't use up the whole stack (1 s). */
	public static int BOSS_SIGIL_COOLDOWN_TICKS = 20;

	// ---------------------------------------------------------------
	// Rokaka Fruit / wipe
	// ---------------------------------------------------------------

	/** Ticks the player has to confirm the Rokaka Fruit by using it a second time (10 s). */
	public static int FRUIT_CONFIRM_TICKS = 20 * 10;
	/** Ticks after arming before a confirming use counts (2 s). */
	public static int FRUIT_ARM_TICKS = 20 * 2;
	/**
	 * Fruit uses closer together than this are one held press (holding right-click repeats the
	 * use every 4 ticks), so a held button can never confirm. Confirming needs a fresh click (1 s).
	 */
	public static int FRUIT_HOLD_GAP_TICKS = 20;

	/**
	 * Bump this number to reset every player once on their next login
	 * (aura, free roll, Aura balance, skill trees, awakenings, mastery, cosmetics,
	 * weeklies, Trials/Feats). 5 = full reset 2026-11-01. New players pass through
	 * the same path, which also locks the PvP tree for them.
	 */
	public static final int WIPE_VERSION = 5;

	/**
	 * Every ability's own damage (Shockwave, Heat Wave, Dash Dive, Fireball, Fire Bending, Abyssal Bubble)
	 * is multiplied by this against the easy monsters in #aurapoints:easy_mobs (zombies, skeletons,
	 * spiders, creepers...), so abilities are worth using on them. 1.0 = no bonus.
	 */
	public static float EASY_MOB_DAMAGE_MULTIPLIER = 1.5f;
	/**
	 * Every ability's own damage against non-player targets (monsters, animals, arena and rift champions) is
	 * multiplied by this, on top of EASY_MOB_DAMAGE_MULTIPLIER, except entities in #aurapoints:boss. 1.0 = no buff.
	 */
	public static float ABILITY_PVE_DAMAGE_MULTIPLIER = 1.25f;
	/**
	 * Every aura's look on its holder (ability/AuraHalo): a halo above the head that drips the aura's
	 * particles, and specks circling the body. Redrawn every INTERVAL_TICKS; HALO_POINTS specks in a
	 * ring of HALO_RADIUS blocks; DROP_MULTIPLIER scales how often it drips (0 = never). The holder
	 * sees SELF_SHARE of their own (0 = none, 1 = all) - everyone else sees all of it.
	 */
	public static boolean AURA_EFFECT_ENABLED = true;
	/** Show every player's aura above their name ("❄ Frost ❄"). Players can also hide them for themselves in their client config. */
	public static boolean AURA_NAMETAG_ENABLED = true;
	public static int AURA_EFFECT_INTERVAL_TICKS = 2;
	public static int AURA_EFFECT_HALO_POINTS = 10;
	public static double AURA_EFFECT_HALO_RADIUS = 0.35;
	public static double AURA_EFFECT_DROP_MULTIPLIER = 1.0;
	public static double AURA_EFFECT_SELF_SHARE = 0.0;
	/**
	 * Every ability's own damage against PLAYERS, for every aura, is multiplied by this (PvP balance;
	 * 0.8 = 20% less, 1.0 = unchanged). Melee hits and passive bonuses on them are not abilities.
	 */
	public static float ABILITY_PLAYER_DAMAGE_MULTIPLIER = 1.0f;
	/**
	 * Elemental matchups between players (Fire beats Frost, Water beats Fire): an aura that is strong
	 * against the target's aura deals EFFECTIVE_MULTIPLIER times the damage (melee, projectiles and
	 * abilities alike); one that is weak against it deals RESISTED_MULTIPLIER times (1.0 = normal).
	 */
	public static double AURA_EFFECTIVE_MULTIPLIER = 1.25;
	public static double AURA_RESISTED_MULTIPLIER = 1.0;
	/**
	 * Ability damage ignores the target's protection enchantments (Protection, Blast/Fire/Projectile
	 * Protection, ...) - armor points, Resistance and absorption hearts still count. Melee hits don't.
	 */
	public static boolean ABILITY_IGNORES_PROTECTION = true;

	/** Accessory slots left of the armor in the inventory (0 = none, at most AccessorySlots.MAX = 12). */
	public static int ACCESSORY_SLOTS = 2;
	/** true: one item per accessory slot. false: whole stacks fit. */
	public static boolean ACCESSORY_SINGLE_ITEM = true;

	// ---------------------------------------------------------------
	// Passive abilities
	// ---------------------------------------------------------------

	/** Lifesteal (every aura has it): fraction of dealt damage returned as healing. Mobs only, never players. */
	public static float LIFESTEAL_FRACTION = 0.20f;

	/** Berserker: max damage multiplier at 1 HP (interpolated from 1.0 at full HP). 1.60 = up to +60%. */
	public static double BERSERKER_MAX_DAMAGE_MULTIPLIER = 1.60;

	/** Bloodrush: duration of Speed + Haste granted after a player kill, in ticks. */
	public static int BLOODRUSH_DURATION_TICKS = 20 * 5;
	/** Bloodrush: amplifier for both effects (0 = level I). */
	public static int BLOODRUSH_AMPLIFIER = 1;

	/**
	 * Nightstalker: Night Vision all the time (no icon; each player can switch it off with /aura nightvision), and
	 * more melee damage the darker it is where you stand: DAMAGE_PERCENT (0.25 = +25%) at light 0, falling evenly to
	 * nothing above SHADOW_NIGHTSTALKER_MAX_LIGHT.
	 */
	public static int SHADOW_NIGHTSTALKER_MAX_LIGHT = 7;
	public static double SHADOW_NIGHTSTALKER_DAMAGE_PERCENT = 0.25;
	public static boolean SHADOW_NIGHTSTALKER_NIGHT_VISION = true;

	/** Iron Skin: fraction of incoming damage reduced, from every source including magic. */
	public static float IRON_SKIN_DAMAGE_REDUCTION = 0.20f;

	/** Executioner: bonus damage multiplier against targets at or below the HP threshold. */
	public static float EXECUTIONER_DAMAGE_MULTIPLIER = 1.35f;
	public static float EXECUTIONER_HP_THRESHOLD_FRACTION = 0.30f;

	/**
	 * When Berserker and Executioner both boost the same hit, the combined BONUS
	 * is scaled by this. 0.70 = the bonus is cut by 30% (2.16x becomes 1.81x at most).
	 */
	public static double FIRE_COMBO_BONUS_FACTOR = 0.70;

	/** Gale Rider: damage multiplier while gliding with an elytra. 1.30 = +30%. */
	public static float GALE_RIDER_DAMAGE_MULTIPLIER = 1.30f;

	/** Featherfall: fall damage multiplier (0.5 = half), plus slow falling while sneaking in mid-air. */
	public static float FEATHERFALL_DAMAGE_MULTIPLIER = 0.5f;

	/** Flow: in water or rain - Regeneration I, water breathing and Dolphin's Grace. */
	public static int FLOW_REGEN_AMPLIFIER = 0;
	/**
	 * Flow also makes you stronger and quicker: in the rain you deal RAIN_DAMAGE_BONUS more damage
	 * (0.15 = 15%, hits and abilities alike) and your ability cooldowns are RAIN_COOLDOWN_REDUCTION
	 * shorter; in water, the WATER_ values instead. A cooldown is shortened when the ability is used,
	 * by where you are at that moment.
	 */
	public static double FLOW_RAIN_DAMAGE_BONUS = 0.15;
	public static double FLOW_WATER_DAMAGE_BONUS = 0.25;
	public static double FLOW_RAIN_COOLDOWN_REDUCTION = 0.15;
	public static double FLOW_WATER_COOLDOWN_REDUCTION = 0.25;

	// ---------------------------------------------------------------
	// Active abilities (numbers are first guesses - tune freely)
	// ---------------------------------------------------------------

	/** Phantom Step (sneak while falling): invisibility after a negated landing, and minimum fall distance. */
	public static int PHANTOM_STEP_INVIS_TICKS = 20 * 3;
	public static float PHANTOM_STEP_MIN_FALL_DISTANCE = 3.0f;

	/**
	 * Shockwave: radius, damage, knockback strength and cooldown. DAMAGE is what a target right
	 * next to you takes; it falls off with distance down to EDGE_DAMAGE_FRACTION of it at the edge
	 * of the radius (0.25 = a quarter, 1 = no falloff). FALLOFF_CURVE shapes the drop: 1 = even,
	 * above 1 = stays strong longer and drops near the edge, below 1 = drops quickly close in.
	 */
	public static double SHOCKWAVE_RADIUS = 6.0;
	public static float SHOCKWAVE_DAMAGE = 4.0f;
	public static double SHOCKWAVE_EDGE_DAMAGE_FRACTION = 0.25;
	public static double SHOCKWAVE_FALLOFF_CURVE = 1.0;
	public static double SHOCKWAVE_KNOCKBACK = 1.6;
	public static int SHOCKWAVE_COOLDOWN_TICKS = 20 * 30;

	/** Vanish: invisibility + speed duration and cooldown. */
	public static int VANISH_DURATION_TICKS = 20 * 6;
	public static int VANISH_COOLDOWN_TICKS = 20 * 45;
	/** Speed level while vanished (2 = Speed III). */
	public static int VANISH_SPEED_AMPLIFIER = 2;
	/** Vanish Step: extra vanish time per Phantom Step landing while vanished. */
	public static int VANISH_STEP_EXTEND_TICKS = 20 * 4;

	/** Shadow cloak (any invisibility on a Shadow player hides armor and gear): black floor trail every N ticks while moving. */
	public static int SHADOW_TRAIL_INTERVAL_TICKS = 2;
	/** Floor trail particles per burst. */
	public static int SHADOW_TRAIL_PARTICLES = 6;
	/** Outline specks drawn on the cloaked player's silhouette every 2 ticks (0 = no outline). */
	public static int SHADOW_OUTLINE_PARTICLES = 5;

	/** Dash: forward velocity and cooldown. */
	public static double DASH_STRENGTH = 1.9;
	public static int DASH_COOLDOWN_TICKS = 20 * 10;
	/** Dashing while gliding with an elytra is a weak boost along your look direction (this much added speed) with its own cooldown, separate from the ground Dash. */
	public static double DASH_ELYTRA_BOOST = 0.6;
	public static int DASH_ELYTRA_COOLDOWN_TICKS = 20 * 5;

	/**
	 * Shadow Dive (Dash follow-up): within DASH_DIVE_WINDOW_TICKS after a Dash, while at least
	 * DASH_DIVE_MIN_HEIGHT blocks above the ground, Dash again to slam down at DASH_DIVE_SPEED.
	 * Landing: no fall damage, and a weak shockwave DASH_DIVE_SHOCKWAVE_FORWARD blocks in front.
	 */
	public static int DASH_DIVE_WINDOW_TICKS = 30;
	public static double DASH_DIVE_MIN_HEIGHT = 4.0;
	public static double DASH_DIVE_SPEED = 2.2;
	public static double DASH_DIVE_SHOCKWAVE_FORWARD = 1.5;
	public static double DASH_DIVE_SHOCKWAVE_RADIUS = 3.0;
	public static float DASH_DIVE_SHOCKWAVE_DAMAGE = 2.0f;
	/** The landing hits harder the higher the dive started: SHOCKWAVE_DAMAGE + PER_BLOCK for every block dived, at most DAMAGE_MAX. */
	public static float DASH_DIVE_DAMAGE_PER_BLOCK = 0.25f;
	public static float DASH_DIVE_DAMAGE_MAX = 8.0f;
	public static double DASH_DIVE_SHOCKWAVE_KNOCKBACK = 0.7;
	/** Dash cooldown after a Shadow Dive, counted from the landing (replaces the normal one). */
	public static int DASH_DIVE_COOLDOWN_TICKS = 20 * 20;

	/** Double Jump (press jump again in mid-air): upward velocity and cooldown. One per landing. */
	public static double DOUBLE_JUMP_VELOCITY = 0.75;
	public static int DOUBLE_JUMP_COOLDOWN_TICKS = 20 * 3;
	/** Minimum time in the air before a jump press counts as a double jump (3 ticks = 0.15 s). */
	public static int DOUBLE_JUMP_MIN_AIR_TICKS = 3;
	/**
	 * Jump while gliding with an elytra: a small lift straight up (no forward push). Any downward speed
	 * is cancelled first, then this much upward speed is added. Own cooldown, separate from the ground Double Jump.
	 */
	public static double DOUBLE_JUMP_ELYTRA_LIFT = 0.45;
	public static int DOUBLE_JUMP_ELYTRA_COOLDOWN_TICKS = 20 * 4;

	/** Super Wind Charge: power compared to a normal wind charge (radius and knockback), and cooldown. */
	public static float SUPER_WIND_CHARGE_POWER = 2.0f;
	public static int SUPER_WIND_CHARGE_COOLDOWN_TICKS = 20 * 20;
	/** Ticks from the key press until the charge leaves the hand, matching the animation (0 = at once). */
	public static int SUPER_WIND_CHARGE_THROW_DELAY_TICKS = 2;

	/**
	 * Wind launch: holding the Dash key for HOLD_TICKS (Wind aura only) blasts you straight up at VELOCITY and shoves
	 * everything within RADIUS away (KNOCKBACK sideways + LIFT up, no damage). A tap still dashes, on release.
	 * Own COOLDOWN, separate from Dash. ALLOWS_DIVE: a Dash press high up right after the launch dives (like after a Dash).
	 * false (ENABLED): Dash always dashes on press.
	 */
	public static boolean WIND_LAUNCH_ENABLED = true;
	public static int WIND_LAUNCH_HOLD_TICKS = 10;
	public static double WIND_LAUNCH_VELOCITY = 1.5;
	public static double WIND_LAUNCH_RADIUS = 4.0;
	public static double WIND_LAUNCH_KNOCKBACK = 0.9;
	public static double WIND_LAUNCH_LIFT = 0.3;
	public static int WIND_LAUNCH_COOLDOWN_TICKS = 20 * 20;
	public static boolean WIND_LAUNCH_NO_FALL_DAMAGE = true;
	public static boolean WIND_LAUNCH_ALLOWS_DIVE = true;
	/** Holding Dash while gliding with an elytra boosts you along your look direction instead: this much added speed (flight set cooldown). */
	public static double WIND_LAUNCH_ELYTRA_BOOST = 2.2;
	public static int WIND_LAUNCH_ELYTRA_COOLDOWN_TICKS = 20 * 12;

	/**
	 * Air Bending: holding the Super Wind Charge key for HOLD_TICKS (a tap still throws the charge) gathers a ball of wind
	 * HOLD_DISTANCE blocks in front of you. Swing it around to charge it like Fire Bending (READY_DEGREES to fire,
	 * FULL_DEGREES for full power, at most MAX_DEGREES_PER_TICK counted per tick); press again to fire it, at SPEED
	 * blocks per tick up to RANGE. Where it hits, everything within BLAST_RADIUS is hurled away (KNOCKBACK, sideways
	 * speed) and up (LIFT) and takes DAMAGE; READY_FACTOR is the strength when just ready (1.0 at full).
	 * SELF_FACTOR: how hard your own blast throws you if you are inside it (0 = never), with no fall damage after.
	 * Not fired within MAX_HOLD_TICKS, it fades. COOLDOWN starts at the shot or fade (it uses Super Wind Charge's cooldown).
	 */
	public static boolean AIR_BENDING_ENABLED = true;
	public static int AIR_BENDING_HOLD_TICKS = 10;
	public static double AIR_BENDING_HOLD_DISTANCE = 2.5;
	/** The held wind charge has wind specks circling it: START_SIZE blocks out at first, growing to FULL_SIZE at full charge. */
	public static double AIR_BENDING_START_SIZE = 0.25;
	public static double AIR_BENDING_FULL_SIZE = 0.6;
	/**
	 * FULL_RAISED: once fully charged, you raise your right arm out to the side and the wind charge sits on your
	 * hand (the shot still goes where your crosshair points). The arm's angles, in degrees: RAISED_OUT_DEGREES up
	 * and out to the side from hanging (90 = level with the shoulder, 180 = straight up), RAISED_FORWARD_DEGREES
	 * swung forward. RAISED_DROP_PIXELS moves the whole arm down your side (1 pixel = 1/16 of the skin; the
	 * shoulder is at pixel 2, the waist at about 10, max 20). The charge is placed on the hand with the same
	 * values, so arm and charge always match.
	 */
	public static boolean AIR_BENDING_FULL_RAISED = true;
	public static double AIR_BENDING_RAISED_OUT_DEGREES = 150.0;
	public static double AIR_BENDING_RAISED_FORWARD_DEGREES = 40.0;
	public static double AIR_BENDING_RAISED_DROP_PIXELS = 5.0;
	/** The whole raised arm moved this many pixels to the front of the body (0..10). */
	public static double AIR_BENDING_RAISED_FORWARD_PIXELS = 2.0;
	/** ... and this many pixels out to the right (0..10). Both go in half-pixel steps. */
	public static double AIR_BENDING_RAISED_RIGHT_PIXELS = 1.5;
	/** The raised arm turned about its own length (degrees): 180 = palm the other way, so a held item points up instead of down. */
	public static double AIR_BENDING_RAISED_TWIST_DEGREES = 180.0;
	/** Fully charged, you only see this share of the wind circling your own charge (0 = none, 1 = all); everyone else sees it all. */
	public static double AIR_BENDING_HOLDER_PARTICLES = 0.35;
	public static double AIR_BENDING_READY_DEGREES = 500.0;
	public static double AIR_BENDING_FULL_DEGREES = 1000.0;
	public static double AIR_BENDING_MAX_DEGREES_PER_TICK = 45.0;
	public static int AIR_BENDING_MAX_HOLD_TICKS = 20 * 20;
	public static int AIR_BENDING_COOLDOWN_TICKS = 20 * 30;
	public static double AIR_BENDING_RANGE = 30.0;
	public static double AIR_BENDING_SPEED = 3.0;
	public static double AIR_BENDING_BLAST_RADIUS = 5.0;
	public static double AIR_BENDING_KNOCKBACK = 3.0;
	public static double AIR_BENDING_LIFT = 1.6;
	public static float AIR_BENDING_DAMAGE = 4.0f;
	public static double AIR_BENDING_READY_FACTOR = 0.5;
	public static double AIR_BENDING_SELF_FACTOR = 0.7;

	/** Healing Tide: Regeneration for you and every friendly player within the radius (outside the arena everyone, in it only teammates). */
	public static double HEALING_TIDE_RADIUS = 8.0;
	public static int HEALING_TIDE_DURATION_TICKS = 20 * 5;
	public static int HEALING_TIDE_AMPLIFIER = 1; // Regeneration II
	public static int HEALING_TIDE_COOLDOWN_TICKS = 20 * 40;
	/** true: also clears every negative effect (poison, wither, slowness...) from every friend it reaches. */
	public static boolean HEALING_TIDE_CLEANSE = true;
	/** The caster alone also gets Resistance (AMPLIFIER 0 = Resistance I) for this long (0 = none). */
	public static int HEALING_TIDE_RESISTANCE_DURATION_TICKS = 20 * 6;
	public static int HEALING_TIDE_RESISTANCE_AMPLIFIER = 0;

	/** Fireball: a blaze fireball (5 s burning, never sets blocks on fire) and cooldown. */
	public static int FIREBALL_COOLDOWN_TICKS = 20 * 15;

	/** Aura branches (5.9.0, ability/Branch): switch them all off here. A branch needs this Mastery level on its aura. */
	public static boolean BRANCHES_ENABLED = true;
	public static int BRANCH_MASTERY_REQUIRED = 5;
	/** Aura price of switching to another branch (the first pick on an aura is free). */
	public static int BRANCH_SWITCH_COST = 300;

	/** Fire - Blue Flame: Fireball speed x this, passes through the first target; cooldowns. */
	public static double FIRE_BLUE_FLAME_FIREBALL_SPEED = 1.5;
	public static boolean FIRE_BLUE_FLAME_PIERCE = true;
	public static int FIRE_BLUE_FLAME_FIREBALL_COOLDOWN_TICKS = 20 * 11;
	public static int FIRE_BLUE_FLAME_HEAT_WAVE_COOLDOWN_TICKS = 20 * 31;
	/** Fire Bending shot damage for Blue Flame (see FIRE_BENDING_DAMAGE_CLOSE / FAR for the base). */
	public static float FIRE_BLUE_FLAME_BENDING_DAMAGE_CLOSE = 14.0f;
	public static float FIRE_BLUE_FLAME_BENDING_DAMAGE_FAR = 6.0f;
	/** Scorch (Blue Flame passive): burning targets take this much more damage from you (0.20 = +20%). */
	public static double SCORCH_BONUS = 0.20;

	/** Fire - Magma: pools (radius in blocks, life and damage tick in ticks) and Resistance for the owner standing in one. */
	public static int FIRE_MAGMA_FIREBALL_COOLDOWN_TICKS = 20 * 18;
	public static double FIRE_MAGMA_POOL_RADIUS = 2.0;
	public static int FIRE_MAGMA_POOL_TICKS = 20 * 6;
	public static int FIRE_MAGMA_POOL_INTERVAL_TICKS = 10;
	public static float FIRE_MAGMA_POOL_DAMAGE = 1.0f;
	public static float FIRE_MAGMA_POOL_BURN_SECONDS = 3.0f;
	public static int FIRE_MAGMA_RESISTANCE_AMPLIFIER = 0;
	/** Heat Wave leaves this many pools at random spots inside the wave; the Inferno Slam one pool of INFERNO_POOL_RADIUS. */
	public static int FIRE_MAGMA_HEAT_WAVE_POOLS = 3;
	public static double FIRE_MAGMA_HEAT_WAVE_POOL_RADIUS = 1.6;
	public static double FIRE_MAGMA_INFERNO_POOL_RADIUS = 4.0;

	/**
	 * Fire - Trigger (a branch with its own kit, ability/Trigger). Prime: touch something within REACH and it is a bomb, one at a time, for BOMB_TICKS.
	 * A blast does its damage at the middle and EDGE of it at the rim, to enemies only, and never breaks a block. SELF: the share your own bombs do to you
	 * without Steady Hands.
	 */
	public static double FIRE_TRIGGER_PRIME_REACH = 5.0;
	public static int FIRE_TRIGGER_BOMB_TICKS = 60 * 20;
	public static int FIRE_TRIGGER_PRIME_COOLDOWN_TICKS = 3 * 20;
	public static double FIRE_TRIGGER_EDGE = 0.5;
	public static double FIRE_TRIGGER_SELF = 0.5;
	/** Loose Change (sneak + Prime): a coin that is a bomb already, flicked SPEED blocks a tick. */
	public static double FIRE_TRIGGER_COIN_SPEED = 0.95;
	public static float FIRE_TRIGGER_COIN_DAMAGE = 6.0f;
	public static double FIRE_TRIGGER_COIN_RADIUS = 3.0;
	public static int FIRE_TRIGGER_COIN_COOLDOWN_TICKS = 5 * 20;
	/** Exact Change (the chain): how much wider the coin's blast is when it is still in the air. */
	public static double FIRE_TRIGGER_COIN_AIR_RADIUS_FACTOR = 1.5;
	/** Don't Touch (hold Prime on something): armed after ARM_TICKS, the next enemy who touches it sets it off. */
	public static int FIRE_TRIGGER_TOUCH_ARM_TICKS = 10;
	public static float FIRE_TRIGGER_TOUCH_DAMAGE = 10.0f;
	public static double FIRE_TRIGGER_TOUCH_RADIUS = 3.0;
	public static int FIRE_TRIGGER_TOUCH_COOLDOWN_TICKS = 12 * 20;
	/** Air Bomb (hold Prime at nothing): a bubble you steer by looking, SPEED blocks a tick; it bursts when you let go, after TICKS or RANGE blocks away from you. */
	public static float FIRE_TRIGGER_AIR_DAMAGE = 8.0f;
	public static double FIRE_TRIGGER_AIR_RADIUS = 3.0;
	public static double FIRE_TRIGGER_AIR_SPEED = 0.5;
	public static int FIRE_TRIGGER_AIR_TICKS = 100;
	public static double FIRE_TRIGGER_AIR_RANGE = 32.0;
	public static int FIRE_TRIGGER_AIR_COOLDOWN_TICKS = 12 * 20;
	/** Click: the bomb goes off, wherever it is. */
	public static float FIRE_TRIGGER_CLICK_DAMAGE = 9.0f;
	public static double FIRE_TRIGGER_CLICK_RADIUS = 3.5;
	public static int FIRE_TRIGGER_CLICK_COOLDOWN_TICKS = 4 * 20;
	/** New Face (sneak + Click): a smaller blast, and you look like whoever the bomb was on for TICKS. The first hit within HIT_TICKS after you drop it yourself does HIT_BONUS more. */
	public static float FIRE_TRIGGER_FACE_DAMAGE = 5.0f;
	public static double FIRE_TRIGGER_FACE_RADIUS = 2.5;
	public static int FIRE_TRIGGER_FACE_TICKS = 10 * 20;
	public static double FIRE_TRIGGER_FACE_HIT_BONUS = 0.40;
	public static int FIRE_TRIGGER_FACE_HIT_TICKS = 30;
	public static int FIRE_TRIGGER_FACE_COOLDOWN_TICKS = 18 * 20;
	/** Seeker: a small tank that drives SPEED blocks a tick at the hottest enemy within RANGE and explodes on contact, BLASTS times, REST_TICKS apart. */
	public static float FIRE_TRIGGER_SEEKER_DAMAGE = 4.0f;
	public static double FIRE_TRIGGER_SEEKER_RADIUS = 2.0;
	public static int FIRE_TRIGGER_SEEKER_BLASTS = 3;
	public static int FIRE_TRIGGER_SEEKER_REST_TICKS = 30;
	public static int FIRE_TRIGGER_SEEKER_TICKS = 12 * 20;
	public static double FIRE_TRIGGER_SEEKER_SPEED = 0.26;
	public static double FIRE_TRIGGER_SEEKER_RANGE = 24.0;
	public static int FIRE_TRIGGER_SEEKER_COOLDOWN_TICKS = 18 * 20;
	/** Look Over Here (the chain): how much faster the Seeker is. */
	public static double FIRE_TRIGGER_SEEKER_CHAIN_SPEED_FACTOR = 1.4;
	/** Warm Spot (sneak + Seeker): the ground you look at within RANGE is hot for TICKS; the Seeker goes there first. While a Seeker is out it does not wait for the key, only its own cooldown. */
	public static double FIRE_TRIGGER_WARM_RANGE = 20.0;
	public static double FIRE_TRIGGER_WARM_RADIUS = 2.5;
	public static int FIRE_TRIGGER_WARM_TICKS = 8 * 20;
	public static int FIRE_TRIGGER_WARM_COOLDOWN_TICKS = 3 * 20;
	/** Catch (hold Seeker): the next arrow or hit within TICKS does nothing and flies back as a bomb: as hard as it was, at least MIN and at most MAX. */
	public static int FIRE_TRIGGER_CATCH_TICKS = 40;
	public static float FIRE_TRIGGER_CATCH_MIN = 4.0f;
	public static float FIRE_TRIGGER_CATCH_MAX = 14.0f;
	public static double FIRE_TRIGGER_CATCH_RADIUS = 2.0;
	public static int FIRE_TRIGGER_CATCH_COOLDOWN_TICKS = 12 * 20;
	/** Quiet Life (passive): AFTER_TICKS without a fight mobs see you only from VISIBILITY of the distance, and your next Click does BONUS more. */
	public static int FIRE_TRIGGER_QUIET_AFTER_TICKS = 5 * 20;
	public static double FIRE_TRIGGER_QUIET_VISIBILITY = 0.5;
	public static double FIRE_TRIGGER_QUIET_BONUS = 0.30;
	/** One More Time (the Ultimate): for TICKS a second press or a killing blow takes you and the enemies who were within RADIUS back; whoever hit you takes DAMAGE. */
	public static int FIRE_TRIGGER_ULT_TICKS = 200;
	public static double FIRE_TRIGGER_ULT_RADIUS = 24.0;
	public static float FIRE_TRIGGER_ULT_DAMAGE = 10.0f;

	/** Shadow - Phantom (ability/Branch, PhantomDecoy): Vanish and Dash cooldown x this, decoy lifetime, Phantom Step invisibility x this, Vanish Step extension added. */
	public static double PHANTOM_COOLDOWN_FACTOR = 0.75;
	public static int PHANTOM_DECOY_TICKS = 20 * 3;
	public static double PHANTOM_STEP_INVIS_FACTOR = 1.5;
	public static int PHANTOM_VANISH_STEP_BONUS_TICKS = 20;

	/** Frost - Glacial (ability/Branch): longer Ice Spike freeze and slow, more Ice Shell layers that rebuild slower, Shatter needs more hits. */
	public static int FROST_GLACIAL_FREEZE_TICKS = 100;
	public static double FROST_GLACIAL_SLOW_FACTOR = 1.5;
	public static int FROST_GLACIAL_SHELL_LAYERS = 5;
	public static int FROST_GLACIAL_SHELL_REBUILD_TICKS = 20 * 45;
	public static int FROST_GLACIAL_SHELL_COLD_REBUILD_TICKS = 450;
	public static int FROST_GLACIAL_SHATTER_HITS = 4;
	/** Frost - Frostbite: Shatter needs fewer hits, Brittle (Chilled targets take BRITTLE_BONUS more from you), a thinner shell and shorter freeze. */
	public static int FROST_BITE_SHATTER_HITS = 2;
	public static double BRITTLE_BONUS = 0.15;
	public static int FROST_BITE_SHELL_LAYERS = 2;
	public static int FROST_BITE_FREEZE_TICKS = 40;
	/**
	 * Frost - Skater (ability/Skater), its own kit. Glide in blocks a second: the pace it starts at, the top speed on flat ground (reached
	 * after BUILD_TICKS) and downhill; how many degrees a tick you turn at the slow and the fast end; how high a step it rolls up on top
	 * of the normal 0.6; how long the ice behind you stays (only drawn, no blocks); its cooldown once you stop.
	 */
	public static double FROST_SKATER_START_SPEED = 6.0;
	public static double FROST_SKATER_TOP_SPEED = 18.0;
	public static double FROST_SKATER_DOWNHILL_SPEED = 24.0;
	public static int FROST_SKATER_BUILD_TICKS = 6 * 20;
	public static double FROST_SKATER_TURN_SLOW = 14.0;
	public static double FROST_SKATER_TURN_FAST = 8.0;
	public static double FROST_SKATER_STEP = 0.5;
	public static int FROST_SKATER_TRAIL_TICKS = 140;
	public static int FROST_SKATER_GLIDE_COOLDOWN_TICKS = 40;
	/**
	 * Sneaking while skating = the tuck: quickly this much more top speed (1.12 = +12%), then slowly on up to TUCK_MAX for as long as
	 * they stay down; but turning only this well (0.55 = 55%).
	 */
	public static double FROST_SKATER_TUCK_SPEED = 1.12;
	public static double FROST_SKATER_TUCK_MAX = 1.35;
	public static double FROST_SKATER_TUCK_TURN = 0.55;
	/** Up a steep hill (a block every two) only this share of the top speed is left; ducking does not help there. */
	public static double FROST_SKATER_UPHILL = 0.35;
	/** A jump at this share of full speed or more is the spin jump. */
	public static double FROST_SKATER_SPIN_AT = 0.7;
	/**
	 * The timed hop: jumping again within WINDOW ticks of landing gives GAIN blocks a second, x PERFECT on the dot and up to x DROP
	 * from 6 blocks up, until MAX x the top speed, if you look within ANGLE degrees of where you fly. GAIN 0 = no timed hops.
	 */
	public static double FROST_SKATER_HOP_GAIN = 1.6;
	public static double FROST_SKATER_HOP_PERFECT = 1.5;
	public static double FROST_SKATER_HOP_DROP = 2.0;
	public static double FROST_SKATER_HOP_MAX = 1.8;
	public static int FROST_SKATER_HOP_WINDOW = 2;
	public static double FROST_SKATER_HOP_ANGLE = 30.0;
	/** Momentum: this much more damage at full speed (0.4 = +40%). */
	public static double FROST_SKATER_MOMENTUM_DAMAGE = 0.4;
	/** Hard Stop (sneak + Glide). *_MIN = standing still, the other = at full speed; Momentum comes on top of all of these. */
	public static float FROST_SKATER_STOP_DAMAGE_MIN = 1.0f;
	public static float FROST_SKATER_STOP_DAMAGE = 3.0f;
	public static double FROST_SKATER_STOP_RANGE = 6.0;
	public static int FROST_SKATER_STOP_CHILL_TICKS = 60;
	public static int FROST_SKATER_STOP_COOLDOWN_TICKS = 6 * 20;
	/** Ramp (hold Glide): the push upwards in blocks a tick, standing and at full speed (0.9 = about 4.5 blocks high). */
	public static double FROST_SKATER_RAMP_LAUNCH_MIN = 0.55;
	public static double FROST_SKATER_RAMP_LAUNCH = 0.9;
	public static int FROST_SKATER_RAMP_COOLDOWN_TICKS = 5 * 20;
	/** Skate Slash; BOOST and THRUST = blocks a second you gain. The cooldown is Spin's and Ice Lance's too. */
	public static float FROST_SKATER_SLASH_DAMAGE_MIN = 2.0f;
	public static float FROST_SKATER_SLASH_DAMAGE = 5.0f;
	public static double FROST_SKATER_SLASH_REACH = 2.2;
	public static double FROST_SKATER_SLASH_BOOST = 3.0;
	public static int FROST_SKATER_SLASH_CHILL_TICKS = 30;
	public static int FROST_SKATER_SLASH_COOLDOWN_TICKS = 6 * 20;
	/**
	 * Drop In (Ramp, then Skate Slash while still in the air): you dive, SPEED in blocks a second, and everyone round the landing is hit.
	 * The damage is the chain's "power" in aurapoints-chains.json.
	 */
	public static double FROST_SKATER_DROP_SPEED = 28.0;
	public static double FROST_SKATER_DROP_RADIUS = 3.5;
	public static double FROST_SKATER_DROP_LIFT = 0.42;
	public static int FROST_SKATER_DROP_CHILL_TICKS = 40;
	/** Spin (sneak + Skate Slash). */
	public static float FROST_SKATER_WHIRL_DAMAGE_MIN = 2.0f;
	public static float FROST_SKATER_WHIRL_DAMAGE = 3.5f;
	public static double FROST_SKATER_WHIRL_RADIUS = 3.0;
	public static double FROST_SKATER_WHIRL_KNOCKBACK = 0.95;
	/**
	 * Ice Lance (hold Skate Slash). A player it hits always costs all your speed. A mob takes MOB_DAMAGE times as much and only stops
	 * you if it survives: a kill leaves you KILL_KEEP of your speed, and from PIERCE_AT (share of the top speed) on nothing slows you.
	 */
	public static float FROST_SKATER_LANCE_DAMAGE_MIN = 3.0f;
	public static float FROST_SKATER_LANCE_DAMAGE = 7.5f;
	public static double FROST_SKATER_LANCE_MOB_DAMAGE = 1.75;
	public static double FROST_SKATER_LANCE_KILL_KEEP = 0.8;
	public static double FROST_SKATER_LANCE_PIERCE_AT = 0.93;
	public static double FROST_SKATER_LANCE_REACH = 2.6;
	public static double FROST_SKATER_LANCE_THRUST = 5.0;
	public static int FROST_SKATER_LANCE_CHILL_TICKS = 50;
	/** Slick: a patch of ice at your crosshair. The cooldown is Trail Burst's and Ice Wall's too. */
	public static double FROST_SKATER_SLICK_RADIUS = 3.0;
	public static double FROST_SKATER_SLICK_RANGE = 14.0;
	public static int FROST_SKATER_SLICK_TICKS = 8 * 20;
	public static int FROST_SKATER_SLICK_SLOW_AMPLIFIER = 1;
	public static double FROST_SKATER_SLICK_SLIDE = 0.38;
	public static int FROST_SKATER_SLICK_COOLDOWN_TICKS = 12 * 20;
	/** Trail Burst (sneak + Slick). */
	public static float FROST_SKATER_BURST_DAMAGE = 5.0f;
	public static double FROST_SKATER_BURST_REACH = 1.1;
	public static int FROST_SKATER_BURST_CHILL_TICKS = 50;
	/** Ice Wall (hold Slick), in blocks. */
	public static int FROST_SKATER_WALL_WIDTH = 7;
	public static int FROST_SKATER_WALL_HEIGHT = 3;
	public static int FROST_SKATER_WALL_TICKS = 6 * 20;
	public static int FROST_SKATER_WALL_CHILL_TICKS = 40;
	/** Avalanche, the Skater's Ultimate. SPEED in blocks a second, TURN in degrees a tick, CLIMB = how much higher than normal it steps. */
	public static int FROST_SKATER_ULT_TICKS = 6 * 20 + 10;
	public static int FROST_SKATER_ULT_LOOSE_TICKS = 45;
	public static double FROST_SKATER_ULT_SPEED = 17.0;
	public static double FROST_SKATER_ULT_TURN = 2.6;
	public static double FROST_SKATER_ULT_WIDTH = 12.0;
	public static double FROST_SKATER_ULT_HEIGHT = 4.8;
	public static double FROST_SKATER_ULT_CLIMB = 2.0;
	/** The first touch, every second in it, and coming to rest on them. */
	public static float FROST_SKATER_ULT_HIT_DAMAGE = 5.0f;
	public static float FROST_SKATER_ULT_DRAG_DAMAGE = 1.0f;
	public static float FROST_SKATER_ULT_BURY_DAMAGE = 4.0f;
	/** Buried: this long at most, or until this many key presses (players), or until they are hit. */
	public static int FROST_SKATER_ULT_BURY_TICKS = 100;
	public static int FROST_SKATER_ULT_BURY_PLAYER_TICKS = 60;
	public static int FROST_SKATER_ULT_STRUGGLE = 10;

	/** Verdant - Venomweaver: stronger Virulence, poison that stacks up to this amplifier, a slower Viper. */
	public static double VERDANT_VENOM_VIRULENCE_BONUS = 0.40;
	public static int VERDANT_VENOM_POISON_MAX_AMPLIFIER = 3;
	public static int VERDANT_VENOM_VIPER_COOLDOWN_TICKS = 20 * 35;
	/** Verdant - Grove Warden: Bloom heals friends within the radius (HP per pulse, a pulse is BLOOM_INTERVAL_TICKS), tougher and longer Entanglement, a weaker Viper (no Virulence). */
	public static float VERDANT_GROVE_HEAL = 1.0f;
	public static int VERDANT_GROVE_HEAL_RADIUS = 6;
	public static int VERDANT_GROVE_TRAP_TICKS = 20 * 25;
	public static int VERDANT_GROVE_MASH_PRESSES = 34;
	public static int VERDANT_GROVE_VIPER_POISON_AMPLIFIER = 0;
	/**
	 * Verdant - Spore (a branch with its own kit, ability/Spore). The infection: INFECT_TICKS long (a new dose starts them again), one stage worse every
	 * STAGE_TICKS and with every dose (three stages), DOT + DOT_STAGE per further stage every DOT_EVERY_TICKS. At most INFECT_MAX enemies at once per caster.
	 */
	public static int VERDANT_SPORE_INFECT_TICKS = 15 * 20;
	public static int VERDANT_SPORE_STAGE_TICKS = 5 * 20;
	public static int VERDANT_SPORE_INFECT_MAX = 16;
	public static float VERDANT_SPORE_DOT = 0.5f;
	public static float VERDANT_SPORE_DOT_STAGE = 0.5f;
	public static int VERDANT_SPORE_DOT_EVERY_TICKS = 40;
	/** Puffball: SPEED blocks a tick, DAMAGE to everyone in the burst, then a cloud (RADIUS, TICKS) that gives a dose on entering and every CLOUD_EVERY_TICKS. */
	public static float VERDANT_SPORE_PUFF_DAMAGE = 2.0f;
	public static double VERDANT_SPORE_PUFF_SPEED = 1.2;
	public static int VERDANT_SPORE_PUFF_COOLDOWN_TICKS = 6 * 20;
	public static double VERDANT_SPORE_CLOUD_RADIUS = 3.0;
	public static int VERDANT_SPORE_CLOUD_TICKS = 80;
	public static int VERDANT_SPORE_CLOUD_EVERY_TICKS = 50;
	/** Bounce Cap (sneak): up to MAX, TICKS long, POWER = the speed upwards. All mushrooms are planted within PLANT_RANGE. */
	public static double VERDANT_SPORE_PLANT_RANGE = 8.0;
	public static int VERDANT_SPORE_BOUNCE_MAX = 3;
	public static int VERDANT_SPORE_BOUNCE_TICKS = 25 * 20;
	public static double VERDANT_SPORE_BOUNCE_POWER = 1.1;
	public static int VERDANT_SPORE_BOUNCE_COOLDOWN_TICKS = 50;
	/** Root Network (hold): SINK_TICKS to go down (a stun breaks it off), to a mushroom within RANGE. */
	public static double VERDANT_SPORE_ROOT_RANGE = 64.0;
	public static int VERDANT_SPORE_ROOT_SINK_TICKS = 14;
	public static int VERDANT_SPORE_ROOT_COOLDOWN_TICKS = 14 * 20;
	/** Hijack: TICKS at stage 1, STAGE_TICKS more per further stage; a player only stumbles for PLAYER_TICKS. */
	public static double VERDANT_SPORE_HIJACK_RANGE = 24.0;
	public static int VERDANT_SPORE_HIJACK_TICKS = 100;
	public static int VERDANT_SPORE_HIJACK_STAGE_TICKS = 70;
	public static int VERDANT_SPORE_HIJACK_PLAYER_TICKS = 20;
	public static int VERDANT_SPORE_HIJACK_COOLDOWN_TICKS = 12 * 20;
	/** Sprout (sneak + Hijack): SLOW + SLOW_STAGE per further stage (never bosses); a hit drops a cap (CAP_HEAL, CAP_TICKS long), up to CAPS per enemy and CAP_MAX lying about. */
	public static double VERDANT_SPORE_SPROUT_RANGE = 32.0;
	public static int VERDANT_SPORE_SPROUT_TICKS = 8 * 20;
	public static double VERDANT_SPORE_SPROUT_SLOW = 0.25;
	public static double VERDANT_SPORE_SPROUT_SLOW_STAGE = 0.10;
	public static int VERDANT_SPORE_SPROUT_CAPS = 4;
	public static float VERDANT_SPORE_SPROUT_CAP_HEAL = 2.0f;
	public static int VERDANT_SPORE_SPROUT_CAP_TICKS = 10 * 20;
	public static int VERDANT_SPORE_SPROUT_CAP_MAX = 12;
	public static int VERDANT_SPORE_SPROUT_COOLDOWN_TICKS = 5 * 20;
	/** Pop (hold Hijack): DAMAGE + DAMAGE_STAGE per further stage to every infected enemy within RANGE; it uses the infection up. */
	public static double VERDANT_SPORE_POP_RANGE = 48.0;
	public static float VERDANT_SPORE_POP_DAMAGE = 3.0f;
	public static float VERDANT_SPORE_POP_DAMAGE_STAGE = 3.5f;
	public static int VERDANT_SPORE_POP_COOLDOWN_TICKS = 8 * 20;
	/** Trap Cap: armed after ARM_TICKS, goes off for an enemy within TRIGGER; DAMAGE and STAGES of infection within RADIUS. Up to MAX, TICKS long. */
	public static int VERDANT_SPORE_TRAP_MAX = 3;
	public static int VERDANT_SPORE_TRAP_TICKS = 60 * 20;
	public static int VERDANT_SPORE_TRAP_ARM_TICKS = 20;
	public static double VERDANT_SPORE_TRAP_TRIGGER = 2.2;
	public static double VERDANT_SPORE_TRAP_RADIUS = 3.0;
	public static float VERDANT_SPORE_TRAP_DAMAGE = 3.0f;
	public static int VERDANT_SPORE_TRAP_STAGES = 2;
	public static int VERDANT_SPORE_TRAP_COOLDOWN_TICKS = 8 * 20;
	/** Bad Trip (sneak + Trap Cap): stands for TICKS; the infected within RADIUS trip for LAST_TICKS + LAST_STAGE_TICKS per further stage (never bosses). */
	public static int VERDANT_SPORE_TRIP_TICKS = 8 * 20;
	public static double VERDANT_SPORE_TRIP_RADIUS = 7.0;
	public static int VERDANT_SPORE_TRIP_LAST_TICKS = 60;
	public static int VERDANT_SPORE_TRIP_LAST_STAGE_TICKS = 40;
	public static int VERDANT_SPORE_TRIP_COOLDOWN_TICKS = 18 * 20;
	/** Overgrown (hold Trap Cap): takes MIN to MAX damage and slows by SLOW_MIN to SLOW_MAX, by how long the key was held (FULL_TICKS = all of it). Off for REFUSE_TICKS for whoever shook it off. */
	public static double VERDANT_SPORE_CRUST_RANGE = 16.0;
	public static float VERDANT_SPORE_CRUST_MIN = 8.0f;
	public static float VERDANT_SPORE_CRUST_MAX = 20.0f;
	public static double VERDANT_SPORE_CRUST_SLOW_MIN = 0.10;
	public static double VERDANT_SPORE_CRUST_SLOW_MAX = 0.35;
	public static int VERDANT_SPORE_CRUST_FULL_TICKS = 60;
	public static int VERDANT_SPORE_CRUST_TICKS = 12 * 20;
	public static double VERDANT_SPORE_CRUST_CLOUD_RADIUS = 2.2;
	public static int VERDANT_SPORE_CRUST_CLOUD_TICKS = 40;
	public static int VERDANT_SPORE_CRUST_REFUSE_TICKS = 60 * 20;
	public static int VERDANT_SPORE_CRUST_COOLDOWN_TICKS = 20 * 20;
	/** Contagion (passive): a death infects up to MAX others within RADIUS, passed on at most GENERATIONS times from the one you infected yourself. */
	public static double VERDANT_SPORE_CONTAGION_RADIUS = 4.0;
	public static int VERDANT_SPORE_CONTAGION_MAX = 3;
	public static int VERDANT_SPORE_CONTAGION_GENERATIONS = 3;
	/** Decomposer (passive): a kill leaves a mushroom (HEAL health, FOOD hunger), at most one every EVERY_TICKS and MAX standing, TICKS long. */
	public static float VERDANT_SPORE_DECOMPOSER_HEAL = 3.0f;
	public static int VERDANT_SPORE_DECOMPOSER_FOOD = 4;
	public static int VERDANT_SPORE_DECOMPOSER_MAX = 6;
	public static int VERDANT_SPORE_DECOMPOSER_TICKS = 20 * 20;
	public static int VERDANT_SPORE_DECOMPOSER_EVERY_TICKS = 60;
	/** Shroom Titan (the Ultimate): HEALTH of its own, SPEED blocks a tick, a stomp every STOMP_TICKS while an enemy is within RADIUS of its feet. */
	public static int VERDANT_SPORE_ULT_TICKS = 16 * 20;
	public static float VERDANT_SPORE_ULT_HEALTH = 60.0f;
	public static double VERDANT_SPORE_ULT_SPEED = 0.24;
	public static float VERDANT_SPORE_ULT_DAMAGE = 7.0f;
	public static double VERDANT_SPORE_ULT_RADIUS = 4.0;
	public static int VERDANT_SPORE_ULT_STOMP_TICKS = 45;
	public static double VERDANT_SPORE_ULT_KNOCKUP = 0.45;

	/** Earth - Bulwark: tougher Stone Skin and Grounded, Quake gives absorption (per enemy hit, capped), Pillar Lift and Boulder Toss deal ATTACK_FACTOR of their damage. */
	public static double EARTH_BULWARK_SKIN_ARMOR = 6.0;
	public static double EARTH_BULWARK_SKIN_TOUGHNESS = 3.0;
	public static double EARTH_BULWARK_KNOCKBACK_RESISTANCE = 0.8;
	public static double EARTH_BULWARK_FALL_REDUCTION = 0.5;
	public static float EARTH_BULWARK_QUAKE_ABSORB = 2.0f;
	public static float EARTH_BULWARK_QUAKE_ABSORB_MAX = 8.0f;
	public static int EARTH_BULWARK_QUAKE_ABSORB_TICKS = 20 * 8;
	public static double EARTH_BULWARK_ATTACK_FACTOR = 0.75;
	/** Earth - Tectonic: harder Pillar Lift, Boulder Toss and Quake; weaker Stone Skin and Grounded. */
	public static float EARTH_TECTONIC_PILLAR_DAMAGE = 5.0f;
	public static double EARTH_TECTONIC_PILLAR_LAUNCH = 1.35;
	public static float EARTH_TECTONIC_BOULDER_DAMAGE = 9.0f;
	public static float EARTH_TECTONIC_BOULDER_SPLASH = 5.5f;
	public static double EARTH_TECTONIC_QUAKE_RADIUS = 9.0;
	public static float EARTH_TECTONIC_QUAKE_DAMAGE = 6.0f;
	public static double EARTH_TECTONIC_SKIN_ARMOR = 2.0;
	public static double EARTH_TECTONIC_KNOCKBACK_RESISTANCE = 0.25;
	/**
	 * Earth - Ironbound (ability/Ironbound), its own kit. Shards: how many orbit you, armor each, ticks to pull one up on natural
	 * ground and on any other floor; near ores or iron the wait is ORE_FACTOR of that.
	 */
	public static int EARTH_IRON_SHARDS_MAX = 6;
	public static double EARTH_IRON_SHARD_ARMOR = 1.0;
	/** Wear: a shard can be thrown this often (Shard Volley, Iron Lance); after its last throw it shatters where it lands (0 = never). */
	public static int EARTH_IRON_SHARD_THROWS = 3;
	/** A shard in the hand (sneak + scroll): damage per hit, and how many hits wear it as much as one throw (0 = no shards in the hand). */
	public static double EARTH_IRON_SHARD_MELEE_DAMAGE = 4.0;
	public static int EARTH_IRON_SHARD_MELEE_HITS = 2;
	public static int EARTH_IRON_REFILL_TICKS = 40;
	public static int EARTH_IRON_REFILL_OTHER_TICKS = 70;
	public static double EARTH_IRON_REFILL_ORE_FACTOR = 0.5;
	/** Magnetism: this much more ability damage per piece of iron, gold, chain or netherite armor on the target. */
	public static double EARTH_IRON_MAGNETISM_PER_PIECE = 0.06;
	/** Metal Cable: its reach grows with your shards; the pull's speed in blocks a tick. Slingshot (charged): further, faster, rams. */
	public static double EARTH_IRON_CABLE_RANGE_BASE = 8.0;
	public static double EARTH_IRON_CABLE_RANGE_PER_SHARD = 2.5;
	public static double EARTH_IRON_CABLE_SPEED = 1.15;
	public static int EARTH_IRON_CABLE_COOLDOWN_TICKS = 6 * 20;
	public static double EARTH_IRON_SLING_RANGE_FACTOR = 1.25;
	public static double EARTH_IRON_SLING_SPEED_FACTOR = 1.35;
	/** The end of a pull lifts you over an edge up to this many blocks above your feet (0 = only the small hop). */
	public static double EARTH_IRON_CABLE_CLIMB = 4;
	/** The jump key during a pull (or right after it): off the chain with this much upward speed (0.75 = about 3 blocks, more on a pull going up; 0 = off). */
	public static double EARTH_IRON_CABLE_JUMP = 0.75;
	public static float EARTH_IRON_SLING_DAMAGE = 5.0f;
	/** Shackle (Metal Cable, sneak): the hold on mobs and players, how far the two ends may be apart, the slack, how long the first end waits. */
	public static int EARTH_IRON_CHAIN_TICKS = 80;
	public static int EARTH_IRON_CHAIN_PLAYER_TICKS = 50;
	public static double EARTH_IRON_CHAIN_LENGTH = 12.0;
	public static double EARTH_IRON_CHAIN_LEASH = 3.0;
	public static int EARTH_IRON_CHAIN_WAIT_TICKS = 100;
	public static float EARTH_IRON_CHAIN_DAMAGE = 2.0f;
	public static double EARTH_IRON_CHAIN_COOLDOWN_FACTOR = 2.0;
	/**
	 * Shard Volley: one shard a tap, SHOT_COOLDOWN_TICKS apart; stuck shards wait STUCK_TICKS for the Recall (sneak). VOLLEY_COOLDOWN_TICKS
	 * is the cooldown a Recall starts, and (times CAST_CHARGED_COOLDOWN_FACTOR) the Iron Lance (charged): base + per shard, piercing.
	 */
	public static float EARTH_IRON_VOLLEY_DAMAGE = 1.0f;
	public static double EARTH_IRON_VOLLEY_SPEED = 2.0;
	public static double EARTH_IRON_VOLLEY_RANGE = 28.0;
	public static int EARTH_IRON_VOLLEY_COOLDOWN_TICKS = 8 * 20;
	public static int EARTH_IRON_SHOT_COOLDOWN_TICKS = 6;
	public static int EARTH_IRON_STUCK_TICKS = 8 * 20;
	public static float EARTH_IRON_RECALL_DAMAGE = 0.75f;
	public static float EARTH_IRON_LANCE_DAMAGE = 3.0f;
	public static float EARTH_IRON_LANCE_DAMAGE_PER_SHARD = 1.0f;
	/** Shard Burst (the charged cast let go while looking at least this many degrees down, 91 = never): damage per shard, how far they fly. */
	public static double EARTH_IRON_BURST_PITCH = 60;
	public static float EARTH_IRON_BURST_DAMAGE = 3.0f;
	public static double EARTH_IRON_BURST_RANGE = 16.0;
	/** Iron Grip: the shards it takes, the hold on mobs and players. Iron Maiden (charged) crushes for CRUSH_DAMAGE. Iron Dome (sneak) stops projectiles. */
	public static double EARTH_IRON_GRIP_RANGE = 12.0;
	public static int EARTH_IRON_GRIP_SHARDS = 2;
	public static float EARTH_IRON_GRIP_DAMAGE = 3.0f;
	public static int EARTH_IRON_GRIP_TICKS = 40;
	public static int EARTH_IRON_GRIP_PLAYER_TICKS = 20;
	public static int EARTH_IRON_GRIP_COOLDOWN_TICKS = 14 * 20;
	public static float EARTH_IRON_CRUSH_DAMAGE = 6.0f;
	public static double EARTH_IRON_DOME_RADIUS = 2.6;
	public static int EARTH_IRON_DOME_TICKS = 60;
	public static double EARTH_IRON_DOME_COOLDOWN_FACTOR = 1.0;
	/** Thousand Blades (the Ultimate): how many (24 at most), how long they hang behind you, damage each, how many a swing throws. */
	public static int EARTH_IRON_BLADES_COUNT = 24;
	public static int EARTH_IRON_BLADES_TICKS = 8 * 20;
	public static float EARTH_IRON_BLADES_DAMAGE = 1.25f;
	public static int EARTH_IRON_BLADES_PER_SWING = 3;
	public static int EARTH_IRON_BLADES_SWING_TICKS = 5;
	public static double EARTH_IRON_BLADES_RAIN_RANGE = 30.0;
	public static double EARTH_IRON_BLADES_RAIN_RADIUS = 6.0;

	/** Light - Radiant: bigger heals, Halo shines on friends (Resistance I for BUFF_TICKS within RADIUS), a weaker Prism Beam (x BEAM_FACTOR) and a slower Solar Flash. */
	public static float LIGHT_RADIANT_PULSE_HEAL = 6.0f;
	public static float LIGHT_RADIANT_SUN_HEAL = 3.0f;
	public static int LIGHT_RADIANT_HALO_RADIUS = 6;
	public static int LIGHT_RADIANT_HALO_BUFF_TICKS = 100;
	public static double LIGHT_RADIANT_BEAM_FACTOR = 0.7;
	public static int LIGHT_RADIANT_FLASH_COOLDOWN_TICKS = 18 * 20;
	/** Light - Prismatic: a stronger Prism Beam that chains from a target Solar Flash marked (MARK_TICKS) to CHAIN_TARGETS others within CHAIN_RADIUS for CHAIN_FACTOR of its damage; weaker Pulse and Halo heals. */
	public static float LIGHT_PRISM_BEAM_DAMAGE = 2.25f;
	public static int LIGHT_PRISM_MARK_TICKS = 120;
	public static int LIGHT_PRISM_CHAIN_TARGETS = 2;
	public static double LIGHT_PRISM_CHAIN_RADIUS = 5.0;
	public static double LIGHT_PRISM_CHAIN_FACTOR = 0.6;
	public static float LIGHT_PRISM_PULSE_HEAL = 3.0f;
	public static float LIGHT_PRISM_HALO_HEAL = 0.5f;

	/**
	 * Light - Incandescent (a branch with its own kit, ability/Incandescent). White Heat: every cast adds HEAT_CAST (1 = full), HOLD_TICKS after
	 * the last one it starts to cool, COOL_TICKS from full to empty. Full = up to HEAT_DAMAGE more damage, but each cast costs HEAT_COST health
	 * (never the last bit). UNBOWED_FACTOR = how much is left of Blindness, Darkness, Wither and a Black Mage's hex.
	 */
	public static double LIGHT_INCANDESCENT_HEAT_DAMAGE = 0.3;
	public static double LIGHT_INCANDESCENT_HEAT_CAST = 0.16;
	public static int LIGHT_INCANDESCENT_HEAT_HOLD_TICKS = 60;
	public static int LIGHT_INCANDESCENT_HEAT_COOL_TICKS = 160;
	public static float LIGHT_INCANDESCENT_HEAT_COST = 2.0f;
	public static double LIGHT_INCANDESCENT_UNBOWED_FACTOR = 0.5;
	/** Kindle: your next HITS hits within TICKS do DAMAGE more and burn for BURN_TICKS. */
	public static int LIGHT_INCANDESCENT_KINDLE_HITS = 5;
	public static int LIGHT_INCANDESCENT_KINDLE_TICKS = 160;
	public static float LIGHT_INCANDESCENT_KINDLE_DAMAGE = 2.0f;
	public static int LIGHT_INCANDESCENT_KINDLE_BURN_TICKS = 60;
	public static int LIGHT_INCANDESCENT_KINDLE_COOLDOWN_TICKS = 8 * 20;
	/** Sear (sneak + Kindle): a stab, the target loses ARMOR of its armor (0.25 = a quarter) for TICKS. */
	public static float LIGHT_INCANDESCENT_SEAR_DAMAGE = 4.0f;
	public static double LIGHT_INCANDESCENT_SEAR_RANGE = 4.0;
	public static double LIGHT_INCANDESCENT_SEAR_ARMOR = 0.25;
	public static int LIGHT_INCANDESCENT_SEAR_TICKS = 100;
	/** Long Blade (hold Kindle): one sweep, RANGE blocks long and ANGLE degrees wide. */
	public static float LIGHT_INCANDESCENT_BLADE_DAMAGE = 7.0f;
	public static double LIGHT_INCANDESCENT_BLADE_RANGE = 8.0;
	public static double LIGHT_INCANDESCENT_BLADE_ANGLE = 150.0;
	/** Call Fire: everything burning within RADIUS gives its fire (MAX at most, kept for KEEP_TICKS), enemies take DAMAGE. No fire near = your own, for OWN_COST health. */
	public static double LIGHT_INCANDESCENT_CALL_RADIUS = 8.0;
	public static float LIGHT_INCANDESCENT_CALL_DAMAGE = 4.0f;
	public static int LIGHT_INCANDESCENT_CALL_MAX = 6;
	public static int LIGHT_INCANDESCENT_CALL_KEEP_TICKS = 200;
	public static float LIGHT_INCANDESCENT_CALL_OWN_COST = 1.0f;
	public static int LIGHT_INCANDESCENT_CALL_COOLDOWN_TICKS = 10 * 20;
	/** Hand Over (sneak + Call Fire): a friend within RANGE gets Kindle's fire on their weapon. */
	public static double LIGHT_INCANDESCENT_HAND_RANGE = 14.0;
	/** Comet (hold Call Fire): DAMAGE plus DAMAGE_PER_FIRE for every fire you caught, within RADIUS (+ RADIUS_PER_FIRE each) of where it lands; SPEED in blocks a tick. */
	public static float LIGHT_INCANDESCENT_COMET_DAMAGE = 4.0f;
	public static float LIGHT_INCANDESCENT_COMET_DAMAGE_PER_FIRE = 1.0f;
	public static double LIGHT_INCANDESCENT_COMET_RADIUS = 2.0;
	public static double LIGHT_INCANDESCENT_COMET_RADIUS_PER_FIRE = 0.25;
	public static double LIGHT_INCANDESCENT_COMET_SPEED = 1.2;
	public static double LIGHT_INCANDESCENT_COMET_RANGE = 36.0;
	/** Streak: a dash of DISTANCE blocks. */
	public static double LIGHT_INCANDESCENT_STREAK_DISTANCE = 7.0;
	public static float LIGHT_INCANDESCENT_STREAK_DAMAGE = 4.0f;
	public static int LIGHT_INCANDESCENT_STREAK_BURN_TICKS = 60;
	public static int LIGHT_INCANDESCENT_STREAK_COOLDOWN_TICKS = 9 * 20;
	/** Glare (sneak + Streak): enemies within RANGE who look at you (within ANGLE degrees) are blind for TICKS. */
	public static double LIGHT_INCANDESCENT_GLARE_RANGE = 12.0;
	public static double LIGHT_INCANDESCENT_GLARE_ANGLE = 45.0;
	public static int LIGHT_INCANDESCENT_GLARE_TICKS = 50;
	/** Lodestar (hold Streak): a star up to RANGE away for TICKS; mobs within RADIUS of it go after it instead of you (not bosses). */
	public static double LIGHT_INCANDESCENT_STAR_RANGE = 16.0;
	public static double LIGHT_INCANDESCENT_STAR_RADIUS = 14.0;
	public static int LIGHT_INCANDESCENT_STAR_TICKS = 160;
	/**
	 * Nothing But Light (the Ultimate): TICKS long you fly (FLY_SPEED, 0.05 = creative) and hit for FIST_DAMAGE; shots within SHOT_RADIUS burn up;
	 * DRAIN health every second, down to FLOOR. Then no abilities for BURNT_TICKS.
	 */
	public static int LIGHT_INCANDESCENT_ULT_TICKS = 160;
	public static float LIGHT_INCANDESCENT_ULT_FIST_DAMAGE = 7.0f;
	public static double LIGHT_INCANDESCENT_ULT_SHOT_RADIUS = 3.0;
	public static float LIGHT_INCANDESCENT_ULT_DRAIN = 1.0f;
	public static float LIGHT_INCANDESCENT_ULT_FLOOR = 4.0f;
	public static float LIGHT_INCANDESCENT_ULT_FLY_SPEED = 0.045f;
	public static int LIGHT_INCANDESCENT_ULT_BURNT_TICKS = 80;

	/** Blood - Sanguine: Hemorrhage and bleeding heal you (share of the damage), a bigger Bloodlust heal, a faster Blood bar, a weaker Crimson Sacrifice and a dearer Blood Moon. */
	public static double BLOOD_SANGUINE_HEMO_LIFESTEAL = 0.5;
	public static double BLOOD_SANGUINE_BLEED_LIFESTEAL = 0.25;
	public static float BLOOD_SANGUINE_LUST_HEAL = 6.0f;
	public static double BLOOD_SANGUINE_BAR_FACTOR = 1.5;
	public static double BLOOD_SANGUINE_SACRIFICE_MULTIPLIER = 1.5;
	public static int BLOOD_SANGUINE_MOON_COST = 130;
	/** Blood - Sacrificial: a dearer, much stronger Crimson Sacrifice; a Tether that costs you health and no longer heals; a cheap Blood Moon; a poorer Bloodlust and Thin Blood. */
	public static float BLOOD_SACRIFICIAL_SACRIFICE_COST = 10.0f;
	public static double BLOOD_SACRIFICIAL_SACRIFICE_MULTIPLIER = 3.0;
	public static int BLOOD_SACRIFICIAL_SACRIFICE_HITS = 4;
	public static float BLOOD_SACRIFICIAL_TETHER_DRAIN = 3.0f;
	public static float BLOOD_SACRIFICIAL_TETHER_COST = 1.0f;
	public static int BLOOD_SACRIFICIAL_MOON_COST = 70;
	public static float BLOOD_SACRIFICIAL_LUST_HEAL = 2.0f;
	public static double BLOOD_SACRIFICIAL_THIN_THRESHOLD = 0.3;

	/** Water - Tidecaller: a bigger Healing Tide that marks enemies Wet, a harder Shockwave; a thinner Iron Skin, a slower Abyssal Bubble. */
	public static int WATER_TIDECALLER_HEALING_AMPLIFIER = 2;
	public static double WATER_TIDECALLER_HEALING_RADIUS = 10.0;
	public static double WATER_TIDECALLER_SHOCKWAVE_KNOCKBACK = 2.4;
	public static float WATER_TIDECALLER_IRON_SKIN_REDUCTION = 0.10f;
	public static int WATER_TIDECALLER_BUBBLE_COOLDOWN_TICKS = 20 * 60;
	/** Water - Leviathan: Iron Skin gains STACK_BONUS per hit taken (up to MAX_STACKS, gone after STACK_TICKS without a hit), a harder Bubble pull; a weaker Healing Tide and Shockwave. */
	public static float WATER_LEVIATHAN_STACK_BONUS = 0.05f;
	public static int WATER_LEVIATHAN_MAX_STACKS = 5;
	public static int WATER_LEVIATHAN_STACK_TICKS = 100;
	public static double WATER_LEVIATHAN_BUBBLE_PULL = 0.05;
	public static int WATER_LEVIATHAN_HEALING_AMPLIFIER = 0;
	public static double WATER_LEVIATHAN_SHOCKWAVE_FACTOR = 0.75;

	/** Thunder - Surge: faster Thunderbolt and Chidori, Static Charge every STATIC_HITS-th hit arcing to fewer targets; a weaker Wrath and slower Chidori. */
	public static int THUNDER_SURGE_THUNDERBOLT_COOLDOWN_TICKS = 360;
	public static int THUNDER_SURGE_CHIDORI_CHARGE_TICKS = 20;
	public static int THUNDER_SURGE_STATIC_HITS = 3;
	public static int THUNDER_SURGE_STATIC_ARC_TARGETS = 1;
	public static double THUNDER_SURGE_WRATH_FACTOR = 0.75;
	public static int THUNDER_SURGE_CHIDORI_COOLDOWN_TICKS = 20 * 18;
	/** Thunder - Conductor: wider chains, Chidori arcs, Charged targets spread damage; one Chidori charge and a slower Thunderbolt. */
	public static int THUNDER_CONDUCTOR_STATIC_ARC_TARGETS = 4;
	public static double THUNDER_CONDUCTOR_CHAIN_RADIUS = 8.0;
	public static int THUNDER_CONDUCTOR_CHAIN_TARGETS = 3;
	public static int THUNDER_CONDUCTOR_CHIDORI_ARC_TARGETS = 2;
	public static float THUNDER_CONDUCTOR_CHIDORI_ARC_FRACTION = 0.4f;
	public static double THUNDER_CONDUCTOR_SPREAD_FRACTION = 0.3;
	public static int THUNDER_CONDUCTOR_SPREAD_TARGETS = 3;
	public static double THUNDER_CONDUCTOR_SPREAD_RADIUS = 4.0;
	public static int THUNDER_CONDUCTOR_CHIDORI_CHARGES = 1;
	public static int THUNDER_CONDUCTOR_THUNDERBOLT_COOLDOWN_TICKS = 20 * 24;
	/**
	 * Thunder - Flash (a branch with its own kit, ability/Flash). Marked Knife: up to MAX out at once (the oldest goes for a new one), SPEED blocks
	 * a tick; one that nobody used for IDLE_TICKS fades. CLEAR_TICKS after the Summon key all of them do. Fan (hold): all at once, DEGREES apart.
	 */
	public static int THUNDER_FLASH_KNIFE_MAX = 3;
	public static float THUNDER_FLASH_KNIFE_DAMAGE = 5.0f;
	public static double THUNDER_FLASH_KNIFE_SPEED = 2.4;
	public static int THUNDER_FLASH_KNIFE_IDLE_TICKS = 5 * 60 * 20;
	public static int THUNDER_FLASH_KNIFE_COOLDOWN_TICKS = 50;
	public static int THUNDER_FLASH_CLEAR_TICKS = 20 * 20;
	public static float THUNDER_FLASH_FAN_DAMAGE = 3.5f;
	public static double THUNDER_FLASH_FAN_DEGREES = 14.0;
	public static int THUNDER_FLASH_FAN_COOLDOWN_TICKS = 8 * 20;
	/** Tag (sneak + Marked Knife): marks who you look at within RANGE for TICKS, an ally before an enemy. */
	public static double THUNDER_FLASH_TAG_RANGE = 20.0;
	public static int THUNDER_FLASH_TAG_TICKS = 60 * 20;
	public static int THUNDER_FLASH_TAG_COOLDOWN_TICKS = 40;
	/** Flash: to a knife within RANGE. */
	public static double THUNDER_FLASH_RANGE = 128.0;
	public static int THUNDER_FLASH_COOLDOWN_TICKS = 3 * 20;
	/** Switch (sneak + Flash): trade places with whoever is marked within RANGE. */
	public static double THUNDER_FLASH_SWITCH_RANGE = 48.0;
	public static int THUNDER_FLASH_SWITCH_COOLDOWN_TICKS = 10 * 20;
	/** Circuit (hold Flash): at every knife a cut for everyone within RADIUS. */
	public static float THUNDER_FLASH_CIRCUIT_DAMAGE = 5.0f;
	public static double THUNDER_FLASH_CIRCUIT_RADIUS = 3.0;
	public static int THUNDER_FLASH_CIRCUIT_COOLDOWN_TICKS = 14 * 20;
	/** Divert: for TICKS the next hit on you (up to MAX of it) lands on an enemy within RADIUS of a knife instead. */
	public static int THUNDER_FLASH_DIVERT_TICKS = 60;
	public static float THUNDER_FLASH_DIVERT_MAX = 16.0f;
	public static double THUNDER_FLASH_DIVERT_RADIUS = 2.5;
	public static int THUNDER_FLASH_DIVERT_COOLDOWN_TICKS = 12 * 20;
	/** Recall (sneak + Divert): the knives fly back, SPEED blocks a tick. */
	public static float THUNDER_FLASH_RECALL_DAMAGE = 4.0f;
	public static double THUNDER_FLASH_RECALL_SPEED = 1.8;
	public static int THUNDER_FLASH_RECALL_COOLDOWN_TICKS = 8 * 20;
	/** Live Wire (hold Divert): lightning between knives up to LENGTH apart for TICKS; whoever touches it is hurt every EVERY_TICKS and slowed for SLOW_TICKS. */
	public static int THUNDER_FLASH_WIRE_TICKS = 120;
	public static float THUNDER_FLASH_WIRE_DAMAGE = 2.5f;
	public static int THUNDER_FLASH_WIRE_EVERY_TICKS = 20;
	public static int THUNDER_FLASH_WIRE_SLOW_TICKS = 25;
	public static double THUNDER_FLASH_WIRE_LENGTH = 24.0;
	public static int THUNDER_FLASH_WIRE_COOLDOWN_TICKS = 16 * 20;
	/** Arrival (passive): the first hit within TICKS after a teleport does DAMAGE more. Knife Catch (passive): a knife picked up takes CATCH_TICKS off every key, at most once every CATCH_EVERY_TICKS (0 = every knife: thrown at your own feet they would pay for everything). */
	public static double THUNDER_FLASH_ARRIVAL_DAMAGE = 0.35;
	public static int THUNDER_FLASH_ARRIVAL_TICKS = 40;
	public static int THUNDER_FLASH_CATCH_TICKS = 40;
	public static int THUNDER_FLASH_CATCH_EVERY_TICKS = 100;
	/** Everywhere at Once (the Ultimate): TICKS long an afterimage at every knife hits for DAMAGE within REACH when you swing (once in SWING_TICKS), and throws along. */
	public static int THUNDER_FLASH_ULT_TICKS = 200;
	public static float THUNDER_FLASH_ULT_DAMAGE = 4.0f;
	public static double THUNDER_FLASH_ULT_REACH = 3.5;
	public static int THUNDER_FLASH_ULT_SWING_TICKS = 10;

	/** Wind - Skyrunner: Gale Rider lingers after gliding, two-use Dash and Double Jump charges; a slower Super Wind Charge and a smaller Air Bending blast. */
	public static int WIND_SKYRUNNER_GALE_LINGER_TICKS = 80;
	public static int WIND_SKYRUNNER_WIND_CHARGE_COOLDOWN_TICKS = 20 * 28;
	public static double WIND_SKYRUNNER_BLAST_RADIUS = 4.0;
	/** Wind - Cyclone: the blast pulls enemies in, Firestorm and Storm hit harder; slower Dash and Double Jump. */
	public static double WIND_CYCLONE_STORM_FACTOR = 1.5;
	public static int WIND_CYCLONE_DASH_COOLDOWN_TICKS = 20 * 14;
	public static int WIND_CYCLONE_DOUBLE_JUMP_COOLDOWN_TICKS = 20 * 5;

	/** Resonance - Dirge: harder darts that deafen (noise pinned at NOISE_DEAF_LEVEL for DEAF_TICKS); a shorter-lived tree and slower Grasp. */
	public static float RESONANCE_DIRGE_DART_DAMAGE = 3.5f;
	public static int RESONANCE_DIRGE_DEAF_TICKS = 80;
	public static int RESONANCE_DIRGE_TREE_TICKS = 20 * 40;
	public static int RESONANCE_DIRGE_GRASP_COOLDOWN_TICKS = 20 * 30;
	/** Resonance - Chorus: a longer-lived tree, more blossoms, Echolocation shows friends; weaker darts and a slower Grasp. */
	public static int RESONANCE_CHORUS_TREE_TICKS = 20 * 90;
	public static int RESONANCE_CHORUS_BLOSSOM_MAX = 5;
	public static float RESONANCE_CHORUS_DART_DAMAGE = 1.5f;
	public static int RESONANCE_CHORUS_GRASP_COOLDOWN_TICKS = 20 * 32;
	public static float NOISE_DEAF_LEVEL = 60.0f;

	/** Shadow dragon: view range of the item displays that make up its body (x 64 blocks; 2.5 is the most the server sends, 0 = leave them alone). */
	public static float SHADOW_DRAGON_SEGMENT_VIEW_RANGE = 6.0f;
	/** How far (blocks) the server sends a dragon segment to players (0 = vanilla 160). The server's view-distance (chunks x 16, minus 16) caps it. */
	public static int SHADOW_DRAGON_SEGMENT_TRACK_BLOCKS = 384;

	/** Fireborn: how far you see while in lava, in blocks (vanilla: about 1, with Fire Resistance 5; 0 = like vanilla). */
	public static float FIREBORN_LAVA_SIGHT = 16f;
	/** Fireball damage on a hit - the same however far it flew. */
	public static float FIREBALL_DAMAGE = 6.0f;
	/** Fireball impact: up to FIREBALL_FIRES fire blocks at random spots within FIREBALL_FIRE_RADIUS blocks (0 = none). */
	public static int FIREBALL_FIRES = 3;
	/** Ticks from the key press until the fireball leaves the hand, matching the throw animation (0 = at once). */
	public static int FIREBALL_THROW_DELAY_TICKS = 3;
	/** Fires set by Fire abilities go out after this many seconds (0 = they stay; with doFireTick off they never burn out). */
	public static float AURA_FIRE_SECONDS = 5.0f;
	public static double FIREBALL_FIRE_RADIUS = 2.0;

	/**
	 * Fire Bending: press the key to hold a fire orb FIRE_BENDING_HOLD_DISTANCE blocks in front of your eyes.
	 * Looking around charges it (degrees turned, at most MAX_DEGREES_PER_TICK counted per tick).
	 * From READY_DEGREES on, press again to shoot it; charging on up to FULL_DEGREES makes the shot
	 * faster and stronger. Not shot within MAX_HOLD_TICKS, it fizzles. Cooldown starts at the shot or fizzle.
	 */
	public static double FIRE_BENDING_HOLD_DISTANCE = 3.0;
	/**
	 * FULL_SIDE: once fully charged (FULL_DEGREES), the orb comes to your side and you hold it above
	 * your right hand, so it no longer blocks your view; the shot still goes where your crosshair
	 * points. SIDE_RIGHT / SIDE_FORWARD / SIDE_HEIGHT: where it is held, in blocks from your feet
	 * (turned with your body). false = it stays in front of you.
	 */
	public static boolean FIRE_BENDING_FULL_SIDE = true;
	public static double FIRE_BENDING_SIDE_RIGHT = 0.72;
	public static double FIRE_BENDING_SIDE_FORWARD = 0.25;
	public static double FIRE_BENDING_SIDE_HEIGHT = 0.85;
	public static double FIRE_BENDING_READY_DEGREES = 500.0;
	public static double FIRE_BENDING_FULL_DEGREES = 1000.0;
	public static double FIRE_BENDING_MAX_DEGREES_PER_TICK = 45.0;
	public static int FIRE_BENDING_MAX_HOLD_TICKS = 20 * 20;
	public static int FIRE_BENDING_COOLDOWN_TICKS = 20 * 20;
	/** Held orb hitbox (half its width in blocks); touching it hurts and ignites, each target at most every CONTACT_INTERVAL ticks. */
	public static double FIRE_BENDING_HITBOX = 0.5;
	public static float FIRE_BENDING_CONTACT_DAMAGE = 2.0f;
	public static int FIRE_BENDING_CONTACT_INTERVAL_TICKS = 10;
	/** true: the held orb bursts on the first mob or player it touches (used up, cooldown starts). false: it keeps burning everything it touches. */
	public static boolean FIRE_BENDING_CONTACT_CONSUMES = true;
	/** Cooldown when the held orb bursts on a mob or player (instead of the full FIRE_BENDING_COOLDOWN_TICKS). */
	public static int FIRE_BENDING_CONTACT_COOLDOWN_TICKS = 5 * 20;
	/** Shot: range, and speed in blocks per tick at READY_DEGREES and at FULL_DEGREES. */
	public static double FIRE_BENDING_RANGE = 20.0;
	public static double FIRE_BENDING_SPEED_READY = 2.5;
	public static double FIRE_BENDING_SPEED_FULL = 5.0;
	/** Shot damage: CLOSE point-blank, falling off evenly to FAR at full range (at full charge). */
	public static float FIRE_BENDING_DAMAGE_CLOSE = 13.0f;
	public static float FIRE_BENDING_DAMAGE_FAR = 4.0f;
	/** Shot damage multiplier at READY_DEGREES (rises evenly to 1.0 at FULL_DEGREES). */
	public static float FIRE_BENDING_READY_DAMAGE_FACTOR = 0.6f;
	public static float FIRE_BENDING_BURN_SECONDS = 4.0f;
	public static double FIRE_BENDING_KNOCKBACK = 0.6;
	/**
	 * Sight while holding a charged orb (it blocks your view): from HIGHLIGHT_DEGREES of charge on,
	 * mobs and players in front of you glow - only for you. In front = within HIGHLIGHT_ANGLE degrees
	 * of where you look, at most HIGHLIGHT_RANGE blocks away, behind at most HIGHLIGHT_MAX_WALL_BLOCKS solid blocks.
	 */
	public static double FIRE_BENDING_HIGHLIGHT_DEGREES = 750.0;
	public static double FIRE_BENDING_HIGHLIGHT_ANGLE = 50.0;
	public static double FIRE_BENDING_HIGHLIGHT_RANGE = 15.0;
	public static int FIRE_BENDING_HIGHLIGHT_MAX_WALL_BLOCKS = 2;

	/**
	 * Abyssal Bubble (Water, hold the key): a sphere of BUBBLE_RADIUS blocks follows you and drowns
	 * everything inside that breathes air. Their air drops by AIR_DRAIN_PER_TICK a tick (300 = full),
	 * then they take DAMAGE every DAMAGE_INTERVAL_TICKS. You move SLOWNESS slower (0.4 = 40%).
	 * Your camera shakes: SHAKE_START degrees at first, SHAKE_PER_SECOND more every second held.
	 * If your crosshair drifts more than BREAK_DEGREES from where you started, it pops.
	 * Lasts at most MAX_HOLD_TICKS; the cooldown starts when it ends.
	 */
	public static double BUBBLE_RADIUS = 5.0;
	public static int BUBBLE_AIR_DRAIN_PER_TICK = 22;
	public static float BUBBLE_DAMAGE = 2.0f;
	public static int BUBBLE_DAMAGE_INTERVAL_TICKS = 20;
	public static double BUBBLE_SLOWNESS = 0.4;
	public static double BUBBLE_SHAKE_START = 1.5;
	public static double BUBBLE_SHAKE_PER_SECOND = 3.0;
	/** Getting hit while holding moves the spot to hold steady on to where you look then (and calms the shake), so knockback can't pop it. */
	public static boolean BUBBLE_HIT_RECENTERS = true;
	public static double BUBBLE_BREAK_DEGREES = 25.0;
	public static int BUBBLE_MAX_HOLD_TICKS = 20 * 10;
	public static int BUBBLE_COOLDOWN_TICKS = 20 * 45;
	/** The holder alone has Resistance (AMPLIFIER 0 = Resistance I, -1 = none) while holding it, and AFTER_TICKS longer once it ends. */
	public static int BUBBLE_RESISTANCE_AMPLIFIER = 0;
	public static int BUBBLE_RESISTANCE_AFTER_TICKS = 20 * 2;
	/**
	 * The bubble's undertow, on everyone inside it but you: PULL_STRENGTH is added to their speed
	 * toward you every tick (blocks/tick; 0.025 = a gentle drift you can easily walk out of, 0 = off).
	 * OUTWARD_DRAG takes that fraction of their speed away from you off every tick, so leaving is
	 * sluggish (0.35 = 35%, 0 = off, 1 = can't walk out at all). Sideways only, never up or down.
	 */
	public static double BUBBLE_PULL_STRENGTH = 0.025;
	public static double BUBBLE_OUTWARD_DRAG = 0.35;

	/** Heat Wave: radius, damage, burn time, knockback and cooldown. */
	public static double HEAT_WAVE_RADIUS = 4.0;
	public static float HEAT_WAVE_DAMAGE = 4.0f;
	public static float HEAT_WAVE_BURN_SECONDS = 4.0f;
	public static double HEAT_WAVE_KNOCKBACK = 0.8;
	public static int HEAT_WAVE_COOLDOWN_TICKS = 20 * 30;
	/**
	 * When the wave reaches its edge: HEAT_WAVE_RANDOM_FIRES fires at random spots inside it, plus
	 * (HEAT_WAVE_FIRE_UNDER_TARGETS) one where every mob or player it hit was standing.
	 */
	public static int HEAT_WAVE_RANDOM_FIRES = 4;
	public static boolean HEAT_WAVE_FIRE_UNDER_TARGETS = true;

	/**
	 * Inferno Slam (Fire combo): Heat Wave while holding a FULLY charged Fire Bending flame. The flame is
	 * used up (Fire Bending's cooldown starts too). WINDUP_TICKS of arms going up, while you move
	 * WINDUP_SLOWNESS slower (0.6 = 60%), then the slam: a giant Heat Wave - RADIUS, DAMAGE, KNOCKBACK plus
	 * LIFT (upward), BURN_SECONDS of burning, RANDOM_FIRES fires. After it you are stunned for STUN_TICKS:
	 * no moving, jumping, attacking or abilities. ENABLED false = Heat Wave stays normal.
	 */
	public static boolean INFERNO_SLAM_ENABLED = true;
	public static int INFERNO_SLAM_WINDUP_TICKS = 14;
	public static double INFERNO_SLAM_WINDUP_SLOWNESS = 0.6;
	public static int INFERNO_SLAM_STUN_TICKS = 10;
	public static double INFERNO_SLAM_RADIUS = 6.0;
	public static float INFERNO_SLAM_DAMAGE = 7.0f;
	public static double INFERNO_SLAM_KNOCKBACK = 2.2;
	public static double INFERNO_SLAM_LIFT = 0.55;
	public static float INFERNO_SLAM_BURN_SECONDS = 8.0f;
	public static int INFERNO_SLAM_RANDOM_FIRES = 12;

	// ---------------------------------------------------------------
	// Frost (all in aurapoints-frost.json)
	// ---------------------------------------------------------------

	/** Whether /aura roll can give Frost (/aura setaura works either way). */
	public static boolean FROST_ROLLABLE = true;

	/** Whether /aura roll can give Shadow, Water, Fire or Wind (/aura setaura works either way). Each lives in its aura's file. */
	public static boolean SHADOW_ROLLABLE = true;
	public static boolean WATER_ROLLABLE = true;
	public static boolean FIRE_ROLLABLE = true;
	public static boolean WIND_ROLLABLE = true;

	/**
	 * Ice Shell (passive): LAYERS layers of ice, LAYER_HP health each, counted AFTER armor, Protection
	 * and Resistance (and before golden apple absorption hearts). The shell takes ABSORB_FRACTION of
	 * every counting hit (1 = all of it) from its outermost layer until that layer breaks; the rest of
	 * the hit goes on into the next layer, and past the last one into you. ONLY_ATTACKS: only hits from
	 * mobs, players and their projectiles touch it (falls, fire, drowning, ... go straight to you).
	 * Healing starts REGEN_DELAY_TICKS after the last hit on it: a cracked layer is mended over
	 * REPAIR_TICKS (for a whole layer's worth of cracks, so a scratch is quick); a broken layer grows
	 * back over REBUILD_TICKS, one at a time. COLD_ versions apply where it is cold enough to snow.
	 * Every hit you land on a PLAYER (not mobs) counts as PLAYER_HIT_TICKS of healing at once.
	 */
	public static int ICE_SHELL_LAYERS = 3;
	public static float ICE_SHELL_LAYER_HP = 0.75f;
	public static double ICE_SHELL_ABSORB_FRACTION = 0.2;
	public static boolean ICE_SHELL_ONLY_ATTACKS = true;
	public static int ICE_SHELL_REGEN_DELAY_TICKS = 120;
	public static int ICE_SHELL_REPAIR_TICKS = 200;
	public static int ICE_SHELL_COLD_REPAIR_TICKS = 100;
	public static int ICE_SHELL_REBUILD_TICKS = 20 * 30;
	public static int ICE_SHELL_COLD_REBUILD_TICKS = 300;
	public static int ICE_SHELL_PLAYER_HIT_TICKS = 10;

	/**
	 * Shatter (passive): land HITS melee hits in a row within the weapon's time window and the last
	 * one deals BONUS_DAMAGE extra and shatters. A swing that hits nothing, hitting a block, switching
	 * the held item or a hit weaker than MIN_ATTACK_STRENGTH (0..1 attack charge, 0 = any) starts it
	 * over. SAME_TARGET: all hits on the same target. Window per weapon (ticks, first hit to last).
	 */
	public static int SHATTER_HITS = 3;
	public static float SHATTER_BONUS_DAMAGE = 4.0f;
	public static double SHATTER_MIN_ATTACK_STRENGTH = 0.9;
	public static boolean SHATTER_SAME_TARGET = true;
	public static int SHATTER_WINDOW_SWORD_TICKS = 50;
	public static int SHATTER_WINDOW_AXE_TICKS = 70;
	public static int SHATTER_WINDOW_MACE_TICKS = 100;
	public static int SHATTER_WINDOW_TRIDENT_TICKS = 60;
	public static int SHATTER_WINDOW_OTHER_TICKS = 60;

	/**
	 * Ice Spike (active, hold the key): an ice spike forms in your hand while you hold, reaching full
	 * charge after FULL_CHARGE_TICKS; let go to throw it (it throws itself after MAX_HOLD_TICKS).
	 * Damage, speed and the Slowness it gives grow with the charge. Fully charged, it FREEZES what it
	 * hits instead: FREEZE_TICKS of the powder snow freeze (frost on their screen, shaking, freeze
	 * damage) plus Slowness FREEZE_SLOW_AMPLIFIER+1. Any hit gives you Speed HOLDER_SPEED_AMPLIFIER+1
	 * for HOLDER_SPEED_TICKS to catch up. Cooldown starts at the throw.
	 */
	public static int ICE_SPIKE_COOLDOWN_TICKS = 20 * 15;
	public static int ICE_SPIKE_FULL_CHARGE_TICKS = 30;
	public static int ICE_SPIKE_MAX_HOLD_TICKS = 20 * 5;
	public static int ICE_SPIKE_THROW_DELAY_TICKS = 2;
	public static float ICE_SPIKE_DAMAGE_MIN = 3.0f;
	public static float ICE_SPIKE_DAMAGE_MAX = 7.0f;
	public static double ICE_SPIKE_SPEED_MIN = 1.6;
	public static double ICE_SPIKE_SPEED_MAX = 3.0;
	public static double ICE_SPIKE_RANGE = 40.0;
	public static double ICE_SPIKE_HITBOX = 0.3;
	public static double ICE_SPIKE_KNOCKBACK = 0.3;
	public static int ICE_SPIKE_SLOW_TICKS_MIN = 40;
	public static int ICE_SPIKE_SLOW_TICKS_MAX = 80;
	public static int ICE_SPIKE_SLOW_AMPLIFIER = 1;
	public static int ICE_SPIKE_FREEZE_TICKS = 60;
	public static int ICE_SPIKE_FREEZE_SLOW_AMPLIFIER = 3;
	/**
	 * BREAK_ON_HIT: a frozen target that gets hit (by anyone - not by the freeze damage itself) breaks
	 * free at once: the freeze and its Slowness end, and it gets Speed THAW_SPEED_AMPLIFIER+1 for
	 * THAW_SPEED_TICKS (0 ticks = no Speed).
	 */
	public static boolean ICE_SPIKE_FREEZE_BREAK_ON_HIT = true;
	/** FREEZE_LOCK: frozen means frozen - no moving, jumping, turning the camera, attacking, using items or abilities. Off = only slowed. */
	public static boolean ICE_SPIKE_FREEZE_LOCK = true;
	public static int ICE_SPIKE_THAW_SPEED_TICKS = 20;
	public static int ICE_SPIKE_THAW_SPEED_AMPLIFIER = 0;
	public static int ICE_SPIKE_HOLDER_SPEED_TICKS = 60;
	public static int ICE_SPIKE_HOLDER_SPEED_AMPLIFIER = 0;

	/**
	 * The Frost Bear (geo/FrostBear), a boss from the Frost Bear Sigil. Three stages: with the spike man inside it, then
	 * (below EJECT_HEALTH_PCT of its health) the spike man is thrown out with a BOOM and it goes mad (faster, harder),
	 * then (at FLEE_HEALTH_PCT) it gets tired for TIRED_TICKS and runs for FLEE_TICKS - it never dies, it leaves, and
	 * everybody who hurt it gets a Blue Bell. SCALE is its generic.scale (also changeable with /attribute).
	 */
	public static double FROST_BEAR_HEALTH = 400.0;
	public static double FROST_BEAR_DAMAGE = 10.0;
	public static double FROST_BEAR_SPEED = 0.27;
	public static double FROST_BEAR_SCALE = 3.0;
	public static double FROST_BEAR_EJECT_HEALTH_PCT = 0.6;
	public static double FROST_BEAR_FLEE_HEALTH_PCT = 0.15;
	public static double FROST_BEAR_MAD_SPEED_MULT = 1.35;
	public static double FROST_BEAR_MAD_DAMAGE_MULT = 1.5;
	public static int FROST_BEAR_SPIKE_COOLDOWN_TICKS = 110;
	public static int FROST_BEAR_SPIKE_WARN_TICKS = 24;
	public static float FROST_BEAR_SPIKE_DAMAGE = 8.0f;
	public static double FROST_BEAR_SPIKE_RADIUS = 2.5;
	public static int FROST_BEAR_SLOW_TICKS = 40;
	public static float FROST_BEAR_BOOM_DAMAGE = 10.0f;
	public static double FROST_BEAR_BOOM_RADIUS = 9.0;
	public static double FROST_BEAR_BOOM_KNOCKBACK = 1.8;
	public static int FROST_BEAR_TIRED_TICKS = 80;
	public static int FROST_BEAR_FLEE_TICKS = 100;
	public static int FROST_BEAR_BELLS_PER_PLAYER = 0;

	/**
	 * The Blue Bell (ability/BlueBell, dropped by the Frost Bear): it flies out of your hand and strikes the nearest enemies
	 * within RANGE, STRIKES times. Every strike is more violent: damage = DAMAGE_BASE + DAMAGE_STEP x strike number, it flies
	 * faster (SPEED grows SPEED_GROWTH per strike) and waits less (DELAY down to MIN_DELAY). After the last strike a
	 * BLIZZARD rages round you for BLIZZARD_TICKS (radius BLIZZARD_RADIUS): enemies in it are slowed, frozen and take
	 * BLIZZARD_DAMAGE every second. Without a target for IDLE_TICKS it comes back early. COOLDOWN starts when it is thrown.
	 */
	public static int BLUE_BELL_COOLDOWN_TICKS = 20 * 60;
	public static int BLUE_BELL_STRIKES = 7;
	public static double BLUE_BELL_RANGE = 24.0;
	public static float BLUE_BELL_DAMAGE_BASE = 4.0f;
	public static float BLUE_BELL_DAMAGE_STEP = 1.5f;
	public static double BLUE_BELL_SPEED = 1.0;
	public static double BLUE_BELL_SPEED_GROWTH = 0.18;
	public static int BLUE_BELL_DELAY_TICKS = 16;
	public static int BLUE_BELL_MIN_DELAY_TICKS = 4;
	public static int BLUE_BELL_IDLE_TICKS = 80;
	public static int BLUE_BELL_BLIZZARD_TICKS = 160;
	public static double BLUE_BELL_BLIZZARD_RADIUS = 14.0;
	public static float BLUE_BELL_BLIZZARD_DAMAGE = 3.0f;
	public static int BLUE_BELL_BLIZZARD_SLOW_AMPLIFIER = 2;

	// ---------------------------------------------------------------
	// Verdant (all in aurapoints-verdant.json) - first test version
	// ---------------------------------------------------------------

	/** Whether /aura roll can give Verdant (/aura setaura works either way). */
	public static boolean VERDANT_ROLLABLE = true;

	/**
	 * Vine Hook (active): roots reach for the crosshair (RANGE blocks, HITBOX margin around targets),
	 * catch the first mob or player, deal DAMAGE and carry it to right in front of you - through any block.
	 */
	public static int VINE_HOOK_COOLDOWN_TICKS = 20 * 12;
	public static double VINE_HOOK_RANGE = 22.0;
	public static double VINE_HOOK_HITBOX = 0.2;
	public static float VINE_HOOK_DAMAGE = 3.0f;
	/** Where the two roots burst out: SIDE blocks left and right of you, FORWARD blocks in front (negative = behind). */
	public static double VINE_HOOK_ROOT_SIDE = 1.2;
	public static double VINE_HOOK_ROOT_FORWARD = 0.0;
	/**
	 * Timing (ticks): the roots first rip straight up out of the ground (RISE_HEIGHT blocks) in RISE_TICKS,
	 * then lash out to the target in REACH_TICKS, speeding up as they go - WINDUP 1 = steady,
	 * higher = a slower start and a faster snap at the end. A catch carries the target to you over
	 * CARRY_TICKS; then the roots sink back over RETRACT_TICKS.
	 */
	public static int VINE_HOOK_RISE_TICKS = 3;
	/** How high the roots rip straight up out of the ground before they bend over toward the target. */
	public static double VINE_HOOK_RISE_HEIGHT = 2.2;
	/** Until the roots arrive you can drag the aim this many degrees off where you first aimed (0 = no dragging). */
	public static double VINE_HOOK_DRAG_DEGREES = 12.0;
	/**
	 * Forgiving aim: a mob or player within GRAB_RADIUS blocks of your line of aim counts as hit (the one
	 * closest along the line wins); when the roots arrive with nothing locked on, one within TIP_RADIUS of
	 * where they ended is caught anyway. 0 = exact aim only.
	 */
	public static double VINE_HOOK_GRAB_RADIUS = 0.5;
	public static double VINE_HOOK_TIP_RADIUS = 0.5;
	/** After a catch, Entanglement can't be used for this long (so a pulled target can't be caged right away). 0 = no lock. */
	public static int VINE_HOOK_ENTANGLE_LOCK_TICKS = 20 * 4;
	public static int VINE_HOOK_REACH_TICKS = 4;
	public static double VINE_HOOK_WINDUP = 2.0;
	public static int VINE_HOOK_CARRY_TICKS = 8;
	public static int VINE_HOOK_RETRACT_TICKS = 5;

	/**
	 * Entanglement (active): a trap set within RANGE blocks (see TRAP_* below). Whoever it catches - roots grab it where it
	 * stands for GRAB_TICKS, whip it back to that spot over WHIP_TICKS and wind it up in the arms. If nobody is
	 * caught in time, the trap leaves a cloud of Poison (AMPLIFIER 0 = I, 1 = II, for POISON_TICKS; see CLOUD_*).
	 * GRAB_SLOWNESS is unused (left over from an older grab; kept so existing config files stay valid).
	 * A player stays stuck until they break free: CUT_CHANCE of the time by cutting 3 green
	 * roots, else by mashing W A S D - MASH_PRESSES in all, at least MASH_MIN_PER_KEY of each key.
	 * Mobs break free after MOB_TICKS.
	 */
	public static int ENTANGLE_COOLDOWN_TICKS = 20 * 20;
	public static double ENTANGLE_RANGE = 20.0;
	public static int ENTANGLE_POISON_AMPLIFIER = 1;
	public static int ENTANGLE_POISON_TICKS = 20 * 10;
	/** GRAB_TICKS: every arm seizes the caught one (short = violent); WHIP_TICKS: it's yanked into the middle while they wind round it. */
	public static int ENTANGLE_GRAB_TICKS = 4;
	public static int ENTANGLE_WHIP_TICKS = 6;
	public static double ENTANGLE_GRAB_SLOWNESS = 0.6;
	public static double ENTANGLE_CUT_CHANCE = 0.5;
	public static int ENTANGLE_MASH_PRESSES = 24;
	public static int ENTANGLE_MASH_MIN_PER_KEY = 4;
	public static int ENTANGLE_MOB_TICKS = 20 * 5;
	/**
	 * The trap: a nest of roots TRAP_RADIUS blocks round that grows out of the ground over TRAP_ARM_TICKS (only a
	 * warning, it catches nobody yet), then waits TRAP_TICKS for someone to step in before it sinks back.
	 */
	public static double ENTANGLE_TRAP_RADIUS = 1.3;
	public static int ENTANGLE_TRAP_ARM_TICKS = 12;
	public static int ENTANGLE_TRAP_TICKS = 20 * 15;
	/** How long (ticks) someone has to stay inside the armed trap in a row before it springs; stepping out resets it. */
	public static int ENTANGLE_TRAP_STAY_TICKS = 10;
	/** How many root arms burst out to wrap up whoever is caught (3 of them turn green in "cut the roots" mode). */
	public static int ENTANGLE_ARMS = 11;
	/** Arm size (length and thickness; wound round someone they only grow a third as much) and how fast they thrash (1 = original). */
	public static double ENTANGLE_ARM_SCALE = 1.4;
	public static double ENTANGLE_THRASH_SPEED = 0.6;
	/**
	 * Hitting someone wrapped up (anyone's hit) loosens the roots: an arm tears loose, MASH mode gets HIT_MASH_PER_KEY
	 * presses on every key, and from the HIT_CHANCE_FROM-th hit on, each hit frees them at once with HIT_FREE_CHANCE.
	 */
	public static int ENTANGLE_HIT_MASH_PER_KEY = 1;
	public static int ENTANGLE_HIT_CHANCE_FROM = 3;
	public static double ENTANGLE_HIT_FREE_CHANCE = 0.35;
	/** Nobody caught before the trap runs out: a cloud of poison (POISON_AMPLIFIER, POISON_TICKS per breath) CLOUD_RADIUS round, for CLOUD_TICKS. 0 = none. */
	public static double ENTANGLE_CLOUD_RADIUS = 2.5;
	public static int ENTANGLE_CLOUD_TICKS = 20 * 6;

	/**
	 * Verdant Viper (active): a snake head that follows your crosshair over the ground at SPEED blocks a tick
	 * (0.95 = 19 a second), turning at most TURN_DEGREES a tick, up to RANGE blocks from you, leaving a root
	 * trail. Its bite (anything within BITE_RADIUS) deals DAMAGE with Poison (AMPLIFIER, TICKS) and ends it.
	 * While it's out you can't move, be hurt, knocked back, eat or heal. Press the key again to call it back
	 * once it has been out CANCEL_AFTER_TICKS. If another player kills it (HITS hits) you take KILL_DAMAGE and are stunned: STUN_MAX_TICKS if killed at once, down to STUN_MIN_TICKS if it lived
	 * STUN_SCALE_TICKS or longer. The trail stays TRAIL_STAY_TICKS after it ends, then withers away.
	 */
	public static int VIPER_COOLDOWN_TICKS = 20 * 25;
	public static double VIPER_RANGE = 400.0;
	public static double VIPER_SPEED = 0.95;
	public static double VIPER_TURN_DEGREES = 45.0;
	/** Walls up to CLIMB_HEIGHT blocks it climbs, straight up their face at CLIMB_SPEED blocks a tick (0.85 = 17 a second); taller ones stop it. */
	public static double VIPER_CLIMB_HEIGHT = 2.0;
	public static double VIPER_CLIMB_SPEED = 0.85;
	/** Size of the viper's head (1 = full size; its hitbox shrinks with it, down to a hittable minimum). */
	public static double VIPER_SCALE = 0.9;
	/** How thick the viper's root trail is, in blocks (a torch is 0.125). */
	public static double VIPER_TRAIL_WIDTH = 0.25;
	public static float VIPER_DAMAGE = 3.0f;
	public static int VIPER_POISON_AMPLIFIER = 1;
	public static int VIPER_POISON_TICKS = 20 * 10;
	public static double VIPER_BITE_RADIUS = 1.3;
	/** A mob or player within this many blocks of your crosshair line (up to 96 blocks out) is homed in on. */
	public static double VIPER_AIM_ASSIST = 1.5;
	public static int VIPER_HITS = 1;
	public static int VIPER_CANCEL_AFTER_TICKS = 20 * 10;
	public static float VIPER_KILL_DAMAGE = 3.0f;
	public static int VIPER_STUN_MAX_TICKS = 20 * 5;
	public static int VIPER_STUN_MIN_TICKS = 20;
	public static int VIPER_STUN_SCALE_TICKS = 20 * 10;
	public static int VIPER_TRAIL_STAY_TICKS = 40;
	public static int VIPER_TRAIL_MAX = 160;

	/** Bloom (passive): while sneaking, every INTERVAL_TICKS up to PLANTS_PER_PULSE plants within RADIUS blocks get bone meal. */
	public static int BLOOM_INTERVAL_TICKS = 20;
	public static int BLOOM_RADIUS = 4;
	public static int BLOOM_PLANTS_PER_PULSE = 2;

	/** Green Thumb (passive): the chance (0.25 = 25%) that breaking a fully grown crop rolls its loot a second time. */
	public static double GREEN_THUMB_CHANCE = 0.25;

	/** Well Fed (passive): plant foods give this much more saturation (0.5 = +50% of the food's own, never above the food level). */
	public static double WELL_FED_SATURATION_BONUS = 0.5;

	/** Thornless (passive): sweet berry bush and cactus damage is cut by this much (0.5 = half)... */
	public static double THORNLESS_DAMAGE_REDUCTION = 0.5;
	/** ...and from this Verdant Mastery level up (1-5) they do no damage at all. 6 = never. */
	public static int THORNLESS_IMMUNE_MASTERY = 5;

	/** Virulence (passive): poisoned targets take this much more damage (0.25 = +25%) from the Verdant player's hits and abilities. */
	public static double VIRULENCE_BONUS = 0.25;

	// ---------------------------------------------------------------
	// Thunder (all in aurapoints-thunder.json) - first test version
	// ---------------------------------------------------------------

	/** Whether /aura roll can give Thunder (/aura setaura works either way). */
	public static boolean THUNDER_ROLLABLE = true;

	/** Whether /aura roll (and /aura switch) can give Resonance (/aura setaura works either way). Off since 5.27.0: Resonance is
	 * retired - whoever holds it keeps it, nobody new gets it, and it gets no new content. */
	public static boolean RESONANCE_ROLLABLE = false;

	/**
	 * Thunderbolt of Zeus (active), three throws per use. The first press leaps you up (LEAP_VELOCITY) and,
	 * LEAP_TICKS later, you hang in the air (HOVER; no walking, camera free) until the combo ends. Throw 1
	 * goes off FIRST_THROW_DELAY_TICKS after the press: a hitscan bolt up to RANGE blocks (HITBOX margin
	 * around targets) for DAMAGE, arcing on to CHAIN_TARGETS enemies within CHAIN_RADIUS of each other for
	 * CHAIN_DAMAGE_FRACTION of it. Throw 2: the same, quicker, for QUICK_DAMAGE. Throws need THROW_GAP_TICKS
	 * between them; wait over COMBO_TICKS and the combo ends. Throw 3, Wrath of Zeus: WRATH_WINDUP_TICKS
	 * while a cloud (WRATH_CLOUD_HEIGHT up) gathers over the aim, then WRATH_DAMAGE at the middle down to
	 * WRATH_EDGE_FRACTION of it at WRATH_RADIUS, thrown back (KNOCKBACK, LIFT) and paralyzed PARALYZE_TICKS
	 * (+ PARALYZE_PER_CHARGE_TICKS per charge; players stunned, mobs slowed); WRATH_EXTRA_BOLTS more bolts
	 * hit around it (EXTRA_DAMAGE within EXTRA_RADIUS). Every bolt hit Charges the target (up to MAX_CHARGES,
	 * fading after CHARGE_TICKS): Wrath adds OVERLOAD_DAMAGE per charge. VANILLA_LIGHTNING: the sky bolts are
	 * real (visual-only) lightning with its flash and thunder. After the combo: Slow Falling for DESCENT_TICKS.
	 */
	public static int THUNDERBOLT_COOLDOWN_TICKS = 20 * 20;
	public static double THUNDERBOLT_RANGE = 48.0;
	public static double THUNDERBOLT_HITBOX = 0.5;
	public static boolean THUNDERBOLT_HOVER = true;
	public static double THUNDERBOLT_LEAP_VELOCITY = 0.8;
	public static int THUNDERBOLT_LEAP_TICKS = 6;
	public static int THUNDERBOLT_FIRST_THROW_DELAY_TICKS = 6;
	public static int THUNDERBOLT_THROW_GAP_TICKS = 8;
	public static int THUNDERBOLT_COMBO_TICKS = 50;
	public static float THUNDERBOLT_DAMAGE = 4.0f;
	public static float THUNDERBOLT_QUICK_DAMAGE = 3.0f;
	public static int THUNDERBOLT_CHAIN_TARGETS = 2;
	public static double THUNDERBOLT_CHAIN_RADIUS = 5.0;
	public static float THUNDERBOLT_CHAIN_DAMAGE_FRACTION = 0.5f;
	public static int THUNDERBOLT_WRATH_WINDUP_TICKS = 12;
	public static double THUNDERBOLT_WRATH_CLOUD_HEIGHT = 9.0;
	public static float THUNDERBOLT_WRATH_DAMAGE = 8.0f;
	public static double THUNDERBOLT_WRATH_EDGE_FRACTION = 0.35;
	public static double THUNDERBOLT_WRATH_RADIUS = 4.5;
	public static double THUNDERBOLT_WRATH_KNOCKBACK = 1.0;
	public static double THUNDERBOLT_WRATH_LIFT = 0.5;
	public static int THUNDERBOLT_WRATH_EXTRA_BOLTS = 4;
	public static float THUNDERBOLT_WRATH_EXTRA_DAMAGE = 2.0f;
	public static double THUNDERBOLT_WRATH_EXTRA_RADIUS = 1.5;
	public static int THUNDERBOLT_PARALYZE_TICKS = 10;
	public static int THUNDERBOLT_PARALYZE_PER_CHARGE_TICKS = 8;
	public static int THUNDERBOLT_MAX_CHARGES = 3;
	public static int THUNDERBOLT_CHARGE_TICKS = 20 * 6;
	public static float THUNDERBOLT_OVERLOAD_DAMAGE = 2.0f;
	public static boolean THUNDERBOLT_VANILLA_LIGHTNING = true;
	public static int THUNDERBOLT_DESCENT_TICKS = 40;

	/**
	 * Chidori (active, hold key): charges over CHARGE_TICKS while you walk CHARGE_SLOWNESS slower; auto-release
	 * after MAX_HOLD_TICKS. Released under MIN_CHARGE it fizzles (FIZZLE_COOLDOWN_TICKS). Else a lunge along your
	 * look (pitch scaled by PITCH_FACTOR) at MIN..MAX_SPEED blocks a tick for MIN..MAX_DISTANCE blocks (by charge);
	 * the first mob or player within HITBOX of the path takes MIN..MAX_DAMAGE, gets CHARGES charges (one less
	 * if not full), is paralyzed PARALYZE_MIN..MAX_TICKS and shoved on by KNOCKBACK.
	 */
	public static int CHIDORI_COOLDOWN_TICKS = 20 * 14;
	public static int CHIDORI_FIZZLE_COOLDOWN_TICKS = 40;
	public static int CHIDORI_CHARGE_TICKS = 30;
	public static int CHIDORI_MAX_HOLD_TICKS = 100;
	public static double CHIDORI_MIN_CHARGE = 0.3;
	public static double CHIDORI_CHARGE_SLOWNESS = 0.5;
	public static double CHIDORI_PITCH_FACTOR = 0.4;
	public static double CHIDORI_MIN_SPEED = 1.3;
	public static double CHIDORI_MAX_SPEED = 2.2;
	public static double CHIDORI_MIN_DISTANCE = 6.0;
	public static double CHIDORI_MAX_DISTANCE = 14.0;
	public static double CHIDORI_HITBOX = 0.6;
	public static float CHIDORI_MIN_DAMAGE = 4.0f;
	public static float CHIDORI_MAX_DAMAGE = 10.0f;
	public static int CHIDORI_CHARGES = 2;
	public static int CHIDORI_PARALYZE_MIN_TICKS = 10;
	public static int CHIDORI_PARALYZE_MAX_TICKS = 30;
	public static double CHIDORI_KNOCKBACK = 0.8;

	/**
	 * The worthy (/aura worthy add|remove, aurapoints-worthy.json): players besides the owner who may wield Mjölnir, the aura
	 * handhelds and the World Tree Bow. false = only owners can, whatever the list says.
	 */
	public static boolean WORTHY_ENABLED = true;

	/**
	 * Mjölnir (test item, owner only): hold the Mjölnir Swing key (rebindable) to spin it; after SPIN_TICKS lightning strikes it (SKY_LIGHTNING:
	 * a real visual-only bolt too) and it is charged for CHARGED_TICKS. While charged, STREAK_HITS full hits in a row
	 * (each within STREAK_WINDOW_TICKS of the last) call a thunder strike on the last target: STRIKE_DAMAGE to it,
	 * SPLASH_DAMAGE to everyone within SPLASH_RADIUS, all thrown (KNOCKBACK) and paralyzed PARALYZE_TICKS.
	 */
	public static int MJOLNIR_SPIN_TICKS = 40;
	public static int MJOLNIR_CHARGED_TICKS = 20 * 20;
	public static boolean MJOLNIR_SKY_LIGHTNING = true;
	public static int MJOLNIR_STREAK_HITS = 3;
	public static int MJOLNIR_STREAK_WINDOW_TICKS = 40;
	public static float MJOLNIR_STRIKE_DAMAGE = 8.0f;
	public static float MJOLNIR_SPLASH_DAMAGE = 4.0f;
	public static double MJOLNIR_SPLASH_RADIUS = 3.5;
	public static double MJOLNIR_KNOCKBACK = 0.9;
	public static int MJOLNIR_PARALYZE_TICKS = 20;
	/**
	 * Throwing (right-click): flies THROW_SPEED blocks a tick (x SPUN_THROW_BOOST if thrown while spinning) up to
	 * THROW_RANGE, THROW_DAMAGE to the first mob or player (a charged hammer calls the thunder strike instead),
	 * RETURN_DAMAGE to whoever it passes on the way back.
	 */
	public static double MJOLNIR_THROW_SPEED = 1.6;
	public static double MJOLNIR_SPUN_THROW_BOOST = 1.5;
	public static double MJOLNIR_THROW_RANGE = 32.0;
	public static float MJOLNIR_THROW_DAMAGE = 7.0f;
	public static float MJOLNIR_RETURN_DAMAGE = 3.0f;
	/**
	 * Steering a thrown hammer (hold the Mjölnir Swing key while it flies): it heads for where you look (the block you aim
	 * at, at most STEER_REACH away), turning STEER_TURN of the way each tick (0.05 lazy .. 1 instant), for at most
	 * STEER_MAX_TICKS per throw; it keeps flying through mobs, hitting the same one again after STEER_REHIT_TICKS.
	 */
	public static int MJOLNIR_STEER_MAX_TICKS = 20 * 10;
	public static double MJOLNIR_STEER_TURN = 0.35;
	public static double MJOLNIR_STEER_REACH = 64.0;
	public static int MJOLNIR_STEER_REHIT_TICKS = 20;
	/**
	 * Flight (spin, then HOLD left-click): FLIGHT_SPEED blocks a tick toward wherever you look, as long as the button is held
	 * (at most FLIGHT_MAX_TICKS); FLIGHT_STEERING is how fast the heading follows your aim (0.05 lazy .. 1 instant);
	 * FLIGHT_DAMAGE to whoever is in the way; FLIGHT_COOLDOWN_TICKS after you let go.
	 */
	public static double MJOLNIR_FLIGHT_SPEED = 1.5;
	public static double MJOLNIR_FLIGHT_STEERING = 0.35;
	public static int MJOLNIR_FLIGHT_MAX_TICKS = 20 * 30;
	public static float MJOLNIR_FLIGHT_DAMAGE = 6.0f;
	public static int MJOLNIR_FLIGHT_COOLDOWN_TICKS = 40;

	/**
	 * Mjölnir Summon (5.71.0, Thunder only): the Summon key calls your bonded hammer from wherever it is - flying in
	 * through walls when it's loaded nearby, from APPEAR_DIST blocks off when it's far or its chunk isn't loaded, out of
	 * a lightning bolt from another dimension (CROSS_DIM). RANGE 0 = no limit. Every summon raises the bond's
	 * generation: an older copy crumbles the moment it ticks. Dropping it (Q) sets it down as a resting hammer only its
	 * owner can lift; an unworthy holder is jolted and it drops itself after UNWORTHY_DROP_TICKS.
	 */
	public static boolean MJOLNIR_SUMMON_ENABLED = true;
	public static int MJOLNIR_SUMMON_COOLDOWN_TICKS = 60;
	public static double MJOLNIR_SUMMON_SPEED = 2.2;
	public static int MJOLNIR_SUMMON_APPEAR_DIST = 48;
	public static boolean MJOLNIR_SUMMON_CROSS_DIM = true;
	public static int MJOLNIR_SUMMON_RANGE = 0;
	public static int MJOLNIR_UNWORTHY_DROP_TICKS = 200;
	/**
	 * Unleash (sneak + Summon, or the Mjölnir Unleash key): let it go - it hunts the enemies within RADIUS it can see,
	 * one hit each (DAMAGE; a charged hammer brings the thunder on the first), up to MAX_TARGETS, for at most TICKS, then
	 * flies home. Enemies: hostile mobs, whoever hurt you lately, and players when PvP is on (never your party).
	 */
	public static boolean MJOLNIR_UNLEASH_ENABLED = true;
	public static float MJOLNIR_UNLEASH_DAMAGE = 6.0f;
	public static double MJOLNIR_UNLEASH_SPEED = 1.8;
	public static double MJOLNIR_UNLEASH_RADIUS = 24;
	public static int MJOLNIR_UNLEASH_MAX_TARGETS = 12;
	public static int MJOLNIR_UNLEASH_TICKS = 160;
	public static int MJOLNIR_UNLEASH_COOLDOWN_TICKS = 400;

	/** Static Charge (passive): every HITS-th charged melee hit deals DAMAGE, arcs on to ARC_TARGETS more and Charges them. */
	public static int STATIC_CHARGE_HITS = 4;
	public static float STATIC_CHARGE_DAMAGE = 2.0f;
	public static int STATIC_CHARGE_ARC_TARGETS = 2;

	/** Stormborn (passive): immune to lightning; in a thunderstorm (under open sky) lightning DAMAGE_BONUS, cooldown REDUCTION, EXTRA_BOLTS for Wrath. */
	public static double STORMBORN_DAMAGE_BONUS = 0.35;
	public static double STORMBORN_COOLDOWN_REDUCTION = 0.35;
	public static int STORMBORN_EXTRA_BOLTS = 3;

	// ---------------------------------------------------------------
	// Puffish integration
	// ---------------------------------------------------------------

	/** QOL skill tree (always unlocked). /aura redeem buys points here. */
	public static final String PUFFISH_CATEGORY_MAIN = "aura";

	/** PvP skill tree (locked until a boss in #aurapoints:bosses dies). /aura redeem pvp buys points here once unlocked. */

	// ---------------------------------------------------------------
	// Resonance (aurapoints-resonance.json)
	// ---------------------------------------------------------------

	/**
	 * The noise meter (0..100) every player and mob near a Resonance player or plant has. Things you keep doing set a
	 * floor while you do them (WALK, SPRINT, USE_ITEM = eating/bow/shield, ABILITY_HOLD = an ability key held); things that
	 * happen add a burst (JUMP, LAND + LAND_PER_BLOCK fallen, BLOCK placed/broken, ATTACK, HURT, ABILITY used, DOOR =
	 * doors, trapdoors, gates, chests). It drains DECAY_PER_TICK. LOUD or more = heard. Sneaking or standing still = 0.
	 */
	public static float NOISE_LOUD = 10.0f;
	public static float NOISE_DECAY_PER_TICK = 2.0f;
	public static float NOISE_WALK = 25.0f;
	public static float NOISE_SPRINT = 55.0f;
	public static float NOISE_USE_ITEM = 40.0f;
	public static float NOISE_ABILITY_HOLD = 45.0f;
	public static float NOISE_JUMP = 35.0f;
	public static float NOISE_LAND = 20.0f;
	public static float NOISE_LAND_PER_BLOCK = 6.0f;
	public static float NOISE_BLOCK = 35.0f;
	public static float NOISE_ATTACK = 40.0f;
	public static float NOISE_HURT = 30.0f;
	public static float NOISE_ABILITY = 60.0f;
	public static float NOISE_DOOR = 30.0f;
	public static double NOISE_LISTEN_RANGE = 48.0;

	/**
	 * Echolocation (passive): a violet fog from FOG_START to FOG_END blocks (instead of Blindness: you can still sprint),
	 * and every noisy entity within RANGE glows for you through walls; a Sonic Blossom dart keeps its target glowing
	 * MARK_TICKS, noise or not.
	 */
	public static double ECHO_RANGE = 48.0;
	public static float ECHO_FOG_START = 6.0f;
	public static float ECHO_FOG_END = 18.0f;
	public static int ECHO_MARK_TICKS = 100;

	/** Sonic Blossom: planted below you, MAX at once, lives TICKS; darts every SHOT_TICKS at noisy targets within RANGE. */
	public static int BLOSSOM_COOLDOWN_TICKS = 8 * 20;
	public static int BLOSSOM_MAX = 3;
	public static int BLOSSOM_TICKS = 60 * 20;
	public static double BLOSSOM_RANGE = 8.0;
	/** How loud someone must be for a blossom to shoot (walking 25, sprinting 55 - so sprinting or louder). */
	public static float BLOSSOM_MIN_NOISE = 50.0f;
	public static int BLOSSOM_SHOT_TICKS = 10;
	public static float BLOSSOM_DART_DAMAGE = 2.0f;
	public static double BLOSSOM_DART_SPEED = 1.3;

	/**
	 * Listening Tree: planted up to PLANT_RANGE away, MAX at once, lives TICKS. Grabs the loudest within RANGE (closer wins
	 * a tie) for HOLD_TICKS, then rests REGRAB_TICKS. Held: free within EASY blocks of the trunk, pulled back harder and
	 * harder (PULL = the pull at the edge) up to LEASH blocks, never further.
	 */
	public static int LISTENING_TREE_COOLDOWN_TICKS = 15 * 20;
	public static double LISTENING_TREE_PLANT_RANGE = 6.0;
	public static int LISTENING_TREE_MAX = 3;
	public static int LISTENING_TREE_TICKS = 60 * 20;
	public static double LISTENING_TREE_RANGE = 6.0;
	public static int LISTENING_TREE_HOLD_TICKS = 80;
	public static int LISTENING_TREE_REGRAB_TICKS = 120;
	public static double LISTENING_TREE_EASY = 1.0;
	public static double LISTENING_TREE_LEASH = 3.0;
	public static double LISTENING_TREE_PULL = 0.32;
	/** Hits it takes (from anyone but its planter) to break a Listening Tree. */
	public static int LISTENING_TREE_HITS = 3;

	/**
	 * Abyssal Grasp: the tentacles reach RANGE blocks (HITBOX = how forgiving the aim is) over REACH_TICKS, seize the first
	 * mob or player (DAMAGE) and pull it in over PULL_TICKS to HOLD_DISTANCE in front of you; held HOLD_TICKS at most, then
	 * thrown (THROW_STRENGTH where you look, THROW_LIFT up); hitting a wall while flying: WALL_DAMAGE. A miss: MISS_COOLDOWN_TICKS.
	 */
	public static int GRASP_COOLDOWN_TICKS = 25 * 20;
	public static int GRASP_MISS_COOLDOWN_TICKS = 5 * 20;
	/** Hold to charge: the reach grows from MIN_RANGE to RANGE over CHARGE_TICKS; you walk CHARGE_SLOWNESS slower and the view zooms to ZOOM x the FOV. */
	public static double GRASP_RANGE = 14.0;
	public static double GRASP_MIN_RANGE = 4.0;
	public static int GRASP_CHARGE_TICKS = 30;
	public static double GRASP_CHARGE_SLOWNESS = 0.5;
	public static float GRASP_ZOOM = 0.85f;
	public static double GRASP_HITBOX = 0.6;
	public static int GRASP_REACH_TICKS = 4;
	public static int GRASP_PULL_TICKS = 16;
	public static int GRASP_HOLD_TICKS = 80;
	/** How long after the catch before a press can throw (the tentacles need a moment to wind up). */
	public static int GRASP_THROW_DELAY_TICKS = 20;
	public static double GRASP_HOLD_DISTANCE = 2.0;
	public static float GRASP_DAMAGE = 3.0f;
	public static double GRASP_THROW_STRENGTH = 2.0;
	public static double GRASP_THROW_LIFT = 0.45;
	public static float GRASP_WALL_DAMAGE = 4.0f;

	/** Sonic Blossom planting: you grab the ground for WINDUP_TICKS (slowed by WINDUP_SLOWNESS), then it grows below you. */
	public static int BLOSSOM_WINDUP_TICKS = 12;
	public static double BLOSSOM_WINDUP_SLOWNESS = 0.6;

	// ---------------------------------------------------------------
	// Handhelds (aurapoints-handhelds.json): one weapon per aura, plain hits, one ability each
	// (right-click, or the Item Use key; the World Tree Bow: sneak + right-click). Only a player of
	// the weapon's aura can use the ability while HANDHELD_AURA_ONLY is on.
	// ---------------------------------------------------------------

	public static boolean HANDHELD_AURA_ONLY = true;

	/**
	 * Maelstrom (Water, Leviathan's Anchor): TENTACLES kraken tentacles break out within RADIUS blocks, every enemy
	 * in there is dragged into a whirlpool round you for PULL_TICKS (PULL_STRENGTH inward, SPIN_STRENGTH round)
	 * with Slowness SLOW_AMPLIFIER, then a giant tentacle slams down: DAMAGE within SLAM_RADIUS.
	 */
	public static int MAELSTROM_COOLDOWN_TICKS = 30 * 20;
	public static double MAELSTROM_RADIUS = 8.0;
	public static int MAELSTROM_TENTACLES = 6;
	public static int MAELSTROM_PULL_TICKS = 60;
	public static double MAELSTROM_PULL_STRENGTH = 0.12;
	public static double MAELSTROM_SPIN_STRENGTH = 0.18;
	public static int MAELSTROM_SLOW_AMPLIFIER = 2;
	public static float MAELSTROM_DAMAGE = 10.0f;
	public static double MAELSTROM_SLAM_RADIUS = 3.5;
	public static double MAELSTROM_KNOCKUP = 0.6;

	/**
	 * Sunfall (Fire, Phoenix Fangs): point at a spot up to RANGE away, the sky over it burns red, after DELAY_TICKS
	 * a meteor crashes down: DAMAGE at the centre, falling to EDGE_DAMAGE_FRACTION at RADIUS, BURN_SECONDS on fire,
	 * knocked back; the crater glows with lava for CRATER_TICKS (CRATER_DAMAGE every second to anyone in it) and
	 * FIRES fires break out (they go out after AURA_FIRE_SECONDS).
	 */
	public static int SUNFALL_COOLDOWN_TICKS = 35 * 20;
	public static double SUNFALL_RANGE = 40.0;
	public static int SUNFALL_DELAY_TICKS = 30;
	public static float SUNFALL_DAMAGE = 12.0f;
	public static float SUNFALL_EDGE_DAMAGE_FRACTION = 0.35f;
	public static double SUNFALL_RADIUS = 5.0;
	public static double SUNFALL_KNOCKBACK = 1.2;
	public static int SUNFALL_BURN_SECONDS = 5;
	public static int SUNFALL_CRATER_TICKS = 100;
	public static float SUNFALL_CRATER_DAMAGE = 2.0f;
	public static int SUNFALL_FIRES = 10;

	/**
	 * Eye of the Storm (Wind, Stormcaller Glaive): the glaive spins out as a tornado for TICKS at SPEED blocks a tick
	 * along the ground where you look, dragging everything within PULL_RADIUS into it (PULL_STRENGTH) and hitting
	 * whoever is in its core (CORE_DAMAGE every 10 ticks); at the end it bursts: BLAST_DAMAGE and everyone within
	 * BLAST_RADIUS thrown BLAST_STRENGTH away and BLAST_LIFT up. Then the glaive flies back to you.
	 */
	public static int STORM_EYE_COOLDOWN_TICKS = 35 * 20;
	public static int STORM_EYE_TICKS = 120;
	public static double STORM_EYE_SPEED = 0.22;
	public static double STORM_EYE_PULL_RADIUS = 6.0;
	public static double STORM_EYE_PULL_STRENGTH = 0.14;
	public static float STORM_EYE_CORE_DAMAGE = 1.0f;
	public static float STORM_EYE_BLAST_DAMAGE = 6.0f;
	public static double STORM_EYE_BLAST_RADIUS = 5.0;
	public static double STORM_EYE_BLAST_STRENGTH = 2.6;
	public static double STORM_EYE_BLAST_LIFT = 1.1;

	/**
	 * Umbral Ambush (Shadow, Soul Reaper): you turn to shadow and appear behind the nearest enemy within RANGE,
	 * invisible for INVIS_TICKS. A shadow clone stays where you stood for CLONE_TICKS and strikes enemies within
	 * CLONE_REACH (CLONE_DAMAGE every CLONE_ATTACK_TICKS, gliding CLONE_SPEED toward them); your next melee hit
	 * within BONUS_TICKS deals BONUS_DAMAGE more.
	 */
	public static int UMBRAL_COOLDOWN_TICKS = 25 * 20;
	public static double UMBRAL_RANGE = 16.0;
	public static int UMBRAL_INVIS_TICKS = 60;
	public static int UMBRAL_CLONE_TICKS = 100;
	public static double UMBRAL_CLONE_REACH = 6.0;
	public static double UMBRAL_CLONE_SPEED = 0.2;
	public static float UMBRAL_CLONE_DAMAGE = 3.0f;
	public static int UMBRAL_CLONE_ATTACK_TICKS = 20;
	public static int UMBRAL_BONUS_TICKS = 100;
	public static float UMBRAL_BONUS_DAMAGE = 6.0f;

	/**
	 * Thorn Sentinel (Verdant, World Tree Bow): sneak + right-click shoots a seed (SEED_SPEED, up to SEED_RANGE);
	 * where it lands a thorn tree grows and for TICKS shoots a thorn every SHOT_TICKS at the nearest enemy within
	 * REACH: SHOT_DAMAGE each, Poison POISON_AMPLIFIER for POISON_TICKS (-1 amplifier = none).
	 */
	public static int THORN_SENTINEL_COOLDOWN_TICKS = 40 * 20;
	public static double THORN_SENTINEL_SEED_SPEED = 1.6;
	public static double THORN_SENTINEL_SEED_RANGE = 40.0;
	public static int THORN_SENTINEL_TICKS = 200;
	public static int THORN_SENTINEL_SHOT_TICKS = 15;
	public static double THORN_SENTINEL_REACH = 10.0;
	public static float THORN_SENTINEL_SHOT_DAMAGE = 2.5f;
	public static int THORN_SENTINEL_POISON_AMPLIFIER = 0;
	public static int THORN_SENTINEL_POISON_TICKS = 40;

	/**
	 * Winter's Gate (Frost, Absolute Zero): an ice wall WIDTH x HEIGHT with spikes rises DISTANCE blocks in front of you
	 * for TICKS. It stops projectiles and holds back whoever walks into it - they freeze for FREEZE_TICKS (Ice Spike's
	 * freeze). Then it shatters: shards fly out, SHARD_DAMAGE to everyone within SHARD_RADIUS of the wall.
	 */
	public static int WINTERS_GATE_COOLDOWN_TICKS = 30 * 20;
	public static double WINTERS_GATE_DISTANCE = 3.0;
	public static int WINTERS_GATE_WIDTH = 7;
	public static int WINTERS_GATE_HEIGHT = 4;
	public static int WINTERS_GATE_TICKS = 160;
	public static int WINTERS_GATE_FREEZE_TICKS = 40;
	public static float WINTERS_GATE_SHARD_DAMAGE = 6.0f;
	public static double WINTERS_GATE_SHARD_RADIUS = 6.0;

	/**
	 * Chain Strike (Thunder, Zeus Gauntlets): you turn into lightning and jump from enemy to enemy, up to TARGETS:
	 * the first within RANGE of your crosshair, each next within HOP_RANGE of the last, HOP_TICKS apart, DAMAGE each;
	 * on the last a giant bolt strikes: FINAL_DAMAGE to it and FINAL_SPLASH_DAMAGE within FINAL_RADIUS, paralyzed
	 * PARALYZE_TICKS.
	 */
	public static int CHAIN_STRIKE_COOLDOWN_TICKS = 25 * 20;
	public static double CHAIN_STRIKE_RANGE = 20.0;
	public static double CHAIN_STRIKE_HOP_RANGE = 10.0;
	public static int CHAIN_STRIKE_TARGETS = 3;
	public static int CHAIN_STRIKE_HOP_TICKS = 5;
	public static float CHAIN_STRIKE_DAMAGE = 4.0f;
	public static float CHAIN_STRIKE_FINAL_DAMAGE = 6.0f;
	public static float CHAIN_STRIKE_FINAL_SPLASH_DAMAGE = 3.0f;
	public static double CHAIN_STRIKE_FINAL_RADIUS = 3.0;
	public static int CHAIN_STRIKE_PARALYZE_TICKS = 20;

	// ---------------------------------------------------------------
	// Aura Arena (the arena dimension: duels and training grounds)
	// ---------------------------------------------------------------

	/** false: /aura arena and duels are switched off (players already inside can still /aura arena leave). */
	public static boolean ARENA_ENABLED = true;

	/** Duels: rounds when none are given, and the most a challenge may ask for. A tie after the last one adds a sudden-death round. */
	public static int DUEL_DEFAULT_ROUNDS = 3;
	public static int DUEL_MAX_ROUNDS = 9;
	/** After a duel is accepted both fighters vote for the map (ring layout) for this many seconds; 0 = no vote, a random layout. */
	public static int DUEL_VOTE_SECONDS = 15;
	/** After a duel fought to the end, both get a [Rematch] button for this long (same rounds, wager and map). 0 = no rematches. */
	public static int DUEL_REMATCH_SECONDS = 30;
	/** Aura the winner of a duel gets on top of the wager pot (0 = only the pot). */
	public static int DUEL_PRIZE_AURA = 50;
	/** The highest wager a challenge may name (each player puts it in; the winner takes both). */
	public static int DUEL_MAX_WAGER = 1000;
	/** How long the loser of a round watches as a spectator before the next round starts. */
	public static int DUEL_KNOCKOUT_SECONDS = 3;
	/**
	 * Arena matches (/aura arena match): Team Battle, Free-for-All, King of the Hill. LOBBY_SECONDS: an open match closes if not
	 * started by then. ROUNDS: best of, for teams and free-for-all. PRIZE_AURA: to each winner. SPAWN_RADIUS: the circle
	 * they start on round the ring's middle. KOTH: TARGET points (a second alone on the hill each) wins, or the most
	 * after SECONDS; the hill's RADIUS; knocked out = back after RESPAWN_SECONDS.
	 */
	public static boolean MATCH_ENABLED = true;
	public static int MATCH_LOBBY_SECONDS = 180;
	public static int MATCH_MAX_PLAYERS = 8;
	public static int MATCH_ROUNDS = 3;
	public static int MATCH_PRIZE_AURA = 30;
	public static double MATCH_SPAWN_RADIUS = 17.0;
	public static int MATCH_KOTH_TARGET = 45;
	public static int MATCH_KOTH_SECONDS = 180;
	public static double MATCH_KOTH_RADIUS = 4.0;
	public static int MATCH_KOTH_RESPAWN_SECONDS = 4;
	/**
	 * Hold the Crystal (/aura arena match create crystal): 1-8 players keep the crystal in the middle standing, as long as they can
	 * (Toast, 2026-12-20: endless). It has HEALTH (+ HEALTH_PER_PLAYER for each past the first). A wave is WAVE_SECONDS; every wave the
	 * mobs are as strong as STRENGTH_PER_WAVE waves further in Wave Survival, MOBS_PER_WAVE more of them at once (MOBS_BASE +
	 * MOBS_PER_PLAYER a player, WAVES_MAX_ALIVE at most) and one comes SPAWN_TICKS_PER_WAVE sooner (from SPAWN_TICKS down to
	 * SPAWN_TICKS_MIN). HUNTER_SHARE of them go for players; the rest for the crystal, but turn on whoever hit them for ANGER_TICKS.
	 * Knocked out = back after RESPAWN_SECONDS. Every STAGE_WAVES waves held bank STAGE_AURA and STAGE_MASTERY_XP for everyone and give
	 * the crystal STAGE_HEAL of its health back. What is banked is paid when the game is lost, or to whoever leaves.
	 */
	public static boolean CRYSTAL_ENABLED = true;
	public static int CRYSTAL_WAVE_SECONDS = 30;
	public static int CRYSTAL_STAGE_WAVES = 5;
	public static int CRYSTAL_STAGE_AURA = 20;
	public static int CRYSTAL_STAGE_MASTERY_XP = 50;
	public static double CRYSTAL_STAGE_HEAL = 0.25;
	public static double CRYSTAL_HEALTH = 200.0;
	public static double CRYSTAL_HEALTH_PER_PLAYER = 75.0;
	public static int CRYSTAL_STRENGTH_PER_WAVE = 2;
	public static int CRYSTAL_MOBS_BASE = 5;
	public static int CRYSTAL_MOBS_PER_PLAYER = 2;
	public static int CRYSTAL_MOBS_PER_WAVE = 1;
	public static int CRYSTAL_SPAWN_TICKS = 60;
	public static int CRYSTAL_SPAWN_TICKS_PER_WAVE = 5;
	public static int CRYSTAL_SPAWN_TICKS_MIN = 20;
	public static double CRYSTAL_HUNTER_SHARE = 0.25;
	public static int CRYSTAL_ANGER_TICKS = 100;
	public static int CRYSTAL_RESPAWN_SECONDS = 8;
	/**
	 * Wave Survival (/aura arena match create waves): endless waves in the ring for 1-8 players. A wave's mob budget is
	 * BUDGET_BASE + BUDGET_PER_WAVE x wave, times (1 + EXTRA_PLAYER_BONUS) for each player past the first (halved on a boss
	 * wave). At most MAX_ALIVE at once, the rest come in as others die. Every BOSS_EVERY-th wave a champion with
	 * BOSS_HEALTH_BASE + BOSS_HEALTH_PER_WAVE x wave health (more per extra player, like the budget). TOUCHED: share of aura-touched mobs from wave TOUCHED_FROM (START, rising to MAX).
	 * SCALE: from wave SCALE_FROM, +SCALE_PER_WAVE health and damage per wave. A cleared wave pays AURA_PER_WAVE (+ BOSS_BONUS)
	 * and MASTERY_XP to everyone in it; then BREAK_SECONDS of rest. COOLDOWN_MULTIPLIER: ability cooldowns while in a run
	 * (0.5 = half). GLOW_AFTER_SECONDS: the last three mobs of a wave glow after this long.
	 */
	public static boolean WAVES_ENABLED = true;
	public static int WAVES_BREAK_SECONDS = 8;
	/** The break after a boss wave: longer, since that's when players may switch aura (WAVES_AURA_SWITCH, arena/WaveAuras). */
	public static int WAVES_BOSS_BREAK_SECONDS = 20;
	public static boolean WAVES_AURA_SWITCH = true;
	/** Seconds for the aura cards, and again for the branch cards, before anything else in that break. 0 = no cards, chat buttons only. */
	public static int WAVES_AURA_PICK_SECONDS = 15;
	public static int WAVES_BUDGET_BASE = 6;
	public static int WAVES_BUDGET_PER_WAVE = 3;
	public static double WAVES_EXTRA_PLAYER_BONUS = 0.5;
	public static int WAVES_MAX_ALIVE = 24;
	public static int WAVES_BOSS_EVERY = 5;
	public static int WAVES_BOSS_HEALTH_BASE = 150;
	public static int WAVES_BOSS_HEALTH_PER_WAVE = 15;
	public static int WAVES_TOUCHED_FROM = 3;
	public static double WAVES_TOUCHED_START = 0.10;
	public static double WAVES_TOUCHED_MAX = 0.50;
	public static int WAVES_SCALE_FROM = 10;
	public static double WAVES_SCALE_PER_WAVE = 0.05;
	public static int WAVES_AURA_PER_WAVE = 2;
	public static int WAVES_BOSS_BONUS = 10;
	public static int WAVES_MASTERY_XP = 15;
	public static double WAVES_COOLDOWN_MULTIPLIER = 0.5;
	/** Run modifiers (picked when the run is opened): Swift = mobs this much faster, Brutal = this much more damage, Tough = this much more health. */
	public static double WAVES_MOD_SPEED = 0.3;
	public static double WAVES_MOD_DAMAGE = 0.5;
	public static double WAVES_MOD_HEALTH = 0.5;
	/** Extra Aura per wave for the three hard modifiers (0.25 = +25%). Modified runs never set records. */
	public static double WAVES_MOD_AURA_BONUS = 0.25;
	/** Flow: the cooldown multiplier is multiplied by this on top of WAVES_COOLDOWN_MULTIPLIER. */
	public static double WAVES_MOD_FLOW_COOLDOWN = 0.5;
	public static int WAVES_GLOW_AFTER_SECONDS = 30;
	/**
	 * Wave twists (5.15.0): after every TWIST_EVERY-th cleared wave the party votes for one of three twists, which then
	 * last the rest of the run. TWIST_VOTE_MODE "chat" = clickable buttons, "hotbar" = three items in slots 2, 4 and 6
	 * (the real hotbar is kept safe and comes back). Repeatable twists stack (TWIST_MAX_STACKS, 0 = no limit), the one-offs
	 * can be taken once per run. Hard twists (Stronger, Swarm, Swift) stop a run from setting records.
	 */
	public static boolean WAVES_TWIST_ENABLED = true;
	public static int WAVES_TWIST_EVERY = 4;
	public static int WAVES_TWIST_VOTE_SECONDS = 15;
	public static String WAVES_TWIST_VOTE_MODE = "chat";
	public static int WAVES_TWIST_MAX_STACKS = 0;
	/** Stronger monsters: extra health and damage per stack (0.25 = +25%). */
	public static double WAVES_TWIST_STRONGER = 0.25;
	/** Swarm: extra mobs per stack. */
	public static double WAVES_TWIST_SWARM = 0.25;
	/** Swift: extra mob speed per stack. */
	public static double WAVES_TWIST_SWIFT = 0.15;
	/** Bonus XP: extra Mastery XP per cleared wave, per stack. */
	public static int WAVES_TWIST_XP_BONUS = 1;
	/** Extra Aura per cleared wave for each stack of a hard repeatable twist. */
	public static int WAVES_TWIST_HARD_AURA = 1;
	// ---- Wave Survival: run rules (arena/WaveRunRules) ----
	/** After every cleared wave everyone's cooldowns are ready and mana is full, Ultimates only after a boss wave. Off = as before 5.88.0: every cooldown is ready (Ultimates too), mana stays as it is. */
	public static boolean WAVES_REFILL_ENABLED = true;
	/** Everyone down: the party may buy the wave again (arena/WaveRetry). Off = the run ends there. */
	public static boolean WAVES_RETRY_ENABLED = true;
	/** Aura price of a run's 1st, 2nd, 3rd ... retry, comma separated (whole numbers above 0); after the last one there are no more. The party shares each price. */
	public static String WAVES_RETRY_PRICES = "300,500,800,1000";
	/** How long the party may think about a retry before the run is over. */
	public static int WAVES_RETRY_SECONDS = 30;
	/** Checkpoints: clearing every CHECKPOINT_EVERY-th wave lets a player open runs that start at the wave after it. */
	public static boolean WAVES_CHECKPOINT_ENABLED = true;
	/** Waves from one checkpoint to the next. */
	public static int WAVES_CHECKPOINT_EVERY = 10;
	/** A checkpoint is only unlocked by someone who played at least this many of the waves leading to it in that run. */
	public static int WAVES_CHECKPOINT_MIN_WAVES = 5;
	/** Share of the normal Aura that the first waves of a checkpoint run pay (0.75 = 75%; fractions carry over to the next wave). */
	public static double WAVES_CHECKPOINT_PAY = 0.75;
	/** How many waves of a checkpoint run pay that smaller share. */
	public static int WAVES_CHECKPOINT_PAY_WAVES = 5;
	/** The weekly run: the same seed for everyone until Monday, with its own board. No modifiers, checkpoints or retries. */
	public static boolean WAVES_WEEKLY_ENABLED = true;
	// ---- end run rules ----

	// ---- Wave Survival: blessings (arena/WaveBlessings) ----
	/** Blessings (5.88.0): after every boss wave each player picks one of WAVES_BLESSING_CHOICES for the rest of the run. Off = no offers at all. */
	public static boolean WAVES_BLESSINGS_ENABLED = true;
	/** Blessings that are never offered, by id with commas: echo, chain_reaction, second_wind, glass_cannon, executioners_mark, vampire, momentum, last_stand, quick_hands, guardian, wild_magic. */
	public static String WAVES_BLESSINGS_OFF = "";
	public static int WAVES_BLESSING_CHOICES = 3;
	/** Seconds to pick; then a random one of the offer is taken. */
	public static int WAVES_BLESSING_PICK_SECONDS = 15;
	/** The shortest break with a blessing pick in it, and with a twist vote after the pick. */
	public static int WAVES_BLESSING_BREAK_SECONDS = 20;
	public static int WAVES_BLESSING_VOTE_BREAK_SECONDS = 35;
	/** The most all damage blessings together add to a hit (1.5 = +150%). */
	public static double WAVES_BLESSING_DAMAGE_CAP = 1.5;
	/** Echo: every EVERY-th tap cast goes off again, DELAY_TICKS later, for DAMAGE of the damage (more than 10 ticks, or the first hit's immunity eats it). */
	public static int WAVES_BLESSING_ECHO_EVERY = 4;
	public static double WAVES_BLESSING_ECHO_DAMAGE = 0.5;
	public static int WAVES_BLESSING_ECHO_DELAY_TICKS = 12;
	/** Chain Reaction: a mob killed by an ability explodes for this much (per stack) around it. */
	public static double WAVES_BLESSING_CHAIN_DAMAGE = 4.0;
	public static double WAVES_BLESSING_CHAIN_RADIUS = 3.0;
	/** Second Wind: the health you get up with (0.3 = 30%) and how far mobs are pushed away. */
	public static double WAVES_BLESSING_WIND_HEALTH = 0.3;
	public static double WAVES_BLESSING_WIND_RADIUS = 6.0;
	/** Glass Cannon: more damage, less max health (0.5 = half). */
	public static double WAVES_BLESSING_GLASS_DAMAGE = 0.6;
	public static double WAVES_BLESSING_GLASS_HEALTH = 0.5;
	/** Executioner's Mark: more damage to mobs below BELOW of their health. */
	public static double WAVES_BLESSING_MARK_DAMAGE = 0.4;
	public static double WAVES_BLESSING_MARK_BELOW = 0.3;
	/** Vampire: health per ability kill and per stack (2 = a heart), for at most MAX_PER_SECOND kills a second. */
	public static double WAVES_BLESSING_VAMPIRE_HEAL = 2.0;
	public static int WAVES_BLESSING_VAMPIRE_MAX_PER_SECOND = 3;
	/** Momentum: speed and damage per kill, for TICKS, up to MAX times. */
	public static double WAVES_BLESSING_MOMENTUM_STEP = 0.04;
	public static int WAVES_BLESSING_MOMENTUM_TICKS = 100;
	public static int WAVES_BLESSING_MOMENTUM_MAX = 5;
	/** Last Stand: below BELOW of your health you take this much less damage. */
	public static double WAVES_BLESSING_STAND_REDUCTION = 0.3;
	public static double WAVES_BLESSING_STAND_BELOW = 0.3;
	/** Quick Hands: shorter cooldowns (Mage: cheaper spells) per stack. */
	public static double WAVES_BLESSING_QUICK_HANDS = 0.15;
	/** Guardian: allies this close to you take this much less damage (several Guardians don't add up). */
	public static double WAVES_BLESSING_GUARDIAN_RADIUS = 8.0;
	public static double WAVES_BLESSING_GUARDIAN_REDUCTION = 0.15;
	/**
	 * Wild Magic: every ability's cooldown (Mage: mana price) becomes a random percent of normal between MIN and MAX, an
	 * Ultimate's cooldown between ULT_MIN and ULT_MAX, for the rest of the run. Taking it gives FREE_REROLLS of the whole
	 * set, then each costs REROLL_AURA (never rising; a weekly run has only the free ones). READY_SECONDS without an answer = ready.
	 */
	public static int WAVES_WILD_MIN = 20;
	public static int WAVES_WILD_MAX = 150;
	public static int WAVES_WILD_ULT_MIN = 50;
	public static int WAVES_WILD_ULT_MAX = 150;
	public static int WAVES_WILD_FREE_REROLLS = 2;
	public static int WAVES_WILD_REROLL_AURA = 100;
	public static int WAVES_WILD_READY_SECONDS = 30;
	// ---- end blessings ----

	// ---- Wave Survival: special waves and events (arena/WaveEvents) ----
	/** Special waves: one normal wave between every two bosses has a rule of its own, announced in the break before it. */
	public static boolean WAVES_SPECIAL_ENABLED = true;
	/** The first wave that can be a special one. */
	public static int WAVES_SPECIAL_FROM = 6;
	/** Each special wave can be switched off by itself; the others take its place. */
	public static boolean WAVES_THUNDERSTORM_ENABLED = true;
	public static boolean WAVES_BOUNTY_ENABLED = true;
	public static boolean WAVES_HOT_FLOOR_ENABLED = true;
	public static boolean WAVES_BLACKOUT_ENABLED = true;
	public static boolean WAVES_TIDE_ENABLED = true;
	/** Thunderstorm: ticks between two rounds of lightning. */
	public static int WAVES_STORM_EVERY_TICKS = 80;
	/** Thunderstorm: how long a spot is marked before it is struck, in ticks. */
	public static int WAVES_STORM_WARN_TICKS = 30;
	/** Thunderstorm: spots per round (the first one is where a player stands). */
	public static int WAVES_STORM_SPOTS = 3;
	/** Thunderstorm: radius of a strike in blocks. */
	public static double WAVES_STORM_RADIUS = 2.2;
	/** Thunderstorm: damage of a strike to players. */
	public static double WAVES_STORM_DAMAGE = 7.0;
	/** Thunderstorm: damage of a strike to mobs. */
	public static double WAVES_STORM_MOB_DAMAGE = 14.0;
	/** Bounty: seconds to catch the golden runner. */
	public static int WAVES_BOUNTY_SECONDS = 30;
	/** Bounty: Aura for the party, split evenly. */
	public static int WAVES_BOUNTY_AURA = 15;
	/** Bounty: its health before the wave's scaling (half as much again for every further player). */
	public static int WAVES_BOUNTY_HEALTH = 40;
	/** Bounty: how much faster than a zombie it runs (0.5 = 50%). */
	public static double WAVES_BOUNTY_SPEED = 0.5;
	/** Hot Floor: ticks between two rounds of zones. */
	public static int WAVES_FLOOR_EVERY_TICKS = 150;
	/** Hot Floor: zones per round (the first one is where a player stands). They glow for 2 seconds before they burn. */
	public static int WAVES_FLOOR_ZONES = 4;
	/** Hot Floor: radius of a zone in blocks. */
	public static double WAVES_FLOOR_RADIUS = 3.2;
	/** Hot Floor: how long a zone burns, in ticks. */
	public static int WAVES_FLOOR_BURN_TICKS = 100;
	/** Hot Floor: damage to players every half second. */
	public static double WAVES_FLOOR_DAMAGE = 2.0;
	/** Hot Floor: damage to mobs every half second. */
	public static double WAVES_FLOOR_MOB_DAMAGE = 3.0;
	/** Blackout: how many fewer mobs come (0.25 = a quarter). */
	public static double WAVES_BLACKOUT_FEWER = 0.25;
	/** Elemental Tide: the share of plain mobs that become touched as well. */
	public static double WAVES_TIDE_SHARE = 0.5;
	/** Small events: sometimes something turns up in the ring on a normal wave without a rule of its own. */
	public static boolean WAVES_EVENTS_ENABLED = true;
	/** The first wave that can have a small event. */
	public static int WAVES_EVENTS_FROM = 4;
	/** Chance of a small event per wave (0.2 = 20%). */
	public static double WAVES_EVENTS_CHANCE = 0.2;
	/** Each small event can be switched off by itself. */
	public static boolean WAVES_SUPPLY_ENABLED = true;
	public static boolean WAVES_CHEST_ENABLED = true;
	public static boolean WAVES_WELL_ENABLED = true;
	/** Supply Drop: seconds until the crate is gone. */
	public static int WAVES_SUPPLY_SECONDS = 25;
	/** Supply Drop: ticks someone has to stand next to it. */
	public static int WAVES_SUPPLY_HOLD_TICKS = 60;
	/** Cursed Chest: seconds until it is gone. */
	public static int WAVES_CHEST_SECONDS = 25;
	/** Cursed Chest: extra health of its three elites (0.5 = 50%). */
	public static double WAVES_CHEST_ELITE_HEALTH = 0.5;
	/** Aura Well: how many seconds it stays. */
	public static int WAVES_WELL_SECONDS = 15;
	/** Aura Well: its radius in blocks. */
	public static double WAVES_WELL_RADIUS = 3.5;
	/** Aura Well: extra damage for players fighting from inside it (0.3 = 30%). */
	public static double WAVES_WELL_DAMAGE = 0.3;
	// ---- end special waves and events ----

	// ---- Wave Survival: mobs (arena/WaveMobs) ----
	/** The wave mobs with their own behaviour; each one can be switched off by itself. They cost wave budget like the others. */
	public static boolean WAVES_SHIELDBEARER_ENABLED = true;
	public static boolean WAVES_BOMBER_ENABLED = true;
	public static boolean WAVES_MENDER_ENABLED = true;
	public static boolean WAVES_HUNTER_ENABLED = true;
	public static boolean WAVES_SPLITTER_ENABLED = true;
	/** Shieldbearer: how much of a hit from the front its shields take (0.8 = 80%). */
	public static double WAVES_SHIELD_REDUCTION = 0.8;
	/** Shieldbearer: how fast it turns, in degrees per second (slower = easier to get behind). */
	public static int WAVES_SHIELD_TURN = 55;
	/** Shieldbearer: how long its shields stay down after it was launched or stunned, in ticks. */
	public static int WAVES_SHIELD_DOWN_TICKS = 30;
	/** Shieldbearer health before the wave's scaling. */
	public static int WAVES_SHIELD_HEALTH = 24;
	/** Bomber: ticks from its death to the bang. */
	public static int WAVES_BOMBER_FUSE_TICKS = 20;
	/** Bomber: blast radius in blocks. */
	public static double WAVES_BOMBER_RADIUS = 3.5;
	/** Bomber: damage to players in the middle of the blast (half of it at the edge), before the wave's scaling. */
	public static double WAVES_BOMBER_DAMAGE = 9.0;
	/** Bomber: damage to other mobs in the middle of the blast. */
	public static double WAVES_BOMBER_MOB_DAMAGE = 20.0;
	/** Mender: health it gives back per second to the mob it heals (it does not grow with the wave). */
	public static double WAVES_MENDER_HEAL = 3.0;
	/** Mender: how close a player may come before it backs off, in blocks. */
	public static double WAVES_MENDER_DISTANCE = 7.0;
	/** Mender: how many may be alive at once (the others wait at the gate). */
	public static int WAVES_MENDER_MAX = 2;
	/** Mender: walking speed (a zombie has 0.23). */
	public static double WAVES_MENDER_SPEED = 0.24;
	/** Mender: how long a hit stops its healing, in ticks. */
	public static int WAVES_MENDER_INTERRUPT_TICKS = 40;
	/** Mender: how many a whole wave may bring; one more every WAVES_MENDER_WAVE_CAP_EVERY waves (counted from wave 5), up to the max. */
	public static int WAVES_MENDER_WAVE_CAP = 1;
	public static int WAVES_MENDER_WAVE_CAP_EVERY = 10;
	public static int WAVES_MENDER_WAVE_CAP_MAX = 3;
	/** Hunter: damage of a leap that lands on you, before the wave's scaling. */
	public static double WAVES_HUNTER_DAMAGE = 9.0;
	/** Hunter: seconds between two leaps. */
	public static double WAVES_HUNTER_COOLDOWN = 5.0;
	/** Hunter: ticks from the mark to the leap (the spot stops following you for the last third). */
	public static int WAVES_HUNTER_MARK_TICKS = 26;
	/** Hunter: how long it is stunned after a miss, in ticks. */
	public static int WAVES_HUNTER_STUN_TICKS = 50;
	/** Splitter health before the wave's scaling; its small ones have a quarter of it. */
	public static int WAVES_SPLITTER_HEALTH = 40;
	/** Splitter: how many small ones it breaks into. */
	public static int WAVES_SPLITTER_CHILDREN = 3;
	// ---- end mobs ----

	// ---- Wave Survival: boss fights (arena/WaveBosses) ----
	/** The boss fights with moves of their own (5.88.0). Off = the plain big champions of before. */
	public static boolean WAVES_BOSS_FIGHTS_ENABLED = true;
	/** Each fight can be switched off by itself; its wave then brings a plain champion. In this order: waves 5, 10, 15, 20, then round again. */
	public static boolean WAVES_BOSS_RAVAGER_ENABLED = true;
	public static boolean WAVES_BOSS_EVOKER_ENABLED = true;
	public static boolean WAVES_BOSS_DUO_ENABLED = true;
	public static boolean WAVES_BOSS_REAPER_ENABLED = true;
	/** Extra damage a boss takes while it is stunned or staggering (0.5 = 50%). */
	public static double WAVES_BOSS_OPEN_BONUS = 0.5;
	/** Ravager: how long the wall stuns it, in ticks. */
	public static int WAVES_RAVAGER_STUN_TICKS = 60;
	/** Ravager: blocks per tick of its charge. */
	public static double WAVES_RAVAGER_CHARGE_SPEED = 0.85;
	/** Ravager: damage of each attack before the wave's scaling. */
	public static double WAVES_RAVAGER_CHARGE_DAMAGE = 10.0;
	public static double WAVES_RAVAGER_GORE_DAMAGE = 7.0;
	public static double WAVES_RAVAGER_STOMP_DAMAGE = 7.0;
	/** Ravager: radius of its stomp in blocks. */
	public static double WAVES_RAVAGER_STOMP_RADIUS = 5.0;
	/** Ravager: rocks that come down when it crashes, from the second round of bosses on. */
	public static double WAVES_RAVAGER_ROCK_DAMAGE = 6.0;
	/** Evoker: damage of one fang before the wave's scaling. */
	public static double WAVES_EVOKER_FANG_DAMAGE = 5.0;
	/** Evoker: vexes per call (one more for every two players after the first). */
	public static int WAVES_EVOKER_VEXES = 2;
	/** Evoker: copies it splits into. */
	public static int WAVES_EVOKER_COPIES = 3;
	/** Evoker: the copies go after this many seconds, or when the real one has lost this much of its health (0.08 = 8%). */
	public static int WAVES_EVOKER_COPY_SECONDS = 15;
	public static double WAVES_EVOKER_MERGE_DAMAGE = 0.08;
	/** Ravager and Evoker together: each one's share of a boss's health. */
	public static double WAVES_DUO_HEALTH = 0.6;
	/** Together: seconds between two attacks they do as a pair. */
	public static int WAVES_DUO_COMBO_SECONDS = 8;
	/** Ward: how much damage the Evoker's shield takes off the Ravager (0.85 = 85%), and for how many seconds at most. */
	public static double WAVES_WARD_REDUCTION = 0.85;
	public static int WAVES_WARD_SECONDS = 14;
	/** Reaper: damage of each attack before the wave's scaling. */
	public static double WAVES_REAPER_SLAM_DAMAGE = 7.0;
	public static double WAVES_REAPER_SLASH_DAMAGE = 7.0;
	/** Reaper: damage of the slash the mark announces. */
	public static double WAVES_REAPER_MARK_DAMAGE = 13.0;
	public static double WAVES_REAPER_SLAM_RADIUS = 2.4;
	public static double WAVES_REAPER_SLASH_RADIUS = 3.2;
	/** Reaper: seconds from the mark to its slash. */
	public static double WAVES_REAPER_MARK_SECONDS = 5.0;
	/** Reaper: the share of its health the others have to take off to break the mark (0.05 = 5%). */
	public static double WAVES_REAPER_BREAK = 0.05;
	// ---- end boss fights ----

	/** The 3-2-1 countdown on the pads before each round. */
	public static int DUEL_COUNTDOWN_SECONDS = 3;
	/** A challenge nobody answers runs out after this long. */
	public static int DUEL_CHALLENGE_TIMEOUT_SECONDS = 60;

	/**
	 * Ultimates (ability/Ultimates): one per aura, unlocked by the Awakening quest (Mastery V), on the Ultimate key.
	 * All share ULTIMATE_COOLDOWN_SECONDS.
	 */
	public static int ULTIMATE_COOLDOWN_SECONDS = 300;
	// ---- The awakening altar in the arena (arena/AltarRitual) ----
	/** With the altar on, an aura's Awakening quest only unlocks its ritual at the altar; off = the quest awakens at once, as before 5.26. */
	public static boolean ULT_ALTAR_ENABLED = true;
	/** What the ritual costs in Aura, and the Mastery level of the aura it asks for. */
	public static int ULT_ALTAR_COST = 800;
	public static int ULT_ALTAR_MASTERY = 5;

	/** Shadow - Eclipse: darkness on enemy players within RANGE, then you blink behind up to TARGETS enemies, one strike each. */
	public static double ULT_ECLIPSE_RANGE = 16.0;
	public static int ULT_ECLIPSE_TARGETS = 5;
	public static float ULT_ECLIPSE_DAMAGE = 7.0f;
	public static int ULT_ECLIPSE_DARKNESS_TICKS = 140;
	/** Water - Tidal Ascension: carried up on a column of water, then a ring wave crashes out to RADIUS; heals you HEAL. */
	public static double ULT_TIDAL_RADIUS = 10.0;
	public static float ULT_TIDAL_DAMAGE = 9.0f;
	public static double ULT_TIDAL_KNOCKBACK = 1.4;
	public static float ULT_TIDAL_HEAL = 8.0f;
	/** Fire - Phoenix: fly for TICKS (sneak to dive early) burning whoever you pass, then dive into a blast. No block damage. */
	public static int ULT_PHOENIX_TICKS = 100;
	public static double ULT_PHOENIX_SPEED = 0.9;
	public static float ULT_PHOENIX_TOUCH_DAMAGE = 3.0f;
	public static float ULT_PHOENIX_BLAST_DAMAGE = 12.0f;
	public static double ULT_PHOENIX_BLAST_RADIUS = 5.0;
	/** Wind - Tempest: you hover in the eye of a tornado for TICKS; it pulls in enemies within RADIUS, then flings them. */
	public static int ULT_TEMPEST_TICKS = 120;
	public static double ULT_TEMPEST_RADIUS = 8.0;
	public static float ULT_TEMPEST_DAMAGE = 2.0f;
	public static float ULT_TEMPEST_FLING_DAMAGE = 5.0f;
	/** Frost - Permafrost: a freezing field out to RADIUS freezes every enemy for FREEZE_TICKS, then it all shatters. */
	public static double ULT_PERMAFROST_RADIUS = 10.0;
	public static int ULT_PERMAFROST_FREEZE_TICKS = 60;
	public static float ULT_PERMAFROST_SHATTER_DAMAGE = 10.0f;
	/** Verdant - Overgrowth: a great tree grows behind you for TICKS; its roots hold enemies within RADIUS, its petals heal you. */
	public static int ULT_OVERGROWTH_TICKS = 160;
	public static double ULT_OVERGROWTH_RADIUS = 9.0;
	public static int ULT_OVERGROWTH_ROOT_TICKS = 80;
	public static float ULT_OVERGROWTH_THORN_DAMAGE = 1.5f;
	public static float ULT_OVERGROWTH_HEAL = 1.0f;
	/** Thunder - Judgement: you rise and call down BOLTS bolts on enemies within RANGE, then one giant bolt at your aim. */
	public static double ULT_JUDGEMENT_RANGE = 20.0;
	public static int ULT_JUDGEMENT_BOLTS = 7;
	public static float ULT_JUDGEMENT_BOLT_DAMAGE = 6.0f;
	public static float ULT_JUDGEMENT_FINAL_DAMAGE = 14.0f;
	public static double ULT_JUDGEMENT_FINAL_RADIUS = 4.0;

	/**
	 * Aura Mastery (ability/Mastery): using an aura earns its mastery XP; the FTB "Aura Mastery" quests hand out
	 * levels I-V at these XP totals (keep the quest book in step if you change them). Each level cuts the aura's
	 * cooldowns by COOLDOWN_CUT_PER_LEVEL and adds PARTICLE_BOOST_PER_LEVEL more particles to its abilities as they
	 * go off. A duel round won adds DUEL_ROUND_XP.
	 */
	public static boolean MASTERY_ENABLED = true;
	public static int MASTERY_XP_LEVEL_1 = 100;
	public static int MASTERY_XP_LEVEL_2 = 300;
	public static int MASTERY_XP_LEVEL_3 = 750;
	public static int MASTERY_XP_LEVEL_4 = 1500;
	public static int MASTERY_XP_LEVEL_5 = 3000;
	public static double MASTERY_COOLDOWN_CUT_PER_LEVEL = 0.02;
	public static double MASTERY_PARTICLE_BOOST_PER_LEVEL = 0.15;
	public static int MASTERY_DUEL_ROUND_XP = 15;

	/** Vanilla experience points for every stunt pulled off (a boss stunt gives BOSS_MULTIPLIER times as much); 0 = none. */
	public static int STUNT_XP_POINTS = 15;
	public static double STUNT_XP_BOSS_MULTIPLIER = 3.0;

	/**
	 * Idle animations: a player standing still (not moving, looking round or doing anything) for START seconds
	 * plays a little animation of their aura, then another every GAP_MIN..GAP_MAX seconds while they stay put.
	 */
	public static boolean IDLE_ENABLED = true;
	public static int IDLE_START_SECONDS = 8;
	public static int IDLE_GAP_MIN_SECONDS = 15;
	public static int IDLE_GAP_MAX_SECONDS = 25;

	/** Sparring: players in the Training Hall's Spar Pit can fight each other there (a knockout sends you back to the door). */
	public static boolean ARENA_HALL_PVP = true;

	/** A training dummy heals back to full this long after its last hit (its damage-per-second count starts over too). */
	public static int TRAINING_DUMMY_RESET_SECONDS = 4;

	/**
	 * The DPS challenge only starts once you haven't used an ability with free cooldowns (your training
	 * cooldowns off, or /aura cooldowns off) for this long, so blossoms, trees and the like spammed beforehand
	 * can't add to it. It won't start at all, and a running one is cancelled, while /aura cooldowns off is on.
	 */
	public static int TRAINING_CHALLENGE_CLEAN_SECONDS = 30;

	// ---------------------------------------------------------------
	// Local storms (5.39.0): aurapoints-weather.json
	// ---------------------------------------------------------------

	/** Drifting storms in the overworld, one per aura: the matching aura hits harder and recovers faster inside, everything inside carries the storm's reaction mark. */
	public static boolean STORM_ENABLED = true;
	/** Minutes between storms forming (each time 75-125% of this), near a random player in the overworld. */
	public static double STORM_INTERVAL_MINUTES = 45;
	/** At most this many at once. */
	public static int STORM_MAX = 2;
	/** How long one lasts, its radius in blocks and the fade at each end. */
	public static int STORM_MINUTES = 20;
	public static int STORM_RADIUS = 120;
	public static int STORM_FADE_SECONDS = 30;
	/** Where a new one forms: this many blocks from the player it picked. */
	public static int STORM_SPAWN_MIN = 300;
	public static int STORM_SPAWN_MAX = 600;
	/** Drift speed, blocks per second. */
	public static double STORM_SPEED_MIN = 1.0;
	public static double STORM_SPEED_MAX = 3.0;
	/** Inside a storm of your aura: damage multiplier bonus (0.1 = +10%) and cooldown reduction (0.1 = 10% shorter). */
	public static double STORM_DAMAGE_BONUS = 0.10;
	public static double STORM_COOLDOWN_CUT = 0.10;
	/** Thunderhead: chance per second per player of a harmless bolt nearby. */
	public static double STORM_LIGHTNING_CHANCE = 0.03;
	/** Blizzard: freeze ticks build up to this cap, about +10 a second (140 = freezing damage starts, so keep it under). */
	public static int STORM_FREEZE_CAP = 100;
	/** Gale: sideways push per second along the storm's drift. */
	public static double STORM_GALE_PUSH = 0.12;
	/** Spore Bloom: crops near each player given a bone meal grow per second. */
	public static int STORM_SPORE_GROWTH = 2;
	/** Umbra: mobs lose a target farther than this many blocks. */
	public static double STORM_UMBRA_SIGHT = 12;

	// ---------------------------------------------------------------
	// Territory shrines (5.42.0): general
	// ---------------------------------------------------------------

	/** Shrines: ruins in the wild to rebuild, attune to your FTB team and aura, keep powered and defend. */
	public static boolean SHRINE_ENABLED = true;
	/** One ruined shrine per region this many blocks wide (a seeded spot, built when a player first comes near). */
	public static int SHRINE_SPACING = 640;
	/** What rebuilding a ruin takes: "item*count" separated by commas. */
	public static String SHRINE_REPAIR_ITEMS = "minecraft:stone_bricks*32,minecraft:gold_ingot*8";
	/** Attuning: seconds standing at the core, then this much Aura. */
	public static int SHRINE_CHANNEL_SECONDS = 10;
	public static int SHRINE_POWER_COST = 150;
	/** Topping up: Aura for this much power (out of 100). */
	public static int SHRINE_TOPUP_COST = 50;
	public static double SHRINE_TOPUP_POWER = 25;
	/** Power lost per Minecraft day (20 min). */
	public static double SHRINE_DECAY_PER_DAY = 20;
	/** The team's buff within this radius: damage for every member, more for the shrine's own aura, Regeneration at this power or more. */
	public static int SHRINE_RADIUS = 48;
	public static double SHRINE_TEAM_DAMAGE = 0.05;
	public static double SHRINE_AURA_DAMAGE = 0.05;
	public static double SHRINE_REGEN_POWER = 75;
	/** A rival at the core drains this much power per second (this share of it while no owner is online). */
	public static double SHRINE_DRAIN_PER_SECOND = 2;
	public static double SHRINE_OFFLINE_DRAIN_SHARE = 0.5;

	// ---------------------------------------------------------------
	// Aura Rifts (5.41.0): general
	// ---------------------------------------------------------------

	/** Rifts: a tear opens in the overworld now and then; walk in for the Relic Trials (5.46): four puzzle islands give shards, the altar forges the relic, its guardian wakes. */
	public static boolean RIFT_ENABLED = true;
	/** Minutes between tears (each time 75-125% of this), near a random overworld player. */
	public static double RIFT_INTERVAL_MINUTES = 90;
	/** How long a tear stays open, and how many can go in. */
	public static int RIFT_OPEN_SECONDS = 600;
	public static int RIFT_MAX_PLAYERS = 4;
	/** Seconds the party has to vote on the difficulty in the entry hall (it ends early once everyone stands on a plate). */
	public static int RIFT_VOTE_SECONDS = 30;
	/** A run's time limit in minutes at Medium (other difficulties scale from it); the Reliquary unravels after it (0 = none). */
	public static int RIFT_TIME_LIMIT_MINUTES = 25;
	/** Touched mobs a puzzle mistake calls up (Rune Sequence; a wrong Resonance mound calls one). */
	public static int RIFT_PUZZLE_FAIL_MOBS = 2;
	/** Seconds a knocked out player waits (as a spectator) before coming back at the altar. */
	public static int RIFT_KNOCKOUT_SECONDS = 12;
	/** The Reliquary's doors scene after the vote: a rising bell theme, wind gushing out of the nave, sparks and a flash (false = the quiet old scene). */
	public static boolean RIFT_CUTSCENE_DRAMA = true;
	/** Most mobs a single trial's mistakes may have alive at once (1-12); a trial reset clears them. */
	public static int RIFT_TRIAL_MOB_CAP = 4;
	/** Reliquary: Keystones each wing's broken portal needs before it works (they lie hidden in pots around the monument; each one set rebuilds part of the arch). 0 = the portals just work. Max 6. */
	public static int RIFT_PORTAL_KEYSTONES = 3;
	/** Reliquary: a broken portal's arch must be rebuilt from the stones lying about its wing, following the model beside it, before the Keystones light it. false = the Keystones alone rebuild it. */
	public static boolean RIFT_PORTAL_STONES = true;
	/** Hold-and-release skill checks in the rift (lighting a portal's Keystones, lifting a sigil, pulling the dig's shard). false = those just work as before. */
	public static boolean RIFT_SKILL_CHECKS = true;
	/** The Relic Warden's Aspects: as its health falls the crypt turns on the players - sound rings, roots, pillar beams, meteors - each with a short scene. false = the plain fight. */
	public static boolean RIFT_WARDEN_ASPECTS = true;
	/** Weeping Statues: how many statues a run starts with (min 3), plus one more per this many tiers above Easy (0 = never), plus RIFT_STATUES_PER_PLAYER for every player beyond the first, capped at RIFT_STATUES_MAX (10 at most). */
	public static int RIFT_STATUES_BASE = 3;
	public static int RIFT_STATUES_PER_PLAYER = 1;
	public static int RIFT_STATUES_TIER_STEP = 2;
	public static int RIFT_STATUES_MAX = 8;
	/** Weeping Statues, dread: a player who keeps a statue in view builds dread; at the limit their eyes give (they blink) and their gaze does not hold the statues for the blink seconds. Looking away drains it. 0 stare seconds = off. */
	public static double RIFT_STATUES_STARE_SECONDS = 14;
	public static double RIFT_STATUES_BLINK_SECONDS = 1.5;
	/** How fast dread drains while no statue is in view, relative to how fast it builds (1 = equal). */
	public static double RIFT_STATUES_DREAD_RECOVERY = 2;
	/** The guardian's summon waves: a mob budget (zombie 1 ... blaze 5) of BASE + PER_ROOM x wave, +50% per extra player. */
	public static int RIFT_BUDGET_BASE = 8;
	public static int RIFT_BUDGET_PER_ROOM = 4;
	/** Extra health and damage for the realm's mobs per trial solved (0.15 = +15% after the first...). */
	public static double RIFT_SCALE_PER_ROOM = 0.15;
	/** The guardian's health, and the share more per extra player. */
	public static double RIFT_BOSS_HEALTH = 520;
	public static double RIFT_BOSS_HEALTH_PER_PLAYER = 0.5;
	/** Rewards: Aura and mastery XP per trial solved and for the guardian; relic chance per player (always on your first clear of an aura). */
	public static int RIFT_ROOM_AURA = 20;
	public static int RIFT_BOSS_AURA = 80;
	public static int RIFT_ROOM_MASTERY_XP = 15;
	public static int RIFT_BOSS_MASTERY_XP = 60;
	public static double RIFT_RELIC_CHANCE = 0.5;

	// ---------------------------------------------------------------
	// Elemental relics (5.40.0): general
	// ---------------------------------------------------------------

	/** Relics: worn in an accessory slot, a relic of another aura gives a small echo of its passives (/aura relic). */
	public static boolean RELIC_ENABLED = true;
	/** How many different relics count at once. */
	public static int RELIC_MAX_EQUIPPED = 2;
	/** Chance that a chest filled from one of RELIC_CHEST_TABLES also holds a relic. */
	public static double RELIC_CHEST_CHANCE = 0.08;
	public static String RELIC_CHEST_TABLES = "minecraft:chests/simple_dungeon,minecraft:chests/desert_pyramid,minecraft:chests/jungle_temple,"
			+ "minecraft:chests/stronghold_corridor,minecraft:chests/ancient_city,minecraft:chests/bastion_treasure,minecraft:chests/end_city_treasure,"
			+ "minecraft:chests/woodland_mansion,minecraft:chests/abandoned_mineshaft,minecraft:chests/pillager_outpost";
	/** Buying a random relic, and trading the one in your hand for another. */
	public static int RELIC_SHOP_COST = 300;
	public static int RELIC_REROLL_COST = 100;
	/** Ember (Fire): more damage to targets under this share of their health. */
	public static double RELIC_EMBER_BONUS = 0.10;
	public static double RELIC_EMBER_HEALTH = 0.30;
	/** Tide (Water): less damage taken from attacks. */
	public static double RELIC_TIDE_REDUCTION = 0.06;
	/** Zephyr (Wind): less fall damage. */
	public static double RELIC_ZEPHYR_FALL = 0.40;
	/** Rime (Frost): more damage to frozen or slowed targets. */
	public static double RELIC_RIME_BONUS = 0.08;
	/** Thorn (Verdant): more damage to poisoned targets. */
	public static double RELIC_THORN_BONUS = 0.12;
	/** Bedrock (Earth): knockback resistance (1.0 = none at all). */
	public static double RELIC_BEDROCK_KNOCKBACK = 0.20;
	/** Halo (Light): heal this much every RELIC_HALO_SECONDS. */
	public static double RELIC_HALO_HEAL = 1.0;
	public static int RELIC_HALO_SECONDS = 8;
	/** Dusk (Shadow): speed in the dark (light 7 or less). */
	public static double RELIC_DUSK_SPEED = 0.06;
	/** Vein (Blood): melee hits heal this share of the damage, at most RELIC_VEIN_MAX_HEAL. */
	public static double RELIC_VEIN_LIFESTEAL = 0.04;
	public static double RELIC_VEIN_MAX_HEAL = 2.0;

	// ---------------------------------------------------------------
	// Loadouts (5.38.0): general
	// ---------------------------------------------------------------

	/** Loadout presets: your own order of the Ability 1/2/3 keys and tap/sneak swaps, a few presets per aura (/aura loadout). */
	public static boolean LOADOUT_ENABLED = true;
	/** Presets per aura. */
	public static int LOADOUT_MAX = 3;
	/** No switching or editing for this long after a hit dealt to or taken from a living thing. */
	public static int LOADOUT_COMBAT_SECONDS = 10;
	/** Between two preset switches (editing the keys of the one you have on is not limited). */
	public static int LOADOUT_SWAP_COOLDOWN_SECONDS = 30;

	/** Combo trainer (5.37.0): the live readout over the dummy you hit (chains, reactions, casts, combo counter). */
	public static boolean TRAINING_READOUT_ENABLED = true;
	/** Combo steps (chains, reactions, cast variants) less than this many ticks apart keep the combo going. */
	public static int TRAINING_COMBO_GAP_TICKS = 60;
	/** ROTATION kiosk: points per chain, per reaction and per different cast (ability + tap/sneak/hold), on top of the damage. */
	public static int TRAINING_ROTATION_CHAIN_POINTS = 40;
	public static int TRAINING_ROTATION_REACTION_POINTS = 30;
	public static int TRAINING_ROTATION_VARIETY_POINTS = 25;
	/** Daily challenge cards in the Training Hall (/aura trainer): three per day, Aura per card and a bonus for all three. */
	public static boolean TRAINING_CARDS_ENABLED = true;
	public static int TRAINING_CARD_AURA = 15;
	public static int TRAINING_CARDS_BONUS = 25;
	public static int TRAINING_CARD_MASTERY_XP = 20;
	/** Chain and cast cards: that many times within this many seconds. */
	public static int TRAINING_CARD_WINDOW_SECONDS = 30;
	/** Damage cards: three tiers (MIN, MIN + STEP, MIN + 2 STEP), dealt within TRAINING_CARD_DAMAGE_SECONDS. */
	public static int TRAINING_CARD_DAMAGE_MIN = 100;
	public static int TRAINING_CARD_DAMAGE_STEP = 50;
	public static int TRAINING_CARD_DAMAGE_SECONDS = 15;

	// ---------------------------------------------------------------
	// Earth: aurapoints-earth.json
	// ---------------------------------------------------------------

	/** Whether /aura roll can give Earth (/aura setaura works either way). */
	public static boolean EARTH_ROLLABLE = true;

	/** Pillar Lift: a pillar under the one you aim at (or under you) that throws them up. */
	public static double EARTH_PILLAR_RANGE = 16.0;
	public static float EARTH_PILLAR_DAMAGE = 4.0f;
	public static double EARTH_PILLAR_LAUNCH = 1.15;
	public static double EARTH_PILLAR_SELF_LAUNCH = 1.15;
	public static int EARTH_PILLAR_COOLDOWN_TICKS = 10 * 20;
	/** Boulder Toss: torn out, held overhead, hurled. */
	public static float EARTH_BOULDER_DAMAGE = 8.0f;
	public static float EARTH_BOULDER_SPLASH_DAMAGE = 4.0f;
	public static double EARTH_BOULDER_SPLASH_RADIUS = 2.5;
	public static double EARTH_BOULDER_KNOCKBACK = 1.6;
	public static double EARTH_BOULDER_SPEED = 1.3;
	public static double EARTH_BOULDER_RANGE = 32.0;
	public static int EARTH_BOULDER_HOLD_TICKS = 60;
	public static int EARTH_BOULDER_COOLDOWN_TICKS = 12 * 20;
	/** Quake: a ripple of heaving ground rolling out from you. */
	public static double EARTH_QUAKE_RADIUS = 7.0;
	public static float EARTH_QUAKE_DAMAGE = 5.0f;
	public static double EARTH_QUAKE_LIFT = 0.5;
	public static int EARTH_QUAKE_SLOW_TICKS = 80;
	public static int EARTH_QUAKE_SLOW_AMPLIFIER = 1;
	public static int EARTH_QUAKE_COOLDOWN_TICKS = 16 * 20;
	/** Stone Skin: armor while standing on natural ground. */
	public static double EARTH_STONE_SKIN_ARMOR = 4.0;
	public static double EARTH_STONE_SKIN_TOUGHNESS = 2.0;
	/** Grounded: knockback resistance (0..1) and less fall damage (0..1). */
	public static double EARTH_GROUNDED_KNOCKBACK_RESISTANCE = 0.5;
	public static double EARTH_GROUNDED_FALL_REDUCTION = 0.3;
	/** The Ultimate, Tectonic Rift. */
	public static double EARTH_RIFT_LENGTH = 18.0;
	public static double EARTH_RIFT_WIDTH = 2.2;
	public static float EARTH_RIFT_DAMAGE = 10.0f;
	public static double EARTH_RIFT_LAUNCH = 1.2;

	// ---------------------------------------------------------------
	// Light: aurapoints-light.json
	// ---------------------------------------------------------------

	/** Whether /aura roll can give Light (/aura setaura works either way). */
	public static boolean LIGHT_ROLLABLE = true;

	/** Radiant Pulse: heals the players around you, burns the undead. */
	public static double LIGHT_PULSE_RADIUS = 8.0;
	public static float LIGHT_PULSE_HEAL = 4.0f;
	public static int LIGHT_PULSE_REGEN_TICKS = 80;
	public static float LIGHT_PULSE_UNDEAD_DAMAGE = 6.0f;
	public static int LIGHT_PULSE_COOLDOWN_TICKS = 18 * 20;
	/** Solar Flash: a cone that blinds and marks. ANGLE: the cone's full width in degrees. */
	public static double LIGHT_FLASH_RANGE = 10.0;
	public static double LIGHT_FLASH_ANGLE = 70.0;
	public static float LIGHT_FLASH_DAMAGE = 2.0f;
	public static int LIGHT_FLASH_BLIND_TICKS = 60;
	public static int LIGHT_FLASH_GLOW_TICKS = 120;
	public static int LIGHT_FLASH_COOLDOWN_TICKS = 14 * 20;
	/** Prism Beam: held; DAMAGE every HIT_TICKS to the first thing in it. */
	public static double LIGHT_BEAM_RANGE = 24.0;
	public static float LIGHT_BEAM_DAMAGE = 1.5f;
	public static int LIGHT_BEAM_HIT_TICKS = 4;
	public static int LIGHT_BEAM_MAX_TICKS = 80;
	public static int LIGHT_BEAM_COOLDOWN_TICKS = 12 * 20;
	/** The undead take this much more from the beam. */
	public static double LIGHT_UNDEAD_MULTIPLIER = 1.5;
	/** Halo: healing in the sunlight. */
	public static float LIGHT_HALO_HEAL = 1.0f;
	public static int LIGHT_HALO_HEAL_TICKS = 80;
	/** Luminous: night vision, and enemies around you light up now and then. */
	public static int LIGHT_LUMINOUS_PULSE_TICKS = 120;
	public static double LIGHT_LUMINOUS_RADIUS = 12.0;
	/** The Ultimate, Sunburst. */
	public static int LIGHT_SUN_TICKS = 120;
	public static double LIGHT_SUN_RANGE = 16.0;
	public static float LIGHT_SUN_LANCE_DAMAGE = 4.0f;
	public static int LIGHT_SUN_LANCE_TICKS = 10;
	public static float LIGHT_SUN_HEAL = 2.0f;
	public static float LIGHT_SUN_BURST_DAMAGE = 8.0f;
	public static double LIGHT_SUN_BURST_RADIUS = 8.0;

	// ---------------------------------------------------------------
	// Blood: aurapoints-blood.json
	// ---------------------------------------------------------------

	/** Whether /aura roll can give Blood (/aura setaura works either way). */
	public static boolean BLOOD_ROLLABLE = true;

	/** Bleeding (Hemorrhage, Blood Moon): DAMAGE every EVERY_TICKS, for TICKS. */
	public static float BLOOD_BLEED_DAMAGE = 1.0f;
	public static int BLOOD_BLEED_EVERY_TICKS = 20;
	public static int BLOOD_BLEED_TICKS = 120;
	/** Hemorrhage: the lunging cut. */
	public static float BLOOD_HEMO_DAMAGE = 4.0f;
	public static double BLOOD_HEMO_SPEED = 1.5;
	public static int BLOOD_HEMO_COOLDOWN_TICKS = 10 * 20;
	/** Blood Tether: DRAIN health every EVERY_TICKS, HEAL_FRACTION of it to you. */
	public static double BLOOD_TETHER_RANGE = 16.0;
	public static int BLOOD_TETHER_TICKS = 100;
	public static int BLOOD_TETHER_EVERY_TICKS = 10;
	public static float BLOOD_TETHER_DRAIN = 1.0f;
	public static double BLOOD_TETHER_HEAL_FRACTION = 1.0;
	public static int BLOOD_TETHER_COOLDOWN_TICKS = 18 * 20;
	/** Crimson Sacrifice: COST health for HITS melee hits at MULTIPLIER (within TICKS). */
	public static float BLOOD_SACRIFICE_COST = 8.0f;
	public static int BLOOD_SACRIFICE_HITS = 3;
	public static double BLOOD_SACRIFICE_MULTIPLIER = 2.0;
	public static int BLOOD_SACRIFICE_TICKS = 300;
	public static int BLOOD_SACRIFICE_COOLDOWN_TICKS = 25 * 20;
	/** Bloodlust: health back on every kill. */
	public static float BLOOD_LUST_HEAL = 4.0f;
	/** Thin Blood: below THRESHOLD of your health, Speed. */
	public static double BLOOD_THIN_THRESHOLD = 0.4;
	public static int BLOOD_THIN_SPEED_AMPLIFIER = 0;
	/** The Ultimate, Blood Moon: how long, how far its red sky reaches, the share of your hits you heal, the bleeding radius. */
	public static int BLOOD_MOON_TICKS = 200;
	public static double BLOOD_MOON_SKY_RANGE = 48.0;
	public static double BLOOD_MOON_LIFESTEAL = 0.5;
	public static double BLOOD_MOON_RADIUS = 12.0;
	/**
	 * The blood bar (0..MAX): every bleeding tick your bleeds deal fills it - PLAYER for a player, MONSTER for a monster,
	 * MOB for anything else (animals, villagers) - except while your own Blood Moon is up. Blood Moon needs MOON_COST and
	 * spends it; Crimson Sacrifice spends up to SACRIFICE_SPEND, and a full SACRIFICE_SPEND takes MAX_REDUCTION off its cost.
	 * Kept on logout, emptied on death.
	 */
	public static int BLOOD_BAR_MAX = 100;
	public static int BLOOD_BAR_MOON_COST = 100;
	public static int BLOOD_BAR_PLAYER = 4;
	public static int BLOOD_BAR_MONSTER = 2;
	public static int BLOOD_BAR_MOB = 1;
	public static int BLOOD_BAR_SACRIFICE_SPEND = 25;
	public static double BLOOD_SACRIFICE_MAX_REDUCTION = 0.75;

	// ---------------------------------------------------------------
	// Mage: aurapoints-mage.json (5.62.0). No cooldowns: every cast spends mana.
	// ---------------------------------------------------------------

	/** Whether /aura roll can land on Mage (on since 5.80.0). */
	public static boolean MAGE_ROLLABLE = true;
	/** The mana pool: BASE at mana level 1, PER_LEVEL more each level up to LEVEL_MAX. */
	public static int MAGE_MANA_BASE = 60;
	public static int MAGE_MANA_PER_LEVEL = 10;
	public static int MAGE_LEVEL_MAX = 20;
	/** Mana back per second (PER_LEVEL more each level), starting REGEN_DELAY_TICKS after the last spend. */
	public static double MAGE_REGEN_PER_SECOND = 3.0;
	public static double MAGE_REGEN_PER_LEVEL = 0.15;
	public static int MAGE_REGEN_DELAY_TICKS = 40;
	/** Mana XP for the next level: XP_BASE at level 1, times XP_GROWTH per level. */
	public static double MAGE_XP_BASE = 40.0;
	public static double MAGE_XP_GROWTH = 1.3;
	/** XP from a Mage cast hitting something, from killing with one, and per mana spent. */
	public static double MAGE_XP_PER_HIT = 1.0;
	public static double MAGE_XP_PER_KILL = 4.0;
	public static double MAGE_XP_PER_MANA = 0.05;
	/** Focus (sneak): regen times REGEN_FACTOR after only DELAY_TICKS since the last spend (not the full regen delay), and XP_PER_SECOND while the pool isn't full. */
	public static double MAGE_FOCUS_REGEN_FACTOR = 2.0;
	public static int MAGE_FOCUS_DELAY_TICKS = 20;
	public static double MAGE_FOCUS_XP_PER_SECOND = 0.5;
	/** The Apprentice Staff lights up around whoever holds it (0 = off, 14 = a torch). Also the cap for a player's own /stafflight level. */
	public static int MAGE_STAFF_LIGHT = 14;
	/** The shortest gap between two Mage casts (no cooldowns, but no double fire either). */
	public static int MAGE_CAST_DELAY_TICKS = 6;
	/** Arcane Bolt: tap = a quick locked-on shock. Held at least HOLD_TICKS = the charged bolt; mana DRAIN every tick it is held (from the first), up to MAX_HOLD_TICKS. */
	public static double MAGE_BOLT_COST = 8.0;
	public static float MAGE_BOLT_DAMAGE = 3.0f;
	public static double MAGE_BOLT_RANGE = 24.0;
	/** How far off the crosshair (degrees) the bolt still locks on. */
	public static double MAGE_BOLT_LOCK_DEGREES = 8.0;
	public static int MAGE_BOLT_HOLD_TICKS = 12;
	public static int MAGE_BOLT_MAX_HOLD_TICKS = 40;
	public static double MAGE_BOLT_DRAIN = 1.0;
	/** The charged bolt's damage: a lone target takes LONE_FACTOR of it; with others within CHAIN_RADIUS it jumps to up to CHAIN_TARGETS more and the damage is split evenly. */
	public static float MAGE_BOLT_CHARGED_DAMAGE = 7.0f;
	public static double MAGE_BOLT_LONE_FACTOR = 1.3;
	public static double MAGE_BOLT_CHAIN_RADIUS = 3.5;
	public static int MAGE_BOLT_CHAIN_TARGETS = 3;
	/**
	 * Arcane Ray (key 1, 5.63.0): tap = a beam from the sky onto what you aim at (DAMAGE). Hold at least HOLD_TICKS: a ritual circle
	 * marks the spot and grows (DRAIN mana per tick, up to MAX_HOLD_TICKS); release: a bigger beam hits everything inside it, damage
	 * and radius from the tap's up to CHARGED_DAMAGE / RADIUS_MAX.
	 */
	public static double MAGE_RAY_COST = 10.0;
	public static float MAGE_RAY_DAMAGE = 4.0f;
	public static double MAGE_RAY_RANGE = 32.0;
	public static int MAGE_RAY_HOLD_TICKS = 8;
	public static int MAGE_RAY_MAX_HOLD_TICKS = 50;
	public static double MAGE_RAY_DRAIN = 0.6;
	public static float MAGE_RAY_CHARGED_DAMAGE = 11.0f;
	public static double MAGE_RAY_RADIUS_MIN = 1.2;
	public static double MAGE_RAY_RADIUS_MAX = 3.0;
	/** Arcane Barrier: ABSORB hit points of shield on you for TICKS. */
	public static double MAGE_BARRIER_COST = 25.0;
	public static float MAGE_BARRIER_ABSORB = 6.0f;
	public static int MAGE_BARRIER_TICKS = 120;
	/** Arcane Orb: COST to start, DRAIN per tick while it grows (up to MAX_HOLD_TICKS), then fired: damage and blast radius grow from MIN to MAX. */
	public static double MAGE_ORB_COST = 8.0;
	public static double MAGE_ORB_DRAIN = 0.5;
	public static int MAGE_ORB_MAX_HOLD_TICKS = 60;
	public static float MAGE_ORB_MIN_DAMAGE = 3.0f;
	public static float MAGE_ORB_MAX_DAMAGE = 10.0f;
	public static double MAGE_ORB_MIN_RADIUS = 1.0;
	public static double MAGE_ORB_MAX_RADIUS = 3.0;
	public static double MAGE_ORB_SPEED = 1.1;
	public static double MAGE_ORB_RANGE = 40.0;
	/** Last Prism (Ultimate): COST to start, then six beams converge over CONVERGE_TICKS; drain per tick from DRAIN_START to DRAIN_FULL. */
	public static double MAGE_PRISM_COST = 20.0;
	public static double MAGE_PRISM_DRAIN_START = 0.25;
	public static double MAGE_PRISM_DRAIN_FULL = 0.9;
	public static int MAGE_PRISM_CONVERGE_TICKS = 67;
	public static int MAGE_PRISM_HIT_TICKS = 10;
	/** Damage per beam hit before convergence; the converged beam hits for FULL_FACTOR of it. */
	public static float MAGE_PRISM_DAMAGE = 1.8f;
	public static double MAGE_PRISM_FULL_FACTOR = 2.5;
	public static double MAGE_PRISM_RANGE = 32.0;
	/** Your aim turns this much slower while channeling (0.3 = 30% of normal). */
	public static double MAGE_PRISM_TURN_FACTOR = 0.3;
	public static int MAGE_PRISM_MAX_TICKS = 20 * 20;
	/** Mana wisps: a mob killed near a Mage drops one with CHANCE (bosses BOSS_COUNT); it gives MANA and XP, drifts to a Mage within PULL_RADIUS, lasts TICKS. */
	public static double MAGE_WISP_CHANCE = 0.4;
	public static int MAGE_WISP_BOSS_COUNT = 6;
	public static double MAGE_WISP_MANA = 8.0;
	public static double MAGE_WISP_XP = 1.0;
	public static double MAGE_WISP_PULL_RADIUS = 6.0;
	public static int MAGE_WISP_TICKS = 400;
	/** Only drop wisps when a Mage is this close to the kill. */
	public static double MAGE_WISP_DROP_RANGE = 32.0;

	// ---- Mage · Healer branch (5.72.0, ability/Healer): green-gold support kit, all mana ----
	/** Heals a Healer gives to themselves count this much; heals while combat-tagged by a player count PVP_HEAL_FACTOR (1 = same as PvE). */
	public static double MAGE_HEALER_SELF_HEAL_FACTOR = 0.5;
	public static double MAGE_HEALER_PVP_HEAL_FACTOR = 1.0;
	/** Every Healer spell that hurts does UNDEAD_FACTOR times as much to undead. Look this far down (degrees) to cast Mending Bolt / Bloom Orb on yourself. */
	public static double MAGE_HEALER_UNDEAD_FACTOR = 2.0;
	public static double MAGE_HEALER_SELF_PITCH = 70.0;
	/** Mana XP per point of health healed on someone else. */
	public static double MAGE_HEALER_XP_PER_HEAL = 0.3;
	/** Mending Bolt (staff right-click): tap heals an ally HEAL or hits an enemy DAMAGE; held (Arcane Bolt's hold/drain) = one big heal CHARGED_HEAL that splashes SPLASH_HEAL to allies within SPLASH_RADIUS. */
	public static double MAGE_HEALER_BOLT_COST = 8.0;
	public static float MAGE_HEALER_BOLT_HEAL = 4.0f;
	public static float MAGE_HEALER_BOLT_DAMAGE = 2.0f;
	public static float MAGE_HEALER_BOLT_CHARGED_HEAL = 10.0f;
	public static float MAGE_HEALER_BOLT_SPLASH_HEAL = 4.0f;
	public static double MAGE_HEALER_BOLT_SPLASH_RADIUS = 3.5;
	/** Purify (key 1): a pulse of RADIUS that cleanses friends (you too) and gives Regeneration (REGEN_AMPLIFIER) for REGEN_TICKS. Held: the ring grows to RADIUS_MAX over MAX_HOLD_TICKS (DRAIN mana a tick), the release adds Resistance I for RESIST_TICKS. */
	public static double MAGE_HEALER_PURIFY_COST = 12.0;
	public static double MAGE_HEALER_PURIFY_RADIUS = 5.0;
	public static double MAGE_HEALER_PURIFY_RADIUS_MAX = 9.0;
	public static int MAGE_HEALER_PURIFY_HOLD_TICKS = 8;
	public static int MAGE_HEALER_PURIFY_MAX_HOLD_TICKS = 40;
	public static double MAGE_HEALER_PURIFY_DRAIN = 0.6;
	public static int MAGE_HEALER_PURIFY_REGEN_TICKS = 60;
	public static int MAGE_HEALER_PURIFY_REGEN_AMPLIFIER = 0;
	public static int MAGE_HEALER_PURIFY_RESIST_TICKS = 60;
	/** Freed from Frozen / Stunned (Slowness I) or nulled (Weakness I): the short penalty after. Entangled: MASH_SHARE of the mash bar, or one green root cut. */
	public static int MAGE_HEALER_PURIFY_PENALTY_TICKS = 40;
	public static double MAGE_HEALER_PURIFY_MASH_SHARE = 0.4;
	/** Spirit Tether (key 2): links the friend you look at (RANGE) for TICKS; the link breaks past BREAK_RANGE. SHARE of the damage either takes moves to the other, MIRROR of every heal either gets heals the other, MANA_PER_HIT for you when they hit something, and once per link a friend below SAVE_HEALTH is pulled PULL toward you. */
	public static double MAGE_HEALER_TETHER_COST = 15.0;
	public static double MAGE_HEALER_TETHER_EXTRA_COST = 8.0;
	public static int MAGE_HEALER_TETHER_TICKS = 200;
	public static double MAGE_HEALER_TETHER_RANGE = 20.0;
	public static double MAGE_HEALER_TETHER_BREAK_RANGE = 16.0;
	public static double MAGE_HEALER_TETHER_SHARE = 0.5;
	/** The share when a player dealt the hit (Toast 2026-11-29: 30% in PvP, 50% from mobs). */
	public static double MAGE_HEALER_TETHER_PVP_SHARE = 0.3;
	public static double MAGE_HEALER_TETHER_MIRROR = 0.5;
	public static double MAGE_HEALER_TETHER_MANA_PER_HIT = 1.0;
	public static float MAGE_HEALER_TETHER_SAVE_HEALTH = 6.0f;
	public static double MAGE_HEALER_TETHER_PULL = 1.2;
	/** Held: sweep over more friends to link them too (EXTRA_COST each), up to MAX_LINKS; every link past the first takes MULTI_WEAKEN off SHARE and MIRROR (of every link), and there is no rescue pull. */
	public static int MAGE_HEALER_TETHER_MAX_LINKS = 3;
	public static double MAGE_HEALER_TETHER_MULTI_WEAKEN = 0.15;
	public static int MAGE_HEALER_TETHER_MAX_HOLD_TICKS = 60;
	public static double MAGE_HEALER_TETHER_DRAIN = 0.3;
	/** Bloom Orb (key 3): Arcane Orb's growth (MAGE_ORB_MAX_HOLD_TICKS, SPEED, RANGE) with COST and DRAIN; the burst heals friends MIN..MAX_HEAL in MIN..MAX_RADIUS and hits enemies MIN..MAX_DAMAGE. Full: SEEDS seeds that heal SEED_HEAL on the most hurt friends within SEED_RADIUS, SEED_DELAY_TICKS later. */
	public static double MAGE_HEALER_BLOOM_COST = 10.0;
	public static double MAGE_HEALER_BLOOM_DRAIN = 0.5;
	public static float MAGE_HEALER_BLOOM_MIN_HEAL = 3.0f;
	public static float MAGE_HEALER_BLOOM_MAX_HEAL = 10.0f;
	public static double MAGE_HEALER_BLOOM_MIN_RADIUS = 1.5;
	public static double MAGE_HEALER_BLOOM_MAX_RADIUS = 4.0;
	public static float MAGE_HEALER_BLOOM_MIN_DAMAGE = 1.0f;
	public static float MAGE_HEALER_BLOOM_MAX_DAMAGE = 4.0f;
	public static int MAGE_HEALER_BLOOM_SEEDS = 3;
	public static float MAGE_HEALER_BLOOM_SEED_HEAL = 3.0f;
	public static double MAGE_HEALER_BLOOM_SEED_RADIUS = 6.0;
	public static int MAGE_HEALER_BLOOM_SEED_DELAY_TICKS = 20;
	/** Sanctum (Ultimate, tap; COST mana and then the usual ULTIMATE_COOLDOWN_SECONDS): a dome of RADIUS for TICKS where you stand. Friends inside heal HEAL_PER_SECOND and take DAMAGE_REDUCTION less damage; enemy projectiles from outside fizzle; undead inside take UNDEAD_DAMAGE_PER_SECOND. */
	public static double MAGE_HEALER_SANCTUM_COST = 45.0;
	public static double MAGE_HEALER_SANCTUM_RADIUS = 8.0;
	public static int MAGE_HEALER_SANCTUM_TICKS = 160;
	public static float MAGE_HEALER_SANCTUM_HEAL_PER_SECOND = 2.0f;
	public static double MAGE_HEALER_SANCTUM_DAMAGE_REDUCTION = 0.3;
	public static float MAGE_HEALER_SANCTUM_UNDEAD_DAMAGE_PER_SECOND = 3.0f;
	/** Overflow (passive): healing past full health becomes absorption, up to MAX_ABSORB, fading after FADE_TICKS. */
	public static float MAGE_HEALER_OVERFLOW_MAX_ABSORB = 8.0f;
	public static int MAGE_HEALER_OVERFLOW_FADE_TICKS = 200;

	// ---- Mage · Chronomancer branch (5.78.0, ability/Chronomancer + ability/TimeScale): time control, all mana. Drafts (Toast 2026-12-08). ----
	/** Time scale = how fast a slowed thing still runs (1 = normal, 0 = stopped): movement, mob AI and projectiles. Players never go below PLAYER_MIN_SCALE (no full freeze on players). */
	public static double MAGE_CHRONO_PLAYER_MIN_SCALE = 0.2;
	/** A player slowed by time (Time Skip, Chrono Bolt, Tempo Field...) falls with this much gravity (0.5 = half); the jump is cut to match, so it reaches the same height in slow motion. 1 = off. */
	public static double MAGE_CHRONO_SLOWED_PLAYER_GRAVITY = 0.5;
	/** Dilation (passive): a Chrono Bolt or Stasis on a target that is already slowed gives back DILATION_REFUND of its mana. */
	public static double MAGE_CHRONO_DILATION_REFUND = 0.25;
	/** Chrono Bolt (staff right-click, Arcane Bolt's aim lock): DAMAGE and the target slowed to BOLT_SCALE for BOLT_SLOW_TICKS. Held (Arcane Bolt's hold/drain) = Stasis: STASIS_DAMAGE and the target stopped for STASIS_TICKS (players and bosses: STASIS_PLAYER_SCALE). */
	public static double MAGE_CHRONO_BOLT_COST = 8.0;
	public static float MAGE_CHRONO_BOLT_DAMAGE = 3.0f;
	public static double MAGE_CHRONO_BOLT_SCALE = 0.6;
	public static int MAGE_CHRONO_BOLT_SLOW_TICKS = 60;
	public static float MAGE_CHRONO_STASIS_DAMAGE = 4.0f;
	public static int MAGE_CHRONO_STASIS_TICKS = 40;
	public static double MAGE_CHRONO_STASIS_PLAYER_SCALE = 0.2;
	/** Time Skip (key 1): COST on press, DRAIN mana a tick while it runs. A tap runs TAP_TICKS; held past HOLD_TICKS it runs until you let go (MAX_TICKS at most). You run SPEED and swing ATTACK_SPEED faster; enemies and their projectiles within RADIUS run at MOB_SCALE (mobs) or PLAYER_SCALE (players). */
	public static double MAGE_CHRONO_SKIP_COST = 10.0;
	public static double MAGE_CHRONO_SKIP_DRAIN = 0.3;
	public static int MAGE_CHRONO_SKIP_TAP_TICKS = 30;
	public static int MAGE_CHRONO_SKIP_HOLD_TICKS = 8;
	public static int MAGE_CHRONO_SKIP_MAX_TICKS = 100;
	public static double MAGE_CHRONO_SKIP_RADIUS = 16.0;
	/** Mobs (bosses too) and their shots in a Time Skip crawl at MOB_SCALE; enemy players and their shots at PLAYER_SCALE (still never below PLAYER_MIN_SCALE). 5.82.1: mobs 0.15 -> 0.05, players unchanged; 5.82.2: mobs 0.10 (Toast 2026-12-10). */
	public static double MAGE_CHRONO_SKIP_MOB_SCALE = 0.10;
	public static double MAGE_CHRONO_SKIP_PLAYER_SCALE = 0.15;
	/** Confused (5.82.4, Toast 2026-12-10): mobs in a Time Skip (NEVER players) miss a melee hit with CONFUSE_MISS_CHANCE (0..1) and their shots fly CONFUSE_SPREAD_DEGREES off (half to full, any side). It wears off CONFUSE_TICKS after a mob leaves the radius or the skip ends. */
	public static double MAGE_CHRONO_SKIP_CONFUSE_MISS_CHANCE = 0.5;
	public static double MAGE_CHRONO_SKIP_CONFUSE_SPREAD_DEGREES = 12.0;
	public static int MAGE_CHRONO_SKIP_CONFUSE_TICKS = 10;
	public static double MAGE_CHRONO_SKIP_SPEED = 0.0;
	public static double MAGE_CHRONO_SKIP_ATTACK_SPEED = 0.0;
	/** The price of a Time Skip: other spells cost SPELL_COST_FACTOR times as much while it runs (weapon swings stay free), one weapon crit per CRIT_TICKS (a crit sooner lands as a normal hit), and after it you run at AFTER_SCALE for AFTER_TICKS (AFTER_FULL_TICKS after a hold that ran to MAX_TICKS). */
	public static double MAGE_CHRONO_SKIP_SPELL_COST_FACTOR = 2.0;
	public static int MAGE_CHRONO_SKIP_CRIT_TICKS = 60;
	public static double MAGE_CHRONO_SKIP_AFTER_SCALE = 0.6;
	public static int MAGE_CHRONO_SKIP_AFTER_TICKS = 60;
	public static int MAGE_CHRONO_SKIP_AFTER_FULL_TICKS = 100;
	/** Strain: Time Skip running fills it in FILL_TICKS, it empties over EMPTY_TICKS. From HURT_AT (0..1) on, a running Time Skip hurts DAMAGE_PER_SECOND, the first hit as soon as it gets there (it can kill: Toast 2026-12-08; 5.79.1: from 80% and 2 hearts a second, the old full-only 1 heart was too little). */
	public static int MAGE_CHRONO_STRAIN_FILL_TICKS = 200;
	public static int MAGE_CHRONO_STRAIN_EMPTY_TICKS = 800;
	public static float MAGE_CHRONO_STRAIN_HURT_AT = 0.8f;
	public static float MAGE_CHRONO_STRAIN_DAMAGE_PER_SECOND = 4.0f;
	/** Delay / Rewind (key 2). Tap (let go before HOLD_TICKS) = Delay: for WINDOW_TICKS every hit you take is held back and lands DELAY_TICKS later. Held = Rewind: REWIND_COST, then REWIND_DRAIN a tick while you walk back along your path REWIND_SPEED recorded ticks per tick, up to REWIND_TICKS of it; when it stops, your health goes back up toward what it was there, by at most REWIND_HEAL_MAX (never down). */
	public static int MAGE_CHRONO_DELAY_HOLD_TICKS = 6;
	public static double MAGE_CHRONO_DELAY_COST = 15.0;
	public static int MAGE_CHRONO_DELAY_WINDOW_TICKS = 40;
	public static int MAGE_CHRONO_DELAY_TICKS = 60;
	public static double MAGE_CHRONO_REWIND_COST = 12.0;
	public static double MAGE_CHRONO_REWIND_DRAIN = 0.4;
	public static int MAGE_CHRONO_REWIND_TICKS = 60;
	public static int MAGE_CHRONO_REWIND_SPEED = 2;
	public static float MAGE_CHRONO_REWIND_HEAL_MAX = 6.0f;
	/** Tempo Field (key 3). Tap (let go before HOLD_TICKS) = a slow-time bubble where you aim (BUBBLE_RANGE): RADIUS, TICKS, enemies and their projectiles inside run at BUBBLE_SCALE. Held = a Haste field at your feet on release: friends inside (you too) run HASTE_SPEED faster, their running cooldowns (not Ultimates) tick HASTE_COOLDOWN_FACTOR faster, Mages refill mana HASTE_MANA_FACTOR times as fast. */
	public static int MAGE_CHRONO_FIELD_HOLD_TICKS = 8;
	public static double MAGE_CHRONO_BUBBLE_COST = 16.0;
	public static double MAGE_CHRONO_BUBBLE_RANGE = 16.0;
	public static double MAGE_CHRONO_BUBBLE_RADIUS = 5.0;
	public static int MAGE_CHRONO_BUBBLE_TICKS = 120;
	public static double MAGE_CHRONO_BUBBLE_SCALE = 0.4;
	public static double MAGE_CHRONO_HASTE_COST = 20.0;
	public static double MAGE_CHRONO_HASTE_RADIUS = 6.0;
	public static int MAGE_CHRONO_HASTE_TICKS = 160;
	public static double MAGE_CHRONO_HASTE_SPEED = 0.2;
	public static double MAGE_CHRONO_HASTE_COOLDOWN_FACTOR = 0.3;
	public static double MAGE_CHRONO_HASTE_MANA_FACTOR = 1.3;
	/** Stopped Clock (Ultimate, tap; COST mana, then a WINDUP_TICKS windup (stunned/frozen in it = it fizzles), then ULTIMATE_COOLDOWN_SECONDS): enemies within RADIUS stop for TICKS. Hits on them are kept (up to STORE_CAP each) and land as one hit when time runs again. Bosses run at BOSS_SCALE, players at PLAYER_SCALE (nothing kept). */
	public static double MAGE_CHRONO_CLOCK_COST = 40.0;
	public static double MAGE_CHRONO_CLOCK_RADIUS = 12.0;
	public static int MAGE_CHRONO_CLOCK_TICKS = 80;
	public static int MAGE_CHRONO_CLOCK_WINDUP_TICKS = 24;
	public static float MAGE_CHRONO_CLOCK_STORE_CAP = 30.0f;
	public static double MAGE_CHRONO_CLOCK_BOSS_SCALE = 0.5;
	public static double MAGE_CHRONO_CLOCK_PLAYER_SCALE = 0.2;

	// ---- Mage · Warden branch (5.79.0, ability/Warden): the tank, a rune-chain whip instead of a staff, all mana. Drafts (Toast 2026-12-08). ----
	/** Taunts (whip, War Cry, Slateskin): a taunted mob goes for the Warden until it runs out (re-asserted every 5 ticks), as long as the Warden is within TAUNT_RANGE. */
	public static double MAGE_WARDEN_TAUNT_RANGE = 32.0;
	/** Rune Whip (staff right-click; the Arcane Bolt's hold/drain decides tap or hold). Tap = Shackle: a lash up to WHIP_RANGE, WHIP_DAMAGE; the target is chained for SHACKLE_TICKS and can't get further than SHACKLE_LEASH blocks from you (pulled back), mobs are taunted for WHIP_TAUNT_TICKS. Hold = Drag: DRAG_DAMAGE and the target is yanked to you (DRAG_STRENGTH scales the pull; bosses are never pulled, only taunted). */
	public static double MAGE_WARDEN_WHIP_COST = 6.0;
	public static double MAGE_WARDEN_WHIP_RANGE = 10.0;
	public static float MAGE_WARDEN_WHIP_DAMAGE = 2.0f;
	public static int MAGE_WARDEN_WHIP_TAUNT_TICKS = 80;
	public static int MAGE_WARDEN_SHACKLE_TICKS = 60;
	public static double MAGE_WARDEN_SHACKLE_LEASH = 8.0;
	public static float MAGE_WARDEN_DRAG_DAMAGE = 3.0f;
	public static double MAGE_WARDEN_DRAG_STRENGTH = 1.0;
	/** A Drag chain that hooked its target rolls it in for at most this long (the target is let go once it is at your feet). */
	public static int MAGE_WARDEN_REEL_MAX_TICKS = 100;
	/** War Cry (key 1). Tap (let go before HOLD_TICKS) = COST, mobs within RADIUS are taunted for TAUNT_TICKS. Held = the same roar, then DRAIN mana a tick while you keep roaring (MAX_TICKS at most): mobs stay taunted and friends within ALLY_RADIUS get Resistance (RESIST_LEVEL, 1 = Resistance I). */
	public static int MAGE_WARDEN_CRY_HOLD_TICKS = 8;
	public static double MAGE_WARDEN_CRY_COST = 10.0;
	public static double MAGE_WARDEN_CRY_RADIUS = 10.0;
	public static int MAGE_WARDEN_CRY_TAUNT_TICKS = 100;
	public static double MAGE_WARDEN_CRY_DRAIN = 0.25;
	public static int MAGE_WARDEN_CRY_MAX_TICKS = 80;
	public static double MAGE_WARDEN_CRY_ALLY_RADIUS = 8.0;
	public static int MAGE_WARDEN_CRY_RESIST_LEVEL = 1;
	/** Rune Wall (key 2, let go before HOLD_TICKS): WIDTH x HEIGHT rune plates facing your aim, up to WALL_RANGE away (at least 2), for WALL_TICKS. Projectiles die in it, enemies are put back on their side. */
	public static int MAGE_WARDEN_BARRIER_HOLD_TICKS = 6;
	public static double MAGE_WARDEN_WALL_COST = 14.0;
	public static double MAGE_WARDEN_WALL_RANGE = 6.0;
	public static int MAGE_WARDEN_WALL_WIDTH = 5;
	public static int MAGE_WARDEN_WALL_HEIGHT = 3;
	public static int MAGE_WARDEN_WALL_TICKS = 120;
	/** Slateskin (key 2 held): COST to start, then a drain that rises from DRAIN_START to DRAIN_END mana a tick over MAX_TICKS; ends at 0 mana, on release or after MAX_TICKS. No damage at all meanwhile (the void and /kill excepted), SLOW slower, no sprint (jumping works), no spells; mobs within TAUNT_RADIUS go for you. Then LOCKOUT_TICKS before the next one. */
	public static double MAGE_WARDEN_SLATE_COST = 8.0;
	public static double MAGE_WARDEN_SLATE_DRAIN_START = 0.2;
	public static double MAGE_WARDEN_SLATE_DRAIN_END = 0.6;
	public static int MAGE_WARDEN_SLATE_MAX_TICKS = 80;
	public static double MAGE_WARDEN_SLATE_SLOW = 0.7;
	public static double MAGE_WARDEN_SLATE_TAUNT_RADIUS = 10.0;
	public static int MAGE_WARDEN_SLATE_LOCKOUT_TICKS = 40;
	/** The crack burst when Slateskin ends: enemies within RADIUS take DAMAGE + SOAK_FACTOR x the damage it soaked (DAMAGE_MAX at most) and are pushed KNOCKBACK + KNOCKBACK_PER_SOAK per soaked point (KNOCKBACK_MAX at most). */
	public static double MAGE_WARDEN_BURST_RADIUS = 4.0;
	public static float MAGE_WARDEN_BURST_DAMAGE = 2.0f;
	public static double MAGE_WARDEN_BURST_SOAK_FACTOR = 0.25;
	public static float MAGE_WARDEN_BURST_DAMAGE_MAX = 8.0f;
	public static double MAGE_WARDEN_BURST_KNOCKBACK = 0.6;
	public static double MAGE_WARDEN_BURST_KNOCKBACK_PER_SOAK = 0.04;
	public static double MAGE_WARDEN_BURST_KNOCKBACK_MAX = 1.6;
	/** Rune Boulder (key 3, let go before HOLD_TICKS): COST, thrown at SPEED blocks a tick up to RANGE; a hit deals DAMAGE and staggers: STAGGER_TICKS of no attacks, no drawn bow, no held spell (mobs stop), then SLOW_SCALE speed for SLOW_TICKS. A hit player's view swims for DAZE_TICKS. */
	public static int MAGE_WARDEN_ORB_HOLD_TICKS = 8;
	public static double MAGE_WARDEN_BOULDER_COST = 10.0;
	public static double MAGE_WARDEN_BOULDER_SPEED = 1.4;
	public static double MAGE_WARDEN_BOULDER_RANGE = 24.0;
	public static float MAGE_WARDEN_BOULDER_DAMAGE = 3.0f;
	public static int MAGE_WARDEN_STAGGER_TICKS = 10;
	public static double MAGE_WARDEN_STAGGER_SLOW_SCALE = 0.7;
	public static int MAGE_WARDEN_STAGGER_SLOW_TICKS = 30;
	public static int MAGE_WARDEN_DAZE_TICKS = 60;
	/** Rune Slam (key 3 held, fires on release): COST, enemies within RADIUS take DAMAGE, are pushed KNOCKBACK and run at SCALE for SLOW_TICKS. */
	public static double MAGE_WARDEN_SLAM_COST = 16.0;
	public static double MAGE_WARDEN_SLAM_RADIUS = 5.0;
	public static float MAGE_WARDEN_SLAM_DAMAGE = 2.0f;
	public static double MAGE_WARDEN_SLAM_KNOCKBACK = 1.0;
	public static double MAGE_WARDEN_SLAM_SCALE = 0.6;
	public static int MAGE_WARDEN_SLAM_SLOW_TICKS = 60;
	/** Aegis (Ultimate, tap; COST mana and then ULTIMATE_COOLDOWN_SECONDS): for TICKS every hit on a friend within RADIUS comes to you instead, at SHARE of its size (it can kill you). What came over is stored; at the end a shockwave within RELEASE_RADIUS deals RELEASE_FACTOR of it (RELEASE_CAP at most). */
	public static double MAGE_WARDEN_AEGIS_COST = 40.0;
	public static double MAGE_WARDEN_AEGIS_RADIUS = 12.0;
	public static int MAGE_WARDEN_AEGIS_TICKS = 160;
	public static double MAGE_WARDEN_AEGIS_SHARE = 0.5;
	public static double MAGE_WARDEN_AEGIS_RELEASE_FACTOR = 0.5;
	public static float MAGE_WARDEN_AEGIS_RELEASE_CAP = 20.0f;
	public static double MAGE_WARDEN_AEGIS_RELEASE_RADIUS = 8.0;
	/** Stone Tithe (passive): damage you block (Slateskin, Aegis, shots stopped by your Rune Wall, which count as WALL_SHOT_VALUE each) gives MANA_PER_DAMAGE mana a point, CAP_PER_SECOND at most. */
	public static double MAGE_WARDEN_TITHE_MANA_PER_DAMAGE = 0.5;
	public static double MAGE_WARDEN_TITHE_CAP_PER_SECOND = 6.0;
	public static float MAGE_WARDEN_TITHE_WALL_SHOT_VALUE = 4.0f;

	// ---- Mage · Elementalist branch (5.82.0, ability/Elementalist): a floating tome rolls the elements' abilities. Drafts (Toast 2026-12-09). ----
	/** Tome Bolt (staff right-click, tap): roll a random element ability for ROLL_COST mana; every reroll in a row costs ROLL_STEP more, up to ROLL_MAX (it resets when you cast, keep or wait ROLL_RESET_TICKS). The roll never expires. */
	public static double MAGE_ELEM_ROLL_COST = 12.0;
	public static double MAGE_ELEM_ROLL_STEP = 6.0;
	public static double MAGE_ELEM_ROLL_MAX = 36.0;
	public static int MAGE_ELEM_ROLL_RESET_TICKS = 400;
	/** Casting the roll: Conjure (key 3) pays CONJURE_COST; a Tome Bolt held past MAGE_BOLT_HOLD_TICKS casts at full power for FULL_FACTOR times that (the charged cast where the ability has one, else FULL_DAMAGE_FACTOR more damage). The roll is used up. */
	public static double MAGE_ELEM_CONJURE_COST = 16.0;
	public static double MAGE_ELEM_FULL_FACTOR = 1.5;
	public static float MAGE_ELEM_FULL_DAMAGE_FACTOR = 1.5f;
	public static int MAGE_ELEM_FULL_TICKS = 120;
	/** Keep (key 2): bank the roll in one of KEEP_SLOTS slots for KEEP_COST; Page (key 1) swaps your roll with the next banked one for PAGE_COST. */
	public static double MAGE_ELEM_KEEP_COST = 6.0;
	public static double MAGE_ELEM_PAGE_COST = 4.0;
	public static int MAGE_ELEM_KEEP_SLOTS = 3;
	/** Wild Roll (Ultimate): WILD_CASTS tap-cast abilities rolled and cast WILD_GAP_TICKS apart for WILD_COST mana. */
	public static double MAGE_ELEM_WILD_COST = 40.0;
	public static int MAGE_ELEM_WILD_CASTS = 3;
	public static int MAGE_ELEM_WILD_GAP_TICKS = 16;
	/** Pity (passive): every weak roll adds PITY_STEP to the weight of each strong ability until one lands (weak = 1.0, strong = 1.0 + pity). */
	public static double MAGE_ELEM_PITY_STEP = 0.5;
	public static double MAGE_ELEM_PITY_MAX = 4.0;

	// ---- Mage · Summoner branch (5.84.0, ability/Summoner): an army of the dead. Drafts (Toast 2026-12-12). ----
	/** Caps: SMALL_MAX small and BIG_MAX big summoned minions, TOTAL_MAX with the raised ones. */
	public static int MAGE_SUMMON_SMALL_MAX = 3;
	public static int MAGE_SUMMON_BIG_MAX = 1;
	public static int MAGE_SUMMON_TOTAL_MAX = 8;
	/** Raise (key 3): tap = the selected small minion for SMALL_COST, hold past HOLD_TICKS (fires by itself at MAX_HOLD_TICKS) = the big Brute for BIG_COST. You need the price plus 1 mana (0 mana makes the army crumble). */
	public static double MAGE_SUMMON_SMALL_COST = 12.0;
	public static double MAGE_SUMMON_BIG_COST = 30.0;
	public static int MAGE_SUMMON_HOLD_TICKS = 12;
	public static int MAGE_SUMMON_MAX_HOLD_TICKS = 40;
	/** Upkeep: mana a second per summoned minion that is out (raised ones are free). It never stops regen (net: your regen minus this). At 0 mana every minion crumbles, raised ones too. */
	public static double MAGE_SUMMON_UPKEEP_SMALL = 0.5;
	public static double MAGE_SUMMON_UPKEEP_BIG = 1.0;
	/** Mana lost when a summoned minion dies (not when it crumbles). A player killing your Brute costs BIG_PVP_DEATH_COST more. */
	public static double MAGE_SUMMON_DEATH_COST_SMALL = 4.0;
	public static double MAGE_SUMMON_DEATH_COST_BIG = 10.0;
	public static double MAGE_SUMMON_BIG_PVP_DEATH_COST = 15.0;
	/** The minions: health, melee damage (the skeleton: its arrows' base damage), movement speed. */
	public static float MAGE_SUMMON_ZOMBIE_HEALTH = 30.0f;
	public static float MAGE_SUMMON_ZOMBIE_DAMAGE = 3.0f;
	public static double MAGE_SUMMON_ZOMBIE_SPEED = 0.28;
	public static float MAGE_SUMMON_SKELETON_HEALTH = 22.0f;
	public static double MAGE_SUMMON_SKELETON_ARROW_DAMAGE = 2.5;
	public static double MAGE_SUMMON_SKELETON_SPEED = 0.27;
	public static float MAGE_SUMMON_SPIDER_HEALTH = 24.0f;
	public static float MAGE_SUMMON_SPIDER_DAMAGE = 3.0f;
	public static double MAGE_SUMMON_SPIDER_SPEED = 0.36;
	public static float MAGE_SUMMON_BRUTE_HEALTH = 80.0f;
	public static float MAGE_SUMMON_BRUTE_DAMAGE = 6.0f;
	public static double MAGE_SUMMON_BRUTE_SPEED = 0.25;
	public static double MAGE_SUMMON_BRUTE_SCALE = 1.35;
	/** Damage minions deal to players (PvP). */
	public static double MAGE_SUMMON_PVP_FACTOR = 0.6;
	/** Behaviour: Defend keeps them within DEFEND_RANGE of you; Follow keeps them close and fights only mobs within FOLLOW_RANGE of you; a Pounce target is chased up to 1.5 x ATTACK_RANGE from you; farther than TELEPORT_RANGE they appear next to you. */
	public static double MAGE_SUMMON_DEFEND_RANGE = 8.0;
	public static double MAGE_SUMMON_FOLLOW_RANGE = 4.0;
	public static double MAGE_SUMMON_ATTACK_RANGE = 32.0;
	public static double MAGE_SUMMON_TELEPORT_RANGE = 24.0;
	/** Soul Bolt (staff right-click): like the Arcane Bolt (COST, DAMAGE; held: CHARGED_DAMAGE, chains). A mob it kills (#aurapoints:raisable) rises for you with its normal health, no upkeep, for RAISED_TICKS. */
	public static double MAGE_SUMMON_BOLT_COST = 8.0;
	public static float MAGE_SUMMON_BOLT_DAMAGE = 3.0f;
	public static float MAGE_SUMMON_BOLT_CHARGED_DAMAGE = 7.0f;
	public static int MAGE_SUMMON_RAISED_TICKS = 6000;
	/** Soul Bolt on one of your own minions heals it instead: HEAL_COST mana, HEAL_AMOUNT health. Repeats on the same minion within HEAL_RESET_TICKS heal less: STEP_2/3/4 of it, then HEAL_FLOOR. A minion at full health costs nothing. */
	public static double MAGE_SUMMON_HEAL_COST = 6.0;
	public static float MAGE_SUMMON_HEAL_AMOUNT = 8.0f;
	public static double MAGE_SUMMON_HEAL_STEP_2 = 0.7;
	public static double MAGE_SUMMON_HEAL_STEP_3 = 0.45;
	public static double MAGE_SUMMON_HEAL_STEP_4 = 0.25;
	public static double MAGE_SUMMON_HEAL_FLOOR = 0.1;
	public static int MAGE_SUMMON_HEAL_RESET_TICKS = 200;
	/** Pounce (key 1): POUNCE_COST, every minion within TELEPORT_RANGE leaps at what you look at (POUNCE_RANGE) and stays on it for POUNCE_FOCUS_TICKS. */
	public static double MAGE_SUMMON_POUNCE_COST = 8.0;
	public static double MAGE_SUMMON_POUNCE_RANGE = 32.0;
	public static int MAGE_SUMMON_POUNCE_FOCUS_TICKS = 200;
	/** Bone Ward (key 2): WARD_COST, your minions gather in a ring (WARD_RADIUS) around you for WARD_TICKS; WARD_SHARE of each hit you take goes to the nearest of them instead. */
	public static double MAGE_SUMMON_WARD_COST = 10.0;
	public static int MAGE_SUMMON_WARD_TICKS = 120;
	public static double MAGE_SUMMON_WARD_SHARE = 0.5;
	public static double MAGE_SUMMON_WARD_RADIUS = 2.5;
	/** Soul Harvest (passive): a kill by one of your minions gives HARVEST_MANA mana. */
	public static double MAGE_SUMMON_HARVEST_MANA = 3.0;
	/** Soul Ritual (Ultimate): RITUAL_COST mana, needs RITUAL_MIN_MINIONS minions; they all die over RITUAL_TICKS and their souls (1 per summoned, RITUAL_RAISED_SOUL per raised) raise a Giant for GIANT_TICKS + GIANT_SOUL_TICKS a soul, with GIANT_HEALTH/GIANT_DAMAGE + GIANT_SOUL_FACTOR a soul. Then the Ultimate cooldown. */
	public static double MAGE_SUMMON_RITUAL_COST = 40.0;
	public static int MAGE_SUMMON_RITUAL_MIN_MINIONS = 2;
	public static int MAGE_SUMMON_RITUAL_TICKS = 60;
	public static double MAGE_SUMMON_RITUAL_RAISED_SOUL = 0.5;
	public static float MAGE_SUMMON_GIANT_HEALTH = 200.0f;
	public static float MAGE_SUMMON_GIANT_DAMAGE = 10.0f;
	public static double MAGE_SUMMON_GIANT_SCALE = 2.2;
	public static int MAGE_SUMMON_GIANT_TICKS = 400;
	public static int MAGE_SUMMON_GIANT_SOUL_TICKS = 60;
	public static double MAGE_SUMMON_GIANT_SOUL_FACTOR = 0.1;

	// ---- Mage · Blood Mage branch (5.89.0, ability/BloodMage): health is the currency. Drafts (2026-12-20). ----
	/** Paying with health (Blood Lance, missing mana) never leaves you below MIN_HEALTH. A spell you lack the mana for takes HEALTH_PER_MANA for each one missing (0 = off). */
	public static double MAGE_BLOOD_MIN_HEALTH = 2.0;
	public static double MAGE_BLOOD_HEALTH_PER_MANA = 0.2;
	/** Last Drop (passive): spells hit up to BONUS harder the lower your health is (0.4 = +40% at the very end). */
	public static double MAGE_BLOOD_LAST_DROP_BONUS = 0.4;
	/** Blood Lance (staff right-click): LANCE_HEALTH health for DAMAGE; held past MAGE_BOLT_HOLD_TICKS another DRAIN_HEALTH a tick, up to CHARGED_DAMAGE at MAGE_BOLT_MAX_HOLD_TICKS. No mana. */
	public static double MAGE_BLOOD_LANCE_HEALTH = 1.0;
	public static double MAGE_BLOOD_LANCE_DRAIN_HEALTH = 0.1;
	public static double MAGE_BLOOD_LANCE_RANGE = 24.0;
	public static float MAGE_BLOOD_LANCE_DAMAGE = 4.0f;
	public static float MAGE_BLOOD_LANCE_CHARGED_DAMAGE = 11.0f;
	/**
	 * Blood Boil (key 1): COST, a target within RANGE boils for TICKS. Every block it moves after the first GRACE_TICKS
	 * counts (walking, jumping, falling, being pushed): past MOVE_BLOCKS (a mob: MOB_MOVE_BLOCKS, a zombie walks about 1.2
	 * blocks a second) it bursts at once, DAMAGE to it and SPLASH to enemies within RADIUS. If it holds still until the end there is no burst, only STILL_DAMAGE to the target.
	 */
	public static double MAGE_BLOOD_BOIL_COST = 14.0;
	public static double MAGE_BLOOD_BOIL_RANGE = 20.0;
	public static int MAGE_BLOOD_BOIL_TICKS = 50;
	public static int MAGE_BLOOD_BOIL_GRACE_TICKS = 10;
	public static double MAGE_BLOOD_BOIL_MOVE_BLOCKS = 4.0;
	public static double MAGE_BLOOD_BOIL_MOB_MOVE_BLOCKS = 1.5;
	public static float MAGE_BLOOD_BOIL_STILL_DAMAGE = 3.0f;
	public static float MAGE_BLOOD_BOIL_DAMAGE = 6.0f;
	public static float MAGE_BLOOD_BOIL_SPLASH = 4.0f;
	public static double MAGE_BLOOD_BOIL_RADIUS = 3.0;
	/** Blood Ward (key 2): COST, for TICKS an enemy's hit does nothing and heals you HEAL_SHARE of it (HIT_CAP health a hit, one heal every HEAL_GAP_TICKS); after MAX_HEAL in all it breaks. Again LOCKOUT_TICKS after its time is over. */
	public static double MAGE_BLOOD_WARD_COST = 20.0;
	public static int MAGE_BLOOD_WARD_TICKS = 60;
	public static double MAGE_BLOOD_WARD_HEAL_SHARE = 0.5;
	public static double MAGE_BLOOD_WARD_HIT_CAP = 6.0;
	public static double MAGE_BLOOD_WARD_MAX_HEAL = 10.0;
	/** Saturation points with every heal of the ward (never past your hunger bar, as in vanilla). */
	public static double MAGE_BLOOD_WARD_SATURATION = 2.0;
	public static int MAGE_BLOOD_WARD_HEAL_GAP_TICKS = 10;
	public static int MAGE_BLOOD_WARD_LOCKOUT_TICKS = 300;
	/** Blood Pact (key 3): COST, a friend or enemy within RANGE (breaks at 1.25 x RANGE), for TICKS. Twice a second up to FLOW health moves from whoever has the bigger share of their health to the other, until the CAP for that kind of target has moved. */
	public static double MAGE_BLOOD_PACT_COST = 18.0;
	public static double MAGE_BLOOD_PACT_RANGE = 12.0;
	public static int MAGE_BLOOD_PACT_TICKS = 100;
	public static double MAGE_BLOOD_PACT_FLOW = 2.0;
	public static double MAGE_BLOOD_PACT_PLAYER_CAP = 8.0;
	public static double MAGE_BLOOD_PACT_MOB_CAP = 10.0;
	public static double MAGE_BLOOD_PACT_BOSS_CAP = 6.0;
	public static double MAGE_BLOOD_PACT_ALLY_CAP = 12.0;
	/** Borrowed Time (Ultimate): COST mana; for TICKS damage is owed instead of taken, spell damage you deal pays off PAYBACK of itself, the rest is taken at the end (LETHAL: it can kill). Then ULTIMATE_COOLDOWN_SECONDS. */
	public static double MAGE_BLOOD_TIME_COST = 40.0;
	public static int MAGE_BLOOD_TIME_TICKS = 100;
	public static double MAGE_BLOOD_TIME_PAYBACK = 0.5;
	public static boolean MAGE_BLOOD_TIME_LETHAL = true;

	// ---- Mage · Black Mage branch (5.81.0, ability/BlackMage): forbidden magic, every spell breaks a rule and feeds Corruption. Drafts (Toast 2026-12-09). ----
	/** Hex Bolt (staff right-click, tap): COST, a dark bolt up to RANGE, DAMAGE; the target can't heal for HEX_PLAYER_TICKS (players) or HEX_MOB_TICKS (mobs). */
	public static double MAGE_BLACK_HEX_COST = 8.0;
	public static double MAGE_BLACK_HEX_RANGE = 24.0;
	public static float MAGE_BLACK_HEX_DAMAGE = 3.0f;
	public static int MAGE_BLACK_HEX_PLAYER_TICKS = 80;
	public static int MAGE_BLACK_HEX_MOB_TICKS = 120;
	/** Drain Life (staff right-click held past MAGE_BOLT_HOLD_TICKS): a beam to a target within RANGE; every PULSE_TICKS it takes DAMAGE and heals you HEAL_FACTOR of it. DRAIN mana a tick, MAX_TICKS at most; it breaks when the target leaves RANGE or sight. */
	public static double MAGE_BLACK_DRAIN_RANGE = 12.0;
	public static int MAGE_BLACK_DRAIN_PULSE_TICKS = 10;
	public static float MAGE_BLACK_DRAIN_DAMAGE = 1.0f;
	public static double MAGE_BLACK_DRAIN_HEAL_FACTOR = 1.0;
	public static double MAGE_BLACK_DRAIN_MANA = 0.4;
	public static int MAGE_BLACK_DRAIN_MAX_TICKS = 80;
	/** No-clip (key 1). Tap (let go before HOLD_TICKS) = Phase: PHASE_COST, you pass through up to PHASE_DEPTH blocks of wall in front of you to the first free spot, PHASE_RANGE at most. Unbreakable blocks (bedrock, barrier) stop it. */
	public static int MAGE_BLACK_NOCLIP_HOLD_TICKS = 6;
	public static double MAGE_BLACK_PHASE_COST = 12.0;
	public static int MAGE_BLACK_PHASE_DEPTH = 4;
	public static double MAGE_BLACK_PHASE_RANGE = 6.0;
	/** No-clip held = Ghost: GHOST_COST, then a drain rising from DRAIN_START to DRAIN_END a tick over MAX_TICKS. No collision, slow flight (FLY_SPEED; vanilla flying is 0.05), no attacks or spells. Ends on release, at 0 mana or after MAX_TICKS; inside blocks you are pushed to the nearest free spot (or back where the Ghost began). LOCKOUT_TICKS before the next. */
	public static double MAGE_BLACK_GHOST_COST = 10.0;
	public static double MAGE_BLACK_GHOST_DRAIN_START = 0.25;
	public static double MAGE_BLACK_GHOST_DRAIN_END = 0.6;
	public static int MAGE_BLACK_GHOST_MAX_TICKS = 80;
	public static float MAGE_BLACK_GHOST_FLY_SPEED = 0.03f;
	public static int MAGE_BLACK_GHOST_LOCKOUT_TICKS = 20;
	/** Cheat Death (key 2, tap): COST (paid whether it triggers or not) arms a WINDOW_TICKS window. A killing blow inside it is cancelled: a corpse stays where you fell for CORPSE_TICKS, you reappear behind the attacker with HEALTH health. Then you can't arm it again for REARM_TICKS. The void and /kill still kill. */
	public static int MAGE_BLACK_BARRIER_HOLD_TICKS = 6;
	public static double MAGE_BLACK_CHEAT_COST = 25.0;
	public static int MAGE_BLACK_CHEAT_WINDOW_TICKS = 30;
	public static float MAGE_BLACK_CHEAT_HEALTH = 2.0f;
	public static int MAGE_BLACK_CHEAT_CORPSE_TICKS = 100;
	public static int MAGE_BLACK_CHEAT_REARM_TICKS = 600;
	/** Swap (key 2 held, fires on release): COST, you trade places with the target you aim at within RANGE. Bosses can't be swapped. */
	public static double MAGE_BLACK_SWAP_COST = 14.0;
	public static double MAGE_BLACK_SWAP_RANGE = 20.0;
	/** Theft (key 3). Empty: STEAL_COST, mark the aimed target (within RANGE) for MARK_TICKS: the next ability it uses (a mob: its next shot or hit) is stolen and kept for KEEP_TICKS. Full: the stolen ability is cast once, as its owner would (no cooldown for you). A held or multi-press ability keeps the key for BORROW_TICKS at most. */
	public static double MAGE_BLACK_STEAL_COST = 10.0;
	public static double MAGE_BLACK_STEAL_RANGE = 16.0;
	public static int MAGE_BLACK_STEAL_MARK_TICKS = 300;
	/** Theft: the Mastery level of the thief's Mage aura from which the spells of the Mage's branches (Healer, Chronomancer, Warden) can be stolen too (5 = Mastery V; 6 = never). Ultimates never. */
	public static int MAGE_BLACK_STEAL_MAGE_MASTERY = 5;
	public static int MAGE_BLACK_STEAL_KEEP_TICKS = 1200;
	public static int MAGE_BLACK_BORROW_TICKS = 200;
	/** Stolen mob attacks: an arrow (ARROW_DAMAGE), a blaze fireball, a ghast fireball (blast within FIREBALL_BLAST), a creeper blast (CREEPER_DAMAGE within CREEPER_RADIUS, no blocks broken), a wind charge, harming splash (SPLASH_DAMAGE within SPLASH_RADIUS), evoker fangs (FANGS in a line), a shulker bullet, or a brute strike (the mob's own attack damage x BRUTE_FACTOR, BRUTE_MAX at most). */
	public static float MAGE_BLACK_MOB_ARROW_DAMAGE = 6.0f;
	public static double MAGE_BLACK_MOB_FIREBALL_BLAST = 2.5;
	public static float MAGE_BLACK_MOB_CREEPER_DAMAGE = 10.0f;
	public static double MAGE_BLACK_MOB_CREEPER_RADIUS = 4.0;
	public static float MAGE_BLACK_MOB_SPLASH_DAMAGE = 6.0f;
	public static double MAGE_BLACK_MOB_SPLASH_RADIUS = 3.0;
	public static int MAGE_BLACK_MOB_FANGS = 8;
	public static double MAGE_BLACK_MOB_BRUTE_FACTOR = 1.5;
	public static float MAGE_BLACK_MOB_BRUTE_MAX = 10.0f;
	/** Forbidden Rite (Ultimate, tap; then ULTIMATE_COOLDOWN_SECONDS): pay HEALTH_SHARE of your health (never below 1), then for TICKS your spells cost no mana but Corruption fills CORRUPTION_FACTOR times as fast. */
	public static double MAGE_BLACK_RITE_HEALTH_SHARE = 0.5;
	public static int MAGE_BLACK_RITE_TICKS = 120;
	public static double MAGE_BLACK_RITE_CORRUPTION_FACTOR = 2.0;
	/** Corruption (passive): every forbidden spell adds to a meter up to MAX; it drains DECAY_PER_SECOND once DECAY_DELAY_TICKS pass without one. When full a random curse strikes (weights below, 0 = never) and the meter empties. Nothing builds with cooldowns off. */
	public static double MAGE_BLACK_CORRUPTION_MAX = 100.0;
	public static int MAGE_BLACK_CORRUPTION_DECAY_DELAY_TICKS = 80;
	public static double MAGE_BLACK_CORRUPTION_DECAY_PER_SECOND = 5.0;
	public static double MAGE_BLACK_CORRUPTION_HEX = 4.0;
	public static double MAGE_BLACK_CORRUPTION_DRAIN_PER_SECOND = 2.0;
	public static double MAGE_BLACK_CORRUPTION_PHASE = 10.0;
	public static double MAGE_BLACK_CORRUPTION_GHOST_PER_SECOND = 6.0;
	public static double MAGE_BLACK_CORRUPTION_CHEAT_ARMED = 10.0;
	public static double MAGE_BLACK_CORRUPTION_CHEAT_TRIGGERED = 25.0;
	public static double MAGE_BLACK_CORRUPTION_SWAP = 12.0;
	public static double MAGE_BLACK_CORRUPTION_STEAL = 10.0;
	public static double MAGE_BLACK_CORRUPTION_STOLEN_CAST = 15.0;
	/** The curses. Recoil: your next damaging spell within RECOIL_TICKS hits you instead. Mana Void: your mana drops to 0. Blood Price: BLOOD_PRICE_DAMAGE (it can kill only if BLOOD_PRICE_LETHAL). Blackout: Darkness and no spells for BLACKOUT_TICKS. */
	public static int MAGE_BLACK_CURSE_RECOIL_WEIGHT = 1;
	public static int MAGE_BLACK_CURSE_MANA_VOID_WEIGHT = 1;
	public static int MAGE_BLACK_CURSE_BLOOD_PRICE_WEIGHT = 1;
	public static int MAGE_BLACK_CURSE_BLACKOUT_WEIGHT = 1;
	public static int MAGE_BLACK_CURSE_RECOIL_TICKS = 200;
	public static float MAGE_BLACK_CURSE_BLOOD_PRICE_DAMAGE = 6.0f;
	public static boolean MAGE_BLACK_CURSE_BLOOD_PRICE_LETHAL = false;
	public static int MAGE_BLACK_CURSE_BLACKOUT_TICKS = 60;

	// ---------------------------------------------------------------
	// Void: aurapoints-void.json
	// ---------------------------------------------------------------

	/** Void Pull: a cone (ANGLE: full width in degrees) that drags enemies to you. */
	public static double VOID_PULL_RANGE = 12.0;
	public static double VOID_PULL_ANGLE = 60.0;
	public static double VOID_PULL_STRENGTH = 1.0;
	public static float VOID_PULL_DAMAGE = 3.0f;
	public static int VOID_PULL_COOLDOWN_TICKS = 12 * 20;
	/** Rift Step: the teleport and the rift it leaves (DAMAGE every HIT_TICKS to anyone touching it). */
	public static double VOID_RIFT_RANGE = 10.0;
	public static int VOID_RIFT_TICKS = 100;
	public static float VOID_RIFT_DAMAGE = 3.0f;
	public static int VOID_RIFT_HIT_TICKS = 10;
	public static int VOID_RIFT_COOLDOWN_TICKS = 9 * 20;
	/** Rift Anchor (sneak + Rift Step): how long an anchor waits, how far away it still pulls you back, and the return's cooldown (x Rift Step's). */
	public static int VOID_ANCHOR_TICKS = 20 * 120;
	public static double VOID_ANCHOR_RANGE = 96.0;
	public static double VOID_ANCHOR_COOLDOWN_FACTOR = 2.0;
	/** Null Orb: SPEED in blocks per tick; NULL_TICKS: how long a player hit can't use abilities. */
	public static double VOID_ORB_SPEED = 0.45;
	public static double VOID_ORB_RANGE = 22.0;
	public static float VOID_ORB_DAMAGE = 6.0f;
	public static int VOID_ORB_NULL_TICKS = 60;
	/** A player hit by the Null Orb deals this share of their ability damage for VOID_ORB_NULL_TICKS (5.72.0: they used to be silenced). */
	public static double VOID_ORB_WEAKEN_FACTOR = 0.6;
	public static int VOID_ORB_COOLDOWN_TICKS = 15 * 20;
	/** Event Horizon: projectiles within RADIUS keep SLOW of their speed each tick. */
	public static double VOID_HORIZON_RADIUS = 4.0;
	public static double VOID_HORIZON_SLOW = 0.7;
	/** Entropy: armor taken off what you hit, for TICKS. */
	public static double VOID_ENTROPY_ARMOR = 4.0;
	public static int VOID_ENTROPY_TICKS = 80;
	/** The Ultimate, Singularity. */
	public static double VOID_HOLE_RANGE = 16.0;
	public static int VOID_HOLE_TICKS = 80;
	public static double VOID_HOLE_RADIUS = 12.0;
	public static double VOID_HOLE_PULL = 0.35;
	public static float VOID_HOLE_GRIND_DAMAGE = 1.0f;
	public static float VOID_HOLE_BLAST_DAMAGE = 12.0f;
	public static double VOID_HOLE_BLAST_RADIUS = 5.0;

	// ---------------------------------------------------------------
	// Elemental reactions: aurapoints-reactions.json
	// ---------------------------------------------------------------

	/** ENABLED: the whole system. MARK_TICKS: how long a hit's element stays on the target. COOLDOWN_TICKS: per target, between two reactions. */
	public static boolean REACTION_ENABLED = true;
	public static int REACTION_MARK_TICKS = 100;
	public static int REACTION_COOLDOWN_TICKS = 40;
	/** Water/rain, being on fire, Poison and powder-snow cold count as marks too (never used up). */
	public static boolean REACTION_ENVIRONMENT_MARKS = true;
	/** Freeze (Wet + Frost): the Ice Spike freeze for TICKS, plus DAMAGE on the hit. */
	public static boolean REACTION_FREEZE_ENABLED = true;
	public static int REACTION_FREEZE_TICKS = 40;
	public static float REACTION_FREEZE_DAMAGE = 2.0f;
	/** Conduct (Wet + Thunder): DAMAGE on the hit, then it jumps to up to CHAIN_MAX wet enemies within CHAIN_RADIUS. */
	public static boolean REACTION_CONDUCT_ENABLED = true;
	public static float REACTION_CONDUCT_DAMAGE = 3.0f;
	public static double REACTION_CONDUCT_CHAIN_RADIUS = 6.0;
	public static int REACTION_CONDUCT_CHAIN_MAX = 4;
	public static float REACTION_CONDUCT_CHAIN_DAMAGE = 3.0f;
	/** Firestorm (Burning + Wind): enemies within RADIUS burn for FIRE_SECONDS and take DAMAGE. */
	public static boolean REACTION_FIRESTORM_ENABLED = true;
	public static double REACTION_FIRESTORM_RADIUS = 4.0;
	public static float REACTION_FIRESTORM_DAMAGE = 3.0f;
	public static int REACTION_FIRESTORM_FIRE_SECONDS = 4;
	/** Toxic cloud (Poisoned + Fire): DAMAGE on the hit, then a cloud of RADIUS for TICKS that poisons enemies inside. */
	public static boolean REACTION_TOXIC_ENABLED = true;
	public static float REACTION_TOXIC_DAMAGE = 2.0f;
	public static double REACTION_TOXIC_RADIUS = 3.0;
	public static int REACTION_TOXIC_TICKS = 100;
	public static int REACTION_TOXIC_POISON_AMPLIFIER = 1;
	public static int REACTION_TOXIC_POISON_TICKS = 40;
	/** Steam (Burning + Water): puts the fire out for DAMAGE, enemies within RADIUS are blinded for BLIND_TICKS. */
	public static boolean REACTION_STEAM_ENABLED = true;
	public static float REACTION_STEAM_DAMAGE = 4.0f;
	public static double REACTION_STEAM_RADIUS = 3.0;
	public static int REACTION_STEAM_BLIND_TICKS = 40;
	/** Melt (Chilled + Fire): the hit deals MULTIPLIER times its damage. */
	public static boolean REACTION_MELT_ENABLED = true;
	public static double REACTION_MELT_MULTIPLIER = 1.75;
	/** Overgrowth (Wet + Verdant): rooted in place (no walking or jumping) for ROOT_TICKS, plus DAMAGE. */
	public static boolean REACTION_OVERGROWTH_ENABLED = true;
	public static int REACTION_OVERGROWTH_ROOT_TICKS = 30;
	public static float REACTION_OVERGROWTH_DAMAGE = 2.0f;
	/** Storm (Charged + Wind): enemies within RADIUS take DAMAGE and are thrown up by LIFT. */
	public static boolean REACTION_STORM_ENABLED = true;
	public static double REACTION_STORM_RADIUS = 5.0;
	public static float REACTION_STORM_DAMAGE = 4.0f;
	public static double REACTION_STORM_LIFT = 0.8;

	// ---------------------------------------------------------------
	// Team combos: aurapoints-combos.json
	// ---------------------------------------------------------------

	/** ENABLED: the whole system. Allies = same FTB Teams party, or the same side of an arena match. */
	public static boolean COMBO_ENABLED = true;
	/** Abilities (and combos) never hurt players in your FTB Teams party. */
	public static boolean COMBO_PARTY_PROTECTION = false;
	/** Paid to both players when a combo reaches its first enemy (not in the arena), at most once per REWARD_COOLDOWN_TICKS each. */
	public static int COMBO_AURA_REWARD = 5;
	public static int COMBO_MASTERY_XP = 15;
	public static int COMBO_REWARD_COOLDOWN_TICKS = 600;
	/** Fire zones: Heat Wave leaves embers (its radius) and a Fireball's fire (FIRE_ZONE_RADIUS) for FIRE_ZONE_TICKS. */
	public static int COMBO_FIRE_ZONE_TICKS = 80;
	public static double COMBO_FIRE_ZONE_RADIUS = 3.0;
	/** Fire Tornado (Fire zone + Wind burst): drifts with the wind at SPEED, pulls in within RADIUS, burns for DAMAGE every HIT_TICKS, then flings everyone out. */
	public static boolean COMBO_TORNADO_ENABLED = true;
	public static int COMBO_TORNADO_TICKS = 100;
	public static double COMBO_TORNADO_RADIUS = 6.0;
	public static double COMBO_TORNADO_SPEED = 0.08;
	public static double COMBO_TORNADO_PULL = 0.12;
	public static float COMBO_TORNADO_DAMAGE = 2.0f;
	public static int COMBO_TORNADO_HIT_TICKS = 10;
	public static int COMBO_TORNADO_FIRE_SECONDS = 4;
	public static double COMBO_TORNADO_FLING = 1.4;
	public static float COMBO_TORNADO_FLING_DAMAGE = 4.0f;
	/** Electrified Bubble (Abyssal Bubble + Thunder): for TICKS, every HIT_TICKS everyone inside takes DAMAGE and is paralyzed PARALYZE_TICKS. */
	public static boolean COMBO_SHOCK_ENABLED = true;
	public static int COMBO_SHOCK_TICKS = 60;
	public static float COMBO_SHOCK_DAMAGE = 2.5f;
	public static int COMBO_SHOCK_HIT_TICKS = 10;
	public static int COMBO_SHOCK_PARALYZE_TICKS = 12;
	/** Toxic Gale (poison cloud + Wind burst): a wall RADIUS wide rolls on at SPEED for TICKS; each enemy once: DAMAGE + Poison. */
	public static boolean COMBO_GALE_ENABLED = true;
	public static int COMBO_GALE_TICKS = 50;
	public static double COMBO_GALE_SPEED = 0.45;
	public static double COMBO_GALE_RADIUS = 3.0;
	public static double COMBO_GALE_PUSH = 0.4;
	public static float COMBO_GALE_DAMAGE = 3.0f;
	public static int COMBO_GALE_POISON_AMPLIFIER = 1;
	public static int COMBO_GALE_POISON_TICKS = 100;
	/** Glacier (Abyssal Bubble + Ice Spike): everyone inside frozen FREEZE_TICKS, then SHATTER_DAMAGE (half to those nearby). */
	public static boolean COMBO_GLACIER_ENABLED = true;
	public static int COMBO_GLACIER_FREEZE_TICKS = 60;
	public static float COMBO_GLACIER_SHATTER_DAMAGE = 7.0f;
	/** Magma Field (Fire zone + Earth Quake): for TICKS, enemies on it get Slowness (SLOW_AMPLIFIER) and DAMAGE + fire every HIT_TICKS. */
	public static boolean COMBO_MAGMA_ENABLED = true;
	public static int COMBO_MAGMA_TICKS = 100;
	public static float COMBO_MAGMA_DAMAGE = 1.5f;
	public static int COMBO_MAGMA_HIT_TICKS = 10;
	public static int COMBO_MAGMA_SLOW_AMPLIFIER = 2;
	public static int COMBO_MAGMA_FIRE_SECONDS = 3;
	/** Boiling Bubble (Abyssal Bubble + Fire): for TICKS, every HIT_TICKS everyone inside takes DAMAGE and is blinded BLIND_TICKS. */
	public static boolean COMBO_BOIL_ENABLED = true;
	public static int COMBO_BOIL_TICKS = 60;
	public static float COMBO_BOIL_DAMAGE = 2.0f;
	public static int COMBO_BOIL_HIT_TICKS = 10;
	public static int COMBO_BOIL_BLIND_TICKS = 40;
	/** Prism Burst (Abyssal Bubble + Prism Beam): RAYS rays at the nearest enemies within the bubble + REACH, DAMAGE each, Glowing GLOW_TICKS. */
	public static boolean COMBO_PRISM_ENABLED = true;
	public static int COMBO_PRISM_RAYS = 6;
	public static double COMBO_PRISM_REACH = 8.0;
	public static float COMBO_PRISM_DAMAGE = 6.0f;
	public static int COMBO_PRISM_GLOW_TICKS = 100;

	// ---------------------------------------------------------------
	// Aura-touched mobs: aurapoints-touched.json
	// ---------------------------------------------------------------

	/** CHANCE: share of natural hostile spawns that get a random aura (0.02 = 2%). */
	public static boolean TOUCHED_ENABLED = true;
	public static double TOUCHED_CHANCE = 0.02;
	/** Max health times this (2.0 = double). */
	public static double TOUCHED_HEALTH_MULTIPLIER = 2.0;
	/** The colored outline everyone sees through walls (false = only the halo and the name). */
	public static boolean TOUCHED_OUTLINE = true;
	/** Their one ability: used on their target within RANGE, every COOLDOWN_TICKS. */
	public static boolean TOUCHED_ABILITIES = true;
	public static int TOUCHED_ABILITY_COOLDOWN_TICKS = 160;
	public static double TOUCHED_ABILITY_RANGE = 10.0;
	public static float TOUCHED_ABILITY_DAMAGE = 4.0f;
	/** What the killer gets. */
	public static int TOUCHED_KILL_POINTS = 5;
	public static int TOUCHED_KILL_MASTERY_XP = 25;

	// ---------------------------------------------------------------
	// Weekly challenges and cosmetics: aurapoints-weekly.json
	// ---------------------------------------------------------------

	/** SEED: change it to draw a different set of challenges this week (everyone's progress for the week starts over). */
	public static boolean WEEKLY_ENABLED = true;
	public static int WEEKLY_SEED = 0;
	/** Aura for a finished challenge: BASE, plus PER_TIER for each harder tier (0, 1, 2); ALL_BONUS for all three. */
	public static int WEEKLY_REWARD_BASE = 40;
	public static int WEEKLY_REWARD_PER_TIER = 20;
	public static int WEEKLY_ALL_BONUS = 100;
	/** Cosmetics (/aura cosmetics): PRICE_MULTIPLIER scales every price (earned ones stay free). */
	public static boolean COSMETICS_ENABLED = true;
	public static double COSMETIC_PRICE_MULTIPLIER = 1.0;

	// ---------------------------------------------------------------
	// Sand: aurapoints-sand.json (ability/Sand).
	// ---------------------------------------------------------------

	/** Whether /aura roll can land on Sand. Off: nothing random shows it either (AuraType.open), only an owner gives it (/aura setaura). */
	public static boolean SAND_ROLLABLE = true;
	/** Sand Slip: how long you are nothing but sand (no damage meanwhile), and blocks a tick. */
	public static int SAND_SLIP_TICKS = 9;
	public static double SAND_SLIP_SPEED = 1.0;
	public static int SAND_SLIP_COOLDOWN_TICKS = 9 * 20;
	/** Burrow (sneak): longest time under the ground, how much faster you are there, and what coming up does. */
	public static int SAND_BURROW_TICKS = 60;
	public static double SAND_BURROW_SPEED = 0.8;
	public static double SAND_BURROW_RADIUS = 2.5;
	public static float SAND_BURROW_DAMAGE = 4.0f;
	public static double SAND_BURROW_LIFT = 0.6;
	public static double SAND_BURROW_COOLDOWN_FACTOR = 1.5;
	/** Dust Devil (hold): how long it carries you, blocks a tick upwards and the way you look, and what it does to whoever stands at its foot. */
	public static int SAND_DEVIL_TICKS = 20;
	public static double SAND_DEVIL_RISE = 0.55;
	public static double SAND_DEVIL_DRIFT = 0.35;
	public static double SAND_DEVIL_RADIUS = 2.5;
	public static float SAND_DEVIL_DAMAGE = 3.0f;
	public static double SAND_DEVIL_LIFT = 0.75;
	/** Sand Blast: a cone this long and wide (degrees to each side), blind for this long. */
	public static double SAND_BLAST_RANGE = 7.0;
	public static double SAND_BLAST_ANGLE = 38.0;
	public static float SAND_BLAST_DAMAGE = 4.0f;
	public static double SAND_BLAST_KNOCKBACK = 0.6;
	public static int SAND_BLAST_BLIND_TICKS = 50;
	public static int SAND_BLAST_COOLDOWN_TICKS = 10 * 20;
	/** Quicksand (sneak): how far away, how wide, how long. */
	public static double SAND_QUICK_RANGE = 14.0;
	public static double SAND_QUICK_RADIUS = 3.0;
	public static int SAND_QUICK_TICKS = 8 * 20;
	/** How far they sink, 0 = on top, 1 = up to the neck: by itself each tick, for every key they press in panic, for every jump; and how much they come up each tick while they walk calmly. */
	public static double SAND_QUICK_SINK = 0.006;
	public static double SAND_QUICK_STRUGGLE = 0.07;
	public static double SAND_QUICK_JUMP = 0.15;
	public static double SAND_QUICK_CALM = 0.012;
	/** How much slower they are on top and up to the neck (never 1: nobody is ever stuck for good), and the damage once a second up to the neck. */
	public static double SAND_QUICK_SLOW_MIN = 0.35;
	public static double SAND_QUICK_SLOW_MAX = 0.85;
	public static float SAND_QUICK_DAMAGE = 1.5f;
	/** Glass Spear (hold): the throw; the splinters are the Glass branch's. */
	public static float SAND_SPEAR_DAMAGE = 8.0f;
	public static double SAND_SPEAR_SPEED = 2.0;
	public static double SAND_SPEAR_RANGE = 40.0;
	/** Sand Wall: size in blocks, how long it stands, and how many hits it takes. */
	public static int SAND_WALL_WIDTH = 5;
	public static int SAND_WALL_HEIGHT = 3;
	public static int SAND_WALL_TICKS = 8 * 20;
	public static int SAND_WALL_HITS = 6;
	public static int SAND_WALL_COOLDOWN_TICKS = 14 * 20;
	/** Tomb (sneak): how far away, how long it holds (mobs, players, bosses), and the share of damage that still gets through to them. */
	public static double SAND_TOMB_RANGE = 12.0;
	public static int SAND_TOMB_TICKS = 80;
	public static int SAND_TOMB_PLAYER_TICKS = 50;
	public static int SAND_TOMB_BOSS_TICKS = 20;
	public static double SAND_TOMB_DAMAGE_TAKEN = 0.5;
	/** Dune Wave (hold): width, how far it rolls, blocks a tick, its hit, and the slow it leaves. */
	public static double SAND_DUNE_WIDTH = 7.0;
	public static double SAND_DUNE_RANGE = 16.0;
	public static double SAND_DUNE_SPEED = 0.6;
	public static float SAND_DUNE_DAMAGE = 5.0f;
	public static int SAND_DUNE_SLOW_TICKS = 40;
	/** Desert Born: faster on sand, more damage in deserts and badlands, less in rain and water. */
	public static double SAND_DESERT_SPEED = 0.2;
	public static double SAND_DESERT_DAMAGE = 0.1;
	public static double SAND_DESERT_WET_DAMAGE = 0.1;
	/** Crumble: a hit of at least this much loses this share, then it has to recover. */
	public static float SAND_CRUMBLE_MIN_DAMAGE = 5.0f;
	public static double SAND_CRUMBLE_REDUCTION = 0.4;
	public static int SAND_CRUMBLE_RECOVER_TICKS = 12 * 20;
	/** Sandstorm, the Ultimate: how long, how far, and its damage once a second. */
	public static int SAND_STORM_TICKS = 10 * 20;
	public static double SAND_STORM_RADIUS = 10.0;
	public static float SAND_STORM_DAMAGE = 2.0f;
	/** Dune branch: bigger Quicksand, longer Tomb, all Sand damage times this. */
	public static double SAND_BRANCH_DUNE_QUICK_RADIUS = 4.5;
	public static int SAND_BRANCH_DUNE_QUICK_TICKS = 11 * 20;
	public static int SAND_BRANCH_DUNE_TOMB_TICKS = 110;
	public static int SAND_BRANCH_DUNE_TOMB_PLAYER_TICKS = 70;
	public static double SAND_BRANCH_DUNE_DAMAGE = 0.75;
	/** Glass branch: the spear bursts into splinters that hit everyone this close for this share of it; Crumble takes off less. */
	public static double SAND_BRANCH_GLASS_RADIUS = 4.0;
	public static double SAND_BRANCH_GLASS_SPLINTERS = 0.5;
	public static double SAND_BRANCH_GLASS_SPEAR = 1.25;
	public static double SAND_BRANCH_GLASS_CRUMBLE = 0.2;

	// ---------------------------------------------------------------
	// Spirit: aurapoints-spirit.json (ability/Spirit, SpiritDeaths).
	// ---------------------------------------------------------------

	/** Whether /aura roll can land on Spirit. Off: nothing random shows it either (AuraType.open), only an owner gives it (/aura setaura). */
	public static boolean SPIRIT_ROLLABLE = true;
	/** Leave Body: how long you can stay out, how far from the body, how much faster; a hit on the body this hard pulls you back. */
	public static int SPIRIT_BODY_TICKS = 10 * 20;
	public static double SPIRIT_BODY_RANGE = 24.0;
	public static double SPIRIT_BODY_SPEED = 0.25;
	public static float SPIRIT_BODY_SNAP_DAMAGE = 6.0f;
	public static int SPIRIT_BODY_COOLDOWN_TICKS = 14 * 20;
	/** Come Here (sneak): the body comes to the soul. */
	public static double SPIRIT_COME_COOLDOWN_FACTOR = 1.5;
	/** Soul Cast (hold): how far the soul shoots and how fast (ticks for the whole way), how close to its way enemies are seen, and for how long. */
	public static double SPIRIT_CAST_RANGE = 40.0;
	public static int SPIRIT_CAST_TICKS = 16;
	public static double SPIRIT_CAST_RADIUS = 5.0;
	public static int SPIRIT_CAST_GLOW_TICKS = 6 * 20;
	public static double SPIRIT_CAST_COOLDOWN_FACTOR = 0.8;
	/** Soul Punch: reach, damage, and how long the body stands without its soul (bosses keep theirs). */
	public static double SPIRIT_PUNCH_RANGE = 4.0;
	public static float SPIRIT_PUNCH_DAMAGE = 5.0f;
	public static int SPIRIT_PUNCH_MOB_TICKS = 3 * 20;
	public static int SPIRIT_PUNCH_PLAYER_TICKS = 25;
	public static int SPIRIT_PUNCH_COOLDOWN_TICKS = 11 * 20;
	/** Possess (sneak): reach, how long you steer the mob, the most health it may have, how fast it goes (1 = its own speed), and how long a player stumbles instead. */
	public static double SPIRIT_POSSESS_RANGE = 12.0;
	public static int SPIRIT_POSSESS_TICKS = 8 * 20;
	public static float SPIRIT_POSSESS_MAX_HEALTH = 100.0f;
	public static double SPIRIT_POSSESS_SPEED = 1.25;
	public static int SPIRIT_POSSESS_PLAYER_TICKS = 20;
	public static double SPIRIT_POSSESS_COOLDOWN_FACTOR = 2.0;
	/** Haunt (hold): reach and length. */
	public static double SPIRIT_HAUNT_RANGE = 16.0;
	public static int SPIRIT_HAUNT_TICKS = 6 * 20;
	public static double SPIRIT_HAUNT_COOLDOWN_FACTOR = 1.3;
	/** Last Kill: a small one (up to this max health), a medium one and everything bigger: how long the ghost stays, its share of the mob's damage, and how close mobs go for it. */
	public static float SPIRIT_LAST_SMALL_HEALTH = 20.0f;
	public static int SPIRIT_LAST_SMALL_TICKS = 8 * 20;
	public static double SPIRIT_LAST_SMALL_DAMAGE = 0.6;
	public static float SPIRIT_LAST_MEDIUM_HEALTH = 50.0f;
	public static int SPIRIT_LAST_MEDIUM_TICKS = 5 * 20;
	public static double SPIRIT_LAST_MEDIUM_DAMAGE = 0.4;
	public static int SPIRIT_LAST_BIG_TICKS = 50;
	public static double SPIRIT_LAST_SCARE_RADIUS = 12.0;
	public static int SPIRIT_LAST_COOLDOWN_TICKS = 20 * 20;
	/** Seance (sneak): how close and how long ago a death may be, how much of it is shown, and how long a mob that fought a player is recorded. */
	public static double SPIRIT_SEANCE_RADIUS = 16.0;
	public static int SPIRIT_SEANCE_MEMORY_TICKS = 10 * 60 * 20;
	public static int SPIRIT_SEANCE_LENGTH_TICKS = 5 * 20;
	public static int SPIRIT_SEANCE_FIGHT_TICKS = 10 * 20;
	public static int SPIRIT_SEANCE_COOLDOWN_TICKS = 6 * 20;
	/** Soul Lantern (hold): how long it burns and how far; a saved friend's time to touch it, the health they come back with, and how often the same friend can be saved. */
	public static int SPIRIT_LANTERN_TICKS = 15 * 20;
	public static double SPIRIT_LANTERN_RADIUS = 8.0;
	public static int SPIRIT_LANTERN_SOUL_TICKS = 5 * 20;
	public static double SPIRIT_LANTERN_TOUCH = 1.6;
	public static double SPIRIT_LANTERN_HEALTH = 0.3;
	public static int SPIRIT_LANTERN_FRIEND_COOLDOWN_TICKS = 2 * 60 * 20;
	public static double SPIRIT_LANTERN_COOLDOWN_FACTOR = 1.5;
	/** Second Sight: how far, and below what share of their health enemies show through walls. */
	public static double SPIRIT_SIGHT_RANGE = 24.0;
	public static double SPIRIT_SIGHT_HEALTH = 0.25;
	/** Unfinished Business: how long the ghost stays, its share of your damage, the health you come back with, and how often. */
	public static int SPIRIT_BUSINESS_TICKS = 6 * 20;
	public static double SPIRIT_BUSINESS_DAMAGE = 0.6;
	public static double SPIRIT_BUSINESS_HEALTH = 0.4;
	public static int SPIRIT_BUSINESS_COOLDOWN_TICKS = 5 * 60 * 20;
	/** Wild Hunt, the Ultimate: how long, blocks a tick, half the width of the riders, the hit (at most every so many ticks for the same enemy) and the throw. */
	public static int SPIRIT_HUNT_TICKS = 8 * 20;
	public static double SPIRIT_HUNT_SPEED = 0.62;
	public static double SPIRIT_HUNT_WIDTH = 2.6;
	public static float SPIRIT_HUNT_DAMAGE = 7.0f;
	public static int SPIRIT_HUNT_HIT_EVERY_TICKS = 20;
	public static double SPIRIT_HUNT_THROW = 0.9;
	/** Shepherd branch: a bigger, longer Soul Lantern that gives back more; Soul Punch does this share of its damage. */
	public static double SPIRIT_BRANCH_SHEPHERD_LANTERN_RADIUS = 12.0;
	public static int SPIRIT_BRANCH_SHEPHERD_LANTERN_TICKS = 25 * 20;
	public static double SPIRIT_BRANCH_SHEPHERD_LANTERN_HEALTH = 0.5;
	public static double SPIRIT_BRANCH_SHEPHERD_PUNCH = 0.7;
	/** Poltergeist branch: Haunt throws things, one every so many ticks for this much; Leave Body is this short. */
	public static int SPIRIT_BRANCH_POLTERGEIST_THROW_EVERY_TICKS = 20;
	public static float SPIRIT_BRANCH_POLTERGEIST_THROW_DAMAGE = 2.0f;
	public static int SPIRIT_BRANCH_POLTERGEIST_BODY_TICKS = 6 * 20;

	// ---------------------------------------------------------------
	// Redstone: aurapoints-redstone.json (ability/Redstone).
	// ---------------------------------------------------------------

	/** Whether /aura roll can land on Redstone. Off: nothing random shows it either (AuraType.open), only an owner gives it (/aura setaura). */
	public static boolean REDSTONE_ROLLABLE = true;
	/** Key 1, the boots; the other casts' factors are of this. */
	public static int REDSTONE_BOOTS_COOLDOWN_TICKS = 9 * 20;
	/** Kick-Off: about how many blocks it throws you. */
	public static double REDSTONE_KICK_RANGE = 8.0;
	/** Stilts: how long, how high (1 to 6; walls of the same height can be stepped over). */
	public static int REDSTONE_STILTS_TICKS = 8 * 20;
	public static double REDSTONE_STILTS_HEIGHT = 3.0;
	public static double REDSTONE_STILTS_COOLDOWN_FACTOR = 1.5;
	/** Bulldoze: how far, how wide the plate is; whoever is pushed into a wall. */
	public static double REDSTONE_DOZER_RANGE = 10.0;
	public static double REDSTONE_DOZER_WIDTH = 3.0;
	public static float REDSTONE_DOZER_DAMAGE = 4.0f;
	public static int REDSTONE_DOZER_STUN_TICKS = 20;
	public static double REDSTONE_DOZER_COOLDOWN_FACTOR = 1.5;
	/** Key 2, the fist. Piston Fist: how far, how hard, the shove (blocks a tick), and more if a wall stops them. */
	public static int REDSTONE_FIST_COOLDOWN_TICKS = 7 * 20;
	public static double REDSTONE_FIST_RANGE = 6.0;
	public static float REDSTONE_FIST_DAMAGE = 5.0f;
	public static double REDSTONE_FIST_PUSH = 6.0; // blocks
	public static float REDSTONE_FIST_WALL_DAMAGE = 3.0f;
	/** Sticky Fist: pulls them to you, or you to a block. */
	public static double REDSTONE_STICKY_RANGE = 10.0;
	public static float REDSTONE_STICKY_DAMAGE = 2.0f;
	public static double REDSTONE_STICKY_COOLDOWN_FACTOR = 1.0;
	/** Jackhammer: how many hits, ticks between them (at least 10), damage each, how far ahead, the slow after a hit. */
	public static int REDSTONE_HAMMER_HITS = 4;
	public static int REDSTONE_HAMMER_EVERY_TICKS = 14;
	public static float REDSTONE_HAMMER_DAMAGE = 1.5f;
	public static double REDSTONE_HAMMER_RANGE = 3.0;
	public static int REDSTONE_HAMMER_SLOW_TICKS = 30;
	public static double REDSTONE_HAMMER_COOLDOWN_FACTOR = 1.5;
	/** Key 3, the pack. Volley: bolts, damage each, how far they fly. */
	public static int REDSTONE_PACK_COOLDOWN_TICKS = 12 * 20;
	public static int REDSTONE_VOLLEY_BOLTS = 4;
	public static float REDSTONE_VOLLEY_DAMAGE = 1.5f;
	public static double REDSTONE_VOLLEY_RANGE = 24.0;
	/** Blow Off Steam: how far round you, how far it blows them (blocks). */
	public static double REDSTONE_STEAM_RADIUS = 5.0;
	public static double REDSTONE_STEAM_PUSH = 5.0;
	public static double REDSTONE_STEAM_COOLDOWN_FACTOR = 1.0;
	/** Watch My Back: how long, how far the arm shoots, ticks between shots, damage a shot. */
	public static int REDSTONE_WATCH_TICKS = 10 * 20;
	public static double REDSTONE_WATCH_RANGE = 8.0;
	public static int REDSTONE_WATCH_EVERY_TICKS = 20;
	public static float REDSTONE_WATCH_DAMAGE = 1.0f;
	public static double REDSTONE_WATCH_COOLDOWN_FACTOR = 1.5;
	/** Spare Parts: from what damage on a part comes off, what is left of the hit, how long the key is gone, how close you must step to pick it up. */
	public static float REDSTONE_SPARE_HIT = 6.0f;
	public static double REDSTONE_SPARE_DAMAGE_TAKEN = 0.5;
	public static int REDSTONE_SPARE_TICKS = 8 * 20;
	public static double REDSTONE_SPARE_PICKUP = 1.6;
	/** Shock Absorbers: less fall damage (0.5 = half); from how many blocks on a fall winds the springs, how much more the next Piston Fist hits, for how long. */
	public static double REDSTONE_SHOCK_FALL_REDUCTION = 0.5;
	public static float REDSTONE_SHOCK_BLOCKS = 4.0f;
	public static float REDSTONE_SHOCK_BONUS = 2.0f;
	public static int REDSTONE_SHOCK_BONUS_TICKS = 5 * 20;
	/** Last Stop: how far away the target may be, the longest track (pieces), pieces laid a tick, the longest the cart takes. */
	public static double REDSTONE_LAST_RANGE = 40.0;
	public static int REDSTONE_LAST_LENGTH = 48;
	public static double REDSTONE_LAST_LAY_SPEED = 1.5;
	public static int REDSTONE_LAST_CART_TICKS = 30;
	/** Damage at the end of the track, at the edge of the explosion, how wide it is, and to whoever stands on the track. */
	public static float REDSTONE_LAST_DAMAGE = 14.0f;
	public static float REDSTONE_LAST_EDGE_DAMAGE = 6.0f;
	public static double REDSTONE_LAST_RADIUS = 5.0;
	public static float REDSTONE_LAST_TRACK_DAMAGE = 4.0f;

	// ---------------------------------------------------------------
	// Gravity: aurapoints-gravity.json (ability/Gravity).
	// ---------------------------------------------------------------

	/** Whether /aura roll can land on Gravity. Off: nothing random shows it either (AuraType.open), only an owner gives it (/aura setaura). Before it goes on: cosmetic/Weekly.GRAVITY_WEEK, and the altar hall's map version. */
	public static boolean GRAVITY_ROLLABLE = true;
	/** Key 1, Shift: how long and how far you fall at most (how fast: Gravity.shiftSpeed, the client moves by it too), and how long you hang after a stop. */
	public static int GRAVITY_SHIFT_COOLDOWN_TICKS = 9 * 20;
	public static int GRAVITY_SHIFT_TICKS = 50;
	public static double GRAVITY_SHIFT_RANGE = 40.0;
	public static int GRAVITY_SHIFT_HANG_TICKS = 10;
	/** Falling into an enemy: damage (Inertia comes on top), and how hard they are knocked along (blocks a tick). */
	public static float GRAVITY_SHIFT_SLAM_DAMAGE = 3.0f;
	public static double GRAVITY_SHIFT_SLAM_PUSH = 1.0;
	/** Anchor: how long at most. */
	public static int GRAVITY_ANCHOR_TICKS = 80;
	public static double GRAVITY_ANCHOR_COOLDOWN_FACTOR = 0.8;
	/** Moonwalk: jumps, the time for them, how high (blocks), how much of the normal gravity is left, and each landing: how wide, damage, how hard they pop up. */
	public static int GRAVITY_WALK_JUMPS = 3;
	public static int GRAVITY_WALK_TICKS = 12 * 20;
	public static double GRAVITY_WALK_HEIGHT = 5.0;
	public static double GRAVITY_WALK_GRAVITY = 0.4;
	public static double GRAVITY_WALK_RADIUS = 3.0;
	public static float GRAVITY_WALK_DAMAGE = 3.0f;
	public static double GRAVITY_WALK_POP = 0.4;
	public static double GRAVITY_WALK_COOLDOWN_FACTOR = 1.2;
	/** Key 2, Wrong Way: how far, how long the grab waits for your flick, and how many degrees count as one (less = they fall away from you). */
	public static int GRAVITY_WRONG_COOLDOWN_TICKS = 11 * 20;
	public static double GRAVITY_WRONG_RANGE = 20.0;
	public static int GRAVITY_WRONG_FLICK_TICKS = 6;
	public static double GRAVITY_WRONG_FLICK_DEGREES = 4.0;
	/** How long mobs and players fall, and a player's share of the speed. */
	public static int GRAVITY_WRONG_TICKS = 24;
	public static int GRAVITY_WRONG_PLAYER_TICKS = 12;
	public static double GRAVITY_WRONG_PLAYER_SPEED = 0.6;
	/** A block stops them: damage, more for every block they fell, at most. Bosses are only hurt. */
	public static float GRAVITY_WRONG_DAMAGE = 2.0f;
	public static float GRAVITY_WRONG_BLOCK_DAMAGE = 0.35f;
	public static float GRAVITY_WRONG_MAX_DAMAGE = 9.0f;
	public static float GRAVITY_WRONG_BOSS_DAMAGE = 4.0f;
	/** Catch: how long the ring stands, how wide, how many shots at most, and how long you keep them. */
	public static int GRAVITY_CATCH_TICKS = 60;
	public static double GRAVITY_CATCH_RADIUS = 2.5;
	public static int GRAVITY_CATCH_MAX = 12;
	public static int GRAVITY_CATCH_KEEP_TICKS = 20 * 20;
	public static double GRAVITY_CATCH_COOLDOWN_FACTOR = 1.0;
	/** Return: how far away the target may be, from how high the shots fall, damage each, how wide, over how many ticks. */
	public static double GRAVITY_RETURN_RANGE = 32.0;
	public static double GRAVITY_RETURN_HEIGHT = 12.0;
	public static float GRAVITY_RETURN_DAMAGE = 3.0f;
	public static double GRAVITY_RETURN_RADIUS = 2.5;
	public static int GRAVITY_RETURN_TICKS = 10;
	/** Key 3, Moon: the cooldown starts when it is gone; how far away it can hang, how long, how wide it pulls. */
	public static int GRAVITY_MOON_COOLDOWN_TICKS = 18 * 20;
	public static double GRAVITY_MOON_RANGE = 16.0;
	public static int GRAVITY_MOON_TICKS = 8 * 20;
	public static double GRAVITY_MOON_RADIUS = 6.0;
	/** Mobs circle it this far out for this long, take damage every so many ticks, and are flung away (blocks a tick). */
	public static double GRAVITY_MOON_ORBIT = 3.5;
	public static int GRAVITY_MOON_HOLD_TICKS = 60;
	public static float GRAVITY_MOON_DAMAGE = 1.0f;
	public static int GRAVITY_MOON_EVERY_TICKS = 10;
	public static double GRAVITY_MOON_FLING = 1.1;
	/** Players only feel a pull: how long, how strong (blocks a tick, added each tick). */
	public static int GRAVITY_MOON_PLAYER_TICKS = 30;
	public static double GRAVITY_MOON_PLAYER_PULL = 0.08;
	/** Flyby: how close to the moon, the turn round it (at least; from far away it takes longer, so that no tick of it is more than TOP_SPEED blocks), how fast you
	 * are flung, how often a moon, ticks between two. */
	public static double GRAVITY_FLYBY_RANGE = 24.0;
	public static int GRAVITY_FLYBY_TICKS = 12;
	public static double GRAVITY_FLYBY_TOP_SPEED = 2.6;
	public static double GRAVITY_FLYBY_SPEED = 1.8;
	public static int GRAVITY_FLYBY_USES = 2;
	public static int GRAVITY_FLYBY_EVERY_TICKS = 40;
	/** Rolling Moon: how far, how fast (blocks a tick), its radius at the start and the end, damage at the start and the end, and the burst. */
	public static double GRAVITY_ROLL_RANGE = 24.0;
	public static double GRAVITY_ROLL_SPEED = 0.6;
	public static double GRAVITY_ROLL_SIZE = 1.0;
	public static double GRAVITY_ROLL_MAX_SIZE = 2.2;
	public static float GRAVITY_ROLL_DAMAGE = 5.0f;
	public static float GRAVITY_ROLL_MAX_DAMAGE = 10.0f;
	public static float GRAVITY_ROLL_BURST_DAMAGE = 4.0f;
	public static double GRAVITY_ROLL_BURST_RADIUS = 3.0;
	public static double GRAVITY_ROLL_COOLDOWN_FACTOR = 1.3;
	/** Soft Landing: less fall damage (1 = none). */
	public static double GRAVITY_SOFT_FALL_REDUCTION = 1.0;
	/** Inertia: the blocks of how many ticks count, damage a block, at most. */
	public static int GRAVITY_INERTIA_TICKS = 40;
	public static float GRAVITY_INERTIA_DAMAGE = 0.25f;
	public static float GRAVITY_INERTIA_MAX = 6.0f;
	/** Re-entry: how long you may steer, how far from where you left, how high the camera hangs, and from when on the spot is fixed (ticks before the hit). */
	public static int GRAVITY_REENTRY_STEER_TICKS = 6 * 20;
	public static double GRAVITY_REENTRY_RANGE = 24.0;
	public static double GRAVITY_REENTRY_HEIGHT = 28.0;
	public static int GRAVITY_REENTRY_LOCK_TICKS = 32;
	/** Damage in the middle and at the edge, and how wide. */
	public static float GRAVITY_REENTRY_DAMAGE = 16.0f;
	public static float GRAVITY_REENTRY_EDGE_DAMAGE = 6.0f;
	public static double GRAVITY_REENTRY_RADIUS = 6.0;

	// ---------------------------------------------------------------
	// Fate: aurapoints-fate.json. The card aura (ability/Fate, FateCards).
	// ---------------------------------------------------------------

	/** Whether /aura roll can land on Fate. Off: it is an easter egg, only an owner gives it (/aura setaura). */
	public static boolean FATE_ROLLABLE = false;
	/** From using a card to the next draw. */
	public static int FATE_DRAW_COOLDOWN_TICKS = 120;
	/** A drawn card shows its face for this long before it can be used. */
	public static int FATE_DRAW_REVEAL_TICKS = 8;
	/** The thrown card: how far, and blocks a tick. */
	public static double FATE_DRAW_RANGE = 28;
	public static double FATE_DRAW_SPEED = 1.6;
	/** Table Slam: everyone within this, at this share of the card's strength, at most this many. */
	public static double FATE_DRAW_SLAM_RADIUS = 6;
	public static double FATE_DRAW_SLAM_POWER = 0.7;
	public static int FATE_DRAW_SLAM_MOST = 6;
	/** What a card's damage is worth on yourself. */
	public static double FATE_DRAW_SELF_DAMAGE = 0.5;
	/** Loaded Dice: below this share of your health rescue cards, with this many enemies within 10 blocks chaos cards, weigh this much more. */
	public static double FATE_DICE_HURT = 0.4;
	public static int FATE_DICE_CROWD = 3;
	public static double FATE_DICE_WEIGHT = 3.0;
	/** Bad Hand: the next card is this much stronger for every card that turned against you. */
	public static double FATE_HAND_BONUS = 0.25;
	public static int FATE_HAND_MAX = 3;
	/** Heads Up: the lightest block (wool) and the heaviest (anvil); the helmet it makes on yourself. */
	public static float FATE_CARD_BLOCK_DAMAGE_MIN = 3f;
	public static float FATE_CARD_BLOCK_DAMAGE = 10f;
	public static int FATE_CARD_HELMET_TICKS = 300;
	/** Special Delivery: how long the mob stays, and its bite. */
	public static float FATE_CARD_MOB_DAMAGE = 3f;
	public static int FATE_CARD_MOB_TICKS = 200;
	/** Wrong Floor: how high up, what the landing does to them, and the slam of your own. */
	public static double FATE_CARD_FALL_HEIGHT = 14;
	public static float FATE_CARD_FALL_DAMAGE = 8f;
	public static float FATE_CARD_FALL_SLAM = 7f;
	public static double FATE_CARD_FALL_RADIUS = 4;
	/** Piano. */
	public static float FATE_CARD_PIANO_DAMAGE = 9f;
	public static double FATE_CARD_PIANO_RADIUS = 2;
	public static int FATE_CARD_PIANO_TICKS = 200;
	public static double FATE_CARD_PIANO_HEAR = 9;
	/** Chicken: mobs, players, yourself. */
	public static int FATE_CARD_CHICKEN_TICKS = 100;
	public static int FATE_CARD_CHICKEN_PLAYER_TICKS = 60;
	public static int FATE_CARD_CHICKEN_SELF_TICKS = 200;
	public static double FATE_CARD_CHICKEN_DAMAGE = 0.15;
	/** Boat: they sit in it, you drive it. */
	public static int FATE_CARD_BOAT_TICKS = 80;
	public static int FATE_CARD_BOAT_PLAYER_TICKS = 50;
	public static int FATE_CARD_BOAT_SELF_TICKS = 200;
	public static double FATE_CARD_BOAT_SPEED = 0.8;
	public static float FATE_CARD_BOAT_RAM = 4f;
	/** Death: the countdown and its hit; how long your own next death does not count, and the health you are left with. */
	public static int FATE_CARD_DEATH_TICKS = 260;
	public static float FATE_CARD_DEATH_DAMAGE = 14f;
	public static int FATE_CARD_DEATH_WARD_TICKS = 600;
	public static float FATE_CARD_DEATH_WARD_HEALTH = 6f;
	/** Coin Flip: the share of the health it takes, and never more than this. */
	public static double FATE_CARD_COIN_SHARE = 0.3334;
	public static float FATE_CARD_COIN_MOST = 14f;

	/** Up the Sleeve and Turn Over; the Marked Deck has its own. */
	public static int FATE_SLEEVE_COOLDOWN_TICKS = 15;
	public static int FATE_SLEEVE_MARKED_COOLDOWN_TICKS = 300;
	/** Pick a Card: how far, and how long they may think (mobs, players). */
	public static int FATE_PICK_COOLDOWN_TICKS = 280;
	public static double FATE_PICK_RANGE = 18;
	public static int FATE_PICK_TICKS = 30;
	public static int FATE_PICK_PLAYER_TICKS = 50;
	/** Raise: the next card times this, and how often it turns on you instead. */
	public static double FATE_PICK_RAISE_POWER = 2.0;
	public static double FATE_PICK_RAISE_RISK = 0.35;
	public static int FATE_PICK_RAISE_COOLDOWN_TICKS = 400;
	/** House of Cards: how long, how many hits it stops, the strength of the cards that go off. */
	public static int FATE_HOUSE_COOLDOWN_TICKS = 480;
	public static int FATE_HOUSE_TICKS = 180;
	public static int FATE_HOUSE_CARDS = 10;
	public static double FATE_HOUSE_POWER = 0.4;
	/** House Rules, the Ultimate: how far the rule reaches from the middle of the table, how long it holds. All damage is half for the caster (FATE_DRAW_SELF_DAMAGE). */
	public static double FATE_ULT_RADIUS = 14;
	public static int FATE_ULT_TICKS = 240;
	/** The giant card landing on whoever stands there, and the Dealer's hand at the end (half beside it). */
	public static double FATE_ULT_LAY_DAMAGE = 3;
	public static double FATE_ULT_COLLECT_DAMAGE = 10;
	/** What breaking each rule costs, every time. */
	public static double FATE_ULT_LAVA_DAMAGE = 1.5;
	public static double FATE_ULT_CHAIRS_DAMAGE = 7;
	public static double FATE_ULT_SWAP_DAMAGE = 2;
	public static double FATE_ULT_LIGHT_DAMAGE = 1.5;
	/** Opposite Day: the Dealer's medicine, once a second; the share of a hit that heals instead, and of how much at most. */
	public static double FATE_ULT_OPPOSITE_DAMAGE = 1;
	public static double FATE_ULT_OPPOSITE_HEAL = 0.4;
	public static double FATE_ULT_OPPOSITE_HEAL_MOST = 10;
	/** One Punch: the huge hit (times, and at most this much more), the weak ones, ticks until the next huge one. */
	public static double FATE_ULT_PUNCH_POWER = 3.0;
	public static double FATE_ULT_PUNCH_MOST = 10;
	public static double FATE_ULT_PUNCH_WEAK = 0.4;
	public static int FATE_ULT_PUNCH_TICKS = 100;
	/** Low Gravity: a hard landing. Hot Seat: holding it for this long, and how much more whoever has it takes. */
	public static double FATE_ULT_MOON_DAMAGE = 4;
	public static double FATE_ULT_SEAT_DAMAGE = 5;
	public static int FATE_ULT_SEAT_TICKS = 60;
	public static double FATE_ULT_SEAT_POWER = 2.0;
	public static double FATE_ULT_SEAT_PLAYER_POWER = 1.5;

	/** Cards that last: on a mob, on a player, on yourself. */
	public static int FATE_CARD_STATE_TICKS = 140;
	public static int FATE_CARD_STATE_PLAYER_TICKS = 100;
	public static int FATE_CARD_STATE_SELF_TICKS = 220;
	/** Cards that hold somebody still (Statue, Fake News). */
	public static int FATE_CARD_HOLD_TICKS = 70;
	public static int FATE_CARD_HOLD_PLAYER_TICKS = 40;
	/** What a boss takes instead of being held, moved or shrunk; the bump that comes with being sent somewhere. */
	public static double FATE_CARD_BOSS_DAMAGE = 6;
	public static double FATE_CARD_MOVE_DAMAGE = 4;
	public static int FATE_CARD_COWS = 7;
	public static double FATE_CARD_COW_DAMAGE = 1.5;
	public static int FATE_CARD_COW_WALL = 8;
	public static int FATE_CARD_COW_WALL_TICKS = 200;
	public static double FATE_CARD_TNT_DAMAGE = 11;
	public static double FATE_CARD_TNT_RADIUS = 3.2;
	public static double FATE_CARD_FISH_DAMAGE = 1.2;
	public static double FATE_CARD_SALMON_HEAL = 1.0;
	public static int FATE_CARD_FANS = 10;
	public static int FATE_CARD_FANS_TICKS = 200;
	/** Each fan of your own takes this much off a hit. */
	public static double FATE_CARD_FANS_TAKE = 4;
	public static double FATE_CARD_CREEPER_DAMAGE = 12;
	public static double FATE_CARD_CREEPER_RADIUS = 3;
	public static double FATE_CARD_GOAT_DAMAGE = 4;
	public static int FATE_CARD_GOAT_RAMS = 3;
	/** Goat on yourself: how many of your hits ram. */
	public static int FATE_CARD_GOAT_HITS = 4;
	public static int FATE_CARD_BEES = 5;
	public static int FATE_CARD_BEES_TICKS = 200;
	public static double FATE_CARD_BEE_STING = 1;
	/** Each bee stings this often, then it is done. */
	public static int FATE_CARD_BEE_STINGS = 2;
	public static int FATE_CARD_LAWYER_TICKS = 200;
	public static double FATE_CARD_LAWYER_BILL = 3;
	public static int FATE_CARD_LAWYER_BLOCKS = 3;
	public static int FATE_CARD_TWIN_TICKS = 200;
	public static double FATE_CARD_TWIN_DAMAGE = 2;
	public static double FATE_CARD_BIG_REACH = 2.5;
	public static double FATE_CARD_RUBBER_BOUNCE = 0.5;
	public static int FATE_CARD_BUTTER_TICKS = 90;
	public static int FATE_CARD_BUTTER_PLAYER_TICKS = 60;
	public static int FATE_CARD_BLADE_HITS = 4;
	public static int FATE_CARD_STATUE_SELF_TICKS = 80;
	public static double FATE_CARD_LAG_SKIP = 2.6;
	public static double FATE_CARD_DOOR_RANGE = 48;
	public static double FATE_CARD_CUFFS_LENGTH = 3;
	/** Refund, both ways: at least and at most. */
	public static double FATE_CARD_REFUND_LEAST = 3;
	public static double FATE_CARD_REFUND_MOST = 14;
	public static int FATE_CARD_PRIVATE_TICKS = 160;
	/** Midas: gold nuggets one card can drop. */
	public static int FATE_CARD_MIDAS_NUGGETS = 5;
	public static double FATE_CARD_CLOUD_ZAP = 2;
	public static double FATE_CARD_SUN_HEAL = 1;
	public static double FATE_CARD_ENCORE_POWER = 1.3;

	// ---------------------------------------------------------------
	// Classes addon: aurapoints-classes.json (NeoForge only, package classes/). One file, one switch.
	// ---------------------------------------------------------------

	/** The whole addon: the six classes (/class) and the bare hands. Off by default: nothing of it is there for anybody. */
	public static boolean CLASSES_ENABLED = false;
	/** Extra, off by default: punches, guard, grabbing and throwing with an empty hand, for everybody (/hands). Off = only the classes. */
	public static boolean CLASSES_BARE_HANDS = false;
	/** May class moves (and the bare hands) hurt players of the own party, to spar? Auras have their own switch, COMBO_PARTY_PROTECTION. */
	public static boolean CLASSES_HIT_PARTY = false;
	/** Damage of a class's finisher on a staggered enemy, the same for every class. It also ends the stagger. */
	public static float CLASSES_FINISHER_DAMAGE = 7f;
	/** So long the same player cannot finish the same enemy again: some moves trip or stagger right away, and it would never end. */
	public static int CLASSES_FINISHER_AGAIN_TICKS = 60;

	// ---- bare hands: damage (half hearts) and knockback
	public static float MOVES_JAB_DAMAGE = 2f, MOVES_CROSS_DAMAGE = 2.5f, MOVES_HEAVY_DAMAGE = 4.5f, MOVES_FLYING_DAMAGE = 4f,
			MOVES_AXE_DAMAGE = 3f, MOVES_AXE_PER_BLOCK = 1.2f, MOVES_AXE_MAX = 14f, MOVES_FINISHER_DAMAGE = 9f, MOVES_TAKEDOWN_DAMAGE = 16f,
			MOVES_WALL_DAMAGE = 3.5f, MOVES_PVP_DAMAGE = 0.7f;
	/** How far a fist reaches past the normal reach, and how wide it looks for somebody (degrees to each side). */
	public static float MOVES_EXTRA_REACH = 0.4f, MOVES_AIM_DEGREES = 28f;
	public static float MOVES_FLYING_SPEED = 1.0f;
	public static int MOVES_FLYING_COOLDOWN = 26, MOVES_AXE_COOLDOWN = 16;
	// ---- Balance: how much each move fills it (1 = full on somebody with 20 health), and how long full lasts
	public static float MOVES_BALANCE_JAB = 0.12f, MOVES_BALANCE_CROSS = 0.16f, MOVES_BALANCE_HEAVY = 0.32f, MOVES_BALANCE_KICK = 0.4f,
			MOVES_BALANCE_BODY = 0.5f, MOVES_BALANCE_DECAY = 0.12f;
	public static int MOVES_STAGGER_TICKS = 40, MOVES_STAGGER_PLAYER_TICKS = 24, MOVES_STAGGER_REST_TICKS = 50, MOVES_TRIP_TICKS = 24;
	// ---- guard
	public static int MOVES_PARRY_TICKS = 7;
	public static float MOVES_GUARD_KEEPS = 0.4f, MOVES_GUARD_SLOW = 0.45f, MOVES_CATCH_ARROW_DAMAGE = 5f;
	// ---- carrying and throwing
	public static float CARRY_REACH = 3.2f, CARRY_MAX_WIDTH = 1.6f, CARRY_MAX_HEIGHT = 3f, CARRY_MAX_HEALTH = 120f, CARRY_SLOW = 0.3f, CARRY_DROP_DAMAGE = 5f;
	/** A mob that is awake, dangerous and not staggered cannot be picked up (creepers and little ones always can). */
	public static boolean CARRY_HOSTILE_NEEDS_STAGGER = true;
	public static int CARRY_MOB_SECONDS = 10, CARRY_FREE_TAPS = 3, CARRY_CHARGE_TICKS = 16;
	public static float CARRY_THROW_MIN = 0.45f, CARRY_THROW_MAX = 1.35f, CARRY_THROW_LIFT = 0.16f, CARRY_GRAVITY = 0.06f, CARRY_DRAG = 0.98f;
	/** How much weight takes from a throw: speed = 1 / (1 + this x weight squared). 1.86: weight 0.15 flies 24 blocks at most, 0.5 14, 1 5.6, the bell 2. */
	public static float CARRY_THROW_HEAVY = 1.86f;
	/** Heavier than this: no sprinting. */
	public static float CARRY_SPRINT_WEIGHT = 0.5f;
	/** A Load is only thrown if the button was held this long; a tap just shakes it. */
	public static int CARRY_LOAD_HOLD_TICKS = 5;
	public static float CARRY_BODY_DAMAGE = 5f, CARRY_SLAM_DAMAGE = 5f, CARRY_SLAM_PER_BLOCK = 1.5f, CARRY_SLAM_MAX = 16f, CARRY_SLAM_RADIUS = 2.6f;
	public static int CARRY_RICOCHETS = 3;

	// ==== classes (/class): shared
	/** Ticks without a hit given or taken until the class may be changed. */
	public static int CLASSES_CALM_TICKS = 100;

	// ==== Bulwark: BULWARK_
	/** "Just in time": the shield went up at most so many ticks before the hit (ping adds up to 3). */
	public static int BULWARK_JUST_TICKS = 7;
	/** Grudge (0..1) stored by a block just in time (+ per point of damage), by a normal block, by a hit taken for a friend. */
	public static float BULWARK_GRUDGE_JUST = 0.22f, BULWARK_GRUDGE_PER_DAMAGE = 0.02f, BULWARK_GRUDGE_BLOCK = 0.06f, BULWARK_GRUDGE_COVER = 0.15f;
	/** It stays so many ticks, then fades by this much a second; at full you walk this much slower. */
	public static int BULWARK_GRUDGE_KEEP_TICKS = 100;
	public static float BULWARK_GRUDGE_FADE = 0.05f, BULWARK_GRUDGE_SLOW = 0.15f;
	/** Bash: empty bar, and what a full bar adds. */
	public static float BULWARK_BASH_DAMAGE = 1.5f, BULWARK_BASH_DAMAGE_FULL = 2.5f, BULWARK_BASH_PUSH = 0.45f, BULWARK_BASH_PUSH_FULL = 0.75f,
			BULWARK_BASH_BALANCE = 0.18f, BULWARK_BASH_BALANCE_FULL = 0.4f, BULWARK_BASH_REACH = 3.2f, BULWARK_BASH_DEGREES = 50f;
	public static int BULWARK_BASH_REST_TICKS = 16;
	public static float BULWARK_COVER_RANGE = 8f;
	public static int BULWARK_COVER_TICKS = 40, BULWARK_COVER_REST_TICKS = 80;
	public static float BULWARK_THROW_DAMAGE = 3f, BULWARK_THROW_BALANCE = 0.25f, BULWARK_THROW_RANGE = 16f, BULWARK_THROW_HOP = 7f, BULWARK_THROW_SPEED = 1.2f;
	public static int BULWARK_THROW_HITS = 3, BULWARK_THROW_REST_TICKS = 60;
	/** Springboard: speed up (1.2 = about 7 blocks) and ahead, the pause per friend, how long the free fall may take. */
	public static float BULWARK_SPRING_UP = 1.2f, BULWARK_SPRING_AHEAD = 0.3f;
	public static int BULWARK_SPRING_REST_TICKS = 15, BULWARK_SPRING_FREE_TICKS = 240;
	/** The bash with a full bar: how far, how wide (the whole angle), how many at most; everybody but the one in the middle gets this share of damage, push and stagger. */
	public static float BULWARK_WIDE_REACH = 4f, BULWARK_WIDE_DEGREES = 90f, BULWARK_WIDE_SIDE = 0.7f;
	public static int BULWARK_WIDE_HITS = 5;
	/** Finisher: enemies this near to the target are pushed aside this much, without damage. */
	public static float BULWARK_FINISH_NUDGE = 0.3f, BULWARK_FINISH_NUDGE_RANGE = 1.8f;

	// ==== Freerunner: RUNNER_
	/** Slide: how long, how much faster than running at its start; what it does to whoever stands in the way. */
	public static int RUNNER_SLIDE_TICKS = 18, RUNNER_SLIDE_REST = 10, RUNNER_TRIP_TICKS = 24;
	public static float RUNNER_SLIDE_BOOST = 1.4f, RUNNER_SLIDE_DAMAGE = 1f, RUNNER_SLIDE_BALANCE = 0.25f, RUNNER_KICK_DAMAGE = 4f, RUNNER_KICK_BALANCE = 0.4f;
	/** Roll: sneak at most this long before the ground; the share of the fall damage that is left. */
	public static int RUNNER_ROLL_TICKS = 8;
	public static float RUNNER_ROLL_KEEPS = 0.3f;
	/** Wall run: how long one lasts, how many before the feet have to touch the ground again. */
	public static int RUNNER_WALL_TICKS = 30, RUNNER_WALL_MAX = 4;
	/** Flow: what a move adds (the same one again: a quarter), lost per second in motion and standing still. */
	public static float RUNNER_FLOW_MOVE = 0.2f, RUNNER_FLOW_FADE = 0.03f, RUNNER_FLOW_DRAIN = 0.5f;
	/** Quick step (double-tap left, right or back): the Flow it costs (0..1), how far, ticks between the two taps, ticks until the next one. */
	public static float RUNNER_STEP_COST = 0.25f, RUNNER_STEP_BLOCKS = 3f;
	public static int RUNNER_STEP_TAP = 6, RUNNER_STEP_REST = 12;
	/** Flow kick (level 3, uses up a full bar): damage, Balance, how hard it hurls them (1.3 = about 8 blocks), how near an enemy must be. */
	public static float RUNNER_FLOW_KICK_DAMAGE = 6f, RUNNER_FLOW_KICK_BALANCE = 0.5f, RUNNER_FLOW_KICK_PUSH = 1.3f, RUNNER_FLOW_KICK_RANGE = 4.5f;
	/** Finisher: how hard the enemy flies back, and the share of a push that bosses feel (this and the Flow kick). */
	public static float RUNNER_FINISH_PUSH = 1f, RUNNER_BOSS_PUSH = 0.1f;

	// ==== Loot Goblin: GOBLIN_
	/** Picking a pocket: ticks until the victim hears something, and until it is done (at least 10 later). Quieter Steps makes the first one longer. */
	public static int GOBLIN_RUSTLE_TICKS = 18, GOBLIN_PICK_TICKS = 34, GOBLIN_QUIET_TICKS = 4;
	public static float GOBLIN_REACH = 2.6f;
	/** Caught: how long the thief stumbles; seconds until the same pocket may be tried again. */
	public static int GOBLIN_STUMBLE_TICKS = 20, GOBLIN_AGAIN_SECONDS = 20;
	/** Smoke Exit: ticks and strength of the speed. Quieter Steps: from how far (share) mobs see somebody who sneaks. */
	public static int GOBLIN_SMOKE_TICKS = 40;
	public static float GOBLIN_SMOKE_SPEED = 0.4f, GOBLIN_QUIET_SIGHT = 0.5f;
	/** The stash: how far from the victim it must be, seconds between two moves of it, minutes until the owner gets a new trinket. */
	public static float GOBLIN_STASH_FAR = 24f;
	public static int GOBLIN_STASH_MOVE_SECONDS = 300, GOBLIN_NEW_MINUTES = 10, GOBLIN_POINTS_PLAYER = 3, GOBLIN_POINTS_MOB = 1;
	/** Ticks to sneak at a stash to take your own trinket back; seconds after switching the pockets on until you may steal. */
	public static int GOBLIN_TAKE_BACK_TICKS = 30, GOBLIN_POCKETS_SECONDS = 60;
	/** Disarm: ticks a mob is without its weapon, the rest after it, ticks until the same mob can lose it again. */
	public static int GOBLIN_DISARM_TICKS = 100, GOBLIN_DISARM_REST_TICKS = 240, GOBLIN_DISARM_AGAIN_TICKS = 400;
	/** Thrown trinket: speed out of the hand (0.9 = about 10 blocks), how near mobs must be to hear it, how long they look, the rest after it. */
	public static float GOBLIN_TOSS_SPEED = 0.9f, GOBLIN_TOSS_RADIUS = 8f;
	public static int GOBLIN_TOSS_LOOK_TICKS = 80, GOBLIN_TOSS_REST_TICKS = 200;
	/** Finisher: how long somebody lies on their back after the sweep, mobs and players. */
	public static int GOBLIN_SWEEP_TICKS = 30, GOBLIN_SWEEP_PLAYER_TICKS = 20;

	// ==== Monster Hunter: HUNTER_
	/** Sneak and look at an enemy this long, this near; then its weak spots show this long. The same one again only after the rest. */
	public static int HUNTER_STUDY_TICKS = 30, HUNTER_STUDY_SECONDS = 20, HUNTER_STUDY_REST_SECONDS = 10;
	public static float HUNTER_STUDY_RANGE = 24f;
	/** Sharpness a full hit and a broken spot cost, and below which the weapon is blunt. */
	public static float HUNTER_WEAR_HIT = 0.1f, HUNTER_WEAR_BREAK = 0.15f, HUNTER_BLUNT = 0.3f;
	/** How much of a spot (1 = broken) a hit takes: blunt, a fully drawn arrow. */
	public static float HUNTER_BITE_BLUNT = 0.34f, HUNTER_BITE_ARROW = 0.5f;
	/** Broken: the head dazes, the arms hit weaker, the legs trip and slow. Ticks; players get the player numbers, bosses the boss numbers. */
	public static int HUNTER_DAZE_TICKS = 40, HUNTER_DAZE_PLAYER_TICKS = 16, HUNTER_WEAK_TICKS = 160, HUNTER_LEGS_TICKS = 120, HUNTER_TRIP_TICKS = 24, HUNTER_PLAYER_TICKS = 60, HUNTER_BOSS_TICKS = 50;
	public static float HUNTER_WEAK = 0.35f, HUNTER_SLOW = 0.4f, HUNTER_BOSS_EFFECT = 0.12f;
	public static int HUNTER_WHET_TICKS = 24;
	/** Big Swing: ticks until the flash, how long the flash lasts, held longer than this = nothing. */
	public static int HUNTER_SWING_TICKS = 18, HUNTER_SWING_FLASH = 6, HUNTER_SWING_MAX = 60;
	public static float HUNTER_SWING_DAMAGE = 7f, HUNTER_SWING_EARLY = 0.5f, HUNTER_SWING_BALANCE = 0.45f, HUNTER_SWING_REACH = 1f, HUNTER_SWING_ANGLE = 75f, HUNTER_SWING_SLOW = 0.35f;
	/** An enemy with at least this much health is a catch worth a trophy. */
	public static float HUNTER_TROPHY_HEALTH = 16f;
	/** A real hit with the weapon reads this much of an enemy (1 = studied); forgotten after so many seconds without another one. */
	public static float HUNTER_STUDY_HIT = 0.34f;
	public static int HUNTER_STUDY_HIT_SECONDS = 8;
	/** Power Shot: ticks to keep holding a fully drawn bow, and the rest after one. */
	public static int HUNTER_BOW_HOLD_TICKS = 20, HUNTER_BOW_REST_TICKS = 60;
	/** Its speed and its damage next to a normal full shot (above 1.3 the clients draw it slower than it is), and the Balance it takes. */
	public static float HUNTER_BOW_SPEED = 1.3f, HUNTER_BOW_DAMAGE = 1.1f, HUNTER_BOW_BALANCE = 0.35f;
	/** Finisher: how far it pushes. */
	public static float HUNTER_FINISH_PUSH = 0.3f;

	// ==== Field Cook: COOK_
	/** Pieces in one pot; with friends at the fire (level 3); dishes ready at most. */
	public static int COOK_PIECES = 3, COOK_FEAST_PIECES = 5, COOK_DISHES = 3;
	/** Ticks without another piece until it is done; the same with friends around at level 3; the last stir. */
	public static int COOK_PAUSE_TICKS = 50, COOK_FEAST_PAUSE_TICKS = 120, COOK_STIR_TICKS = 14;
	/** Seconds of the effect for each piece: strength, speed, regeneration, jump; the prank. */
	public static int COOK_MEAT_SECONDS = 20, COOK_FISH_SECONDS = 25, COOK_VEG_SECONDS = 7, COOK_SWEET_SECONDS = 25, COOK_PRANK_SECONDS = 4;
	/** A feast lasts this much longer; no effect of ours is ever longer than the last number (seconds). */
	public static float COOK_FEAST_FACTOR = 1.5f;
	public static int COOK_MAX_SECONDS = 90;
	public static float COOK_FEAST_RANGE = 8f, COOK_TOSS_RANGE = 16f, COOK_LEAVE_RANGE = 10f;
	public static float COOK_BONK_DAMAGE = 0.5f, COOK_BONK_BALANCE = 0.1f;
	public static int COOK_BONK_TICKS = 14, COOK_BONK_REST_TICKS = 120;
	/** The pan (an empty bowl) held up: ticks it knocks projectiles away (a little more with ping), ticks of rest after that. */
	public static int COOK_PAN_UP_TICKS = 10, COOK_PAN_REST_TICKS = 30;
	/** Ticks the pan stays hot after a dish is done; ticks whoever it hits meanwhile burns. */
	public static int COOK_PAN_HOT_TICKS = 600, COOK_PAN_FIRE_TICKS = 40;
	/** Meat, fish, vegetables and sweet in one pot: its effects last this much longer, and absorption hearts (in steps of 2, 0 = none). */
	public static float COOK_SPECIAL_FACTOR = 1.5f;
	public static int COOK_SPECIAL_HEARTS = 2;
	/** A full pot with only one kind missing waits this many ticks for it. */
	public static int COOK_SPECIAL_PAUSE_TICKS = 70;
	/** Ticks of dizziness after the finisher; a boss gets a third of it. */
	public static int COOK_FINISH_DIZZY_TICKS = 60;

	// ==== Duelist: DUELIST_
	/** A tap parries for this long, a little longer with ping (one tick per 50 ms, at most the second number). */
	public static int DUELIST_PARRY_TICKS = 7, DUELIST_PARRY_PING = 3;
	/** After a miss: open for so long, longer for every miss in a row (up to three more), hit harder and slower on foot. */
	public static int DUELIST_OPEN_TICKS = 14, DUELIST_OPEN_MORE = 6;
	public static float DUELIST_OPEN_DAMAGE = 1.25f, DUELIST_OPEN_SLOW = 0.3f;
	/** Balance (1 = full) the parried one loses, and Focus a parry gives. Focus fades after so many seconds without a parry. */
	public static float DUELIST_PARRY_BALANCE = 0.3f, DUELIST_FOCUS_PARRY = 0.34f;
	public static int DUELIST_FOCUS_SECONDS = 12;
	/** A perfect parry: the tap came at most this many ticks before the hit. Its riposte lands without a wind-up; it heals nothing. */
	public static int DUELIST_PERFECT_TICKS = 2;
	/** A parry throws the attacker back this hard (blocks a tick), a perfect one harder; the duelist slides back a little. */
	public static float DUELIST_THROW_BACK = 0.3f, DUELIST_THROW_BACK_PERFECT = 0.42f, DUELIST_SLIDE = 0.2f;
	/** Deflect: how fast a parried arrow flies back at the shooter (a full bow shoots at 3), after standing still for so long. */
	public static float DUELIST_ARROW_SPEED = 3f;
	public static int DUELIST_ARROW_REST = 2;
	/** Impact frames (Aura Points 6.2+), for parried bosses and the riposte with full Focus: seconds between two of one duelist. */
	public static int DUELIST_FRAME_REST = 6;
	/** Riposte: how long after a parry, from how far, x what the sword does, and Balance. */
	public static int DUELIST_RIPOSTE_TICKS = 26;
	public static float DUELIST_RIPOSTE_RANGE = 4.5f, DUELIST_RIPOSTE_DAMAGE = 1.3f, DUELIST_RIPOSTE_BALANCE = 0.3f;
	/** Draw Cut: ticks without an attack or a parry, range, x what the sword does, and Balance. */
	public static int DUELIST_DRAW_TICKS = 30;
	public static float DUELIST_DRAW_RANGE = 6f, DUELIST_DRAW_DAMAGE = 1.2f, DUELIST_DRAW_BALANCE = 0.3f;
	/** The glint comes this many ticks before the hit; 0 = no glints. */
	public static int DUELIST_TELL_TICKS = 10;
	/** Riposte while stepping sideways: x what the sword does, Balance, and how fast they run past (blocks a tick). */
	public static float DUELIST_PASS_DAMAGE = 1f, DUELIST_PASS_BALANCE = 0.3f, DUELIST_PASS_SPEED = 0.9f;
	/** Riposte in the air: x what the sword does, Balance, and so many blocks less of a fall when they land. */
	public static float DUELIST_FALL_DAMAGE = 1f, DUELIST_FALL_BALANCE = 0.55f, DUELIST_FALL_SOFT = 6f;

	public static final String PUFFISH_CATEGORY_PVP = "aura_pvp";

	/** Overview tree listing the abilities. */
	public static final String PUFFISH_CATEGORY_ABILITIES = "aura_abilities";
}
