package com.toast.aurapoints.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.toast.aurapoints.ability.Flash;
import com.toast.aurapoints.ability.Spore;
import com.toast.aurapoints.client.SporeMotion.Moment;
import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.ClientTickEvent;
import com.toast.aurapoints.shim.neoforge.client.event.MovementInputUpdateEvent;
import com.toast.aurapoints.shim.neoforge.client.event.RenderLevelStageEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * CLIENT ONLY. Everything of the Spore branch that is seen (ability/Spore, FxPacket.SPORE): puffballs, clouds, the mushrooms on the ground, what
 * grows on the infected, sinking into the roots and coming out of them, Bad Trip's false copies, and a marker at each of your own mushrooms (the
 * bright one is where Root Network goes). How the models move is in client/SporeMotion, the Overgrown crust in client/SporeLayer.
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class SporeFx {

	private SporeFx() {
	}

	/** A mushroom, or a burst that is still to be seen. */
	private static final class Cap {
		int owner, born, reacted = -100, gone = -1, until;
		SporeMotion model;
		Vec3 at;
		float yaw, size = 1;
		/** Root Network can come out here. */
		boolean exit, eaten;
	}

	private static final class Ball {
		int owner, age, born, until;
		Vec3 at, old, v;
		float size = 1;
	}

	private record Cloud(int owner, Vec3 at, double radius, int until) {
	}

	/** What grows on somebody. */
	private static final class Ill {
		int owner, stage, until, sprouted, tripping, hijacked, popped = -1, cured = -1, sprouts;
		/** Since when each of the small caps has been there. */
		final int[] born = new int[SPOTS];
	}

	/** Somebody on the way through the roots. */
	private static final class Root {
		boolean out;
		int since, ticks;
	}

	static final class Crust {
		int owner, born, hit = -100, until;
		float left = 1;
		boolean thick;
		final int[] broken = {-1, -1, -1, -1, -1};

		/** Null: this piece has come off (or not grown yet). */
		Moment moment(int piece, float partial) {
			float now = clock + partial, age = now - born - (piece == SporeLayer.BODY ? 0 : piece >= SporeLayer.ARM_RIGHT ? 2 : 4);
			float off = broken[piece] < 0 ? -1 : now - broken[piece];
			return age < 0 || off > SporeMotion.CRUST.vanish ? null : new Moment(age, now - hit, off);
		}
	}

	private static final int SPOTS = 7;
	/** How deep somebody sinks into the ground, and how far your own eyes go down (not under it: you would see the caves). */
	private static final float DEEP = 2.0f, EYES = 1.25f;
	private static final Map<Integer, Cap> CAPS = new HashMap<>();
	private static final Map<Integer, Ball> BALLS = new HashMap<>();
	private static final Map<Integer, Cloud> CLOUDS = new HashMap<>();
	private static final Map<Integer, Ill> ILL = new HashMap<>();
	private static final Map<Integer, Root> ROOTS = new HashMap<>();
	private static final Map<Integer, Crust> CRUSTS = new HashMap<>();
	/** Caps that aren't the server's: the way in and out of the ground. */
	private static final List<Cap> EXTRA = new ArrayList<>();
	private static int clock, copies, copiesAt, stumble, stumbleAt;
	private static double range = 64;
	private static final DustParticleOptions SPORES = new DustParticleOptions(new Vector3f(0.66f, 0.75f, 0.42f), 2.1f), PALE = new DustParticleOptions(new Vector3f(0.83f, 0.86f, 0.62f), 1.4f),
			DREAM = new DustParticleOptions(new Vector3f(0.74f, 0.42f, 0.86f), 0.9f);

	private static double num(String[] p, int i) {
		return Double.parseDouble(p[i]);
	}

	private static int whole(String[] p, int i) {
		return Integer.parseInt(p[i]);
	}

	private static Vec3 vec(String[] p, int i) {
		return new Vec3(num(p, i), num(p, i + 1), num(p, i + 2));
	}

	public static void onPacket(int owner, String text) {
		String[] p = text.split(",");
		try {
			switch (p[0]) {
				case "ball" -> ball(owner, p);
				case "cloud" -> CLOUDS.put(whole(p, 1), new Cloud(owner, vec(p, 2), num(p, 5), clock + whole(p, 6)));
				case "cap" -> cap(owner, p);
				case "used" -> {
					Cap c = CAPS.get(whole(p, 1));
					if (c != null) c.reacted = clock;
				}
				case "gone" -> gone(whole(p, 1), p[2].equals("1"));
				case "ill" -> ill(owner, p);
				case "pop" -> {
					Ill i = ILL.get(whole(p, 1));
					if (i != null) i.popped = clock;
				}
				case "root" -> root(owner, p);
				case "crust" -> crust(owner, p);
				case "crusthit" -> {
					Crust c = CRUSTS.get(whole(p, 1));
					if (c != null) c.hit = clock;
				}
				case "range" -> range = num(p, 1);
				case "copies" -> {
					if (clock >= copies) copiesAt = clock;
					copies = clock + whole(p, 1);
				}
				case "stumble" -> {
					stumbleAt = clock;
					stumble = clock + whole(p, 1);
				}
				case "over" -> over(owner);
				default -> {
				}
			}
		} catch (NumberFormatException | ArrayIndexOutOfBoundsException ignored) {
			// not one of ours
		}
	}

	private static void ball(int owner, String[] p) {
		Ball b = BALLS.computeIfAbsent(whole(p, 1), i -> new Ball());
		boolean fresh = b.at == null;
		b.owner = owner;
		if (fresh) {
			b.born = clock;
			b.old = b.at = vec(p, 2);
		} else b.at = vec(p, 2);
		b.v = vec(p, 5);
		b.age = whole(p, 8);
		b.size = (float) Mth.clamp(num(p, 9), 0.5, 2);
		b.until = clock + 170;
	}

	private static void cap(int owner, String[] p) {
		Cap c = CAPS.computeIfAbsent(whole(p, 1), i -> new Cap());
		if (c.model == null) {
			c.model = switch (p[2]) {
				case "bounce" -> SporeMotion.BOUNCE;
				case "trap" -> SporeMotion.TRAP;
				case "trip" -> SporeMotion.TRIP;
				default -> SporeMotion.HEALING;
			};
			c.size = p[2].equals("feed") ? 1.25f : p[2].equals("heal") ? 0.8f : p[2].equals("trip") ? 1.15f : 1;
			c.exit = !p[2].equals("heal");
			c.born = clock - whole(p, 8);
		}
		c.owner = owner;
		c.at = vec(p, 3);
		c.yaw = (float) num(p, 6);
		c.until = clock + 60;
	}

	private static void gone(int id, boolean used) {
		Ball b = BALLS.remove(id);
		if (b != null) {
			Cap burst = new Cap();
			burst.owner = b.owner;
			burst.model = SporeMotion.PUFFBALL;
			// the cloud is there already: the last moments of the swelling are enough
			burst.reacted = clock - 1;
			burst.born = clock - 100;
			burst.gone = clock;
			burst.eaten = true;
			burst.size = b.size;
			burst.at = b.at.add(0, -0.34 * b.size, 0);
			EXTRA.add(burst);
			return;
		}
		Cap c = CAPS.remove(id);
		if (c == null) return;
		if (used) c.reacted = clock;
		vanish(c, used && c.model == SporeMotion.TRAP ? 5 : 0, used && c.model == SporeMotion.HEALING);
	}

	/** {@code eaten}: gone with its last move, without shrinking away. */
	private static void vanish(Cap c, int later, boolean eaten) {
		c.gone = clock + later;
		c.eaten = eaten;
		c.exit = false;
		EXTRA.add(c);
	}

	private static void ill(int owner, String[] p) {
		int id = whole(p, 1), stage = Math.min(3, whole(p, 2));
		if (stage <= 0) {
			Ill i = ILL.get(id);
			if (i != null && i.cured < 0) i.cured = clock;
			return;
		}
		Ill i = ILL.get(id);
		if (i == null || i.cured >= 0) ILL.put(id, i = new Ill());
		i.owner = owner;
		int sprouted = whole(p, 4);
		if (sprouted > 0 && clock >= i.sprouted) i.sprouts = clock;
		// two small ones a stage, one after the other
		for (int k = i.stage * 2; k < stage * 2; k++) i.born[k] = clock + (k - i.stage * 2) * 2;
		i.stage = Math.max(i.stage, stage);
		i.until = clock + whole(p, 3) + 30;
		i.sprouted = sprouted > 0 ? clock + sprouted : 0;
		i.tripping = clock + whole(p, 5);
		i.hijacked = clock + whole(p, 6);
	}

	private static void root(int owner, String[] p) {
		if (p[1].equals("off")) {
			ROOTS.remove(owner);
			for (Cap c : new ArrayList<>(EXTRA)) if (c.owner == owner && c.model == SporeMotion.ROOT && c.gone > clock) c.gone = clock;
			return;
		}
		Root r = new Root();
		r.out = p[1].equals("out");
		r.since = clock;
		r.ticks = Math.max(1, whole(p, 2));
		ROOTS.put(owner, r);
		Vec3 exit = vec(p, 3);
		if (r.out) {
			for (Cap c : EXTRA) if (c.owner == owner && c.model == SporeMotion.ROOT && c.at.distanceToSqr(exit) < 0.1) {
				c.reacted = clock;
				c.gone = clock + r.ticks - 1;
				return;
			}
			way(owner, exit, clock - 100, clock + r.ticks - 1).reacted = clock;
			return;
		}
		Entity e = entity(owner);
		if (e != null) way(owner, e.position(), clock, clock + r.ticks);
		// it is up when you get there
		way(owner, exit, clock + Math.max(0, r.ticks - SporeMotion.ROOT.appear), clock + r.ticks + 20);
	}

	private static Cap way(int owner, Vec3 at, int born, int gone) {
		Cap c = new Cap();
		c.owner = owner;
		c.model = SporeMotion.ROOT;
		c.at = at;
		c.born = born;
		c.gone = gone;
		EXTRA.add(c);
		return c;
	}

	private static void crust(int owner, String[] p) {
		int id = whole(p, 1);
		float left = (float) num(p, 2);
		Crust c = CRUSTS.get(id);
		if (left <= 0) {
			if (c != null) shed(c, 0);
			return;
		}
		if (c == null || c.broken[SporeLayer.BODY] >= 0) {
			CRUSTS.put(id, c = new Crust());
			c.born = clock;
		}
		c.owner = owner;
		c.thick = p[3].equals("1");
		c.until = clock + whole(p, 4) + 20;
		c.left = left;
		shed(c, left);
	}

	/** The less it still takes, the fewer pieces are left; one falls off after the other. */
	private static void shed(Crust c, float left) {
		int late = 0;
		for (int i = 0; i < SporeLayer.PIECES; i++) if (c.broken[i] < 0 && left < (SporeLayer.PIECES - 1 - i) / (float) SporeLayer.PIECES + 0.001f) c.broken[i] = clock + late++;
	}

	private static void over(int owner) {
		for (var it = CAPS.values().iterator(); it.hasNext(); ) {
			Cap c = it.next();
			if (c.owner != owner) continue;
			it.remove();
			vanish(c, 0, false);
		}
		BALLS.values().removeIf(b -> b.owner == owner);
		CLOUDS.values().removeIf(c -> c.owner == owner);
		for (Ill i : ILL.values()) if (i.owner == owner && i.cured < 0) i.cured = clock;
		for (Crust c : CRUSTS.values()) if (c.owner == owner) shed(c, 0);
		ROOTS.remove(owner);
	}

	private static Entity entity(int id) {
		var level = Minecraft.getInstance().level;
		return level == null ? null : level.getEntity(id);
	}

	static Crust crust(int id) {
		return CRUSTS.isEmpty() ? null : CRUSTS.get(id);
	}

	// ---------------------------------------------------------------
	// Through the roots, stumbling
	// ---------------------------------------------------------------

	/** 0 = on the ground, 1 = all the way in it. */
	private static float under(int id, float partial) {
		Root r = ROOTS.isEmpty() ? null : ROOTS.get(id);
		if (r == null) return 0;
		float t = clock + partial - r.since;
		if (!r.out) return ease((t - 2) / Math.max(1, r.ticks - 2));
		// out at the third tick, with a little hop at the top
		float u = Mth.clamp((t - 2) / r.ticks, 0, 1);
		return 1 - u * u * (3 - 2 * u) - 0.09f * Mth.sin(Mth.PI * Mth.clamp((u - 0.55f) / 0.45f, 0, 1));
	}

	/** PlayerRendererMixin: how far down they are drawn. */
	public static double sunk(Entity e, float partial) {
		return ROOTS.isEmpty() ? 0 : -DEEP * under(e.getId(), partial);
	}

	/** CameraMixin: your own eyes go down with you, but stay above the ground. */
	public static float cameraStep(Entity e, float partial) {
		return ROOTS.isEmpty() || !Minecraft.getInstance().options.getCameraType().isFirstPerson() ? 0 : -EYES * Mth.clamp(under(e.getId(), partial), 0, 1);
	}

	@SubscribeEvent
	public static void onMovementInput(MovementInputUpdateEvent event) {
		var mc = Minecraft.getInstance();
		if (mc.player == null || event.getEntity() != mc.player) return;
		var input = event.getInput();
		Root r = ROOTS.get(mc.player.getId());
		if (r != null && (!r.out || clock - r.since < 4)) {
			input.forwardImpulse = input.leftImpulse = 0;
			input.up = input.down = input.left = input.right = input.jumping = false;
		} else if (clock < stumble) {
			// the legs go their own way: what you press comes out turned, and they never stand still
			float t = clock - stumbleAt, turn = 1.9f * Mth.sin(t * 0.55f + 0.6f), forward = input.forwardImpulse * 0.6f + 0.55f, left = input.leftImpulse * 0.6f;
			input.forwardImpulse = forward * Mth.cos(turn) - left * Mth.sin(turn);
			input.leftImpulse = forward * Mth.sin(turn) + left * Mth.cos(turn);
			input.jumping = false;
		}
	}

	// ---------------------------------------------------------------
	// Ticks
	// ---------------------------------------------------------------

	@SubscribeEvent
	public static void onClientTick(ClientTickEvent.Post event) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null) {
			CAPS.clear();
			BALLS.clear();
			CLOUDS.clear();
			ILL.clear();
			ROOTS.clear();
			CRUSTS.clear();
			EXTRA.clear();
			copies = stumble = 0;
			return;
		}
		if (mc.isPaused()) return;
		clock++;
		for (var it = CAPS.values().iterator(); it.hasNext(); ) {
			Cap c = it.next();
			if (clock < c.until) continue;
			// out of reach of its caster's news
			it.remove();
			vanish(c, 0, false);
		}
		EXTRA.removeIf(c -> clock > c.gone + (c.eaten ? c.model.react : c.model.vanish));
		BALLS.values().removeIf(b -> clock >= b.until);
		for (Ball b : BALLS.values()) fly(mc.level, b);
		CLOUDS.values().removeIf(c -> clock >= c.until);
		for (Cloud c : CLOUDS.values()) drift(mc.level, c);
		ROOTS.values().removeIf(r -> clock - r.since > r.ticks + (r.out ? 3 : 15));
		CRUSTS.values().removeIf(c -> clock >= c.until || c.broken[SporeLayer.BODY] >= 0 && clock - c.broken[SporeLayer.BODY] > 12);
		ILL.values().removeIf(i -> clock >= i.until || i.cured >= 0 && clock - i.cured > SporeMotion.SPROUT.vanish + 8);
		for (var en : ILL.entrySet()) if (en.getValue().cured < 0 && mc.level.getEntity(en.getKey()) instanceof LivingEntity e && visible(mc, e)) shed(mc.level, e, en.getValue());
	}

	private static boolean visible(Minecraft mc, LivingEntity e) {
		return e.isAlive() && !e.isInvisible() && !(e == mc.player && mc.options.getCameraType().isFirstPerson());
	}

	/** The same flight as ability/Spore; at a wall it waits for the server's word. */
	private static void fly(ClientLevel level, Ball b) {
		b.old = b.at;
		b.age++;
		b.v = b.v.add(0, -Spore.GRAVITY, 0);
		Vec3 to = b.at.add(b.v);
		Entity any = level.getEntity(b.owner) != null ? level.getEntity(b.owner) : Minecraft.getInstance().player;
		var wall = level.clip(new ClipContext(b.at, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, any));
		if (wall.getType() != HitResult.Type.MISS) {
			to = wall.getLocation();
			b.v = Vec3.ZERO;
		}
		if (level.random.nextFloat() < AuraClientConfig.effectKeep()) level.addParticle(PALE, b.at.x, b.at.y, b.at.z, 0, 0, 0);
		b.at = to;
	}

	/** Thick at the edge near the ground, so you see where it ends; thin inside, so you see who is in it. */
	private static void drift(ClientLevel level, Cloud c) {
		var r = level.random;
		float n = (float) (c.radius * c.radius * 1.9) * AuraClientConfig.effectKeep() * Mth.clamp((c.until - clock) / 15f, 0.15f, 1);
		for (int i = (int) n + (r.nextFloat() < n % 1 ? 1 : 0); i > 0; i--) {
			double turn = r.nextDouble() * Math.PI * 2, up, far;
			if (r.nextInt(3) == 0) {
				up = (r.nextDouble() * 0.35 - 0.05) * c.radius;
				far = Math.sqrt(c.radius * c.radius - up * up);
			} else {
				up = (r.nextDouble() * 1.1 - 0.35) * c.radius;
				far = Math.sqrt(Math.max(0, c.radius * c.radius - up * up)) * Math.sqrt(r.nextDouble());
			}
			Vec3 at = c.at.add(Math.cos(turn) * far, up, Math.sin(turn) * far);
			if (!level.getBlockState(BlockPos.containing(at)).getCollisionShape(level, BlockPos.containing(at)).isEmpty()) continue;
			if (r.nextInt(5) == 0) level.addParticle(ParticleTypes.SPORE_BLOSSOM_AIR, at.x, at.y, at.z, 0, 0, 0);
			else level.addParticle(r.nextInt(3) == 0 ? PALE : SPORES, at.x, at.y, at.z, 0, 0.01, 0);
		}
	}

	private static void shed(ClientLevel level, LivingEntity e, Ill i) {
		var r = level.random;
		if (r.nextFloat() > AuraClientConfig.effectKeep()) return;
		double w = e.getBbWidth();
		if (r.nextInt(9 - 2 * i.stage) == 0) level.addParticle(PALE, e.getX() + (r.nextDouble() - 0.5) * w * 1.4, e.getY() + r.nextDouble() * e.getBbHeight(), e.getZ() + (r.nextDouble() - 0.5) * w * 1.4, 0, -0.02, 0);
		if (clock >= i.tripping) return;
		// round and round the head
		double turn = clock * 0.45;
		for (int k = 0; k < 2; k++, turn += Math.PI) level.addParticle(DREAM, e.getX() + Math.cos(turn) * (w * 0.5 + 0.25), e.getEyeY() + 0.35, e.getZ() + Math.sin(turn) * (w * 0.5 + 0.25), 0, 0, 0);
	}

	private static float ease(float t) {
		t = Mth.clamp(t, 0, 1);
		return t * t * (3 - 2 * t);
	}

	// ---------------------------------------------------------------
	// Drawing
	// ---------------------------------------------------------------

	@SubscribeEvent
	public static void onRenderLevel(RenderLevelStageEvent event) {
		if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || CAPS.isEmpty() && EXTRA.isEmpty() && BALLS.isEmpty() && ILL.isEmpty() && clock >= copies) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null) return;
		Vec3 cam = event.getCamera().getPosition();
		float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false), now = clock + partial;
		PoseStack pose = event.getPoseStack();
		MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
		for (Cap c : CAPS.values()) cap(mc.level, c, pose, buffers, cam, now);
		boolean eyes = mc.options.getCameraType().isFirstPerson();
		// the one you come out of yourself would fill the screen
		for (Cap c : EXTRA) if (!(eyes && c.model == SporeMotion.ROOT && c.reacted > 0 && c.owner == mc.player.getId() && cam.distanceToSqr(c.at) < 4 * 4)) cap(mc.level, c, pose, buffers, cam, now);
		for (Ball b : BALLS.values()) {
			Vec3 at = b.old.lerp(b.at, partial);
			float size = b.size * 0.75f * ease((now - b.born + 1) / 4);
			pose.pushPose();
			pose.translate(at.x - cam.x, at.y - cam.y, at.z - cam.z);
			pose.mulPose(Axis.YP.rotation((float) Mth.atan2(b.v.x, b.v.z)));
			pose.mulPose(Axis.XP.rotationDegrees((b.age + partial) * 18));
			pose.scale(size, size, size);
			pose.translate(0, -5.5f / 16, 0);
			SporeMotion.PUFFBALL.draw(pose, buffers, LevelRenderer.getLightColor(mc.level, BlockPos.containing(at)), new Moment(100, -1, -1));
			pose.popPose();
		}
		for (var en : ILL.entrySet()) {
			if (!(mc.level.getEntity(en.getKey()) instanceof LivingEntity e) || e.isInvisible() || e == mc.player && mc.options.getCameraType().isFirstPerson()) continue;
			grown(mc.level, e, en.getValue(), pose, buffers, cam, partial, now);
			if (en.getValue().owner == mc.player.getId() && en.getValue().cured < 0 && e.isAlive() && e != mc.player && AuraClientConfig.SPORE_MARKERS.get() && !mc.options.hideGui) stage(event, e, en.getValue(), pose, buffers, cam, partial);
		}
		if (clock < copies) copies(mc, pose, buffers, cam, partial, now);
		if (AuraClientConfig.SPORE_MARKERS.get() && !mc.options.hideGui) markers(event, pose, buffers, cam, partial);
		buffers.endBatch();
	}

	private static void cap(ClientLevel level, Cap c, PoseStack pose, MultiBufferSource buffers, Vec3 cam, float now) {
		if (now < c.born || c.at.distanceToSqr(cam) > 128 * 128) return;
		float gone = c.gone < 0 || now < c.gone ? -1 : now - c.gone;
		if (gone > (c.eaten ? c.model.react : c.model.vanish)) return;
		pose.pushPose();
		pose.translate(c.at.x - cam.x, c.at.y - cam.y, c.at.z - cam.z);
		pose.mulPose(Axis.YP.rotationDegrees(c.yaw));
		pose.scale(c.size, c.size, c.size);
		c.model.draw(pose, buffers, LevelRenderer.getLightColor(level, BlockPos.containing(c.at.add(0, 0.3, 0))), new Moment(now - c.born, now - c.reacted, c.eaten ? -1 : gone));
		pose.popPose();
	}

	/** Two small caps a stage on their body; Sprout makes them big; one that is hijacked wears one on the head. */
	private static void grown(ClientLevel level, LivingEntity e, Ill i, PoseStack pose, MultiBufferSource buffers, Vec3 cam, float partial, float now) {
		Vec3 at = e.getPosition(partial);
		if (at.distanceToSqr(cam) > 96 * 96) return;
		int light = LevelRenderer.getLightColor(level, BlockPos.containing(at.add(0, e.getBbHeight() * 0.6, 0)));
		float w = e.getBbWidth(), h = e.getBbHeight(), big = Mth.clamp(Math.max(w, h * 0.4f), 0.35f, 2.2f);
		float sprouted = i.sprouts == 0 ? 0 : ease((now - i.sprouts) / 6) * ease((i.sprouted - now) / 8 + (i.cured >= 0 ? 1 : 0));
		// they lie down with somebody who dies, as LivingEntityRenderer does it
		float fall = e.deathTime > 0 ? Math.min(1, Mth.sqrt(Math.max(0, (e.deathTime + partial - 1) / 20 * 1.6f))) * 90 : 0;
		pose.pushPose();
		pose.translate(at.x - cam.x, at.y - cam.y, at.z - cam.z);
		pose.mulPose(Axis.YP.rotationDegrees(180 - Mth.rotLerp(partial, e.yBodyRotO, e.yBodyRot)));
		if (fall > 0) pose.mulPose(Axis.ZP.rotationDegrees(fall));
		for (int k = 0; k < i.stage * 2; k++) {
			Moment m = moment(i, i.born[k], k, now);
			if (m == null) continue;
			// round the body, from the chest up and down in turn
			float turn = k * 137.5f + e.getId() * 53, up = 0.38f + 0.5f * (k * 0.618f + 0.35f) % 0.5f, size = big * (0.5f + 0.45f * sprouted) * (1 - 0.06f * (k % 3));
			pose.pushPose();
			pose.translate(0, h * up, 0);
			pose.mulPose(Axis.YP.rotationDegrees(turn));
			pose.translate(0, 0, w * 0.38f);
			pose.mulPose(Axis.XP.rotationDegrees(50));
			pose.scale(size, size, size);
			SporeMotion.SPROUT.draw(pose, buffers, light, m);
			pose.popPose();
		}
		float crown = ease((i.hijacked - now) / 6);
		if (crown > 0 && i.cured < 0) {
			pose.translate(0, h * 0.97f, 0);
			pose.mulPose(Axis.ZP.rotationDegrees(7 * Mth.sin(now * 0.35f)));
			float size = big * 0.95f * crown;
			pose.scale(size, size, size);
			SporeMotion.SPROUT.draw(pose, buffers, light, new Moment(now + e.getId(), -1, -1));
		}
		pose.popPose();
	}

	/** Null: not there yet, or gone. */
	private static Moment moment(Ill i, int born, int k, float now) {
		if (now < born) return null;
		if (i.popped >= 0 && now - i.popped < 12) return now - i.popped > SporeMotion.SPROUT.react ? null : new Moment(now - born, now - i.popped, -1);
		float cured = i.cured < 0 ? -1 : now - i.cured - k;
		return cured > SporeMotion.SPROUT.vanish ? null : new Moment(now - born, -1, cured);
	}

	/** For the caster: how far it has got, above their head (not through walls). */
	private static void stage(RenderLevelStageEvent event, LivingEntity e, Ill i, PoseStack pose, MultiBufferSource buffers, Vec3 cam, float partial) {
		Vec3 at = e.getPosition(partial).add(0, e.getBbHeight() + 0.45, 0).subtract(cam);
		double far = at.length();
		if (far > 48 || far < 0.5) return;
		float s = 0.024f * (float) Mth.clamp(far / 10, 1, 2.2);
		Font font = Minecraft.getInstance().font;
		String pips = "●".repeat(i.stage) + "○".repeat(3 - i.stage);
		pose.pushPose();
		pose.translate(at.x, at.y, at.z);
		pose.mulPose(event.getCamera().rotation());
		pose.scale(s, -s, s);
		font.drawInBatch(pips, -font.width(pips) / 2f, -4, i.stage == 3 ? 0xFFE6F08A : 0xFFA9C06A, true, pose.last().pose(), buffers, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
		pose.popPose();
	}

	/** Bad Trip on yourself: whoever is near comes apart into three, and only one of them is real. */
	private static void copies(Minecraft mc, PoseStack pose, MultiBufferSource buffers, Vec3 cam, float partial, float now) {
		float wide = 2.3f * ease((now - copiesAt) / 12) * ease((copies - now) / 12);
		if (wide < 0.05f) return;
		List<LivingEntity> near = mc.level.getEntitiesOfClass(LivingEntity.class, mc.player.getBoundingBox().inflate(20),
				e -> e != mc.player && e.isAlive() && !e.isInvisible() && !e.isSpectator() && !(e instanceof ArmorStand) && e != mc.player.getVehicle());
		near.sort(Comparator.comparingDouble(e -> e.distanceToSqr(mc.player)));
		for (LivingEntity e : near.subList(0, Math.min(4, near.size()))) {
			Vec3 at = e.getPosition(partial).subtract(cam);
			for (int k = 0; k < 2; k++) {
				double turn = e.getId() * 1.7 + k * 2.3 + now * 0.035 * (k == 0 ? 1 : -1);
				double far = wide * (0.8 + 0.25 * Mth.sin(now * 0.08f + k * 2 + e.getId()));
				mc.getEntityRenderDispatcher().render(e, at.x + Math.cos(turn) * far, at.y, at.z + Math.sin(turn) * far, Mth.rotLerp(partial, e.yRotO, e.getYRot()), partial, pose, buffers,
						mc.getEntityRenderDispatcher().getPackedLightCoords(e, partial));
			}
		}
	}

	/** Your own mushrooms, seen through everything: the bright one, with the way to it, is where Root Network goes. */
	private static void markers(RenderLevelStageEvent event, PoseStack pose, MultiBufferSource buffers, Vec3 cam, float partial) {
		Minecraft mc = Minecraft.getInstance();
		List<Vec3> spots = new ArrayList<>();
		Vec3 me = mc.player.position();
		for (Cap c : CAPS.values()) if (c.exit && c.owner == mc.player.getId() && c.at.distanceToSqr(me) <= range * range && c.at.distanceToSqr(me) > 1.6 * 1.6) spots.add(c.at);
		if (spots.isEmpty()) return;
		int go = Flash.nearest(mc.player.getEyePosition(partial), mc.player.getViewVector(partial), spots);
		Font font = mc.font;
		for (int i = 0; i < spots.size(); i++) {
			Vec3 to = spots.get(i).add(0, 1.0, 0).subtract(cam);
			double far = to.length();
			if (far < 2) continue;
			// always the same size, and near enough to be on screen at any render distance
			double near = Math.min(far, 40);
			to = to.scale(near / far);
			float s = (float) near * (i == go ? 0.0042f : 0.003f);
			pose.pushPose();
			pose.translate(to.x, to.y, to.z);
			pose.mulPose(event.getCamera().rotation());
			pose.scale(s, -s, s);
			String mark = i == go ? "●" : "○";
			font.drawInBatch(mark, -font.width(mark) / 2f, -4, i == go ? 0xFFB9EC62 : 0xFF8FA866, false, pose.last().pose(), buffers, Font.DisplayMode.SEE_THROUGH, 0, LightTexture.FULL_BRIGHT);
			if (i == go && far > 8) {
				String way = Math.round(far) + " m";
				font.drawInBatch(way, -font.width(way) / 2f, -15, 0xFFE2F5BC, false, pose.last().pose(), buffers, Font.DisplayMode.SEE_THROUGH, 0, LightTexture.FULL_BRIGHT);
			}
			pose.popPose();
		}
	}
}
