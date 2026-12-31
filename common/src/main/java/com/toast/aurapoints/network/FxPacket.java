package com.toast.aurapoints.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server -> client: a purely visual moment for this player's own screen (client/ScreenFx and friends).
 * What {@code value} and {@code text} mean depends on {@code kind}, see the constants.
 */
public record FxPacket(byte kind, int value, String text) implements CustomPacketPayload {

	/**
	 * The roll's card trick (menu/AuraRoll -> client/RollDeck), fields split by U+001F: "deck", cards, price, your Aura, preview 0/1;
	 * or "drawn", the card's number, every card's aura (comma list), the aura's card; value = ticks until it shows its face.
	 */
	public static final byte ROLL = 1;
	/** A stunt kill: text = the stunt's id (e.g. "flame_lance"), value 1 = on a boss. */
	public static final byte STUNT = 2;
	/** Aura points gained: value = how many, text = the new total. */
	public static final byte POINTS = 3;
	/** One of your abilities hit something: value bit 1 = it died, bit 2 = it was a player. */
	public static final byte HIT = 4;
	/** You are stunned for value ticks. */
	public static final byte STUNNED = 5;
	/** Lifesteal healed you: value = tenths of a health point. */
	public static final byte LIFESTEAL = 6;
	/** Someone's Blood Moon: the sky turns red for value ticks. */
	public static final byte BLOOD_MOON = 7;
	/** The Blue Bell's blizzard nearby: whiteout and driving snow for value ticks. */
	public static final byte BLIZZARD = 8;
	/**
	 * The awakening ritual's cutscene for you (client/RitualCutscene): value = its length in ticks (0 = stop it now),
	 * text = "aura id;Ultimate name;replay 0|1;altar x;y;z".
	 */
	public static final byte RITUAL = 9;
	/** Going through an altar portal (5.32): value = ticks of the wind-up, text = the aura colour (hex); the screen fades purple and back. */
	public static final byte PORTAL = 10;
	/** A rift camera shot (5.47, client/RiftCamera, rift/RiftCam): value = length in ticks (0 = stop), text = see RiftCamera.onPacket. */
	public static final byte RIFT_CAM = 11;
	/** The rift realm's sky (5.48, client/RiftSky): text = the realm's aura id ("" = none). */
	public static final byte RIFT_SKY = 12;

	/** A hold-and-release skill check (5.52, client/SkillCheckHud, rift/SkillChecks): value = ticks the bar takes (0 = stop), text = see SkillCheckHud.onPacket. */
	public static final byte SKILL_CHECK = 13;

	/**
	 * The rift's music (5.53, client/AuraMusic): value = ticks of the time limit left (sent every second while the hurry
	 * music should play), 0 = stop; text "won" = the run was won, play the closing sting.
	 */
	public static final byte RIFT_MUSIC = 14;

	/** A floating damage number (5.61, client/DamageNumbers): value = tenths of a health point, text = "entity id;flags" (flags bit 1 = a player, bit 2 = a kill, bit 4 = an ability hit). */
	public static final byte DAMAGE = 15;

	/**
	 * A chain window (5.66, Clean HUD, network/CleanExtras): value = ticks it stays open, text = "next abilities (comma
	 * separated);empower ticks (0 = no chain fired);the ability that fired it". Older clients ignore it.
	 */
	public static final byte CHAIN = 16;

	/** Opens /aurahud (5.70: the Aura Book's settings button; the server can't run a client command). Older clients ignore it. */
	public static final byte OPEN_HUD = 17;

	/**
	 * Death recap (5.74, client/DeathRecapCard): what hit you in the last seconds before you died, one hit per line
	 * "who|rgb|kind|damage tenths|count|seconds before death tenths" (kind: a = ability, m = melee, p = projectile,
	 * w = the world: fall, fire, lava...). Shown on the death screen. Older clients ignore it.
	 */
	public static final byte DEATH_RECAP = 18;

	/** Mastery progress (5.74, client/MasteryFeel): value = permille to the next level (1000 at V), text = "level;aura id" (aura empty = none). Older clients ignore it. */
	public static final byte MASTERY = 19;

	/**
	 * The rift trial HUD (5.75, client/TrialHud, rift/Trials): value 0 = hide, 1 = show; text = "rgb US strikes US timer
	 * ticks left US timer ticks in all US stages done US stages US role" (role: seer, walker, hear:&lt;bell mask&gt; or empty).
	 * Sent again at least once a second; the client hides it after 3 s without one. Older clients ignore it.
	 */
	public static final byte TRIAL_HUD = 20;

