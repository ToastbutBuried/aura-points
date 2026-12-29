package com.toast.aurapoints.config;

import com.toast.aurapoints.shim.neoforge.common.ModConfigSpec;

/**
 * Per-player client settings: config/aurapoints-client.toml on each player's own machine
 * (also editable in game: Mods > Aura Points > Config). Never read on the server.
 */
public final class AuraClientConfig {

	private AuraClientConfig() {
	}

	public static final ModConfigSpec SPEC;
	public static final ModConfigSpec.BooleanValue SHADER_SAFE_WIND_CHARGES;
	public static final ModConfigSpec.BooleanValue AURA_NAMETAGS;
	public static final ModConfigSpec.BooleanValue FIRST_PERSON_EXTRAS;
	public static final ModConfigSpec.BooleanValue STORM_WALLS;
	public static final ModConfigSpec.EnumValue<AnimationMode> ANIMATIONS;
	public static final ModConfigSpec.BooleanValue FULL_BODY;
	public static final ModConfigSpec.BooleanValue SHOW_IDLE_ANIMATIONS, IDLE_FIRST_PERSON, AURA_TRAILS, OWN_TRAIL;

	// HUD
	public static final ModConfigSpec.EnumValue<HudStyle> HUD_STYLE;
	public static final ModConfigSpec.EnumValue<Anchor> HUD_ANCHOR;
	public static final ModConfigSpec.BooleanValue HUD_SPLIT;
	public static final ModConfigSpec.IntValue HUD_OFFSET_X, HUD_OFFSET_Y;
	public static final ModConfigSpec.DoubleValue HUD_SCALE, HUD_OPACITY, TITLE_SIZE;
	public static final ModConfigSpec.BooleanValue HUD_LABEL, HUD_KEYBINDS, HUD_EFFECTS;
	public static final ModConfigSpec.EnumValue<CooldownText> COOLDOWN_TEXT;
	public static final ModConfigSpec.ConfigValue<String> HUD_COLOR;
	public static final ModConfigSpec.EnumValue<Palette> PALETTE;
	public static final ModConfigSpec.BooleanValue CROSSHAIR_PIPS;
	public static final ModConfigSpec.EnumValue<BarPlace> CHARGE_BAR;
	public static final ModConfigSpec.IntValue CHARGE_OFFSET_X, CHARGE_OFFSET_Y;
	public static final ModConfigSpec.DoubleValue CHARGE_SCALE;
	public static final ModConfigSpec.EnumValue<ManaBarPlace> MANA_BAR;
	public static final ModConfigSpec.IntValue MANA_OFFSET_X, MANA_OFFSET_Y;
	public static final ModConfigSpec.DoubleValue MANA_SCALE;
	/** The Ironbound's shards (5.95.0): where, which way the tips point, side by side or stacked. */
	public static final ModConfigSpec.EnumValue<ManaBarPlace> SHARD_BAR;
	public static final ModConfigSpec.EnumValue<ShardTip> SHARD_TIP;
	public static final ModConfigSpec.EnumValue<ShardLine> SHARD_LINE;
	public static final ModConfigSpec.IntValue SHARD_OFFSET_X, SHARD_OFFSET_Y;
	public static final ModConfigSpec.DoubleValue SHARD_SCALE;
	public static final ModConfigSpec.BooleanValue SPEED_BAR, SKATE_VIEW;
	public static final ModConfigSpec.IntValue SPEED_OFFSET_X, SPEED_OFFSET_Y;
	public static final ModConfigSpec.DoubleValue SPEED_SCALE;
	public static final ModConfigSpec.BooleanValue HEAT_BAR, KNIFE_MARKERS, SPORE_MARKERS, BOMB_MARKER;
	public static final ModConfigSpec.IntValue HEAT_OFFSET_X, HEAT_OFFSET_Y;
	public static final ModConfigSpec.DoubleValue HEAT_SCALE;
	public static final ModConfigSpec.BooleanValue ARMY_BADGE;
	public static final ModConfigSpec.IntValue ARMY_OFFSET_X, ARMY_OFFSET_Y;
	/** The style meter (5.93.0). */
	public static final ModConfigSpec.BooleanValue STYLE_METER;
	public static final ModConfigSpec.IntValue STYLE_OFFSET_X, STYLE_OFFSET_Y;
	public static final ModConfigSpec.DoubleValue STYLE_SCALE;
	public static final ModConfigSpec.IntValue HUD_FADE_IDLE;
	public static final ModConfigSpec.BooleanValue MASTERY_LINE, TRIAL_HUD;

	// feedback
	public static final ModConfigSpec.BooleanValue HIT_CONFIRM, DAMAGE_NUMBERS, STUNT_POPUPS, POINTS_TOAST, ROLL_REEL, STATUS_OVERLAYS, SPELL_MARKS, KEYBIND_WARNING;
	public static final ModConfigSpec.DoubleValue OVERLAY_STRENGTH, CAMERA_SHAKE, DRAGON_TRANSPARENCY;
	public static final ModConfigSpec.BooleanValue DRAGON_SHADER_SUPPORT, DRAGON_HIDE_FIRST_PERSON;
	public static final ModConfigSpec.BooleanValue FOV_KICK, REDUCED_MOTION;
	public static final ModConfigSpec.EnumValue<Shimmer> AURA_SHIMMER;
	public static final ModConfigSpec.EnumValue<IdleBreathing> IDLE_BREATHING;
	public static final ModConfigSpec.EnumValue<EffectLevel> EFFECT_LEVEL;
	public static final ModConfigSpec.EnumValue<ImpactFrames> IMPACT_FRAMES;
	public static final ModConfigSpec.EnumValue<ImpactColor> IMPACT_FRAME_COLOR;
	public static final ModConfigSpec.ConfigValue<String> IMPACT_FRAME_RGB;
	public static final String DEFAULT_IMPACT_FRAME_RGB = "#FF3B30";
	public static final ModConfigSpec.EnumValue<ArenaMessages> ARENA_MESSAGES;
	public static final ModConfigSpec.DoubleValue SHIMMER_DENSITY, DAMAGE_NUMBER_SIZE, DAMAGE_NUMBER_TIME, FLASH_INTENSITY, IMPACT_FEEL;
	public static final ModConfigSpec.BooleanValue HELD_SHAKE, REWORKED_ICONS, KILL_FLOURISH, DEATH_RECAP, SHADER_HAND_LIGHT;
	/** Chronomancer (5.78.0): the Time Skip screen (tint, strain glitch), afterimages of Time Skippers, muffled world sounds in your Time Skip. */
	public static final ModConfigSpec.BooleanValue TIME_SKIP_SCREEN, CHRONO_AFTERIMAGES, CHRONO_AFTERIMAGES_FIRST_PERSON, TIME_SKIP_MUFFLE;
	/** Warden (5.79.0): your swimming view after a Rune Boulder hit (blur, sway, dark rim); the stone rim of your own Slateskin. */
	public static final ModConfigSpec.BooleanValue WARDEN_DAZE, SLATESKIN_SCREEN;
	/** Black Mage (5.81.0): the dark rim of your own Ghost (No-clip); the Corruption veins on the screen and the curse flashes. */
	public static final ModConfigSpec.BooleanValue BLACK_GHOST_SCREEN, CORRUPTION_SCREEN, ELEMENT_RUNES, ELEMENT_TOME_HELD,
			ELEMENT_TOME_ORBIT_FIRST_PERSON;
	/** 5.76 W-list: cast buffer (W4), auto performance (W6), party HUD (W1), combo prompt (W2), duel cards (W3), weekly recap (W8). */
	/** QoL release A (5.85.0): the crosshair turns red over an enemy a ready ability locks onto; a ground preview of a charged cast while you hold it. */
	public static final ModConfigSpec.BooleanValue AIM_HINT, AIM_PREVIEW;
	/** The on-target crosshair's colour and how strongly it covers the vanilla crosshair (10-100 %), set in /crosshair. */
	public static final ModConfigSpec.ConfigValue<String> AIM_HINT_RGB;
	public static final ModConfigSpec.IntValue AIM_HINT_STRENGTH;
	/** 5.85.1: crosshair style (0 vanilla, see CrosshairStyles), how far the colour reacts, what it ignores. */
	public static final ModConfigSpec.IntValue AIM_HINT_STYLE, AIM_HINT_RANGE;
	public static final ModConfigSpec.BooleanValue AIM_IGNORE_PLAYERS, AIM_IGNORE_FRIENDLY;
	public static final ModConfigSpec.ConfigValue<String> AIM_IGNORED_MOBS;

