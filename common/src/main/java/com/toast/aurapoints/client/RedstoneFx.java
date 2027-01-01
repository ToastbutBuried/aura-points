package com.toast.aurapoints.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.toast.aurapoints.ability.AuraSounds;
import com.toast.aurapoints.ability.Redstone;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.ClientTickEvent;
import com.toast.aurapoints.shim.neoforge.client.event.RenderLevelStageEvent;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * CLIENT ONLY. Everything of the Redstone aura that is not on the body (ability/Redstone, FxPacket.REDSTONE; the worn parts are client/RedstoneLayer):
 * the fist on its rod, the stilts' legs, the plate, bolts, a part on the ground, and Last Stop with its thrown rails, track and cart.
 * Your own stilts are walked here too ({@link #walk}): the client moves its player, the server only knows how long.
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class RedstoneFx {

	private RedstoneFx() {
	}

	static final DustParticleOptions RED = new DustParticleOptions(new Vector3f(1, 0.2f, 0.1f), 0.8f), HOT = new DustParticleOptions(new Vector3f(1, 0.62f, 0.45f), 0.7f);
	/** How long the machine stays out after the last thing it did, and how long it takes to fold. */
	private static final int STAYS = 140, FOLDS = 6;
	private static final double BOLT = 2.2;

	static final class Rig {
		private int until, born = clock;
		/** 0..1 a part, now and a tick ago. */
		private final float[] out = new float[3], outO = new float[3];
		private final Lost[] lost = new Lost[3];
		int stiltsEnd = -1;
		double height = 3;
		/** How far the legs are out (blocks), now and a tick ago. */
		private double legs, legsO;
		private int dozerEnd = -1, dozerBorn;
		private float dozerYaw;
		private int hammerLeft, hammerEvery = 14, thumped = -100;
		private Vec3 thumpAt;
		private int fist = -100, fistKind;
		private double fistFar;
		private Vec3 fistWay = Vec3.ZERO;
		private int volleyEnd = -100, watchEnd = -100, shot = -100, spring = -100;
		private float yaw, yawO;
		private Vec3 shotAt;

		float out(int part, float partial) {
			return SpiritDraw.ease(Mth.lerp(partial, outO[part], out[part]));
		}

		float gun(float now) {
			float end = Math.max(volleyEnd, watchEnd);
			return Mth.clamp((end - now) / 5, 0, 1);
		}

		float gunYaw(float now) {
			return Mth.rotLerp(now - (float) Math.floor(now), yawO, yaw);
		}

		float recoil(float now) {
			float t = now - shot;
			return t < 0 || t > 5 ? 0 : 1 - t / 5;
		}

		private void stay() {
			until = clock + STAYS;
		}
	}

	private static final class Lost {
		Vec3 from, at;
		int born, ends;
	}

	private static final class Bolt {
		Vec3 from, way;
		double far;
		int born;
		boolean gone;
	}

	/** One piece of the track: from point to point, and where the bundle was when it dropped out. */
	private record Rail(Vec3 a, Vec3 b, Vec3 dropped, int born, float turn) {
	}

	private static final class Track {
		int owner, born, cart = -1, waits, ticks, over = -1;
		final List<Vec3> points = new ArrayList<>();
		final List<Rail> rails = new ArrayList<>();
		/** The bundle on its way. */
		Vec3 at, atO;
		double total;

		/** Where the cart is, in blocks along the track; below 0 = not off yet. */
		double cartAt(float now) {
			return cart < 0 ? -1 : total * Redstone.along((now - cart - waits) / Math.max(1, ticks));
		}
	}

	static final Map<Integer, Rig> RIGS = new HashMap<>();
	private static final List<Bolt> BOLTS = new ArrayList<>();
	private static final Map<Integer, Track> TRACKS = new HashMap<>();
	static int clock;
	private static ClientLevel world;

	// ---------------------------------------------------------------
	// Packets
	// ---------------------------------------------------------------

	private static Rig rig(int owner) {
		Rig r = RIGS.computeIfAbsent(owner, k -> new Rig());
		r.stay();
		return r;
	}

	private static Entity entity(int id) {
		return SpiritFx.entity(id);
	}

	private static boolean own(int id) {
		var p = Minecraft.getInstance().player;
		return p != null && p.getId() == id;
	}

	public static void onPacket(int owner, String text) {
		try {
			String[] p = text.split(",");
			switch (p[0]) {
				case "kick" -> kick(owner, SpiritFx.vec(p, 1));
				case "stilts" -> {
					Rig r = rig(owner);
					int left = SpiritFx.whole(p, 1);
					if (left > 0 && r.stiltsEnd < 0) puff(entity(owner), 10);
					r.stiltsEnd = left <= 0 ? -1 : clock + left + 10;
					r.height = SpiritFx.num(p, 3);
				}
				case "dozer" -> {
					Rig r = rig(owner);
					int left = SpiritFx.whole(p, 1);
					if (left > 0) {
						r.dozerBorn = clock;
						r.dozerYaw = (float) SpiritFx.num(p, 2);
						r.dozerEnd = clock + left + 3;
					} else r.dozerEnd = Math.min(r.dozerEnd, clock + 4);
				}
				case "crush" -> crush(SpiritFx.vec(p, 1));
				case "fist" -> {
					Rig r = rig(owner);
					r.fist = clock;
					r.fistKind = SpiritFx.whole(p, 1);
					r.fistFar = Math.max(1, SpiritFx.num(p, 2));
					r.fistWay = SpiritFx.vec(p, 3).normalize();
				}
				case "hammer" -> {
					Rig r = rig(owner);
					r.hammerLeft = SpiritFx.whole(p, 1);
					r.hammerEvery = Math.max(6, SpiritFx.whole(p, 2));
					// the first one lands after 4 ticks
					r.thumped = clock + 4 - r.hammerEvery;
				}
				case "thump" -> {
					Rig r = rig(owner);
					r.thumped = clock;
					r.thumpAt = SpiritFx.vec(p, 1);
					r.hammerLeft--;
					thump(r.thumpAt);
				}
				case "volley" -> {
					Rig r = rig(owner);
					r.volleyEnd = clock + 3 + SpiritFx.whole(p, 1) * 3 + 14;
				}
				case "bolt" -> {
					Bolt b = new Bolt();
					b.from = SpiritFx.vec(p, 1);
					b.way = SpiritFx.vec(p, 4).normalize();
					b.far = SpiritFx.num(p, 7);
					b.born = clock;
					BOLTS.add(b);
					rig(owner).shot = clock;
					SpiritDraw.burst(ParticleTypes.SMOKE, b.from.add(b.way.scale(0.6)), 3, 0.05, 0.03);
				}
				case "ping" -> {
					Vec3 at = SpiritFx.vec(p, 1);
					for (Bolt b : BOLTS) if (!b.gone && b.from.add(b.way.scale(BOLT * (clock - b.born))).distanceToSqr(at) < 25) {
						b.gone = true;
						break;
					}
					SpiritDraw.burst(ParticleTypes.ELECTRIC_SPARK, at, 6, 0.08, 0.25);
					SpiritDraw.burst(RED, at, 4, 0.12, 0.05);
				}
				case "steam" -> steam(owner, SpiritFx.num(p, 1));
				case "watch" -> {
					int left = SpiritFx.whole(p, 1);
					Rig r = rig(owner);
					if (left > 0 && r.watchEnd < clock) r.yaw = r.yawO = 180;
					r.watchEnd = left <= 0 ? clock + 5 : clock + left + 8;
				}
				case "shot" -> {
					Rig r = rig(owner);
					r.shot = clock;
					r.shotAt = SpiritFx.vec(p, 1);
					Entity e = entity(owner);
					if (e != null) {
						Vec3 from = shoulder(e, 1);
						for (double d = 0.4; d < from.distanceTo(r.shotAt); d += 0.45) {
							Vec3 at = from.lerp(r.shotAt, d / from.distanceTo(r.shotAt));
							SpiritDraw.mote(d % 0.9 < 0.45 ? HOT : RED, at.x, at.y, at.z, 0, 0, 0);
						}
						SpiritDraw.burst(ParticleTypes.ELECTRIC_SPARK, r.shotAt, 3, 0.05, 0.15);
					}
				}
				case "spring" -> rig(owner).spring = clock + SpiritFx.whole(p, 1);
				case "lost" -> {
					Rig r = rig(owner);
					int part = Mth.clamp(SpiritFx.whole(p, 1), 0, 2);
					Entity e = entity(owner);
					Lost l = new Lost();
					l.at = SpiritFx.vec(p, 2);
					l.from = e == null ? l.at.add(0, 1, 0) : e.position().add(0, part == 0 ? 0.3 : 1.2, 0);
					l.born = clock;
					l.ends = clock + SpiritFx.whole(p, 5);
					r.lost[part] = l;
					r.out[part] = r.outO[part] = 0;
					SpiritDraw.burst(ParticleTypes.ELECTRIC_SPARK, l.from, 14, 0.2, 0.35);
					SpiritDraw.burst(ParticleTypes.LARGE_SMOKE, l.from, 3, 0.2, 0.02);
				}
				case "found" -> {
					Rig r = rig(owner);
					int part = Mth.clamp(SpiritFx.whole(p, 1), 0, 2);
					r.lost[part] = null;
					Entity e = entity(owner);
					if (e != null) SpiritDraw.shed(HOT, e, 8, 0.03, 0.03);
				}
				case "throw" -> {
					Track t = new Track();
					t.owner = owner;
					t.born = clock;
					t.points.add(SpiritFx.vec(p, 2));
					Entity e = entity(owner);
					t.at = t.atO = e == null ? t.points.get(0).add(0, 1.4, 0) : e.getEyePosition();
					TRACKS.put(SpiritFx.whole(p, 1), t);
					rig(owner);
				}
				case "rail" -> {
					Track t = TRACKS.get(SpiritFx.whole(p, 1));
					if (t == null) return;
					Vec3 b = SpiritFx.vec(p, 3), a = t.points.get(t.points.size() - 1);
					t.points.add(b);
					// two in one tick follow each other
					int nth = 0;
					for (int i = t.rails.size() - 1; i >= 0 && t.rails.get(i).born >= clock; i--) nth++;
					t.rails.add(new Rail(a, b, t.at, clock + nth, (world == null ? 0 : world.random.nextFloat() - 0.5f) * 2));
				}
				case "cart" -> {
					Track t = TRACKS.get(SpiritFx.whole(p, 1));
					if (t == null) return;
					t.cart = clock;
					t.waits = SpiritFx.whole(p, 2);
					t.ticks = SpiritFx.whole(p, 3);
					t.total = 0;
					for (int i = 1; i < t.points.size(); i++) t.total += t.points.get(i).distanceTo(t.points.get(i - 1));
				}
				case "boom" -> {
					Track t = TRACKS.get(SpiritFx.whole(p, 1));
					if (t == null) return;
					t.over = clock;
					Vec3 end = t.points.get(t.points.size() - 1);
					SpiritDraw.ring(ParticleTypes.CAMPFIRE_COSY_SMOKE, end.add(0, 0.3, 0), 16, 1.2, 0.18);
					SpiritDraw.burst(ParticleTypes.ELECTRIC_SPARK, end.add(0, 0.8, 0), 24, 0.6, 0.7);
					var me = Minecraft.getInstance().player;
					if (me != null && me.position().distanceToSqr(end) < 24 * 24) CameraFx.add(0, (float) (1.1 * (1 - Math.sqrt(me.position().distanceToSqr(end)) / 24)), 0.03f);
				}
				case "over" -> {
					RIGS.remove(owner);
					TRACKS.values().forEach(t -> {
						if (t.owner == owner && t.over < 0) t.over = clock;
					});
				}
				default -> {
				}
			}
		} catch (IllegalArgumentException | ArrayIndexOutOfBoundsException ignored) {
			// not one of ours
		}
	}

	// ---------------------------------------------------------------
	// Particles
	// ---------------------------------------------------------------

	private static void puff(Entity e, int n) {
		if (e != null) SpiritDraw.ring(ParticleTypes.CLOUD, e.position().add(0, 0.15, 0), n, 0.35, 0.09);
	}

	private static void kick(int owner, Vec3 at) {
		Rig r = rig(owner);
		r.legs = 0.9;
		SpiritDraw.ring(ParticleTypes.CLOUD, at.add(0, 0.12, 0), 12, 0.4, 0.13);
		SpiritDraw.burst(ParticleTypes.ELECTRIC_SPARK, at.add(0, 0.15, 0), 8, 0.2, 0.3);
	}

	private static void crush(Vec3 at) {
		SpiritDraw.burst(ParticleTypes.CRIT, at, 12, 0.2, 0.4);
		SpiritDraw.burst(ParticleTypes.CLOUD, at, 6, 0.25, 0.08);
		SpiritDraw.burst(ParticleTypes.ELECTRIC_SPARK, at, 8, 0.2, 0.35);
	}

	private static void thump(Vec3 at) {
		SpiritDraw.ring(ParticleTypes.CLOUD, at.add(0, 0.12, 0), 10, 0.5, 0.14);
		SpiritDraw.burst(ParticleTypes.CRIT, at.add(0, 0.2, 0), 8, 0.4, 0.25);
		SpiritDraw.ring(RED, at.add(0, 0.1, 0), 14, 1.4, 0.02);
	}

	private static void steam(int owner, double radius) {
		rig(owner);
		Entity e = entity(owner);
		if (e == null) return;
		Vec3 mid = e.position().add(0, 0.9, 0);
		for (int ring = 0; ring < 3; ring++) SpiritDraw.ring(ParticleTypes.CLOUD, mid.add(0, ring * 0.5 - 0.6, 0), 14, 0.6, radius * (0.075 + 0.02 * ring));
		// and out of the two pipes
		Vec3 back = Vec3.directionFromRotation(0, e.getYRot()).scale(-0.4), side = new Vec3(-back.z, 0, back.x);
		for (int i = 0; i < 10; i++) for (int s = -1; s <= 1; s += 2)
			SpiritDraw.mote(ParticleTypes.CLOUD, e.getX() + back.x + side.x * s * 0.5, e.getY() + 2, e.getZ() + back.z + side.z * s * 0.5, 0, 0.15 + i * 0.03, 0);
	}

	/** Where the small gun sits. */
	private static Vec3 shoulder(Entity e, float partial) {
		float yaw = e instanceof LivingEntity l ? Mth.rotLerp(partial, l.yBodyRotO, l.yBodyRot) : e.getYRot();
		Vec3 way = Vec3.directionFromRotation(0, yaw);
		return e.getPosition(partial).add(-way.z * 0.36 - way.x * 0.2, e.getBbHeight() * 1.0, way.x * 0.36 - way.z * 0.2);
	}

	// ---------------------------------------------------------------
	// Every tick
	// ---------------------------------------------------------------

	private static void clear() {
		RIGS.clear();
		BOLTS.clear();
		TRACKS.clear();
	}

	/** How much of the stilt walk a body shows: 0 = not on stilts, 1 = the legs are out. */
	public static float stilts(Entity e) {
		Rig r = RIGS.get(e.getId());
		return r == null ? 0 : (float) Math.min(1, r.legs);
	}

	/** A leg on stilts (its xRot): half as fast as a walk and only a small swing. The body's legs and the stilts both use it. */
	public static float stiltAngle(float swing, float amount, boolean right) {
		return Mth.cos(swing * STILT_PACE + (right ? 0 : Mth.PI)) * 0.22f * Math.min(1, amount);
	}

	/** How high that foot is off the ground: the one that goes with the walk, so walking backwards it is the other one. */
	private static double stiltLift(float swing, float amount, boolean right, boolean back) {
		return Math.max(0, Mth.sin(swing * STILT_PACE + (right == back ? Mth.PI : 0))) * 0.1 * amount;
	}

	private static final float STILT_PACE = 0.6662f * 0.5f;
	/** From the hip to the sole of a player model, in blocks. */
	private static final double LEG = 0.70;

	/** Your own legs, before you are moved: they hold you up, and push you up wherever the ground is higher. */
	@SubscribeEvent
	public static void onBefore(ClientTickEvent.Pre event) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer me = mc.player;
		if (me == null || mc.level == null || mc.isPaused() || RIGS.isEmpty()) return;
		Rig r = RIGS.get(me.getId());
		if (r != null && r.stiltsEnd > clock && !me.isPassenger() && !me.isFallFlying() && !me.isInWater() && !me.getAbilities().flying) walk(me, r.height);
	}

	private static void walk(LocalPlayer me, double height) {
		double ground = Double.NEGATIVE_INFINITY, w = me.getBbWidth() / 2 - 0.02;
		// under the four corners and a step ahead, so the legs are up before the wall comes
		Vec3 v = me.getDeltaMovement();
		for (int i = 0; i < 5; i++) {
			double x = me.getX() + (i == 4 ? Mth.clamp(v.x * 4, -0.9, 0.9) : i % 2 == 0 ? w : -w), z = me.getZ() + (i == 4 ? Mth.clamp(v.z * 4, -0.9, 0.9) : i < 2 ? w : -w);
			var hit = me.level().clip(new ClipContext(new Vec3(x, me.getY() + 0.1, z), new Vec3(x, me.getY() - height - 1.6, z), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, me));
			if (hit.getType() != HitResult.Type.MISS && !hit.isInside()) ground = Math.max(ground, hit.getLocation().y);
		}
		if (ground == Double.NEGATIVE_INFINITY) return;
		double up = ground + height - me.getY();
		// in the air over them after a jump: down like anybody
		if (up < -0.05 && (v.y > 0 || me.getY() + v.y > ground + height)) return;
		me.setDeltaMovement(v.x, Mth.clamp(up * 0.4, -0.5, 0.55), v.z);
		me.fallDistance = 0;
		if (!me.isShiftKeyDown()) me.setOnGround(true);
	}

	@SubscribeEvent
	public static void onClientTick(ClientTickEvent.Post event) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level != world) {
			world = mc.level;
			clear();
		}
		if (mc.level == null || mc.player == null || mc.isPaused()) return;
		clock++;
		if (RIGS.isEmpty() && BOLTS.isEmpty() && TRACKS.isEmpty()) return;
		RIGS.entrySet().removeIf(en -> !tick(en.getKey(), en.getValue()));
		BOLTS.removeIf(b -> b.gone || BOLT * (clock - b.born) >= b.far);
		for (Bolt b : BOLTS) {
			Vec3 at = b.from.add(b.way.scale(BOLT * (clock - b.born)));
			SpiritDraw.mote(RED, at.x, at.y, at.z, 0, 0, 0);
			SpiritDraw.mote(HOT, at.x - b.way.x, at.y - b.way.y, at.z - b.way.z, 0, 0, 0);
		}
		TRACKS.values().removeIf(t -> t.over >= 0 ? clock - t.over > BREAKS + 6 : clock - t.born > 400);
		TRACKS.values().forEach(RedstoneFx::tick);
	}

	/** False = folded away, nothing left of it. */
	private static boolean tick(int id, Rig r) {
		Entity e = entity(id);
		boolean busy = r.stiltsEnd > clock || r.watchEnd > clock || r.lost[0] != null || r.lost[1] != null || r.lost[2] != null || r.spring > clock;
		if (busy) r.until = Math.max(r.until, clock + FOLDS);
		if (r.stiltsEnd >= 0 && clock >= r.stiltsEnd) r.stiltsEnd = -1;
		for (int i = 0; i < 3; i++) {
			r.outO[i] = r.out[i];
			boolean on = clock < r.until && r.lost[i] == null;
			r.out[i] = Mth.clamp(r.out[i] + (on ? 1f / FOLDS : -1f / FOLDS), 0, 1);
			Lost l = r.lost[i];
			if (l == null) continue;
			if (clock > l.ends + 40) r.lost[i] = null;
			else if (clock - l.born > 10 && clock % 7 == i) SpiritDraw.mote(RED, l.at.x, l.at.y + 0.5, l.at.z, 0, 0.02, 0);
		}
		// the legs: out as far as the ground is away, folded in when nobody needs them
		r.legsO = r.legs;
		if (r.stiltsEnd > clock && e != null) {
			Vec3 ground = SpiritDraw.ground(e.position(), 0.2, r.height + 1.8);
			r.legs = ground == null ? Math.max(0.6, r.legs * 0.85) : Math.min(r.height + 1.8, Math.max(0, e.getY() - ground.y));
		} else r.legs = r.legs < 0.05 ? 0 : r.legs * 0.6;
		r.yawO = r.yaw;
		// the gun looks where it shoots: ahead for a volley, else at the last one from behind
		float want = 0;
		if (r.volleyEnd <= clock && r.watchEnd > clock) {
			want = 180;
			if (r.shotAt != null && clock - r.shot < 24 && e instanceof LivingEntity l) {
				Vec3 to = r.shotAt.subtract(shoulder(e, 1));
				want = (float) (l.yBodyRot - Math.toDegrees(Math.atan2(-to.x, to.z)));
			} else want += 35 * Mth.sin(clock * 0.09f);
		}
		r.yaw += Mth.wrapDegrees(want - r.yaw) * 0.45f;
		if (e != null) {
			if (r.dozerEnd > clock) {
				Vec3 way = Vec3.directionFromRotation(0, r.dozerYaw), at = e.position().add(way.scale(1.5));
				for (int s = -1; s <= 1; s += 2) SpiritDraw.mote(ParticleTypes.CLOUD, at.x - way.z * s * 1.3, at.y + 0.1, at.z + way.x * s * 1.3, -way.z * s * 0.08, 0.03, way.x * s * 0.08);
				SpiritDraw.mote(ParticleTypes.ELECTRIC_SPARK, at.x, at.y + 0.1, at.z, -way.x * 0.2, 0.1, -way.z * 0.2);
			}
			if (r.spring > clock && clock % 5 == 0 && !(own(id) && Minecraft.getInstance().options.getCameraType().isFirstPerson())) SpiritDraw.shed(ParticleTypes.ELECTRIC_SPARK, e, 1, 0.05, 0.02);
			// it runs hot: a little smoke out of the pipes
			if (r.out[2] >= 1 && clock % 9 == 0) {
				Vec3 back = Vec3.directionFromRotation(0, e.getYRot()).scale(-0.35);
				SpiritDraw.mote(ParticleTypes.SMOKE, e.getX() + back.x, e.getY() + e.getBbHeight() + 0.2, e.getZ() + back.z, 0, 0.03, 0);
			}
		}
		return clock < r.until || r.out[0] > 0 || r.out[1] > 0 || r.out[2] > 0 || r.legs > 0;
	}

	private static void tick(Track t) {
		t.atO = t.at;
		if (t.cart < 0 && t.over < 0) {
			// out of the hand in an arc, then always a little ahead of what is already down
			Vec3 last = t.points.get(t.points.size() - 1), to = last.add(0, 1.25, 0);
			if (t.points.size() > 1) to = to.add(last.subtract(t.points.get(t.points.size() - 2)).multiply(1, 0, 1).scale(1.4));
			t.at = t.at.lerp(to, clock - t.born < 5 ? 0.35 : 0.6);
			SpiritDraw.mote(HOT, t.at.x, t.at.y, t.at.z, 0, -0.02, 0);
		}
		for (Rail r : t.rails) if (clock - r.born == SNAPS) {
			Vec3 m = r.a.lerp(r.b, 0.5);
			SpiritDraw.burst(ParticleTypes.ELECTRIC_SPARK, m.add(0, 0.15, 0), 3, 0.3, 0.15);
			SpiritDraw.mote(RED, m.x, m.y + 0.2, m.z, 0, 0.03, 0);
		}
		if (t.cart >= 0 && t.over < 0) {
			Vec3 at = Redstone.on(t.points, Math.max(0, t.cartAt(clock)));
			SpiritDraw.mote(ParticleTypes.FLAME, at.x, at.y + 1.35, at.z, 0, 0.03, 0);
			SpiritDraw.mote(ParticleTypes.SMOKE, at.x, at.y + 1.4, at.z, 0, 0.05, 0);
			if (clock - t.cart > t.waits) {
				SpiritDraw.burst(ParticleTypes.ELECTRIC_SPARK, at.add(0, 0.2, 0), 4, 0.4, 0.2);
				Track ride = t;
				SpiritSounds.loop(t, AuraSounds.REDSTONE_CART_LOOP.value(), 1.4f, 3, 3, () -> ride.over < 0 && TRACKS.containsValue(ride) ? Redstone.on(ride.points, ride.cartAt(clock)) : null, null);
			}
		}
	}

	// ---------------------------------------------------------------
	// Drawing
	// ---------------------------------------------------------------

	/** Ticks a piece takes from the bundle to its place, and the track to fly apart. */
	private static final int SNAPS = 5, BREAKS = 26;

	@SubscribeEvent
	public static void onRenderLevel(RenderLevelStageEvent event) {
		if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || RIGS.isEmpty() && BOLTS.isEmpty() && TRACKS.isEmpty()) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null || mc.level != world) return;
		Camera camera = event.getCamera();
		Vec3 cam = camera.getPosition();
		float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false), now = clock + partial;
		PoseStack pose = event.getPoseStack();
		MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
		RIGS.forEach((id, r) -> {
			if (entity(id) instanceof LivingEntity e && !e.isInvisible()) rig(id, r, e, pose, buffers, camera, partial, now);
			for (int i = 0; i < 3; i++) if (r.lost[i] != null) lost(id, r.lost[i], pose, buffers, camera, now);
		});
		for (Bolt b : BOLTS) {
			double d = BOLT * (now - b.born);
			if (d > b.far || d < 0.3) continue;
			put("rig_bolt", b.from.add(b.way.scale(d)), b.way, 1, 1, 1, now * 40, pose, buffers, cam, LightTexture.FULL_BRIGHT, false);
		}
		TRACKS.values().forEach(t -> track(t, pose, buffers, cam, partial, now));
		buffers.endBatch();
	}

	/** One of the models there, its front (-z) along {@code way}, turned {@code roll} round that. {@code foot}: it stands on the spot, else the spot is its middle. */
	private static void put(String what, Vec3 at, Vec3 way, float sx, float sy, float sz, float roll, PoseStack pose, MultiBufferSource buffers, Vec3 cam, int light, boolean foot) {
		pose.pushPose();
		pose.translate(at.x - cam.x, at.y - cam.y, at.z - cam.z);
		double flat = Math.sqrt(way.x * way.x + way.z * way.z);
		pose.mulPose(Axis.YP.rotationDegrees((float) (180 - Math.toDegrees(Math.atan2(-way.x, way.z)))));
		pose.mulPose(Axis.XP.rotationDegrees((float) Math.toDegrees(Math.atan2(way.y, flat))));
		if (roll != 0) pose.mulPose(Axis.ZP.rotationDegrees(roll));
		pose.scale(sx, sy, sz);
		pose.translate(-0.5f, foot ? 0 : -0.5f, -0.5f);
		EffectModels.render(EffectModels.REDSTONE.get(what), pose, buffers, light, OverlayTexture.NO_OVERLAY);
		pose.popPose();
	}

	/** A piston rod from here to there. */
	private static void rod(Vec3 a, Vec3 b, float thick, PoseStack pose, MultiBufferSource buffers, Vec3 cam, int light) {
		Vec3 way = b.subtract(a);
		double length = way.length();
		if (length < 0.05) return;
		// the model stands along y: whole pieces, so its rings keep their shape
		int n = Math.max(1, (int) Math.ceil(length));
		way = way.scale(1 / length);
		float one = (float) (length / n);
		for (int i = 0; i < n; i++) {
			Vec3 m = a.add(way.scale(one * (i + 0.5)));
			pose.pushPose();
			pose.translate(m.x - cam.x, m.y - cam.y, m.z - cam.z);
			double flat = Math.sqrt(way.x * way.x + way.z * way.z);
			pose.mulPose(Axis.YP.rotationDegrees((float) (180 - Math.toDegrees(Math.atan2(-way.x, way.z)))));
			pose.mulPose(Axis.XP.rotationDegrees((float) Math.toDegrees(Math.atan2(way.y, flat)) - 90));
			pose.scale(thick, one, thick);
			pose.translate(-0.5f, -0.5f, -0.5f);
			EffectModels.render(EffectModels.REDSTONE.get("rig_rod"), pose, buffers, light, OverlayTexture.NO_OVERLAY);
			pose.popPose();
		}
	}

	private static void rig(int id, Rig r, LivingEntity e, PoseStack pose, MultiBufferSource buffers, Camera camera, float partial, float now) {
		Vec3 cam = camera.getPosition(), at = e.getPosition(partial);
		int light = SpiritDraw.light(at.add(0, 0.9, 0));
		boolean eyes = own(id) && Minecraft.getInstance().options.getCameraType().isFirstPerson();
		float yaw = Mth.rotLerp(partial, e.yBodyRotO, e.yBodyRot);
		Vec3 way = Vec3.directionFromRotation(0, yaw), right = new Vec3(-way.z, 0, way.x);

		// the stilts carry on from the body's own legs, in one line from the hip down to the ground
		double legs = Mth.lerp(partial, r.legsO, r.legs);
		if (legs > 0.08) {
			float swing = e.walkAnimation.position(partial), amount = Math.min(1, e.walkAnimation.speed(partial));
			boolean back = (e.getX() - e.xo) * way.x + (e.getZ() - e.zo) * way.z < -0.01;
			for (int s = -1; s <= 1; s += 2) {
				float a = stiltAngle(swing, amount, s > 0);
				double up = stiltLift(swing, amount, s > 0, back);
				Vec3 hip = at.add(right.scale(s * 0.112)).add(0, LEG, 0), down = way.scale(-Mth.sin(a)).add(0, -Mth.cos(a), 0);
				Vec3 foot = hip.add(down.scale((LEG + legs - up) / Mth.cos(a)));
				rod(hip.add(down.scale(LEG - 0.12)), foot.subtract(down.scale(0.2)), 0.85f, pose, buffers, cam, light);
				put("rig_plate", foot, way, 0.8f, 0.8f, 0.8f, 0, pose, buffers, cam, light, true);
			}
		}

		// the plate of Bulldoze folds out in front of you
		if (now < r.dozerEnd) {
			float out = SpiritDraw.ease(Math.min((now - r.dozerBorn) / 3, (r.dozerEnd - now) / 3));
			Vec3 ahead = Vec3.directionFromRotation(0, r.dozerYaw);
			put("rig_dozer", at.add(ahead.scale(1.0)).add(0, 0.05 + 0.02 * Mth.sin(now * 5), 0), ahead, 1.05f * (0.25f + 0.75f * out), 1.15f * out, 1, 0, pose, buffers, cam, light, true);
		}

		// the fist: out in two ticks, a moment there, back in
		float t = now - r.fist, gone = r.fistKind == 1 ? 12 : 9;
		if (t >= 0 && t < gone) {
			float far = r.fistKind == 1 ? SpiritDraw.key(t, 0, 0, 2, 1, 3, 1, gone, 0) : SpiritDraw.key(t, 0, 0, 1.6f, 1.06f, 2.4f, 1, 3.5f, 1, gone, 0);
			Vec3 from;
			if (eyes) {
				Vec3 look = r.fistWay, side = new Vec3(-look.z, 0, look.x).normalize();
				from = cam.add(side.scale(0.34)).add(look.scale(0.35)).add(0, -0.34, 0);
			} else from = at.add(right.scale(0.36)).add(r.fistWay.scale(0.55)).add(0, e.getBbHeight() * 0.74, 0);
			Vec3 to = from.lerp(e.getEyePosition(partial).add(r.fistWay.scale(r.fistFar)), Math.max(0, far));
			rod(from, to, 0.9f, pose, buffers, cam, light);
			float squash = t > 1.4f && t < 3 && r.fistKind == 0 ? 1.18f : 1;
			put(r.fistKind == 1 ? "rig_fist_sticky" : "rig_fist", to, r.fistWay, 0.9f * squash, 0.9f * squash, 0.9f / squash, 0, pose, buffers, cam, light, false);
		}

		// the hammer: up slowly, down at once
		float beat = now - r.thumped;
		if (r.hammerLeft > 0 || beat < 5) {
			float share = Math.min(1, beat / r.hammerEvery);
			double lift = r.hammerLeft <= 0 ? 0 : share < 0.68f ? SpiritDraw.ease(share / 0.68f) * 1.15 : 1.15 * (1 - Math.pow((share - 0.68f) / 0.32f, 2));
			Vec3 ahead = eyes ? Vec3.directionFromRotation(0, e.getViewYRot(partial)) : way, spot = at.add(ahead.scale(1.7));
			Vec3 ground = SpiritDraw.ground(spot, 1.2, 2.5);
			if (ground != null) spot = ground;
			Vec3 head = spot.add(0, 0.3 + lift, 0), hand = eyes ? at.add(ahead.scale(0.75)).add(0, 1.15, 0) : at.add(ahead.scale(0.6)).add(0, 1.0, 0);
			rod(hand, head.add(0, 0.2, 0), 0.95f, pose, buffers, cam, light);
			put("rig_fist", head, new Vec3(ahead.x * 1.0e-4, -1, ahead.z * 1.0e-4), 1.1f, 1.1f, 1.1f, 0, pose, buffers, cam, light, false);
		}
	}

	private static void lost(int id, Lost l, PoseStack pose, MultiBufferSource buffers, Camera camera, float now) {
		float t = Math.min(1, (now - l.born) / 9);
		// thrown off in an arc, a small bounce, then it stands there and turns
		Vec3 at = l.from.lerp(l.at.add(0, 0.42, 0), t).add(0, t < 1 ? 1.1 * 4 * t * (1 - t) * 0.6 : 0.06 * Mth.sin(now * 0.12f), 0);
		float left = l.ends - now, size = left < 6 ? Math.max(0.05f, left / 6) : 0.85f;
		if (left <= 0) return;
		float turn = now * (t < 1 ? 38 : 3);
		put("rig_part", at, Vec3.directionFromRotation(0, turn), size, size, size, t < 1 ? now * 50 : 0, pose, buffers, camera.getPosition(), Math.max(SpiritDraw.light(at), LightTexture.pack(10, 0)), false);
		if (own(id) && !Minecraft.getInstance().options.hideGui && t >= 1) SpiritDraw.sign(pose, buffers, camera, at.add(0, 0.75, 0), 1, "⚙", 0xFFFF6A48, String.valueOf((int) Math.ceil(left / 20)), 0xFFFFC2A8);
	}

	private static void track(Track t, PoseStack pose, MultiBufferSource buffers, Vec3 cam, float partial, float now) {
		for (int i = 0; i < t.rails.size(); i++) {
			Rail r = t.rails.get(i);
			float age = now - r.born;
			if (age < 0) continue;
			Vec3 way = r.b.subtract(r.a), mid = r.a.lerp(r.b, 0.5);
			float length = (float) way.length() * 1.02f;
			if (length < 0.05f) continue;
			way = way.normalize();
			if (t.over >= 0) {
				// the end goes first, the rest follows it back to the start
				float broken = (now - t.over - (t.rails.size() - 1 - i) * Math.min(0.5f, 10f / t.rails.size())) / 12;
				if (broken >= 1) continue;
				if (broken > 0) {
					double out = (i % 2 == 0 ? 1 : -1) * broken * 0.8;
					put("rig_rail", mid.add(-way.z * out, 1.4 * broken - 1.9 * broken * broken, way.x * out), way, 1 - broken * 0.8f, 1 - broken * 0.8f, (1 - broken * 0.8f) * length, (i % 2 == 0 ? -1 : 1) * broken * 200, pose, buffers, cam, SpiritDraw.light(mid.add(0, 0.5, 0)), true);
					continue;
				}
			}
			int light = SpiritDraw.light(mid.add(0, 0.5, 0));
			float down = Math.min(1, age / SNAPS);
			if (down >= 1) {
				// it settles with a small knock
				float knock = age < SNAPS + 4 ? 0.05f * Mth.sin((age - SNAPS) * 1.6f) * (1 - (age - SNAPS) / 4) : 0;
				put("rig_rail", mid.add(0, 0.01 + knock, 0), way, 1, 1, length, 0, pose, buffers, cam, light, true);
			} else {
				// out of the bundle, unfolding on the way down
				float e = down * down;
				Vec3 at = r.dropped.lerp(mid, SpiritDraw.ease(down)).add(0, 0.5 * (1 - e) * down, 0);
				put("rig_rail", at, way, 0.45f + 0.55f * down, 1, length * (0.3f + 0.7f * down), r.turn * 160 * (1 - down), pose, buffers, cam, light, true);
			}
		}
		if (t.over >= 0) return;
		if (t.cart < 0) {
			Vec3 at = t.atO.lerp(t.at, partial), last = t.points.get(t.points.size() - 1), way = last.subtract(at).multiply(1, 0, 1);
			if (t.points.size() > 1) way = last.subtract(t.points.get(t.points.size() - 2)).multiply(1, 0, 1);
			// it gets smaller as it is used up
			float size = Math.max(0.5f, 0.95f - t.points.size() * 0.012f) * Mth.clamp((now - t.born) / 5, 0.15f, 1);
			put("rig_bundle", at, way.lengthSqr() < 1.0e-4 ? new Vec3(0, 0, 1) : way.normalize(), size, size, size, now * 24, pose, buffers, cam, SpiritDraw.light(at), false);
			return;
		}
		double d = t.cartAt(now);
		Vec3 at = Redstone.on(t.points, d), back = Redstone.on(t.points, Math.max(0, d - 0.6)), ahead = Redstone.on(t.points, Math.min(t.total, d + 0.6)), way = ahead.subtract(back);
		if (way.lengthSqr() < 1.0e-4) return;
		float out = SpiritDraw.key(now - t.cart, 0, 0.05f, 4, 1.12f, 6, 1);
		boolean rides = now - t.cart > t.waits;
		put("rig_cart", at.add(0, 0.17 + (rides ? 0.025 * Mth.sin(now * 3.1f) : 0), 0), way.normalize(), out, out, out, rides ? 2.5f * Mth.sin(now * 2.3f) : 0, pose, buffers, cam, SpiritDraw.light(at.add(0, 0.8, 0)), true);
	}
}
