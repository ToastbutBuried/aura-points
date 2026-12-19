package com.toast.aurapoints.data;

import com.toast.aurapoints.ability.AuraType;
import net.minecraft.nbt.CompoundTag;

/**
 * Persistent per-player state. One instance per player, keyed by UUID in
 * {@link AuraState}. The aura is saved by NAME (not ordinal) so adding or
 * removing auras later never scrambles saved data. Old-format saves are
 * ignored; the one-time login wipe resets them anyway.
 *
 * The Aura balance is NOT here: it lives on the scoreboard so datapacks can
 * read and change it (see AuraCurrency).
 */
public class AuraPlayerData {

	/** The rolled aura, or null before the first roll. */
	public AuraType aura = null;

	/** True once the free first roll has been used. */
	public boolean freeRollUsed = false;

	/** Skill points bought with /aura redeem so far; drives the rising price. */
	public int skillPointsBought = 0;

	/** True once a boss (#aurapoints:bosses) has been defeated and the PvP tree unlocked. */
	public boolean pvpUnlocked = false;

	/** Last wipe version this player went through (see AuraConfig.WIPE_VERSION). */
	public int wipeVersion = 0;

	/** /aura selfhide: also hide yourself (third person) while Shadow-cloaked. */
	public boolean selfHide = false;

	/** Active abilities bought in /aura shop (passives need no buying). */
	public final java.util.Set<com.toast.aurapoints.ability.AuraAbilities.Ability> owned =
			java.util.EnumSet.noneOf(com.toast.aurapoints.ability.AuraAbilities.Ability.class);

	/** Aura spent in the shop, refunded by the Rokaka Fruit. */
	public int shopSpent = 0;

	/** One-time: players who had an aura before the shop existed get its abilities for free. */
	public boolean shopMigrated = false;

	/** The newest changelog version this player has seen with /changelog ("" = never looked). */
	public String changelogSeen = "";

	/** Verdant's Bloom: on unless the player switched it off with /aura bloom. */
	public boolean bloomOn = true;

	/** Shadow's Nightstalker: Night Vision on unless the player switched it off with /aura nightvision. */
	public boolean nightVisionOn = true;

	/** /aura lock: an admin switched this player's aura off - no actives, no passives - until /aura unlock. */
	public boolean locked = false;

	/**
	 * Where /aura arena took this player from (dimension id, position, look, game mode id), to put them back on
	 * /aura arena leave. "" = not in the arena (or got there some other way).
	 */
	public String arenaReturnDim = "";
	public double arenaReturnX, arenaReturnY, arenaReturnZ;
	public float arenaReturnYaw, arenaReturnPitch;
	public int arenaReturnMode = 0;

	/** Training grounds: true = this player switched their cooldowns back on there (off by default). */
	public boolean trainingCooldowns = false;

	/** Auras whose Awakening this player completed: their Ultimate is unlocked (ability/Ultimates). Saved by name. */
	public final java.util.Set<AuraType> awakened = java.util.EnumSet.noneOf(AuraType.class);
	/** Auras whose Awakening quest is done: the arena altar's ritual is open for them (5.26). */
	public final java.util.Set<AuraType> altarUnlocked = java.util.EnumSet.noneOf(AuraType.class);
	/** Auras whose Aura Trial (arena/AuraTrial) this player finished at least once (retakes are always open). */
	public final java.util.Set<AuraType> trialDone = java.util.EnumSet.noneOf(AuraType.class);
	/** Aura Rifts (5.41.0): the auras whose rift this player cleared, and where a rift sends them back to (null = not in one). */
	public final java.util.Set<AuraType> riftAuras = java.util.EnumSet.noneOf(AuraType.class);
	public CompoundTag riftReturn = null;
	/** Loadout presets per aura (5.38.0, ability/Loadouts) and which one is on. */
	public final java.util.Map<AuraType, java.util.List<LoadoutPreset>> loadouts = new java.util.EnumMap<>(AuraType.class);
	public final java.util.Map<AuraType, Integer> activeLoadout = new java.util.EnumMap<>(AuraType.class);
	/** Training Hall challenge cards (5.37.0): the day (epoch day) and aura id they were rolled for, and which of the three are done (bits). */
	public long trainerDay = Long.MIN_VALUE;
	public String trainerAura = "";
	public int trainerDone = 0;
	/** Not saved: an Aura Trial runs and the player is in the Training Hall, so the whole kit works (AuraAbilities.hasAbility, casts, chains). */
	public transient boolean trialKit = false;
	/** Not saved (5.81.0): an ability a Black Mage stole and is casting right now (Theft): hasAbility lets it through until BlackMage ends the borrow. */
	public transient com.toast.aurapoints.ability.AuraAbilities.Ability borrowed = null;