	/** The ignore list of the on-target crosshair as entity ids ("minecraft:pig"). */
	public static java.util.Set<String> aimIgnoredMobs() {
		java.util.Set<String> out = new java.util.LinkedHashSet<>();
		for (String t : AIM_IGNORED_MOBS.get().split(",")) if (!t.isBlank()) out.add(t.trim());
		return out;
	}

	public static void setAimIgnoredMobs(java.util.Collection<String> ids) {
		AIM_IGNORED_MOBS.set(String.join(",", ids));
	}
	public static final String DEFAULT_AIM_HINT_RGB = "#FF2626";
	public static final int DEFAULT_AIM_HINT_STRENGTH = 60;

	/** The on-target crosshair colour as 0xRRGGBB (bad text = the default red). */
	public static int aimHintRgb() {
		try {
			return Integer.parseInt(AIM_HINT_RGB.get().substring(1), 16) & 0xFFFFFF;
		} catch (RuntimeException e) {
			return Integer.parseInt(DEFAULT_AIM_HINT_RGB.substring(1), 16);
		}
	}
	public static final ModConfigSpec.BooleanValue CAST_BUFFER, SHARD_SCROLL, AUTO_PERFORMANCE, PARTY_HUD, COMBO_PROMPT, DUEL_CARDS, WEEKLY_RECAP;
	public static final ModConfigSpec.ConfigValue<String> SHADER_STAFF_RGB, SHADER_HEALER_RGB, SHADER_CHRONO_RGB, SHADER_WARDEN_RGB, SHADER_BLACK_RGB, STAFF_LIGHT_HISTORY;
	public static final ModConfigSpec.IntValue SHADER_STAFF_BRIGHTNESS, STAFF_BLOCK_LIGHT;

	/** Default staff light colours (the crystal colours): Apprentice azure, Healer lime. */
	public static final String DEFAULT_STAFF_RGB = "#72BAFF", DEFAULT_HEALER_RGB = "#DBFF70", DEFAULT_CHRONO_RGB = "#FFB347", DEFAULT_WARDEN_RGB = "#5FD4C8", DEFAULT_BLACK_RGB = "#A03CFF";

	/** The colour setting of a staff look (Mage.staffLook: 0 Apprentice, 2 Healer, 3 Chronomancer, 4 Warden's whip, 5 Black Mage). */
	public static ModConfigSpec.ConfigValue<String> staffRgbValue(int look) {
		return look == 2 ? SHADER_HEALER_RGB : look == 3 ? SHADER_CHRONO_RGB : look == 4 ? SHADER_WARDEN_RGB : look == 5 ? SHADER_BLACK_RGB : SHADER_STAFF_RGB;
	}

	public static String defaultStaffRgb(int look) {
		return look == 2 ? DEFAULT_HEALER_RGB : look == 3 ? DEFAULT_CHRONO_RGB : look == 4 ? DEFAULT_WARDEN_RGB : look == 5 ? DEFAULT_BLACK_RGB : DEFAULT_STAFF_RGB;
	}

	/** The staff light colour of a staff look as 0xRRGGBB (bad text = the default). */
	public static int staffRgb(int look) {
		if (look == 104) look = 4; // Mage.WHIP_OUT: the Warden's whip with its lash out
		String hex = staffRgbValue(look).get();
		try {
			return Integer.parseInt(hex.substring(1), 16) & 0xFFFFFF;
		} catch (RuntimeException e) {
			return Integer.parseInt(defaultStaffRgb(look).substring(1), 16);
		}
	}

	/** The last colours picked in /stafflight, newest first (at most 5). */
	public static java.util.List<Integer> lightHistory() {
		java.util.List<Integer> out = new java.util.ArrayList<>();
		for (String t : STAFF_LIGHT_HISTORY.get().split(",")) {
			try {
				out.add(Integer.parseInt(t.trim().substring(1), 16) & 0xFFFFFF);
			} catch (RuntimeException ignored) {
			}
		}
		return out;
	}

