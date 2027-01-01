package com.toast.aurapoints.classes.kits;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.classes.core.Aura;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.classes.core.MovesApi;
import com.toast.aurapoints.classes.core.Net;
import com.toast.aurapoints.classes.core.Store;
import com.toast.aurapoints.classes.moves.Move;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Whose trinket is where. One record per owner with exactly one place in it (own pocket, a thief, a stash), so none can be doubled
 * or get lost whatever happens: a thief who stops being one (logout, death, another dimension, an arena ...) simply has no claim any
 * more and the record goes home. Saved in the world tag "goblin": "trinkets", "stashes", "points", each by player id.
 */
@EventBusSubscriber(modid = ClassesAddon.ID)
final class GoblinPockets {
	private GoblinPockets() {
	}

	static final String OWN = "own", WITH = "with", STASH = "stash";
	private static final int GREEN = 0xA6D65C, GREY = 0xA9B0BC, RED = 0xFF6B5E;

	/** What each client was told last, how long somebody sneaks at a stash, since when their pockets are open again. */
	private static final Map<UUID, String> SENT = new HashMap<>();
	private static final Map<UUID, Integer> TAKING = new HashMap<>();
	private static final Map<UUID, Integer> OPENED = new HashMap<>();

	// ---- the records

	private static CompoundTag part(MinecraftServer s, String name) {
		CompoundTag w = Store.world(s);
		if (!w.contains("goblin", Tag.TAG_COMPOUND)) w.put("goblin", new CompoundTag());
		CompoundTag g = w.getCompound("goblin");
		if (!g.contains(name, Tag.TAG_COMPOUND)) g.put(name, new CompoundTag());
		return g.getCompound(name);
	}

	@Nullable
	static CompoundTag record(MinecraftServer s, UUID owner) {
		CompoundTag all = part(s, "trinkets");
		return all.contains(owner.toString(), Tag.TAG_COMPOUND) ? all.getCompound(owner.toString()) : null;
	}

	static GoblinTrinket kind(CompoundTag r) {
		return GoblinTrinket.of(r.getString("kind"));
	}

	private static long time(MinecraftServer s) {
		return s.overworld().getGameTime();
	}

	static boolean closed(ServerPlayer p) {
		return Store.of(p).getBoolean("pocketsOff");
	}

	/** Pockets just opened: no stealing yet, or nobody would ever leave them open. */
	static int opening(ServerPlayer p) {
		Integer at = OPENED.get(p.getUUID());
		return at == null ? 0 : Math.max(0, (at + AuraConfig.GOBLIN_POCKETS_SECONDS * 20 - p.server.getTickCount()) / 20);
	}

	private static boolean awake;
	/** Something moved: the clients are told with the next tick, not only every half second. */
	private static boolean moved;

	/** A mob's trinket was found or thrown: the pictures should not lag behind. */
	static void hurry() {
		moved = true;
	}

	private static void put(CompoundTag r, String at, @Nullable UUID who) {
		moved = true;
		r.putString("at", at);
		if (who == null) r.remove("who");
		else r.putString("who", who.toString());
		r.remove("until");
	}

	private static boolean is(CompoundTag r, String at, UUID who) {
		return r.getString("at").equals(at) && r.getString("who").equals(who.toString());
	}

	/** Whose trinket this player has in the hand, null = nobody's. */
	@Nullable
	static UUID carried(ServerPlayer p) {
		CompoundTag all = part(p.server, "trinkets");
		for (String id : all.getAllKeys()) if (is(all.getCompound(id), WITH, p.getUUID())) return UUID.fromString(id);
		return null;
	}

	/** Somebody whose pockets can be picked at all, here and now. */
	static boolean reachable(ServerPlayer p) {
		return ClassesAddon.on() && p.isAlive() && !p.isSpectator() && Net.has(p) && !closed(p) && !Aura.busy(p) && !ClassesAddon.heist(p)
				&& !MovesApi.impl.held(p) && !MovesApi.impl.downed(p);
	}

	/** Whose trinket a hand would find in these pockets: a stolen one first, then their own. Null = empty. */
	@Nullable
	static UUID inPocket(ServerPlayer victim) {
		if (!reachable(victim)) return null;
		UUID stolen = carried(victim);
		if (stolen != null) return stolen;
		CompoundTag r = record(victim.server, victim.getUUID());
		return r != null && r.getString("at").equals(OWN) ? victim.getUUID() : null;
	}

