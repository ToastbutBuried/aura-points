package com.toast.aurapoints.ability;

import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.data.AuraPlayerData;
import com.toast.aurapoints.network.BendingAnimPacket;
import com.toast.aurapoints.network.BendingAnimPacket.Idle;
import com.toast.aurapoints.network.NetworkHandler;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Idle animations: a player who stands still for IDLE_START_SECONDS gets a little animation of their
 * aura (BendingAnimPacket.Idle; drawn by client/IdleGestures and client/IdleFx), then another every
 * IDLE_GAP_MIN..MAX_SECONDS while they stay put. Three in four are their aura's own (a Mage's branch has one more), the rest
 * the shared ones; no aura only gets the shared ones. A sword or tool in the main hand has idles too, and two
 * players idling face to face play one together (5.90.0). Anything the player does - moving,
 * looking around, swinging, an ability pose - starts the wait over; every client also stops an idle
 * the moment its player moves, so nothing has to be cancelled from here.
 */
public final class IdleAnimations {

	private IdleAnimations() {
	}

	/** Per player: where they stood and looked when they last did something, since when, and when an idle may come. */
	private static final class Watch {
		double x, y, z;
		float yaw, pitch;
		long idleSince, nextAllowed;
		int last = -1;
		/** An idle plays until then; no idle for two before pairAllowed. */
		long playingUntil, pairAllowed;
	}

	private static final Map<UUID, Watch> WATCH = new HashMap<>();
	private static final RandomSource RANDOM = RandomSource.create();

	/** Every server tick, for every player. */
	public static void tick(ServerPlayer player, AuraPlayerData data, long now) {
		if (!AuraConfig.IDLE_ENABLED || com.toast.aurapoints.DevIdleGallery.on()) return;
		Watch w = WATCH.get(player.getUUID());
		if (w == null) {
			w = new Watch();
			anchor(w, player, now);
			WATCH.put(player.getUUID(), w);
			return;
		}
		if (busy(player, data) || moved(w, player)) {
			anchor(w, player, now);
			return;
		}
		if (now - w.idleSince < Math.max(1, AuraConfig.IDLE_START_SECONDS) * 20L || now < w.nextAllowed) return;
		if (pair(player, w, now, player.serverLevel().players())) return;
		Idle idle = pick(player, data, w.last);
		NetworkHandler.sendGesture(player, BendingAnimPacket.GESTURE_IDLE, idle.ordinal());
		played(w, idle, now);
	}

	private static void played(Watch w, Idle idle, long now) {
		w.last = idle.ordinal();
		w.playingUntil = now + idle.length;
		int gapMin = Math.max(1, AuraConfig.IDLE_GAP_MIN_SECONDS), gapMax = Math.max(gapMin, AuraConfig.IDLE_GAP_MAX_SECONDS);
		w.nextAllowed = now + idle.length + (gapMin + RANDOM.nextInt(gapMax - gapMin + 1)) * 20L;
	}

	/** An ability was used (AuraHooks.abilityUsed): the wait starts over. */
	public static void markActive(ServerPlayer player) {
		Watch w = WATCH.get(player.getUUID());
		if (w != null && player.getServer() != null) anchor(w, player, player.getServer().getTickCount());
	}

	private static void anchor(Watch w, ServerPlayer p, long now) {
		w.x = p.getX();
		w.y = p.getY();
		w.z = p.getZ();
		w.yaw = p.getYRot();
		w.pitch = p.getXRot();
		w.idleSince = now;
		w.nextAllowed = 0;
		w.playingUntil = 0;
	}

	/** Two idling players this close, facing each other, may play one together; not the same two all the time. */
	private static final double PAIR_REACH = 3.2, BUMP_MIN = 1.1, BUMP_MAX = 2.0, RPS_MIN = 1.7;
	private static final int PAIR_GAP_TICKS = 20 * 45;

	/** Starts an idle for two with someone idling opposite. False = nobody there (or not this time). */
	private static boolean pair(ServerPlayer player, Watch w, long now, List<ServerPlayer> others) {
		if (now < w.pairAllowed) return false;
		for (ServerPlayer other : others) {
			Watch o = other == player ? null : WATCH.get(other.getUUID());
			if (o == null || now < o.pairAllowed || now < o.playingUntil || now - o.idleSince < Math.max(1, AuraConfig.IDLE_START_SECONDS) * 20L) continue;
			double dx = other.getX() - player.getX(), dz = other.getZ() - player.getZ(), d = Math.sqrt(dx * dx + dz * dz);
			if (d < BUMP_MIN || d > PAIR_REACH || Math.abs(other.getY() - player.getY()) > 0.3 || !faces(player, dx / d, dz / d) || !faces(other, -dx / d, -dz / d)) continue;
			if (player.isInvisible() || other.isInvisible() || moved(o, other) || !player.hasLineOfSight(other)
					|| busy(other, com.toast.aurapoints.data.AuraState.get(player.server).getOrCreate(other.getUUID()))) continue;
			w.pairAllowed = o.pairAllowed = now + PAIR_GAP_TICKS;
			// (nearer than that, the winner would point right through the other one)
			Idle idle = d < RPS_MIN || d <= BUMP_MAX && RANDOM.nextInt(5) < 2 ? Idle.PAIR_BUMP : Idle.PAIR_RPS;
			int mine = RANDOM.nextInt(3), theirs = RANDOM.nextInt(3), far = (int) Math.round(d * 20);
			NetworkHandler.sendGesture(player, BendingAnimPacket.GESTURE_IDLE, idle.with(idle == Idle.PAIR_BUMP ? far : mine | theirs << 2));
			NetworkHandler.sendGesture(other, BendingAnimPacket.GESTURE_IDLE, idle.with(idle == Idle.PAIR_BUMP ? far : theirs | mine << 2));
			played(w, idle, now);
			played(o, idle, now);
			return true;
		}
		return false;
	}

