package com.toast.aurapoints.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.toast.aurapoints.ability.Incandescent;
import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.ClientTickEvent;
import com.toast.aurapoints.shim.neoforge.client.event.RenderLevelStageEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * CLIENT ONLY. Everything of the Incandescent branch that is seen (ability/Incandescent, FxPacket.WHITE): the white fire on a
 * weapon, the caught fire circling its holder, the Long Blade, comets, the Lodestar, the streak and the body of light. All of it
 * is opaque models drawn at full brightness, so it looks the same under shaders.
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class WhiteFire {

	private WhiteFire() {
	}

	private static final ResourceLocation BODY = ResourceLocation.fromNamespaceAndPath("aurapoints", "textures/entity/incandescent_body.png");
	/** Always the wide model: the texture is made for it. */
	private static final PlayerSkin SKIN = new PlayerSkin(BODY, null, null, null, PlayerSkin.Model.WIDE, true);

	/** What one player shows; the ticks are {@link #clock}, below it = over. */
	private static final class Look {
		int blade, light, fire, fireUntil;
		int sweepAt = -100;
		float range, angle;
		Vec3 streakFrom, streakTo;
		int streakUntil;
		Vec3 star;
		int starAt, starUntil;
	}

	private static final class Comet {
		int owner, id, left;
		Vec3 at, old, dir;
		double speed;
		float size;
	}

	private static final Map<Integer, Look> LOOKS = new HashMap<>();
	private static final List<Comet> COMETS = new ArrayList<>();
	private static int clock;

	/** Your own White Heat (0..1), and until when you are burnt out. */
	static float heat, heatO;
	private static float heatTo;
	private static int burntUntil, burntTicks;

	/** How many fires you hold. */
	static int ownFire() {
		Minecraft mc = Minecraft.getInstance();
		Look l = mc.player == null ? null : LOOKS.get(mc.player.getId());
		return l == null || clock >= l.fireUntil ? 0 : l.fire;
	}

	/** 1 = just burnt out .. 0 = over it. */
	static float burnt(float partial) {
		return burntTicks <= 0 ? 0 : Mth.clamp((burntUntil - clock - partial) / burntTicks, 0, 1);
	}

	/** They are nothing but light at the moment. */
	public static boolean isLight(Entity e) {
		if (LOOKS.isEmpty() || e == null) return false;
		Look l = LOOKS.get(e.getId());
		return l != null && clock < l.light;
	}

	/** Their skin while they are light (mixin/AbstractClientPlayerMixin), null = their own. */
	public static PlayerSkin skin(Entity e) {
		return isLight(e) ? SKIN : null;
	}

	private static double num(String[] p, int i) {
		return Double.parseDouble(p[i]);
	}

	public static void onPacket(int entityId, String text) {
		String[] p = text.split(",");
		try {
			switch (p[0]) {
				case "heat" -> heatTo = Mth.clamp(Integer.parseInt(p[1]) / 1000f, 0, 1);
				case "burnt" -> {
					burntTicks = Integer.parseInt(p[1]);
					burntUntil = clock + burntTicks;
				}
				case "boom" -> boom(entityId, p);
				case "comet" -> {
					Comet c = new Comet();
					c.owner = entityId;
					c.id = Integer.parseInt(p[1]);
					c.at = c.old = new Vec3(num(p, 2), num(p, 3), num(p, 4));
					c.dir = new Vec3(num(p, 5), num(p, 6), num(p, 7));
					c.speed = num(p, 8);
					c.size = (float) num(p, 9);
					// it hits something long before that; only if the word of it never comes
					c.left = 60;
					COMETS.add(c);
				}
				default -> look(LOOKS.computeIfAbsent(entityId, k -> new Look()), entityId, p);
			}
		} catch (NumberFormatException | ArrayIndexOutOfBoundsException ignored) {
			// not one of ours
		}
	}

	private static void look(Look l, int entityId, String[] p) {
		switch (p[0]) {
			// a little longer than the server says: it repeats itself every second and tells when it is over
			case "blade" -> l.blade = until(Integer.parseInt(p[1]));
			case "light" -> l.light = until(Integer.parseInt(p[1]));
			case "fire" -> {
				l.fire = Integer.parseInt(p[1]);
				l.fireUntil = l.fire > 0 ? clock + 30 : clock;
			}
			case "sweep" -> {
				l.range = (float) num(p, 1);
				l.angle = (float) num(p, 2);
				l.sweepAt = clock;
			}
			case "streak" -> {
				Entity e = entity(entityId);
				if (e == null) return;
				l.streakFrom = l.streakTo = e.position().add(0, 1, 0);
				l.streakUntil = clock + Integer.parseInt(p[1]);
			}
			case "star" -> {
				int ticks = Integer.parseInt(p[4]);
				if (ticks <= 0) {
					if (l.star != null && clock < l.starUntil) spray(l.star, 24, 0.22);
					l.starUntil = clock;
					l.star = null;
					return;
				}
				if (l.star == null) l.starAt = clock;
				l.star = new Vec3(num(p, 1), num(p, 2), num(p, 3));
				l.starUntil = clock + ticks + 5;
			}
			default -> {
			}
		}
	}

	private static int until(int ticks) {
		return ticks <= 0 ? clock : clock + ticks + 5;
	}

	private static Entity entity(int id) {
		var level = Minecraft.getInstance().level;
		return level == null ? null : level.getEntity(id);
	}

	private static void spray(Vec3 at, int n, double speed) {
		var level = Minecraft.getInstance().level;
		if (level == null) return;
		var r = level.random;
		float keep = AuraClientConfig.effectKeep();
		for (int i = 0; i < n; i++) {
			if (r.nextFloat() > keep) continue;
			level.addParticle(i % 3 == 0 ? ParticleTypes.FLAME : ParticleTypes.END_ROD, at.x, at.y, at.z, r.nextGaussian() * speed, r.nextGaussian() * speed, r.nextGaussian() * speed);
		}
	}

	private static void boom(int owner, String[] p) {
		int id = Integer.parseInt(p[1]);
		COMETS.removeIf(c -> c.owner == owner && c.id == id);
		double r = num(p, 5);
		if (r <= 0) return;
		spray(new Vec3(num(p, 2), num(p, 3), num(p, 4)), (int) (20 + r * 12), 0.05 + r * 0.05);
	}

	@SubscribeEvent
	public static void onClientTick(ClientTickEvent.Post event) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null) {
			LOOKS.clear();
			COMETS.clear();
			heat = heatO = heatTo = 0;
			burntTicks = 0;
			return;
		}
		if (mc.isPaused()) return;
		clock++;
		heatO = heat;
		heat += (heatTo - heat) * 0.35f;
		if (Math.abs(heatTo - heat) < 0.002f) heat = heatTo;
		var rnd = mc.level.random;
		float keep = AuraClientConfig.effectKeep();
		COMETS.removeIf(c -> --c.left <= 0);
		for (Comet c : COMETS) {
			c.old = c.at;
			c.at = c.at.add(c.dir.scale(c.speed));
			if (rnd.nextFloat() < keep) mc.level.addParticle(ParticleTypes.FLAME, c.old.x, c.old.y, c.old.z, rnd.nextGaussian() * 0.03, rnd.nextGaussian() * 0.03, rnd.nextGaussian() * 0.03);
		}
		LOOKS.entrySet().removeIf(en -> {
			Look l = en.getValue();
			return clock >= l.blade && clock >= l.light && clock >= l.fireUntil && clock >= l.starUntil && clock > l.streakUntil + 12 && clock > l.sweepAt + 40;
		});
		for (var en : LOOKS.entrySet()) {
			Look l = en.getValue();
			Entity e = mc.level.getEntity(en.getKey());
			if (e == null) continue;
			if (clock <= l.streakUntil && l.streakFrom != null) l.streakTo = e.position().add(0, 1, 0);
			// bare hands burn as well, only without a weapon there is nothing to draw the fire on
			if (clock < l.blade && e instanceof LivingEntity who && who.getMainHandItem().isEmpty() && clock % 3 == 0 && !(e == mc.player && mc.options.getCameraType().isFirstPerson())) {
				double a = (who.yBodyRot + 90) * Mth.DEG_TO_RAD;
				mc.level.addParticle(ParticleTypes.SMALL_FLAME, e.getX() - Math.sin(a) * 0.36, e.getY() + 0.75, e.getZ() + Math.cos(a) * 0.36, 0, 0.02, 0);
			}
		}
	}

	// ---------------------------------------------------------------
	// In the hand
	// ---------------------------------------------------------------

	/** After the weapon itself (mixin/ItemInHandRendererMixin): the fire on it, held just the same way. */
	public static void onItem(LivingEntity who, ItemStack stack, ItemDisplayContext how, boolean left, PoseStack pose, MultiBufferSource buffers) {
		if (LOOKS.isEmpty() || stack.isEmpty() || stack != who.getMainHandItem()) return;
		Look l = LOOKS.get(who.getId());
		if (l == null || clock >= l.blade) return;
		var models = Minecraft.getInstance().getModelManager();
		var model = models.getModel(EffectModels.WHITE_FLAME);
		if (model == models.getMissingModel()) return;
		pose.pushPose();
		model.getTransforms().getTransform(how).apply(left, pose);
		pose.translate(-0.5f, -0.5f, -0.5f);
		EffectModels.render(EffectModels.WHITE_FLAME, pose, Unshaded.of(buffers), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
		pose.popPose();
	}

	// ---------------------------------------------------------------
	// In the world
	// ---------------------------------------------------------------

	private static float ease(float t) {
		t = Mth.clamp(t, 0, 1);
		return t * t * (3 - 2 * t);
	}

	private static void draw(ModelResourceLocation model, PoseStack pose, MultiBufferSource buffers) {
		pose.translate(-0.5f, -0.5f, -0.5f);
		EffectModels.render(model, pose, Unshaded.of(buffers), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
	}

	/** +z along {@code dir} from here on. */
	private static void aim(PoseStack pose, Vec3 dir) {
		pose.mulPose(Axis.YP.rotation((float) Mth.atan2(dir.x, dir.z)));
		pose.mulPose(Axis.XP.rotation((float) -Mth.atan2(dir.y, dir.horizontalDistance())));
	}

	/** The long blade from {@code pose}'s origin along +z. */
	private static void beam(PoseStack pose, MultiBufferSource buffers, float wide, float length) {
		pose.scale(wide, wide, length);
		pose.translate(0, 0, 0.5f);
		draw(EffectModels.WHITE_BLADE, pose, buffers);
	}

	@SubscribeEvent
	public static void onRenderLevel(RenderLevelStageEvent event) {
		if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || LOOKS.isEmpty() && COMETS.isEmpty()) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return;
		Vec3 cam = event.getCamera().getPosition();
		float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false), now = clock + partial;
		PoseStack pose = event.getPoseStack();
		MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
		for (Comet c : COMETS) {
			Vec3 at = c.old.lerp(c.at, partial);
			if (at.distanceToSqr(cam) > 128 * 128) continue;
			pose.pushPose();
			pose.translate(at.x - cam.x, at.y - cam.y, at.z - cam.z);
			aim(pose, c.dir);
			pose.mulPose(Axis.ZP.rotationDegrees(now * 14));
			pose.scale(c.size, c.size, c.size);
			draw(EffectModels.WHITE_COMET, pose, buffers);
			pose.popPose();
		}
		for (var en : LOOKS.entrySet()) {
			Look l = en.getValue();
			if (l.star != null && clock < l.starUntil) star(l, pose, buffers, cam, now);
			Entity e = mc.level.getEntity(en.getKey());
			if (e == null || e.isInvisible() || e.distanceToSqr(cam) > 96 * 96) continue;
			boolean eyes = e == mc.player && mc.options.getCameraType().isFirstPerson();
			Vec3 at = e.getPosition(partial);
			if (now < l.fireUntil && l.fire > 0) orbit(l, at, eyes, pose, buffers, cam, now);
			if (now - l.sweepAt < Incandescent.WIND_UP + Incandescent.SWEEP + 4) sweep(l, e, at, eyes, pose, buffers, cam, now, partial);
			if (l.streakFrom != null && now < l.streakUntil + 8) streak(l, at, pose, buffers, cam, now);
		}
		buffers.endBatch();
	}

	private static void star(Look l, PoseStack pose, MultiBufferSource buffers, Vec3 cam, float now) {
		if (l.star.distanceToSqr(cam) > 128 * 128) return;
		float size = 1.5f * ease((now - l.starAt) / 5) * ease((l.starUntil - 5 - now) / 6 + 0.25f);
		if (!AuraClientConfig.calm()) size *= 1 + 0.08f * Mth.sin(now * 0.35f);
		if (size < 0.02f) return;
		pose.pushPose();
		pose.translate(l.star.x - cam.x, l.star.y - cam.y, l.star.z - cam.z);
		pose.mulPose(Axis.YP.rotationDegrees(now * 3));
		pose.scale(size, size, size);
		draw(EffectModels.LODESTAR, pose, buffers);
		pose.popPose();
	}

	/** The caught fires go round the one who holds them; through your own eyes lower and further out, off the crosshair. */
	private static void orbit(Look l, Vec3 at, boolean eyes, PoseStack pose, MultiBufferSource buffers, Vec3 cam, float now) {
		double wide = eyes ? 1.15 : 0.85, up = eyes ? 0.5 : 0.95;
		for (int i = 0; i < l.fire; i++) {
			double a = now * 0.17 + i * Mth.TWO_PI / l.fire;
			pose.pushPose();
			pose.translate(at.x - cam.x + Math.cos(a) * wide, at.y - cam.y + up + 0.12 * Math.sin(a * 2 + i), at.z - cam.z + Math.sin(a) * wide);
			// tail behind it
			pose.mulPose(Axis.YP.rotation((float) Mth.atan2(-Math.sin(a), Math.cos(a))));
			pose.scale(0.3f, 0.3f, 0.3f);
			draw(EffectModels.WHITE_COMET, pose, buffers);
			pose.popPose();
		}
	}

	/** The same way round and at the same time as Incandescent.tickSweep. */
	private static void sweep(Look l, Entity e, Vec3 at, boolean eyes, PoseStack pose, MultiBufferSource buffers, Vec3 cam, float now, float partial) {
		float t = now - l.sweepAt, turn = Mth.clamp((t - Incandescent.WIND_UP) / Incandescent.SWEEP, 0, 1);
		float grown = ease(t / Incandescent.WIND_UP) * (1 - ease((t - Incandescent.WIND_UP - Incandescent.SWEEP) / 4));
		if (grown < 0.02f) return;
		float yaw = e.getViewYRot(partial) + l.angle / 2 - l.angle * turn;
		double up = eyes ? e.getEyeHeight() - 0.55 : 1.15;
		pose.pushPose();
		pose.translate(at.x - cam.x, at.y - cam.y + up, at.z - cam.z);
		pose.mulPose(Axis.YP.rotationDegrees(-yaw));
		// out of the hand, not out of the chest
		pose.translate(0, 0, 0.55);
		beam(pose, buffers, 1.3f * Math.max(0.3f, grown), Math.max(0.1f, (l.range - 0.55f) * grown));
		pose.popPose();
	}

	private static void streak(Look l, Vec3 at, PoseStack pose, MultiBufferSource buffers, Vec3 cam, float now) {
		Vec3 to = now <= l.streakUntil ? at.add(0, 1, 0) : l.streakTo, way = to.subtract(l.streakFrom);
		float thin = 1 - ease((now - l.streakUntil) / 8);
		if (way.lengthSqr() < 0.05 || thin < 0.03f) return;
		pose.pushPose();
		// the thick end at the front, the point where they came from
		pose.translate(to.x - cam.x, to.y - cam.y, to.z - cam.z);
		aim(pose, way.scale(-1));
		beam(pose, buffers, 0.8f * thin, (float) way.length());
		pose.popPose();
	}
}