	public static void pushLightHistory(int rgb) {
		rgb &= 0xFFFFFF;
		java.util.List<Integer> h = lightHistory();
		h.remove((Integer) rgb);
		h.add(0, rgb);
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < Math.min(5, h.size()); i++) sb.append(i > 0 ? "," : "").append(hex(h.get(i)));
		STAFF_LIGHT_HISTORY.set(sb.toString());
	}

	public static String hex(int rgb) {
		return String.format("#%06X", rgb & 0xFFFFFF);
	}

	// sound
	public static final ModConfigSpec.DoubleValue ABILITY_VOLUME, KILL_BELL_VOLUME;
	public static final ModConfigSpec.BooleanValue READY_CHIME, SLOT_CHIMES, NOT_READY_SOUND, CHARGE_HUMS, ALMOST_READY_TICK, HIT_SOUND, RIFT_MUSIC;

	/** Which ability animations (arm poses and gestures) this client shows. */
	public enum AnimationMode {
		/** everything, your own arms in first person too */
		ALL,
		/** other players, and yourself in third person - in first person you keep your normal hand */
		NO_FIRST_PERSON,
		/** none at all */
		OFF
	}

	/** How arena announcements (round won, wave cleared, knocked out...) appear. */
	public enum ArenaMessages {
		/** a short title in the middle of the screen */
		TITLE,
		/** a line in chat (countdowns go to the action bar) */
		CHAT
	}

	/** Where the ability panel sits before its offset is added. */
	public enum Anchor {
		/** left of the hotbar (and right of it for a handheld's panel), as always */
		HOTBAR, TOP_LEFT, TOP_CENTER, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT
	}

	/** How the ability HUD looks (5.66.0). */
	public enum HudStyle {
		/** the Legacy HUD: the framed panel with the aura's name, as before 5.66.0 */
		LEGACY,
		/** no frame or label: floating icons that move, a living mana bar, chain glow, charge ring */
		CLEAN
	}

	public static boolean clean() {
		return HUD_STYLE.get() == HudStyle.CLEAN;
	}

	public enum CooldownText {
		/** 12, then 4.5 under ten seconds */
		DECIMAL,
		/** whole seconds only */
		SECONDS,
		/** no numbers, just the sweep */
		OFF
	}

	/** Colors the HUD uses for each aura. */
	public enum Palette {
		/** the aura's own colors */
		OFF,
		/** red-green safe (deuteranopia / protanopia): no red-against-green pairs */
		RED_GREEN,
		/** blue-yellow safe (tritanopia) */
		BLUE_YELLOW,
		/** strong, bright colors on a near-black panel */
		HIGH_CONTRAST
	}

	/** The Mage's mana bar (5.62.1). */
	public enum ManaBarPlace {
		/** standing up at the left screen edge, a little below the middle */
		LEFT,
		/** standing up at the right screen edge */
		RIGHT,
		/** lying across the top of the hotbar, above the hearts */
		HOTBAR,
		/** no bar (the ability slots still show when a spell is too dear) */
		OFF
	}

	/** Which way the tips of the Ironbound's shards point on the HUD. */
	public enum ShardTip {
		UP, RIGHT, DOWN, LEFT;

		public boolean upright() {
			return this == UP || this == DOWN;
		}
	}

	/** How they line up: side by side, or one above the other. */
	public enum ShardLine {
		ROW, COLUMN
	}

	public enum BarPlace {
		/** middle of the left screen edge, as always */
		LEFT,
		/** middle of the right screen edge */
		RIGHT,
		/** a short bar right under the crosshair */
		CROSSHAIR
	}

	/** The frozen black-and-white picture on the biggest moments (client/ImpactFrame). */
	public enum ImpactFrames {
		OFF,
		/** less than half as strong */
		SOFT,
		FULL
	}

	/** The colour of an impact frame's second picture. */
	public enum ImpactColor {
		/** the colour of the aura (or the ability) it comes from */
		AURA,
		/** black and white only */
		MONOCHROME,
		/** impactFrameRgb, picked in /impactcolor */
		CUSTOM
	}

	/** impactFrameRgb as 0xRRGGBB (bad text = the default). */
	public static int impactFrameRgb() {
		try {
			return Integer.parseInt(IMPACT_FRAME_RGB.get().substring(1), 16) & 0xFFFFFF;
		} catch (RuntimeException e) {
			return Integer.parseInt(DEFAULT_IMPACT_FRAME_RGB.substring(1), 16);
		}
	}

	/** What an impact frame of {@code own} colour is drawn in. */
	public static int impactTint(int own) {
		return switch (IMPACT_FRAME_COLOR.get()) {
			case AURA -> own;
			case MONOCHROME -> 0xFFFFFF;
			case CUSTOM -> impactFrameRgb();
		};
	}

	/** One switch for weaker computers: how much of the server's particle effects and the mod's own extras you see. */
	public enum EffectLevel {
		/** everything, as always */
		FULL(1.0f),
		/** about half of the server's particles, half the shimmer */
		REDUCED(0.5f),
		/** a sixth of the server's particles, no shimmer and no sprint trails */
		MINIMAL(0.15f);

		/** the share of server-sent particle packets that are drawn */
		public final float keep;

		EffectLevel(float keep) {
			this.keep = keep;
		}
	}

	/** Idle aura breathing (5.75): nothing, the shimmer swelling only, or the shimmer plus a small chest and shoulder rise (Mastery III+). */
	public enum IdleBreathing {
		OFF,
		PARTICLES,
		FULL
	}

	public enum Shimmer {
		OFF,
		/** other players only */
		OTHERS,
		/** other players, and yourself in third person */
		ALL
	}

	static {
		ModConfigSpec.Builder b = new ModConfigSpec.Builder();
		b.comment("The ability panel and the crosshair marks. /aurahud opens a screen to drag them around, try presets and watch a live preview.")
				.translation("aurapoints.configuration.hud").push("hud");
		HUD_STYLE = b.comment("How the ability HUD looks: CLEAN (floating icons, living mana bar, chain glow, charge ring) or LEGACY (the Legacy HUD: framed panel with the aura's name).")
				.translation("aurapoints.configuration.hudStyle")
				.defineEnum("style", HudStyle.CLEAN);
		HUD_ANCHOR = b
				.comment("Where the ability panel sits: HOTBAR (next to the hotbar), or a screen corner / the top middle.")
				.translation("aurapoints.configuration.hudAnchor")
				.defineEnum("anchor", Anchor.HOTBAR);
		HUD_SPLIT = b.comment("With the panel at the HOTBAR: split the ability slots evenly, half left of the hotbar and half right of it.")
				.translation("aurapoints.configuration.hudSplit")
				.define("splitPanel", false);
		HUD_OFFSET_X = b.comment("Moves the panel right (negative: left), in GUI pixels.")
				.translation("aurapoints.configuration.hudOffsetX")
				.defineInRange("offsetX", 0, -4000, 4000);
		HUD_OFFSET_Y = b.comment("Moves the panel down (negative: up), in GUI pixels.")
				.translation("aurapoints.configuration.hudOffsetY")
				.defineInRange("offsetY", 0, -4000, 4000);
		HUD_SCALE = b.comment("Size of the panel (1.0 = normal).")
				.translation("aurapoints.configuration.hudScale")
				.defineInRange("scale", 1.0, 0.5, 2.0);
		HUD_OPACITY = b.comment("How see-through the panel is (1.0 = solid).")
				.translation("aurapoints.configuration.hudOpacity")
				.defineInRange("opacity", 1.0, 0.2, 1.0);
		HUD_FADE_IDLE = b.comment("Fade the ability panel out after this many seconds with nothing cooling down, charging or short of mana (0 = always shown).",
						"It comes back the moment anything happens.")
				.translation("aurapoints.configuration.hudFadeIdle")
				.defineInRange("fadeWhenIdle", 0, 0, 60);
		STYLE_METER = b.comment("A rank word in the top right corner that climbs while you fight (Spark up to Aurakill), with your combo under it. Only for show. Off: just the hit streak over the ability slots.")
				.translation("aurapoints.configuration.styleMeter")
				.define("styleMeter", true);
		STYLE_OFFSET_X = b.comment("Moves the style meter right (negative: left), in GUI pixels.")
				.translation("aurapoints.configuration.styleOffsetX")
				.defineInRange("styleOffsetX", 0, -4000, 4000);
		STYLE_OFFSET_Y = b.comment("Moves the style meter down (negative: up), in GUI pixels.")
				.translation("aurapoints.configuration.styleOffsetY")
				.defineInRange("styleOffsetY", 0, -4000, 4000);
		STYLE_SCALE = b.comment("Size of the style meter (1.0 = normal).")
				.translation("aurapoints.configuration.styleScale")
				.defineInRange("styleScale", 1.0, 0.5, 2.0);
		MASTERY_LINE = b.comment("A thin line under the ability slots shows how far your aura's Mastery is to the next level; on a level-up the slots flash and a chord plays.")
				.translation("aurapoints.configuration.masteryLine")
				.define("masteryLine", true);
		TRIAL_HUD = b.comment("In a rift trial, a small panel under the boss bar shows your strikes, the Rings timer, the stages and your role (Seer, Walker, the bells you hear).")
				.translation("aurapoints.configuration.trialHud")
				.define("trialHud", true);
		PARTY_HUD = b.comment("Small frames for your FTB party members on the left edge of the screen: aura colour, health and a dot when their Ultimate is ready.")
				.translation("aurapoints.configuration.partyHud")
				.define("partyHud", true);
		COMBO_PROMPT = b.comment("When an ally's combo zone is near and one of your abilities can set it off, that ability's slot shows a small combo mark.")
				.translation("aurapoints.configuration.comboPrompt")
				.define("comboPrompt", true);
		WEEKLY_RECAP = b.comment("On your first login of a new week (Monday 00:00 server time), a card shows what you did last week.")
				.translation("aurapoints.configuration.weeklyRecap")
				.define("weeklyRecap", true);
		HUD_LABEL = b.comment("Show the aura's name above the panel.")
				.translation("aurapoints.configuration.hudLabel")
				.define("label", true);
		HUD_KEYBINDS = b.comment("Show the key for each ability in its corner.")
				.translation("aurapoints.configuration.hudKeybinds")
				.define("keybinds", true);
		COOLDOWN_TEXT = b.comment("Numbers on cooling-down slots: DECIMAL (4.5 under ten seconds), SECONDS, or OFF.")
				.translation("aurapoints.configuration.cooldownText")
				.defineEnum("cooldownText", CooldownText.DECIMAL);
		HUD_EFFECTS = b.comment("Little aura effects on the panel's frame (embers, ripples, sparks...).")
				.translation("aurapoints.configuration.hudEffects")
				.define("frameEffects", true);
		HUD_COLOR = b.comment("Panel color as #RRGGBB, or empty for your aura's color.")
				.translation("aurapoints.configuration.hudColor")
				.define("color", "", o -> o instanceof String s && (s.isEmpty() || s.matches("#?[0-9a-fA-F]{6}")));
		CROSSHAIR_PIPS = b.comment("Tiny cooldown dots around the crosshair, one per ability.")
				.translation("aurapoints.configuration.crosshairPips")
				.define("crosshairPips", true);
		b.pop();

		b.comment("The Arcane mana bar and the charge bar (Fire Bending, Air Bending, Chidori...). Both can be dragged in /aurahud.")
				.translation("aurapoints.configuration.bars").push("bars");
		MANA_BAR = b.comment("Arcane: where the mana bar goes: LEFT or RIGHT screen edge, HOTBAR (above the hearts), or OFF.")
				.translation("aurapoints.configuration.manaBar")
				.defineEnum("manaBar", ManaBarPlace.LEFT);
		MANA_OFFSET_X = b.comment("Moves the mana bar right (negative: left), in GUI pixels.")
				.translation("aurapoints.configuration.manaOffsetX")
				.defineInRange("manaOffsetX", 0, -4000, 4000);
		MANA_OFFSET_Y = b.comment("Moves the mana bar down (negative: up), in GUI pixels.")
				.translation("aurapoints.configuration.manaOffsetY")
				.defineInRange("manaOffsetY", 0, -4000, 4000);
		MANA_SCALE = b.comment("Size of the mana bar (1.0 = normal).")
				.translation("aurapoints.configuration.manaScale")
				.defineInRange("manaScale", 1.0, 0.5, 2.0);
		SHARD_BAR = b.comment("Ironbound: where your shards show: LEFT or RIGHT screen edge, HOTBAR (above the hearts), or OFF.")
				.translation("aurapoints.configuration.shardBar")
				.defineEnum("shardBar", ManaBarPlace.LEFT);
		SHARD_TIP = b.comment("Ironbound: which way the shards point: UP, RIGHT, DOWN or LEFT.")
				.translation("aurapoints.configuration.shardTip")
				.defineEnum("shardTip", ShardTip.UP);
		SHARD_LINE = b.comment("Ironbound: the shards side by side (ROW) or one above the other (COLUMN).")
				.translation("aurapoints.configuration.shardLine")
				.defineEnum("shardLine", ShardLine.ROW);
		SHARD_OFFSET_X = b.comment("Moves the shards right (negative: left), in GUI pixels.")
				.translation("aurapoints.configuration.shardOffsetX")
				.defineInRange("shardOffsetX", 0, -4000, 4000);
		SHARD_OFFSET_Y = b.comment("Moves the shards down (negative: up), in GUI pixels.")
				.translation("aurapoints.configuration.shardOffsetY")
				.defineInRange("shardOffsetY", 0, -4000, 4000);
		SHARD_SCALE = b.comment("Size of the shards (1.0 = normal).")
				.translation("aurapoints.configuration.shardScale")
				.defineInRange("shardScale", 1.0, 0.5, 2.0);
		SPEED_BAR = b.comment("Skater: the arc under the crosshair that shows how fast you skate.")
				.translation("aurapoints.configuration.speedBar")
				.define("speedBar", true);
		SKATE_VIEW = b.comment("Skater, first person: see your own arms, legs and skates while you skate.")
				.translation("aurapoints.configuration.skateView")
				.define("skateView", true);
		SPEED_OFFSET_X = b.comment("Moves the speed bar right (negative: left), in GUI pixels.")
				.translation("aurapoints.configuration.speedOffsetX")
				.defineInRange("speedOffsetX", 0, -4000, 4000);
		SPEED_OFFSET_Y = b.comment("Moves the speed bar down (negative: up), in GUI pixels.")
				.translation("aurapoints.configuration.speedOffsetY")
				.defineInRange("speedOffsetY", 0, -4000, 4000);
		SPEED_SCALE = b.comment("Size of the speed bar (1.0 = normal).")
				.translation("aurapoints.configuration.speedScale")
				.defineInRange("speedScale", 1.0, 0.5, 2.0);
		HEAT_BAR = b.comment("Incandescent: the upright bar at the left edge that shows how hot you run.")
				.translation("aurapoints.configuration.heatBar")
				.define("heatBar", true);
		KNIFE_MARKERS = b.comment("Flash: a mark at each of your knives, through walls too. The bright one is where Flash takes you.")
				.translation("aurapoints.configuration.knifeMarkers")
				.define("knifeMarkers", true);
		SPORE_MARKERS = b.comment("Spore: the stage of the infection above everyone you infected, and a mark at each of your mushrooms, through walls too. The bright one is where Root Network takes you.")
				.translation("aurapoints.configuration.sporeMarkers")
				.define("sporeMarkers", true);
		BOMB_MARKER = b.comment("Trigger: a sign at your primed bomb, seen through walls, with how far away it is.")
				.translation("aurapoints.configuration.bombMarker")
				.define("bombMarker", true);
		HEAT_OFFSET_X = b.comment("Moves the heat bar right (negative: left), in GUI pixels.")
				.translation("aurapoints.configuration.heatOffsetX")
				.defineInRange("heatOffsetX", 0, -4000, 4000);
		HEAT_OFFSET_Y = b.comment("Moves the heat bar down (negative: up), in GUI pixels.")
				.translation("aurapoints.configuration.heatOffsetY")
				.defineInRange("heatOffsetY", 0, -4000, 4000);
		HEAT_SCALE = b.comment("Size of the heat bar (1.0 = normal).")
				.translation("aurapoints.configuration.heatScale")
				.defineInRange("heatScale", 1.0, 0.5, 2.0);
		ARMY_BADGE = b.comment("Summoner: the army badge (your orders and how many minions are out), top right below the effect icons.")
				.translation("aurapoints.configuration.armyBadge")
				.define("armyBadge", true);
		ARMY_OFFSET_X = b.comment("Moves the army badge right (negative: left), in GUI pixels.")
				.translation("aurapoints.configuration.armyOffsetX")
				.defineInRange("armyOffsetX", 0, -4000, 4000);
		ARMY_OFFSET_Y = b.comment("Moves the army badge down (negative: up), in GUI pixels.")
				.translation("aurapoints.configuration.armyOffsetY")
				.defineInRange("armyOffsetY", 0, -4000, 4000);
		CHARGE_BAR = b.comment("Where the charge bar (Fire Bending, Air Bending, Chidori...) goes: LEFT, RIGHT or CROSSHAIR.")
				.translation("aurapoints.configuration.chargeBar")
				.defineEnum("chargeBar", BarPlace.LEFT);
		CHARGE_OFFSET_X = b.comment("Moves the charge bar right (negative: left), in GUI pixels.")
				.translation("aurapoints.configuration.chargeOffsetX")
				.defineInRange("chargeOffsetX", 0, -4000, 4000);
		CHARGE_OFFSET_Y = b.comment("Moves the charge bar down (negative: up), in GUI pixels.")
				.translation("aurapoints.configuration.chargeOffsetY")
				.defineInRange("chargeOffsetY", 0, -4000, 4000);
		CHARGE_SCALE = b.comment("Size of the charge bar (1.0 = normal).")
				.translation("aurapoints.configuration.chargeScale")
				.defineInRange("chargeScale", 1.0, 0.5, 2.0);
		b.pop();

		b.comment("What you see when you hit, kill, earn or pull off a stunt, and how announcements appear.")
				.translation("aurapoints.configuration.combat").push("combat");
		HIT_CONFIRM = b.comment("A mark on the crosshair when one of your abilities hits (bigger on a kill).")
				.translation("aurapoints.configuration.hitConfirm")
				.define("hitConfirm", true);
		DAMAGE_NUMBERS = b.comment("Floating damage numbers over what you hit: one colour for players, another for everything else.")
				.translation("aurapoints.configuration.damageNumbers")
				.define("damageNumbers", true);
		DAMAGE_NUMBER_SIZE = b.comment("Size of the floating damage numbers (1.0 = normal).")
				.translation("aurapoints.configuration.damageNumberSize")
				.defineInRange("damageNumberSize", 1.0, 0.5, 2.0);
		DAMAGE_NUMBER_TIME = b.comment("How long each damage number floats, in seconds.")
				.translation("aurapoints.configuration.damageNumberTime")
				.defineInRange("damageNumberTime", 1.0, 0.5, 3.0);
		IMPACT_FEEL = b.comment("How hard your hits feel: a camera kick and zoom punch sized by the damage, a short hit-stop on big hits,",
						"the hand recoiling on your casts and a dust ring where a hit lands on the ground. 0 = off.",
						"Camera shake, zoom punch and reduced motion still apply on top.")
				.translation("aurapoints.configuration.impactFeel")
				.defineInRange("impactFeel", 1.0, 0.0, 2.0);
		IMPACT_FRAMES = b.comment("Impact frames: on an Ultimate's peak, a very heavy hit or a finishing blow the picture stands still for a moment, black and white,",
						"then in your aura's colour. OFF, SOFT or FULL. Only the picture stands, the game runs on. Reduced motion turns it off, flash intensity weakens it.")
				.translation("aurapoints.configuration.impactFrames")
				.defineEnum("impactFrames", ImpactFrames.FULL);
		IMPACT_FRAME_COLOR = b.comment("The colour of an impact frame's second picture: AURA = the aura's own, MONOCHROME = black and white only, CUSTOM = impactFrameRgb.")
				.translation("aurapoints.configuration.impactFrameColor")
				.defineEnum("impactFrameColor", ImpactColor.AURA);
		IMPACT_FRAME_RGB = b.comment("The colour for impactFrameColor = CUSTOM, as #RRGGBB. Pick it in /impactcolor.")
				.translation("aurapoints.configuration.impactFrameRgb")
				.define("impactFrameRgb", DEFAULT_IMPACT_FRAME_RGB, o -> o instanceof String t && t.matches("#[0-9A-Fa-f]{6}"));
		KILL_FLOURISH = b.comment("A short flourish on a player kill, on a mob kill in a kill chain (3 kills in 6 seconds) and on the last mob of a wave:",
						"the view narrows for a moment, the screen edges turn grey and the big kill bell rings. Reduced motion keeps only the bell.")
				.translation("aurapoints.configuration.killFlourish")
				.define("killFlourish", true);
		DEATH_RECAP = b.comment("After you die, a card on the death screen shows what hit you in your last ten seconds.")
				.translation("aurapoints.configuration.deathRecap")
				.define("deathRecap", true);
		AIM_HINT = b.comment("The crosshair takes a colour (red by default) when it is on a mob or player in range. What it reacts to, its style and colour: /crosshair.")
				.translation("aurapoints.configuration.aimHint")
				.define("aimHint", true);
		AIM_PREVIEW = b.comment("While you hold a key for a charged cast, a ring on the ground (only you see it) shows where it lands and how big it is.")
				.translation("aurapoints.configuration.aimPreview")
				.define("aimPreview", true);
		AIM_HINT_RGB = b.comment("The colour the crosshair takes on a target (aimHint), as #RRGGBB. Pick it in /crosshair.")
				.translation("aurapoints.configuration.aimHintRgb")
				.define("aimHintRgb", DEFAULT_AIM_HINT_RGB, o -> o instanceof String t && t.matches("#[0-9A-Fa-f]{6}"));
		AIM_HINT_STRENGTH = b.comment("How strongly that colour covers the normal crosshair, 10-100 (100 = solid colour, lower lets the vanilla crosshair show through).")
				.translation("aurapoints.configuration.aimHintStrength")
				.defineInRange("aimHintStrength", DEFAULT_AIM_HINT_STRENGTH, 10, 100);
		AIM_HINT_STYLE = b.comment("Crosshair style: 0 vanilla, 1 dot, 2 small cross, 3 cross with a gap, 4 circle, 5 corners.")
				.translation("aurapoints.configuration.aimHintStyle")
				.defineInRange("aimHintStyle", 0, 0, 5);
		AIM_HINT_RANGE = b.comment("How far away (blocks) a mob or player still colours the crosshair.")
				.translation("aurapoints.configuration.aimHintRange")
				.defineInRange("aimHintRange", 32, 4, 64);
		AIM_IGNORE_PLAYERS = b.comment("The crosshair colour ignores players.")
				.translation("aurapoints.configuration.aimIgnorePlayers")
				.define("aimIgnorePlayers", false);
		AIM_IGNORE_FRIENDLY = b.comment("The crosshair colour ignores friendly mobs (everything that is not a monster: animals, villagers, golems...).")
				.translation("aurapoints.configuration.aimIgnoreFriendly")
				.define("aimIgnoreFriendly", false);
		AIM_IGNORED_MOBS = b.comment("Mobs the crosshair colour never reacts to, as entity ids split by commas (minecraft:pig,minecraft:cow). Easier in /crosshair > Filters.")
				.translation("aurapoints.configuration.aimIgnoredMobs")
				.define("aimIgnoredMobs", "", o -> o instanceof String);
		CAST_BUFFER = b.comment("An ability key pressed in the last 0.2 seconds of its cooldown is held and cast the moment it is ready.")
				.translation("aurapoints.configuration.castBuffer")
				.define("castBuffer", true);
		SHARD_SCROLL = b.comment("Ironbound: sneak and scroll to choose one of your shards, let go of sneak to take it into your hand.")
				.translation("aurapoints.configuration.shardScroll")
				.define("shardScroll", true);
		DUEL_CARDS = b.comment("Duels: a banner of both auras clashing at the start, and a card with damage, chains and reactions at the end.")
				.translation("aurapoints.configuration.duelCards")
				.define("duelCards", true);
		SHADER_HAND_LIGHT = b.comment("With a shader pack (Iris), the pack lights the staff from your hand instead of the mod's moving light block.",
						"The mod adds the staff to the pack's light list at runtime. Some packs may flash or show no light: then turn this off.")
				.translation("aurapoints.configuration.shaderStaffLight")
				.define("shaderStaffLight", true);
		SHADER_STAFF_RGB = b.comment("The light colour of the Apprentice Staff under a shader pack, as #RRGGBB. Easier: /stafflight.",
						"YOUR SHADER PACK MUST SUPPORT IT: packs with coloured lights (Photon) only know a fixed list of light colours, so your colour",
						"snaps to the nearest one; packs that read the held light colour (some others) use it exactly.")
				.translation("aurapoints.configuration.shaderStaffRgb")
				.define("shaderStaffRgb", DEFAULT_STAFF_RGB, o -> o instanceof String t && t.matches("#[0-9A-Fa-f]{6}"));
		SHADER_HEALER_RGB = b.comment("The same for the Healer Staff (the Arcane Healer branch). Needs a shader pack that supports it, see above.")
				.translation("aurapoints.configuration.shaderHealerRgb")
				.define("shaderHealerRgb", DEFAULT_HEALER_RGB, o -> o instanceof String t && t.matches("#[0-9A-Fa-f]{6}"));
		SHADER_CHRONO_RGB = b.comment("The same for the Chronomancer's staff (the Arcane Chronomancer branch). Needs a shader pack that supports it, see above.")
				.translation("aurapoints.configuration.shaderChronoRgb")
				.define("shaderChronoRgb", DEFAULT_CHRONO_RGB, o -> o instanceof String t && t.matches("#[0-9A-Fa-f]{6}"));
		SHADER_WARDEN_RGB = b.comment("The same for the Warden's rune whip (the Arcane Warden branch). Needs a shader pack that supports it, see above.")
				.translation("aurapoints.configuration.shaderWardenRgb")
				.define("shaderWardenRgb", DEFAULT_WARDEN_RGB, o -> o instanceof String t && t.matches("#[0-9A-Fa-f]{6}"));
		SHADER_BLACK_RGB = b.comment("The same for the Black Mage's staff (the Arcane Black Mage branch). Needs a shader pack that supports it, see above.")
				.translation("aurapoints.configuration.shaderBlackRgb")
				.define("shaderBlackRgb", DEFAULT_BLACK_RGB, o -> o instanceof String t && t.matches("#[0-9A-Fa-f]{6}"));
		STAFF_LIGHT_HISTORY = b.comment("The colours you picked last in /stafflight (newest first). Edited by the menu.")
				.translation("aurapoints.configuration.staffLightHistory")
				.define("staffLightHistory", "#72BAFF,#DBFF70,#FFFFFF,#FF914C,#BF70FF", o -> o instanceof String t && t.length() < 80);
		SHADER_STAFF_BRIGHTNESS = b.comment("How bright the shader pack's light from the staff is (1-15). Packs that read the held light level use it",
						"directly; Photon only has strong, medium and weak for white and gold, so it picks one of them.")
				.translation("aurapoints.configuration.shaderStaffBrightness")
				.defineInRange("shaderStaffBrightness", 14, 1, 15);
		STAFF_BLOCK_LIGHT = b.comment("The staff's light without a shader pack (the normal light block): -1 = the server's setting, 0 = off, 1-15 = level (never above the server's setting).",
						"The light is a block at your head, so everyone near you sees this level.")
				.translation("aurapoints.configuration.staffBlockLight")
				.defineInRange("staffBlockLight", -1, -1, 15);
		STUNT_POPUPS = b.comment("Show a stunt's name on screen when you pull one off.")
				.translation("aurapoints.configuration.stuntPopups")
				.define("stuntPopups", true);
		POINTS_TOAST = b.comment("A toast in the corner when you earn Aura points.")
				.translation("aurapoints.configuration.pointsToast")
				.define("pointsToast", true);
		ROLL_REEL = b.comment("The spinning reel on screen while an Elementalist tome rolls a spell.")
				.translation("aurapoints.configuration.rollReel")
				.define("rollReel", true);
		TITLE_SIZE = b.comment("Size of the mod's titles (1.0 = the same share of the screen on every GUI scale). They never get wider than the screen.")
				.translation("aurapoints.configuration.titleSize")
				.defineInRange("titleSize", 1.0, 0.25, 4.0);
		ARENA_MESSAGES = b.comment("How arena announcements (countdowns, round won, wave cleared, knocked out...) appear:",
						"TITLE (short, in the middle of the screen) or CHAT (a chat line; countdowns go to the action bar).")
				.translation("aurapoints.configuration.arenaMessages")
				.defineEnum("arenaMessages", ArenaMessages.TITLE);
		KEYBIND_WARNING = b.comment("A hint in chat when one of the mod's keys you need (your aura's ability keys, the Ultimate once awakened, the Item keys for datapack items) is unbound or shares its key with something else.")
				.translation("aurapoints.configuration.keybindWarning")
				.define("keybindWarning", true);
		b.pop();

		b.comment("Ability animations, particles, trails and how much your computer has to draw.")
				.translation("aurapoints.configuration.effects").push("effects");
		ANIMATIONS = b
				.comment("Ability animations (arm poses and gestures):",
						"ALL - everything, your own arms in first person too;",
						"NO_FIRST_PERSON - other players and yourself in third person, your normal hand in first person;",
						"OFF - no ability animations at all.")
				.translation("aurapoints.configuration.animations")
				.defineEnum("animations", AnimationMode.ALL);
		FULL_BODY = b
				.comment("Ability animations move the whole body too (leaning, twisting, stances), not just the arms.")
				.translation("aurapoints.configuration.fullBodyAnimations")
				.define("fullBodyAnimations", true);
		SHOW_IDLE_ANIMATIONS = b
				.comment("Players who stand still for a while do little idle animations for their aura (a Fire player doodling with flame, ...).",
						"Off: you never see anyone's idles.")
				.translation("aurapoints.configuration.idleAnimations")
				.define("idleAnimations", true);
		IDLE_FIRST_PERSON = b
				.comment("See your own idle animations' hands in first person.")
				.translation("aurapoints.configuration.idleFirstPerson")
				.define("idleFirstPerson", true);
		REWORKED_ICONS = b.comment("Aura Book and Balance Tome: show the mod's own drawn icons (a flame for Fire, a drop for Water, the abilities' HUD icons) instead of vanilla items.")
				.translation("aurapoints.configuration.reworkedIcons")
				.define("reworkedIcons", false);
		HELD_SHAKE = b.comment("Arms tremble while holding a charge (Fire Bending, Ice Spike, the Arcane orb...). Off: they hold still.")
				.translation("aurapoints.configuration.heldShake")
				.define("heldShake", true);
		EFFECT_LEVEL = b.comment("Visual effects for weaker computers: FULL, REDUCED (about half of the particles the server sends, half the shimmer)",
						"or MINIMAL (a sixth of them, no shimmer, no sprint trails). Only changes what you see; vanilla particles the server sends are thinned too.")
				.translation("aurapoints.configuration.effectLevel")
				.defineEnum("effectLevel", EffectLevel.FULL);
		AUTO_PERFORMANCE = b.comment("When your FPS stays under 40, effects step down a level (Full, Reduced, Minimal) until it is back over 55.",
						"Never goes above the Effect level you picked.")
				.translation("aurapoints.configuration.autoPerformance")
				.define("autoPerformance", true);
		AURA_SHIMMER = b.comment("A faint glow of particles around players in their aura's color, stronger right after they cast:",
						"OFF, OTHERS (other players), or ALL (you too, in third person).")
				.translation("aurapoints.configuration.auraShimmer")
				.defineEnum("auraShimmer", Shimmer.OTHERS);
		SHIMMER_DENSITY = b.comment("How many shimmer particles (1.0 = normal).")
				.translation("aurapoints.configuration.shimmerDensity")
				.defineInRange("shimmerDensity", 1.0, 0.1, 2.0);
		IDLE_BREATHING = b.comment("Idle aura breathing: a player standing still breathes with their aura, stronger with Mastery.",
						"OFF, PARTICLES (the shimmer swells and fades), or FULL (plus a small chest and shoulder rise from Mastery III; reduced motion keeps only the particles).")
				.translation("aurapoints.configuration.idleBreathing")
				.defineEnum("idleBreathing", IdleBreathing.FULL);
		TIME_SKIP_SCREEN = b.comment("Your Time Skip (Chronomancer): a teal tint and rim on the screen; once strain passes half, the screen glitches (reduced motion: a steady red rim instead).")
				.translation("aurapoints.configuration.timeSkipScreen")
				.define("timeSkipScreen", true);
		CHRONO_AFTERIMAGES = b.comment("Coloured afterimages behind anyone in a Time Skip (your own in first person only with chronoAfterimagesFirstPerson).")
				.translation("aurapoints.configuration.chronoAfterimages")
				.define("chronoAfterimages", true);
		CHRONO_AFTERIMAGES_FIRST_PERSON = b.comment("Your own Time Skip afterimages in first person too. Images close to your camera or in the middle of your view are left out, so they never block what you see.")
				.translation("aurapoints.configuration.chronoAfterimagesFirstPerson")
				.define("chronoAfterimagesFirstPerson", false);
		WARDEN_DAZE = b.comment("Hit by a Warden's Rune Boulder: your view blurs and sways for a few seconds, with a dark rim (reduced motion: a softer blur, no sway). Off: only the dark rim.")
				.translation("aurapoints.configuration.wardenDaze")
				.define("wardenDaze", true);
		SLATESKIN_SCREEN = b.comment("Your Slateskin (Warden): a stone-grey rim on the screen while it holds.")
				.translation("aurapoints.configuration.slateskinScreen")
				.define("slateskinScreen", true);
		BLACK_GHOST_SCREEN = b.comment("Your Ghost (Black Mage's No-clip): a dark, cold rim on the screen while you walk through walls.")
				.translation("aurapoints.configuration.blackGhostScreen")
				.define("blackGhostScreen", true);
		CORRUPTION_SCREEN = b.comment("Your Corruption (Black Mage): violet veins creep in from the screen edges as it fills, and a flash when a curse strikes. Off: only the bar edge.")
				.translation("aurapoints.configuration.corruptionScreen")
				.define("corruptionScreen", true);
		ELEMENT_RUNES = b.comment("Your Elementalist tome: the screen edges flicker in the element's colour while the pages turn, and runes flash in when it slams shut (reduced motion: no flicker, a softer flash).")
				.translation("aurapoints.configuration.elementRunes")
				.define("elementRunes", true);
		ELEMENT_TOME_HELD = b.comment("Elementalist tomes float open over the palm of the hand that holds them, instead of circling their holder. For every Elementalist you see.")
				.translation("aurapoints.configuration.elementTomeHeld")
				.define("elementTomeHeld", false);
		ELEMENT_TOME_ORBIT_FIRST_PERSON = b.comment("Your circling tome circles you in first person too (it crosses your view now and then). Off: in first person it floats over your palm.")
				.translation("aurapoints.configuration.elementTomeOrbitFirstPerson")
				.define("elementTomeOrbitFirstPerson", false);
		AURA_TRAILS = b
				.comment("A soft trail in their aura's style behind sprinting players.")
				.translation("aurapoints.configuration.auraTrails")
				.define("auraTrails", true);
		OWN_TRAIL = b
				.comment("Your own sprint trail too.")
				.translation("aurapoints.configuration.ownTrail")
				.define("ownTrail", true);
		AURA_NAMETAGS = b
				.comment("Show each player's aura (like \"❄ Frost ❄\") above their name.")
				.translation("aurapoints.configuration.auraNametags")
				.define("auraNametags", true);
		FIRST_PERSON_EXTRAS = b
				.comment("Show your own aura's body extras over your shoulders in first person.")
				.translation("aurapoints.configuration.firstPersonExtras")
				.define("firstPersonExtras", true);
		STORM_WALLS = b
				.comment("Draw the tall wall of a storm seen from outside it. Turn off if it clashes with a render mod.")
				.translation("aurapoints.configuration.stormWalls")
				.define("stormWalls", true);
		SHADER_SAFE_WIND_CHARGES = b
				.comment("Draw wind charges in a way shader packs can handle. Turn this on if wind charges",
						"(Air Bending, Super Wind Charge, thrown ones) look black with your shaders.",
						"They lose the scrolling wind texture but still spin.")
				.translation("aurapoints.configuration.shaderSafeWindCharges")
				.define("shaderSafeWindCharges", false);
		DRAGON_TRANSPARENCY = b.comment("How see-through the shadow dragon's head is while YOU ride it, so you can see past it (0 = solid, 0.9 = almost invisible).",
						"Only the rider sees this, everyone else sees it solid. In first person the mane and nose horn are always hidden on top of this.")
				.translation("aurapoints.configuration.dragonTransparency")
				.defineInRange("dragonTransparency", 0.0, 0.0, 0.9);
		DRAGON_SHADER_SUPPORT = b.comment("Dither mode for the dragon transparency: instead of blending it cuts a fine checker of holes into the head (the higher the transparency, the more holes).",
						"For shader packs that cannot blend entities (Photon cannot on 1.21.1). Packs that can blend do not need it; this is not switched on automatically.")
				.translation("aurapoints.configuration.dragonShaderSupport")
				.define("dragonShaderSupport", false);
		DRAGON_HIDE_FIRST_PERSON = b.comment("Do not draw the shadow dragon's head at all while you ride it in first person (you see the world, not the dragon).",
						"The clean way to a clear view with a shader pack that cannot show transparency. Third person is unchanged.")
				.translation("aurapoints.configuration.dragonHideFirstPerson")
				.define("dragonHideFirstPerson", false);
		b.pop();

		b.comment("Sounds of the mod, on top of the game's own sliders.")
				.translation("aurapoints.configuration.sound").push("sound");
		ABILITY_VOLUME = b.comment("Volume of every Aura Points sound (abilities, HUD, charge hums), on top of the game's own sliders.")
				.translation("aurapoints.configuration.abilityVolume")
				.defineInRange("volume", 1.0, 0.0, 1.0);
		TIME_SKIP_MUFFLE = b.comment("In your Time Skip (Chronomancer) the world sounds slow and muffled: lower and quieter.")
				.translation("aurapoints.configuration.timeSkipMuffle")
				.define("timeSkipMuffle", true);
		READY_CHIME = b.comment("A chime when an ability comes off cooldown (in your aura's own sound).")
				.translation("aurapoints.configuration.readyChime")
				.define("readyChime", true);
		SLOT_CHIMES = b.comment("Each ability slot rings the ready chime at its own pitch, so you hear which one came back.")
				.translation("aurapoints.configuration.slotChimes")
				.define("slotChimes", true);
		NOT_READY_SOUND = b.comment("A low thud when you press an ability that is still cooling down.")
				.translation("aurapoints.configuration.notReadySound")
				.define("notReadySound", true);
		CHARGE_HUMS = b.comment("A rising hum while you charge an ability, and a sting when it's full.")
				.translation("aurapoints.configuration.chargeHums")
				.define("chargeHums", true);
		ALMOST_READY_TICK = b.comment("A soft tick in the last second of each cooldown, to time abilities by ear.")
				.translation("aurapoints.configuration.almostReadyTick")
				.define("almostReadyTick", false);
		HIT_SOUND = b.comment("A quiet sound with the hit mark (and a bell on a kill).")
				.translation("aurapoints.configuration.hitSound")
				.define("hitSound", true);
		KILL_BELL_VOLUME = b.comment("Volume of the kill bell (with Hit sounds on), on top of the volume above.")
				.translation("aurapoints.configuration.killBellVolume")
				.defineInRange("killBellVolume", 1.0, 0.0, 1.0);
		RIFT_MUSIC = b.comment("Music in the rifts: the hurry music in the last two minutes, and the closing sting of a won run (Music slider).")
				.translation("aurapoints.configuration.riftMusic")
				.define("riftMusic", true);
		b.pop();

		b.comment("Motion, flashes, screen edges and colour-blind colours.")
				.translation("aurapoints.configuration.accessibility").push("accessibility");
		REDUCED_MOTION = b.comment("Turns off camera shake, zoom punches and the moving and flashing HUD extras in one go.")
				.translation("aurapoints.configuration.reducedMotion")
				.define("reducedMotion", false);
		CAMERA_SHAKE = b.comment("Camera shake on your own big hits (Shockwave, Inferno Slam, landings...). 0 = none.",
						"The Abyssal Bubble's shake is part of how it works and stays.")
				.translation("aurapoints.configuration.cameraShake")
				.defineInRange("cameraShake", 1.0, 0.0, 2.0);
		FOV_KICK = b.comment("A quick zoom punch on dashes and big hits.")
				.translation("aurapoints.configuration.fovKick")
				.define("fovKick", true);
		FLASH_INTENSITY = b.comment("How bright full-screen flashes are: lightning in a storm, the Awakening reveal, the Ultimate's edge flare (1.0 = normal, 0 = none).")
				.translation("aurapoints.configuration.flashIntensity")
				.defineInRange("flashIntensity", 1.0, 0.0, 1.0);
		STATUS_OVERLAYS = b.comment("Screen edges show it when you're frozen, entangled, stunned, in a bubble or healed by Lifesteal.")
				.translation("aurapoints.configuration.statusOverlays")
				.define("statusOverlays", true);
		SPELL_MARKS = b.comment("When an Arcane spell hits you: the screen edges flash in its colour, and its name shows under the crosshair while it lasts (Hexed, Slowed, Shackled, ...).")
				.translation("aurapoints.configuration.spellMarks")
				.define("spellMarks", true);
		OVERLAY_STRENGTH = b.comment("How strong those screen edges are.")
				.translation("aurapoints.configuration.overlayStrength")
				.defineInRange("overlayStrength", 1.0, 0.1, 1.0);
		PALETTE = b.comment("Colorblind-friendly colors for the HUD: OFF, RED_GREEN, BLUE_YELLOW or HIGH_CONTRAST.")
				.translation("aurapoints.configuration.palette")
				.defineEnum("palette", Palette.OFF);
		b.pop();
		SPEC = b.build();
	}

	/** Auto performance (W6, client/AutoPerformance): how many levels the picked effect level is lowered right now. */
	public static volatile int autoDrop = 0;

	/** The effect level in use: the one picked, lowered by auto performance while the FPS is low. */
	public static EffectLevel effectLevel() {
		EffectLevel picked = EFFECT_LEVEL.get();
		int drop = AUTO_PERFORMANCE.get() ? autoDrop : 0;
		return EffectLevel.values()[Math.min(EffectLevel.values().length - 1, picked.ordinal() + Math.max(0, drop))];
	}

	/** The effect level's particle share (1 = everything). */
	public static float effectKeep() {
		return effectLevel().keep;
	}

	/** Reduced motion on: no shakes, punches, slides or flashing extras. */
	public static boolean calm() {
		return REDUCED_MOTION.get();
	}

	/** Strength of full-screen flashes (0..1): the flash intensity, and less again with reduced motion. */
	public static float flash() {
		return (float) (double) FLASH_INTENSITY.get() * (calm() ? 0.45f : 1f);
	}
}