	static void take(ServerPlayer thief, UUID owner) {
		CompoundTag r = record(thief.server, owner);
		if (r == null) return;
		if (owner.equals(thief.getUUID())) put(r, OWN, null);
		else put(r, WITH, thief.getUUID());
	}

	static void home(MinecraftServer s, UUID owner, String why) {
		CompoundTag r = record(s, owner);
		if (r == null || r.getString("at").equals(OWN)) return;
		put(r, OWN, null);
		TAKING.remove(owner);
		ServerPlayer o = s.getPlayerList().getPlayer(owner);
		if (o != null && !why.isEmpty()) tell(o, why, GREEN);
	}

	/** The thief is no thief any more: what they carried goes back. */
	static void dropAll(ServerPlayer thief) {
		for (UUID o; (o = carried(thief)) != null; ) home(thief.server, o, "Your " + kind(record(thief.server, o)).label + " is back in your pocket.");
	}

	static void tell(ServerPlayer p, String text, int rgb) {
		p.sendSystemMessage(Component.literal(text).withStyle(st -> st.withColor(rgb)));
	}

	static void bar(ServerPlayer p, String text, int rgb) {
		p.displayClientMessage(Component.literal(text).withStyle(st -> st.withColor(rgb)), true);
	}

	static String name(MinecraftServer s, UUID id) {
		ServerPlayer p = s.getPlayerList().getPlayer(id);
		CompoundTag r = record(s, id);
		return p != null ? p.getScoreboardName() : r != null && !r.getString("name").isEmpty() ? r.getString("name") : "Somebody";
	}

	// ---- stashes and points

	@Nullable
	static CompoundTag stash(MinecraftServer s, UUID id) {
		CompoundTag all = part(s, "stashes");
		return all.contains(id.toString(), Tag.TAG_COMPOUND) ? all.getCompound(id.toString()) : null;
	}

	/** For the tests. */
	static void forgetStash(MinecraftServer s, UUID id) {
		part(s, "stashes").remove(id.toString());
	}

	static Vec3 place(CompoundTag stash) {
		return new Vec3(stash.getDouble("x"), stash.getDouble("y"), stash.getDouble("z"));
	}

	static boolean at(ServerPlayer p, CompoundTag stash, double reach) {
		return stash.getString("dim").equals(p.level().dimension().location().toString()) && place(stash).distanceToSqr(p.position()) < reach * reach;
	}

	static int points(MinecraftServer s, UUID id) {
		return part(s, "points").getInt(id.toString());
	}

	static void addPoints(MinecraftServer s, UUID id, int n) {
		part(s, "points").putInt(id.toString(), Math.max(0, points(s, id) + n));
	}

	/** Brings a stolen trinket home to the stash; the owner may get it there, else a new one comes after a while. */
	static void store(ServerPlayer thief, UUID owner) {
		CompoundTag r = record(thief.server, owner), st = stash(thief.server, thief.getUUID());
		if (r == null || st == null) return;
		put(r, STASH, thief.getUUID());
		r.putLong("until", time(thief.server) + Math.max(1, AuraConfig.GOBLIN_NEW_MINUTES) * 1200L);
		addPoints(thief.server, thief.getUUID(), AuraConfig.GOBLIN_POINTS_PLAYER);
		ServerPlayer o = thief.server.getPlayerList().getPlayer(owner);
		if (o != null) tell(o, String.format(java.util.Locale.ROOT, "%s put your %s in a stash at %.0f %.0f %.0f. Sneak there for a moment to take it back, or wait %d minutes for a new one.", thief.getScoreboardName(), kind(r).label,
				st.getDouble("x"), st.getDouble("y"), st.getDouble("z"), Math.max(1, AuraConfig.GOBLIN_NEW_MINUTES)), GREEN);
	}

	static void trophy(MinecraftServer s, UUID goblin, GoblinTrinket t) {
		CompoundTag st = stash(s, goblin);
		if (st == null) return;
		ListTag l = st.getList("trophies", Tag.TAG_STRING);
		l.add(StringTag.valueOf(t.name()));
		while (l.size() > 8) l.remove(0);
		st.put("trophies", l);
	}

