package com.toast.aurapoints.client;

import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.ClientTickEvent;
import com.toast.aurapoints.shim.neoforge.client.event.MovementInputUpdateEvent;
import com.toast.aurapoints.shim.neoforge.client.event.RenderFrameEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;

/**
 * CLIENT ONLY. The Chronomancer's Rewind played back like a racing game's rewind (5.79.1, Toast: the old one stepped
 * tick by tick and felt cheap): this client keeps your own last seconds of movement - position, look, head and body
 * turn, every tick - and on the server's "rewind" (FxPacket.CHRONO) plays them backwards, smoothly every frame
 * (Catmull-Rom between the ticks), your camera turning exactly as you looked then.
 * <p>
 * The server no longer teleports you every tick: your client moves you along the path and the server follows your
 * movement packets (each tick lands exactly on a recorded spot, a place you really stood). On "rewound" the playback
 * stops where it is; the server only puts you on its own spot if you ended far from it. Mouse look is held meanwhile
 * (mixin/MouseHandlerMixin) and the movement keys do nothing.
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class RewindFx {

	private RewindFx() {
	}

	private record S(double x, double y, double z, float yRot, float xRot, float head, float body) {
	}

	/** 20 s of path: more than any Rewind can use (MAGE_CHRONO_REWIND_TICKS is a server setting). */
	private static final int KEEP = 400;
	/** A playback the server never ends (a lost packet) stops on its own after this many ticks. */
	private static final int TIMEOUT = 300;
	/** Your path, oldest first, one sample per client tick. */
	private static final ArrayList<S> PATH = new ArrayList<>();
	private static ClientLevel pathLevel;

	private static boolean playing;
	private static float speed = 2f;
	private static int ticks;
	private static int from;
	private static boolean gravityWasOff;

	/** True while your own Rewind plays (the mouse doesn't turn the camera). */
	public static boolean playing() {
		return playing;
	}

	/** From ChronoFx: the server started ({@code on}, at {@code speedX100} / 100 recorded ticks a tick) or ended your Rewind. */
	static void onPacket(boolean on, int speedX100) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer p = mc.player;
		if (p == null) return;
		if (!on) {
			stop(p);
			return;
		}
		if (playing || PATH.size() < 2) return;
		playing = true;
		speed = Math.max(0.25f, speedX100 / 100f);
		ticks = 0;
		from = PATH.size() - 1;
		gravityWasOff = p.isNoGravity();
		p.setNoGravity(true);
		p.setDeltaMovement(Vec3.ZERO);
	}

	private static void stop(LocalPlayer p) {
		if (!playing) return;
		playing = false;
		if (p != null) {
			p.setNoGravity(gravityWasOff);
			p.setDeltaMovement(Vec3.ZERO);
			p.resetFallDistance();
		}
		// what was walked back is gone (the server clears its path the same way)
		PATH.clear();
	}

	/** Index into PATH (fractional) {@code t} ticks into the playback. */
	private static float index(float t) {
		return Math.max(0f, from - speed * t);
	}

	@SubscribeEvent
	public static void onClientTickPre(ClientTickEvent.Pre event) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer p = mc.player;
		if (p == null || mc.level == null) {
			playing = false;
			PATH.clear();
			pathLevel = null;
			return;
		}
		if (!playing || mc.isPaused()) return;
		if (!p.isAlive() || mc.level != pathLevel || ++ticks > TIMEOUT) {
			stop(p);
			return;
		}
		// the tick lands exactly on a recorded spot (speed is whole): that is the position this tick sends
		apply(p, index(ticks), true);
	}

	@SubscribeEvent
	public static void onClientTickPost(ClientTickEvent.Post event) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer p = mc.player;
		if (p == null || mc.level == null || mc.isPaused()) return;
		if (playing) {
			walk(p);
			return;
		}
		if (!p.isAlive() || p.isSpectator() || mc.level != pathLevel) {
			PATH.clear();
			pathLevel = mc.level;
			if (!p.isAlive() || p.isSpectator()) return;
		}
		S last = PATH.isEmpty() ? null : PATH.get(PATH.size() - 1);
		// a teleport starts a new path (as on the server)
		if (last != null && p.distanceToSqr(last.x, last.y, last.z) > 8 * 8) PATH.clear();
		PATH.add(new S(p.getX(), p.getY(), p.getZ(), p.getYRot(), p.getXRot(), p.getYHeadRot(), p.yBodyRot));
		if (PATH.size() > KEEP) PATH.subList(0, PATH.size() - KEEP).clear();
	}

	@SubscribeEvent
	public static void onRenderFrame(RenderFrameEvent.Pre event) {
		if (!playing) return;
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer p = mc.player;
		if (p == null || mc.isPaused()) return;
		float partial = event.getPartialTick().getGameTimeDeltaPartialTick(true);
		apply(p, index(ticks + partial), false);
	}

	@SubscribeEvent
	public static void onMovementInput(MovementInputUpdateEvent event) {
		if (!playing) return;
		var input = event.getInput();
		input.forwardImpulse = 0;
		input.leftImpulse = 0;
		input.up = input.down = input.left = input.right = false;
		input.jumping = false;
		input.shiftKeyDown = false;
	}

	/** Puts you at {@code idx} along the path: position, look, head and body, with no blending left for the renderer to do. */
	private static void apply(LocalPlayer p, float idx, boolean tick) {
		int n = PATH.size();
		if (n == 0) return;
		int i = Mth.clamp((int) Math.floor(idx), 0, n - 1);
		float f = Mth.clamp(idx - i, 0f, 1f);
		S a = PATH.get(Math.max(0, i - 1)), b = PATH.get(i), c = PATH.get(Math.min(n - 1, i + 1)), d = PATH.get(Math.min(n - 1, i + 2));
		double x = catmull(f, a.x, b.x, c.x, d.x), y = catmull(f, a.y, b.y, c.y, d.y), z = catmull(f, a.z, b.z, c.z, d.z);
		// never below the lower of the two spots (the curve can dip a hair into the floor on a landing)
		y = Math.max(y, Math.min(b.y, c.y));
		float yRot = Mth.lerp(f, b.yRot, c.yRot), xRot = Mth.lerp(f, b.xRot, c.xRot);
		float head = Mth.lerp(f, b.head, c.head), body = Mth.lerp(f, b.body, c.body);
		p.setPos(x, y, z);
		p.xo = p.xOld = x;
		p.yo = p.yOld = y;
		p.zo = p.zOld = z;
		p.setYRot(yRot);
		p.setXRot(xRot);
		p.yRotO = yRot;
		p.xRotO = xRot;
		p.setYHeadRot(head);
		p.yHeadRotO = head;
		p.yBodyRot = body;
		p.yBodyRotO = body;
		if (tick) {
			p.setDeltaMovement(Vec3.ZERO);
			p.resetFallDistance();
		}
	}

	/** After the tick: the legs walk as you move back (the tick itself saw no movement: you are placed, not moved). */
	private static void walk(LocalPlayer p) {
		int n = PATH.size();
		if (n == 0) return;
		S now = PATH.get(Mth.clamp((int) Math.floor(index(ticks)), 0, n - 1)), was = PATH.get(Mth.clamp((int) Math.floor(index(ticks - 1)), 0, n - 1));
		float moved = (float) Math.sqrt((now.x - was.x) * (now.x - was.x) + (now.z - was.z) * (now.z - was.z));
		p.walkAnimation.update(Math.min(moved * 4f / Math.max(1f, speed), 1f), 0.4f);
	}

	private static double catmull(float t, double p0, double p1, double p2, double p3) {
		double t2 = t * t, t3 = t2 * t;
		return 0.5 * (2 * p1 + (-p0 + p2) * t + (2 * p0 - 5 * p1 + 4 * p2 - p3) * t2 + (-p0 + 3 * p1 - 3 * p2 + p3) * t3);
	}
}
