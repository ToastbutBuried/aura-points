package com.toast.aurapoints.classes.client.moves;

import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.classes.client.ClientNet;
import com.toast.aurapoints.classes.core.Net;
import com.toast.aurapoints.classes.moves.Move;
import com.toast.aurapoints.classes.moves.Seat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * CLIENT ONLY. What every body around is doing: moves, guard, who carries whom, who flies, who sees stars. Fed by packets
 * (and by the own clicks at once, see {@link MovesInput}); read by the animation, the bodies' drawing, the camera and the HUD.
 */
@EventBusSubscriber(modid = ClassesAddon.ID, value = Dist.CLIENT)
public final class ClientMoves {
	private ClientMoves() {
	}

	/** One player or mob. Everything ending in O is last tick's value. */
	static final class Body {
		final int id;
		Move move = Move.NONE;
		/** Ticks into the move; it stands still for a moment when it hits (hit-stop). */
		float at, atO;
		int target = -1, stop;
		boolean guard, down, charge;
		float guardW, guardO, downW, downO, chargeW, chargeO, carryW, carryO, heldW, heldO, flyW, flyO, stunW, stunO, lowW, lowO;
		int arrows;

		// carrying
		int carries = -1;
		float weight, throwMin, throwMax, throwUp, gravity, drag;
		int chargeTicks = 16;
		boolean low, load;
		// carried
		int by = -1;
		int heldFor;
		/** Where it was when it was picked up, seen from the carrier, and which way it looked. */
		Vec3 liftFrom = Vec3.ZERO;
		float liftYaw;
		// flying
		boolean flying;
		int flyFor;
		Vec3 v = Vec3.ZERO;
		// free yourself
		int taps, tapsOf = 3;
		float wriggle, wriggleO, shake, shakeO;
		// stars
		int stun;
		boolean prone;
		float proneW, proneO;
		// Balance bar
		float balance, balanceShown;
		int balanceAge = 1000;
		// was hit: a jerk
		int hitFor = 1000;
		float hitYaw, hitPower;

		// the body follows what the player does: springs on speed, turns, jumps
		final Spring fwd = new Spring(0.22f, 0.62f), side = new Spring(0.22f, 0.62f), turn = new Spring(0.25f, 0.6f), rise = new Spring(0.28f, 0.55f), arms = new Spring(0.16f, 0.72f);

		Body(int id) {
			this.id = id;
		}

		boolean busy() {
			return move != Move.NONE;
		}

		void play(Move m, int target) {
			move = m;
			at = atO = 0;
			this.target = target;
			stop = 0;
			if (Poses.sword(m)) com.toast.aurapoints.classes.client.AuraClient.endIdle(id);
		}

		boolean idle() {
			return move == Move.NONE && !guard && !down && !charge && carries < 0 && by < 0 && !flying && stun <= 0 && balanceAge > 200 && hitFor > 20
					&& guardW + downW + chargeW + carryW + heldW + flyW + stunW + proneW <= 0.001f;
		}
	}

	/** A value that runs after its target and swings past it a little. */
	static final class Spring {
		final float pull, keep;
		float x, o, v;

		Spring(float pull, float keep) {
			this.pull = pull;
			this.keep = keep;
		}

		void to(float target) {
			o = x;
			v = (v + (target - x) * pull) * keep;
			x += v;
		}

		float at(float partial) {
			return Mth.lerp(partial, o, x);
		}
	}

	private static final Map<Integer, Body> ALL = new HashMap<>();
	private static int clock;

	// the own player
	static boolean on, wallKick, anyHands, hunted;
	static int loadHold = 5;
	static float sprintWeight = 0.5f;
	static float flyingSpeed = 1;
	static int flyingCooldown = 26, axeCooldown = 16;
	static String hint = "", hintName = "";
	static int hintId = -1, hintAge;
	/** Whose Balance bar is shown. */
	static int foe = -1;

	static int clock() {
		return clock;
	}

	@Nullable
	static Body get(int id) {
		return ALL.get(id);
	}

	// ---- for the classes (client/classes), which only see this class

	/** The own body is free for a class move: not carrying, held, down, flying or seeing stars. */
	public static boolean free() {
		Body b = me();
		LocalPlayer p = Minecraft.getInstance().player;
		return p != null && p.isAlive() && !p.isSpectator() && !p.isPassenger() && !p.isSleeping() && !p.isFallFlying() && b.carries < 0 && b.by < 0 && !b.flying && !b.down && b.stun <= 0;
	}

	/** Laid flat by us (tripped, carried, thrown): not where its hitbox says. */
	public static boolean lying(int id) {
		Body b = ALL.get(id);
		return b != null && (b.by >= 0 || b.flying || b.proneW > 0.2f);
	}