	/** Every aura this player has held (recorded from 4.98 on; arena/WaveAuras also counts older evidence). Saved by name. */
	public final java.util.Set<AuraType> rolled = java.util.EnumSet.noneOf(AuraType.class);

	/** Wave Survival aura switch: the real aura while a borrowed one is held (null = none borrowed), see arena/WaveAuras. */
	public AuraType arenaRealAura = null;
	/** Wave twist vote in hotbar mode: the real hotbar, kept here (saved) until the vote ends (arena/WaveTwists). */
	public CompoundTag twistHotbar = null;
	/**
	 * Wave Survival (5.88.0, arena/WaveProgress): the highest wave cleared in any run (cosmetics), the highest checkpoint
	 * owned (the wave cleared for it: 10, 20 ...; 0 = none), and whether both were filled from the old stat and boards.
	 */
	public int waveBest = 0;
	public int waveCheckpoint = 0;
	public boolean waveFilled = false;

	/** Aura Mastery level per aura (ability/Mastery), kept when rerolling. Saved by aura name. */
	public final java.util.Map<AuraType, Integer> mastery = new java.util.EnumMap<>(AuraType.class);

	/** Aura branch picked per aura (ability/Branch); only counts at the Mastery level it needs. Saved by name. */
	public final java.util.Map<AuraType, com.toast.aurapoints.ability.Branch> branches = new java.util.EnumMap<>(AuraType.class);
	/** Auras whose branch was picked at least once (5.72.4): the free first pick is used up, even after going back to the default (Mage). */
	public final java.util.Set<AuraType> branchUsed = java.util.EnumSet.noneOf(AuraType.class);

	/** Cosmetics owned (cosmetic/Cosmetics ids) and the one worn per kind (kind id -> cosmetic id). */
	public final java.util.Set<String> cosmetics = new java.util.LinkedHashSet<>();
	public final java.util.Map<String, String> equipped = new java.util.HashMap<>();

	/** Weekly challenges (cosmetic/Weekly): the week (its Monday's epoch day) and seed these are for, done bits, counters, stat baselines. */
	public long weeklyWeek = Long.MIN_VALUE;
	public int weeklySeed = 0;
	public int weeklyDone = 0;
	public final int[] weeklyProgress = new int[3];
	public final int[] weeklyBase = new int[3];
	/** Lifetime: weekly challenges finished, and weeks with all three done. */
	public int weeklyCompleted = 0;
	public int weeklyFullWeeks = 0;
	/** Weekly recap (5.76 W8, cosmetic/WeeklyRecap): this week's counters (the week = its Monday's epoch day), and last week's to show. */
	public long recapWeek = Long.MIN_VALUE, recapLastWeek = Long.MIN_VALUE;
	public final int[] recap = new int[com.toast.aurapoints.cosmetic.WeeklyRecap.COUNT], recapLast = new int[com.toast.aurapoints.cosmetic.WeeklyRecap.COUNT];
	public int recapLastDone = 0;
	public boolean recapPending = false;

	/** Aura Book tutorial (menu/Tutorial): OFFER 0, STARTED 1, DONE 2, DISMISSED 3, and the current step. */
	public int tutorialState = 0;
	public int tutorialStep = 0;
	/** Not saved: seconds since the roll step's aura arrived (lets the reveal play). */
	public int tutorialStepTicks = 0;
	/** The free Aura Book was handed out (first join after 5.1.0). */
	public boolean bookGiven = false;
	/** Blood aura's blood bar (see Blood.addBlood). */
	public int bloodBar = 0;
	/** Mage (ability/Mage): the mana pool (-1 = full, never set), mana level (1+) and XP toward the next, the free wand handed out. */
	public double mageMana = -1;
	public int mageLevel = 1;
	public double mageXp = 0;
	public boolean mageWandGiven = false;

	/**
	 * Mjölnir's bond (5.71.0, ability/MjolnirSummon): the hammer bound to this player (null = none), its generation (a
	 * copy with an older one is dead), and where it was last seen: kind (0 unknown, 1 resting, 2 in an inventory, 3 in
	 * the air), dimension id and block position.
	 */
	public java.util.UUID mjolnirId = null;
	public int mjolnirGen = 0;
	public int mjolnirKind = 0;
	/** Hammers kept through a death with nowhere near to stand (void, sealed in rock), saved item tags: handed back on respawn or login (5.74.14). */
	public net.minecraft.nbt.ListTag mjolnirKept = null;
	public String mjolnirDim = "";
	public long mjolnirPos = 0;