	/**
	 * Party frames (5.76 W1, ability/PartyHud -> network/PartyFrames): value 0 = hide, 1 = show; text = one entry per
	 * ally (max 4), entries split by RS (U+001E), fields by US (U+001F): "name US rgb hex US health tenths US max health
	 * tenths US ultimate (0 none, 1 cooling, 2 ready, 3 running) US flags (1 other dimension, 2 down)". Sent every
	 * 10 ticks while there are allies; the client hides it after 3 s without one. Older clients ignore it.
	 */
	public static final byte PARTY_HUD = 21;

	/**
	 * Combo prompt (5.76 W2, ability/Combos.prompt -> network/ComboPrompt): value = bit mask of the Ability key slots
	 * (bit 0 = Ability 1) whose ability can set off an ally's combo zone in reach now, 0 = none; text = the combo's
	 * colour hex. Sent on change and again every second while not 0. Older clients ignore it.
	 */
	public static final byte COMBO_PROMPT = 22;

	/**
	 * Duel cards (5.76 W3, arena/Duel -> client/DuelCards): value 1 = the intro banner, text = "name US rgb hex US aura
	 * id" for side A, RS, the same for side B; value 2 = the end card, text = per side (A, RS, B) "name US rgb hex US
	 * damage tenths US hits US chains US reactions US rounds won", then RS + the winner's side ("a"/"b"/""). Older clients ignore it.
	 */
	public static final byte DUEL_CARD = 23;

	/**
	 * Weekly recap (5.76 W8, cosmetic/WeeklyRecap -> client/WeeklyRecapCard): text = "key=value" pairs split by US
	 * (casts, chains, kills, dps tenths, aura, mxp, reactions, combos, weekly done, weekly all 0/1, week = its Monday
	 * as yyyy-mm-dd). Sent once on the first login of a new week. Older clients ignore it.
	 */
	public static final byte WEEKLY_RECAP = 24;

	/**
	 * Chronomancer (5.78.0, ability/Chronomancer -> client/ChronoFx): value = the entity id of the Chronomancer, text =
	 * "skip,STRAIN" (a Time Skip runs; STRAIN 0-1000; the Chronomancer's own client tints and muffles, everyone near draws
	 * the afterimages), "off,STRAIN" (it ended), "strain,STRAIN" (only the meter, to the Chronomancer) or "clock,TICKS"
	 * (a Stopped Clock started near you). Older clients ignore it.
	 */
	public static final byte CHRONO = 25;

	/**
	 * Warden (5.79.0, ability/Warden -> client/WardenFx): value = the Warden's entity id, text = "daze,TICKS,STAGGER" (a
	 * Rune Boulder hit you: your view swims for TICKS, no bow or item use for STAGGER) or "slate,on|off" (your Slateskin:
	 * stone screen edges, no sprint). Older clients ignore it.
	 */
	public static final byte WARDEN = 26;

	/**
	 * Aura Book Settings page (5.79.4, menu/AuraBook.SettingsPage -> client/BookOptions): value 0 = report your aura
	 * options, 1 = switch the option whose id is the text (config/BookClientOpt) and report, 2 = open the staff light
	 * screen (text = the staff look). The client answers with RiftInputPacket.OPTS. Older clients ignore it.
	 */
	public static final byte CLIENT_OPTS = 27;

	/**
	 * Black Mage (5.81.0, ability/BlackMage -> client/BlackMageFx): value = the Black Mage's entity id, text =
	 * "ghost,on,TICKS" / "ghost,off" (your Ghost: no collision on your side too, a dark rim), "corrupt,PERMILLE" (your
	 * Corruption meter), "curse,NAME" (a curse struck you: recoil, void, blood, blackout), "theft,ABILITY|none" (the spell
	 * you hold stolen), "marked,TICKS,THIEF" / "unmarked" (a Theft mark on you: a toast). Older clients ignore it.
	 */
	public static final byte BLACK = 28;

	/**
	 * Elementalist (5.82.0, ability/Elementalist -> client/ElementFx): value = the Elementalist's entity id, text =
	 * "roll,RGB,ABILITY" (the tome flies to the hand, pages turn wildly), "slam,RGB,ABILITY" (it slams shut: runes in that colour),
	 * "held,ABILITY|none" (the rolled ability, for the HUD), "keep,A|B|C" (the banked rolls). Older clients ignore it.
	 */
	public static final byte ELEMENT = 29;