	/** Shows a class move on the own body at once; the server's word about it comes later and is skipped. */
	public static void show(Move m, int target) {
		me().play(m, target);
		MovesCamera.started(m);
	}

	/** Ticks this body has been doing this move, -1 = it is not. */
	public static float time(int id, Move m, float partial) {
		Body b = ALL.get(id);
		return b == null || b.move != m ? -1 : Mth.lerp(partial, b.atO, b.at);
	}

	static Body of(int id) {
		return ALL.computeIfAbsent(id, Body::new);
	}

	static Body me() {
		LocalPlayer p = Minecraft.getInstance().player;
		return of(p == null ? -99 : p.getId());
	}

	@Nullable
	static Entity entity(int id) {
		var level = Minecraft.getInstance().level;
		return level == null || id < 0 ? null : level.getEntity(id);
	}

	static {
		Net.onClient("me", t -> {
			boolean was = on;
			on = t.getBoolean("on");
			wallKick = t.getBoolean("wall");
			flyingSpeed = t.getFloat("fly");
			flyingCooldown = t.getInt("flycd");
			axeCooldown = t.getInt("axecd");
			anyHands = t.getBoolean("any");
			hunted = t.getBoolean("hunted");
			loadHold = t.getInt("hold");
			sprintWeight = t.getFloat("sprint");
			if (was && !on) hint = "";
		});
		Net.onClient("mv", ClientMoves::move);
		Net.onClient("state", t -> {
			Body b = of(t.getInt("id"));
			LocalPlayer p = Minecraft.getInstance().player;
			// the own guard and charge are known here first
			if (p == null || p.getId() != b.id) {
				b.guard = t.getBoolean("guard");
				b.charge = t.getBoolean("charge");
			} else if (!t.getBoolean("guard") && b.guard && b.guardW > 0.9f) {
				b.guard = false;
			}
			b.down = t.getBoolean("down");
			b.arrows = t.getInt("arrows");
		});
		Net.onClient("hold", ClientMoves::hold);
		Net.onClient("fly", ClientMoves::fly);
		Net.onClient("flat", t -> {
			LocalPlayer p = Minecraft.getInstance().player;
			if (p == null) return;
			if (t.getBoolean("flat")) p.setForcedPose(Pose.SWIMMING);
			else if (p.getForcedPose() == Pose.SWIMMING) p.setForcedPose(null);
		});
		Net.onClient("bal", t -> {
			Body b = of(t.getInt("id"));
			b.balance = t.getFloat("v");
			b.stun = t.getInt("st");
			b.prone = t.getBoolean("prone");
			b.balanceAge = 0;
			if (b.balance > 0 || b.stun > 0) foe = b.id;
		});
		Net.onClient("hit", ClientMoves::hit);
		Net.onClient("wriggle", t -> {
			Body b = of(t.getInt("id"));
			b.wriggle = 1;
			b.taps = t.getInt("n");
			b.tapsOf = Math.max(1, t.getInt("of"));
		});
		Net.onClient("shake", t -> of(t.getInt("id")).shake = 1);
		Net.onClient("hint", t -> {
			hint = t.getString("k");
			hintName = t.getString("n");
			hintId = t.getInt("id");
			hintAge = 0;
		});
		Net.onClient("bounce", t -> {
			LocalPlayer p = Minecraft.getInstance().player;
			if (p == null) return;
			// off their chest and back a step
			Vec3 v = Vec3.directionFromRotation(0, p.getYRot()).scale(-0.22);
			p.setDeltaMovement(v.x, 0.3, v.z);
			MovesCamera.kick(5, 0, 0);
		});
	}

	private static void move(CompoundTag t) {
		Body b = of(t.getInt("id"));
		Move m = Move.of(t.getInt("m"));
		int target = t.getInt("t");
		LocalPlayer p = Minecraft.getInstance().player;
		boolean own = p != null && p.getId() == b.id;
		if (own && !MovesInput.takes(b, m)) {
			b.target = target;
			return;
		}
		if (m == Move.BLOCK && b.busy() && b.move != Move.BLOCK) return;
		b.play(m, target);
		if (own) MovesCamera.started(m);
	}

