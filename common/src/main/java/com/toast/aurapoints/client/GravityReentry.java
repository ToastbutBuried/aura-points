package com.toast.aurapoints.client;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.toast.aurapoints.ability.AuraSounds;
import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.network.AbilityKeyPacket;
import com.toast.aurapoints.network.ClientKeyHandler;
import com.toast.aurapoints.network.RiftInputPacket;
import com.toast.aurapoints.shim.ClientPlatform;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.InputEvent;
import com.toast.aurapoints.shim.neoforge.client.event.RenderPlayerEvent;
import com.toast.aurapoints.shim.neoforge.network.PacketDistributor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;

/**
 * CLIENT ONLY. Gravity's Ultimate: somebody shoots up and is gone, a shadow is steered over the ground, the meteor breaks the atmosphere and hits.
 * For the caster also the camera above the fight ({@link #pose}, mixin/CameraMixin) and the steering. Everything about the camera hangs on one
 * {@link Drop}: when that is gone (impact, over, death, another world, or the server went quiet), the game's own camera is back.
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class GravityReentry {

	private GravityReentry() {
	}

	private static final class Drop {
		Vec3 from;
		int born = GravityFx.clock, rises = 10, live;
		SpiritDraw.Figure figure;
		/** The shadow: where the caster has it (own) or where it is locked. */
		Vec3 spot, spotO;
		int aimEnd = -1, aimTotal = 1;
		/** Locked: the meteor comes. */
		int fall = -1, ticks = 32, hit = -1;
		double radius = 6, high = 48;
		Vec3 slant = Vec3.ZERO;
		/** The ground under the shadow, a height for each block column round {@link #groundAt}; NaN = nothing there. */
		final float[] ground = new float[SPAN * SPAN];
		BlockPos groundAt;

		boolean falling() {
			return fall >= 0 && hit < 0;
		}
	}

	private static final int SPAN = 17;
	private static final Map<Integer, Drop> DROPS = new HashMap<>();

	static void clear() {
		DROPS.clear();
		view = null;
	}

	static boolean idle() {
		return DROPS.isEmpty();
	}

	/** They are up there: nothing of their body is here. */
	static boolean away(int id) {
		if (DROPS.isEmpty()) return false;
		Drop d = DROPS.get(id);
		return d != null && d.hit < 0;
	}

	private static Drop own() {
		LocalPlayer me = Minecraft.getInstance().player;
		return DROPS.isEmpty() || me == null ? null : DROPS.get(me.getId());
	}

	/** You are up there: no steps, no hands. */
	public static boolean holds() {
		Drop d = own();
		return d != null && d.hit < 0;
	}

	/** ItemInHandRendererMixin. */
	public static boolean noHands() {
		return view != null;
	}

	/** {ticks left, of how many} while you may still steer, or null. */
	static float[] aiming(float partial) {
		Drop d = own();
		return d == null || d.fall >= 0 || d.aimEnd < 0 ? null : new float[]{Math.max(0, d.aimEnd - GravityFx.clock - partial), d.aimTotal};
	}

	// ---------------------------------------------------------------
	// Packets
	// ---------------------------------------------------------------

	static void onPacket(int owner, String[] p) {
		int clock = GravityFx.clock;
		boolean mine = GravityFx.own(owner);
		Drop d = DROPS.get(owner);
		if (p[0].equals("up")) {
			d = new Drop();
			d.from = d.spot = d.spotO = SpiritFx.vec(p, 1);
			d.rises = Math.max(2, SpiritFx.whole(p, 4));
			d.live = clock + d.rises + 60;
			if (!mine && GravityFx.entity(owner) instanceof AbstractClientPlayer who) {
				d.figure = SpiritDraw.Figure.of(who);
				d.figure.put(d.from, who.getYRot(), -50);
			}
			DROPS.put(owner, d);
			GravityFx.wave(d.from, 3);
			SpiritDraw.ring(ParticleTypes.CLOUD, d.from.add(0, 0.15, 0), 18, 1.6, -0.16);
			if (mine) startView(d);
			return;
		}
		Vec3 at = SpiritFx.vec(p, 1);
		if (d == null) {
			// somebody who came near only now
			d = new Drop();
			d.from = d.spot = d.spotO = at;
			d.rises = 0;
			DROPS.put(owner, d);
			if (mine) startView(d);
		}
		switch (p[0]) {
			case "aim" -> {
				int left = SpiritFx.whole(p, 4);
				if (d.fall >= 0) return;
				if (d.aimEnd < 0) d.aimTotal = Math.max(1, left);
				d.aimEnd = clock + left;
				d.live = clock + left + 40;
				if (!mine) d.spot = at;
				else server(d, at);
			}
			case "fall" -> {
				d.spot = at;
				d.fall = clock;
				d.ticks = Math.max(8, SpiritFx.whole(p, 4));
				d.radius = Math.max(1, SpiritFx.num(p, 5));
				d.live = clock + d.ticks + 30;
				var level = Minecraft.getInstance().level;
				Vec3 low = at.add(0, 0.5, 0);
				var roof = level.clip(new ClipContext(low, at.add(0, SKY + 2, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, Minecraft.getInstance().player));
				d.high = roof.getType() == HitResult.Type.MISS ? SKY : Math.max(3, roof.getLocation().y - at.y - 1);
				// past the camera, never through it
				double a = mine && view != null ? Math.toRadians(view.yaw + 75) : (at.x * 0.7 + at.z * 1.3) % (Math.PI * 2);
				d.slant = new Vec3(-Math.sin(a), 0, Math.cos(a)).scale(d.high >= SKY ? 0.3 : 0.05);
				level.playLocalSound(at.x, at.y, at.z, AuraSounds.GRAVITY_ATMOSPHERE.value(), SoundSource.PLAYERS, 3, 1, false);
				if (mine || near(at, 40)) CameraFx.add(breaks(d), 0.25f, 0.02f);
			}
			case "impact" -> {
				if (d.fall < 0) {
					d.fall = clock - d.ticks;
					d.slant = Vec3.ZERO;
				}
				d.spot = d.spotO = at;
				d.radius = Math.max(1, SpiritFx.num(p, 4));
				d.hit = clock;
				d.live = clock + CRATER;
				impact(d, mine);
				if (mine) endView();
			}
			default -> {
			}
		}
	}

	/** Nothing runs any more. What has hit already is drawn to its end. */
	static void over(int owner) {
		Drop d = DROPS.get(owner);
		if (d != null && d.hit < 0) DROPS.remove(owner);
		if (GravityFx.own(owner)) endView();
	}

	private static double distance(Vec3 at) {
		return Math.sqrt(Minecraft.getInstance().player.position().distanceToSqr(at));
	}

	private static boolean near(Vec3 at, double far) {
		return distance(at) < far;
	}

	/** The tick it hits the air. */
	private static int breaks(Drop d) {
		return Math.round(13 * d.ticks / 32f);
	}

	private static void impact(Drop d, boolean mine) {
		double far = distance(d.spot);
		if (mine || far <= d.radius) CameraFx.add(1, 0.7f, 0.04f);
		else if (far < 32) CameraFx.add(1, (float) (0.45 * (1 - far / 32)), 0);
		GravityFx.wave(d.spot, d.radius);
		GravityRoll.debris(d.spot, d.radius * 0.5, 16);
		BlockState s = GravityFx.under(d.spot);
		SpiritDraw.ring(ParticleTypes.CLOUD, d.spot.add(0, 0.3, 0), 30, 1.5, 0.42);
		SpiritDraw.ring(ParticleTypes.CAMPFIRE_COSY_SMOKE, d.spot.add(0, 0.4, 0), 14, 1.4, 0.09);
		SpiritDraw.burst(GravityFx.DUST, d.spot.add(0, 0.6, 0), 24, 1, 0.4);
		if (s.isAir()) return;
		var dirt = new BlockParticleOption(ParticleTypes.BLOCK, s);
		for (int i = 0; i < 70; i++) {
			double a = i * 2.4, r = 0.6 + 3 * Math.sqrt(i / 70.0);
			SpiritDraw.mote(dirt, d.spot.x + Math.cos(a) * r, d.spot.y + 0.2, d.spot.z + Math.sin(a) * r, Math.cos(a) * 3, 6, Math.sin(a) * 3);
		}
	}

	// ---------------------------------------------------------------
	// Every tick
	// ---------------------------------------------------------------

	/** How long the crater glows. */
	private static final int CRATER = 60;

	static void tick() {
		if (view != null || !DROPS.isEmpty()) tickView();
		if (DROPS.isEmpty()) return;
		int clock = GravityFx.clock;
		DROPS.entrySet().removeIf(en -> {
			Drop d = en.getValue();
			boolean mine = GravityFx.own(en.getKey());
			if (clock < d.live && !(mine && !Minecraft.getInstance().player.isAlive())) return false;
			if (mine) endView();
			return true;
		});
		for (Drop d : DROPS.values()) {
			int age = clock - d.born;
			if (d.hit < 0 && d.fall < 0 && age < d.rises) for (int i = 0; i < 4; i++) {
				Vec3 at = d.from.add((world().random.nextDouble() - 0.5) * 0.8, rise(d, age) - i, (world().random.nextDouble() - 0.5) * 0.8);
				SpiritDraw.mote(i % 2 == 0 ? GravityFx.DUST : ParticleTypes.CLOUD, at.x, at.y, at.z, 0, 0.1, 0);
			}
			// up there, for the caster only
			View v = view;
			if (v != null && v.back < 0 && d.fall < 0 && d == own()) SpiritSounds.loop(v, AuraSounds.GRAVITY_ORBIT_LOOP.value(), 0.7f, 6, 8, () -> view == v && v.back < 0 && d.fall < 0 ? v.at : null, null);
			if (!d.falling()) continue;
			int t = clock - d.fall;
			int crack = breaks(d);
			if (t % 4 == 0 && t > crack && near(d.spot, 24)) CameraFx.add(0, 0.05f + 0.13f * Math.min(1, t / (float) d.ticks), 0);
			if (t == crack) {
				Vec3 at = meteor(d, t);
				for (int i = 0; i < 40; i++) {
					double a = Math.PI * 2 * i / 40;
					if (world().random.nextFloat() < AuraClientConfig.effectKeep()) world().addAlwaysVisibleParticle(ParticleTypes.CLOUD, true, at.x + Math.cos(a) * 3, at.y, at.z + Math.sin(a) * 3, Math.cos(a) * 0.9, 0, Math.sin(a) * 0.9);
				}
			}
			if (t > crack) {
				float x = Mth.clamp((t - crack) / (float) (d.ticks - crack), 0, 1);
				SpiritSounds.loop(d, AuraSounds.GRAVITY_FALL_LOOP.value(), 3, 1, 1, () -> d.falling() && DROPS.containsValue(d) ? meteor(d, GravityFx.clock - d.fall) : null, null, () -> {
					float now = Mth.clamp((GravityFx.clock - d.fall - crack) / (float) (d.ticks - crack), 0, 1);
					return new float[]{0.3f + 0.7f * now, 1.1f - 0.25f * now};
				});
				Vec3 at = meteor(d, t);
				Vec3 was = meteor(d, t - 1);
				for (int i = 0; i < 4 && x < 0.98f; i++) if (world().random.nextFloat() < AuraClientConfig.effectKeep()) {
					Vec3 p = was.lerp(at, i / 4.0);
					world().addAlwaysVisibleParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, p.x + world().random.nextGaussian() * 0.4, p.y + low(d) * 1.6, p.z + world().random.nextGaussian() * 0.4, 0, 0.02, 0);
				}
				// the wind of it, on the ground
				if (x > 0.45f && t % 2 == 0) SpiritDraw.ring(ParticleTypes.CLOUD, d.spot.add(0, 0.15, 0), 7, d.radius * 0.4, 0.2 * x);
			}
		}
	}

	private static net.minecraft.client.multiplayer.ClientLevel world() {
		return Minecraft.getInstance().level;
	}

	private static double rise(Drop d, float age) {
		float u = Mth.clamp(age / d.rises, 0, 1);
		return 1 + 64 * u * u * u + 4 * u;
	}

	// ---------------------------------------------------------------
	// The caster's camera
	// ---------------------------------------------------------------

	private static final class View {
		Vec3 at, atO, home;
		float yaw, yawO, pitch, pitchO, homePitch;
		/** The mouse looks round slowly: how fast it turns now, and how far the look is tipped up or down from the shadow. */
		float turn, tip, tipO, tipping;
		int born = GravityFx.clock, back = -1;
		int sentX, sentZ, sentAt, still;
		boolean attack = true, dropped;
		double top;
	}

	private static View view;
	/** How far the shadow may go, the server's number (it comes right before the start). */
	private static double range = AuraConfig.GRAVITY_REENTRY_RANGE;
	private static final int HOME = 6;
	/** Degrees a tick the look may turn (60 a second), and how far it may tip away from the shadow. */
	private static final float TURN = 3, TIP = 22;

	private static void startView(Drop d) {
		LocalPlayer me = Minecraft.getInstance().player;
		view = new View();
		view.at = view.atO = view.home = me.getEyePosition();
		view.yaw = view.yawO = me.getYRot();
		view.pitch = view.pitchO = view.homePitch = me.getXRot();
		Vec3 low = d.from.add(0, me.getBbHeight() * 0.9, 0);
		view.top = d.from.y + Math.max(4, AuraConfig.GRAVITY_REENTRY_HEIGHT);
		var roof = clip(low, new Vec3(low.x, view.top, low.z), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE);
		if (roof.getType() != HitResult.Type.MISS) view.top = Math.max(low.y, roof.getLocation().y - 0.3);
	}

	/** Down again. It flies home if that is short and free, else it is simply there. */
	private static void endView() {
		LocalPlayer me = Minecraft.getInstance().player;
		if (view == null || view.back >= 0) return;
		if (me == null || !me.isAlive() || AuraClientConfig.calm()) view = null;
		else view.back = GravityFx.clock;
	}

	/** FxPacket.GRAVITY range. */
	static void range(double blocks) {
		range = Math.max(0, blocks);
	}

	private static HitResult clip(Vec3 a, Vec3 b) {
		return clip(a, b, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE);
	}

	private static BlockHitResult clip(Vec3 a, Vec3 b, ClipContext.Block blocks, ClipContext.Fluid fluids) {
		return world().clip(new ClipContext(a, b, blocks, fluids, Minecraft.getInstance().player));
	}

	/** Where the camera belongs over this spot: as high as the option says, lower under a roof or a tree, always with a free look at the ground. */
	private static Vec3 above(Vec3 spot, float yaw) {
		Vec3 low = spot.add(0, 0.6, 0);
		double most = AuraConfig.GRAVITY_REENTRY_HEIGHT;
		HitResult up = clip(low, low.add(0, most, 0));
		double high = up.getType() == HitResult.Type.MISS ? most : Math.max(1.2, up.getLocation().y - low.y - 0.4);
		// under a low roof more from the side, so there is something to see
		double back = high > 12 ? high * 0.36 : 4 + high * 0.03;
		Vec3 way = Vec3.directionFromRotation(0, yaw).scale(-1), best = null;
		double sees = -1;
		// behind if there is room, else to a side
		for (int turn : new int[]{0, 50, -50, 110, -110, 180}) {
			Vec3 to = low.add(way.yRot((float) Math.toRadians(turn)).scale(back)).add(0, high, 0);
			HitResult hit = clip(low, to);
			Vec3 at = hit.getType() == HitResult.Type.MISS ? to : low.add(hit.getLocation().subtract(low).scale(0.9));
			double free = at.distanceTo(low) - Math.abs(turn) * 0.004;
			if (free > sees + 0.5) {
				sees = free;
				best = at;
			}
			if (hit.getType() == HitResult.Type.MISS) break;
		}
		return best;
	}

	/** From the side, with the sky over the spot free as well; null = there is no room for that. */
	private static Vec3 beside(Drop d, float yaw) {
		if (d.high < SKY) return null;
		Vec3 low = d.spot.add(0, 0.6, 0), sky = d.spot.add(d.slant.x * 34, 34, d.slant.z * 34), way = Vec3.directionFromRotation(0, yaw).scale(-26);
		for (int turn : new int[]{0, 35, -35}) {
			Vec3 to = low.add(way.yRot((float) Math.toRadians(turn))).add(0, 16, 0);
			if (clip(low, to).getType() == HitResult.Type.MISS && clip(sky, to).getType() == HitResult.Type.MISS) return to;
		}
		return null;
	}

	/** The way it looks to have the spot a little under the middle. */
	private static float down(Vec3 at, Vec3 spot) {
		Vec3 to = spot.subtract(at);
		return (float) Mth.clamp(Math.toDegrees(Math.atan2(-to.y, Math.max(0.01, to.horizontalDistance()))), -10, 89);
	}

	private static float yawTo(Vec3 at, Vec3 spot, float usual) {
		Vec3 to = spot.subtract(at);
		return to.horizontalDistance() < 0.3 ? usual : (float) Math.toDegrees(Math.atan2(-to.x, to.z));
	}

	private static void tickView() {
		View v = view;
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer me = mc.player;
		if (v == null) return;
		if (me == null || !me.isAlive()) {
			view = null;
			return;
		}
		v.atO = v.at;
		v.pitchO = v.pitch;
		v.yawO = v.yaw;
		v.tipO = v.tip;
		if (v.back >= 0) {
			if (GravityFx.clock - v.back >= HOME || v.at.distanceToSqr(me.getEyePosition()) > 48 * 48) view = null;
			return;
		}
		Drop d = own();
		if (d == null || d.hit >= 0) {
			endView();
			return;
		}
		int age = GravityFx.clock - v.born;
		d.spotO = d.spot;
		if (d.fall < 0) steer(mc, me, v, d, age);
		else v.tip *= 0.8f;
		Vec3 to = above(d.spot, v.yaw), at = d.spot, side = d.fall >= 0 && !AuraClientConfig.calm() ? beside(d, v.yaw) : null;
		if (side != null) {
			// locked: back and down, to see the sky it comes from and the ground it hits
			to = side;
			at = d.spot.add(0, 13, 0);
		}
		float pitch = down(to, at);
		if (age <= d.rises) {
			float x = SpiritDraw.ease(age / (float) Math.max(1, d.rises));
			v.at = v.home.lerp(to, x);
			v.pitch = Mth.lerp(x, v.homePitch, pitch);
		} else {
			v.at = v.at.lerp(to, side != null ? 0.2 : 0.3);
			// something got between it and the ground on the way there
			if (clip(d.spot.add(0, 0.6, 0), v.at).getType() != HitResult.Type.MISS) v.at = to;
			v.pitch = Mth.lerp(side != null ? 0.25f : 1, v.pitch, down(v.at, at));
		}
	}

	private static void steer(Minecraft mc, LocalPlayer me, View v, Drop d, int age) {
		double ahead = 0, right = 0;
		if (mc.screen == null) {
			var o = mc.options;
			ahead = (o.keyUp.isDown() ? 1 : 0) - (o.keyDown.isDown() ? 1 : 0);
			right = (o.keyRight.isDown() ? 1 : 0) - (o.keyLeft.isDown() ? 1 : 0);
			double l = Math.hypot(ahead, right), pace = o.keySprint.isDown() ? 0.85 : 0.6;
			if (l > 0) {
				ahead *= pace / l;
				right *= pace / l;
			}
		}
		// the mouse looks round, but slowly: seeing everything at once from up there would be too much
		if (age > 1) {
			v.turn = Mth.lerp(0.4f, v.turn, Mth.clamp(Mth.wrapDegrees(me.getYRot() - v.yaw) * 0.35f, -TURN, TURN));
			v.tipping = Mth.lerp(0.4f, v.tipping, Mth.clamp((me.getXRot() - v.homePitch) * 0.35f, -TURN * 0.7f, TURN * 0.7f));
			if (Math.abs(v.turn) < 0.02f) v.turn = 0;
			if (Math.abs(v.tipping) < 0.02f) v.tipping = 0;
			v.yaw += v.turn;
			v.tip = Mth.clamp(v.tip + v.tipping, -TIP, TIP);
		}
		me.setYRot(v.yaw);
		me.setXRot(v.homePitch);
		me.yRotO = v.yaw;
		me.xRotO = v.homePitch;
		if (age < d.rises) return;
		Vec3 way = Vec3.directionFromRotation(0, v.yaw), side = new Vec3(-way.z, 0, way.x), step = way.scale(ahead).add(side.scale(right));
		if (step.lengthSqr() > 1.0e-6) {
			v.still = 0;
			Vec3 to = walk(v, d, step.x, step.z);
			if (to == null) to = walk(v, d, step.x, 0);
			if (to == null) to = walk(v, d, 0, step.z);
			if (to != null) d.spot = to;
		} else v.still++;
		int x = (int) Math.round((d.spot.x - d.from.x) * 16), z = (int) Math.round((d.spot.z - d.from.z) * 16);
		if ((x != v.sentX || z != v.sentZ) && GravityFx.clock - v.sentAt >= 2) {
			v.sentX = x;
			v.sentZ = z;
			v.sentAt = GravityFx.clock;
			PacketDistributor.sendToServer(new RiftInputPacket(RiftInputPacket.GRAVITY_AIM, x, z));
		}
		boolean attack = mc.screen == null && (mc.options.keyAttack.isDown() || ClientPlatform.get().isKeyDown(ClientKeyHandler.KEYS[AbilityKeyPacket.ULTIMATE]));
		if (attack && !v.attack && !v.dropped && d.aimEnd >= 0) {
			v.dropped = true;
			PacketDistributor.sendToServer(new RiftInputPacket(RiftInputPacket.GRAVITY_DROP, 0, 0));
		}
		v.attack = attack;
	}

	/** One step of the shadow, or null: too far, or into the rock. */
	private static Vec3 walk(View v, Drop d, double dx, double dz) {
		double x = d.spot.x + dx, z = d.spot.z + dz, rx = x - d.from.x, rz = z - d.from.z, far = Math.hypot(rx, rz);
		if (far > range) {
			x = d.from.x + rx * range / far;
			z = d.from.z + rz * range / far;
		}
		// looked for from above as the server does (ability/GravityFlight.below): a wall of the room stops it, water carries it, lava does not
		if (clip(new Vec3(d.spot.x, v.top, d.spot.z), new Vec3(x, v.top, z), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE).getType() != HitResult.Type.MISS) return null;
		var hit = clip(new Vec3(x, v.top, z), new Vec3(x, v.top - Math.max(4, AuraConfig.GRAVITY_REENTRY_HEIGHT) - 40, z), ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY);
		if (hit.getType() == HitResult.Type.MISS || hit.isInside() || world().getFluidState(BlockPos.containing(hit.getLocation().add(0, -0.1, 0))).is(FluidTags.LAVA)) return null;
		return hit.getLocation();
	}

	/** The server has the last word on where it is, once you hold still (it knows the ring you may not leave). */
	private static void server(Drop d, Vec3 at) {
		View v = view;
		if (v == null || v.sentAt == 0) {
			if (GravityFx.clock - d.born < d.rises) d.spot = at;
			return;
		}
		if (v.still > 20 && at.distanceToSqr(d.spot) > 0.1) d.spot = at;
	}

	/** CameraMixin: x, y, z, yaw, pitch; null = as always. */
	public static double[] pose(float partial) {
		View v = view;
		LocalPlayer me = Minecraft.getInstance().player;
		if (v == null || me == null || Minecraft.getInstance().getCameraEntity() != me) return null;
		Drop d = own();
		Vec3 at = v.atO.lerp(v.at, partial);
		float pitch = Mth.clamp(Mth.lerp(partial, v.pitchO, v.pitch) + Mth.lerp(partial, v.tipO, v.tip), -90, 90), yaw = Mth.rotLerp(partial, v.yawO, v.yaw);
		if (v.back >= 0) {
			float t = SpiritDraw.ease((GravityFx.clock - v.back + partial) / HOME);
			at = v.at.lerp(me.getEyePosition(partial), t);
			return new double[]{at.x, at.y, at.z, Mth.rotLerp(t, v.yaw, me.getViewYRot(partial)), Mth.lerp(t, v.pitch, me.getViewXRot(partial))};
		}
		if (d != null) {
			float x = SpiritDraw.ease((GravityFx.clock + partial - v.born) / Math.max(1, d.rises));
			yaw = Mth.rotLerp(x, yaw, yawTo(at, d.spotO.lerp(d.spot, partial), yaw));
		}
		return new double[]{at.x, at.y, at.z, yaw, pitch};
	}

	@SubscribeEvent
	public static void onInteract(InputEvent.InteractionKeyMappingTriggered event) {
		if (!holds()) return;
		event.setCanceled(true);
		event.setSwingHand(false);
	}

	@SubscribeEvent
	public static void onRenderPlayer(RenderPlayerEvent.Pre event) {
		if (away(event.getEntity().getId())) event.setCanceled(true);
	}

	// ---------------------------------------------------------------
	// Drawing
	// ---------------------------------------------------------------

	private static final double SIZE = 3, SKY = 48;
	private static final String[] ROCK = {"rock", "inner", "tail", "crumbs"}, AIR = {"shock", "haze", "veil", "flare", "wave", "burst"};
	private static final Vector3f UP = new Vector3f(0, 1, 0);

	/** Its nose at tick {@code t}: slow up there, braked by the air for a moment, then faster and faster. */
	private static Vec3 meteor(Drop d, float t) {
		float x = t * 32 / d.ticks, h;
		if (x < 13) h = 1 - 0.2f * x / 13;
		else if (x < 17) h = 0.8f - 0.02f * (x - 13) / 4;
		else h = 0.78f * (1 - (float) Math.pow(Math.min(1, (x - 17) / 15), 1.8));
		double high = d.high * h;
		return d.spot.add(d.slant.x * high, high, d.slant.z * high);
	}

	/** Bigger far away, or nobody would see the best of it. */
	private static double size(Drop d, float t) {
		return low(d) * Mth.lerp(SpiritDraw.ease(t / d.ticks), d.high >= SKY ? 1.7 : 1, 1);
	}

	/** Smaller under a low roof, or it would be nothing but fire in there. */
	private static double low(Drop d) {
		return SIZE * Mth.clamp(d.high / 14, 0.4, 1);
	}

	private static Matrix4f place(Drop d, float now, PoseStack pose, Vec3 cam) {
		float t = d.hit >= 0 ? d.ticks : now - d.fall;
		Vec3 way = new Vec3(-d.slant.x, -1, -d.slant.z).normalize();
		if (d.hit >= 0) way = new Vec3(0, -1, 0);
		return GravityFx.base(pose, d.hit >= 0 ? d.spot : meteor(d, t), cam, d.hit >= 0 ? low(d) : size(d, t)).rotate(new Quaternionf().rotationTo(UP, way.toVector3f())).translate(-8, -26, -8);
	}

	/** {clip, its tick}. */
	private static String clip(Drop d, float now) {
		return d.hit >= 0 ? "impact" : (now - d.fall) * 32 / d.ticks > 40 ? "falls" : "breaks";
	}

	private static float time(Drop d, float now) {
		return d.hit >= 0 ? now - d.hit : (now - d.fall) * 32 / d.ticks;
	}

	static void render(PoseStack pose, MultiBufferSource buffers, Vec3 cam, float partial, float now) {
		if (DROPS.isEmpty()) return;
		GravityModel model = GravityModel.of("meteor");
		if (model == null) return;
		for (Drop d : DROPS.values()) {
			if (d.figure != null && d.hit < 0 && now - d.born < d.rises) {
				d.figure.put(d.from.add(0, rise(d, now - d.born) - 1, 0), d.figure.getYRot(), -50);
				SpiritDraw.figure(d.figure, cam, partial, pose, buffers);
			}
			if (d.fall < 0 || d.hit >= 0 && now - d.hit > 12) continue;
			String clip = clip(d, now);
			float t = time(d, now);
			Matrix4f whole = place(d, now, pose, cam);
			if (!model.move(whole, clip, t, "whole")) continue;
			VertexConsumer to = buffers.getBuffer(RenderType.entityCutout(model.texture));
			int light = SpiritDraw.light(d.spot.add(0, 2, 0));
			for (String part : ROCK) {
				Matrix4f m = new Matrix4f(whole);
				if (model.move(m, clip, t, part)) model.draw(part, m, to, light);
			}
		}
	}

	static void air(PoseStack pose, Vec3 cam, float partial, float now) {
		if (DROPS.isEmpty()) return;
		GravityModel model = GravityModel.of("meteor");
		if (model == null) return;
		boolean shaders = HandLight.shadersOn();
		BufferBuilder flat = GravityAir.white();
		DROPS.forEach((id, d) -> {
			if (d.hit < 0 && (d.fall >= 0 || GravityFx.own(id) && d.aimEnd >= 0)) shadow(flat, d, cam, partial, now);
			if (d.hit >= 0) crater(flat, d, cam, now - d.hit);
			float age = now - d.born;
			if (d.hit < 0 && d.fall < 0 && age < d.rises + 6) {
				// the way up they left behind
				float a = 1 - age / (d.rises + 6);
				Vec3 low = d.from.subtract(cam), high = low.add(0, rise(d, age), 0);
				for (int i = 0; i < 6; i++) {
					Vec3 side = GravityFx.around(new Vec3(0, 1, 0), i * 1.05).scale(0.45);
					GravityAir.streak(flat, low.add(side), high.add(side), 0.12, GravityAir.argb(0, GravityFx.PINK), GravityAir.argb(0.8f * a, i % 2 == 0 ? GravityFx.WHITE : GravityFx.HOT));
				}
			}
		});
		GravityAir.close();
		boolean any = false;
		for (Drop d : DROPS.values()) any |= d.fall >= 0 && (d.hit < 0 || now - d.hit < 12);
		if (!any) return;
		BufferBuilder to = GravityAir.open(model.texture);
		for (Drop d : DROPS.values()) {
			if (d.fall < 0 || d.hit >= 0 && now - d.hit >= 12) continue;
			String clip = clip(d, now);
			float t = time(d, now);
			Matrix4f whole = place(d, now, pose, cam);
			if (!model.move(whole, clip, t, "whole")) continue;
			for (String part : AIR) {
				// shader packs get more of it, and pinker: their bloom and fog swallow the thin parts
				boolean wide = shaders && (part.equals("haze") || part.equals("veil"));
				Matrix4f m = new Matrix4f(whole);
				if (model.move(m, clip, t, part, wide ? 1.25f : 1, wide ? part.equals("veil") ? 2 : 1.25f : 1)) model.air(part, m, to, wide ? 0xFFFFC4DA : -1);
			}
			if (shaders && clip.equals("breaks") && t > 18) {
				// a third, smaller ring behind the two
				Matrix4f m = new Matrix4f(whole);
				if (model.move(m, clip, t - 6, "wave", 0.6f, 1)) model.air("wave", m, to, 0xC0FFFFFF);
			}
		}
		GravityAir.close();
	}

	/** The shadow on the ground, in half blocks, each lying on what is under it. */
	private static void shadow(BufferBuilder to, Drop d, Vec3 cam, float partial, float now) {
		boolean locked = d.fall >= 0;
		Vec3 at = locked ? d.spot : d.spotO.lerp(d.spot, partial);
		look(d, at);
		float x = locked ? Mth.clamp((now - d.fall) / d.ticks, 0, 1) : 0;
		double r = locked ? d.radius : AuraConfig.GRAVITY_REENTRY_RADIUS, core = r * (locked ? 0.35 + 0.6 * x : 0.3);
		float beat = locked ? 0.5f + 0.5f * Mth.sin(now * (0.5f + x)) : 0.5f + 0.5f * Mth.sin(now * 0.2f);
		for (double i = Math.floor((at.x - r) * 2) / 2; i < at.x + r; i += 0.5) for (double k = Math.floor((at.z - r) * 2) / 2; k < at.z + r; k += 0.5) {
			double far = Math.hypot(i + 0.25 - at.x, k + 0.25 - at.z);
			if (far > r) continue;
			float y = height(d, i, k);
			if (Float.isNaN(y)) continue;
			boolean rim = far > r - 0.5;
			float a = rim ? 0.45f + 0.35f * beat : far < core ? 0.42f + 0.33f * x : 0.13f + 0.1f * x;
			GravityAir.tile(to, i - cam.x, y + 0.035 - cam.y, k - cam.z, 0.5, GravityAir.argb(a, rim ? GravityFx.PINK : 0x120A20));
		}
	}

	private static void crater(BufferBuilder to, Drop d, Vec3 cam, float t) {
		if (t > CRATER) return;
		look(d, d.spot);
		float left = Math.min(1, (CRATER - t) / 25);
		double r = d.radius * 0.62;
		for (double i = Math.floor((d.spot.x - r) * 2) / 2; i < d.spot.x + r; i += 0.5) for (double k = Math.floor((d.spot.z - r) * 2) / 2; k < d.spot.z + r; k += 0.5) {
			double far = Math.hypot(i + 0.25 - d.spot.x, k + 0.25 - d.spot.z), rag = Mth.frac(Math.sin(i * 12.98 + k * 78.23) * 43758.5);
			if (far > r * (0.72 + 0.28 * rag)) continue;
			float y = height(d, i, k);
			if (Float.isNaN(y)) continue;
			double a = Math.atan2(k + 0.25 - d.spot.z, i + 0.25 - d.spot.x);
			boolean crack = Math.abs(Math.sin(a * 3.5 + Math.sin(far * 1.7) * 0.6)) < 0.2 + 0.25 * Math.max(0, 1 - far);
			GravityAir.tile(to, i - cam.x, y + 0.03 - cam.y, k - cam.z, 0.5, crack ? GravityAir.argb(left * Math.max(0, 1 - t / 45), HudColors.mix(GravityFx.WHITE, 0xB8246E, Math.min(1, t / 25)))
					: GravityAir.argb(0.62f * left * (float) (1 - 0.5 * far / r), 0x120A20));
		}
	}

	private static float height(Drop d, double x, double z) {
		int i = Mth.floor(x) - d.groundAt.getX() + SPAN / 2, k = Mth.floor(z) - d.groundAt.getZ() + SPAN / 2;
		return i < 0 || k < 0 || i >= SPAN || k >= SPAN ? Float.NaN : d.ground[i * SPAN + k];
	}

	/** Looks at the ground again when the shadow is over another block. */
	private static void look(Drop d, Vec3 at) {
		BlockPos mid = BlockPos.containing(at.x, at.y + 0.01, at.z);
		if (mid.equals(d.groundAt)) return;
		d.groundAt = mid;
		var level = world();
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		for (int i = 0; i < SPAN; i++) for (int k = 0; k < SPAN; k++) {
			float found = Float.NaN;
			boolean open = false;
			for (int y = 3; y >= -5; y--) {
				p.set(mid.getX() + i - SPAN / 2, mid.getY() + y, mid.getZ() + k - SPAN / 2);
				var shape = level.getBlockState(p).getCollisionShape(level, p);
				if (shape.isEmpty()) open = true;
				else {
					// inside a wall there is no ground to see
					if (open || shape.max(Direction.Axis.Y) < 0.95) found = (float) (p.getY() + shape.max(Direction.Axis.Y));
					break;
				}
			}
			d.ground[i * SPAN + k] = found;
		}
	}
}