	/** Null = done, else why not. */
	@Nullable
	static String setStash(ServerPlayer p) {
		Goblin k = Classes.kit(p, Goblin.class);
		if (k == null) return "Only a Loot Goblin has a stash, and only outside arenas and jobs.";
		if (!p.onGround()) return "Stand on the ground for that.";
		CompoundTag old = stash(p.server, p.getUUID());
		// the very first one may be put down with the loot in the hand, but not where it was just taken
		if (k.carries() && old != null) return "Not with something in your hand. Bring it to the stash you have first.";
		if (k.carries() && k.tooClose(p.position())) return "Get " + (int) AuraConfig.GOBLIN_STASH_FAR + " blocks away from where you took it first.";
		long now = time(p.server), wait = old == null ? 0 : old.getLong("moved") + AuraConfig.GOBLIN_STASH_MOVE_SECONDS * 20L - now;
		if (wait > 0 && wait <= AuraConfig.GOBLIN_STASH_MOVE_SECONDS * 20L) return "You can move your stash again in " + (wait / 20 + 1) + " s.";
		CompoundTag st = old == null ? new CompoundTag() : old;
		st.putString("dim", p.level().dimension().location().toString());
		st.putDouble("x", p.getX());
		st.putDouble("y", p.getY());
		st.putDouble("z", p.getZ());
		st.putLong("moved", now);
		part(p.server, "stashes").put(p.getUUID().toString(), st);
		p.playNotifySound(SoundEvents.BARREL_OPEN, SoundSource.PLAYERS, 0.7f, 1.1f);
		return null;
	}

	static void pockets(ServerPlayer p, boolean open) {
		if (open == !closed(p)) {
			tell(p, open ? "Your pockets are open already." : "Your pockets are closed already.", GREY);
			return;
		}
		Store.of(p).putBoolean("pocketsOff", !open);
		if (open) {
			OPENED.put(p.getUUID(), p.server.getTickCount());
			tell(p, "Pockets open: others can steal your trinket, and you can steal as a Loot Goblin.", GREEN);
			return;
		}
		OPENED.remove(p.getUUID());
		Goblin k = Classes.kit(p, Goblin.class);
		if (k != null) k.empty();
		dropAll(p);
		home(p.server, p.getUUID(), "");
		tell(p, "Pockets closed: nobody can steal from you, and you cannot steal.", GREEN);
	}

	/** The richest goblins, best first, as "name  points". */
	static List<String> richest(MinecraftServer s) {
		CompoundTag all = part(s, "points");
		return all.getAllKeys().stream().filter(k -> all.getInt(k) > 0).sorted(Comparator.comparingInt((String k) -> -all.getInt(k)).thenComparing(k -> k)).limit(5)
				.map(k -> name(s, UUID.fromString(k)) + "  " + all.getInt(k)).toList();
	}

	// ---- time

	@SubscribeEvent
	public static void onTick(ServerTickEvent.Post event) {
		MinecraftServer s = event.getServer();
		if (!ClassesAddon.on()) {
			// switched off a moment ago: stolen things go home, the pictures go away, then it sleeps
			if (!awake) return;
			awake = false;
			CompoundTag left = part(s, "trinkets");
			for (String id : List.copyOf(left.getAllKeys())) if (left.getCompound(id).getString("at").equals(WITH)) home(s, UUID.fromString(id), "Your " + kind(left.getCompound(id)).label + " is back in your pocket.");
			CompoundTag none = new CompoundTag();
			none.put("rows", new ListTag());
			none.put("stashes", new ListTag());
			for (ServerPlayer p : s.getPlayerList().getPlayers()) Net.send(p, "gob", none);
			SENT.clear();
			TAKING.clear();
			return;
		}
		awake = true;
		CompoundTag all = part(s, "trinkets");
		if (s.getTickCount() % 10 == 0) {
			for (ServerPlayer p : s.getPlayerList().getPlayers()) {
				if (!Net.has(p)) continue;
				CompoundTag r = record(s, p.getUUID());
				if (r == null) {
					r = new CompoundTag();
					r.putString("kind", GoblinTrinket.other(p.getRandom(), null).name());
					put(r, OWN, null);
					all.put(p.getUUID().toString(), r);
				}
				if (!r.getString("name").equals(p.getScoreboardName())) r.putString("name", p.getScoreboardName());
			}
		}
		for (String id : List.copyOf(all.getAllKeys())) {
			CompoundTag r = all.getCompound(id);
			UUID owner = UUID.fromString(id);
			switch (r.getString("at")) {
				case WITH -> {
					ServerPlayer thief = s.getPlayerList().getPlayer(UUID.fromString(r.getString("who")));
					// after a crash there is a record of a thief who is not there
					if (thief == null || Classes.kit(thief, Goblin.class) == null) home(s, owner, "Your " + kind(r).label + " is back in your pocket.");
				}
				case STASH -> stashed(s, owner, r);
				default -> {
				}
			}
		}
		if (!moved && s.getTickCount() % 10 != 5) return;
		moved = false;
		for (ServerPlayer p : s.getPlayerList().getPlayers()) sync(p);
	}