	/** Looking (flat) within about 25 degrees of that way, and not far up or down. */
	private static boolean faces(ServerPlayer p, double x, double z) {
		float yaw = p.getYHeadRot() * Mth.DEG_TO_RAD;
		return Math.abs(p.getXRot()) < 45 && -Mth.sin(yaw) * x + Mth.cos(yaw) * z > 0.9;
	}

	private static boolean moved(Watch w, ServerPlayer p) {
		double dx = p.getX() - w.x, dy = p.getY() - w.y, dz = p.getZ() - w.z;
		return dx * dx + dz * dz > 0.15 * 0.15 || Math.abs(dy) > 0.15
				|| Math.abs(Mth.wrapDegrees(p.getYRot() - w.yaw)) > 3 || Math.abs(p.getXRot() - w.pitch) > 3;
	}

	/** Doing something an idle mustn't play over. */
	private static boolean busy(ServerPlayer p, AuraPlayerData data) {
		return !p.onGround() || p.isInWaterOrBubble() || p.isInLava() || p.isPassenger() || p.isSleeping() || p.isFallFlying()
				|| p.isSpectator() || p.getAbilities().flying || p.swinging || p.isUsingItem() || p.hurtTime > 0 || p.isCrouching()
				|| Poses.current(p) != BendingAnimPacket.NONE || data.locked || AuraAbilities.allLocked
				|| com.toast.aurapoints.arena.Duel.isIn(p) || com.toast.aurapoints.arena.Spectate.watching(p);
	}

	/** Three in four from the aura's own (if it has any), else a shared one; with a sword or tool in hand often one with that. Never the same twice running. */
	private static Idle pick(ServerPlayer player, AuraPlayerData data, int last) {
		List<Idle> own = own(data.aura, Branch.current(data), holdsStaff(player)), shared = Idle.shared();
		List<Idle> pool = holdsWeapon(player) && RANDOM.nextFloat() < 0.35f ? WITH_WEAPON : !own.isEmpty() && RANDOM.nextFloat() < 0.75f ? own : shared;
		Idle idle = pool.get(RANDOM.nextInt(pool.size()));
		for (int i = 0; i < 5 && idle.ordinal() == last; i++) idle = pool.get(RANDOM.nextInt(pool.size()));
		return idle;
	}

	private static final List<Idle> WITH_WEAPON = java.util.Arrays.stream(Idle.values()).filter(i -> i.hold == BendingAnimPacket.Hold.WEAPON).toList();

	/** An aura's idles that can play now: the staff ones only with the staff in the main hand, plus the branch's own. */
	public static List<Idle> own(AuraType aura, Branch branch, boolean staff) {
		return java.util.Arrays.stream(Idle.values()).filter(i -> i.aura != null && i.aura == aura && (i.branch == null || i.branch == branch)
				&& (staff || i.hold != BendingAnimPacket.Hold.STAFF)).toList();
	}

	/** The staff in the main hand (not the Elementalist's tome: there is nothing to lean on or twirl). */
	private static boolean holdsStaff(ServerPlayer p) {
		net.minecraft.world.item.ItemStack stack = p.getMainHandItem();
		if (!(stack.getItem() instanceof com.toast.aurapoints.item.ApprenticeStaffItem)) return false;
		var cmd = stack.get(net.minecraft.core.component.DataComponents.CUSTOM_MODEL_DATA);
		int look = cmd == null ? 0 : Mage.lookOf(cmd.value());
		return look != Mage.staffLook(Branch.ELEMENTALIST) && look != Mage.staffLook(Branch.WARDEN);
	}

	/** A sword or tool held the usual way (not the mod's own handhelds: their models are held differently). */
	static boolean holdsWeapon(ServerPlayer p) {
		net.minecraft.world.item.ItemStack s = p.getMainHandItem();
		if (s.isEmpty() || net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(s.getItem()).getNamespace().equals("aurapoints")) return false;
		return s.is(net.minecraft.tags.ItemTags.SWORDS) || s.is(net.minecraft.tags.ItemTags.AXES) || s.is(net.minecraft.tags.ItemTags.PICKAXES)
				|| s.is(net.minecraft.tags.ItemTags.SHOVELS) || s.is(net.minecraft.tags.ItemTags.HOES) || s.is(net.minecraft.world.item.Items.MACE);
	}

	/** DEV (IdleDevTest): both have stood there {@code idle} ticks; the idle for two that starts, or null. Keeps the pair cooldown. */
	public static Idle devPair(ServerPlayer a, ServerPlayer b, long now, int idle, boolean fresh) {
		for (ServerPlayer p : List.of(a, b)) {
			Watch w = fresh ? new Watch() : WATCH.get(p.getUUID());
			anchor(w, p, now - idle);
			WATCH.put(p.getUUID(), w);
		}
		return pair(a, WATCH.get(a.getUUID()), now, List.of(a, b)) ? Idle.byId(WATCH.get(b.getUUID()).last) : null;
	}

	/** DEV (IdleDevTest). */
	public static Idle devPick(ServerPlayer player, AuraPlayerData data, int last) {
		return pick(player, data, last);
	}

	public static void forget(ServerPlayer player) {
		WATCH.remove(player.getUUID());
	}

	public static void clearAll() {
		WATCH.clear();
	}
}