	public CompoundTag writeNbt() {
		CompoundTag nbt = new CompoundTag();
		if (aura != null) nbt.putString("aura", aura.name());
		nbt.putBoolean("freeRollUsed", freeRollUsed);
		nbt.putInt("skillPointsBought", skillPointsBought);
		nbt.putBoolean("pvpUnlocked", pvpUnlocked);
		nbt.putInt("wipeVersion", wipeVersion);
		nbt.putBoolean("selfHide", selfHide);
		net.minecraft.nbt.ListTag ownedList = new net.minecraft.nbt.ListTag();
		for (var a : owned) ownedList.add(net.minecraft.nbt.StringTag.valueOf(a.name()));
		nbt.put("owned", ownedList);
		nbt.putInt("shopSpent", shopSpent);
		nbt.putBoolean("shopMigrated", shopMigrated);
		nbt.putString("changelogSeen", changelogSeen);
		nbt.putBoolean("bloomOff", !bloomOn);
		nbt.putBoolean("nightVisionOff", !nightVisionOn);
		nbt.putBoolean("locked", locked);
		nbt.putInt("tutorialState", tutorialState);
		nbt.putInt("tutorialStep", tutorialStep);
		nbt.putBoolean("bookGiven", bookGiven);
		if (bloodBar > 0) nbt.putInt("bloodBar", bloodBar);
		if (mageMana >= 0) nbt.putDouble("mageMana", mageMana);
		if (mageLevel > 1) nbt.putInt("mageLevel", mageLevel);
		if (mageXp > 0) nbt.putDouble("mageXp", mageXp);
		if (mageWandGiven) nbt.putBoolean("mageWandGiven", true);
		if (mjolnirKept != null && !mjolnirKept.isEmpty()) nbt.put("mjolnirKept", mjolnirKept);
		if (mjolnirId != null) {
			CompoundTag mj = new CompoundTag();
			mj.putUUID("id", mjolnirId);
			mj.putInt("gen", mjolnirGen);
			mj.putInt("kind", mjolnirKind);
			mj.putString("dim", mjolnirDim);
			mj.putLong("pos", mjolnirPos);
			nbt.put("mjolnir", mj);
		}
		if (!arenaReturnDim.isEmpty()) {
			CompoundTag back = new CompoundTag();
			back.putString("dim", arenaReturnDim);
			back.putDouble("x", arenaReturnX);
			back.putDouble("y", arenaReturnY);
			back.putDouble("z", arenaReturnZ);
			back.putFloat("yaw", arenaReturnYaw);
			back.putFloat("pitch", arenaReturnPitch);
			back.putInt("mode", arenaReturnMode);
			nbt.put("arenaReturn", back);
		}
		nbt.putBoolean("trainingCooldowns", trainingCooldowns);
		CompoundTag masteryTag = new CompoundTag();
		for (var e : mastery.entrySet()) masteryTag.putInt(e.getKey().name(), e.getValue());
		nbt.put("mastery", masteryTag);
		net.minecraft.nbt.ListTag awakenedList = new net.minecraft.nbt.ListTag();
		for (AuraType a : awakened) awakenedList.add(net.minecraft.nbt.StringTag.valueOf(a.name()));
		nbt.put("awakened", awakenedList);
		net.minecraft.nbt.ListTag altarList = new net.minecraft.nbt.ListTag();
		for (AuraType a : altarUnlocked) altarList.add(net.minecraft.nbt.StringTag.valueOf(a.name()));
		nbt.put("altarUnlocked", altarList);
		net.minecraft.nbt.ListTag trialList = new net.minecraft.nbt.ListTag();
		for (AuraType a : trialDone) trialList.add(net.minecraft.nbt.StringTag.valueOf(a.name()));
		nbt.put("trialDone", trialList);
		net.minecraft.nbt.CompoundTag trainer = new net.minecraft.nbt.CompoundTag();
		trainer.putLong("day", trainerDay);
		trainer.putString("aura", trainerAura);
		trainer.putInt("done", trainerDone);
		nbt.put("trainer", trainer);
		net.minecraft.nbt.ListTag rolledList = new net.minecraft.nbt.ListTag();
		for (AuraType a : rolled) rolledList.add(net.minecraft.nbt.StringTag.valueOf(a.name()));
		nbt.put("rolled", rolledList);
		if (!branches.isEmpty()) {
			CompoundTag picked = new CompoundTag();
			for (var e : branches.entrySet()) picked.putString(e.getKey().name(), e.getValue().name());
			nbt.put("branches", picked);
		}
		if (!branchUsed.isEmpty()) {
			net.minecraft.nbt.ListTag used = new net.minecraft.nbt.ListTag();
			for (AuraType a : branchUsed) used.add(net.minecraft.nbt.StringTag.valueOf(a.name()));
			nbt.put("branchUsed", used);
		}
		if (arenaRealAura != null) nbt.putString("arenaRealAura", arenaRealAura.name());
		if (twistHotbar != null) nbt.put("twistHotbar", twistHotbar);
		if (waveBest > 0) nbt.putInt("waveBest", waveBest);
		if (waveCheckpoint > 0) nbt.putInt("waveCheckpoint", waveCheckpoint);
		if (waveFilled) nbt.putBoolean("waveFilled", true);
		net.minecraft.nbt.ListTag cosmeticList = new net.minecraft.nbt.ListTag();
		for (String c : cosmetics) cosmeticList.add(net.minecraft.nbt.StringTag.valueOf(c));
		nbt.put("cosmetics", cosmeticList);
		CompoundTag equippedTag = new CompoundTag();
		for (var e : equipped.entrySet()) equippedTag.putString(e.getKey(), e.getValue());
		nbt.put("equipped", equippedTag);
		CompoundTag weekly = new CompoundTag();
		weekly.putLong("week", weeklyWeek);
		weekly.putInt("seed", weeklySeed);
		weekly.putInt("done", weeklyDone);
		weekly.putIntArray("progress", weeklyProgress);
		weekly.putIntArray("base", weeklyBase);
		weekly.putInt("completed", weeklyCompleted);
		weekly.putInt("fullWeeks", weeklyFullWeeks);
		nbt.put("weekly", weekly);
		CompoundTag recapTag = new CompoundTag();
		recapTag.putLong("week", recapWeek);
		recapTag.putIntArray("counts", recap);
		recapTag.putLong("lastWeek", recapLastWeek);
		recapTag.putIntArray("last", recapLast);
		recapTag.putInt("lastDone", recapLastDone);
		recapTag.putBoolean("pending", recapPending);
		nbt.put("recap", recapTag);
		CompoundTag lo = new CompoundTag();
		for (var e : loadouts.entrySet()) {
			if (e.getValue().isEmpty()) continue;
			CompoundTag one = new CompoundTag();
			net.minecraft.nbt.ListTag list = new net.minecraft.nbt.ListTag();
			for (LoadoutPreset p : e.getValue()) list.add(p.write());
			one.put("presets", list);
			one.putInt("active", activeLoadout.getOrDefault(e.getKey(), 0));
			lo.put(e.getKey().name(), one);
		}
		nbt.put("loadouts", lo);
		net.minecraft.nbt.ListTag ra = new net.minecraft.nbt.ListTag();
		for (AuraType a : riftAuras) ra.add(net.minecraft.nbt.StringTag.valueOf(a.name()));
		nbt.put("riftAuras", ra);
		if (riftReturn != null) nbt.put("riftReturn", riftReturn);
		return nbt;
	}