	private static void stashed(MinecraftServer s, UUID owner, CompoundTag r) {
		UUID goblin = UUID.fromString(r.getString("who"));
		CompoundTag st = stash(s, goblin);
		long left = r.getLong("until") - time(s);
		if (st == null || left <= 0 || left > Math.max(1, AuraConfig.GOBLIN_NEW_MINUTES) * 1200L) {
			trophy(s, goblin, kind(r));
			r.putString("kind", GoblinTrinket.other(s.overworld().getRandom(), kind(r)).name());
			home(s, owner, "There is something new in your pocket: " + kind(r).label + ".");
			return;
		}
		ServerPlayer o = s.getPlayerList().getPlayer(owner);
		if (o == null) return;
		if (!o.isShiftKeyDown() || !o.isAlive() || o.isSpectator() || !at(o, st, 2.2)) {
			TAKING.remove(owner);
			return;
		}
		int n = TAKING.merge(owner, 1, Integer::sum), need = Math.max(5, AuraConfig.GOBLIN_TAKE_BACK_TICKS);
		if (n % 5 == 1) bar(o, "Digging out your " + kind(r).label + " " + "|".repeat(1 + 9 * n / need), GREEN);
		if (n % 8 == 1) o.playNotifySound(SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.6f, 1.2f);
		if (n < need) return;
		addPoints(s, goblin, -AuraConfig.GOBLIN_POINTS_PLAYER);
		home(s, owner, "You have your " + kind(r).label + " back.");
		o.playNotifySound(SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.8f, 0.8f);
		ServerPlayer g = s.getPlayerList().getPlayer(goblin);
		if (g != null) tell(g, o.getScoreboardName() + " took the " + kind(r).label + " back out of your stash.", RED);
	}

	/** Everybody's pictures and the stashes around, for one client. Only when something changed. */
	private static void sync(ServerPlayer p) {
		if (!Net.has(p)) return;
		CompoundTag t = new CompoundTag();
		ListTag rows = new ListTag(), stashes = new ListTag();
		for (ServerPlayer o : p.server.getPlayerList().getPlayers()) {
			if (!reachable(o)) continue;
			CompoundTag row = new CompoundTag(), r = record(p.server, o.getUUID());
			row.putUUID("u", o.getUUID());
			row.putInt("own", r != null && r.getString("at").equals(OWN) ? kind(r).ordinal() : -1);
			UUID of = carried(o);
			Goblin k = Classes.kit(o, Goblin.class);
			int silly = k == null ? -1 : k.silly();
			row.putInt("has", of != null ? kind(record(p.server, of)).ordinal() : silly);
			if (of != null) {
				row.putUUID("of", of);
				row.putString("name", name(p.server, of));
			}
			rows.add(row);
		}
		CompoundTag all = part(p.server, "stashes"), trinkets = part(p.server, "trinkets");
		for (String id : all.getAllKeys()) {
			CompoundTag st = all.getCompound(id);
			boolean mine = id.equals(p.getUUID().toString());
			if (!at(p, st, mine ? 1.0E6 : 96)) continue;
			CompoundTag o = new CompoundTag();
			for (String k : new String[]{"x", "y", "z"}) o.putDouble(k, st.getDouble(k));
			o.putBoolean("mine", mine);
			o.putString("name", name(p.server, UUID.fromString(id)));
			List<Integer> in = new ArrayList<>();
			for (Tag x : st.getList("trophies", Tag.TAG_STRING)) in.add(GoblinTrinket.of(x.getAsString()).ordinal());
			for (String k : trinkets.getAllKeys()) {
				CompoundTag r = trinkets.getCompound(k);
				if (!is(r, STASH, UUID.fromString(id))) continue;
				in.add(kind(r).ordinal());
				if (k.equals(p.getUUID().toString())) o.putBoolean("yours", true);
			}
			o.putIntArray("in", in);
			stashes.add(o);
		}
		t.put("rows", rows);
		t.put("stashes", stashes);
		String s = t.toString();
		if (s.equals(SENT.put(p.getUUID(), s))) return;
		Net.send(p, "gob", t);
	}

	// ---- slap

