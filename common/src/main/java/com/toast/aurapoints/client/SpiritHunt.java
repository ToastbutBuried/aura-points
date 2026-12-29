package com.toast.aurapoints.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.model.DefaultedEntityGeoModel;
import software.bernie.geckolib.renderer.GeoObjectRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** CLIENT ONLY. The Wild Hunt: a horse under the caster and six riders round them. None of them are in the world; they follow by themselves. */
public final class SpiritHunt {

	private SpiritHunt() {
	}

	/** At this speed (blocks a tick) the hooves of the gallop don't slide. */
	private static final double STRIDE = 0.47;

	/** One horse, with or without its rider. */
	private static final class Rider implements GeoAnimatable {
		private static final String CLIP = "animation.ghost_rider.";
		static final RawAnimation GALLOP = RawAnimation.begin().thenLoop(CLIP + "gallop"), IDLE = RawAnimation.begin().thenLoop(CLIP + "idle"),
				RISE = RawAnimation.begin().thenPlay(CLIP + "rise").thenLoop(CLIP + "gallop"), FADE = RawAnimation.begin().thenPlayAndHold(CLIP + "fade");

		private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
		final boolean own;
		/** Ticks after the first one, so that no two gallop alike. */
		final int late;
		RawAnimation plays = RISE;
		Vec3 at, atO, moves = Vec3.ZERO;
		float yaw, yawO;
		double speed = STRIDE;

		Rider(int place) {
			own = place == 0;
			late = own ? 0 : 1 + place * 2 % 7;
		}

		@Override
		public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
			AnimationController<Rider> all = new AnimationController<>(this, "all", 3, state -> state.setAndContinue(plays));
			// the caster sits on theirs almost at once
			all.setAnimationSpeedHandler(r -> r.plays == RISE ? r.own ? 2.4 : 1.0 : r.plays == GALLOP ? Mth.clamp(r.speed / STRIDE, 0.6, 1.7) : 1.0);
			controllers.add(all);
		}

		@Override
		public AnimatableInstanceCache getAnimatableInstanceCache() {
			return cache;
		}