	/**
	 * Void was an aura until 5.10.0 and is Shadow's Dark branch now: old saves read it as Shadow (voidSeen is set so the
	 * caller can hand out the branch). Null for an aura that no longer exists.
	 */
	private static AuraType parseAura(String name, boolean[] voidSeen) {
		if (name.equals("VOID")) {
			voidSeen[0] = true;
			return AuraType.SHADOW;
		}
		try {
			return AuraType.valueOf(name);
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	public static AuraPlayerData readNbt(CompoundTag nbt) {
		AuraPlayerData data = new AuraPlayerData();
		boolean[] voidAura = {false}; // the held aura was Void
		boolean[] voidAny = {false};
		data.freeRollUsed = nbt.getBoolean("freeRollUsed");
		data.skillPointsBought = nbt.getInt("skillPointsBought");
		data.pvpUnlocked = nbt.getBoolean("pvpUnlocked");
		data.wipeVersion = nbt.getInt("wipeVersion");
		data.selfHide = nbt.getBoolean("selfHide");
		data.locked = nbt.getBoolean("locked");
		data.tutorialState = nbt.getInt("tutorialState");
		data.tutorialStep = nbt.getInt("tutorialStep");
		data.bookGiven = nbt.getBoolean("bookGiven");
		data.bloodBar = nbt.getInt("bloodBar");
		data.mageMana = nbt.contains("mageMana") ? nbt.getDouble("mageMana") : -1;
		data.mageLevel = Math.max(1, nbt.getInt("mageLevel"));
		data.mageXp = nbt.getDouble("mageXp");
		data.mageWandGiven = nbt.getBoolean("mageWandGiven");
		if (nbt.contains("mjolnirKept")) data.mjolnirKept = nbt.getList("mjolnirKept", net.minecraft.nbt.Tag.TAG_COMPOUND);
		if (nbt.contains("mjolnir")) {
			CompoundTag mj = nbt.getCompound("mjolnir");
			if (mj.hasUUID("id")) data.mjolnirId = mj.getUUID("id");
			data.mjolnirGen = mj.getInt("gen");
			data.mjolnirKind = mj.getInt("kind");
			data.mjolnirDim = mj.getString("dim");
			data.mjolnirPos = mj.getLong("pos");
		}
		data.shopSpent = nbt.getInt("shopSpent");
		data.shopMigrated = nbt.getBoolean("shopMigrated");
		data.changelogSeen = nbt.getString("changelogSeen");
		data.bloomOn = !nbt.getBoolean("bloomOff");
		data.nightVisionOn = !nbt.getBoolean("nightVisionOff");
		if (nbt.contains("arenaReturn")) {
			CompoundTag back = nbt.getCompound("arenaReturn");
			data.arenaReturnDim = back.getString("dim");
			data.arenaReturnX = back.getDouble("x");
			data.arenaReturnY = back.getDouble("y");
			data.arenaReturnZ = back.getDouble("z");
			data.arenaReturnYaw = back.getFloat("yaw");
			data.arenaReturnPitch = back.getFloat("pitch");
			data.arenaReturnMode = back.getInt("mode");
		}
		data.trainingCooldowns = nbt.getBoolean("trainingCooldowns");
		var altarList = nbt.getList("altarUnlocked", net.minecraft.nbt.Tag.TAG_STRING);
		for (int i = 0; i < altarList.size(); i++) {
			AuraType a = parseAura(altarList.getString(i), voidAny);
			if (a != null) data.altarUnlocked.add(a);
		}
		if (nbt.contains("trainer")) {
			var trainer = nbt.getCompound("trainer");
			data.trainerDay = trainer.getLong("day");
			data.trainerAura = trainer.getString("aura");
			data.trainerDone = trainer.getInt("done");
		}
		var trialList = nbt.getList("trialDone", net.minecraft.nbt.Tag.TAG_STRING);
		for (int i = 0; i < trialList.size(); i++) {
			AuraType a = parseAura(trialList.getString(i), voidAny);
			if (a != null) data.trialDone.add(a);
		}
		var awakenedList = nbt.getList("awakened", net.minecraft.nbt.Tag.TAG_STRING);
		for (int i = 0; i < awakenedList.size(); i++) {
			AuraType a = parseAura(awakenedList.getString(i), voidAny);
			if (a != null) data.awakened.add(a); // Void's awakening is Shadow's now
		}
		CompoundTag masteryTag = nbt.getCompound("mastery");
		for (String key : masteryTag.getAllKeys()) {
			int level = masteryTag.getInt(key);
			AuraType a = parseAura(key, voidAny);
			if (a != null && level > 0) data.mastery.merge(a, Math.min(5, level), Math::max);
		}
		var cosmeticList = nbt.getList("cosmetics", net.minecraft.nbt.Tag.TAG_STRING);
		for (int i = 0; i < cosmeticList.size(); i++) data.cosmetics.add(cosmeticList.getString(i));
		CompoundTag equippedTag = nbt.getCompound("equipped");
		for (String key : equippedTag.getAllKeys()) data.equipped.put(key, equippedTag.getString(key));
		if (nbt.contains("weekly")) {
			CompoundTag weekly = nbt.getCompound("weekly");
			data.weeklyWeek = weekly.getLong("week");
			data.weeklySeed = weekly.getInt("seed");
			data.weeklyDone = weekly.getInt("done");
			int[] progress = weekly.getIntArray("progress"), base = weekly.getIntArray("base");
			System.arraycopy(progress, 0, data.weeklyProgress, 0, Math.min(progress.length, data.weeklyProgress.length));
			System.arraycopy(base, 0, data.weeklyBase, 0, Math.min(base.length, data.weeklyBase.length));
			data.weeklyCompleted = weekly.getInt("completed");
			data.weeklyFullWeeks = weekly.getInt("fullWeeks");
		}
		if (nbt.contains("recap")) {
			CompoundTag recapTag = nbt.getCompound("recap");
			data.recapWeek = recapTag.getLong("week");
			data.recapLastWeek = recapTag.getLong("lastWeek");
			int[] counts = recapTag.getIntArray("counts"), last = recapTag.getIntArray("last");
			System.arraycopy(counts, 0, data.recap, 0, Math.min(counts.length, data.recap.length));
			System.arraycopy(last, 0, data.recapLast, 0, Math.min(last.length, data.recapLast.length));
			data.recapLastDone = recapTag.getInt("lastDone");
			data.recapPending = recapTag.getBoolean("pending");
		}
		var ownedList = nbt.getList("owned", net.minecraft.nbt.Tag.TAG_STRING);
		for (int i = 0; i < ownedList.size(); i++) {
			try {
				data.owned.add(com.toast.aurapoints.ability.AuraAbilities.Ability.valueOf(ownedList.getString(i)));
			} catch (IllegalArgumentException ignored) {
				// ability no longer exists
			}
		}
		if (nbt.contains("branches")) {
			CompoundTag picked = nbt.getCompound("branches");
			for (String key : picked.getAllKeys()) {
				try {
					data.branches.put(AuraType.valueOf(key), com.toast.aurapoints.ability.Branch.valueOf(picked.getString(key)));
				} catch (IllegalArgumentException ignored) {
					// aura or branch no longer exists
				}
			}
		}
		var rolledList = nbt.getList("rolled", net.minecraft.nbt.Tag.TAG_STRING);
		for (int i = 0; i < rolledList.size(); i++) {
			AuraType a = parseAura(rolledList.getString(i), voidAny);
			if (a != null) data.rolled.add(a);
		}
		var used = nbt.getList("branchUsed", net.minecraft.nbt.Tag.TAG_STRING);
		for (int i = 0; i < used.size(); i++) {
			AuraType a = parseAura(used.getString(i), voidAny);
			if (a != null) data.branchUsed.add(a);
		}
		data.branchUsed.addAll(data.branches.keySet()); // saves from before 5.72.4: a held branch means the free pick is gone
		if (nbt.contains("twistHotbar")) data.twistHotbar = nbt.getCompound("twistHotbar");
		data.waveBest = Math.max(0, nbt.getInt("waveBest"));
		data.waveCheckpoint = Math.max(0, nbt.getInt("waveCheckpoint"));
		data.waveFilled = nbt.getBoolean("waveFilled");
		if (nbt.contains("arenaRealAura")) data.arenaRealAura = parseAura(nbt.getString("arenaRealAura"), voidAny);
		if (nbt.contains("aura")) {
			data.aura = parseAura(nbt.getString("aura"), voidAura); // null: the aura no longer exists, the player rolls again
		}
		// Void -> Shadow Dark: a player who held Void keeps its kit (Shadow Mastery V is the price of the branch, so it is granted)
		if (voidAura[0]) {
			data.branches.put(AuraType.SHADOW, com.toast.aurapoints.ability.Branch.DARK);
			data.mastery.merge(AuraType.SHADOW, 5, Math::max);
			data.rolled.add(AuraType.SHADOW);
		}
		var ra = nbt.getList("riftAuras", net.minecraft.nbt.Tag.TAG_STRING);
		for (int i = 0; i < ra.size(); i++) {
			AuraType a = parseAura(ra.getString(i), new boolean[1]);
			if (a != null) data.riftAuras.add(a);
		}
		if (nbt.contains("riftReturn")) data.riftReturn = nbt.getCompound("riftReturn");
		CompoundTag lo = nbt.getCompound("loadouts");
		for (String key : lo.getAllKeys()) {
			AuraType a = parseAura(key, new boolean[1]);
			if (a == null) continue;
			CompoundTag one = lo.getCompound(key);
			var list = one.getList("presets", net.minecraft.nbt.Tag.TAG_COMPOUND);
			java.util.List<LoadoutPreset> presets = new java.util.ArrayList<>();
			for (int i = 0; i < list.size(); i++) presets.add(LoadoutPreset.read(list.getCompound(i)));
			if (presets.isEmpty()) continue;
			data.loadouts.put(a, presets);
			data.activeLoadout.put(a, one.getInt("active"));
		}
		return data;
	}
}
