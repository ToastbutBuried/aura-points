package com.toast.aurapoints.client;

import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.ability.Gravity;
import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.network.ClientAuraState;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.ClientTickEvent;
import com.toast.aurapoints.shim.neoforge.client.event.MovementInputUpdateEvent;
import com.toast.aurapoints.shim.neoforge.client.event.ViewportEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * CLIENT ONLY. Your own body under the Gravity aura: the client always moves its own player, the server only says what runs and for how long.
 * Everything here is an ordinary velocity set right before the player ticks, so walls, floors and doors stop you as always and nothing can
 * leave you inside a block or without gravity: as soon as nothing runs any more, the game's own movement goes on from there.
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class GravityMove {

	private GravityMove() {
	}

	/** Less than this share of the way in one tick = there is something in the way. Sliding along a floor or a wall is more. */
	private static final double BLOCKED = 0.35;

	private static Vec3 way;
	private static int shiftBorn, shiftEnd = -1, hangEnd = -1, hangBorn;
	/** You ended this one yourself (a wall, the key): the server's repeats of it don't start it again. */
	private static boolean ended;

	private static Vec3 anchor;
	private static int anchorEnd = -1;

	private static int jumps, walkEnd = -1;
	private static boolean hop, wantsJump;
	private static double lift;

	private static Vec3 moon, e1, e2;
	private static int flyBorn, flyTicks, flyEnd = -1, stuck;
	private static double flyFrom, flyTurn, flyNear;

	private static Vec3 before;

	private static int clock() {
		return GravityFx.clock;
	}

	static void clear() {
		shiftEnd = hangEnd = anchorEnd = walkEnd = flyEnd = -1;
		way = anchor = before = null;
		ended = hop = wantsJump = false;
		jumps = 0;
	}

	private static LocalPlayer me() {
		return Minecraft.getInstance().player;
	}

	// ---------------------------------------------------------------
	// What the server says
	// ---------------------------------------------------------------

	static void shift(int left, int total, Vec3 to) {
		if (left <= 0) {
			if (shifting()) release(0.5);
			ended = false;
			return;
		}
		boolean fresh = total - left < 5;
		if (ended && !fresh) return;
		if (fresh || !shifting()) {
			ended = false;
			hop = false;
			shiftBorn = clock() - (total - left);
			hangEnd = -1;
			// off the ground, or the floor would be the first thing you fall against
			LocalPlayer me = me();
			if (me != null && me.onGround() && to.y > -0.2 && to.y < 0.2) lift = 0.12;
		}
		way = to;
		shiftEnd = clock() + left;
	}

	private static boolean shifting() {
		return shiftEnd > clock();
	}

	/** You hang there. */
	static void hang(int ticks) {
		shiftEnd = -1;
		ended = true;
		// (you may have stopped yourself already, the server's word comes later)
		if (hangEnd > clock()) return;
		hangBorn = clock();
		hangEnd = clock() + Math.min(ticks, 40);
	}

	/** You fell against somebody. */
	static void hit() {
		if (!shifting()) return;
		ended = true;
		release(0);
	}

	static void anchor(int left, Vec3 at) {
		if (left <= 0) {
			anchorEnd = -1;
			anchor = null;
			return;
		}
		shiftEnd = hangEnd = flyEnd = -1;
		anchorEnd = clock() + left;
		// where you are, not where the server saw you last; only if it means a quite different spot
		LocalPlayer me = me();
		if (anchor == null && me != null) anchor = at == null || me.position().distanceToSqr(at) < 9 ? me.position() : at;
	}

	static void walk(int left, int ticks) {
		jumps = left;
		walkEnd = ticks <= 0 ? -1 : clock() + ticks;
	}

	static void flyby(Vec3 at, int ticks) {
		LocalPlayer me = me();
		if (me == null) return;
		shiftEnd = hangEnd = anchorEnd = -1;
		anchor = null;
		hop = false;
		moon = at;
		flyBorn = clock();
		flyTicks = Math.max(4, ticks);
		flyEnd = clock() + flyTicks;
		stuck = 0;
		Vec3 out = me.position().add(0, me.getBbHeight() * 0.5, 0).subtract(at);
		flyFrom = Math.max(1, out.length());
		flyNear = GravityFx.MOON_SIZE * 0.6 + 1.9;
		e1 = out.lengthSqr() < 0.01 ? new Vec3(1, 0, 0) : out.normalize();
		// the plane of the swing holds you, the moon and the way you look, and it ends with you flying just that way
		Vec3 look = me.getLookAngle(), side = look.subtract(e1.scale(look.dot(e1)));
		if (side.lengthSqr() < 0.02) side = e1.cross(new Vec3(0, 1, 0));
		if (side.lengthSqr() < 0.02) side = new Vec3(1, 0, 0);
		e2 = side.normalize();
		flyTurn = Math.PI * 2 + Math.atan2(-look.dot(e1), Math.max(0.05, look.dot(e2)));
	}

	/** The key of Shift went down: you stop at once, the server hears of it a moment later. (network/ClientKeyHandler) */
	public static void onKey(int slot, boolean down) {
		if (!down || !shifting() || me() == null || clock() - shiftBorn < 3) return;
		var slots = ClientAuraState.keySlots();
		if (slot < 0 || slot >= slots.size() || slots.get(slot) != Ability.SHIFT) return;
		hang(AuraConfig.GRAVITY_SHIFT_HANG_TICKS);
	}

	/** The press means "stop": falling, just stopped by this very press, or at anchor. */
	static boolean stoppable() {
		return shifting() || anchorEnd > clock() || hangEnd > clock() && clock() - hangBorn < 2;
	}

	private static void release(double keep) {
		shiftEnd = -1;
		LocalPlayer me = me();
		if (me == null || way == null) return;
		me.setDeltaMovement(keep <= 0 ? Vec3.ZERO : way.scale(Gravity.shiftSpeed(clock() - shiftBorn) * keep));
	}

	// ---------------------------------------------------------------
	// Every tick: before and after the player moves
	// ---------------------------------------------------------------

	private static boolean busy() {
		return shifting() || hangEnd > clock() || anchorEnd > clock() || flyEnd > clock();
	}

	/** Something else has your body: a horse, a bed, wings of your own in creative. */
	private static boolean free(LocalPlayer me) {
		return me.isAlive() && !me.isPassenger() && !me.isSpectator() && !me.isSleeping();
	}

	@SubscribeEvent
	public static void onBefore(ClientTickEvent.Pre event) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer me = mc.player;
		before = null;
		if (me == null || mc.level == null || mc.isPaused()) return;
		wantsJump = false;
		if (GravityReentry.holds()) {
			me.setDeltaMovement(Vec3.ZERO);
			me.fallDistance = 0;
			return;
		}
		if (!busy() && walkEnd <= clock() && !hop) return;
		if (!free(me)) {
			shiftEnd = hangEnd = flyEnd = -1;
			hop = false;
			return;
		}
		before = me.position();
		if (anchorEnd > clock()) me.setDeltaMovement(Vec3.ZERO);
		else if (flyEnd > clock()) {
			Vec3 v = swing(clock() - flyBorn + 1).subtract(before.add(0, me.getBbHeight() * 0.5, 0));
			// (from far away the first steps are long: never as far in a tick as a server takes for cheating)
			me.setDeltaMovement(v.length() > 6 ? v.normalize().scale(6) : v);
		}
		else if (shifting()) {
			Vec3 v = way.scale(Gravity.shiftSpeed(clock() - shiftBorn));
			me.setDeltaMovement(lift > 0 ? v.add(0, lift, 0) : v);
			lift = 0;
		} else if (hangEnd > clock()) me.setDeltaMovement(Vec3.ZERO);
		else {
			before = null;
			wantsJump = me.onGround() && jumps > 0 && walkEnd > clock();
			return;
		}
		if (me.getAbilities().flying) {
			me.getAbilities().flying = false;
			me.onUpdateAbilities();
		}
		me.fallDistance = 0;
	}

	/** Where the swing round the moon (it takes you in slowly, then faster) has you after {@code t} ticks (your middle). */
	private static Vec3 swing(int t) {
		double x = Math.min(1, t / (double) flyTicks), in = SpiritDraw.ease((float) (x * 2.2)), a = flyTurn * Math.pow(x, 1.5), r = Mth.lerp(in, flyFrom, flyNear);
		return moon.add(e1.scale(Math.cos(a) * r)).add(e2.scale(Math.sin(a) * r));
	}

	/** From GravityFx, after the player has moved. */
	static void after() {
		LocalPlayer me = me();
		if (me == null) return;
		if (before != null) {
			Vec3 moved = me.position().subtract(before);
			if (anchorEnd >= clock()) {
				if (anchor != null && me.position().distanceToSqr(anchor) > 1.0e-6 && me.position().distanceToSqr(anchor) < 1) me.setPos(anchor);
				me.setDeltaMovement(Vec3.ZERO);
			} else if (flyEnd >= clock()) {
				double want = swing(clock() - flyBorn).subtract(before.add(0, me.getBbHeight() * 0.5, 0)).length();
				stuck = moved.length() < want * BLOCKED ? stuck + 1 : 0;
				// at the end, or against a wall for two ticks: off you go
				if (clock() >= flyEnd || stuck >= 2) {
					flyEnd = -1;
					me.setDeltaMovement(me.getLookAngle().scale(AuraConfig.GRAVITY_FLYBY_SPEED));
				}
			} else if (shiftEnd >= clock()) {
				double want = Gravity.shiftSpeed(clock() - 1 - shiftBorn);
				if (moved.dot(way) < want * BLOCKED && clock() - shiftBorn > 1) {
					ended = true;
					release(0);
				} else if (clock() >= shiftEnd) release(0.5);
			} else me.setDeltaMovement(Vec3.ZERO);
			before = null;
			return;
		}
		moonwalk(me);
	}

	/** Jumps five blocks high and comes down slowly, steered as any jump. */
	private static void moonwalk(LocalPlayer me) {
		Vec3 v = me.getDeltaMovement();
		// the game's own pull downwards in one tick, and what is left of it on the moon
		double pull = me.getGravity(), soft = pull * AuraConfig.GRAVITY_WALK_GRAVITY;
		if (wantsJump && !me.onGround() && v.y > 0.2) {
			hop = true;
			me.setDeltaMovement(v.x, Math.sqrt(2 * soft * Math.max(0.5, AuraConfig.GRAVITY_WALK_HEIGHT - 0.7)), v.z);
			return;
		}
		if (!hop) return;
		if (me.onGround() || me.isInWater() || me.isInLava() || me.onClimbable() || me.isFallFlying() || me.getAbilities().flying || !free(me)) {
			hop = false;
			return;
		}
		// (v - pull) * 0.98 is what the game just did
		me.setDeltaMovement(v.x, Math.max(-0.42, v.y / 0.98 + pull - soft), v.z);
		me.fallDistance = 0;
	}

	@SubscribeEvent
	public static void onMovementInput(MovementInputUpdateEvent event) {
		if (!busy() && !GravityReentry.holds()) return;
		var in = event.getInput();
		in.forwardImpulse = in.leftImpulse = 0;
		in.up = in.down = in.left = in.right = in.jumping = false;
		// sneaking stays: it picks the sneak casts
	}

	/** A little wider the faster you fall. */
	private static float wide;
	private static long last;

	@SubscribeEvent
	public static void onFov(ViewportEvent.ComputeFov event) {
		if (!event.usedConfiguredFov()) return;
		long now = System.currentTimeMillis();
		float dt = Math.min(0.1f, (now - last) / 1000f), want = AuraClientConfig.calm() || !AuraClientConfig.FOV_KICK.get() ? 0
				: flyEnd > clock() ? 0.12f : shifting() ? 0.12f * (float) (Gravity.shiftSpeed(clock() - shiftBorn) / 1.4) : 0;
		last = now;
		wide += (want - wide) * Math.min(1, dt * (want > wide ? 6 : 10));
		if (wide > 0.002f) event.setFOV(event.getFOV() * (1 + wide));
	}
}
