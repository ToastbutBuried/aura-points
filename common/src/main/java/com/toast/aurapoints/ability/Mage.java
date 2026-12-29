package com.toast.aurapoints.ability;

import com.mojang.math.Transformation;
import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.data.AuraPlayerData;
import com.toast.aurapoints.data.AuraState;
import com.toast.aurapoints.mixin.DisplayAccessor;
import com.toast.aurapoints.mixin.ItemDisplayAccessor;
import com.toast.aurapoints.network.BendingAnimPacket;
import com.toast.aurapoints.network.NetworkHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Brightness;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The Mage aura (5.62.0): no cooldowns, every spell spends mana.
 * <ul>
 * <li>Mana: a pool saved per player ({@link AuraPlayerData#mageMana}) that grows with the mana level
 * ({@link AuraPlayerData#mageLevel}); hits, kills, spent mana, focusing and wisps give mana XP.</li>
 * <li>Focus (the passive, every branch): sneaking refills mana {@code MAGE_FOCUS_REGEN_FACTOR} times as fast, at once.</li>
 * <li>Arcane Bolt (tap shock / held chain), Arcane Barrier (absorption around yourself), Arcane Orb (held, grows, fired
 * on release): need the Apprentice Staff in the main hand.</li>
 * <li>Last Prism (Ultimate, held): the wand is put away (its model hidden through custom_model_data 1), six beams
 * converge into one.</li>
 * <li>Mana wisps: item displays dropped by mobs killed near a Mage, drifting into the nearest Mage.</li>
 * </ul>
 * Mage abilities have cooldownTicks() 0, so AuraAbilities.markUsed only reports the use (hooks, chains, stats).
 */
public final class Mage {

	private Mage() {
	}

	public static final int VIOLET = 0x7A6CFF, CYAN = 0x6FE7FF, PALE = 0xD9D2FF;
	private static final String TAG = "aurapoints_mage";
	/** The wand's custom_model_data while the Last Prism is out: an empty model (the wand is "put away"). */
	public static final int WAND_STOWED = 1;
	/** 5.79.0: the Warden's whip while its lash is out (the coil gone from the hand: models/item/staff_warden_out). */
	public static final int WHIP_OUT = 104;

	/** The staff look a custom_model_data shows (the lash-out whip is still the Warden's look 4). */
	public static int lookOf(int cmd) {
		return cmd == WHIP_OUT ? staffLook(Branch.WARDEN) : cmd;
	}
	/**
	 * The staff's look per Mage branch (5.72.2), as custom_model_data on the stack; matching overrides in
	 * models/item/apprentice_wand.json. Append-only: overrides compare with >=, so a new branch gets the next number
	 * and its override goes last. 0 = the Apprentice Staff (no branch).
	 */
	public static int staffLook(Branch branch) {
		if (branch == null) return 0;
		return switch (branch) {
			case HEALER -> 2;
			case CHRONOMANCER -> 3;
			case WARDEN -> 4;
			case BLACK_MAGE -> 5;
			case ELEMENTALIST -> 6;
			case SUMMONER -> 7;
			case BLOOD_MAGE -> 8;
			default -> 0;
		};
	}
	/** custom_model_data of the mage_fx item: the orb, the wisp, the prism. */
	public static final int FX_ORB = 1, FX_WISP = 2, FX_PRISM = 3, FX_BOOK_HALF = 4, FX_BOOK_PAGE = 5, FX_RAY_DISC = 6, FX_RAY_COLUMN = 7,
			FX_BLOOM = 8, FX_SANCTUM_DISC = 9, FX_SANCTUM_COLUMN = 10;

	private static final ResourceLocation PRISM_SLOW = ResourceLocation.fromNamespaceAndPath("aurapoints", "mage_prism");
	private static final ResourceLocation ORB_SLOW = ResourceLocation.fromNamespaceAndPath("aurapoints", "mage_orb");

	/** Displays of ours that are alive (anything else with TAG is a leftover from a crash). */
	private static final Set<UUID> LIVE = new HashSet<>();

	public static boolean isLeftover(Entity e) {
		return e.getTags().contains(TAG) && !LIVE.contains(e.getUUID());
	}

	static void sound(ServerLevel level, Vec3 at, SoundEvent sound, float volume, float pitch) {
		level.playSound(null, at.x, at.y, at.z, sound, SoundSource.PLAYERS, volume, pitch);
	}

	static AuraPlayerData data(ServerPlayer p) {
		return AuraState.get(p.getServer()).getOrCreate(p.getUUID());
	}

	// ---------------------------------------------------------------
	// Mana pool, regen and levels
	// ---------------------------------------------------------------

	/** Per player, not saved: the tick of the last spend (regen waits after it) and of the last cast (MAGE_CAST_DELAY_TICKS). */
	private static final Map<UUID, Long> LAST_SPEND = new HashMap<>(), LAST_CAST = new HashMap<>();
	/** What the client was last told (mana in tenths, max, level, xp in hundredths, turn in hundredths): resend only on change. */
	private static final Map<UUID, int[]> SENT = new HashMap<>();

	public static int level(AuraPlayerData data) {
		return Mth.clamp(data.mageLevel, 1, Math.max(1, AuraConfig.MAGE_LEVEL_MAX));
	}

	public static int maxMana(AuraPlayerData data) {
		return Math.max(1, AuraConfig.MAGE_MANA_BASE + AuraConfig.MAGE_MANA_PER_LEVEL * (level(data) - 1));
	}

	/** Mana back per second (before Focus). */
	public static double regenPerSecond(AuraPlayerData data) {
		return Math.max(0, AuraConfig.MAGE_REGEN_PER_SECOND + AuraConfig.MAGE_REGEN_PER_LEVEL * (level(data) - 1));
	}

	/** Mana XP needed to go from {@code level} to the next. */
	public static double xpFor(int level) {
		return Math.max(1, AuraConfig.MAGE_XP_BASE * Math.pow(Math.max(1.0, AuraConfig.MAGE_XP_GROWTH), Math.max(0, level - 1)));
	}

	public static double mana(ServerPlayer p) {
		AuraPlayerData data = data(p);
		return data.mageMana < 0 ? maxMana(data) : data.mageMana;
	}

	private static void setMana(ServerPlayer p, AuraPlayerData data, double mana) {
		data.mageMana = Mth.clamp(mana, 0, maxMana(data));
		AuraState.get(p.getServer()).markDirty();
		sync(p, data, false);
	}

	/** A Mage's mana is full again (Wave Survival: after every cleared wave). Nothing for other auras. */
	public static void fillMana(ServerPlayer p) {
		AuraPlayerData data = data(p);
		if (data.aura == AuraType.MAGE) setMana(p, data, maxMana(data));
	}

	/** Gives mana back (wisps, dev commands). */
	public static void addMana(ServerPlayer p, double amount) {
		if (amount <= 0) return;
		AuraPlayerData data = data(p);
		setMana(p, data, mana(p) + amount);
	}

	/**
	 * True if the spells are free right now: /aura cooldowns off, the Training Hall with its cooldowns off, or a Black
	 * Mage's rite.
	 */
	public static boolean free(ServerPlayer p) {
		return AuraAbilities.cooldownsDisabled(p) || BlackMage.riteFree(p);
	}

	/** {@code cost} of this spell for this player: in Wave Survival the blessings (Quick Hands, Wild Magic) change it. */
	static double price(ServerPlayer p, Ability ability, double cost) {
		return cost * com.toast.aurapoints.arena.WaveBlessings.costFactor(p, ability);
	}

	/** Spends {@code cost} (times a running Time Skip's price, Chronomancer) or says how much is missing (and returns false). */
	static boolean spend(ServerPlayer p, double cost) {
		return spendFlat(p, cost * Chronomancer.costFactor(p));
	}

	/** Spends exactly {@code cost} (no Time Skip price: the Time Skip's own). */
	static boolean spendFlat(ServerPlayer p, double cost) {
		if (cost <= 0 || free(p)) return true;
		AuraPlayerData data = data(p);
		double have = mana(p);
		if (have + 1.0e-6 < cost && BloodMage.pays(p, cost - have)) {
			// a Blood Mage: the mana there is, the rest in health
			setMana(p, data, 0);
			LAST_SPEND.put(p.getUUID(), now(p));
			addXp(p, data, have * AuraConfig.MAGE_XP_PER_MANA);
			return true;
		}
		if (have + 1.0e-6 < cost) {
			p.displayClientMessage(Component.literal(String.format("Not enough mana: %d / %d", (int) Math.floor(have), (int) Math.ceil(cost)))
					.withStyle(ChatFormatting.BLUE), true);
			return false;
		}
		setMana(p, data, have - cost);
		LAST_SPEND.put(p.getUUID(), now(p));
		addXp(p, data, cost * AuraConfig.MAGE_XP_PER_MANA);
		return true;
	}

	/** Drains {@code amount} for a held spell (times a running Time Skip's price); false (and the pool at 0) once there isn't enough left. */
	static boolean drain(ServerPlayer p, double amount) {
		return drainFlat(p, amount * Chronomancer.costFactor(p));
	}

	/** Drains exactly {@code amount} (the Time Skip's own drain). */
	static boolean drainFlat(ServerPlayer p, double amount) {
		if (amount <= 0 || free(p)) return true;
		AuraPlayerData data = data(p);
		double have = mana(p);
		LAST_SPEND.put(p.getUUID(), now(p));
		if (have < amount) {
			setMana(p, data, 0);
			return BloodMage.pays(p, amount - have);
		}
		data.mageMana = have - amount;
		addXp(p, data, amount * AuraConfig.MAGE_XP_PER_MANA);
		sync(p, data, false);
		return true;
	}

	/**
	 * Takes {@code amount} for something that is out, not a cast (the Summoner's minions, 5.84.0): no regen pause, no mana XP.
	 * Returns the mana left (the max when spells are free).
	 */
	public static double upkeep(ServerPlayer p, double amount) {
		AuraPlayerData data = data(p);
		if (free(p)) return maxMana(data);
		double left = Math.max(0, mana(p) - Math.max(0, amount));
		data.mageMana = left;
		if (left <= 0) setMana(p, data, 0);
		else sync(p, data, false);
		return left;
	}

	static long now(ServerPlayer p) {
		return p.getServer() == null ? 0 : p.getServer().getTickCount();
	}

	/** MAGE_CAST_DELAY_TICKS between two casts (silent: a double press just doesn't fire twice). */
	static boolean castReady(ServerPlayer p, long now) {
		Long last = LAST_CAST.get(p.getUUID());
		return last == null || now < last || now - last >= Math.max(0, AuraConfig.MAGE_CAST_DELAY_TICKS);
	}

	static void casted(ServerPlayer p, long now) {
		LAST_CAST.put(p.getUUID(), now);
		com.toast.aurapoints.arena.WaveBlessings.spellCast(p);
	}

	/** Mana XP, with the level-ups it brings (nothing while progress is paused: arena, cooldowns off). */
	static void addXp(ServerPlayer p, AuraPlayerData data, double xp) {
		if (xp <= 0 || AuraAbilities.progressPaused(p)) return;
		int max = Math.max(1, AuraConfig.MAGE_LEVEL_MAX);
		if (level(data) >= max) return;
		data.mageXp += xp;
		boolean up = false;
		while (level(data) < max && data.mageXp >= xpFor(level(data))) {
			data.mageXp -= xpFor(level(data));
			data.mageLevel = level(data) + 1;
			up = true;
		}
		if (level(data) >= max) data.mageXp = 0;
		AuraState.get(p.getServer()).markDirty();
		if (up) levelUp(p, data);
	}

	/**
	 * Admin edit (/aura mana give|set ... level|xp ...): level = the mana level, xp = progress inside the current level.
	 * Works on anyone (a non-Mage keeps it for later), ignores paused progress, never levels down through xp.
	 * Returns a short line saying what the player has now.
	 */
	public static String adminEdit(ServerPlayer p, boolean set, boolean levelEdit, int amount) {
		AuraPlayerData data = data(p);
		int max = Math.max(1, AuraConfig.MAGE_LEVEL_MAX);
		int before = level(data);
		if (levelEdit) {
			data.mageLevel = Mth.clamp(set ? amount : before + amount, 1, max);
			data.mageXp = 0;
		} else if (set) {
			data.mageXp = Mth.clamp(amount, 0, (int) Math.ceil(xpFor(before)) - 1);
			if (before >= max) data.mageXp = 0;
		} else if (before < max) {
			data.mageXp += amount;
			while (level(data) < max && data.mageXp >= xpFor(level(data))) {
				data.mageXp -= xpFor(level(data));
				data.mageLevel = level(data) + 1;
			}
			if (level(data) >= max) data.mageXp = 0;
		}
		if (data.mageMana >= 0) data.mageMana = Mth.clamp(data.mageMana, 0, maxMana(data));
		AuraState.get(p.getServer()).markDirty();
		if (level(data) > before) levelUp(p, data);
		else sync(p, data, true);
		return "Mana level " + level(data) + ", XP " + fmt1(data.mageXp) + "/" + fmt1(xpFor(level(data)))
				+ ", can carry " + maxMana(data) + " mana (regen " + fmt1(regenPerSecond(data)) + "/s)"
				+ (data.aura == AuraType.MAGE ? "" : " (stored: not Arcane right now)");
	}

	private static String fmt1(double v) {
		return String.format(java.util.Locale.ROOT, "%.1f", v);
	}

	private static void levelUp(ServerPlayer p, AuraPlayerData data) {
		ServerLevel level = p.serverLevel();
		AuraFx.title(p, Component.literal("Mana Level " + level(data)).withStyle(ChatFormatting.BLUE, ChatFormatting.BOLD),
				Component.literal("Your mana pool holds " + maxMana(data) + " now").withStyle(ChatFormatting.GRAY));
		AuraFx.helix(p, AuraFx.dust(CYAN, 1.0f), 24, 0.8, 2.2);
		AuraFx.particles(level, ParticleTypes.ENCHANT, p.getX(), p.getY() + 1.2, p.getZ(), 60, 0.6, 0.8, 0.6, 0.6);
		sound(level, p.position(), AuraSounds.PLAYER_LEVELUP.value(), 0.7f, 1.4f);
		sound(level, p.position(), AuraSounds.AMETHYST_BLOCK_CHIME.value(), 1.6f, 0.8f);
		sync(p, data, true);
	}

	/** Tells the player's HUD their pool, level and progress (only what changed, unless {@code force}). */
	public static void sync(ServerPlayer p, AuraPlayerData data, boolean force) {
		boolean mage = data.aura == AuraType.MAGE;
		// cooldowns off (/aura cooldowns off, the Training Hall): infinite mana, the bar says so
		boolean infinite = mage && p.getServer() != null && free(p);
		double mana = infinite ? maxMana(data) : data.mageMana < 0 ? maxMana(data) : data.mageMana;
		int lvl = level(data);
		double xp = lvl >= AuraConfig.MAGE_LEVEL_MAX ? 1.0 : data.mageXp / xpFor(lvl);
		float turn = PRISMS.containsKey(p.getUUID()) ? (float) Mth.clamp(AuraConfig.MAGE_PRISM_TURN_FACTOR, 0.05, 1.0) : 1f;
		int[] now = {mage ? (int) Math.floor(mana * 10) : -1, maxMana(data), lvl, (int) Math.floor(xp * 100), Math.round(turn * 100), infinite ? 1 : 0};
		int[] was = SENT.get(p.getUUID());
		if (!force && was != null && java.util.Arrays.equals(was, now)) return;
		SENT.put(p.getUUID(), now);
		NetworkHandler.sendMana(p, mage ? (float) mana : -1f, maxMana(data), lvl, (float) xp, turn, infinite ? "inf" : costs(p));
	}

	/** A spell's mana price (0 = not a spell). The Aura Book shows it in place of a cooldown. */
	public static double cost(com.toast.aurapoints.ability.AuraAbilities.Ability a) {
		return switch (a) {
			case ARCANE_BOLT -> AuraConfig.MAGE_BOLT_COST;
			case ARCANE_RAY -> AuraConfig.MAGE_RAY_COST;
			case ARCANE_BARRIER -> AuraConfig.MAGE_BARRIER_COST;
			case ARCANE_ORB -> AuraConfig.MAGE_ORB_COST;
			case LAST_PRISM -> AuraConfig.MAGE_PRISM_COST;
			case MENDING_BOLT -> AuraConfig.MAGE_HEALER_BOLT_COST;
			case PURIFY -> AuraConfig.MAGE_HEALER_PURIFY_COST;
			case SPIRIT_TETHER -> AuraConfig.MAGE_HEALER_TETHER_COST;
			case BLOOM_ORB -> AuraConfig.MAGE_HEALER_BLOOM_COST;
			case SANCTUM -> AuraConfig.MAGE_HEALER_SANCTUM_COST;
			case CHRONO_BOLT -> AuraConfig.MAGE_CHRONO_BOLT_COST;
			case TIME_SKIP -> AuraConfig.MAGE_CHRONO_SKIP_COST;
			case DELAY -> AuraConfig.MAGE_CHRONO_DELAY_COST;
			case TEMPO_FIELD -> AuraConfig.MAGE_CHRONO_BUBBLE_COST;
			case STOPPED_CLOCK -> AuraConfig.MAGE_CHRONO_CLOCK_COST;
			case RUNE_WHIP -> AuraConfig.MAGE_WARDEN_WHIP_COST;
			case WAR_CRY -> AuraConfig.MAGE_WARDEN_CRY_COST;
			case RUNE_WALL -> AuraConfig.MAGE_WARDEN_WALL_COST;
			case RUNE_BOULDER -> AuraConfig.MAGE_WARDEN_BOULDER_COST;
			case AEGIS -> AuraConfig.MAGE_WARDEN_AEGIS_COST;
			case HEX_BOLT -> AuraConfig.MAGE_BLACK_HEX_COST;
			case NO_CLIP -> Math.min(AuraConfig.MAGE_BLACK_PHASE_COST, AuraConfig.MAGE_BLACK_GHOST_COST);
			case CHEAT_DEATH -> AuraConfig.MAGE_BLACK_CHEAT_COST;
			case THEFT -> AuraConfig.MAGE_BLACK_STEAL_COST;
			case ELEMENT_BOLT -> AuraConfig.MAGE_ELEM_ROLL_COST;
			case PAGE_TURN -> AuraConfig.MAGE_ELEM_PAGE_COST;
			case KEEP -> AuraConfig.MAGE_ELEM_KEEP_COST;
			case CONJURE -> AuraConfig.MAGE_ELEM_CONJURE_COST;
			case SOUL_BOLT -> AuraConfig.MAGE_SUMMON_BOLT_COST;
			case POUNCE -> AuraConfig.MAGE_SUMMON_POUNCE_COST;
			case BONE_WARD -> AuraConfig.MAGE_SUMMON_WARD_COST;
			case RAISE -> AuraConfig.MAGE_SUMMON_SMALL_COST;
			case SOUL_RITUAL -> AuraConfig.MAGE_SUMMON_RITUAL_COST;
			case BLOOD_BOIL -> AuraConfig.MAGE_BLOOD_BOIL_COST;
			case BLOOD_WARD -> AuraConfig.MAGE_BLOOD_WARD_COST;
			case BLOOD_PACT -> AuraConfig.MAGE_BLOOD_PACT_COST;
			case BORROWED_TIME -> AuraConfig.MAGE_BLOOD_TIME_COST;
			default -> 0;
		};
	}

	/**
	 * The spells' mana costs for the HUD: bolt, barrier, orb, prism, ray (a Healer's: Mending Bolt, Spirit Tether, Bloom Orb,
	 * Sanctum, Purify; a Chronomancer's: Chrono Bolt, Delay, Tempo Field, Stopped Clock, Time Skip; a Warden's: Rune Whip,
	 * Rune Wall, Rune Boulder, Aegis, War Cry; a Black Mage's: Hex Bolt, Cheat Death, Theft, Forbidden Rite (0: it costs
	 * health), No-clip's Phase). Positional: the client maps them in ClientAuraState.manaCost.
	 */
	private static String costs(ServerPlayer p) {
		// a Blood Mage's lance costs health, so 0 mana
		if (Branch.is(p, Branch.BLOOD_MAGE)) {
			return "0," + Math.round(price(p, Ability.BLOOD_WARD, AuraConfig.MAGE_BLOOD_WARD_COST)) + "," + Math.round(price(p, Ability.BLOOD_PACT, AuraConfig.MAGE_BLOOD_PACT_COST))
					+ "," + Math.round(price(p, Ability.BORROWED_TIME, AuraConfig.MAGE_BLOOD_TIME_COST)) + "," + Math.round(price(p, Ability.BLOOD_BOIL, AuraConfig.MAGE_BLOOD_BOIL_COST));
		}
		if (Branch.is(p, Branch.SUMMONER)) {
			return Math.round(price(p, Ability.SOUL_BOLT, AuraConfig.MAGE_SUMMON_BOLT_COST)) + "," + Math.round(price(p, Ability.BONE_WARD, AuraConfig.MAGE_SUMMON_WARD_COST)) + "," + Math.round(price(p, Ability.RAISE, AuraConfig.MAGE_SUMMON_SMALL_COST))
					+ "," + Math.round(price(p, Ability.SOUL_RITUAL, AuraConfig.MAGE_SUMMON_RITUAL_COST)) + "," + Math.round(price(p, Ability.POUNCE, AuraConfig.MAGE_SUMMON_POUNCE_COST));
		}
		if (Branch.is(p, Branch.ELEMENTALIST)) {
			return Math.round(price(p, Ability.ELEMENT_BOLT, AuraConfig.MAGE_ELEM_ROLL_COST)) + "," + Math.round(price(p, Ability.KEEP, AuraConfig.MAGE_ELEM_KEEP_COST)) + "," + Math.round(price(p, Ability.CONJURE, AuraConfig.MAGE_ELEM_CONJURE_COST))
					+ ",0," + Math.round(price(p, Ability.PAGE_TURN, AuraConfig.MAGE_ELEM_PAGE_COST));
		}
		if (Branch.is(p, Branch.BLACK_MAGE)) {
			return Math.round(price(p, Ability.HEX_BOLT, AuraConfig.MAGE_BLACK_HEX_COST)) + "," + Math.round(price(p, Ability.CHEAT_DEATH, AuraConfig.MAGE_BLACK_CHEAT_COST)) + ","
					+ Math.round(price(p, Ability.THEFT, AuraConfig.MAGE_BLACK_STEAL_COST)) + ",0," + Math.round(price(p, Ability.NO_CLIP, AuraConfig.MAGE_BLACK_PHASE_COST));
		}
		if (Branch.is(p, Branch.WARDEN)) {
			return Math.round(price(p, Ability.RUNE_WHIP, AuraConfig.MAGE_WARDEN_WHIP_COST)) + "," + Math.round(price(p, Ability.RUNE_WALL, AuraConfig.MAGE_WARDEN_WALL_COST)) + ","
					+ Math.round(price(p, Ability.RUNE_BOULDER, AuraConfig.MAGE_WARDEN_BOULDER_COST)) + "," + Math.round(price(p, Ability.AEGIS, AuraConfig.MAGE_WARDEN_AEGIS_COST)) + "," + Math.round(price(p, Ability.WAR_CRY, AuraConfig.MAGE_WARDEN_CRY_COST));
		}
		if (Branch.is(p, Branch.CHRONOMANCER)) {
			return Math.round(price(p, Ability.CHRONO_BOLT, AuraConfig.MAGE_CHRONO_BOLT_COST)) + "," + Math.round(price(p, Ability.DELAY, AuraConfig.MAGE_CHRONO_DELAY_COST)) + ","
					+ Math.round(price(p, Ability.TEMPO_FIELD, AuraConfig.MAGE_CHRONO_BUBBLE_COST)) + "," + Math.round(price(p, Ability.STOPPED_CLOCK, AuraConfig.MAGE_CHRONO_CLOCK_COST)) + "," + Math.round(price(p, Ability.TIME_SKIP, AuraConfig.MAGE_CHRONO_SKIP_COST));
		}
		if (Branch.is(p, Branch.HEALER)) {
			return Math.round(price(p, Ability.MENDING_BOLT, AuraConfig.MAGE_HEALER_BOLT_COST)) + "," + Math.round(price(p, Ability.SPIRIT_TETHER, AuraConfig.MAGE_HEALER_TETHER_COST)) + ","
					+ Math.round(price(p, Ability.BLOOM_ORB, AuraConfig.MAGE_HEALER_BLOOM_COST)) + "," + Math.round(price(p, Ability.SANCTUM, AuraConfig.MAGE_HEALER_SANCTUM_COST)) + "," + Math.round(price(p, Ability.PURIFY, AuraConfig.MAGE_HEALER_PURIFY_COST));
		}
		return Math.round(price(p, Ability.ARCANE_BOLT, AuraConfig.MAGE_BOLT_COST)) + "," + Math.round(price(p, Ability.ARCANE_BARRIER, AuraConfig.MAGE_BARRIER_COST)) + ","
				+ Math.round(price(p, Ability.ARCANE_ORB, AuraConfig.MAGE_ORB_COST)) + "," + Math.round(price(p, Ability.LAST_PRISM, AuraConfig.MAGE_PRISM_COST)) + "," + Math.round(price(p, Ability.ARCANE_RAY, AuraConfig.MAGE_RAY_COST));
	}

	/** Every server tick for every player: regen, Focus, the wand back after the Prism. */
	public static void tickPassives(ServerPlayer p, AuraPlayerData data, long now) {
		if (data.aura != AuraType.MAGE) {
			if (SENT.containsKey(p.getUUID()) && SENT.get(p.getUUID())[0] != -1) sync(p, data, true);
			return;
		}
		if (!data.mageWandGiven && p.isAlive()) giveWand(p, data);
		UUID id = p.getUUID();
		boolean channeling = BOLTS.containsKey(id) || ORBS.containsKey(id) || PRISMS.containsKey(id) || RAYS.containsKey(id) || Chronomancer.channeling(p);
		boolean focus = p.isShiftKeyDown() && p.isAlive() && !p.isSpectator() && !channeling;
		double max = maxMana(data), mana = data.mageMana < 0 ? max : data.mageMana;
		if (!channeling && mana < max) {
			Long spent = LAST_SPEND.get(id);
			long since = spent == null || now < spent ? Long.MAX_VALUE : now - spent;
			// Focus shortens the wait after a spell, it doesn't skip it (no sneak-casting on free mana)
			boolean waited = since >= Math.max(0, focus ? AuraConfig.MAGE_FOCUS_DELAY_TICKS : AuraConfig.MAGE_REGEN_DELAY_TICKS);
			if (waited) {
				double perTick = regenPerSecond(data) / 20.0 * (focus ? Math.max(1.0, AuraConfig.MAGE_FOCUS_REGEN_FACTOR) : 1.0) * Chronomancer.regenFactor(p);
				data.mageMana = Math.min(max, mana + perTick);
				if (focus) addXp(p, data, AuraConfig.MAGE_FOCUS_XP_PER_SECOND / 20.0);
				if (now % 20 == 0) AuraState.get(p.getServer()).markDirty();
			}
		} else if (data.mageMana > max) {
			data.mageMana = max;
		}
		if (focus && now % 4 == 0 && !p.isInvisible()) focusFx(p, mana < max);
		if (now % 2 == 0) sync(p, data, false);
		if (now % 20 == 7 && !PRISMS.containsKey(id)) refreshStaffs(p);
	}

	/** Focusing: motes of mana drift up and in around you (brighter while the pool still fills). */
	private static void focusFx(ServerPlayer p, boolean filling) {
		ServerLevel level = p.serverLevel();
		var r = p.getRandom();
		double a = r.nextDouble() * Math.PI * 2, d = 0.9 + r.nextDouble() * 0.5;
		double x = p.getX() + Math.cos(a) * d, z = p.getZ() + Math.sin(a) * d, y = p.getY() + 0.2 + r.nextDouble() * 1.2;
		Vec3 to = AuraFx.chest(p).subtract(x, y, z).normalize();
		// count 0: the offsets are the mote's direction
		AuraFx.particles(level, filling ? AuraFx.dust(CYAN, 0.7f) : AuraFx.dust(VIOLET, 0.5f), x, y, z, 1, 0, 0, 0, 0);
		AuraFx.particles(level, ParticleTypes.ENCHANT, x, y + 0.6, z, 0, to.x, to.y, to.z, 0.6);
	}

	// ---------------------------------------------------------------
	// The wand
	// ---------------------------------------------------------------

	public static boolean isWand(ItemStack stack) {
		return !stack.isEmpty() && stack.is(com.toast.aurapoints.AuraPoints.APPRENTICE_WAND.get());
	}

	/** The staff in either hand (5.63.0: the off-hand counts too). */
	public static boolean holdsStaff(ServerPlayer p) {
		return isWand(p.getMainHandItem()) || isWand(p.getOffhandItem());
	}

	/** True with the staff in a hand; otherwise tells the player. */
	static boolean wandReady(ServerPlayer p) {
		if (holdsStaff(p)) return true;
		p.displayClientMessage(Component.literal("Hold your Apprentice Staff (either hand) to cast that (lost it? /aura wand)").withStyle(ChatFormatting.BLUE), true);
		return false;
	}

	/** The free wand a new Mage gets (once; /aura wand gives another if it is gone). */
	private static void giveWand(ServerPlayer p, AuraPlayerData data) {
		data.mageWandGiven = true;
		AuraState.get(p.getServer()).markDirty();
		if (hasWand(p)) return;
		ItemStack wand = newStaff(p);
		if (!p.getInventory().add(wand)) p.drop(wand, false);
		p.sendSystemMessage(Component.literal("You got an Apprentice Staff: right-click for Arcane Bolt; your Arcane keys need it in either hand.")
				.withStyle(ChatFormatting.BLUE));
	}

	/** A new staff already in the player's branch look. */
	private static ItemStack newStaff(ServerPlayer p) {
		ItemStack wand = new ItemStack(com.toast.aurapoints.AuraPoints.APPRENTICE_WAND.get());
		int look = staffLook(Branch.current(p));
		if (look != 0) wand.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(look));
		return wand;
	}

	private static boolean hasWand(ServerPlayer p) {
		for (ItemStack s : p.getInventory().items) if (isWand(s)) return true;
		for (ItemStack s : p.getInventory().offhand) if (isWand(s)) return true;
		return false;
	}

	/** /aura wand: a new wand if the Mage has none. Returns what to tell them. */
	public static String wandCommand(ServerPlayer p) {
		AuraPlayerData data = data(p);
		if (data.aura != AuraType.MAGE) return "Only an Arcane aura can carry an Apprentice Staff.";
		if (hasWand(p)) return "You already carry an Apprentice Staff.";
		ItemStack wand = newStaff(p);
		if (!p.getInventory().add(wand)) p.drop(wand, false);
		data.mageWandGiven = true;
		AuraState.get(p.getServer()).markDirty();
		return "Here is a new Apprentice Staff.";
	}

	/**
	 * Every staff in the inventory shows the Mage's branch (5.72.2; also brings the staff back after the Last Prism put
	 * it away). Only touches stacks whose look is wrong, so the inventory isn't resent every second.
	 */
	static void refreshStaffs(ServerPlayer p) {
		int look = staffLook(Branch.current(p));
		// 5.79.0: the whip in hand shows its lash-out model while a Rune Whip lash is out
		boolean out = look == staffLook(Branch.WARDEN) && Warden.lashOut(p);
		ItemStack held = isWand(p.getMainHandItem()) ? p.getMainHandItem() : p.getOffhandItem();
		var inv = p.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) {
			ItemStack s = inv.getItem(i);
			if (!isWand(s)) continue;
			int want = out && s == held ? WHIP_OUT : look;
			CustomModelData cmd = s.get(DataComponents.CUSTOM_MODEL_DATA);
			int has = cmd == null ? 0 : cmd.value();
			if (has == want) continue;
			if (want == 0) s.remove(DataComponents.CUSTOM_MODEL_DATA);
			else s.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(want));
		}
	}

	/** How far the staff's head sits beyond the hand, in blocks (the held model's length above the grip). */
	private static final double STAFF_TIP = 0.79; // 5.72.3: the grip moved 5 px (0.31 blocks) up the staff

	/** +1 when the staff is in the right arm, -1 in the left (off-hand of a right-handed player, or a left-handed main hand). */
	private static double staffSide(ServerPlayer p) {
		boolean inMain = isWand(p.getMainHandItem());
		boolean rightHanded = p.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT;
		return (inMain ? rightHanded : !rightHanded) ? 1 : -1;
	}

	/**
	 * The aimed staff (5.72.5, Toast: spells must "really go from the staff"): the staff itself points at the target and the
	 * crystal is where bolts, Mending Bolts and tethers start. {@code STAFF_AIM_TILT} tips the staff up from the aim, in
	 * radians: 0 = leveled like a spear, ~0.8 = thrust forward and up. The client's pose (BendingAnimation WAND_POINT and
	 * the bolt gestures) reads the same value, so the drawn crystal and this point agree.
	 */
	public static float STAFF_AIM_TILT = 0.8f; // Toast picked the forward thrust (45 degrees) over leveled (0) from client shots
	/** Shoulder to grip, and grip to crystal, in blocks along the arm and the staff (measured on the 5.72.3 model in a client). */
	public static double STAFF_ARM = 0.62, STAFF_REACH = 1.3;

	/**
	 * Where the crystal of the aimed staff is: the arm swings so the staff in the hand points along the look tipped up by
	 * {@code tilt} (an arm held at angle a holds the staff at a + 90 degrees). {@code side} +1 = right arm. Shared with the client.
	 */
	public static Vec3 aimedTip(Vec3 feet, float yawDeg, float pitchDeg, boolean crouching, double side, float tilt) {
		double yaw = yawDeg * Mth.DEG_TO_RAD;
		Vec3 forward = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
		Vec3 right = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw));
		double elev = -pitchDeg * Mth.DEG_TO_RAD + tilt;
		Vec3 staff = forward.scale(Math.cos(elev)).add(0, Math.sin(elev), 0);
		Vec3 arm = forward.scale(Math.sin(elev)).add(0, -Math.cos(elev), 0);
		Vec3 shoulder = feet.add(0, crouching ? 1.15 : 1.37, 0).add(right.scale(0.31 * side));
		return shoulder.add(arm.scale(STAFF_ARM)).add(staff.scale(STAFF_REACH));
	}

	/** The crystal of the staff aimed at the look (bolts, Mending Bolt, tethers start here). */
	static Vec3 tipPointed(ServerPlayer p) {
		return aimedTip(p.position(), p.getYHeadRot(), p.getXRot(), p.isShiftKeyDown(), staffSide(p), STAFF_AIM_TILT);
	}

	/** The look tipped up by {@code degrees}. */
	private static Vec3 raised(ServerPlayer p, double degrees) {
		float yaw = p.getYRot() * Mth.DEG_TO_RAD, pitch = (float) (p.getXRot() - degrees) * Mth.DEG_TO_RAD;
		return new Vec3(-Mth.sin(yaw) * Mth.cos(pitch), -Mth.sin(pitch), Mth.cos(yaw) * Mth.cos(pitch));
	}

	/** Above the crystal of the raised wand (the forming orb). */
	static Vec3 orbSpot(ServerPlayer p, double size) {
		float yaw = p.getYRot() * Mth.DEG_TO_RAD;
		Vec3 right = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw));
		Vec3 shoulder = p.position().add(0, p.isShiftKeyDown() ? 1.15 : 1.37, 0).add(right.scale(0.31 * staffSide(p)));
		// the arm raised 25 degrees above the aim, the staff along it: the orb grows just past its head
		Vec3 up = raised(p, 25);
		return shoulder.add(up.scale(0.72 + STAFF_TIP + 0.1 + size * 0.25));
	}

	// ---------------------------------------------------------------
	// Targets and damage
	// ---------------------------------------------------------------

	/** What the bolt locks onto: the entity under the crosshair, else the one nearest it within MAGE_BOLT_LOCK_DEGREES, in sight. */
	static LivingEntity lockOn(ServerPlayer p, double range) {
		ServerLevel level = p.serverLevel();
		Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
		Vec3 end = eye.add(look.scale(range));
		HitResult wall = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		var direct = ProjectileUtil.getEntityHitResult(level, p, eye, wall.getLocation(), new AABB(eye, wall.getLocation()).inflate(1.0),
				e -> Handhelds.enemy(p, e), 0.3f);
		if (direct != null && direct.getEntity() instanceof LivingEntity l) return l;
		double cos = Math.cos(Math.toRadians(Math.max(0.5, AuraConfig.MAGE_BOLT_LOCK_DEGREES)));
		LivingEntity best = null;
		double bestDot = cos;
		for (LivingEntity e : Handhelds.enemies(p, level, eye.add(look.scale(range / 2)), range / 2 + 1)) {
			HitOrigin.mark(e, eye);
			Vec3 to = AuraFx.chest(e).subtract(eye);
			double len = to.length();
			if (len < 1.0e-3 || len > range) continue;
			double dot = to.scale(1 / len).dot(look);
			if (dot <= bestDot) continue;
			if (level.clip(new ClipContext(eye, AuraFx.chest(e), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getType() != HitResult.Type.MISS) continue;
			best = e;
			bestDot = dot;
		}
		return best;
	}

	/** Spell damage with mana XP for the hit (and the kill). True if the hit landed (see Handhelds.hurt). */
	static boolean hit(ServerPlayer p, LivingEntity target, float damage) {
		if (!target.isAlive() || damage <= 0) return false;
		damage *= BloodMage.power(p);
		boolean landed = Handhelds.hurt(p, target, damage);
		if (landed) {
			SpellMark.struck(p, target);
			BloodMage.dealt(p, damage);
		}
		AuraPlayerData data = data(p);
		if (target instanceof ArmorStand) return landed;
		addXp(p, data, AuraConfig.MAGE_XP_PER_HIT);
		if (!target.isAlive()) addXp(p, data, AuraConfig.MAGE_XP_PER_KILL);
		return landed;
	}

	/** A jagged arc of light from {@code from} to {@code to}. */
	private static void arc(ServerLevel level, Vec3 from, Vec3 to, float scale) {
		Vec3 d = to.subtract(from);
		double len = d.length();
		if (len < 1.0e-3) return;
		int n = Math.max(3, (int) (len * 2.2));
		var r = level.getRandom();
		Vec3 prev = from;
		for (int i = 1; i <= n; i++) {
			double t = i / (double) n;
			double jitter = i == n ? 0 : 0.22 * Math.sin(t * Math.PI);
			Vec3 at = from.add(d.scale(t)).add((r.nextDouble() - 0.5) * jitter * 2, (r.nextDouble() - 0.5) * jitter * 2, (r.nextDouble() - 0.5) * jitter * 2);
			AuraFx.line(level, prev, at, AuraFx.dust(i % 2 == 0 ? CYAN : PALE, scale * 1.3f), 4);
			prev = at;
		}
		AuraFx.particles(level, ParticleTypes.ELECTRIC_SPARK, to.x, to.y, to.z, 6, 0.15, 0.15, 0.15, 0.2);
	}

	// ---------------------------------------------------------------
	// Arcane Bolt: tap = quick shock, hold = charged (lone bonus or chain)
	// ---------------------------------------------------------------

	private static final class Bolt {
		final long started;
		/** A Healer's Mending Bolt (green-gold, heals; fired by Healer.fireBolt). */
		final boolean healer;
		/** A Chronomancer's Chrono Bolt (brass-gold, slows; held = Stasis; fired by Chronomancer.fireBolt). */
		final boolean chrono;
		/** A Warden's Rune Whip (a chain lash: shackle; held = Drag; fired by Warden.fireBolt). */
		final boolean warden;
		/** A Black Mage's Hex Bolt (held = Drain Life, a channel while held; BlackMage.fireBolt / drainTick). */
		final boolean black;
		/** An Elementalist's Tome Bolt (tap = roll, held = cast the rolled ability at full power; Elementalist.fireBolt). */
		final boolean elem;
		/** A Summoner's Soul Bolt (its kills rise as minions; Summoner.fireBolt). */
		boolean summon;
		/** A Blood Mage's Blood Lance (paid with health, also while held; BloodMage.fireLance). */
		boolean blood;
		int t;
		boolean charged;

		Bolt(long started, boolean healer, boolean chrono, boolean warden, boolean black, boolean elem) {
			this.started = started;
			this.healer = healer;
			this.chrono = chrono;
			this.warden = warden;
			this.black = black;
			this.elem = elem;
		}

		Ability ability() {
			return healer ? Ability.MENDING_BOLT : chrono ? Ability.CHRONO_BOLT : warden ? Ability.RUNE_WHIP : black ? Ability.HEX_BOLT : elem ? Ability.ELEMENT_BOLT
					: summon ? Ability.SOUL_BOLT : blood ? Ability.BLOOD_LANCE : Ability.ARCANE_BOLT;
		}
	}

	private static final Map<UUID, Bolt> BOLTS = new HashMap<>();

	/** The staff's right-click (item/ApprenticeStaffItem): the same holds as an ability key, then the bolt. */
	public static boolean boltPress(ServerPlayer p, long now) {
		if (BOLTS.containsKey(p.getUUID()) || busy(p)) return false;
		boolean healer = p.getServer() != null && AuraAbilities.hasAbility(data(p), Ability.MENDING_BOLT);
		boolean chrono = !healer && p.getServer() != null && AuraAbilities.hasAbility(data(p), Ability.CHRONO_BOLT);
		boolean warden = !healer && !chrono && p.getServer() != null && AuraAbilities.hasAbility(data(p), Ability.RUNE_WHIP);
		boolean black = !healer && !chrono && !warden && p.getServer() != null && AuraAbilities.hasAbility(data(p), Ability.HEX_BOLT);
		boolean elem = !healer && !chrono && !warden && !black && p.getServer() != null && AuraAbilities.hasAbility(data(p), Ability.ELEMENT_BOLT);
		boolean summon = !healer && !chrono && !warden && !black && !elem && p.getServer() != null && AuraAbilities.hasAbility(data(p), Ability.SOUL_BOLT);
		boolean blood = !healer && !chrono && !warden && !black && !elem && !summon && p.getServer() != null && AuraAbilities.hasAbility(data(p), Ability.BLOOD_LANCE);
		if (p.getServer() == null || !healer && !chrono && !warden && !black && !elem && !summon && !blood && !AuraAbilities.hasAbility(data(p), Ability.ARCANE_BOLT)) {
			p.displayClientMessage(Component.literal("Only an Arcane aura can cast with the Apprentice Staff.").withStyle(ChatFormatting.BLUE), true);
			return false;
		}
		if (IceSpike.isFrozen(p) || Stun.isBusy(p) || Entanglement.isEntangled(p) || com.toast.aurapoints.arena.Duel.holdsStill(p)) return false;
		double cost = healer ? AuraConfig.MAGE_HEALER_BOLT_COST : chrono ? AuraConfig.MAGE_CHRONO_BOLT_COST
				: warden ? AuraConfig.MAGE_WARDEN_WHIP_COST : black ? AuraConfig.MAGE_BLACK_HEX_COST : elem ? 0 : summon ? AuraConfig.MAGE_SUMMON_BOLT_COST : AuraConfig.MAGE_BOLT_COST;
		cost = price(p, healer ? Ability.MENDING_BOLT : chrono ? Ability.CHRONO_BOLT : warden ? Ability.RUNE_WHIP : black ? Ability.HEX_BOLT : summon ? Ability.SOUL_BOLT : Ability.ARCANE_BOLT, cost);
		if (!castReady(p, now) || !wandReady(p)) return false;
		// a Summoner aiming at one of their own minions heals it instead (its own price, no bolt)
		if (summon && Summoner.healPress(p, now)) {
			casted(p, now);
			return true;
		}
		if (blood ? !BloodMage.lancePress(p) : !spend(p, cost)) return false;
		casted(p, now);
		Bolt bolt = new Bolt(now, healer, chrono, warden, black, elem);
		bolt.summon = summon;
		bolt.blood = blood;
		BOLTS.put(p.getUUID(), bolt);
		NetworkHandler.sendBendAnim(p, BendingAnimPacket.WAND_POINT);
		return true;
	}

	public static void boltRelease(ServerPlayer p, long now) {
		Bolt b = BOLTS.remove(p.getUUID());
		if (b != null) fireBolt(p, b, now);
	}

	/** Returns false once the bolt is fired or dropped. */
	private static boolean tickBolt(ServerPlayer p, Bolt b, long now) {
		if (!p.isAlive() || !holdsStaff(p) || !AuraAbilities.hasAbility(data(p), b.ability())) {
			NetworkHandler.sendBendAnim(p, BendingAnimPacket.NONE);
			return false;
		}
		b.t++;
		ServerLevel level = p.serverLevel();
		Vec3 tip = tipPointed(p);
		// a Black Mage's held bolt is Drain Life: a channel with its own drain and length, ended by the release
		if (b.black && b.t >= Math.max(1, AuraConfig.MAGE_BOLT_HOLD_TICKS)) {
			b.charged = true;
			if (BlackMage.drainTick(p, b.t - Math.max(1, AuraConfig.MAGE_BOLT_HOLD_TICKS), tip, now)) return true;
			BlackMage.drainEnd(p);
			NetworkHandler.sendBendAnim(p, BendingAnimPacket.NONE);
			return false;
		}
		// an Elementalist's held bolt costs nothing while held (the cast pays when it goes off): the book charges, the release casts
		if (b.elem) {
			if (b.t >= Math.max(1, AuraConfig.MAGE_BOLT_HOLD_TICKS)) {
				b.charged = true;
				Elementalist.chargeFx(level, tip, p, b.t);
			}
			if (b.t >= AuraAbilities.holdLimit(p, Math.max(AuraConfig.MAGE_BOLT_HOLD_TICKS + 1, AuraConfig.MAGE_BOLT_MAX_HOLD_TICKS))) {
				fireBolt(p, b, now);
				return false;
			}
			return true;
		}
		// a Blood Mage's held lance drains health, not mana; what it took is its charge
		if (b.blood) {
			int hold = Math.max(1, AuraConfig.MAGE_BOLT_HOLD_TICKS);
			if (b.t >= hold) {
				b.charged = true;
				SpellMark.aimedAt(p, Math.max(4, AuraConfig.MAGE_BLOOD_LANCE_RANGE), b.t);
				if (!BloodMage.lanceCharge(p, tip, b.t) || b.t >= AuraAbilities.holdLimit(p, Math.max(hold + 1, AuraConfig.MAGE_BOLT_MAX_HOLD_TICKS))) {
					fireBolt(p, b, now);
					return false;
				}
			} else if (b.t % 3 == 0) AuraFx.particles(level, AuraFx.dust(BloodMage.BLOOD, 0.6f), tip.x, tip.y, tip.z, 1, 0.03, 0.03, 0.03, 0);
			return true;
		}
		// held: mana drains from the first tick (a quick tap costs a little more than its price, a charge a lot more)
		if (!drain(p, price(p, b.ability(), AuraConfig.MAGE_BOLT_DRAIN)) || b.t >= AuraAbilities.holdLimit(p, Math.max(AuraConfig.MAGE_BOLT_HOLD_TICKS + 1, AuraConfig.MAGE_BOLT_MAX_HOLD_TICKS))) {
			fireBolt(p, b, now);
			return false;
		}
		if (b.t >= Math.max(1, AuraConfig.MAGE_BOLT_HOLD_TICKS)) {
			if (!b.charged) {
				b.charged = true;
				sound(level, tip, AuraSounds.CHARGE_THUNDER.value(), 0.6f, 1.6f);
			}
			SpellMark.aimedAt(p, Math.max(4, AuraConfig.MAGE_BOLT_RANGE), b.t);
			// charging: sparks gather on the crystal (a Healer's: leaves of light and a slow green-gold swirl)
			if (b.healer) {
				Healer.chargeFx(level, tip, b.t);
			} else if (b.chrono) {
				Chronomancer.chargeFx(level, tip, b.t);
			} else if (b.warden) {
				Warden.chargeFx(level, tip, b.t);
				Warden.reelHeld(p, now);
			} else if (b.summon) {
				Summoner.chargeFx(level, tip, b.t);
			} else {
				AuraFx.particles(level, ParticleTypes.ELECTRIC_SPARK, tip.x, tip.y, tip.z, 2, 0.08, 0.08, 0.08, 0.05);
				if (b.t % 2 == 0) AuraFx.particles(level, AuraFx.dust(CYAN, 0.6f), tip.x, tip.y, tip.z, 1, 0.05, 0.05, 0.05, 0);
			}
		} else if (b.t % 3 == 0) {
			AuraFx.particles(level, AuraFx.dust(b.healer ? Healer.GREEN : b.chrono ? Chronomancer.BRASS : b.warden ? Warden.RUNE : b.black ? BlackMage.HEX : b.summon ? Summoner.SOUL : VIOLET, 0.5f), tip.x, tip.y, tip.z, 1, 0.03, 0.03, 0.03, 0);
		}
		return true;
	}

	private static void fireBolt(ServerPlayer p, Bolt b, long now) {
		if (!b.charged && !b.elem) WaveEcho.cast(p, b.ability(), () -> fireBolt(p, b, now(p)));
		if (b.healer) {
			Healer.fireBolt(p, b.charged, tipPointed(p), now);
			return;
		}
		if (b.chrono) {
			Chronomancer.fireBolt(p, b.charged, tipPointed(p), now);
			return;
		}
		if (b.warden) {
			Warden.fireBolt(p, b.charged, tipPointed(p), now);
			return;
		}
		if (b.black) {
			BlackMage.fireBolt(p, b.charged, tipPointed(p), now);
			return;
		}
		if (b.elem) {
			Elementalist.fireBolt(p, b.charged, now);
			return;
		}
		if (b.blood) {
			int hold = Math.max(1, AuraConfig.MAGE_BOLT_HOLD_TICKS);
			double charge = !b.charged ? 0 : Mth.clamp((b.t - hold + 1) / (double) Math.max(1, AuraConfig.MAGE_BOLT_MAX_HOLD_TICKS - hold + 1), 0, 1);
			BloodMage.fireLance(p, charge, tipPointed(p), now);
			return;
		}
		if (b.summon) {
			Summoner.fireBolt(p, b.charged, tipPointed(p), now);
			return;
		}
		ServerLevel level = p.serverLevel();
		Vec3 tip = tipPointed(p);
		double range = Math.max(4, AuraConfig.MAGE_BOLT_RANGE);
		LivingEntity target = lockOn(p, range);
		boolean charged = b.charged;
		float boost = AuraFx.boost;
		AuraFx.boost = Mastery.particleBoost(p);
		try {
			if (target == null) {
				// nothing to lock onto: the shock grounds where you point
				Vec3 eye = p.getEyePosition();
				Vec3 to = level.clip(new ClipContext(eye, eye.add(p.getLookAngle().scale(range)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getLocation();
				arc(level, tip, to, charged ? 1.0f : 0.7f);
			} else if (!charged) {
				arc(level, tip, AuraFx.chest(target), 0.7f);
				hit(p, target, AuraConfig.MAGE_BOLT_DAMAGE);
			} else {
				// the charged bolt: alone, the target takes it all (and more); with company it jumps on and the damage is shared
				List<LivingEntity> chain = new ArrayList<>();
				chain.add(target);
				LivingEntity from = target;
				double r = Math.max(0.5, AuraConfig.MAGE_BOLT_CHAIN_RADIUS);
				while (chain.size() <= Math.max(0, AuraConfig.MAGE_BOLT_CHAIN_TARGETS)) {
					LivingEntity next = null;
					double best = Double.MAX_VALUE;
					for (LivingEntity e : Handhelds.enemies(p, level, AuraFx.chest(from), r)) {
						if (chain.contains(e)) continue;
						double d = e.distanceToSqr(from);
						if (d < best) {
							best = d;
							next = e;
						}
					}
					if (next == null) break;
					chain.add(next);
					from = next;
				}
				Vec3 prev = tip;
				if (chain.size() == 1) {
					arc(level, prev, AuraFx.chest(target), 1.2f);
					hit(p, target, (float) (AuraConfig.MAGE_BOLT_CHARGED_DAMAGE * Math.max(1.0, AuraConfig.MAGE_BOLT_LONE_FACTOR)));
					Vec3 c = AuraFx.chest(target);
					AuraFx.particles(level, ParticleTypes.FLASH, c.x, c.y, c.z, 1, 0, 0, 0, 0);
				} else {
					float each = AuraConfig.MAGE_BOLT_CHARGED_DAMAGE / chain.size();
					for (LivingEntity e : chain) {
						Vec3 c = AuraFx.chest(e);
						arc(level, prev, c, 1.0f);
						HitOrigin.mark(e, prev);
						hit(p, e, each);
						prev = c;
					}
				}
			}
		} finally {
			AuraFx.boost = boost;
		}
		sound(level, tip, AuraSounds.LIGHTNING_BOLT_IMPACT.value(), charged ? 0.7f : 0.35f, charged ? 1.5f : 1.9f);
		sound(level, tip, AuraSounds.AMETHYST_BLOCK_HIT.value(), 1.2f, charged ? 0.9f : 1.4f);
		NetworkHandler.sendBendAnim(p, BendingAnimPacket.NONE);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_MAGE, charged ? 1 : 0);
		AuraAbilities.markUsed(p, Ability.ARCANE_BOLT, now);
	}

	// ---------------------------------------------------------------
	// Arcane Ray (key 1): tap = a beam from the sky onto the target; hold = a ritual circle on the ground, then a big beam
	// ---------------------------------------------------------------

	private static final class Ray {
		int t;
		Vec3 spot;
	}

	private static final Map<UUID, Ray> RAYS = new HashMap<>();

	static boolean rayPress(ServerPlayer p, long now) {
		if (RAYS.containsKey(p.getUUID()) || busy(p)) return false;
		if (!castReady(p, now) || !wandReady(p) || !spend(p, price(p, Ability.ARCANE_RAY, AuraConfig.MAGE_RAY_COST))) return false;
		casted(p, now);
		Ray r = new Ray();
		r.spot = raySpot(p);
		RAYS.put(p.getUUID(), r);
		return true;
	}

	public static void rayRelease(ServerPlayer p, long now) {
		Ray r = RAYS.remove(p.getUUID());
		if (r != null) fireRay(p, r, now);
	}

	/** 0 (a tap) .. 1 (held as long as it gets). */
	private static double rayCharge(Ray r) {
		int min = Math.max(1, AuraConfig.MAGE_RAY_HOLD_TICKS), max = Math.max(min + 1, AuraConfig.MAGE_RAY_MAX_HOLD_TICKS);
		return r.t < min ? 0 : Mth.clamp((r.t - min) / (double) (max - min), 0, 1);
	}

	/** Where the ray lands: the feet of the enemy you aim at (locked on), else the ground under the crosshair. */
	private static Vec3 raySpot(ServerPlayer p) {
		double range = Math.max(4, AuraConfig.MAGE_RAY_RANGE);
		LivingEntity target = lockOn(p, range);
		if (target != null) return target.position();
		Vec3 eye = p.getEyePosition();
		HitResult hit = p.level().clip(new ClipContext(eye, eye.add(p.getLookAngle().scale(range)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		Vec3 at = hit.getLocation();
		// aimed into the air or the sky: it still lands on the ground, straight under that point
		HitResult down = p.level().clip(new ClipContext(at, at.add(0, -160, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		if (down.getType() != HitResult.Type.MISS) return down.getLocation();
		// nothing under it (the void, a sky island's edge): the ground under the player instead
		HitResult mine = p.level().clip(new ClipContext(p.position(), p.position().add(0, -160, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		return mine.getType() != HitResult.Type.MISS ? mine.getLocation() : p.position();
	}

	/** Returns false once the ray was cast or dropped. */
	private static boolean tickRay(ServerPlayer p, Ray r, long now) {
		if (!p.isAlive() || !holdsStaff(p) || !AuraAbilities.hasAbility(data(p), Ability.ARCANE_RAY)) {
			NetworkHandler.sendBendAnim(p, BendingAnimPacket.NONE);
			return false;
		}
		r.t++;
		int min = Math.max(1, AuraConfig.MAGE_RAY_HOLD_TICKS);
		if (r.t < min) return true;
		if (r.t == min) {
			// held: the staff goes up to the sky and the circle appears where it will strike
			NetworkHandler.sendBendAnim(p, BendingAnimPacket.WAND_RAISE);
			sound(p.serverLevel(), p.position(), AuraSounds.EVOKER_PREPARE_ATTACK.value(), 0.8f, 1.3f);
		}
		boolean growing = r.t < Math.max(min + 1, AuraConfig.MAGE_RAY_MAX_HOLD_TICKS);
		if (growing && !drain(p, price(p, Ability.ARCANE_RAY, AuraConfig.MAGE_RAY_DRAIN))) {
			fireRay(p, r, now);
			return false;
		}
		r.spot = raySpot(p);
		if (r.t % 2 == 0) ritualCircle(p.serverLevel(), r.spot, rayRadius(rayCharge(r)), r.t);
		if (r.t % 12 == 0) sound(p.serverLevel(), r.spot, AuraSounds.AMETHYST_BLOCK_RESONATE.value(), 1.2f, 0.8f + (float) rayCharge(r) * 0.6f);
		return true;
	}

	private static double rayRadius(double c) {
		return Mth.lerp(c, AuraConfig.MAGE_RAY_RADIUS_MIN, AuraConfig.MAGE_RAY_RADIUS_MAX);
	}

	/** The ritual circle on the ground: two rings, turning spokes and runes rising off it. */
	private static void ritualCircle(ServerLevel level, Vec3 c, double r, int t) {
		double y = c.y + 0.06;
		AuraFx.ring(level, c.x, y, c.z, r, AuraFx.dust(VIOLET, 0.9f), (int) (r * 14) + 8);
		AuraFx.ring(level, c.x, y, c.z, r * 0.62, AuraFx.dust(CYAN, 0.7f), (int) (r * 9) + 6);
		double turn = t * 0.09;
		for (int k = 0; k < 6; k++) {
			double a = turn + k * Math.PI / 3;
			// a spoke from the inner ring to the outer one, and a triangle point between them
			for (int i = 0; i <= 3; i++) {
				double d = r * (0.62 + 0.38 * i / 3.0);
				AuraFx.particles(level, AuraFx.dust(PALE, 0.5f), c.x + Math.cos(a) * d, y, c.z + Math.sin(a) * d, 1, 0, 0, 0, 0);
			}
			double b = -turn * 1.5 + k * Math.PI / 3 + Math.PI / 6;
			AuraFx.particles(level, AuraFx.dust(CYAN, 0.6f), c.x + Math.cos(b) * r * 0.31, y, c.z + Math.sin(b) * r * 0.31, 1, 0, 0, 0, 0);
		}
		if (t % 4 == 0) AuraFx.particles(level, ParticleTypes.ENCHANT, c.x, y + 0.3, c.z, (int) (r * 4), r * 0.5, 0.05, r * 0.5, 0.2);
	}

	private static void fireRay(ServerPlayer p, Ray r, long now) {
		ServerLevel level = p.serverLevel();
		double c = rayCharge(r);
		boolean charged = r.t >= Math.max(1, AuraConfig.MAGE_RAY_HOLD_TICKS);
		Vec3 spot = charged ? r.spot : raySpot(p);
		double radius = rayRadius(c);
		float damage = charged ? (float) Mth.lerp(c, AuraConfig.MAGE_RAY_DAMAGE, AuraConfig.MAGE_RAY_CHARGED_DAMAGE) : AuraConfig.MAGE_RAY_DAMAGE;
		if (!charged) WaveEcho.cast(p, Ability.ARCANE_RAY, () -> fireRay(p, r, now(p)));
		float boost = AuraFx.boost;
		AuraFx.boost = Mastery.particleBoost(p);
		try {
			// the beam: a column of white light from high above down onto the spot, swelling and then thinning out
			float w = (float) (charged ? 0.8 + radius * 0.45 : 0.7);
			// a column from high up in the sky (or the ceiling, indoors) down to the ground
			HitResult roof = level.clip(new ClipContext(spot.add(0, 0.5, 0), spot.add(0, 96, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
			double height = Math.max(3, roof.getLocation().y - spot.y);
			// anchored on the ground and reaching up: a display is culled by its own position, so one placed up in the sky
			// would vanish whenever the camera looks below it
			// a round (eight-sided) column: the model is 0.25 wide and 1 tall, centred, so it is scaled and lifted by half its height
			Display.ItemDisplay column = fx(level, spot, FX_RAY_COLUMN, 0.01f);
			DisplayAccessor cacc = (DisplayAccessor) column;
			cacc.aurapoints$setWidth(Math.max(2f, w * 2));
			cacc.aurapoints$setHeight((float) height + 1);
			column(column, 0.05f, (float) height, 0);
			column(column, w, (float) height, 2);
			COLUMNS.put(column, new float[]{14, w, (float) height});
			// a round flash of light on the ground where it strikes: a flat glowing disc that spreads and fades
			Display.ItemDisplay disc = fx(level, spot.add(0, 0.04, 0), FX_RAY_DISC, 0.2f);
			scale(disc, (float) (radius * 2), 3);
			DISCS.put(disc, 14);
			// light falling along it, and the strike on the ground
			for (int i = 0; i < 10; i++) {
				double y = spot.y + level.getRandom().nextDouble() * height;
				AuraFx.particles(level, ParticleTypes.END_ROD, spot.x, y, spot.z, 0, 0, -1, 0, 0.6);
			}
			AuraFx.particles(level, ParticleTypes.FLASH, spot.x, spot.y + 0.3, spot.z, 1, 0, 0, 0, 0);
			AuraFx.ring(level, spot.x, spot.y + 0.1, spot.z, radius, AuraFx.dust(PALE, 1.3f), (int) (radius * 16) + 10);
			AuraFx.burst(level, spot.x, spot.y + 0.4, spot.z, AuraFx.dust(CYAN, 1.2f), (int) (12 + radius * 10), radius * 0.4, 0);
			AuraFx.particles(level, ParticleTypes.END_ROD, spot.x, spot.y + 0.3, spot.z, (int) (8 + radius * 6), 0.1, 0.1, 0.1, 0.15);
			// who it hits: inside the circle (a tap: the locked target and anyone right at its feet)
			double hitR = charged ? radius : 1.0;
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(spot, spot).inflate(hitR, 3, hitR),
					e -> Handhelds.enemy(p, e) && horizontal(e.position(), spot) <= hitR + e.getBbWidth() / 2)) {
				HitOrigin.mark(e, spot);
				hit(p, e, damage);
			}
		} finally {
			AuraFx.boost = boost;
		}
		sound(level, spot, AuraSounds.BEACON_DEACTIVATE.value(), 1.4f, 1.7f);
		sound(level, spot, AuraSounds.LIGHTNING_BOLT_IMPACT.value(), charged ? 0.8f : 0.45f, charged ? 1.3f : 1.8f);
		sound(level, spot, AuraSounds.AMETHYST_CLUSTER_BREAK.value(), 1.4f, 1.0f);
		NetworkHandler.sendBendAnim(p, BendingAnimPacket.NONE);
		// its own move (5.67.0): the staff held high, then swept down at the strike
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_MAGE, 3);
		AuraAbilities.markUsed(p, Ability.ARCANE_RAY, now);
	}

	/** Shapes the ray's column: {@code width} across, {@code height} up from the display's own spot (the ground). */
	static void column(Display.ItemDisplay d, float width, float height, int ticks) {
		DisplayAccessor acc = (DisplayAccessor) d;
		float across = width / 0.25f;
		acc.aurapoints$setTransformation(new Transformation(new Vector3f(0, height / 2f, 0), new Quaternionf(), new Vector3f(across, height, across), null));
		acc.aurapoints$setInterpolationDuration(ticks);
		d.getEntityData().set(DisplayAccessor.aurapoints$startDelta(), 0, true);
	}

	/** The ray's columns: display -> {ticks left, width, height} (they thin out over the last 8). */
	private static final Map<Display.ItemDisplay, float[]> COLUMNS = new HashMap<>();

	/** The ray's ground discs: display -> ticks left (they shrink away over the last 6). */
	private static final Map<Display.ItemDisplay, Integer> DISCS = new HashMap<>();

	private static void tickDiscs() {
		if (!COLUMNS.isEmpty()) {
			var cit = COLUMNS.entrySet().iterator();
			while (cit.hasNext()) {
				var e = cit.next();
				float[] c = e.getValue();
				c[0]--;
				if (c[0] <= 0 || e.getKey().isRemoved()) {
					removeFx(e.getKey());
					cit.remove();
				} else if (c[0] == 8) {
					column(e.getKey(), 0.02f, c[2], 8);
				}
			}
		}
		if (DISCS.isEmpty()) return;
		var it = DISCS.entrySet().iterator();
		while (it.hasNext()) {
			var e = it.next();
			int left = e.getValue() - 1;
			if (left <= 0 || e.getKey().isRemoved()) {
				removeFx(e.getKey());
				it.remove();
				continue;
			}
			if (left == 6) scale(e.getKey(), 0.05f, 6);
			e.setValue(left);
		}
	}

	static double horizontal(Vec3 a, Vec3 b) {
		double dx = a.x - b.x, dz = a.z - b.z;
		return Math.sqrt(dx * dx + dz * dz);
	}

	// ---------------------------------------------------------------
	// Arcane Barrier: absorption around yourself
	// ---------------------------------------------------------------

	/** player -> the tick the barrier fades */
	private static final Map<UUID, Long> BARRIERS = new HashMap<>();

	static boolean barrier(ServerPlayer p, long now) {
		if (busy(p) || !castReady(p, now) || !wandReady(p) || !spend(p, price(p, Ability.ARCANE_BARRIER, AuraConfig.MAGE_BARRIER_COST))) return false;
		casted(p, now);
		int ticks = Math.max(20, AuraConfig.MAGE_BARRIER_TICKS);
		float amount = Math.max(1f, AuraConfig.MAGE_BARRIER_ABSORB);
		// 1.21: absorption is capped by the max-absorption attribute, which only the effect raises (4 per level)
		int amp = Math.max(0, (int) Math.ceil(amount / 4f) - 1);
		float before = p.getAbsorptionAmount();
		MobEffectInstance had = p.getEffect(MobEffects.ABSORPTION);
		if (had == null || had.getAmplifier() <= amp) p.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, ticks, amp, false, false, true));
		// the effect fills in steps of 4: the shield is exactly ABSORB (or what was there, if more)
		p.setAbsorptionAmount(Math.max(before, amount));
		BARRIERS.put(p.getUUID(), now + ticks);
		ServerLevel level = p.serverLevel();
		// a spell book pops open on the palms (no fade-in), a page turns, the hands clap it shut, it sinks away
		spawnBook(p);
		sound(level, p.position(), AuraSounds.BOOK_PAGE_TURN.value(), 1.0f, 1.2f);
		float boost = AuraFx.boost;
		AuraFx.boost = Mastery.particleBoost(p);
		try {
			// runes snap shut around the body: two rings closing in, a flash of glyphs
			for (int k = 0; k < 3; k++) {
				final int ring = k;
				AuraFx.later(level.getServer(), k * 2, () -> {
					double rr = 1.4 - ring * 0.3;
					AuraFx.ring(level, p.getX(), p.getY() + 0.1, p.getZ(), rr, AuraFx.dust(ring == 2 ? PALE : VIOLET, 1.0f), 22);
					AuraFx.ring(level, p.getX(), p.getY() + 1.1, p.getZ(), rr * 0.8, AuraFx.dust(CYAN, 0.8f), 16);
				});
			}
			AuraFx.particles(level, ParticleTypes.ENCHANT, p.getX(), p.getY() + 1.0, p.getZ(), 40, 0.5, 0.7, 0.5, 0.8);
		} finally {
			AuraFx.boost = boost;
		}
		sound(level, p.position(), AuraSounds.ENCHANTMENT_TABLE_USE.value(), 1.0f, 1.2f);
		sound(level, p.position(), AuraSounds.AMETHYST_BLOCK_RESONATE.value(), 1.6f, 1.3f);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_MAGE, 2);
		AuraAbilities.markUsed(p, Ability.ARCANE_BARRIER, now);
		return true;
	}

	/**
	 * The barrier's spell book (5.75): two covers hinged on the spine and one loose page, each an item display that
	 * RIDES the caster, so every client (the caster too) places it from the player's own smoothed position - no lag
	 * behind a walking player. The pose lives in the displays' transformation (HEAD yaw - the server's body yaw is not
	 * the client's, so client/CastFacing turns the body to the head during the move - tilt, hinge angles, spot in
	 * the hands), sent one tick ahead with a one-tick blend, so the cover swing is smooth and lands with the arms
	 * (AuraGestures GESTURE_MAGE 2, keyed to the same ticks): it falls open on the palms, a page turns, the hands clap
	 * it shut at SHUT_AT, it sinks into the palms and is gone at GONE_AT.
	 */
	private static final class Book {
		final Display.ItemDisplay left, right;
		Display.ItemDisplay page;
		int t;

		Book(Display.ItemDisplay left, Display.ItemDisplay right, Display.ItemDisplay page) {
			this.left = left;
			this.right = right;
			this.page = page;
		}

		boolean broken() {
			return left.isRemoved() || right.isRemoved();
		}

		void remove() {
			removeFx(left);
			removeFx(right);
			removeFx(page);
			page = null;
		}
	}

	private static final int BOOK_OPEN_AT = 3, BOOK_PAGE_AT = 7, BOOK_SHUT_FROM = 7, BOOK_SHUT_AT = 9, BOOK_FADE_FROM = 11, BOOK_GONE_AT = 15;
	/** Hinge angles (radians from flat): how far it is open when it appears, lying open (a shallow V), shut. */
	private static final float BOOK_POP = 0.95f, BOOK_FLAT = 0.18f, BOOK_SHUT = Mth.HALF_PI, BOOK_SCALE = 0.8f;
	/** The passenger seat on a standing player (Player.STANDING_DIMENSIONS height); crouching lowers the seat 0.3, the hands 0.31. */
	private static final float SEAT = 1.8f;
	private static final Map<UUID, Book> BOOKS = new HashMap<>();

	private static float ease(float t, float t0, float t1) {
		return Mth.clamp((t - t0) / (t1 - t0), 0f, 1f);
	}

	private static float smooth(float e) {
		return e * e * (3 - 2 * e);
	}

	/** Hinge angle at tick t: pops open, lies open on the palms, then snaps shut (accelerating into the clap). */
	private static float bookHinge(float t) {
		if (t < BOOK_OPEN_AT) {
			float e = ease(t, 0, BOOK_OPEN_AT);
			return Mth.lerp(1 - (1 - e) * (1 - e), BOOK_POP, BOOK_FLAT);
		}
		float e = ease(t, BOOK_SHUT_FROM, BOOK_SHUT_AT);
		return Mth.lerp(e * e, BOOK_FLAT, BOOK_SHUT);
	}

	/**
	 * Where the spine sits at tick t, relative to the feet in body space {up, forward}, and the tilt (face turned away
	 * from the reader, like the forearms under it). Measured from the arm pose (ArmPose math): open on top of the
	 * hands (arms at x -1.3, hand tops 1.21 up, 0.63 out), shut standing on its spine between the palms (x -1.45).
	 */
	private static float[] bookSpine(float t) {
		float shut = smooth(ease(t, BOOK_SHUT_FROM, BOOK_SHUT_AT));
		float lift = ease(t, BOOK_FADE_FROM, BOOK_GONE_AT);
		lift = 1 - (1 - lift) * (1 - lift);
		return new float[]{Mth.lerp(shut, 1.22f, 1.11f) + 0.12f * lift, Mth.lerp(shut, 0.63f, 0.6f), Mth.lerp(shut, 0.3f, 0.12f)};
	}

	private static float bookScale(float t) {
		float e = ease(t, BOOK_FADE_FROM, BOOK_GONE_AT);
		return BOOK_SCALE * Math.max(0.01f, 1 - e * e); // never a zero matrix (NaN normals)
	}

	/** The loose page: lies on the right half, then turns over onto the left one (just above it). */
	private static float bookPage(float t) {
		if (t <= BOOK_OPEN_AT) return bookHinge(t);
		return Mth.lerp(smooth(ease(t, BOOK_OPEN_AT, BOOK_PAGE_AT)), BOOK_FLAT, Mth.PI - BOOK_FLAT - 0.06f);
	}

	/** The book's middle in the world (for particles and sounds). */
	private static Vec3 bookCenter(ServerPlayer p, float t) {
		float[] s = bookSpine(t);
		float yaw = p.getYHeadRot() * Mth.DEG_TO_RAD; // head, not body: see client/CastFacing
		float sc = p.getScale();
		boolean shut = t >= BOOK_SHUT_AT;
		double up = s[0] * sc + (shut ? 0.16 * sc : 0) - (SEAT * sc - p.getBbHeight());
		return p.position().add(-Mth.sin(yaw) * s[1] * sc, up, Mth.cos(yaw) * s[1] * sc);
	}

	/**
	 * Sets every piece's transformation for tick t, blended over {@code blend} ticks. The displays sit on the player's
	 * passenger seat; the item renderer turns the model half a turn first, so the half model (built to +x) lies to the
	 * player's right and the left one is the same model turned round.
	 */
	private static void poseBook(Book b, ServerPlayer p, float t, int blend) {
		float sc = p.getScale();
		float[] s = bookSpine(t);
		float hinge = bookHinge(t), size = bookScale(t) * sc;
		Quaternionf body = new Quaternionf().rotationY(-p.getYHeadRot() * Mth.DEG_TO_RAD); // the client turns the body to it (CastFacing)
		Vector3f spine = body.transform(new Vector3f(0, 0, s[1])).add(0, s[0] - SEAT, 0).mul(sc);
		Quaternionf tilted = new Quaternionf(body).rotateX(s[2]);
		poseFx(b.right, spine, new Quaternionf(tilted).rotateZ(-hinge), size, blend);
		poseFx(b.left, spine, new Quaternionf(tilted).rotateZ(hinge).rotateY(Mth.PI), size, blend);
		if (b.page != null) poseFx(b.page, spine, new Quaternionf(tilted).rotateZ(-bookPage(t)), size, blend);
	}

	private static void poseFx(Display.ItemDisplay d, Vector3f at, Quaternionf turn, float scale, int blend) {
		DisplayAccessor acc = (DisplayAccessor) d;
		acc.aurapoints$setTransformation(new Transformation(new Vector3f(at), turn, new Vector3f(scale), null));
		acc.aurapoints$setInterpolationDuration(blend);
		d.getEntityData().set(DisplayAccessor.aurapoints$startDelta(), 0, true);
	}

	/** A book piece on the player's passenger seat (riding them when it can; tickBooks places it otherwise). */
	private static Display.ItemDisplay bookPiece(ServerPlayer p, int model) {
		Display.ItemDisplay d = new Display.ItemDisplay(EntityType.ITEM_DISPLAY, p.serverLevel());
		Vec3 seat = p.position().add(0, p.getBbHeight(), 0);
		d.setPos(seat.x, seat.y, seat.z);
		ItemStack stack = new ItemStack(com.toast.aurapoints.AuraPoints.MAGE_FX.get());
		stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(model));
		((ItemDisplayAccessor) d).aurapoints$setItemStack(stack);
		((ItemDisplayAccessor) d).aurapoints$setItemTransform(ItemDisplayContext.FIXED);
		DisplayAccessor acc = (DisplayAccessor) d;
		acc.aurapoints$setViewRange(2.0f);
		acc.aurapoints$setBrightnessOverride(new Brightness(15, 15));
		d.addTag(TAG);
		// mounted BEFORE it is added, so the first packets every client gets (the caster's included: vanilla never tells
		// a player about its own passengers later) already have it riding
		d.startRiding(p, true);
		LIVE.add(d.getUUID());
		return d;
	}

	private static void spawnBook(ServerPlayer p) {
		Book old = BOOKS.remove(p.getUUID());
		if (old != null) old.remove();
		Book b = new Book(bookPiece(p, FX_BOOK_HALF), bookPiece(p, FX_BOOK_HALF), bookPiece(p, FX_BOOK_PAGE));
		poseBook(b, p, 0, 0);
		ServerLevel level = p.serverLevel();
		level.addFreshEntity(b.left);
		level.addFreshEntity(b.right);
		level.addFreshEntity(b.page);
		BOOKS.put(p.getUUID(), b);
	}

	private static void tickBooks(MinecraftServer server) {
		if (BOOKS.isEmpty()) return;
		var it = BOOKS.entrySet().iterator();
		while (it.hasNext()) {
			var e = it.next();
			Book b = e.getValue();
			ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
			if (p == null || !p.isAlive() || ++b.t > BOOK_GONE_AT || b.broken() || b.left.level() != p.level()) {
				if (p != null && p.isAlive() && !b.broken() && b.left.level() == p.level()) {
					Vec3 at = bookCenter(p, BOOK_GONE_AT);
					AuraFx.particles(p.serverLevel(), AuraFx.dust(PALE, 0.7f), at.x, at.y, at.z, 10, 0.12, 0.12, 0.12, 0);
					AuraFx.particles(p.serverLevel(), ParticleTypes.ENCHANT, at.x, at.y, at.z, 8, 0.1, 0.1, 0.1, 0.5);
				}
				b.remove();
				it.remove();
				continue;
			}
			// another mod refused the ride: carry it by hand (one tick behind, like any moved display)
			for (Display.ItemDisplay d : new Display.ItemDisplay[]{b.left, b.right, b.page}) {
				if (d == null || d.getVehicle() == p) continue;
				((DisplayAccessor) d).aurapoints$setPosRotInterpolationDuration(1);
				d.setPos(p.getX(), p.getY() + p.getBbHeight(), p.getZ());
			}
			// b.t = this server tick + 1 (the spawn tick is 0); a client shows server tick k at its time k, so aiming at
			// pose b.t, blended over one tick, has the book exactly where the arms are; events fire at b.t == time + 1
			poseBook(b, p, b.t, 1);
			ServerLevel level = p.serverLevel();
			if (b.t == BOOK_OPEN_AT + 1) {
				sound(level, bookCenter(p, BOOK_OPEN_AT), AuraSounds.BOOK_PAGE_TURN.value(), 0.6f, 1.5f);
			}
			if (b.t == BOOK_PAGE_AT + 2 && b.page != null) {
				// landed on the left half: the half's own pages carry on from here
				removeFx(b.page);
				b.page = null;
			}
			if (b.t == BOOK_SHUT_AT + 1) {
				Vec3 at = bookCenter(p, BOOK_SHUT_AT);
				sound(level, at, AuraSounds.BOOK_PAGE_TURN.value(), 1.2f, 0.7f);
				sound(level, at, AuraSounds.AMETHYST_BLOCK_HIT.value(), 1.2f, 1.6f);
				AuraFx.particles(level, ParticleTypes.ENCHANT, at.x, at.y, at.z, 12, 0.12, 0.12, 0.12, 0.4);
				AuraFx.particles(level, AuraFx.dust(VIOLET, 0.6f), at.x, at.y, at.z, 6, 0.1, 0.15, 0.1, 0);
			}
		}
	}

	private static void tickBarriers(MinecraftServer server, long now) {
		if (BARRIERS.isEmpty()) return;
		var it = BARRIERS.entrySet().iterator();
		while (it.hasNext()) {
			var e = it.next();
			ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
			if (p == null || !p.isAlive() || now >= e.getValue() || p.getAbsorptionAmount() <= 0.01f) {
				if (p != null && p.isAlive() && now < e.getValue()) {
					// broken: the runes scatter
					sound(p.serverLevel(), p.position(), AuraSounds.AMETHYST_CLUSTER_BREAK.value(), 1.2f, 1.1f);
					AuraFx.particles(p.serverLevel(), AuraFx.dust(VIOLET, 0.9f), p.getX(), p.getY() + 1, p.getZ(), 16, 0.5, 0.6, 0.5, 0.05);
				}
				it.remove();
				continue;
			}
			if (now % 5 == 0 && !p.isInvisible()) {
				// a slow ring of runes turning close around the waist, and a shimmer over the body now and then
				double a = (now % 120) / 120.0 * Math.PI * 2;
				ServerLevel level = p.serverLevel();
				for (int i = 0; i < 4; i++) {
					double b = a + i * Math.PI / 2;
					AuraFx.particles(level, AuraFx.dust(i % 2 == 0 ? VIOLET : CYAN, 0.6f), p.getX() + Math.cos(b) * 0.65, p.getY() + 0.95,
							p.getZ() + Math.sin(b) * 0.65, 1, 0, 0, 0, 0);
				}
				if (now % 20 == 0) AuraFx.particles(level, ParticleTypes.ENCHANT, p.getX(), p.getY() + 1.0, p.getZ(), 4, 0.35, 0.6, 0.35, 0.2);
			}
		}
	}

	// ---------------------------------------------------------------
	// Arcane Orb: hold to grow it over the raised wand, release to fire
	// ---------------------------------------------------------------

	private static final class Orb {
		final UUID owner;
		final ServerLevel level;
		final Display.ItemDisplay ball;
		/** A Healer's Bloom Orb (golden, bursts into a heal: Healer.bloomBurst). */
		final boolean bloom;
		/** Growth ticks (stops at MAGE_ORB_MAX_HOLD_TICKS). */
		int t;
		/** Ticks held: the animation clock, never stops (5.67.0: the orb froze at full when t drove both). */
		int age;
		boolean full;
		double size;

		Orb(UUID owner, ServerLevel level, Display.ItemDisplay ball, boolean bloom) {
			this.owner = owner;
			this.level = level;
			this.ball = ball;
			this.bloom = bloom;
		}
	}

	private static final class Shot {
		final UUID owner;
		final ServerLevel level;
		final Display.ItemDisplay ball;
		Vec3 pos;
		final Vec3 dir;
		final double size;
		final boolean bloom;
		double flown;
		int spinT;

		Shot(UUID owner, ServerLevel level, Display.ItemDisplay ball, Vec3 pos, Vec3 dir, double size, boolean bloom) {
			this.bloom = bloom;
			this.owner = owner;
			this.level = level;
			this.ball = ball;
			this.pos = pos;
			this.dir = dir;
			this.size = size;
		}
	}

	private static final Map<UUID, Orb> ORBS = new HashMap<>();

	/** The held pose of a Mage spell now (Poses.current: players coming into view see it). */
	public static byte heldPose(ServerPlayer p) {
		UUID id = p.getUUID();
		if (PRISMS.containsKey(id)) return BendingAnimPacket.PRISM_AIM;
		if (ORBS.containsKey(id)) return BendingAnimPacket.WAND_RAISE;
		Ray r = RAYS.get(id);
		if (r != null && r.t >= Math.max(1, AuraConfig.MAGE_RAY_HOLD_TICKS)) return BendingAnimPacket.WAND_RAISE;
		if (BOLTS.containsKey(id)) return BendingAnimPacket.WAND_POINT;
		byte chrono = Chronomancer.heldPose(p);
		if (chrono != BendingAnimPacket.NONE) return chrono;
		byte warden = Warden.heldPose(p);
		if (warden != BendingAnimPacket.NONE) return warden;
		byte black = BlackMage.heldPose(p);
		return black != BendingAnimPacket.NONE ? black : Healer.heldPose(p);
	}
	private static final List<Shot> SHOTS = new ArrayList<>();

	static Display.ItemDisplay fx(ServerLevel level, Vec3 at, int model, float scale) {
		Display.ItemDisplay d = new Display.ItemDisplay(EntityType.ITEM_DISPLAY, level);
		d.setPos(at.x, at.y, at.z);
		ItemStack stack = new ItemStack(com.toast.aurapoints.AuraPoints.MAGE_FX.get());
		stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(model));
		((ItemDisplayAccessor) d).aurapoints$setItemStack(stack);
		((ItemDisplayAccessor) d).aurapoints$setItemTransform(ItemDisplayContext.FIXED);
		DisplayAccessor acc = (DisplayAccessor) d;
		acc.aurapoints$setPosRotInterpolationDuration(1);
		acc.aurapoints$setViewRange(2.0f);
		acc.aurapoints$setBrightnessOverride(new Brightness(15, 15));
		if (model == FX_WISP) acc.aurapoints$setBillboardConstraints(Display.BillboardConstraints.CENTER);
		acc.aurapoints$setTransformation(new Transformation(new Vector3f(), new Quaternionf(), new Vector3f(scale), null));
		d.addTag(TAG);
		LIVE.add(d.getUUID());
		level.addFreshEntity(d);
		return d;
	}

	static void scale(Display.ItemDisplay d, float scale, int ticks) {
		scale(d, scale, ticks, new Quaternionf());
	}

	/** Size and turn (the orb spins as it grows and flies). */
	static void scale(Display.ItemDisplay d, float scale, int ticks, Quaternionf turn) {
		DisplayAccessor acc = (DisplayAccessor) d;
		acc.aurapoints$setTransformation(new Transformation(new Vector3f(), turn, new Vector3f(scale), null));
		acc.aurapoints$setInterpolationDuration(ticks);
		d.getEntityData().set(DisplayAccessor.aurapoints$startDelta(), 0, true);
	}

	static void removeFx(Display.ItemDisplay d) {
		if (d == null) return;
		LIVE.remove(d.getUUID());
		d.discard();
	}

	/** The orb's slow tumble: turning about Y, with a little wobble about X. */
	private static Quaternionf spin(int t) {
		return new Quaternionf().rotationY(t * 0.12f).rotateX(0.35f * Mth.sin(t * 0.05f));
	}

	/** 0..1 of the orb's growth. */
	private static double orbGrowth(Orb o) {
		return Mth.clamp(o.t / (double) Math.max(1, AuraConfig.MAGE_ORB_MAX_HOLD_TICKS), 0, 1);
	}

	/** The orb's size; a fully grown one jumps a size bigger (it flies that big too). */
	private static float orbScale(double growth) {
		return (float) (0.25 + 0.55 * growth + (growth >= 0.999 ? 0.2 : 0));
	}

	/** Arcane Orb, or ({@code bloom}) the Healer's Bloom Orb: the same growth and flight, a heal at the end. */
	static boolean orbPress(ServerPlayer p, long now, boolean bloom) {
		if (ORBS.containsKey(p.getUUID()) || busy(p)) return false;
		if (!castReady(p, now) || !wandReady(p) || !spend(p, price(p, bloom ? Ability.BLOOM_ORB : Ability.ARCANE_ORB, bloom ? AuraConfig.MAGE_HEALER_BLOOM_COST : AuraConfig.MAGE_ORB_COST))) return false;
		casted(p, now);
		ServerLevel level = p.serverLevel();
		Orb o = new Orb(p.getUUID(), level, fx(level, orbSpot(p, 0), bloom ? FX_BLOOM : FX_ORB, orbScale(0)), bloom);
		ORBS.put(p.getUUID(), o);
		AttributeInstance speed = p.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) {
			speed.removeModifier(ORB_SLOW);
			speed.addTransientModifier(new AttributeModifier(ORB_SLOW, -0.25, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
		NetworkHandler.sendBendAnim(p, BendingAnimPacket.WAND_RAISE);
		sound(level, orbSpot(p, 0), AuraSounds.CHARGE_CORE.value(), 0.8f, 1.3f);
		return true;
	}

	public static void orbRelease(ServerPlayer p, long now) {
		Orb o = ORBS.remove(p.getUUID());
		if (o != null) fireOrb(p, o, now);
	}

	private static void endOrbPose(ServerPlayer p) {
		AttributeInstance speed = p.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) speed.removeModifier(ORB_SLOW);
	}

	/** Returns false once the orb left the hand (fired or dropped). */
	private static boolean tickOrb(ServerPlayer p, Orb o, long now) {
		if (!p.isAlive() || p.level() != o.level || !holdsStaff(p) || !AuraAbilities.hasAbility(data(p), o.bloom ? Ability.BLOOM_ORB : Ability.ARCANE_ORB)) {
			dropOrb(p, o);
			return false;
		}
		boolean grow = o.t < Math.max(1, AuraConfig.MAGE_ORB_MAX_HOLD_TICKS);
		if (grow && !drain(p, price(p, o.bloom ? Ability.BLOOM_ORB : Ability.ARCANE_ORB, o.bloom ? AuraConfig.MAGE_HEALER_BLOOM_DRAIN : AuraConfig.MAGE_ORB_DRAIN))) {
			// dry: it goes off with what it has
			fireOrb(p, o, now);
			return false;
		}
		if (grow) o.t++;
		o.age++;
		double g = orbGrowth(o);
		o.size = g;
		Vec3 at = orbSpot(p, orbScale(g));
		o.ball.setPos(at.x, at.y, at.z);
		ServerLevel level = o.level;
		int cA = o.bloom ? Healer.GREEN : CYAN, cB = o.bloom ? Healer.GOLD : PALE, cC = o.bloom ? Healer.LEAF : VIOLET;
		boolean full = !grow || o.t >= Math.max(1, AuraConfig.MAGE_ORB_MAX_HOLD_TICKS);
		if (full && !o.full) {
			// fully grown: it swells, flashes and rings
			o.full = true;
			sound(level, at, AuraSounds.CHARGE_READY.value(), 1.0f, 1.0f);
			sound(level, at, AuraSounds.AMETHYST_BLOCK_RESONATE.value(), 1.0f, 0.7f);
			AuraFx.particles(level, AuraFx.dust(cB, 1.2f), at.x, at.y, at.z, 16, 0.3, 0.3, 0.3, 0);
			AuraFx.particles(level, ParticleTypes.FLASH, at.x, at.y, at.z, 1, 0, 0, 0, 0);
		}
		// the animation runs on age, so it never stops: full = faster turn, a stronger beat
		if (o.age % 2 == 0) {
			float beat = full ? 1f + 0.12f * Mth.sin(o.age * 1.1f) : 1f + 0.06f * Mth.sin(o.age * 0.7f);
			scale(o.ball, orbScale(g) * beat, 2, spin(full ? o.age * 2 : o.age));
		}
		var r = level.getRandom();
		if (!full) {
			// growing: motes appear around it and fall in, more and from further out as it grows
			int motes = 1 + (int) (g * 3);
			for (int i = 0; i < motes; i++) {
				double dist = 0.7 + g * 1.1 + r.nextDouble() * 0.5;
				Vec3 off = new Vec3(r.nextDouble() - 0.5, r.nextDouble() - 0.5, r.nextDouble() - 0.5).normalize().scale(dist);
				Vec3 from = at.add(off);
				AuraFx.particles(level, AuraFx.dust(i % 2 == 0 ? cA : cB, 0.4f + (float) g * 0.3f), from.x, from.y, from.z, 1, 0, 0, 0, 0);
				Vec3 in = off.scale(-1).normalize();
				AuraFx.particles(level, ParticleTypes.ENCHANT, from.x, from.y, from.z, 0, in.x, in.y, in.z, dist * 0.5);
			}
			if (o.t % 10 == 0) sound(level, at, AuraSounds.AMETHYST_BLOCK_CHIME.value(), 0.6f + (float) g * 0.6f, 0.8f + (float) g * 0.8f);
		} else {
			// full: a rune ring turning round it, motes swirling in, a crackle now and then, a low hum
			double rr = orbScale(g) * 0.9 + 0.35;
			for (int k = 0; k < 6; k++) {
				double a = o.age * 0.25 + k * Math.PI / 3;
				Vec3 ring = at.add(Math.cos(a) * rr, Math.sin(o.age * 0.1 + k) * 0.12, Math.sin(a) * rr);
				AuraFx.particles(level, AuraFx.dust(k % 2 == 0 ? cB : cC, 0.55f), ring.x, ring.y, ring.z, 1, 0, 0, 0, 0);
			}
			for (int i = 0; i < 3; i++) {
				double a = o.age * 0.45 + i * 2.1, d = 1.3 + 0.3 * Math.sin(o.age * 0.2 + i);
				Vec3 from = at.add(Math.cos(a) * d, 0.25 * Math.sin(a * 1.7), Math.sin(a) * d);
				Vec3 in = at.subtract(from).normalize();
				AuraFx.particles(level, ParticleTypes.ENCHANT, from.x, from.y, from.z, 0, in.x, in.y, in.z, 0.8);
			}
			if (o.age % 10 == 0) {
				AuraFx.particles(level, o.bloom ? ParticleTypes.HAPPY_VILLAGER : ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, 6, 0.25, 0.25, 0.25, 0.08);
				sound(level, at, AuraSounds.AMETHYST_CLUSTER_BREAK.value(), 0.35f, 1.6f + r.nextFloat() * 0.3f);
			}
			if (o.age % 20 == 0) sound(level, at, AuraSounds.BEACON_AMBIENT.value(), 0.7f, 1.4f);
		}
		return true;
	}

	private static void dropOrb(ServerPlayer p, Orb o) {
		removeFx(o.ball);
		if (p != null) {
			endOrbPose(p);
			NetworkHandler.sendBendAnim(p, BendingAnimPacket.NONE);
			Vec3 at = o.ball.position();
			AuraFx.particles(o.level, AuraFx.dust(VIOLET, 0.8f), at.x, at.y, at.z, 10, 0.2, 0.2, 0.2, 0.02);
			sound(o.level, at, AuraSounds.AMETHYST_BLOCK_BREAK.value(), 0.8f, 1.4f);
		}
	}

	private static void fireOrb(ServerPlayer p, Orb o, long now) {
		endOrbPose(p);
		double g = orbGrowth(o);
		// Bloom Orb, looking at your feet: it drops right there
		if (o.bloom && Healer.lookingDown(p)) {
			removeFx(o.ball);
			NetworkHandler.sendBendAnim(p, BendingAnimPacket.NONE);
			NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_MAGE, 4);
			Healer.bloomBurst(p, o.level, p.position().add(0, 0.3, 0), g, true);
			AuraAbilities.markUsed(p, Ability.BLOOM_ORB, now);
			return;
		}
		Vec3 eye = p.getEyePosition();
		Vec3 start = o.ball.position();
		// it flies at the crosshair (from where it sits over the wand)
		Vec3 aim = Handhelds.aim(p, Math.max(4, AuraConfig.MAGE_ORB_RANGE));
		Vec3 dir = aim.subtract(start);
		if (dir.lengthSqr() < 1.0e-4) dir = p.getLookAngle();
		dir = dir.normalize();
		if (aim.distanceToSqr(eye) < 4) dir = p.getLookAngle();
		SHOTS.add(new Shot(p.getUUID(), o.level, o.ball, start, dir, g, o.bloom));
		sound(o.level, start, AuraSounds.BREEZE_SHOOT.value(), 0.9f, 1.3f);
		sound(o.level, start, AuraSounds.ILLUSIONER_CAST_SPELL.value(), 1.0f, 1.2f);
		// the release (5.67.0): an overhand hurl from the raised staff
		NetworkHandler.sendBendAnim(p, BendingAnimPacket.NONE);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_MAGE, 4);
		AuraAbilities.markUsed(p, o.bloom ? Ability.BLOOM_ORB : Ability.ARCANE_ORB, now);
	}

	/** Returns false once the shot burst (or flew its range). */
	private static boolean tickShot(MinecraftServer server, Shot s) {
		ServerPlayer p = server.getPlayerList().getPlayer(s.owner);
		if (p == null || p.level() != s.level || s.ball.isRemoved()) {
			removeFx(s.ball);
			return false;
		}
		double speed = Math.max(0.2, AuraConfig.MAGE_ORB_SPEED);
		Vec3 next = s.pos.add(s.dir.scale(speed));
		ServerLevel level = s.level;
		HitResult wall = level.clip(new ClipContext(s.pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		Vec3 end = wall.getType() == HitResult.Type.MISS ? next : wall.getLocation();
		double hitR = 0.3 + s.size * 0.5;
		var entityHit = ProjectileUtil.getEntityHitResult(level, p, s.pos, end, new AABB(s.pos, end).inflate(hitR + 0.5),
				e -> s.bloom ? e != p && e instanceof LivingEntity l && l.isAlive() && !e.isSpectator() && (Handhelds.enemy(p, e) || Allies.friendly(p, l))
						: Handhelds.enemy(p, e), (float) hitR);
		s.flown += speed;
		if (entityHit != null || wall.getType() != HitResult.Type.MISS || s.flown > Math.max(4, AuraConfig.MAGE_ORB_RANGE)) {
			burst(p, s, entityHit != null ? entityHit.getLocation() : end);
			return false;
		}
		s.pos = end;
		s.ball.setPos(end.x, end.y, end.z);
		s.spinT += 2;
		if (s.spinT % 2 == 0) scale(s.ball, orbScale(s.size), 2, spin(s.spinT));
		AuraFx.particles(level, AuraFx.dust(s.bloom ? Healer.GOLD : VIOLET, 0.6f + (float) s.size * 0.5f), end.x, end.y, end.z, 2, 0.08, 0.08, 0.08, 0);
		if (s.flown % 2 < speed) AuraFx.particles(level, ParticleTypes.END_ROD, end.x, end.y, end.z, 1, 0.05, 0.05, 0.05, 0.01);
		return true;
	}

	private static void burst(ServerPlayer p, Shot s, Vec3 at) {
		removeFx(s.ball);
		if (s.bloom) {
			Healer.bloomBurst(p, s.level, at, s.size, false);
			return;
		}
		ServerLevel level = s.level;
		double g = s.size;
		double r = Mth.lerp(g, AuraConfig.MAGE_ORB_MIN_RADIUS, AuraConfig.MAGE_ORB_MAX_RADIUS);
		float damage = (float) Mth.lerp(g, AuraConfig.MAGE_ORB_MIN_DAMAGE, AuraConfig.MAGE_ORB_MAX_DAMAGE);
		float boost = AuraFx.boost;
		AuraFx.boost = Mastery.particleBoost(p);
		try {
			for (LivingEntity e : Handhelds.enemies(p, level, at, Math.max(0.5, r) + 0.5)) {
				hit(p, e, damage);
				Vec3 push = AuraFx.chest(e).subtract(at);
				if (push.lengthSqr() > 1.0e-4) {
					push = push.normalize().scale(0.3 + g * 0.5);
					e.push(push.x, 0.15 + g * 0.2, push.z);
					e.hurtMarked = true;
				}
			}
			AuraFx.particles(level, ParticleTypes.FLASH, at.x, at.y, at.z, 1, 0, 0, 0, 0);
			AuraFx.burst(level, at.x, at.y, at.z, AuraFx.dust(CYAN, 1.2f), (int) (14 + g * 30), r * 0.5, 0);
			AuraFx.burst(level, at.x, at.y, at.z, AuraFx.dust(VIOLET, 1.4f), (int) (14 + g * 30), r * 0.7, 0);
			AuraFx.particles(level, ParticleTypes.END_ROD, at.x, at.y, at.z, (int) (8 + g * 20), 0.1, 0.1, 0.1, 0.12 + g * 0.15);
			AuraFx.ring(level, at.x, at.y, at.z, r, AuraFx.dust(PALE, 1.0f), (int) (r * 10) + 8);
		} finally {
			AuraFx.boost = boost;
		}
		sound(level, at, AuraSounds.BREEZE_WIND_CHARGE_BURST.value(), 0.8f + (float) g * 0.6f, 1.4f - (float) g * 0.4f);
		sound(level, at, AuraSounds.AMETHYST_CLUSTER_BREAK.value(), 1.4f, 0.8f + (float) (1 - g) * 0.6f);
	}

	// ---------------------------------------------------------------
	// Last Prism (Ultimate, held)
	// ---------------------------------------------------------------

	/** Rainbow, red to violet (stained glass for the six beams). */
	private static final BlockState[] RAINBOW = {
			Blocks.RED_CONCRETE.defaultBlockState(), Blocks.ORANGE_CONCRETE.defaultBlockState(),
			Blocks.YELLOW_CONCRETE.defaultBlockState(), Blocks.LIME_CONCRETE.defaultBlockState(),
			Blocks.LIGHT_BLUE_CONCRETE.defaultBlockState(), Blocks.PURPLE_CONCRETE.defaultBlockState()};
	private static final int[] RAINBOW_RGB = {0xFF4A4A, 0xFFA03A, 0xFFE94A, 0x7CFF5A, 0x5AD8FF, 0xB45AFF};

	private static final class Prism {
		final UUID owner;
		final ServerLevel level;
		final Display.ItemDisplay prism;
		final Display.BlockDisplay[] beams = new Display.BlockDisplay[6];
		Display.BlockDisplay core, glow;
		int t;
		double spin;
		/** entity id -> the channel tick it was last hit (each at most once per hit window) */
		final Map<Integer, Integer> lastHit = new HashMap<>();

		Prism(UUID owner, ServerLevel level, Display.ItemDisplay prism) {
			this.owner = owner;
			this.level = level;
			this.prism = prism;
		}
	}

	private static final Map<UUID, Prism> PRISMS = new HashMap<>();

	public static boolean isChanneling(ServerPlayer p) {
		return PRISMS.containsKey(p.getUUID());
	}

	static boolean prismPress(ServerPlayer p, long now) {
		if (PRISMS.containsKey(p.getUUID()) || busy(p)) return false;
		if (!castReady(p, now) || !spend(p, price(p, Ability.LAST_PRISM, AuraConfig.MAGE_PRISM_COST))) return false;
		casted(p, now);
		dropHeld(p);
		ServerLevel level = p.serverLevel();
		// the wand is put away: its model goes empty while the Prism is out
		ItemStack hand = isWand(p.getMainHandItem()) ? p.getMainHandItem() : p.getOffhandItem();
		if (isWand(hand)) hand.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(WAND_STOWED));
		Prism pr = new Prism(p.getUUID(), level, fx(level, prismSpot(p), FX_PRISM, 0.32f));
		var zero = Props.along(Vec3.ZERO, p.getLookAngle(), 0.001f, 0.001f);
		for (int i = 0; i < 6; i++) {
			pr.beams[i] = Props.spawn(level, prismSpot(p), RAINBOW[i], zero, -1, 1);
			Props.glow(pr.beams[i]);
		}
		PRISMS.put(p.getUUID(), pr);
		AttributeInstance speed = p.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) {
			speed.removeModifier(PRISM_SLOW);
			speed.addTransientModifier(new AttributeModifier(PRISM_SLOW, -0.45, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
		// the Ultimate's opening (5.67.0): both hands lift the staff, then bring it down at the aim; then the aim pose
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_MAGE, 5);
		AuraFx.later(p.getServer(), 10, () -> {
			if (PRISMS.containsKey(p.getUUID())) NetworkHandler.sendBendAnim(p, BendingAnimPacket.PRISM_AIM);
		});
		sync(p, data(p), true);
		sound(level, p.position(), AuraSounds.BEACON_ACTIVATE.value(), 1.2f, 1.5f);
		sound(level, p.position(), AuraSounds.AMETHYST_BLOCK_RESONATE.value(), 1.6f, 0.7f);
		com.toast.aurapoints.AuraPoints.LOGGER.info("[ultimate] {} used Last Prism", p.getGameProfile().getName());
		AuraAbilities.markUsed(p, Ability.LAST_PRISM, now);
		return true;
	}

	public static void prismRelease(ServerPlayer p, long now) {
		Prism pr = PRISMS.remove(p.getUUID());
		if (pr != null) endPrism(p, pr);
	}

	/** Held in front of the hands. */
	private static Vec3 prismSpot(ServerPlayer p) {
		return Light.pointingHand(p).add(p.getLookAngle().scale(0.25));
	}

	private static void endPrism(ServerPlayer p, Prism pr) {
		removeFx(pr.prism);
		for (Display.BlockDisplay b : pr.beams) if (b != null) Props.remove(b);
		if (pr.core != null) Props.remove(pr.core);
		if (pr.glow != null) Props.remove(pr.glow);
		if (p == null) return;
		AttributeInstance speed = p.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) speed.removeModifier(PRISM_SLOW);
		refreshStaffs(p);
		NetworkHandler.sendBendAnim(p, BendingAnimPacket.NONE);
		sync(p, data(p), true);
		sound(pr.level, p.position(), AuraSounds.BEACON_DEACTIVATE.value(), 1.0f, 1.4f);
	}

	/** 0..1: how far the six beams have closed in. */
	private static double converged(Prism pr) {
		return Mth.clamp(pr.t / (double) Math.max(1, AuraConfig.MAGE_PRISM_CONVERGE_TICKS), 0, 1);
	}

	/** Returns false when the channel is over. */
	private static boolean tickPrism(MinecraftServer server, Prism pr) {
		ServerPlayer p = server.getPlayerList().getPlayer(pr.owner);
		if (p == null || !p.isAlive() || p.isSpectator() || p.level() != pr.level
				|| !AuraAbilities.hasAbility(AuraState.get(server).getOrCreate(p.getUUID()), Ability.LAST_PRISM)
				|| pr.t > Math.max(20, AuraConfig.MAGE_PRISM_MAX_TICKS)) {
			endPrism(p, pr);
			return false;
		}
		double c = converged(pr);
		if (!drain(p, price(p, Ability.LAST_PRISM, Mth.lerp(c, AuraConfig.MAGE_PRISM_DRAIN_START, AuraConfig.MAGE_PRISM_DRAIN_FULL)))) {
			p.displayClientMessage(Component.literal("Out of mana").withStyle(ChatFormatting.BLUE), true);
			endPrism(p, pr);
			return false;
		}
		pr.t++;
		ServerLevel level = pr.level;
		Vec3 from = prismSpot(p);
		// the beams leave the prism in the hand but meet where the crosshair is, not parallel to the view
		Vec3 eye = p.getEyePosition();
		double reach = Math.max(4, AuraConfig.MAGE_PRISM_RANGE);
		Vec3 aimAt = level.clip(new ClipContext(eye, eye.add(p.getLookAngle().scale(reach)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getLocation();
		Vec3 look = aimAt.subtract(from);
		look = look.lengthSqr() < 0.25 ? p.getLookAngle() : look.normalize();
		pr.prism.setPos(from.x, from.y, from.z);
		pr.prism.setYRot(p.getYRot());
		pr.prism.setXRot(p.getXRot());
		double range = Math.max(4, AuraConfig.MAGE_PRISM_RANGE);
		// the spin speeds up as the beams close in, like the Terraria original
		pr.spin += 0.08 + 0.32 * c;
		if (c < 1) {
			// six beams, fanned out around the aim and spiralling inward
			Vec3 side = look.cross(new Vec3(0, 1, 0));
			if (side.lengthSqr() < 1.0e-4) side = new Vec3(1, 0, 0);
			side = side.normalize();
			Vec3 up = side.cross(look).normalize();
			double spread = Math.toRadians(14) * (1 - c);
			for (int i = 0; i < 6; i++) {
				double phi = pr.spin + i * Math.PI / 3;
				Vec3 off = side.scale(Math.cos(phi)).add(up.scale(Math.sin(phi)));
				Vec3 dir = look.scale(Math.cos(spread)).add(off.scale(Math.sin(spread))).normalize();
				prismHit(p, pr, beam(p, pr.beams[i], from, dir, range, 0.12f + 0.06f * (float) c, RAINBOW_RGB[i]), AuraConfig.MAGE_PRISM_DAMAGE);
			}
			if (pr.t % 20 == 1) sound(level, from, AuraSounds.BEACON_AMBIENT.value(), 1.0f, 1.2f + (float) c * 0.8f);
		} else {
			// converged: one thick white beam in a rainbow glow, the six put away
			if (pr.core == null) {
				var zero = Props.along(Vec3.ZERO, look, 0.001f, 0.001f);
				pr.core = Props.spawn(level, from, Blocks.WHITE_CONCRETE.defaultBlockState(), zero, -1, 1);
				pr.glow = Props.spawn(level, from, Blocks.PINK_CONCRETE.defaultBlockState(), zero, -1, 1);
				Props.glow(pr.core);
				Props.glow(pr.glow);
				for (Display.BlockDisplay b : pr.beams) Props.set(b, zero, 1);
				// a burst of rainbow where the beams meet (no FLASH: it sits at the hand and whites out the player's own view)
				for (int i = 0; i < 6; i++) AuraFx.particles(level, AuraFx.dust(RAINBOW_RGB[i], 1.2f), from.x, from.y, from.z, 3, 0.15, 0.15, 0.15, 0);
				sound(level, from, AuraSounds.WARDEN_SONIC_CHARGE.value(), 0.7f, 1.8f);
				sound(level, from, AuraSounds.BEACON_POWER_SELECT.value(), 1.2f, 1.3f);
				ImpactFeel.frame(p, from.add(look.scale(8)), 8, VIOLET, 60);
			}
			float pulse = 1f + 0.12f * Mth.sin(pr.t * 0.9f);
			// the white core runs a hair ahead of a thinner pink sheath behind it, so both show (no see-through glass)
			List<LivingEntity> touched = beam(p, pr.core, from, look, range, 0.22f * pulse, 0xFFFFFF);
			beam(p, pr.glow, from.subtract(look.scale(0.05)), look, range, 0.14f, RAINBOW_RGB[(pr.t / 3) % 6]);
			// rainbow motes spiralling round the beam
			for (int k = 0; k < 3; k++) {
				double along = level.getRandom().nextDouble() * Math.min(range, 16);
				double a = pr.t * 0.6 + k * Math.PI * 2 / 3;
				Vec3 side = look.cross(new Vec3(0, 1, 0));
				if (side.lengthSqr() < 1.0e-4) side = new Vec3(1, 0, 0);
				side = side.normalize();
				Vec3 up = side.cross(look).normalize();
				Vec3 at = from.add(look.scale(along)).add(side.scale(Math.cos(a) * 0.35)).add(up.scale(Math.sin(a) * 0.35));
				AuraFx.particles(level, AuraFx.dust(RAINBOW_RGB[(pr.t + k * 2) % 6], 0.8f), at.x, at.y, at.z, 1, 0, 0, 0, 0);
			}
			prismHit(p, pr, touched, (float) (AuraConfig.MAGE_PRISM_DAMAGE * Math.max(1.0, AuraConfig.MAGE_PRISM_FULL_FACTOR)));
			if (pr.t % 16 == 0) sound(level, from, AuraSounds.BEACON_AMBIENT.value(), 1.4f, 2.0f);
		}
		return true;
	}

	/**
	 * Aims one beam display from {@code from} along {@code dir} up to the first wall, and returns every enemy it passes
	 * through (the beam pierces: a sweep across a crowd touches them all).
	 */
	private static List<LivingEntity> beam(ServerPlayer p, Display.BlockDisplay d, Vec3 from, Vec3 dir, double range, float width, int rgb) {
		ServerLevel level = p.serverLevel();
		Vec3 end = from.add(dir.scale(range));
		HitResult wall = level.clip(new ClipContext(from, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		end = wall.getLocation();
		float len = (float) from.distanceTo(end);
		Props.move(d, from);
		Props.set(d, Props.along(Vec3.ZERO, dir, width, len), 1);
		AuraFx.particles(level, AuraFx.dust(rgb, 1.1f), end.x, end.y, end.z, 2, 0.12, 0.12, 0.12, 0);
		List<LivingEntity> out = new ArrayList<>();
		double reach = width / 2 + 0.35;
		final Vec3 a = from, b = end;
		for (Entity e : level.getEntities(p, new AABB(from, end).inflate(reach + 1), e -> Handhelds.enemy(p, e))) {
			if (!(e instanceof LivingEntity l)) continue;
			AABB box = e.getBoundingBox().inflate(reach);
			if (box.contains(a) || box.clip(a, b).isPresent()) out.add(l);
		}
		return out;
	}

	/** Hits each one at most once per MAGE_PRISM_HIT_TICKS, however many beams cross it. */
	private static void prismHit(ServerPlayer p, Prism pr, List<LivingEntity> touched, float damage) {
		int every = Math.max(1, AuraConfig.MAGE_PRISM_HIT_TICKS);
		for (LivingEntity e : touched) {
			Integer last = pr.lastHit.get(e.getId());
			if (last != null && pr.t - last < every) continue;
			pr.lastHit.put(e.getId(), pr.t);
			hit(p, e, damage);
		}
	}

	// ---------------------------------------------------------------
	// Mana wisps
	// ---------------------------------------------------------------

	private static final class Wisp {
		final ServerLevel level;
		final Display.ItemDisplay d;
		Vec3 pos, vel;
		int age;
		final double phase;

		Wisp(ServerLevel level, Display.ItemDisplay d, Vec3 pos, Vec3 vel, double phase) {
			this.level = level;
			this.d = d;
			this.pos = pos;
			this.vel = vel;
			this.phase = phase;
		}
	}

	private static final List<Wisp> WISPS = new ArrayList<>();

	/** Any death: a mob dying near a Mage may leave mana wisps. */
	public static void onDeath(LivingEntity dead) {
		if (dead instanceof Player || dead instanceof ArmorStand || !(dead.level() instanceof ServerLevel level)) return;
		if (com.toast.aurapoints.arena.Arena.in(dead)) return;
		MinecraftServer server = level.getServer();
		double range = Math.max(1, AuraConfig.MAGE_WISP_DROP_RANGE);
		boolean mageNear = false;
		for (ServerPlayer p : level.players()) {
			if (p.distanceToSqr(dead) <= range * range && data(p).aura == AuraType.MAGE && !p.isSpectator()) {
				mageNear = true;
				break;
			}
		}
		if (!mageNear) return;
		int count = dead.getType().is(com.toast.aurapoints.AuraTags.BOSSES) ? Math.max(0, AuraConfig.MAGE_WISP_BOSS_COUNT)
				: level.getRandom().nextDouble() < AuraConfig.MAGE_WISP_CHANCE ? 1 : 0;
		var r = level.getRandom();
		Vec3 c = AuraFx.chest(dead);
		for (int i = 0; i < count; i++) {
			Vec3 vel = new Vec3((r.nextDouble() - 0.5) * 0.12, 0.06 + r.nextDouble() * 0.05, (r.nextDouble() - 0.5) * 0.12);
			Wisp w = new Wisp(level, fx(level, c, FX_WISP, 0.5f), c, vel, r.nextDouble() * Math.PI * 2);
			WISPS.add(w);
		}
		if (count > 0) sound(level, c, AuraSounds.SOUL_ESCAPE.value(), 0.8f, 1.5f);
	}

	/** Returns false once the wisp is gone (taken or faded). */
	private static boolean tickWisp(MinecraftServer server, Wisp w) {
		if (w.d.isRemoved()) return false;
		w.age++;
		int life = Math.max(40, AuraConfig.MAGE_WISP_TICKS);
		if (w.age > life) {
			removeFx(w.d);
			AuraFx.particles(w.level, ParticleTypes.SOUL, w.pos.x, w.pos.y, w.pos.z, 3, 0.1, 0.1, 0.1, 0.02);
			return false;
		}
		// the nearest Mage within reach pulls it in
		double pull = Math.max(1, AuraConfig.MAGE_WISP_PULL_RADIUS);
		ServerPlayer mage = null;
		double best = pull * pull;
		for (ServerPlayer p : w.level.players()) {
			if (!p.isAlive() || p.isSpectator()) continue;
			double d = AuraFx.chest(p).distanceToSqr(w.pos);
			if (d < best && data(p).aura == AuraType.MAGE) {
				best = d;
				mage = p;
			}
		}
		if (mage != null) {
			Vec3 to = AuraFx.chest(mage).subtract(w.pos);
			double d = to.length();
			if (d < 0.7) {
				absorb(mage, w);
				return false;
			}
			w.vel = w.vel.scale(0.82).add(to.scale(1 / d).scale(0.06 + 0.25 / Math.max(1, d)));
		} else {
			// floats where it is, bobbing a little, slowing down
			w.vel = w.vel.scale(0.9).add(0, Math.sin((w.age + w.phase * 20) * 0.12) * 0.004, 0);
		}
		w.pos = w.pos.add(w.vel);
		w.d.setPos(w.pos.x, w.pos.y, w.pos.z);
		// fading out in its last second
		if (w.age == life - 20) scale(w.d, 0.05f, 20);
		if (w.age % 3 == 0) AuraFx.particles(w.level, ParticleTypes.SOUL_FIRE_FLAME, w.pos.x, w.pos.y - 0.1, w.pos.z, 1, 0.04, 0.02, 0.04, 0.005);
		if (w.age % 5 == 0) AuraFx.particles(w.level, AuraFx.dust(CYAN, 0.5f), w.pos.x, w.pos.y, w.pos.z, 1, 0.12, 0.12, 0.12, 0);
		return true;
	}

	private static void absorb(ServerPlayer p, Wisp w) {
		removeFx(w.d);
		addMana(p, AuraConfig.MAGE_WISP_MANA);
		addXp(p, data(p), AuraConfig.MAGE_WISP_XP);
		Vec3 c = AuraFx.chest(p);
		AuraFx.particles(w.level, AuraFx.dust(CYAN, 0.9f), c.x, c.y, c.z, 8, 0.3, 0.4, 0.3, 0);
		AuraFx.particles(w.level, ParticleTypes.SOUL_FIRE_FLAME, c.x, c.y, c.z, 4, 0.2, 0.3, 0.2, 0.02);
		w.level.playSound(null, p.getX(), p.getY(), p.getZ(), AuraSounds.AMETHYST_BLOCK_CHIME.value(), SoundSource.PLAYERS, 1.4f, 1.7f);
		w.level.playSound(null, p.getX(), p.getY(), p.getZ(), AuraSounds.EXPERIENCE_ORB_PICKUP.value(), SoundSource.PLAYERS, 0.4f, 0.7f);
	}

	// ---------------------------------------------------------------
	// Holds and lifecycle
	// ---------------------------------------------------------------

	/** Any Mage hold running (no other spell starts meanwhile). */
	static boolean busy(ServerPlayer p) {
		UUID id = p.getUUID();
		return BOLTS.containsKey(id) || ORBS.containsKey(id) || PRISMS.containsKey(id) || RAYS.containsKey(id) || Healer.busy(p) || Chronomancer.busy(p) || Warden.busy(p) || BlackMage.busy(p) || Elementalist.busy(p) || Summoner.busy(p);
	}

	/** A Mage branch was left (/aura branch default, or another branch): what it had running ends now. */
	static void endBranch(ServerPlayer p, Branch old) {
		if (old == Branch.HEALER) Healer.endBranch(p);
		else if (old == Branch.CHRONOMANCER) Chronomancer.endBranch(p);
		else if (old == Branch.WARDEN) Warden.endBranch(p);
		else if (old == Branch.BLACK_MAGE) BlackMage.endBranch(p);
		else if (old == Branch.ELEMENTALIST) Elementalist.endBranch(p);
		else if (old == Branch.SUMMONER) Summoner.endBranch(p);
		else if (old == Branch.BLOOD_MAGE) BloodMage.endBranch(p);
	}

	/** Frozen, stunned, dead or logged out: whatever the Mage held falls apart (the bolt fizzles, the orb pops, the Prism ends). */
	public static void dropHeld(ServerPlayer p) {
		if (BOLTS.remove(p.getUUID()) != null) NetworkHandler.sendBendAnim(p, BendingAnimPacket.NONE);
		if (RAYS.remove(p.getUUID()) != null) NetworkHandler.sendBendAnim(p, BendingAnimPacket.NONE);
		Orb o = ORBS.remove(p.getUUID());
		if (o != null) dropOrb(p, o);
		Prism pr = PRISMS.remove(p.getUUID());
		if (pr != null) endPrism(p, pr);
		Healer.dropHeld(p);
		Chronomancer.dropHeld(p);
		Warden.dropHeld(p);
		BlackMage.dropHeld(p);
		Elementalist.dropHeld(p);
		Summoner.dropHeld(p);
	}

	// ---------------------------------------------------------------
	// The staff's light: a vanilla light block (level MAGE_STAFF_LIGHT) at the holder's head, moved as they walk.
	// Ticket #21 (5.74.1): a holder whose client runs a shader pack gets the shader's own smooth hand light instead
	// (ApprenticeStaffItem answers Iris' item light question), so no block for them: each move of the block relit the
	// chunk sections around it and shaders flashed with every step.
	// ---------------------------------------------------------------

	/** player -> the light block placed for them (level and position). */
	private static final Map<UUID, Object[]> LIGHTS = new HashMap<>();
	/** Holders whose client lights the staff itself (shaders on, RiftInputPacket.HAND_LIGHT). */
	private static final java.util.Set<UUID> SHADER_HANDS = new java.util.HashSet<>();
	/** The block stays put while the head is this close to its middle (squared): fewer moves, fewer relights. */
	private static final double LIGHT_STAY_SQ = 1.3 * 1.3;
	/** An old block still lights the holder from this far (squared) while no new spot is free (tall grass, a doorway). */
	private static final double LIGHT_KEEP_SQ = 3.0 * 3.0;

	/** Holders who chose their own block light level (client setting, 0-15). Absent = the server's MAGE_STAFF_LIGHT. */
	private static final Map<UUID, Integer> OWN_LEVEL = new HashMap<>();

	/** The client's own level for its staff's light block: -1 = the server's setting. */
	public static void setOwnLevel(ServerPlayer p, int level) {
		if (level < 0) OWN_LEVEL.remove(p.getUUID());
		else OWN_LEVEL.put(p.getUUID(), Mth.clamp(level, 0, 15));
	}

	/** The client says whether it draws the staff's light itself (shaders on). */
	public static void setShaderHand(ServerPlayer p, boolean on) {
		if (on) SHADER_HANDS.add(p.getUUID());
		else SHADER_HANDS.remove(p.getUUID());
	}

	/** DEV: does this holder get a light block (false = their shaders light the staff)? */
	public static boolean devLightBlockFor(ServerPlayer p) {
		return !SHADER_HANDS.contains(p.getUUID());
	}

	/** Old light blocks that stay a moment after the new one is placed (the client gets block and light updates apart: no dark gap). */
	private static final List<Object[]> LATE_CLEAR = new ArrayList<>();
	private static final int LIGHT_OVERLAP_TICKS = 12;

	/** A jump this far (squared: a teleport) clears the old block at once: its chunk may unload before the late clear. */
	private static final double LIGHT_JUMP_SQ = 16.0 * 16.0;

	private static void lateClear(ServerLevel lv, net.minecraft.core.BlockPos old, long now, UUID holder) {
		LATE_CLEAR.add(new Object[]{lv, old, now + LIGHT_OVERLAP_TICKS, holder});
	}

	/** Clears this holder's old blocks now (logout: the chunk may unload before the late clear, leaving the block for good). */
	private static void flushLateClear(UUID holder) {
		for (var it = LATE_CLEAR.iterator(); it.hasNext();) {
			Object[] e = it.next();
			if (!holder.equals(e[3])) continue;
			it.remove();
			clearLight((ServerLevel) e[0], (net.minecraft.core.BlockPos) e[1]);
		}
	}

	private static void tickLateClear(long now) {
		if (LATE_CLEAR.isEmpty()) return;
		for (var it = LATE_CLEAR.iterator(); it.hasNext();) {
			Object[] e = it.next();
			if ((Long) e[2] > now) continue;
			it.remove();
			ServerLevel lv = (ServerLevel) e[0];
			net.minecraft.core.BlockPos pos = (net.minecraft.core.BlockPos) e[1];
			boolean inUse = false;
			for (Object[] cur : LIGHTS.values()) if (cur[0] == lv && pos.equals(cur[1])) inUse = true;
			if (!inUse) clearLight(lv, pos);
		}
	}

	private static void tickLights(MinecraftServer server) {
		tickLateClear(server.getTickCount());
		int serverLevel = Mth.clamp(AuraConfig.MAGE_STAFF_LIGHT, 0, 15);
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			// a player's own level only dims it: the server's value is the cap, and 0 is off for everyone
			int level = Math.min(OWN_LEVEL.getOrDefault(p.getUUID(), serverLevel), serverLevel);
			boolean lit = level > 0 && p.isAlive() && !p.isSpectator() && holdsStaff(p) && !SHADER_HANDS.contains(p.getUUID());
			Object[] had = LIGHTS.get(p.getUUID());
			ServerLevel lv = p.serverLevel();
			if (had != null && (!lit || had[0] != lv)) {
				clearLight((ServerLevel) had[0], (net.minecraft.core.BlockPos) had[1]);
				LIGHTS.remove(p.getUUID());
				had = null;
			}
			if (!lit) continue;
			net.minecraft.world.phys.Vec3 eye = p.getEyePosition();
			net.minecraft.core.BlockPos old = had == null ? null : (net.minecraft.core.BlockPos) had[1];
			boolean oldStands = old != null && lv.isLoaded(old) && lv.getBlockState(old).is(Blocks.LIGHT)
					&& lv.getBlockState(old).getValue(net.minecraft.world.level.block.LightBlock.LEVEL) == level; // a changed level re-places it
			if (oldStands && net.minecraft.world.phys.Vec3.atCenterOf(old).distanceToSqr(eye) <= LIGHT_STAY_SQ) continue;
			net.minecraft.core.BlockPos want = lightSpot(lv, eye, p.blockPosition());
			if (want == null) {
				// nowhere free right here: the old one keeps lighting them while it is close
				if (oldStands && net.minecraft.world.phys.Vec3.atCenterOf(old).distanceToSqr(eye) <= LIGHT_KEEP_SQ) continue;
				if (old != null) clearLight(lv, old);
				LIGHTS.remove(p.getUUID());
				continue;
			}
			// the new block first, then the old one goes: no dark tick in between
			lv.setBlock(want, Blocks.LIGHT.defaultBlockState().setValue(net.minecraft.world.level.block.LightBlock.LEVEL, level), 2);
			if (old != null && !old.equals(want)) {
				if (old.distSqr(want) > LIGHT_JUMP_SQ) clearLight(lv, old);
				else lateClear(lv, old, server.getTickCount(), p.getUUID());
			}
			LIGHTS.put(p.getUUID(), new Object[]{lv, want});
		}
		if (!LIGHTS.isEmpty()) {
			// holders who logged out
			LIGHTS.entrySet().removeIf(e -> {
				if (server.getPlayerList().getPlayer(e.getKey()) != null) return false;
				clearLight((ServerLevel) e.getValue()[0], (net.minecraft.core.BlockPos) e.getValue()[1]);
				return true;
			});
		}
	}

	/** Where the light may go: the head's block, else the feet's, else just above the head; only into air (never a block, water or someone else's light). */
	private static net.minecraft.core.BlockPos lightSpot(ServerLevel lv, net.minecraft.world.phys.Vec3 eye, net.minecraft.core.BlockPos feet) {
		net.minecraft.core.BlockPos head = net.minecraft.core.BlockPos.containing(eye);
		for (net.minecraft.core.BlockPos at : new net.minecraft.core.BlockPos[]{head, feet, head.above()}) {
			if (lv.isLoaded(at) && lv.getBlockState(at).isAir()) return at;
		}
		return null;
	}

	/** Takes our light block away again (only if it is still a light block). */
	private static void clearLight(ServerLevel level, net.minecraft.core.BlockPos pos) {
		if (level.isLoaded(pos) && level.getBlockState(pos).is(Blocks.LIGHT)) level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
	}

	public static void tickAll(MinecraftServer server) {
		long now = server.getTickCount();
		tickLights(server);
		tickBooks(server);
		tickDiscs();
		tickBarriers(server, now);
		if (!RAYS.isEmpty()) {
			for (var e : new ArrayList<>(RAYS.entrySet())) {
				ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
				if (p == null || !tickRay(p, e.getValue(), now)) RAYS.remove(e.getKey());
			}
		}
		if (!BOLTS.isEmpty()) {
			for (var e : new ArrayList<>(BOLTS.entrySet())) {
				ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
				if (p == null || !tickBolt(p, e.getValue(), now)) BOLTS.remove(e.getKey());
			}
		}
		if (!ORBS.isEmpty()) {
			for (Orb o : new ArrayList<>(ORBS.values())) {
				ServerPlayer p = server.getPlayerList().getPlayer(o.owner);
				boolean alive;
				try {
					alive = p != null && tickOrb(p, o, now);
				} catch (Exception ex) {
					com.toast.aurapoints.AuraPoints.LOGGER.error("Arcane Orb failed", ex);
					alive = false;
				}
				if (!alive) {
					if (p == null) removeFx(o.ball);
					ORBS.remove(o.owner);
				}
			}
		}
		if (!SHOTS.isEmpty()) SHOTS.removeIf(s -> {
			try {
				return !tickShot(server, s);
			} catch (Exception ex) {
				com.toast.aurapoints.AuraPoints.LOGGER.error("Arcane Orb shot failed", ex);
				removeFx(s.ball);
				return true;
			}
		});
		if (!PRISMS.isEmpty()) {
			for (Prism pr : new ArrayList<>(PRISMS.values())) {
				boolean alive;
				try {
					alive = tickPrism(server, pr);
				} catch (Exception ex) {
					com.toast.aurapoints.AuraPoints.LOGGER.error("Last Prism failed", ex);
					endPrism(server.getPlayerList().getPlayer(pr.owner), pr);
					alive = false;
				}
				if (!alive) PRISMS.remove(pr.owner);
			}
		}
		if (!WISPS.isEmpty()) WISPS.removeIf(w -> !tickWisp(server, w));
		Healer.tickAll(server);
		Chronomancer.tickAll(server);
		Warden.tickAll(server);
		BlackMage.tickAll(server);
		Elementalist.tickAll(server);
		Summoner.tickAll(server);
		BloodMage.tickAll(server);
		SpellMark.tickAll(server);
	}

	public static void onLogout(ServerPlayer p) {
		dropHeld(p);
		Object[] light = LIGHTS.remove(p.getUUID());
		if (light != null) clearLight((ServerLevel) light[0], (net.minecraft.core.BlockPos) light[1]);
		flushLateClear(p.getUUID());
		SHADER_HANDS.remove(p.getUUID());
		OWN_LEVEL.remove(p.getUUID());
		BARRIERS.remove(p.getUUID());
		LAST_SPEND.remove(p.getUUID());
		LAST_CAST.remove(p.getUUID());
		SENT.remove(p.getUUID());
		Healer.onLogout(p);
		Chronomancer.onLogout(p);
		Warden.onLogout(p);
		BlackMage.onLogout(p);
		Elementalist.onLogout(p);
		Summoner.onLogout(p);
		BloodMage.onLogout(p);
		SpellMark.onLogout(p);
	}

	/** Respawned: the held spells are gone (the pool keeps what it had). */
	public static void onRespawn(ServerPlayer p) {
		dropHeld(p);
		BARRIERS.remove(p.getUUID());
		Healer.onLogout(p);
		Chronomancer.onRespawn(p);
		Warden.onRespawn(p);
		BlackMage.onRespawn(p);
		BloodMage.onRespawn(p);
		Elementalist.onLogout(p);
		if (p.getServer() != null) sync(p, data(p), true);
	}

	/** Server stop: nothing carries into the next world. */
	public static void clearAll() {
		for (Object[] light : LIGHTS.values()) clearLight((ServerLevel) light[0], (net.minecraft.core.BlockPos) light[1]);
		LIGHTS.clear();
		// old blocks still waiting for their late clear would be saved into the world
		for (Object[] e : LATE_CLEAR) clearLight((ServerLevel) e[0], (net.minecraft.core.BlockPos) e[1]);
		LATE_CLEAR.clear();
		SHADER_HANDS.clear();
		OWN_LEVEL.clear();
		for (Orb o : ORBS.values()) removeFx(o.ball);
		for (Shot s : SHOTS) removeFx(s.ball);
		for (Prism pr : PRISMS.values()) endPrism(null, pr);
		for (Wisp w : WISPS) removeFx(w.d);
		for (Book b : BOOKS.values()) b.remove();
		BOOKS.clear();
		for (Display.ItemDisplay d : DISCS.keySet()) removeFx(d);
		DISCS.clear();
		for (Display.ItemDisplay d : COLUMNS.keySet()) removeFx(d);
		COLUMNS.clear();
		BOLTS.clear();
		RAYS.clear();
		ORBS.clear();
		SHOTS.clear();
		PRISMS.clear();
		WISPS.clear();
		BARRIERS.clear();
		Healer.clearAll();
		Chronomancer.clearAll();
		Warden.clearAll();
		BlackMage.clearAll();
		Elementalist.clearAll();
		Summoner.clearAll();
		BloodMage.clearAll();
		SpellMark.clearAll();
		LAST_SPEND.clear();
		LAST_CAST.clear();
		SENT.clear();
		LIVE.clear();
	}

	// ---------------------------------------------------------------
	// Dev test hooks
	// ---------------------------------------------------------------

	public static int wispCount() {
		return WISPS.size();
	}

	public static boolean holdingOrb(ServerPlayer p) {
		return ORBS.containsKey(p.getUUID());
	}

	public static boolean holdingRay(ServerPlayer p) {
		return RAYS.containsKey(p.getUUID());
	}

	public static boolean holdingBolt(ServerPlayer p) {
		return BOLTS.containsKey(p.getUUID());
	}

	/** Dev: the mana pool straight to {@code mana} (and the HUD told). */
	public static void devSetMana(ServerPlayer p, double mana) {
		setMana(p, data(p), mana);
	}

	/** Dev: mana XP straight in (level-ups included). */
	public static void devAddXp(ServerPlayer p, double xp) {
		addXp(p, data(p), xp);
	}

	/** Dev: forget when this player last spent (regen starts at once). */
	public static void devForgetSpend(ServerPlayer p) {
		LAST_SPEND.remove(p.getUUID());
	}

	/** Dev: forget the cast delay so a test can cast twice in one tick. */
	public static void devReady(ServerPlayer p) {
		LAST_CAST.remove(p.getUUID());
	}

	/** Dev: tick one player's holds (fake players don't tick, but the server loop finds them through the player list only). */
	public static void devTick(ServerPlayer p, long now) {
		Bolt b = BOLTS.get(p.getUUID());
		if (b != null && !tickBolt(p, b, now)) BOLTS.remove(p.getUUID());
		Ray r = RAYS.get(p.getUUID());
		if (r != null && !tickRay(p, r, now)) RAYS.remove(p.getUUID());
		Orb o = ORBS.get(p.getUUID());
		if (o != null && !tickOrb(p, o, now)) ORBS.remove(p.getUUID());
	}
}
