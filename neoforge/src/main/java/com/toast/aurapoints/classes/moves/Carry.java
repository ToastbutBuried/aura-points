package com.toast.aurapoints.classes.moves;

import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.classes.core.Aura;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.classes.core.Load;
import com.toast.aurapoints.classes.core.MovesApi;
import com.toast.aurapoints.classes.core.Net;
import com.toast.aurapoints.classes.core.Store;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundSetPassengersPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.ElderGuardian;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.Tags;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Somebody or something in your arms, and in the air after a throw. The carried body RIDES the carrier (smooth on every
 * client, with the classes or not). Everything ends in {@link #detach}: it is the only place that lets a body go, gives a mob its
 * mind back and tells the clients.
 */
final class Carry {
	private Carry() {
	}

	static final class Hold {
		final ServerPlayer carrier;
		final Entity body;
		@Nullable
		final Load load;
		/** Could be hurt by the carrier (asked before it rode them: afterwards Aura Points calls the two friends). */
		final boolean enemy;
		final long since;
		float weight = -1, heaviest;
		/** It slept when it was picked up: no struggle, no slam, and it sleeps on afterwards. */
		boolean sleeper;
		/** Where the carrier last stood in the open, and for how long they have been inside a block since. */
		Vec3 open;
		int walled;
		boolean low;
		int lowFor;
		/** The last place where the body fits, for the rare case that nothing near the carrier is free. */
		Vec3 fit;
		float hurt;

		Hold(ServerPlayer carrier, Entity body, @Nullable Load load, boolean enemy, long since) {
			this.carrier = carrier;
			this.body = body;
			this.load = load;
			this.enemy = enemy;
			this.since = since;
			this.fit = body.position();
			this.open = carrier.position();
		}
	}

	static final class Flight {
		final Entity body;
		@Nullable
		final Load load;
		@Nullable
		final ServerPlayer thrower;
		final boolean enemy;
		final Vec3 from;
		Vec3 v;
		int age = -1, bounces, skids, bowled;
		final Set<Integer> hit = new HashSet<>();

		Flight(Hold h, Vec3 v) {
			this.body = h.body;
			this.load = h.load;
			this.thrower = h.carrier;
			this.enemy = h.enemy;
			this.v = v;
			this.from = h.body.position();
		}
	}

	private static final Map<UUID, Hold> HOLDS = new HashMap<>();
	private static final List<Flight> FLIGHTS = new ArrayList<>();
	private static final ResourceLocation WEIGHT = ClassesAddon.id("carry");
	/** On a mob that is held or flying, in its own saved data: how it was before. Read again when it loads without us. */
	private static final String MIND = "aurapoints_held";
	/** We let go ourselves: the only time a held player may leave their carrier while sneaking. */
	private static boolean letting;
	private static long now;

	// ---- asking

	@Nullable
	static Hold holdOf(ServerPlayer p) {
		return HOLDS.get(p.getUUID());
	}

	@Nullable
	static Hold holding(Entity body) {
		return body.getVehicle() instanceof ServerPlayer c && HOLDS.get(c.getUUID()) instanceof Hold h && h.body == body ? h : null;
	}

	@Nullable
	static Flight flightOf(Entity e) {
		for (Flight f : FLIGHTS) if (f.body == e) return f;
		return null;
	}

	static boolean held(Entity e) {
		return holding(e) != null || flightOf(e) != null;
	}

	static boolean letting() {
		return letting;
	}

	// ---- picking somebody

	/** The best thing to grab in front of {@code p}: an entity, or a Load. */
	record Pick(Entity body, @Nullable Load load, @Nullable Hold carried) {
	}

	@Nullable
	static Pick pick(ServerPlayer p, double degrees, boolean onlyLooking) {
		Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
		Pick best = null;
		double bestScore = Double.MAX_VALUE, cos = Math.cos(Math.toRadians(degrees));
		double reach = AuraConfig.CARRY_REACH;
		List<Load> loads = new ArrayList<>();
		for (var h : MovesApi.HOOKS) loads.addAll(h.loads(p));
		// a live load (the chicken) is loot, not just any animal
		Set<Entity> bodies = new HashSet<>();
		for (Load l : loads) bodies.add(l.body());
		for (Entity e : p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(reach + 1.5))) {
			if (e == p || bodies.contains(e)) continue;
			// asleep the game shrinks somebody to a tiny box: take the room the body really lies in
			AABB body = e.hasPose(Pose.SLEEPING) ? e.getBoundingBox().inflate(0.75, 0.2, 0.75) : e.getBoundingBox();
			double s = score(eye, look, body, flightOf(e) != null ? reach + 1.2 : reach, cos);
			// only looking (the hint line): the heist is not asked about somebody who is awake, it would tell the player off
			if (s < bestScore && !(onlyLooking && dangerous(e) && !Balance.staggered((LivingEntity) e) && flightOf(e) == null) && mayGrab(p, e) && p.hasLineOfSight(e)) {
				bestScore = s;
				best = new Pick(e, null, null);
			}
		}
		for (Load l : loads) {
			Entity b = l.body();
			if (b == null || b.isRemoved() || b.level() != p.level() || held(b) || !l.canGrab(p) || !hooksAllow(p, b)) continue;
			// loot wins a tie: that is what one came for
			double s = score(eye, look, box(b, b.position()).inflate(0.25), reach + 0.3, cos) * 0.8;
			// the line with the key only speaks of what the crosshair is about on; the key itself is more generous
			if (onlyLooking && score(eye, look, box(b, b.position()).inflate(0.25), reach + 0.3, 0.985) == Double.MAX_VALUE) continue;
			if (s < bestScore && sees(p, eye, box(b, b.position()))) {
				bestScore = s;
				best = new Pick(b, l, null);
			}
		}
		for (Hold h : HOLDS.values()) {
			if (h.load == null || h.carrier == p || h.carrier.level() != p.level()) continue;
			double s = Math.min(score(eye, look, box(h.body, h.body.position()).inflate(0.3), reach + 0.5, cos),
					score(eye, look, h.carrier.getBoundingBox(), reach, cos) + 0.1);
			if (s < bestScore && p.hasLineOfSight(h.carrier)) {
				bestScore = s;
				best = new Pick(h.body, h.load, h);
			}
		}
		return best;
	}

	/** No wall between the eye and a load. Its middle may be a little inside of what it stands on or hangs at. */
	private static boolean sees(ServerPlayer p, Vec3 eye, AABB box) {
		Vec3 c = box.getCenter();
		for (Vec3 at : new Vec3[]{c, c.add(0, 0.6, 0), c.add(0, -0.15, 0)}) {
			HitResult hit = p.level().clip(new ClipContext(eye, at, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
			if (hit.getType() == HitResult.Type.MISS || hit.getLocation().distanceToSqr(at) < 0.09) return true;
		}
		return false;
	}

	/** Smaller is better; MAX = out of reach or out of sight. */
	static double score(Vec3 eye, Vec3 look, AABB box, double reach, double cos) {
		Vec3 near = new Vec3(Mth.clamp(eye.x, box.minX, box.maxX), Mth.clamp(eye.y, box.minY, box.maxY), Mth.clamp(eye.z, box.minZ, box.maxZ));
		double d = near.distanceTo(eye);
		if (d > reach) return Double.MAX_VALUE;
		if (box.inflate(0.1).clip(eye, eye.add(look.scale(reach + 0.5))).isPresent()) return d * 0.3;
		Vec3 to = box.getCenter().subtract(eye);
		double dot = Math.max(to.normalize().dot(look), near.subtract(eye).normalize().dot(look));
		return dot < cos ? Double.MAX_VALUE : d * 0.4 + (1 - dot) * 6 + 0.5;
	}

	private static boolean hooksAllow(ServerPlayer p, Entity e) {
		for (var h : MovesApi.HOOKS) if (!h.mayGrab(p, e)) return false;
		return true;
	}

	/** Somebody sits on it. A floating text over a guard does not count. */
	private static boolean ridden(Entity e) {
		for (Entity on : e.getPassengers()) if (!(on instanceof net.minecraft.world.entity.Display)) return true;
		return false;
	}

	static boolean mayGrab(ServerPlayer p, Entity e) {
		if (e == p || !(e instanceof LivingEntity l) || !l.isAlive() || e.isSpectator() || e.isPassenger() || ridden(e) || e instanceof ArmorStand) return false;
		if (e.getTags().contains(MovesApi.TAG_NO_GRAB)) return false;
		if (e instanceof ServerPlayer o) {
			Fighter f = Fighter.of(o);
			if (Aura.inArena(p) || Aura.inArena(o) || Aura.inDuel(p) || Aura.inDuel(o)) return false;
			if (!f.downed && (!Fighter.grabMe(o) || f.noGrabUntil > now)) return false;
			if (o.isSleeping() || o.isFallFlying() || o.isChangingDimension()) return false;
			return hooksAllow(p, e);
		}
		if (!(e instanceof Mob m)) return false;
		boolean ours = e.getTags().stream().anyMatch(t -> t.startsWith("aurapoints.hands") || t.startsWith("betaidea"));
		// a sleeper of the heist can always be hidden, however big
		if (!(ours && m.hasPose(Pose.SLEEPING)) && (e.getBbWidth() > AuraConfig.CARRY_MAX_WIDTH || e.getBbHeight() > AuraConfig.CARRY_MAX_HEIGHT || l.getMaxHealth() > AuraConfig.CARRY_MAX_HEALTH)) return false;
		if (e.getType().is(Tags.EntityTypes.BOSSES) || e instanceof Warden || e instanceof ElderGuardian || e instanceof Shulker) return false;
		if (EntityType.getKey(e.getType()).getNamespace().equals("aurapoints")) return false;
		if (e instanceof OwnableEntity pet && pet.getOwnerUUID() != null && !pet.getOwnerUUID().equals(p.getUUID())) return false;
		// a leash in somebody's hand is a hand on it already
		if (m.isLeashed()) return false;
		// shopkeepers and statues of maps and datapacks
		if (!ours && (e.isInvulnerable() || m.isNoAi() && flightOf(e) == null)) return false;
		if (!hooksAllow(p, e)) return false;
		return !dangerous(e) || Balance.staggered(l) || flightOf(e) != null || Strikes.unaware(p, l);
	}

	/** Awake and able to fight back: cannot simply be picked up. */
	private static boolean dangerous(Entity e) {
		return AuraConfig.CARRY_HOSTILE_NEEDS_STAGGER && e instanceof Enemy && e instanceof Mob m && !(e instanceof Creeper) && !m.isBaby() && !m.isNoAi() && e.getBbHeight() > 0.9f;
	}

	static boolean freeHands(ServerPlayer p) {
		return Moves.emptyHand(p) && !p.isPassenger() && !p.isSpectator() && p.isAlive() && !p.isSleeping() && !p.isFallFlying() && holdOf(p) == null;
	}

	// ---- up

	static boolean grab(ServerPlayer p, Entity body, @Nullable Load load, boolean caught) {
		if (!freeHands(p) || body.isRemoved() || body.level() != p.level() || holding(body) != null) return false;
		boolean enemy = load == null && Aura.enemy(p, body);
		Flight f = flightOf(body);
		if (f != null) FLIGHTS.remove(f);
		if (body instanceof ServerPlayer o) {
			drop(o, false);
			Moves.interrupt(o);
		}
		if (body instanceof Mob m) freeze(m);
		body.setDeltaMovement(Vec3.ZERO);
		if (!body.startRiding(p, true)) {
			if (body instanceof Mob m) thaw(m);
			return false;
		}
		Hold h = new Hold(p, body, load, enemy, now);
		h.sleeper = body instanceof Mob m && m.getPersistentData().getCompound(MIND).getBoolean("asleep");
		HOLDS.put(p.getUUID(), h);
		if (f != null) h.fit = p.position();
		if (body instanceof LivingEntity l) Balance.end(l);
		if (body instanceof ServerPlayer o) {
			Fighter of = Fighter.of(o);
			of.taps = 0;
			of.jumping = true; // a key still down from before is no tap
			Moves.pose(o);
			Aura.later(p.server, 2, () -> {
				if (holding(o) == h) o.displayClientMessage(net.minecraft.network.chat.Component.literal("Tap jump " + AuraConfig.CARRY_FREE_TAPS + " times to get free"), true);
			});
		}
		p.connection.send(new ClientboundSetPassengersPacket(p));
		weigh(h);
		send(h, null);
		Moves.show(p, caught ? Move.CATCH : Move.LIFT, body);
		if (caught) Sounds.caught(p.serverLevel(), p.position());
		else Sounds.grab(p.serverLevel(), p.position());
		if (load != null) load.onGrab(p);
		for (var hook : MovesApi.HOOKS) hook.onGrab(p, body);
		return true;
	}

	private static void weigh(Hold h) {
		float w = h.load != null ? Math.max(0, h.load.weight()) : h.body instanceof ServerPlayer ? 0.4f
				: Mth.clamp(h.body.getBbWidth() * h.body.getBbWidth() * h.body.getBbHeight() * 0.7f, 0.05f, 1.6f);
		if (Math.abs(w - h.weight) < 0.02f) return;
		h.weight = w;
		// a helping hand makes it lighter to carry, not to throw
		h.heaviest = Math.max(h.heaviest, w);
		var speed = h.carrier.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) speed.addOrUpdateTransientModifier(new AttributeModifier(WEIGHT, w > AuraConfig.CARRY_SPRINT_WEIGHT ? (1 - slow(w)) / Move.NO_SPRINT - 1 : -slow(w), AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
	}

	/** Light = hardly slower, weight 1 = a big slowdown, above that a crawl. */
	private static double slow(float w) {
		return w <= 1 ? AuraConfig.CARRY_SLOW * (0.25 + 1.35 * w) : Math.min(0.85, AuraConfig.CARRY_SLOW * 1.6 + (w - 1) * 0.5);
	}

	static float throwFactor(float weight) {
		float w = Math.max(0, weight);
		return 1 / (1 + AuraConfig.CARRY_THROW_HEAVY * w * w);
	}

	/** The upward help every throw gets; something heavy gets less of it. */
	private static float throwLift(float weight) {
		return AuraConfig.CARRY_THROW_LIFT * Math.min(1, throwFactor(weight) * 1.5f);
	}

	/** A click by reflex with loot in the arms: it only rattles. */
	static void shake(ServerPlayer p) {
		if (holdOf(p) == null) return;
		Fighter.of(p).chargeSince = -1;
		Moves.state(p);
		CompoundTag t = new CompoundTag();
		t.putInt("id", p.getId());
		Net.sendTracking(p, "shake", t);
		Sounds.shake(p.serverLevel(), p.getEyePosition().add(0, 0.6, 0));
	}

	// ---- a mob's mind

	private static void freeze(Mob m) {
		CompoundTag data = m.getPersistentData();
		if (!data.contains(MIND)) {
			CompoundTag was = new CompoundTag();
			was.putBoolean("ai", !m.isNoAi());
			was.putBoolean("gravity", !m.isNoGravity());
			was.putBoolean("asleep", m.hasPose(Pose.SLEEPING));
			data.put(MIND, was);
			// lying in the arms is drawn by us; in its sleeping pose the game would draw it flat in the air
			if (m.hasPose(Pose.SLEEPING)) m.setPose(Pose.STANDING);
		}
		m.getNavigation().stop();
		m.setTarget(null);
		if (m instanceof Creeper c) c.setSwellDir(-1);
		m.setNoAi(true);
	}

	private static void thaw(Mob m) {
		CompoundTag data = m.getPersistentData();
		if (!data.contains(MIND)) return;
		CompoundTag was = data.getCompound(MIND);
		m.setNoAi(!was.getBoolean("ai"));
		m.setNoGravity(!was.getBoolean("gravity"));
		if (was.getBoolean("asleep")) m.setPose(Pose.SLEEPING);
		data.remove(MIND);
	}

	/** A mob came into the world (loaded, crashed, unloaded while it flew): nobody holds it, so it gets its mind back. */
	static void onJoin(Entity e) {
		if (e instanceof Mob m && m.getPersistentData().contains(MIND) && !held(m)) thaw(m);
	}

	// ---- down

	/** The only way out of somebody's arms. The body stands where the carrier is afterwards; the caller moves it on. */
	private static void detach(Hold h) {
		HOLDS.remove(h.carrier.getUUID(), h);
		var speed = h.carrier.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) speed.removeModifier(WEIGHT);
		Fighter f = Fighter.of(h.carrier);
		f.chargeSince = -1;
		f.slam = false;
		Seat.set(h.body, false);
		if (h.body.getVehicle() == h.carrier) {
			boolean was = letting;
			letting = true;
			try {
				h.body.stopRiding();
			} finally {
				letting = was;
			}
		}
		h.body.resetFallDistance();
		CompoundTag kept = Store.world(h.carrier.server).getCompound("held");
		kept.remove(h.body.getUUID().toString());
		if (h.body instanceof ServerPlayer o) {
			Fighter.of(o).noGrabUntil = now + 20;
			Moves.pose(o);
		}
		if (h.carrier.connection != null && !h.carrier.hasDisconnected()) h.carrier.connection.send(new ClientboundSetPassengersPacket(h.carrier));
		CompoundTag t = new CompoundTag();
		t.putInt("id", h.carrier.getId());
		t.putInt("b", -1);
		Net.sendTracking(h.carrier, "hold", t);
	}

	/** Lets go: {@code gentle} = put down in front, else it falls where the carrier is. */
	static void drop(ServerPlayer p, boolean gentle) {
		Hold h = holdOf(p);
		if (h == null) return;
		boolean inPlace = h.body.getVehicle() == p && h.body.level() == p.level() && !h.body.isRemoved();
		detach(h);
		if (inPlace) moveTo(h.body, place(h, gentle));
		if (h.body instanceof Mob m) thaw(m);
		if (h.load != null) h.load.onPut(p, h.body.position(), gentle);
		if (gentle) {
			Moves.show(p, Move.PUT, h.body);
			Sounds.put(p.serverLevel(), h.body.position());
		}
	}

	/** Out of anybody's arms, and out of the air. */
	static void free(Entity body) {
		Hold h = holding(body);
		if (h != null) drop(h.carrier, false);
		Flight f = flightOf(body);
		if (f != null) land(f, null, 0);
	}

	static void moveTo(Entity e, Vec3 at) {
		if (e instanceof ServerPlayer p) p.connection.teleport(at.x, at.y, at.z, p.getYRot(), p.getXRot());
		else e.moveTo(at.x, at.y, at.z, e.getYRot(), 0);
		e.resetFallDistance();
	}

	/** The room a body takes up. A display has none of its own: it counts as a small crate. */
	static AABB box(Entity e, Vec3 at) {
		if (e.getBbWidth() < 0.3f) return new AABB(at.x - 0.25, at.y, at.z - 0.25, at.x + 0.25, at.y + 0.5, at.z + 0.25);
		return e.getDimensions(e.getPose()).makeBoundingBox(at);
	}

	private static boolean fits(Entity e, Vec3 at) {
		return e.level().noBlockCollision(e, box(e, at).deflate(1.0E-4)) && e.level().getWorldBorder().isWithinBounds(at.x, at.z);
	}

	/** Fits there, and there is no wall between the carrier and it. */
	private static boolean reachable(ServerPlayer p, Entity e, Vec3 at) {
		if (!fits(e, at)) return false;
		Vec3 a = p.position().add(0, Math.min(1, p.getBbHeight() * 0.6), 0), b = at.add(0, box(e, at).getYsize() * 0.5, 0);
		return p.level().clip(new ClipContext(a, b, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getType() == HitResult.Type.MISS;
	}

	/** Down onto whatever is below, at most {@code max} blocks. */
	private static Vec3 settle(Entity e, Vec3 at, double max) {
		return at.add(Entity.collideBoundingBox(e, new Vec3(0, -max, 0), box(e, at), e.level(), List.of()));
	}

	/** Where a body goes when it leaves the arms: never into a wall. */
	private static Vec3 place(Hold h, boolean ahead) {
		ServerPlayer p = h.carrier;
		double r = (p.getBbWidth() + Math.max(0.5, h.body.getBbWidth())) * 0.5 + 0.15;
		int[] turns = ahead ? new int[]{0, 30, -30, 60, -60, 100, -100, 150, -150, 180} : new int[]{0, 90, -90, 180, 45, -45, 135, -135};
		for (int t : turns) {
			Vec3 dir = Vec3.directionFromRotation(0, p.getYRot() + t).scale(r);
			for (double up : new double[]{0.02, 0.55, 1.05}) {
				Vec3 at = p.position().add(dir.x, up, dir.z);
				if (reachable(p, h.body, at)) return settle(h.body, at, up + (ahead ? 1.2 : 0.1));
			}
		}
		if (fits(h.body, p.position())) return p.position();
		if (fits(h.body, h.fit) && h.fit.distanceToSqr(p.position()) < 16) return h.fit;
		Vec3 near = near(h.body, p.position(), h.open);
		return near != null ? near : fits(h.body, h.fit) ? h.fit : p.position();
	}

	/** The free place nearest to {@code from}, on the side of {@code side} if there is a choice. Null = none within three blocks. */
	@Nullable
	private static Vec3 near(Entity e, Vec3 from, Vec3 side) {
		Vec3 best = null;
		double least = Double.MAX_VALUE;
		for (double r = 0.25; r <= 3; r += 0.25) {
			for (int a = 0; a < 360; a += 30) {
				for (double up : new double[]{0, 0.5, 1, -0.5, -1}) {
					Vec3 at = from.add(r * Math.cos(Math.toRadians(a)), up, r * Math.sin(Math.toRadians(a)));
					double cost = at.distanceTo(from) + Math.abs(up) + 0.8 * at.distanceTo(side);
					if (cost < least && fits(e, at)) {
						least = cost;
						best = at;
					}
				}
			}
		}
		return best;
	}

	/** A gate came down on somebody who carries: out of it, to the side they came from. */
	private static void walled(Hold h) {
		ServerPlayer p = h.carrier;
		if (p.noPhysics || p.level().noBlockCollision(p, p.getBoundingBox().deflate(0.06))) {
			h.walled = 0;
			if (now % 3 == 0) h.open = p.position();
			return;
		}
		if (++h.walled < 3) return;
		h.walled = 0;
		Vec3 at = near(p, p.position(), h.open);
		if (at != null) p.connection.teleport(at.x, at.y, at.z, p.getYRot(), p.getXRot());
	}

	/** Where a throw starts: over the head, or lower if there is no room. */
	static Vec3 throwFrom(Hold h) {
		ServerPlayer p = h.carrier;
		for (double up = h.low ? 0.9 : 1.75; up > 0; up -= 0.25) {
			Vec3 at = p.position().add(0, up, 0);
			if (fits(h.body, at)) return at;
		}
		return place(h, true);
	}

	// ---- away

	static void toss(ServerPlayer p, float power) {
		Hold h = holdOf(p);
		if (h == null) return;
		float speed = Mth.lerp(Mth.clamp(power, 0, 1), AuraConfig.CARRY_THROW_MIN, AuraConfig.CARRY_THROW_MAX) * throwFactor(h.heaviest);
		launch(h, p.getLookAngle().scale(speed).add(0, throwLift(h.heaviest), 0));
		Moves.show(p, Move.THROW, h.body);
		Sounds.whoosh(p.serverLevel(), p.position(), Move.THROW);
	}

	private static void launch(Hold h, Vec3 v) {
		Vec3 from = throwFrom(h);
		detach(h);
		moveTo(h.body, from);
		Flight f = new Flight(h, v);
		f.hit.add(h.carrier.getId());
		FLIGHTS.add(f);
		if (h.body instanceof ServerPlayer o) {
			Fighter.of(o).noGrabUntil = -1;
			Moves.pose(o);
		}
		if (h.load != null) h.load.onThrow(h.carrier, v);
		for (var hook : MovesApi.HOOKS) hook.onThrow(h.carrier, h.body, v);
	}

	private static void sendFlight(Flight f, boolean over) {
		CompoundTag t = new CompoundTag();
		t.putInt("id", f.body.getId());
		if (!over) {
			t.putDouble("x", f.v.x);
			t.putDouble("y", f.v.y);
			t.putDouble("z", f.v.z);
			t.putFloat("g", AuraConfig.CARRY_GRAVITY);
			t.putFloat("d", AuraConfig.CARRY_DRAG);
		}
		t.putBoolean("over", over);
		Net.sendTracking(f.body, "fly", t);
		if (!over && f.body instanceof ServerPlayer o) o.connection.send(new ClientboundSetEntityMotionPacket(o.getId(), f.v));
	}

	private static void fly(Flight f) {
		Entity b = f.body;
		f.age++;
		if (b.isRemoved() || b instanceof LivingEntity l && !l.isAlive() || b.isPassenger() || b.level().isClientSide) {
			FLIGHTS.remove(f);
			if (b instanceof Mob m) thaw(m);
			if (!b.isRemoved()) sendFlight(f, true);
			return;
		}
		// one tick late on purpose: the clients must have heard that nobody carries it any more, or the push is lost
		if (f.age == 0) {
			sendFlight(f, false);
			return;
		}
		ServerLevel level = (ServerLevel) b.level();
		boolean player = b instanceof ServerPlayer;
		Vec3 at = b.position(), step = Entity.collideBoundingBox(b, f.v, box(b, at), level, List.of());
		boolean wall = Math.abs(step.x - f.v.x) > 1.0E-4 || Math.abs(step.z - f.v.z) > 1.0E-4;
		boolean floor = f.v.y < 0 && step.y > f.v.y + 1.0E-4 || player && b.onGround() && f.age > 4;
		double speed = f.v.length();

		// whoever stands in the way
		AABB sweep = box(b, at).expandTowards(step).inflate(0.25);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, sweep, e -> e != b && e.isAlive() && !e.isSpectator() && !held(e) && !(e instanceof ArmorStand))) {
			if (f.thrower == e && f.age < 8 || caughtBy(f, e, speed)) {
				if (flightOf(b) != f) return;
				continue;
			}
			if (!f.hit.add(e.getId())) continue;
			bowl(f, e, level, speed);
			if (flightOf(b) != f) return;
			step = Entity.collideBoundingBox(b, f.v, box(b, at), level, List.of());
			wall = false;
		}
		for (ServerPlayer q : level.players()) {
			if ((q != f.thrower || f.age > 10) && q != b && q.distanceToSqr(b) < 9 && caughtBy(f, q, speed)) return;
		}

		if (!player) {
			b.setPos(at.add(step));
			b.setDeltaMovement(f.v);
			b.hasImpulse = true;
		} else if (!Net.has((ServerPlayer) b) && f.age % 3 == 0 && f.age < 24) {
			// without the classes their own client slows them down much faster than our arc: push again
			((ServerPlayer) b).connection.send(new ClientboundSetEntityMotionPacket(b.getId(), f.v));
		}
		b.resetFallDistance();
		if (b instanceof ServerPlayer o) Fighter.of(o).softFallUntil = now + 15;

		if (wall) {
			hitWall(f, level, step, speed);
			if (flightOf(b) != f) return;
		}
		if (floor) {
			double flat = f.v.horizontalDistance();
			if (!player && f.load == null && flat > 0.55 && f.skids++ < 1) {
				// a skip over the ground before it lies still
				f.v = new Vec3(f.v.x * 0.55, 0.2, f.v.z * 0.55);
				Sounds.body(level, b.position());
				dust(level, b.position(), 6);
			} else {
				land(f, null, speed);
			}
			return;
		}
		if (f.age > 120 || b.isInWater() || b.isInLava()) {
			land(f, null, 0);
			return;
		}
		if (b.getY() < level.getMinBuildHeight() - 4) {
			// nothing is thrown out of the world for good
			moveTo(b, f.from);
			land(f, null, 0);
			return;
		}
		f.v = new Vec3(f.v.x * AuraConfig.CARRY_DRAG, (f.v.y - AuraConfig.CARRY_GRAVITY) * AuraConfig.CARRY_DRAG, f.v.z * AuraConfig.CARRY_DRAG);
	}

	/** Pressing Grab just before it arrives catches a thrown body. */
	private static boolean caughtBy(Flight f, LivingEntity e, double speed) {
		if (!(e instanceof ServerPlayer q) || now - Fighter.of(q).grabPressed > 12 || !freeHands(q) || !Moves.can(q)) return false;
		if (f.body instanceof ServerPlayer o && (Aura.inArena(q) || Aura.inDuel(q) || Aura.inDuel(o))) return false;
		if (!grab(q, f.body, f.load, true)) return false;
		sendFlight(f, true);
		if (f.load != null) f.load.onLand(f.thrower, f.body.position(), null, q, speed);
		return true;
	}

	private static void bowl(Flight f, LivingEntity e, ServerLevel level, double speed) {
		Vec3 at = e.position().add(0, e.getBbHeight() * 0.5, 0);
		boolean foe = f.thrower != null && Aura.enemy(f.thrower, e);
		f.bowled++;
		Vec3 push = new Vec3(f.v.x, 0, f.v.z).normalize();
		if (foe) {
			Strikes.hit(f.thrower, e, MovesApi.Kind.THROWN_BODY, (float) (AuraConfig.CARRY_BODY_DAMAGE * Mth.clamp(speed / 1.1, 0.4, 1.3)), AuraConfig.MOVES_BALANCE_BODY);
			Strikes.shove(e, push.scale(0.55 + 0.35 * speed).add(0, 0.32, 0));
			if (!e.getTags().contains(MovesApi.TAG_UNBEATABLE)) Balance.stagger(e, f.thrower, AuraConfig.MOVES_TRIP_TICKS, true);
			if (f.enemy && f.body instanceof LivingEntity l) Strikes.hit(f.thrower, l, MovesApi.Kind.THROWN_BODY, AuraConfig.CARRY_BODY_DAMAGE * 0.5f, 0.2f);
		} else {
			// friends only stumble
			Strikes.shove(e, push.scale(0.35).add(0, 0.2, 0));
		}
		Sounds.bowl(level, at, f.bowled);
		Aura.particles(level, ParticleTypes.CLOUD, at.x, at.y, at.z, 6, 0.2, 0.2, 0.2, 0.06);
		Moves.noise(f.thrower, at, 0.35f);
		if (f.load != null) {
			Vec3 down = settle(f.body, f.body.position(), 4);
			f.body.setPos(down);
			land(f, e, speed);
			return;
		}
		if (!ricochet(f, level, speed)) f.v = new Vec3(f.v.x * 0.6, Math.max(f.v.y, 0.1), f.v.z * 0.6);
		sendFlight(f, false);
	}

	/** RICOCHET: off to the next enemy. */
	private static boolean ricochet(Flight f, ServerLevel level, double speed) {
		if (f.thrower == null || f.load != null || f.bounces >= AuraConfig.CARRY_RICOCHETS || !MovesApi.has(f.thrower, MovesApi.Technique.RICOCHET)) return false;
		Vec3 c = f.body.getBoundingBox().getCenter();
		LivingEntity next = null;
		double best = 10 * 10;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(c, c).inflate(10, 5, 10), e -> e != f.body && !f.hit.contains(e.getId()))) {
			double d = e.distanceToSqr(f.body);
			if (d < best && Aura.enemy(f.thrower, e) && !held(e) && (!(f.body instanceof LivingEntity l) || l.hasLineOfSight(e))) {
				best = d;
				next = e;
			}
		}
		if (next == null) return false;
		f.bounces++;
		double s = Math.max(0.8, Math.min(1.2, speed)), ticks = Math.sqrt(best) / s;
		Vec3 to = next.getBoundingBox().getCenter().subtract(c).normalize().scale(s);
		f.v = to.add(0, AuraConfig.CARRY_GRAVITY * ticks * 0.5, 0);
		level.playSound(null, c.x, c.y, c.z, net.minecraft.sounds.SoundEvents.SLIME_BLOCK_BREAK, net.minecraft.sounds.SoundSource.PLAYERS, 0.7f, 1.2f + 0.15f * f.bounces);
		return true;
	}

	private static void hitWall(Flight f, ServerLevel level, Vec3 step, double speed) {
		double flat = f.v.horizontalDistance();
		Vec3 at = f.body.getBoundingBox().getCenter();
		boolean x = Math.abs(step.x - f.v.x) > 1.0E-4, z = Math.abs(step.z - f.v.z) > 1.0E-4;
		f.v = new Vec3(x ? -f.v.x * 0.22 : f.v.x * 0.6, f.v.y, z ? -f.v.z * 0.22 : f.v.z * 0.6);
		if (flat > 0.4) {
			if (f.enemy && f.thrower != null && f.body instanceof LivingEntity l) {
				Strikes.hit(f.thrower, l, MovesApi.Kind.WALL, (float) (AuraConfig.MOVES_WALL_DAMAGE * Mth.clamp(flat, 0.6, 1.4)), 0.4f);
			}
			Sounds.wall(level, at);
			dust(level, at, 10);
			Moves.noise(f.thrower, at, 0.6f);
			if (f.body.isRemoved() || f.body instanceof LivingEntity l && !l.isAlive()) return;
			if (f.load != null) {
				f.body.setPos(settle(f.body, f.body.position(), 4));
				land(f, null, speed);
				return;
			}
			ricochet(f, level, speed);
		}
		sendFlight(f, false);
	}

	private static void land(Flight f, @Nullable LivingEntity hit, double speed) {
		if (!FLIGHTS.remove(f)) return;
		Entity b = f.body;
		b.setDeltaMovement(Vec3.ZERO);
		b.hasImpulse = true;
		b.resetFallDistance();
		if (b instanceof Mob m) thaw(m);
		sendFlight(f, true);
		if (b.level() instanceof ServerLevel level && speed > 0.25) {
			Sounds.body(level, b.position());
			dust(level, b.position(), 8);
			if (hit == null) Moves.noise(f.thrower, b.position(), (float) Mth.clamp(speed * 0.4, 0.15, 0.5));
		}
		if (b instanceof ServerPlayer o) {
			Fighter.of(o).softFallUntil = now + 15;
			Moves.pose(o);
		} else if (f.load == null && f.enemy && b instanceof LivingEntity l && l.isAlive()) {
			Balance.stagger(l, f.thrower, AuraConfig.MOVES_TRIP_TICKS, true);
		}
		if (f.load != null) f.load.onLand(f.thrower, b.position(), hit, null, speed);
	}

	static void dust(ServerLevel level, Vec3 at, int n) {
		BlockState below = level.getBlockState(net.minecraft.core.BlockPos.containing(at.x, at.y - 0.3, at.z));
		if (below.isAir()) Aura.particles(level, ParticleTypes.POOF, at.x, at.y + 0.1, at.z, n / 2, 0.3, 0.1, 0.3, 0.03);
		else Aura.particles(level, new BlockParticleOption(ParticleTypes.BLOCK, below), at.x, at.y + 0.15, at.z, n * 2, 0.35, 0.05, 0.35, 0.1);
	}

	// ---- slam

	static void onJump(ServerPlayer p) {
		Hold h = holdOf(p);
		if (h == null || h.load != null || !h.enemy || h.sleeper) return;
		// a cow or a villager is just carried over the fence
		if (!(h.body instanceof Enemy) && !(h.body instanceof ServerPlayer o && !Fighter.of(o).downed)) return;
		Fighter f = Fighter.of(p);
		f.slam = true;
		f.slamTop = p.getY();
		f.slamAir = 0;
	}

	private static void slamTick(Hold h, Fighter f) {
		ServerPlayer p = h.carrier;
		f.slamAir++;
		f.slamTop = Math.max(f.slamTop, p.getY());
		if (p.isInWater() || p.getAbilities().flying || f.slamAir > 200) f.slam = false;
		else if (p.onGround() && f.slamAir > 2) slam(p, (float) (f.slamTop - p.getY()));
	}

	static void slam(ServerPlayer p, float fall) {
		Hold h = holdOf(p);
		if (h == null) return;
		ServerLevel level = p.serverLevel();
		detach(h);
		Vec3 at = place(h, true);
		moveTo(h.body, at);
		if (h.body instanceof Mob m) thaw(m);
		Moves.show(p, Move.SLAM, h.body);
		Sounds.slam(level, at);
		dust(level, at, 26);
		Aura.particles(level, ParticleTypes.POOF, at.x, at.y + 0.15, at.z, 16, 0.5, 0.05, 0.5, 0.12);
		Moves.noise(p, at, 0.8f);
		float dmg = Math.min(AuraConfig.CARRY_SLAM_MAX, AuraConfig.CARRY_SLAM_DAMAGE + Math.max(0, fall - 1) * AuraConfig.CARRY_SLAM_PER_BLOCK);
		if (h.body instanceof LivingEntity l && h.enemy) {
			Strikes.hit(p, l, MovesApi.Kind.SLAM, dmg, 0.6f);
			if (l.isAlive()) Balance.stagger(l, p, AuraConfig.MOVES_STAGGER_TICKS, true);
		}
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(AuraConfig.CARRY_SLAM_RADIUS, 1.5, AuraConfig.CARRY_SLAM_RADIUS), e -> e != p && e != h.body)) {
			if (!Aura.enemy(p, e) || held(e)) continue;
			Strikes.hit(p, e, MovesApi.Kind.SLAM, dmg * 0.4f, 0.35f);
			Strikes.shove(e, e.position().subtract(at).multiply(1, 0, 1).normalize().scale(0.5).add(0, 0.36, 0));
		}
		if (h.load != null) h.load.onLand(p, at, null, null, 1);
	}

	// ---- free

	/** A held player tapped jump. */
	static void tap(ServerPlayer o) {
		Hold h = holding(o);
		if (h == null) return;
		Fighter f = Fighter.of(o);
		f.taps = now - f.tapAt > 30 ? 1 : f.taps + 1;
		f.tapAt = now;
		Sounds.wriggle(o.serverLevel(), o.position(), f.taps);
		CompoundTag t = new CompoundTag();
		t.putInt("id", o.getId());
		t.putInt("n", f.taps);
		t.putInt("of", AuraConfig.CARRY_FREE_TAPS);
		Net.sendTracking(o, "wriggle", t);
		if (f.taps < AuraConfig.CARRY_FREE_TAPS) {
			o.displayClientMessage(net.minecraft.network.chat.Component.literal("Tap jump " + (AuraConfig.CARRY_FREE_TAPS - f.taps) + " more to get free"), true);
			return;
		}
		escape(h);
		f.noGrabUntil = now + 60;
	}

	private static void escape(Hold h) {
		Sounds.free(h.carrier.serverLevel(), h.body.position());
		drop(h.carrier, false);
		Moves.show(h.carrier, Move.REACH, null);
		if (h.body instanceof ServerPlayer o) o.displayClientMessage(net.minecraft.network.chat.Component.literal("You are free"), true);
	}

	/** The carrier was hurt: enough of it and the arms open. */
	static void onHurt(ServerPlayer p, float amount) {
		Hold h = holdOf(p);
		if (h == null) return;
		h.hurt += amount;
		if (h.hurt >= AuraConfig.CARRY_DROP_DAMAGE) drop(p, false);
	}

	// ---- every tick

	static void tick(MinecraftServer server) {
		now = server.getTickCount();
		for (Hold h : new ArrayList<>(HOLDS.values())) {
			if (HOLDS.get(h.carrier.getUUID()) != h) continue;
			ServerPlayer p = h.carrier;
			Entity b = h.body;
			if (b.isRemoved() || b.getVehicle() != p || b instanceof LivingEntity l && !l.isAlive()) {
				// somebody else took it (a teleport, a kill): only tidy up, it is where it should be
				detach(h);
				if (b instanceof Mob m) thaw(m);
				if (h.load != null && !b.isRemoved()) h.load.onPut(p, b.position(), false);
				continue;
			}
			if (p.isRemoved() || !p.isAlive() || p.hasDisconnected() || p.isSpectator() || p.isPassenger() || p.isSleeping() || p.isFallFlying()
					|| !Moves.emptyHand(p) || Fighter.of(p).downed || p.isInWater() && p.isSwimming()
					|| b instanceof ServerPlayer o && (Aura.inArena(p) || Aura.inDuel(p) || Aura.inDuel(o))) {
				drop(p, false);
				continue;
			}
			if (h.load != null) {
				h.load.tickCarried(p);
				if (HOLDS.get(p.getUUID()) != h) continue;
				// it turns with whoever carries it
				if (Math.abs(Mth.wrapDegrees(b.getYRot() - p.getYRot())) > 1) b.setYRot(p.getYRot());
			}
			float was = h.weight;
			weigh(h);
			if (h.weight != was) send(h, null);
			if (h.weight > AuraConfig.CARRY_SPRINT_WEIGHT && p.isSprinting()) p.setSprinting(false);
			walled(h);
			if (now % 20 == 0) h.hurt = Math.max(0, h.hurt - 0.5f);
			if (now % 5 == 0 && fits(b, p.position())) h.fit = p.position();
			ceiling(h);
			Fighter f = Fighter.of(p);
			if (f.slam) {
				slamTick(h, f);
				if (HOLDS.get(p.getUUID()) != h) continue;
			}
			if (b instanceof Mob m && h.load == null && !h.sleeper && m instanceof Enemy && m.getPersistentData().getCompound(MIND).getBoolean("ai")) {
				long left = h.since + AuraConfig.CARRY_MOB_SECONDS * 20L - now;
				if (left <= 40 && left % 10 == 0) {
					CompoundTag t = new CompoundTag();
					t.putInt("id", m.getId());
					Net.sendTracking(m, "wriggle", t);
					Sounds.wriggle(p.serverLevel(), m.position(), (int) (4 - left / 10));
				}
				if (left <= 0) escape(h);
			}
		}
		for (Flight f : new ArrayList<>(FLIGHTS)) if (FLIGHTS.contains(f)) fly(f);
	}

	/** Under a low ceiling the load comes down in front of the chest. */
	private static void ceiling(Hold h) {
		ServerPlayer p = h.carrier;
		AABB over = new AABB(p.getX() - 0.3, p.getY() + 1.85, p.getZ() - 0.3, p.getX() + 0.3, p.getY() + 2.45, p.getZ() + 0.3);
		boolean blocked = !p.level().noBlockCollision(p, over);
		if (blocked == h.low) {
			h.lowFor = 0;
			return;
		}
		// down at once, up again after a moment, so beams don't make it bob
		if (!blocked && ++h.lowFor < 12) return;
		h.low = blocked;
		h.lowFor = 0;
		Seat.set(h.body, blocked);
		send(h, null);
	}

	/** Tells everybody around (or only {@code to}) who holds what. */
	static void send(Hold h, @Nullable ServerPlayer to) {
		CompoundTag t = new CompoundTag();
		t.putInt("id", h.carrier.getId());
		t.putInt("b", h.body.getId());
		t.putFloat("w", h.weight);
		t.putBoolean("low", h.low);
		t.putBoolean("load", h.load != null);
		t.putFloat("min", AuraConfig.CARRY_THROW_MIN * throwFactor(h.heaviest));
		t.putFloat("max", AuraConfig.CARRY_THROW_MAX * throwFactor(h.heaviest));
		t.putFloat("up", throwLift(h.heaviest));
		t.putFloat("g", AuraConfig.CARRY_GRAVITY);
		t.putFloat("d", AuraConfig.CARRY_DRAG);
		t.putInt("ct", AuraConfig.CARRY_CHARGE_TICKS);
		if (to != null) Net.send(to, "hold", t);
		else Net.sendTracking(h.carrier, "hold", t);
	}

	static void clear() {
		for (Hold h : new ArrayList<>(HOLDS.values())) drop(h.carrier, false);
		for (Flight f : new ArrayList<>(FLIGHTS)) land(f, null, 0);
		HOLDS.clear();
		FLIGHTS.clear();
	}

	// ---- a crash while somebody holds a mob: a rider of a player is saved nowhere, so we keep a copy ourselves

	/** Called when players are saved (autosave): copies of all mobs in arms, replacing the last ones. */
	static void backUp(MinecraftServer server) {
		CompoundTag world = Store.world(server);
		CompoundTag all = new CompoundTag();
		for (Hold h : HOLDS.values()) {
			if (h.load != null || !(h.body instanceof Mob m)) continue;
			CompoundTag nbt = new CompoundTag();
			if (!m.saveAsPassenger(nbt)) continue;
			CompoundTag one = new CompoundTag();
			one.put("nbt", nbt);
			one.putString("dim", h.carrier.level().dimension().location().toString());
			one.putDouble("x", h.fit.x);
			one.putDouble("y", h.fit.y);
			one.putDouble("z", h.fit.z);
			all.put(m.getUUID().toString(), one);
		}
		if (all.isEmpty()) world.remove("held");
		else world.put("held", all);
	}

	/** After a crash: the mobs that were in somebody's arms at the last save stand where they were held. */
	static void restore(MinecraftServer server) {
		CompoundTag world = Store.world(server);
		if (!world.contains("held")) return;
		CompoundTag all = world.getCompound("held").copy();
		world.remove("held");
		for (String key : all.getAllKeys()) {
			CompoundTag one = all.getCompound(key);
			ResourceLocation dim = ResourceLocation.tryParse(one.getString("dim"));
			ServerLevel level = dim == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, dim));
			if (level == null) continue;
			double x = one.getDouble("x"), y = one.getDouble("y"), z = one.getDouble("z");
			level.getChunk(Mth.floor(x) >> 4, Mth.floor(z) >> 4);
			Entity e = EntityType.loadEntityRecursive(one.getCompound("nbt"), level, it -> {
				it.moveTo(x, y, z, it.getYRot(), 0);
				return it;
			});
			boolean ok = e != null && level.tryAddFreshEntityWithPassengers(e);
			ClassesAddon.LOG.info("[classes] a mob that was carried when the server went down is back at {} {} {}: {}", (int) x, (int) y, (int) z, ok);
		}
	}
}