	/**
	 * Summoner (5.84.0, ability/Summoner -> client/SummonFx), yours only: text = "state,MODE,KIND,SMALL,BIG,RAISED,GIANT"
	 * (your orders, the minion Raise makes, and how many of each are out: the mode badge), "scroll,KIND" (sneak + Summon
	 * picked the next minion: the picker above the hotbar) or "off" (not a Summoner). Older clients ignore it.
	 */
	public static final byte SUMMON = 30;

	/**
	 * Aim data for your keys (5.85.0, ability/AimSpecs -> client/AimAssist): text = "ABILITY,tapRange,kind,range,radius,angle;..."
	 * - the red crosshair over an enemy a ready tap cast would lock onto, and the ground preview of a charged cast.
	 */
	public static final byte AIM = 31;

	/**
	 * The duel watchers' panel (5.85.0, arena/Spectate -> network/WatchFrames), every 5 ticks while you spectate: text =
	 * per fighter "name|rgb hex|health|max|ABILITY:ticksLeft,...|mana% (-1 = no Mage)", split by '\u001E'; empty = hide.
	 */
	public static final byte WATCH = 32;

	/** Wave Survival blessings (5.88.0, arena/WaveBlessings): the picker and the blessings at work. */
	public static final byte BLESSING = 33;
	/** Wild Magic's spinner (5.88.0, arena/WaveBlessings -> client/WildMagicSpinner). */
	public static final byte WILD_MAGIC = 34;
	/**
	 * Wave Survival run moments (5.88.0, arena/WaveRunRules, WaveRetry, WaveTwists -> network/WaveRunHud): value 1 = the
	 * refill after a wave, text "1" = the Ultimate too; 2 = a twist was chosen, text = "rgb hex US item id US name US
	 * blurb"; 3 = the retry panel, text = "price US wave US ticks left US ticks in all US paused 0|1 US retries left"
	 * then per player RS + "name US rgb hex US share (-1 = none) US state (0 undecided, 1 in, 2 confirmed, 3 no) US
	 * you 0|1", empty = hide; 4 = the retry was paid, text = "price" then per payer RS + "name US rgb hex US amount".
	 */
	public static final byte WAVE_RUN = 35;
	/** Special waves and small events (5.88.0, arena/WaveEvents). */
	public static final byte WAVE_EVENT = 36;
	/** Boss fights (5.88.0, arena/WaveBosses). */
	public static final byte WAVE_BOSS = 37;
	/**
	 * The aura and branch cards (5.89.0, menu/AuraCards -> client/ChoiceScreen): "open US aura|branch US menu|wave|wave! US
	 * ticks (0 = no limit) US your Aura US price US roll ('price,left') US hint (why nothing can be picked) US aura id US
	 * cards", cards split by RS, "id GS state (0 pick, 1 yours, 2 locked) GS line GS text"; "time US ticks"; "close".
	 */
	public static final byte CHOICE = 38;
	/**
	 * A Mage's spell is on you (5.89.0, ability/SpellMark -> client/SpellMarks): value = ticks it lasts (0 = over), text =
	 * "rgb hex,ID,label"; ID "HIT" = a spell just hit you (only the flash).
	 */
	public static final byte SPELLED = 39;
	/**
	 * A Skater (5.97.0, ability/Skater -> client/Skating): value = their entity id, text = "on," and the numbers they move by
	 * (Skater.send, repeated every second), "spin" (this jump is the spin jump) or "off".
	 */
	public static final byte SKATE = 40;
	/** Fate's cards (ability/Fate, FateCards -> client/FateFx): value = the entity id it is about, text = "draw,CARD", "hold,CARD|none", "throw,...", "drop,..." and so on, see FateFx.onPacket. */
	public static final byte FATE = 41;
	/**
	 * Incandescent (ability/Incandescent -> client/WhiteFire): value = their entity id, text = "heat,PERMILLE" and "burnt,TICKS" (their own client only),
	 * "blade,TICKS", "sweep,RANGE,ANGLE", "fire,COUNT", "streak,TICKS", "comet,ID,x,y,z,dx,dy,dz,SPEED,SIZE", "boom,ID,x,y,z,RADIUS",
	 * "star,x,y,z,TICKS" or "light,TICKS" (0 ticks = over). What lasts is repeated every second.
	 */
	public static final byte WHITE = 42;
	/** Sandstorm (ability/Sand -> client/SandstormSky): value = ticks it stays round you, text = "own" (yours or a friend's: thin) or "caught". */
	public static final byte SANDSTORM = 43;
	/**
	 * Flash (ability/Flash -> client/FlashKnives): value = the owner's entity id, text = "knife,ID,x,y,z,dx,dy,dz,IN,AGE,PHANTOM,GONE" (IN = the entity it
	 * sits in or -1, then both are in that body's own frame; AGE 0 = it sticks, else it flies and d is its speed; GONE = ticks until it fades, 0 = stays),
	 * "back,ID,x,y,z,SPEED", "gone,ID", "arc,x,y,z,x,y,z", "wire,TICKS,LENGTH", "divert,TICKS", "all,TICKS" (the Ultimate), "over";
	 * "range,BLOCKS" and "tag,ENTITY,TICKS" to the owner only. What lasts is repeated every second.
	 */
	public static final byte FLASH = 44;
	/**
	 * Spore (ability/Spore -> client/SporeFx): value = the caster's entity id, text = "ball,ID,x,y,z,vx,vy,vz,AGE,WIDE", "cloud,ID,x,y,z,RADIUS,TICKS",
	 * "cap,ID,KIND,x,y,z,YAW,TICKS,AGE" (KIND = bounce, trap, trip, feed or heal), "used,ID" (it reacts: a bounce, a way out), "gone,ID,HOW" (0 fades, 1 used up),
	 * "ill,ENTITY,STAGE,TICKS,SPROUTED,TRIPPING,HIJACKED" (stage 0 = cured; the rest ticks), "pop,ENTITY,STAGE", "root,PHASE,TICKS,x,y,z" (in, out or off),
	 * "crust,ENTITY,LEFT,THICK,TICKS" (LEFT 0-1 of what it takes, 0 = off), "crusthit,ENTITY", "over"; "range,BLOCKS" to the caster,
	 * "copies,TICKS" and "stumble,TICKS" to the victim only. What lasts is repeated every second.
	 */
	public static final byte SPORE = 45;
	/**
	 * Trigger (ability/Trigger -> client/TriggerFx): value = the owner's entity id. To the owner only: "mark,ID,KIND,ENTITY,x,y,z,nx,ny,nz,TICKS,ARMED" (KIND 0 somebody,
	 * 1 a block, 2 an item, 3 the coin; "mark,-1" = no bomb) and "quiet,0/1" (Quiet Life is ready). To everyone near: "coin,ID,x,y,z,vx,vy,vz,FLYING,TICKS" ("coin,-1" = gone),
	 * "blast,x,y,z,RADIUS,LOOK" (Trigger.PLAIN ...), "bubble,x,y,z,AGE,TICKS" every tick ("bubble,off"), "warm,x,y,z,SIDE,YAW,LEFT,TICKS,RADIUS", "catch,TICKS", "caught,x,y,z",
	 * "shot,ID,x,y,z,ENDS" every tick, "face,LEFT,AGE,P,UUID,NAME,AURA*MASTERY" or "face,LEFT,AGE,M,TYPE,NBT" ("face,0" = over), "time,x,y,z,LEFT,TICKS,YAW", "rewind,x,y,z,TICKS", "time,off", "over".
	 * What lasts is repeated every second. (45 is Spore's.)
	 */
	public static final byte TRIGGER = 46;
	/**
	 * Spirit (ability/Spirit, SpiritDeaths -> client/SpiritFx): value = the caster's entity id. What lasts is repeated every second; ENTITY = an entity id.
	 * To everyone near: "out,x,y,z,YAW,PITCH,LEFT,TOTAL" (the body stays here, the caster is a soul), "bodyhit,x,y,z", "in,x,y,z,HOW" (0 snapped back, 1 the body came),
	 * "cast,x,y,z,dx,dy,dz,RANGE,TICKS", "punch,ENTITY,dx,dy,dz,TICKS", "possess,ENTITY,LEFT" (0 = over), "kill,ID,ENTITY,TYPE,LEFT,TOTAL,ATTACKS" (ENTITY = the ghost),
	 * "killgone,ID", "lantern,ID,x,y,z,RADIUS,LEFT,TOTAL", "lanterngone,ID,HOW" (0 faded, 1 saved someone), "soul,ENTITY,WHY,LEFT,TOTAL" (WHY 1 lantern, 2 unfinished business;
	 * LEFT 0 = over), "back,ENTITY", "hunt,LEFT,TOTAL,YAW" (LEFT 0 = over), "trample,ENTITY", "thrown,x,y,z,ENTITY,ITEM".
	 * To one player: "reveal,TICKS,ENTITY..." (Soul Cast), "sight,ENTITY..." (Second Sight, every 10 ticks), "haunt,CASTER_ENTITY,TICKS,SEED", "stumble,TICKS", "range,BLOCKS".
	 * Seance: "seance,ID,TICKS,x,y,z", then "trace,ID,ACTOR,ROLE,NAME_OR_TYPE,UUID,STEP;t:x:y:z:yaw:pitch:swing;..." (ROLE v = victim, k = killer; split under 30000 characters).
	 */
	public static final byte SPIRIT = 47;
	/** An impact frame (client/ImpactFrame, ability/ImpactFeel.frame): value = its colour, text = "x;y;z;delay in ms". To who did it and the players it hit. */
	public static final byte IMPACT = 48;
	/**
	 * Redstone (ability/Redstone -> client/RedstoneFx): value = the caster's entity id. What lasts is repeated every second (0 = over).
	 * "kick,x,y,z", "stilts,LEFT,TOTAL,HEIGHT", "dozer,TICKS,YAW", "crush,x,y,z", "fist,KIND,FAR,dx,dy,dz" (KIND 1 = sticky; d = the direction x 100), "hammer,HITS,EVERY", "thump,x,y,z",
	 * "volley,BOLTS", "bolt,x,y,z,dx,dy,dz,FAR", "ping,x,y,z", "steam,RADIUS", "watch,LEFT", "shot,x,y,z", "spring,LEFT",
	 * "lost,PART,x,y,z,TICKS" (0 boots, 1 fist, 2 pack), "found,PART,PICKED_UP", "over".
	 * Last Stop: "throw,ID,x,y,z" (the first point), "rail,ID,N,x,y,z" (point N), "cart,ID,WAITS,TICKS", "boom,ID".
	 */
	public static final byte REDSTONE = 49;
	/**
	 * Gravity (ability/Gravity -> client/GravityFx): value = the caster's entity id. What lasts is repeated every second (0 left = over), LEFT/TOTAL in ticks.
	 * "shift,LEFT,TOTAL,dx,dy,dz" (the caster's own client moves its player by it, as fast as Gravity.shiftSpeed says), "stop,TICKS" (hangs), "slam,ENTITY,x,y,z",
	 * "anchor,LEFT,TOTAL,x,y,z", "walk,JUMPS,LEFT", "land,x,y,z,RADIUS", "grab,ENTITY" (before the flick), "wrong,ENTITY,LEFT,dx,dy,dz", "crash,ENTITY,x,y,z,BLOCKS",
	 * "catch,LEFT,TOTAL", "caught,COUNT,KINDS" (";" between entity type ids, the whole state each time), "return,x,y,z,COUNT,TICKS",
	 * "moon,x,y,z,RADIUS,LEFT,TOTAL", "pull,ENTITY", "moonend,x,y,z", "flyby,x,y,z,TICKS" (the own client moves), "roll,ID,x,y,z,dx,dz,SIZE,LEFT" every 2 ticks, "rollend,ID,x,y,z,SIZE".
	 * Re-entry: "up,x,y,z,TICKS", "aim,x,y,z,LEFT" (to the caster only until the spot is fixed), "fall,x,y,z,TICKS,RADIUS" (fixed: shadow and meteor), "impact,x,y,z,RADIUS"; "over".
	 * To the caster only: "range,BLOCKS", "inertia,TENTHS".
	 */
	public static final byte GRAVITY = 50;

	public static final Type<FxPacket> TYPE =
			new Type<>(ResourceLocation.fromNamespaceAndPath("aurapoints", "fx"));

	public static final StreamCodec<ByteBuf, FxPacket> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.BYTE, FxPacket::kind,
			ByteBufCodecs.VAR_INT, FxPacket::value,
			ByteBufCodecs.STRING_UTF8, FxPacket::text,
			FxPacket::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