	/** Any left click of the owner on whoever has the trinket, with a fist, a sword or no class at all: it comes loose instead of hurting. Before any class's finisher. */
	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onAttack(AttackEntityEvent event) {
		if (!ClassesAddon.on() || !(event.getEntity() instanceof ServerPlayer owner) || !(event.getTarget() instanceof ServerPlayer thief)) return;
		CompoundTag r = record(owner.server, owner.getUUID());
		if (r == null || !is(r, WITH, thief.getUUID()) || !MovesApi.impl.able(owner)) return;
		event.setCanceled(true);
		Goblin k = Classes.kit(thief, Goblin.class);
		if (k != null) k.slapped(owner);
		home(owner.server, owner.getUUID(), "Slap! You have your " + kind(r).label + " back.");
		tell(thief, owner.getScoreboardName() + " slapped the " + kind(r).label + " out of your hand.", RED);
		MovesApi.impl.showMove(owner, Move.SLAP, thief);
		Vec3 at = thief.getEyePosition();
		owner.serverLevel().playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 0.6f, 1.7f);
		owner.serverLevel().playSound(null, at.x, at.y, at.z, SoundEvents.SLIME_BLOCK_HIT, SoundSource.PLAYERS, 0.8f, 1.5f);
		Aura.particles(owner.serverLevel(), ParticleTypes.CRIT, at.x, at.y, at.z, 10, 0.1, 0.1, 0.1, 0.4);
	}

	/** Quieter Steps: mobs see a sneaking goblin later. */
	@SubscribeEvent
	public static void onSeen(LivingEvent.LivingVisibilityEvent event) {
		if (event.getEntity() instanceof ServerPlayer p && p.isShiftKeyDown() && Classes.kit(p, Goblin.class) != null && Classes.level(p) >= 2)
			event.modifyVisibility(Math.max(0, Math.min(1, AuraConfig.GOBLIN_QUIET_SIGHT)));
	}

	@SubscribeEvent
	public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
		SENT.remove(event.getEntity().getUUID());
	}

	@SubscribeEvent
	public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
		UUID id = event.getEntity().getUUID();
		SENT.remove(id);
		TAKING.remove(id);
		OPENED.remove(id);
	}

	@SubscribeEvent
	public static void onStopped(ServerStoppedEvent event) {
		awake = false;
		SENT.clear();
		TAKING.clear();
		OPENED.clear();
		Goblin.forgetAll();
	}

	// ---- /class stash, /class pockets on|off, /class goblins

	@SubscribeEvent
	public static void register(RegisterCommandsEvent event) {
		LiteralArgumentBuilder<CommandSourceStack> c = Commands.literal("class").requires(x -> ClassesAddon.on());
		c.then(Commands.literal("stash").executes(x -> {
			ServerPlayer p = x.getSource().getPlayerOrException();
			String no = setStash(p);
			tell(p, no == null ? "Your stash is here now. Bring stolen trinkets to it." : no, no == null ? GREEN : RED);
			return no == null ? 1 : 0;
		}));
		c.then(Commands.literal("pockets").executes(x -> {
			ServerPlayer p = x.getSource().getPlayerOrException();
			CompoundTag r = record(p.server, p.getUUID());
			tell(p, closed(p) ? "Your pockets are closed. /class pockets on opens them." : r == null ? "Your pockets are open." : switch (r.getString("at")) {
				case WITH -> name(p.server, UUID.fromString(r.getString("who"))) + " has your " + kind(r).label + ". Hit them and it is yours again.";
				case STASH -> {
					CompoundTag st = stash(p.server, UUID.fromString(r.getString("who")));
					yield "Your " + kind(r).label + " is in the stash of " + name(p.server, UUID.fromString(r.getString("who")))
							+ (st == null ? "." : String.format(java.util.Locale.ROOT, " at %.0f %.0f %.0f.", st.getDouble("x"), st.getDouble("y"), st.getDouble("z")));
				}
				default -> "In your pocket: " + kind(r).label + ". /class pockets off = nobody can steal it.";
			}, GREEN);
			return 1;
		}).then(Commands.literal("on").executes(x -> {
			pockets(x.getSource().getPlayerOrException(), true);
			return 1;
		})).then(Commands.literal("off").executes(x -> {
			pockets(x.getSource().getPlayerOrException(), false);
			return 1;
		})));
		c.then(Commands.literal("goblins").executes(x -> {
			List<String> l = richest(x.getSource().getServer());
			x.getSource().sendSystemMessage(Component.literal(l.isEmpty() ? "No goblin has anything yet." : "Richest goblins: " + String.join(",  ", l)).withStyle(ChatFormatting.GREEN));
			return 1;
		}));
		event.getDispatcher().register(c);
	}
}