	private static void hold(CompoundTag t) {
		Body c = of(t.getInt("id"));
		int body = t.getInt("b");
		Body was = null;
		if (c.carries >= 0 && c.carries != body) {
			Body old = was = of(c.carries);
			old.by = -1;
			Entity e = entity(c.carries);
			if (e != null) Seat.set(e, false);
		}
		boolean fresh = body >= 0 && c.carries != body;
		c.carries = body;
		if (body < 0) {
			c.charge = false;
			if (was != null) {
				// out of the arms: still lying, it gets up (or stays down) from there
				was.proneW = was.proneO = 1;
				was.heldW = was.heldO = 0;
			}
			MovesInput.letGo(c.id);
			return;
		}
		c.weight = t.getFloat("w");
		c.low = t.getBoolean("low");
		c.load = t.getBoolean("load");
		c.throwMin = t.getFloat("min");
		c.throwMax = t.getFloat("max");
		c.throwUp = t.getFloat("up");
		c.gravity = t.getFloat("g");
		c.drag = t.getFloat("d");
		c.chargeTicks = Math.max(1, t.getInt("ct"));
		Body b = of(body);
		b.by = c.id;
		b.flying = false;
		Entity e = entity(body), ce = entity(c.id);
		if (fresh) {
			b.heldFor = 0;
			b.taps = 0;
			b.stun = 0;
			if (e != null && ce != null) {
				b.liftFrom = e.position().subtract(ce.position());
				if (b.liftFrom.lengthSqr() > 25 || e.getVehicle() == ce) b.liftFrom = Vec3.directionFromRotation(0, ce.getYRot());
				b.liftYaw = e instanceof LivingEntity l ? l.yBodyRot : e.getYRot();
			}
		}
		if (e != null) Seat.set(e, c.low);
	}

	private static void fly(CompoundTag t) {
		Body b = of(t.getInt("id"));
		b.flying = !t.getBoolean("over");
		if (!b.flying) return;
		b.v = new Vec3(t.getDouble("x"), t.getDouble("y"), t.getDouble("z"));
		b.gravity = t.getFloat("g");
		b.drag = t.getFloat("d");
		b.flyFor = 0;
		b.by = -1;
		if (b.proneW > 0.5f) b.flyW = b.flyO = 1;
		b.proneW = b.proneO = 0;
		LocalPlayer p = Minecraft.getInstance().player;
		if (p != null && p.getId() == b.id) MovesInput.thrown(b);
	}

	private static void hit(CompoundTag t) {
		Body b = of(t.getInt("id")), by = of(t.getInt("by"));
		Move m = Move.of(t.getInt("m"));
		b.hitFor = 0;
		b.hitPower = m == Move.JAB ? 0.55f : m == Move.CROSS ? 0.8f : 1.2f;
		Entity e = entity(b.id), from = entity(by.id);
		if (e != null && from != null) b.hitYaw = (float) (Mth.atan2(e.getZ() - from.getZ(), e.getX() - from.getX()) * Mth.RAD_TO_DEG) - 90;
		// both stand still for a blink: that is what makes a hit heavy
		int stop = m == Move.JAB ? 1 : m == Move.CROSS ? 2 : 3;
		if (by.busy()) {
			// never frozen half way: the fist is there when it hits, however the packets came in
			by.at = Math.max(by.at, Poses.contact(by.move));
			by.stop = stop;
		}
		LocalPlayer p = Minecraft.getInstance().player;
		if (p != null && p.getId() == by.id) MovesCamera.landed(m);
		if (p != null && p.getId() == b.id) MovesCamera.struck(b.hitYaw - p.getYRot(), b.hitPower);
	}

	private static float to(float value, float target, float step) {
		return value < target ? Math.min(target, value + step) : Math.max(target, value - step);
	}

