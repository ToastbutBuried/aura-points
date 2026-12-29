package com.toast.aurapoints.ability;

import com.toast.aurapoints.AuraPoints;
import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.ability.SpiritState.What;
import com.toast.aurapoints.arena.Arena;
import com.toast.aurapoints.arena.Duel;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.data.AuraState;
import com.toast.aurapoints.entity.SpiritBody;
import com.toast.aurapoints.network.FxPacket;
import com.toast.aurapoints.network.NetworkHandler;
import com.toast.aurapoints.rift.Rifts;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * What the Spirit aura does with deaths. Seance plays a death again: a small recorder keeps the last seconds of every player and of mobs that fight one.
 * Soul Lantern and Unfinished Business put a death off: the death event is cancelled (after a totem, the savers that lower the damage and the arena have
 * had their chance), the player walks on as a ghost, and either lives or dies then, once, with the damage source, the killer and the drops of the first
 * time ({@link #finish}). Whoever leaves the game as a ghost dies on the way out; {@link #TAG} tells the next login if the server never got that far.
 */
final class SpiritDeaths {

	private SpiritDeaths() {
	}

	// ---------------------------------------------------------------
	// The recorder
	// ---------------------------------------------------------------

	/** Ticks from one picture to the next; deaths kept, of players and of mobs each; mobs recorded at once. */
	private static final int STEP = 2, DEATHS = 32, MOBS = 48;
	/** Longest text of one trace packet. */
	private static final int TEXT = 28000;

	private static final class Track {
		final LivingEntity e;
		final double[] x, y, z;
		final float[] yaw, pitch;
		final boolean[] swing;
		final long[] at;
		Level level;
		int next, n;
		/** A mob: recorded until then. */
		long until;

		Track(LivingEntity e) {
			this.e = e;
			int size = Math.max(5, Math.min(200, AuraConfig.SPIRIT_SEANCE_LENGTH_TICKS / STEP)) + 1;
			x = new double[size];
			y = new double[size];
			z = new double[size];
			yaw = new float[size];
			pitch = new float[size];
			swing = new boolean[size];
			at = new long[size];
		}

		void take(long now) {
			int last = (next + at.length - 1) % at.length;
			// twice in one tick (a death, the first hit): the later one
			if (n > 0 && at[last] == now) {
				next = last;
				n--;
				last = (next + at.length - 1) % at.length;
			}
			// another world or a long jump: what was before belongs to another place
			if (level != e.level() || n > 0 && e.distanceToSqr(x[last], y[last], z[last]) > 24 * 24) n = 0;
			level = e.level();
			x[next] = e.getX();
			y[next] = e.getY();
			z[next] = e.getZ();
			yaw[next] = e.getYHeadRot();
			pitch[next] = e.getXRot();
			swing[next] = e.swinging;
			at[next] = now;
			next = (next + 1) % at.length;
			n = Math.min(n + 1, at.length);
		}

		/** "ROLE,NAME_OR_TYPE,UUID" and the pictures, counted from {@code from} on. */
		Trace trace(char role, long from) {
			List<String> steps = new ArrayList<>(n);
			for (int i = 0; i < n; i++) {
				int k = (next + at.length - n + i) % at.length;
				if (at[k] < from) continue;
				steps.add(String.format(Locale.ROOT, "%d:%.2f:%.2f:%.2f:%.0f:%.0f:%d", at[k] - from, x[k], y[k], z[k], yaw[k], pitch[k], swing[k] ? 1 : 0));
			}
			String name = e instanceof Player p ? p.getGameProfile().getName() : BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString();
			return new Trace(role + "," + name + "," + e.getUUID(), steps);
		}
	}

	private record Trace(String who, List<String> steps) {
	}

	private record Death(ResourceKey<Level> world, Vec3 at, long when, List<Trace> traces) {
	}

	private static final Map<UUID, Track> PLAYERS = new HashMap<>(), FIGHTERS = new HashMap<>();
	private static final Deque<Death> OF_PLAYERS = new ArrayDeque<>(), OF_MOBS = new ArrayDeque<>();
	private static int nextId;

	/** AuraPoints.onPostDamage: a mob and a player fight; the mob is worth remembering for a while. */
	static void fought(LivingEntity victim, Entity by) {
		if (victim instanceof Mob m && by instanceof ServerPlayer) fighter(m);
		else if (victim instanceof ServerPlayer && by instanceof Mob m) fighter(m);
	}

	private static void fighter(Mob m) {
		if (m.getServer() == null || SpiritKill.is(m)) return;
		Track t = FIGHTERS.get(m.getUUID());
		if (t == null) {
			if (FIGHTERS.size() >= MOBS) return;
			FIGHTERS.put(m.getUUID(), t = new Track(m));
			t.take(m.getServer().getTickCount());
		}
		t.until = m.getServer().getTickCount() + Math.max(20, AuraConfig.SPIRIT_SEANCE_FIGHT_TICKS);
	}

	private static void record(MinecraftServer server, long now) {
		List<ServerPlayer> all = server.getPlayerList().getPlayers();
		for (ServerPlayer p : all) record(p, now);
		if (Handhelds.devPlayer != null && !all.contains(Handhelds.devPlayer)) record(Handhelds.devPlayer, now);
		if (now % 200 == 0 && PLAYERS.size() > all.size()) PLAYERS.values().removeIf(t -> t.e.isRemoved());
		if (!FIGHTERS.isEmpty()) FIGHTERS.values().removeIf(t -> {
			if (now >= t.until || t.e.isRemoved() || !t.e.isAlive()) return true;
			t.take(now);
			return false;
		});
	}

	private static void record(ServerPlayer p, long now) {
		if (!p.isAlive() || p.isSpectator()) return;
		Track t = PLAYERS.get(p.getUUID());
		// (after a respawn it is another entity)
		if (t == null || t.e != p) PLAYERS.put(p.getUUID(), t = new Track(p));
		t.take(now);
	}

	private static Death look(LivingEntity dead, DamageSource source) {
		Track t = dead instanceof ServerPlayer ? PLAYERS.get(dead.getUUID()) : FIGHTERS.get(dead.getUUID());
		if (t == null || t.e != dead || dead.getServer() == null) return null;
		long now = dead.getServer().getTickCount(), from = now - Math.max(20, AuraConfig.SPIRIT_SEANCE_LENGTH_TICKS);
		t.take(now);
		List<Trace> traces = new ArrayList<>(2);
		traces.add(t.trace('v', from));
		if (source.getEntity() instanceof LivingEntity by && by != dead) {
			Track k = by instanceof ServerPlayer ? PLAYERS.get(by.getUUID()) : FIGHTERS.get(by.getUUID());
			if (k != null && k.e == by && k.level == dead.level()) traces.add(k.trace('k', from));
		}
		return new Death(dead.level().dimension(), dead.position(), now, traces);
	}

	private static void keep(Death d, boolean player) {
		if (d == null) return;
		Deque<Death> list = player ? OF_PLAYERS : OF_MOBS;
		list.addLast(d);
		while (list.size() > DEATHS) list.removeFirst();
	}

	// ---------------------------------------------------------------
	// Seance
	// ---------------------------------------------------------------

	static boolean seance(ServerPlayer p, long now) {
		double r = Math.max(1, AuraConfig.SPIRIT_SEANCE_RADIUS), best = r * r;
		Death d = null;
		for (Deque<Death> list : List.of(OF_PLAYERS, OF_MOBS)) {
			list.removeIf(o -> now - o.when > Math.max(20, AuraConfig.SPIRIT_SEANCE_MEMORY_TICKS));
			for (Death o : list) {
				double far = o.at.distanceToSqr(p.position());
				if (o.world != p.level().dimension() || far > best) continue;
				best = far;
				d = o;
			}
		}
		if (d == null) return Spirit.no(p, "Nobody died here lately.");
		int id = ++nextId, ticks = Math.max(20, AuraConfig.SPIRIT_SEANCE_LENGTH_TICKS);
		ServerLevel level = p.serverLevel();
		Spirit.tell(p, level, d.at, "seance," + id + "," + ticks + "," + Spirit.xyz(d.at));
		for (int actor = 0; actor < d.traces.size(); actor++) {
			Trace t = d.traces.get(actor);
			String head = "trace," + id + "," + actor + "," + t.who + "," + STEP;
			StringBuilder text = new StringBuilder(head);
			for (String step : t.steps) {
				if (text.length() + step.length() + 1 > TEXT) {
					Spirit.tell(p, level, d.at, text.toString());
					text = new StringBuilder(head);
				}
				text.append(';').append(step);
			}
			Spirit.tell(p, level, d.at, text.toString());
		}
		Spirit.sound(level, null, d.at, AuraSounds.SPIRIT_SEANCE_OPEN.value(), 1f, 1f);
		AuraAbilities.startCooldown(p, Ability.LAST_KILL, Math.max(1, AuraConfig.SPIRIT_SEANCE_COOLDOWN_TICKS), now);
		return true;
	}

	// ---------------------------------------------------------------
	// Soul Lantern
	// ---------------------------------------------------------------

	private static final class Lantern {
		final int id = ++nextId;
		final ServerPlayer owner;
		final ServerLevel level;
		final Vec3 at;
		final double radius;
		final float health;
		final long since;
		final int total;
		long until;

		Lantern(ServerPlayer owner, Vec3 at, boolean shepherd, long now) {
			this.owner = owner;
			this.level = owner.serverLevel();
			this.at = at;
			this.radius = Math.max(1, shepherd ? AuraConfig.SPIRIT_BRANCH_SHEPHERD_LANTERN_RADIUS : AuraConfig.SPIRIT_LANTERN_RADIUS);
			this.health = (float) (shepherd ? AuraConfig.SPIRIT_BRANCH_SHEPHERD_LANTERN_HEALTH : AuraConfig.SPIRIT_LANTERN_HEALTH);
			this.total = Math.max(20, shepherd ? AuraConfig.SPIRIT_BRANCH_SHEPHERD_LANTERN_TICKS : AuraConfig.SPIRIT_LANTERN_TICKS);
			this.since = now;
			this.until = now + total;
		}
	}

	private static final List<Lantern> LANTERNS = new ArrayList<>();
	/** Friend -> the tick a lantern catches them again. */
	private static final Map<UUID, Long> CAUGHT = new HashMap<>();
	/** Player -> the tick they may have unfinished business again. */
	private static final Map<UUID, Long> SETTLED = new HashMap<>();

	static boolean lantern(ServerPlayer p, long now) {
		Vec3 ahead = p.position().add(Vec3.directionFromRotation(0, p.getYRot()).scale(1.2));
		ServerLevel level = p.serverLevel();
		if (!Flash.sees(level, p, p.getEyePosition(), ahead.add(0, 0.6, 0))) ahead = p.position();
		double y = RootCanvas.surfaceY(level, ahead, 1, 5);
		if (Double.isNaN(y)) return Spirit.no(p, "The lantern needs ground to stand on.");
		// one lantern each; one somebody is on the way to stays until they are there
		for (Lantern old : new ArrayList<>(LANTERNS)) if (old.owner.getUUID().equals(p.getUUID()) && !awaited(old)) out(old, false);
		Lantern l = new Lantern(p, new Vec3(ahead.x, y, ahead.z), Branch.is(p, Branch.SHEPHERD), now);
		LANTERNS.add(l);
		show(l, now);
		Spirit.sound(level, null, l.at, AuraSounds.SPIRIT_LANTERN_PLACE.value(), 1f, 1f);
		Casts.used(p, Ability.LAST_KILL, now, AuraConfig.SPIRIT_LANTERN_COOLDOWN_FACTOR);
		return true;
	}

	private static void show(Lantern l, long now) {
		Spirit.tell(l.owner, l.level, l.at, "lantern," + l.id + "," + Spirit.xyz(l.at) + "," + Spirit.num(l.radius) + "," + Math.max(1, l.until - now) + "," + l.total);
	}

	private static boolean awaited(Lantern l) {
		for (Doomed d : DOOMED.values()) if (d.lantern == l) return true;
		return false;
	}

	private static void out(Lantern l, boolean saved) {
		if (!LANTERNS.remove(l)) return;
		Spirit.tell(l.owner, l.level, l.at, "lanterngone," + l.id + "," + (saved ? 1 : 0));
		if (saved) Spirit.sound(l.level, null, l.at, AuraSounds.SPIRIT_LANTERN_SAVE.value(), 1.3f, 1f);
		else Spirit.sound(l.level, null, l.at, AuraSounds.SPIRIT_LANTERN_OUT.value(), 0.9f, 1f);
	}

	/** Their lanterns go with them, but not before whoever is on the way to one has had their time. */
	static void lanternsOut(UUID owner) {
		for (Lantern l : new ArrayList<>(LANTERNS)) {
			if (!l.owner.getUUID().equals(owner)) continue;
			if (awaited(l)) l.until = 0;
			else out(l, false);
		}
	}

	// ---------------------------------------------------------------
	// Deaths put off
	// ---------------------------------------------------------------

	private static final int LANTERN = 1, BUSINESS = 2;
	private static final String TAG = "aurapoints_spirit_doomed";

	private static final class Doomed {
		final ServerPlayer p;
		final DamageSource source;
		final int why, total;
		final long since;
		final ServerLevel level;
		/** Where they fell: that is where they die if they must. */
		final Vec3 fell;
		/** Who gets the kill in vanilla's books. */
		final LivingEntity credit;
		final Lantern lantern;
		final LivingEntity killer;
		final Death death;

		Doomed(ServerPlayer p, DamageSource source, int why, int total, long now, Lantern lantern, LivingEntity killer) {
			this.p = p;
			this.source = source;
			this.why = why;
			this.total = total;
			this.since = now;
			this.level = p.serverLevel();
			this.fell = p.position();
			this.credit = p.getKillCredit();
			this.lantern = lantern;
			this.killer = killer;
			this.death = look(p, source);
		}
	}

	private static final Map<UUID, Doomed> DOOMED = new HashMap<>();
	/** Whose real death is happening right now: nothing holds that one back. */
	private static final Set<UUID> DYING = new HashSet<>();

	/** On the way to a lantern (not: settling their business). */
	static boolean waiting(Entity e) {
		Doomed d = DOOMED.get(e.getUUID());
		return d != null && d.why == LANTERN;
	}

	/** AuraPoints.onArenaDeath, when the arena and the rifts had nothing to say: true = not now. */
	static boolean holdsBack(LivingEntity dead, DamageSource source) {
		SpiritKill ghost = SpiritKill.of(dead);
		if (ghost != null) {
			dead.setHealth(1);
			ghost.fade();
			return true;
		}
		if (dead instanceof ServerPlayer p && !DYING.contains(p.getUUID()) && p.getServer() != null) {
			Doomed d = catches(p, source);
			if (d != null) {
				begin(d);
				if (d.why == BUSINESS) settled(dead, source);
				return true;
			}
			// killed straight away while waiting (/kill through another mod): that one counts
			if (DOOMED.containsKey(p.getUUID())) unghost(DOOMED.remove(p.getUUID()));
		}
		if (!DYING.contains(dead.getUUID())) keep(look(dead, source), dead instanceof ServerPlayer);
		settled(dead, source);
		if (source.getEntity() instanceof ServerPlayer killer) SpiritKill.remember(killer, dead);
		return false;
	}

	private static Doomed catches(ServerPlayer p, DamageSource source) {
		if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || DOOMED.containsKey(p.getUUID()) || p.isSpectator()) return null;
		if (Arena.in(p) || Rifts.in(p) || Duel.isIn(p)) return null;
		long now = p.getServer().getTickCount();
		if (now >= CAUGHT.getOrDefault(p.getUUID(), 0L)) for (Lantern l : LANTERNS) {
			if (l.owner == p || l.owner.getUUID().equals(p.getUUID()) || l.until <= now || l.level != p.level() || l.at.distanceToSqr(p.position()) > l.radius * l.radius || !Light.friend(l.owner, p)) continue;
			// it doesn't save anybody from its own owner
			if (source.getEntity() == l.owner) continue;
			CAUGHT.put(p.getUUID(), now + Math.max(0, AuraConfig.SPIRIT_LANTERN_FRIEND_COOLDOWN_TICKS));
			return new Doomed(p, source, LANTERN, Math.max(20, AuraConfig.SPIRIT_LANTERN_SOUL_TICKS), now, l, null);
		}
		if (!(source.getEntity() instanceof LivingEntity killer) || killer == p || !killer.isAlive() || killer.isRemoved() || killer.level() != p.level() || SpiritState.isGhost(killer)) return null;
		if (AuraConfig.SPIRIT_BUSINESS_TICKS <= 0 || !Spirit.has(p, Ability.UNFINISHED_BUSINESS)) return null;
		// nothing of Spirit hurts a friend, so there is no business to finish with one
		if (Spirit.friends(p, killer)) return null;
		if (now < SETTLED.getOrDefault(p.getUUID(), 0L) && !AuraAbilities.cooldownsDisabled(p)) return null;
		SETTLED.put(p.getUUID(), now + Math.max(0, AuraConfig.SPIRIT_BUSINESS_COOLDOWN_TICKS));
		return new Doomed(p, source, BUSINESS, AuraConfig.SPIRIT_BUSINESS_TICKS, now, null, killer);
	}

	private static void begin(Doomed d) {
		ServerPlayer p = d.p;
		DOOMED.put(p.getUUID(), d);
		p.setHealth(1);
		p.addTag(TAG);
		p.stopRiding();
		p.stopUsingItem();
		// the deadly blow's push came before the death
		p.setDeltaMovement(Vec3.ZERO);
		p.clearFire();
		p.fallDistance = 0;
		if (p.containerMenu != p.inventoryMenu) p.closeContainer();
		SpiritState.set(p, What.GHOST, true);
		Spirit.hunters(d.level, p, d.fell, null);
		tell(d, d.total);
		if (d.why == LANTERN) {
			NetworkHandler.sendTitle(p, net.minecraft.network.chat.Component.empty(), net.minecraft.network.chat.Component.literal("Touch the lantern!").withStyle(ChatFormatting.AQUA), 2, 30, 8);
			Spirit.say(d.lantern.owner, p.getGameProfile().getName() + " is on the way to your lantern!", ChatFormatting.AQUA);
		} else {
			NetworkHandler.sendTitle(p, net.minecraft.network.chat.Component.empty(), net.minecraft.network.chat.Component.literal("Unfinished business: " + d.killer.getDisplayName().getString()).withStyle(ChatFormatting.AQUA), 2, 30, 8);
			Spirit.sound(d.level, null, d.fell, AuraSounds.SPIRIT_BUSINESS.value(), 1.3f, 1f);
		}
	}

	private static void tell(Doomed d, long left) {
		Spirit.tell(d.p, d.p.serverLevel(), d.p.position(), "soul," + d.p.getId() + "," + d.why + "," + left + "," + d.total);
	}

	private static void unghost(Doomed d) {
		SpiritState.set(d.p, What.GHOST, false);
		d.p.removeTag(TAG);
		tell(d, 0);
		if (d.lantern != null && d.lantern.until <= Spirit.now(d.p) && !awaited(d.lantern)) out(d.lantern, false);
	}

	/** Now they die: once, where they fell, by what killed them. */
	static void finish(ServerPlayer p) {
		Doomed d = DOOMED.remove(p.getUUID());
		if (d == null) return;
		unghost(d);
		keep(d.death, true);
		if (p.serverLevel() == d.level) Spirit.move(p, d.fell);
		// vanilla forgets who it was after five seconds
		p.setLastHurtByPlayer(d.credit instanceof Player k ? k : null);
		p.setLastHurtByMob(d.credit);
		p.getCombatTracker().recordDamage(d.source, 1);
		DYING.add(p.getUUID());
		try {
			p.setHealth(0);
			p.die(d.source);
		} finally {
			DYING.remove(p.getUUID());
		}
	}

	private static void live(Doomed d, float share) {
		ServerPlayer p = d.p;
		DOOMED.remove(p.getUUID());
		unghost(d);
		p.setHealth(Math.max(1, p.getMaxHealth() * Math.max(0.01f, Math.min(1, share))));
		p.invulnerableTime = 20;
		p.fallDistance = 0;
		p.clearFire();
		Spirit.tell(p, p.serverLevel(), p.position(), "back," + p.getId());
	}

	static void spare(ServerPlayer p) {
		Doomed d = DOOMED.get(p.getUUID());
		if (d != null) live(d, d.lantern != null ? d.lantern.health : (float) AuraConfig.SPIRIT_BUSINESS_HEALTH);
	}

	/** Somebody fell: was it a ghost's killer, and by that ghost's hand? */
	private static void settled(LivingEntity dead, DamageSource source) {
		if (DOOMED.isEmpty()) return;
		for (Doomed d : new ArrayList<>(DOOMED.values())) {
			if (d.killer != dead || source.getEntity() != d.p && dead.getKillCredit() != d.p) continue;
			live(d, (float) AuraConfig.SPIRIT_BUSINESS_HEALTH);
			Spirit.sound(d.p.serverLevel(), null, d.p.position(), AuraSounds.SPIRIT_BUSINESS_WON.value(), 1.3f, 1f);
			Spirit.say(d.p, "Settled.", ChatFormatting.AQUA);
		}
	}

	/** Spirit.onIncoming: a ghost hits somebody. */
	static float ghostHit(ServerPlayer ghost, LivingEntity victim, float amount) {
		Doomed d = DOOMED.get(ghost.getUUID());
		return d == null || d.killer != victim ? -1 : (float) (amount * Math.max(0, AuraConfig.SPIRIT_BUSINESS_DAMAGE));
	}

	/** Handhelds.enemy: a ghost aims at nobody but its killer (or their body). */
	static boolean mayAim(ServerPlayer ghost, Entity e) {
		Doomed d = DOOMED.get(ghost.getUUID());
		return d != null && d.killer != null && (d.killer == e || e instanceof SpiritBody b && Spirit.ownerOf(b) == d.killer);
	}

	private static void tick(Doomed d, long now) {
		ServerPlayer p = d.p;
		long left = d.since + d.total - now;
		if (p.isRemoved()) {
			// (logout has had its turn already)
			DOOMED.remove(p.getUUID(), d);
			SpiritState.forgetServer(p.getUUID());
			return;
		}
		if (p.level() != d.level || left <= 0 || d.why == BUSINESS && (d.killer.isRemoved() || !d.killer.isAlive())) {
			finish(p);
			return;
		}
		if (p.isPassenger()) p.stopRiding();
		p.fallDistance = 0;
		p.setAirSupply(p.getMaxAirSupply());
		if (p.getRemainingFireTicks() > 0) p.clearFire();
		if (now % 10 == 0) Spirit.hunters(d.level, p, p.position(), null);
		if (now > d.since && (now - d.since) % 20 == 0) tell(d, left);
		if (d.why != LANTERN || now - d.since < 10) return;
		Vec3 to = d.lantern.at.subtract(p.position());
		double touch = Math.max(0.5, AuraConfig.SPIRIT_LANTERN_TOUCH);
		if (to.horizontalDistanceSqr() > touch * touch || Math.abs(to.y) > 2.5) return;
		float health = d.lantern.health;
		Lantern l = d.lantern;
		live(d, health);
		out(l, true);
		// the others on the way to it still have their time
		Spirit.say(p, l.owner.getGameProfile().getName() + "'s lantern brought you back.", ChatFormatting.AQUA);
	}

	// ---------------------------------------------------------------
	// Every tick
	// ---------------------------------------------------------------

	static void tickAll(MinecraftServer server, long now) {
		if (now % STEP == 0) {
			try {
				record(server, now);
			} catch (Exception e) {
				AuraPoints.LOGGER.error("Seance recorder failed", e);
				PLAYERS.clear();
				FIGHTERS.clear();
			}
		}
		for (Doomed d : DOOMED.isEmpty() ? List.<Doomed>of() : new ArrayList<>(DOOMED.values())) {
			if (DOOMED.get(d.p.getUUID()) != d) continue;
			try {
				tick(d, now);
			} catch (Exception e) {
				AuraPoints.LOGGER.error("Spirit's ghost failed", e);
				finish(d.p);
			}
		}
		if (LANTERNS.isEmpty()) return;
		for (Lantern l : new ArrayList<>(LANTERNS)) {
			if (now >= l.until) {
				if (!awaited(l)) out(l, false);
				else if ((now - l.since) % 20 == 0) show(l, now);
			} else if (l.owner.level() != l.level || !l.owner.isAlive()) lanternsOut(l.owner.getUUID());
			else if (now > l.since && (now - l.since) % 20 == 0) show(l, now);
		}
	}

	static void logout(ServerPlayer p) {
		finish(p);
		PLAYERS.remove(p.getUUID());
	}

	/** The server went down while they were a ghost and could not finish it: their death is still theirs. */
	static void login(ServerPlayer p) {
		if (!p.removeTag(TAG) || p.getHealth() <= 0) return;
		AuraFx.later(p.getServer(), 20, () -> {
			if (!p.isRemoved() && p.isAlive()) p.hurt(p.damageSources().genericKill(), Float.MAX_VALUE);
		});
	}

	static void clearAll() {
		for (Doomed d : new ArrayList<>(DOOMED.values())) {
			try {
				finish(d.p);
			} catch (Exception e) {
				AuraPoints.LOGGER.error("Spirit's ghost failed", e);
			}
		}
		DOOMED.clear();
		LANTERNS.clear();
		CAUGHT.clear();
		SETTLED.clear();
		PLAYERS.clear();
		FIGHTERS.clear();
		OF_PLAYERS.clear();
		OF_MOBS.clear();
	}

	// ---------------------------------------------------------------
	// Dev test only
	// ---------------------------------------------------------------

	/** Lanterns, ghosts, recorded mobs, remembered deaths. */
	static int[] devCounts() {
		return new int[]{LANTERNS.size(), DOOMED.size(), FIGHTERS.size(), OF_PLAYERS.size() + OF_MOBS.size()};
	}

	static void devSettled(ServerPlayer p) {
		AuraState.get(p.getServer()).cooldownsDisabled = false;
		SETTLED.put(p.getUUID(), Spirit.now(p) + 6000);
	}

	static void devFresh(UUID id) {
		CAUGHT.remove(id);
		SETTLED.remove(id);
	}
}