		@Override
		public double getTick(Object object) {
			return SpiritFx.clock;
		}
	}

	private static final class Draws extends GeoObjectRenderer<Rider> {
		Draws() {
			super(new DefaultedEntityGeoModel<>(ResourceLocation.fromNamespaceAndPath("aurapoints", "ghost_rider")) {
				@Override
				public void setCustomAnimations(Rider r, long id, AnimationState<Rider> state) {
					// all of them share these bones
					GeoBone rider = getAnimationProcessor().getBone("rider");
					if (rider != null) rider.setHidden(r.own);
				}
			});
			addRenderLayer(new AutoGlowingGeoLayer<>(this));
		}

		@Override
		public void preRender(PoseStack pose, Rider r, BakedGeoModel model, MultiBufferSource buffers, VertexConsumer buffer, boolean again, float partial, int light, int overlay, int colour) {
			// the glow is drawn in a second go, and GeckoLib moves that one to the middle of the block once more
			if (again) pose.translate(-0.5, -0.51, -0.5);
			super.preRender(pose, r, model, buffers, buffer, again, partial, light, overlay, colour);
		}
	}

	private static Draws draws;

	static final class Hunt {
		int born, live, ends, over = -1;
		Vec3 last;
		private final Rider[] riders = new Rider[1 + PLACES.length];
	}

	/** To the right of the caster, behind them. */
	private static final double[][] PLACES = {{2.9, 1.0}, {-2.9, 1.2}, {1.5, 3.7}, {-1.6, 4.0}, {4.3, 4.2}, {-4.4, 4.5}};
	static final Map<Integer, Hunt> HUNTS = new HashMap<>();
	private static final int RISES = 24, GOES = 24;
	/** How much higher you sit and see: your hip on the saddle (it sinks in the gallop), and your eyes a little more so that the horse's head stays under the crosshair. */
	private static final float SEAT = 0.62f, EYES = 0.95f;

	static void hunt(int owner, String[] p) {
		int left = SpiritFx.whole(p, 1), total = SpiritFx.whole(p, 2);
		Hunt h = HUNTS.get(owner);
		if (left <= 0) {
			if (h != null && h.over < 0) h.over = SpiritFx.clock;
			return;
		}
		if (h == null || h.over >= 0) {
			Entity e = SpiritFx.entity(owner);
			if (e == null) return;
			h = new Hunt();
			h.born = left < total - 10 ? SpiritFx.clock - 100 : SpiritFx.clock;
			float yaw = (float) SpiritFx.num(p, 3);
			for (int i = 0; i < h.riders.length; i++) {
				Rider r = h.riders[i] = new Rider(i);
				r.yaw = r.yawO = yaw;
				r.at = r.atO = i == 0 ? e.position() : place(e.position(), yaw, i);
				if (h.born == SpiritFx.clock) SpiritDraw.ring(i % 2 == 0 ? SpiritDraw.MIST : SpiritDraw.WISP, r.at.add(0, 0.2, 0), 10, 1.1, 0.03);
			}
			h.last = e.position();
			HUNTS.put(owner, h);
		}
		h.live = SpiritFx.clock + 50;
		h.ends = SpiritFx.clock + left;
	}

	private static Vec3 place(Vec3 at, float yaw, int i) {
		double[] p = PLACES[i - 1];
		Vec3 way = Vec3.directionFromRotation(0, yaw);
		Vec3 to = at.add(-way.z * p[0] - way.x * p[1], 0, way.x * p[0] - way.z * p[1]), ground = SpiritDraw.ground(to, 2.5, 5);
		return ground != null ? ground : to;
	}

	static void trample(int id) {
		Entity e = SpiritFx.entity(id);
		if (e == null) return;
		Vec3 at = e.position().add(0, e.getBbHeight() * 0.5, 0);
		SpiritDraw.burst(ParticleTypes.CRIT, at, 8, 0.4, 0.3);
		SpiritDraw.burst(SpiritDraw.MIST, at, 12, 0.5, 0.12);
		SpiritDraw.ring(ParticleTypes.POOF, e.position().add(0, 0.1, 0), 8, 0.6, 0.1);
	}

	static void clear() {
		HUNTS.clear();
	}

	static boolean idle() {
		return HUNTS.isEmpty();
	}

	/** Whoever is riding right now. */
	static Set<Integer> riders() {
		if (HUNTS.isEmpty()) return Set.of();
		Set<Integer> out = new HashSet<>();
		HUNTS.forEach((id, h) -> {
			if (h.over < 0) out.add(id);
		});
		return out;
	}

	static void tick() {
		if (HUNTS.isEmpty()) return;
		int clock = SpiritFx.clock;
		HUNTS.values().removeIf(h -> h.over >= 0 && clock - h.over > GOES);
		HUNTS.forEach((id, h) -> {
			Entity e = SpiritFx.entity(id);
			if (h.over < 0 && (clock >= h.live || e == null)) h.over = clock;
			for (int i = 0; i < h.riders.length; i++) {
				Rider r = h.riders[i];
				r.atO = r.at;
				r.yawO = r.yaw;
				if (h.over >= 0) goes(r, i, clock - h.over);
				else follows(h, r, i, e, clock - h.born);
			}
			if (e instanceof AbstractClientPlayer p && h.over < 0) p.yBodyRot = h.riders[0].yaw;
			if (e != null) h.last = e.position();
		});
	}

	private static void follows(Hunt h, Rider r, int i, Entity e, int age) {
		if (i == 0) {
			r.at = e.position();
			r.yaw = Mth.rotLerp(0.45f, r.yaw, e.getViewYRot(1));
		} else {
			Vec3 to = place(e.position(), h.riders[0].yaw, i);
			// everyone a little later than the one before
			double pull = 0.34 - 0.025 * i;
			r.at = r.at.distanceToSqr(to) > 400 ? to : new Vec3(Mth.lerp(pull, r.at.x, to.x), Mth.lerp(0.4, r.at.y, to.y), Mth.lerp(pull, r.at.z, to.z));
		}
		double dx = r.at.x - r.atO.x, dz = r.at.z - r.atO.z, go = Math.sqrt(dx * dx + dz * dz);
		if (i > 0) r.yaw = Mth.rotLerp(0.3f, r.yaw, go > 0.06 ? (float) (Mth.atan2(-dx, dz) * Mth.RAD_TO_DEG) : h.riders[0].yaw);
		r.speed = Mth.lerp(0.3, r.speed, go);
		r.moves = go > 0.14 ? new Vec3(dx, 0, dz) : Vec3.directionFromRotation(0, r.yaw).scale(0.4);
		if (age >= (r.own ? 10 : RISES + r.late)) r.plays = r.speed > 0.06 ? Rider.GALLOP : Rider.IDLE;
		if (age < 14) shroud(r, 1);
		if (go > 0.15 && (age + i) % 3 == 0) {
			double a = Math.toRadians(r.yaw);
			SpiritDraw.mote(i % 2 == 0 ? SpiritDraw.MIST : ParticleTypes.POOF, r.at.x + Math.sin(a) * 0.9, r.at.y + 0.1, r.at.z - Math.cos(a) * 0.9, 0, 0.02, 0);
		}
	}

	/** Your horse is gone; the others ride on without you. */
	private static void goes(Rider r, int i, int age) {
		r.plays = Rider.FADE;
		if (i > 0) {
			Vec3 to = r.at.add(r.moves), ground = SpiritDraw.ground(to, 1.6, 3);
			r.at = ground != null ? new Vec3(to.x, Mth.lerp(0.5, r.at.y, ground.y), to.z) : to;
		}
		// the legs go first: nobody needs to see a horse without them
		if (age > 2 && age < 18) shroud(r, 4);
	}

	private static void shroud(Rider r, int n) {
		double a = Math.toRadians(r.yaw);
		var random = Minecraft.getInstance().level.random;
		for (int j = 0; j < n; j++) {
			double along = random.nextDouble() * 2.2 - 1.1, side = random.nextDouble() * 0.9 - 0.45;
			SpiritDraw.mote(j == 0 ? SpiritDraw.WISP : SpiritDraw.MIST, r.at.x - Math.sin(a) * along + Math.cos(a) * side, r.at.y + random.nextDouble() * 1.1, r.at.z + Math.cos(a) * along + Math.sin(a) * side,
					r.moves.x * 0.2, 0.03, r.moves.z * 0.2);
		}
	}

	/** 0..1: in the saddle. */
	private static float up(int id, float partial) {
		if (HUNTS.isEmpty()) return 0;
		Hunt h = HUNTS.get(id);
		if (h == null) return 0;
		float now = SpiritFx.clock + partial, in = SpiritDraw.ease((now - h.born) / 7);
		return h.over < 0 ? in : in * (1 - SpiritDraw.ease((now - h.over) / 6));
	}

	/** PlayerRendererMixin: they sit up there. */
	public static double lift(AbstractClientPlayer p, float partial) {
		return SEAT * up(p.getId(), partial);
	}

	/** 0..1.4, for the pitch of the hooves. */
	static float speed(int id) {
		Hunt h = HUNTS.get(id);
		return h == null ? 0 : (float) Mth.clamp(h.riders[0].speed / STRIDE, 0, 1.4);
	}

	/** CameraMixin: so do your eyes, if there is room. */
	public static float cameraStep(Entity e, float partial) {
		float up = EYES * up(e.getId(), partial);
		Minecraft mc = Minecraft.getInstance();
		if (up < 0.01f || mc.level == null || !mc.options.getCameraType().isFirstPerson()) return 0;
		Vec3 eye = e.getEyePosition(partial);
		var hit = mc.level.clip(new ClipContext(eye, eye.add(0, up + 0.25, 0), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, e));
		return hit.getType() == HitResult.Type.MISS ? up : (float) Math.max(0, hit.getLocation().y - eye.y - 0.25);
	}

	static void render(PoseStack pose, MultiBufferSource buffers, Camera camera, float partial, float now) {
		if (HUNTS.isEmpty()) return;
		if (draws == null) draws = new Draws();
		Vec3 cam = camera.getPosition();
		HUNTS.forEach((id, h) -> {
			Entity e = SpiritFx.entity(id);
			for (int i = 0; i < h.riders.length; i++) {
				Rider r = h.riders[i];
				if (h.over < 0 && now - h.born < r.late) continue;
				Vec3 at = i == 0 && e != null && h.over < 0 ? e.getPosition(partial) : r.atO.lerp(r.at, partial);
				if (at.distanceToSqr(cam) > 96 * 96 || i > 0 && SpiritDraw.inTheWay(at, 2.6, cam, 1.7)) continue;
				int light = SpiritDraw.light(at.add(0, 1, 0));
				pose.pushPose();
				pose.translate(at.x - cam.x, at.y - cam.y, at.z - cam.z);
				pose.mulPose(Axis.YP.rotationDegrees(180 - Mth.rotLerp(partial, r.yawO, r.yaw)));
				// (GeoObjectRenderer moves it to the middle of a block)
				pose.translate(-0.5, -0.51, -0.5);
				draws.render(pose, r, buffers, null, null, LightTexture.pack(Math.max(8, LightTexture.block(light)), LightTexture.sky(light)), partial);
				pose.popPose();
			}
		});
	}
}