	@SubscribeEvent
	public static void onTick(ClientTickEvent.Post event) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.isPaused() || !mc.level.tickRateManager().runsNormally()) return;
		clock++;
		hintAge++;
		List<Integer> gone = null;
		for (Body b : new ArrayList<>(ALL.values())) {
			Entity e = mc.level.getEntity(b.id);
			tick(b, e);
			if (e == null && b.by < 0 && b.carries < 0 || b.idle()) (gone == null ? gone = new ArrayList<>() : gone).add(b.id);
		}
		if (gone != null) gone.forEach(ALL::remove);
	}

	private static void tick(Body b, @Nullable Entity e) {
		b.guardO = b.guardW;
		b.downO = b.downW;
		b.chargeO = b.chargeW;
		b.carryO = b.carryW;
		b.heldO = b.heldW;
		b.flyO = b.flyW;
		b.stunO = b.stunW;
		b.lowO = b.lowW;
		b.wriggleO = b.wriggle;
		b.shakeO = b.shake;
		b.shake = Math.max(0, b.shake - 0.12f);
		b.proneO = b.proneW;
		b.atO = b.at;
		if (b.move != Move.NONE) {
			if (b.stop > 0) b.stop--;
			else b.at++;
			boolean waits = b.move == Move.FLYING && e != null && !e.onGround() && b.at < 14 || b.move == Move.AXE && b.at < 40;
			if (b.at >= b.move.length && !waits) {
				b.move = Move.NONE;
				b.at = b.atO = 0;
			} else if (b.move == Move.FLYING && b.at > 3 && e != null && e.onGround()) {
				b.at = Math.max(b.at, 10);
			}
		}
		b.guardW = to(b.guardW, b.guard ? 1 : 0, b.guard ? 0.5f : 0.25f);
		b.downW = to(b.downW, b.down ? 1 : 0, 0.15f);
		b.chargeW = to(b.chargeW, b.charge && b.carries >= 0 ? 1 : 0, b.charge ? 1f / b.chargeTicks : 0.35f);
		b.carryW = to(b.carryW, b.carries >= 0 ? 1 : 0, b.carries >= 0 ? 0.2f : 0.34f);
		b.lowW = to(b.lowW, b.low && b.carries >= 0 ? 1 : 0, 0.2f);
		b.heldW = to(b.heldW, b.by >= 0 ? 1 : 0, 0.25f);
		b.flyW = to(b.flyW, b.flying ? 1 : 0, b.flying ? 0.34f : 0.2f);
		b.stunW = to(b.stunW, b.stun > 0 && !b.prone ? 1 : 0, 0.25f);
		b.proneW = to(b.proneW, b.stun > 4 && b.prone ? 1 : 0, b.stun > 4 ? 0.3f : 0.22f);
		b.wriggle = Math.max(0, b.wriggle - 0.07f);
		if (b.by >= 0) b.heldFor++;
		if (b.flying && ++b.flyFor > 140) b.flying = false;
		if (b.stun > 0) b.stun--;
		b.hitFor++;
		b.balanceAge++;
		if (b.balanceAge > 60 && b.stun <= 0) b.balance = Math.max(0, b.balance - 0.006f);
		b.balanceShown += ((b.stun > 0 ? 1 : b.balance) - b.balanceShown) * 0.45f;

		if (e instanceof LivingEntity l) {
			double yaw = Math.toRadians(l.yBodyRot);
			double dx = e.getX() - e.xo, dy = e.getY() - e.yo, dz = e.getZ() - e.zo;
			if (dx * dx + dy * dy + dz * dz > 9) dx = dy = dz = 0; // teleported
			float f = (float) (-Math.sin(yaw) * dx + Math.cos(yaw) * dz), s = (float) (-Math.cos(yaw) * dx - Math.sin(yaw) * dz);
			b.fwd.to(Mth.clamp(f, -1, 1));
			b.side.to(Mth.clamp(s, -1, 1));
			b.turn.to(Mth.clamp(Mth.wrapDegrees(l.yBodyRot - l.yBodyRotO) / 20f, -1.5f, 1.5f));
			b.rise.to(Mth.clamp((float) dy, -1.2f, 1.2f));
			b.arms.to(b.rise.x * 0.6f + b.fwd.x);
			// fists and feet go where the head looks: the whole body turns there
			if (l instanceof Player && (b.busy() || b.guard)) l.yBodyRot += Mth.wrapDegrees(l.yHeadRot - l.yBodyRot) * (b.move == Move.TAKEDOWN ? 0.3f : 0.55f);
		}
		// the entity came back into sight after its packet: seat it now
		if (b.carries >= 0 && entity(b.carries) instanceof Entity c) {
			// loot is drawn where it is: through the own eyes it would hide the way, so there it floats a little higher
			boolean own = b.load && e == Minecraft.getInstance().player && Minecraft.getInstance().options.getCameraType().isFirstPerson();
			Seat.set(c, b.low ? Seat.LOW : own ? -0.4f : 0);
		}
	}

	@SubscribeEvent
	public static void onLeave(ClientPlayerNetworkEvent.LoggingOut event) {
		ALL.clear();
		Seat.clearClient();
		on = anyHands = hunted = false;
		hint = "";
		foe = -1;
		MovesInput.clear();
	}

	@SubscribeEvent
	public static void onJoin(ClientPlayerNetworkEvent.LoggingIn event) {
		ClientNet.send("mv", tag("hello"));
	}

	@SubscribeEvent
	public static void onClone(ClientPlayerNetworkEvent.Clone event) {
		// a new body after death or another dimension: ids change
		ALL.remove(event.getOldPlayer().getId());
		MovesInput.clear();
	}

	// ---- for the classes (client/classes): the little they need of the bodies

	/** A push of the view that springs back. */
	public static void kick(float pitch, float yaw, float roll) {
		MovesCamera.kick(pitch, yaw, roll);
	}

	/** Seeing stars right now. */
	public static boolean stunned(int id) {
		Body b = ALL.get(id);
		return b != null && b.stun > 0;
	}

	static CompoundTag tag(String action) {
		CompoundTag t = new CompoundTag();
		t.putString("a", action);
		return t;
	}
}
