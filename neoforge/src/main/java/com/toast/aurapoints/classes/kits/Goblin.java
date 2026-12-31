package com.toast.aurapoints.classes.kits;

import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.classes.core.Aura;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.classes.core.MovesApi;
import com.toast.aurapoints.classes.core.Net;
import com.toast.aurapoints.classes.moves.Move;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.Tags;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Pickpockets silly trinkets, never real items. Where each one is, is written down in {@link GoblinPockets}. */
final class Goblin extends ClassKit {
	static final List<PlayerClass.Feat> FEATS = List.of(
			new PlayerClass.Feat("steal", "Steal a trinket", 3, "Quieter Steps"),
			new PlayerClass.Feat("stash", "Bring trinkets to your stash", 5, "Smoke Exit"));

	private static final ResourceLocation SMOKE = ClassesAddon.id("goblin_smoke");
	/** Mobs whose pockets were emptied (by anybody); the oldest are forgotten. */
	private static final Set<UUID> PICKED = Collections.newSetFromMap(new LinkedHashMap<>() {
		@Override
		protected boolean removeEldestEntry(Map.Entry<UUID, Boolean> e) {
			return size() > 3000;
		}
	});
	/** "thief victim" -> tick: the same friend counts for the feat once in ten minutes. */
	private static final Map<String, Integer> COUNTED = new HashMap<>();
	/** Thief and victim -> tick from which they may try again. Outlives a kit, or changing the class would clear it. */
	private static final Map<String, Integer> AGAIN = new HashMap<>();

	static void forgetAll() {
		PICKED.clear();
		COUNTED.clear();
		AGAIN.clear();
	}

	@Nullable
	private LivingEntity at;
	private int progress;
	private boolean rustled;
	private int silly = -1;
	private Vec3 takenAt = Vec3.ZERO;
	private long smokeUntil = -1, saidClose = -1000;

	@Override
	public List<String> moves() {
		return List.of(
				"Sneak behind + hold right click, empty hand|Pick a pocket|1",
				"Left click a thief|Slap your trinket loose|1",
				"/class stash|Put your stash here|1",
				"Always|Mobs see you later, pockets rustle later|2",
				"Caught|Vanish in smoke|3");
	}

	int silly() {
		return silly;
	}

	boolean carries() {
		return silly >= 0 || GoblinPockets.carried(player) != null;
	}

	/** Pockets closed: the thing from a mob is gone too. */
	void empty() {
		silly = -1;
		over(true);
	}

	@Override
	protected void stop() {
		over(true);
		silly = -1;
		smokeUntil = -1;
		var speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) speed.removeModifier(SMOKE);
		GoblinPockets.dropAll(player);
	}

	// ---- the hand

	@Override
	protected void input(String action, CompoundTag t) {
		if (action.equals("unpick")) over(false);
		else if (action.equals("pick") && at == null && player.level().getEntity(t.getInt("id")) instanceof LivingEntity e) {
			String no = refusal(e);
			if (no != null) {
				if (!no.isEmpty()) GoblinPockets.bar(player, no, 0xA9B0BC);
				told(e, no.startsWith("Nothing"));
				return;
			}
			at = e;
			progress = 0;
			rustled = false;
			MovesApi.impl.showMove(player, Move.PICKPOCKET, e);
			tell(3);
		}
	}

	private void tell(int state) {
		CompoundTag t = new CompoundTag();
		t.putInt("id", player.getId());
		t.putInt("s", state);
		Net.sendTracking(player, "run", t);
	}

	/** The own client: the hand is out of the pocket; {@code nothing} = there is nothing to get from this one. */
	private void told(LivingEntity e, boolean nothing) {
		CompoundTag t = new CompoundTag();
		t.putInt("id", e.getId());
		t.putBoolean("nothing", nothing);
		Net.send(player, "gobme", t);
	}

	private void over(boolean tellClient) {
		if (at == null) return;
		LivingEntity e = at;
		at = null;
		progress = 0;
		rustled = false;
		if (player.hasDisconnected()) return;
		tell(0);
		if (tellClient) told(e, false);
	}

	private String key(LivingEntity e) {
		return player.getUUID() + " " + e.getUUID();
	}

	/** Where they look against where the thief is: 1 = straight at them, -1 = straight away. */
	static double sees(LivingEntity e, ServerPlayer thief) {
		Vec3 to = thief.position().subtract(e.position()).multiply(1, 0, 1);
		return to.lengthSqr() < 1.0E-4 ? 1 : Vec3.directionFromRotation(0, e.getYHeadRot()).dot(to.normalize());
	}

	private boolean holds(LivingEntity e, double more) {
		return e.isAlive() && e.level() == player.level() && MovesApi.impl.able(player) && MovesApi.impl.carried(player) == null && player.isShiftKeyDown() && player.getMainHandItem().isEmpty()
				&& e.getBoundingBox().distanceToSqr(player.getEyePosition()) < Mth.square(AuraConfig.GOBLIN_REACH + more) && player.hasLineOfSight(e);
	}

	/** Null = go on, "" = no without a word, else why not. */
	@Nullable
	private String refusal(LivingEntity e) {
		if (e == player || !holds(e, 0.4)) return "";
		if (sees(e, player) > -0.1) return "Only from behind";
		if (GoblinPockets.closed(player)) return "Your own pockets are closed: /class pockets on";
		int open = GoblinPockets.opening(player);
		if (open > 0) return "Your pockets just opened. Steal in " + open + " s";
		int again = AGAIN.getOrDefault(key(e), 0) - player.server.getTickCount();
		if (again > 0) return "They are on their guard. Try again in " + (again / 20 + 1) + " s";
		if (e instanceof ServerPlayer v) {
			UUID what = GoblinPockets.inPocket(v);
			if (what == null) return "Nothing in there";
			if (!what.equals(player.getUUID()) && GoblinPockets.carried(player) != null) return "Your hand is full. Bring it to your stash first";
			return null;
		}
		if (!pocket(e)) return "Nothing in there";
		return carries() ? "Your hand is full. Bring it to your stash first" : null;
	}

	/** A hostile mob nobody picked yet; no bosses, no pets, no friend's minion. */
	private boolean pocket(LivingEntity e) {
		return e instanceof Mob m && e instanceof Enemy && !PICKED.contains(e.getUUID()) && !(e instanceof OwnableEntity o && o.getOwnerUUID() != null) && !e.getType().is(Tags.EntityTypes.BOSSES)
				&& !e.getTags().contains(MovesApi.TAG_UNBEATABLE) && Aura.enemy(player, e) && m.getTarget() != player;
	}

	private int rustleAt() {
		return Math.max(1, AuraConfig.GOBLIN_RUSTLE_TICKS + (level() >= 2 ? AuraConfig.GOBLIN_QUIET_TICKS : 0));
	}

	/** There is always half a second to turn round, and the way of the packets on top. */
	private int doneAt(LivingEntity e) {
		int fair = 10 + (e instanceof ServerPlayer v ? Math.min(4, v.connection.latency() / 50) : 0);
		return Math.max(AuraConfig.GOBLIN_PICK_TICKS, rustleAt() + fair);
	}

	@Override
	protected void tick() {
		if (smokeUntil >= 0 && now() >= smokeUntil) {
			smokeUntil = -1;
			var speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
			if (speed != null) speed.removeModifier(SMOKE);
		}
		if (at != null) pick(at);
		if (player.server.getTickCount() % 5 == 0) deliver();
	}

	private void pick(LivingEntity e) {
		if (!holds(e, 1)) {
			over(true);
			return;
		}
		double sees = sees(e, player);
		if (sees > 0.5 && e.hasLineOfSight(player) || e instanceof Mob m && m.getTarget() == player) {
			if (rustled) caught(e);
			else {
				GoblinPockets.bar(player, "They looked. Wait and try again", 0xA9B0BC);
				over(true);
			}
			return;
		}
		// from the side the hand waits
		if (sees < -0.1) progress++;
		if (!rustled && progress >= rustleAt()) {
			rustled = true;
			rustle(e);
		}
		if (progress < doneAt(e)) return;
		// somebody else may have been faster, or the pockets were closed meanwhile
		String no = refusal(e);
		over(true);
		if (no != null) {
			GoblinPockets.bar(player, no.isEmpty() ? "Nothing in there" : no, 0xA9B0BC);
			return;
		}
		if (e instanceof ServerPlayer v) got(v);
		else {
			PICKED.add(e.getUUID());
			told(e, true);
			silly = GoblinTrinket.other(player.getRandom(), null).ordinal();
			takenAt = player.position();
			GoblinPockets.tell(player, "In its pocket: " + GoblinTrinket.of(silly).label + ". Bring it to your stash.", 0xA6D65C);
			feat("steal", 1);
			chime();
		}
	}

	private void got(ServerPlayer v) {
		UUID owner = GoblinPockets.inPocket(v);
		if (owner == null) return;
		String what = GoblinPockets.kind(GoblinPockets.record(player.server, owner)).label;
		GoblinPockets.take(player, owner);
		AGAIN.put(key(v), player.server.getTickCount() + AuraConfig.GOBLIN_AGAIN_SECONDS * 20);
		chime();
		if (owner.equals(player.getUUID())) {
			GoblinPockets.tell(player, "You have your " + what + " back, and " + v.getScoreboardName() + " did not feel a thing.", 0xA6D65C);
			GoblinPockets.tell(v, player.getScoreboardName() + " took the " + what + " back.", 0xFF6B5E);
		} else {
			silly = -1;
			takenAt = player.position();
			boolean first = owner.equals(v.getUUID());
			GoblinPockets.tell(player, "You have the " + what + " of " + GoblinPockets.name(player.server, owner) + ". Bring it to your stash" + (GoblinPockets.stash(player.server, player.getUUID()) == null ? " (/class stash puts one down)." : "."), 0xA6D65C);
			GoblinPockets.tell(v, player.getScoreboardName() + " has " + (first ? "your " + what + "! Hit them and it is yours again." : "the " + what + " now."), 0xFF6B5E);
			ServerPlayer o = player.server.getPlayerList().getPlayer(owner);
			if (!first && o != null) GoblinPockets.tell(o, "Now " + player.getScoreboardName() + " has your " + what + ".", 0xFF6B5E);
		}
		String pair = player.getUUID() + " " + v.getUUID();
		int now = player.server.getTickCount();
		if (now - COUNTED.getOrDefault(pair, -100000) > 12000) {
			COUNTED.put(pair, now);
			feat("steal", 1);
		}
	}

	private void chime() {
		player.playNotifySound(SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.5f, 0.7f);
		player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.6f, 1.3f);
	}

	/** The fair warning: from where the thief stands, only for the two of them, and in words for whoever plays without sound. */
	private void rustle(LivingEntity e) {
		if (e instanceof ServerPlayer v) {
			Vec3 from = player.position().add(0, 0.8, 0);
			for (var s : List.of(SoundEvents.ARMOR_EQUIP_LEATHER, sound(SoundEvents.AZALEA_LEAVES_STEP)))
				v.connection.send(new ClientboundSoundPacket(s, SoundSource.PLAYERS, from.x, from.y, from.z, 1f, 1.3f, player.getRandom().nextLong()));
			GoblinPockets.bar(v, "* rustle * Somebody is at your pocket. Turn around!", 0xFFC83D);
		}
		player.playNotifySound(SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.4f, 1.3f);
	}

	private static Holder<SoundEvent> sound(SoundEvent s) {
		return Holder.direct(s);
	}

	private void caught(LivingEntity e) {
		over(true);
		AGAIN.put(key(e), player.server.getTickCount() + AuraConfig.GOBLIN_AGAIN_SECONDS * 20);
		if (e instanceof Mob m && Aura.enemy(player, e)) m.setTarget(player);
		Vec3 c = player.getBoundingBox().getCenter();
		var level = player.serverLevel();
		if (level() >= 3) {
			Aura.particles(level, ParticleTypes.LARGE_SMOKE, c.x, c.y, c.z, 40, 0.5, 0.6, 0.5, 0.03);
			Aura.particles(level, ParticleTypes.CAMPFIRE_COSY_SMOKE, c.x, c.y, c.z, 14, 0.4, 0.5, 0.4, 0.01);
			level.playSound(null, c.x, c.y, c.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.5f, 0.8f);
			var speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
			if (speed != null) speed.addOrUpdateTransientModifier(new AttributeModifier(SMOKE, Math.max(0, AuraConfig.GOBLIN_SMOKE_SPEED), AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
			smokeUntil = now() + Math.max(1, AuraConfig.GOBLIN_SMOKE_TICKS);
			GoblinPockets.bar(player, "Caught! Run!", 0xFFC83D);
		} else {
			MovesApi.impl.stagger(player, Math.max(1, AuraConfig.GOBLIN_STUMBLE_TICKS));
			MovesApi.impl.showMove(player, Move.CAUGHT, e);
			GoblinPockets.bar(player, "Caught!", 0xFF6B5E);
		}
		level.playSound(null, c.x, c.y, c.z, SoundEvents.VILLAGER_NO, SoundSource.PLAYERS, 0.7f, 1.4f);
		if (e instanceof ServerPlayer v) GoblinPockets.bar(v, "Caught " + player.getScoreboardName() + " with a hand in your pocket!", 0xA6D65C);
	}

	/** The owner hit them: from {@link GoblinPockets}, which has the record. */
	void slapped(ServerPlayer owner) {
		over(true);
		AGAIN.put(key(owner), player.server.getTickCount() + AuraConfig.GOBLIN_AGAIN_SECONDS * 20);
		MovesApi.impl.showMove(player, Move.CAUGHT, owner);
	}

	// ---- the stash

	/** Too near to where the thing in the hand was taken. */
	boolean tooClose(Vec3 stash) {
		return stash.distanceTo(takenAt) < AuraConfig.GOBLIN_STASH_FAR;
	}

	private void deliver() {
		if (!carries()) return;
		CompoundTag st = GoblinPockets.stash(player.server, player.getUUID());
		if (st == null || !GoblinPockets.at(player, st, 2.2)) return;
		if (tooClose(GoblinPockets.place(st))) {
			if (now() - saidClose > 60) {
				saidClose = now();
				GoblinPockets.bar(player, "Too close to where you took it. The stash must be " + (int) AuraConfig.GOBLIN_STASH_FAR + " blocks away", 0xA9B0BC);
			}
			return;
		}
		UUID owner = GoblinPockets.carried(player);
		String what;
		if (owner != null) {
			what = GoblinPockets.kind(GoblinPockets.record(player.server, owner)).label;
			GoblinPockets.store(player, owner);
		} else {
			what = GoblinTrinket.of(silly).label;
			GoblinPockets.trophy(player.server, player.getUUID(), GoblinTrinket.of(silly));
			GoblinPockets.addPoints(player.server, player.getUUID(), AuraConfig.GOBLIN_POINTS_MOB);
			silly = -1;
		}
		GoblinPockets.tell(player, what + " is in the stash. You have " + GoblinPockets.points(player.server, player.getUUID()) + " points.", 0xA6D65C);
		var l = player.serverLevel();
		l.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BARREL_CLOSE, SoundSource.PLAYERS, 0.7f, 1.1f);
		player.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.3f, 1.8f);
		Vec3 at = GoblinPockets.place(st);
		Aura.particles(l, ParticleTypes.HAPPY_VILLAGER, at.x, at.y + 0.6, at.z, 8, 0.3, 0.2, 0.3, 0);
		feat("stash", 1);
	}

	@Override
	protected float resource() {
		return at == null ? 0 : Mth.clamp(progress / (float) doneAt(at), 0, 1);
	}

	@Override
	protected void perform(String action) {
		String[] a = action.split(" ");
		if (a[0].equals("sneak")) {
			player.setShiftKeyDown(true);
			return;
		}
		if (a[0].equals("silly")) {
			silly = Integer.parseInt(a[1]);
			takenAt = player.position();
			return;
		}
		CompoundTag t = new CompoundTag();
		if (a.length > 1 && a[0].equals("pick")) {
			ServerPlayer v = player.server.getPlayerList().getPlayerByName(a[1]);
			LivingEntity e = v != null ? v : player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(4), x -> x != player && x.getTags().contains(a[1])).stream().findFirst().orElse(null);
			if (e != null) t.putInt("id", e.getId());
		}
		input(a[0], t);
	}

	@Override
	protected String state() {
		UUID o = GoblinPockets.carried(player);
		return String.format(Locale.ROOT, "hand at %s, %d of %s, rustled %s, carries %s, silly %d, points %d", at == null ? "-" : at.getName().getString(), progress, at == null ? "-" : doneAt(at), rustled, o == null ? "-" : GoblinPockets.name(player.server, o),
				silly, GoblinPockets.points(player.server, player.getUUID()));
	}
}
