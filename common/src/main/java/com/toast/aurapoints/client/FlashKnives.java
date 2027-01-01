package com.toast.aurapoints.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.toast.aurapoints.ability.Flash;
import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.ClientTickEvent;
import com.toast.aurapoints.shim.neoforge.client.event.RenderLevelStageEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * CLIENT ONLY. Everything of the Flash branch that is seen (ability/Flash, FxPacket.FLASH): the knives in the air, in walls, in
 * somebody and on the way back, the bolts you travel as, the Live Wire, the mark over whoever you tagged, the afterimages of the
 * Ultimate, and a marker at each of your own knives (the bright one is where Flash goes). Opaque models at full brightness.
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class FlashKnives {

	private FlashKnives() {
	}

	private static final class Knife {
		int id, owner, in = -1, age, fades, until;
		/** As the server keeps them: in somebody ({@link #in}) in that body's frame. */
		Vec3 at, old, dir;
		boolean phantom, back;
		double speed;
		/** The afterimage here, worked out every tick. */
		Vec3 feet;
		float yaw;
	}

	/** What one owner shows; ticks of {@link #clock}, below it = over. */
	private static final class Look {
		int wire, divert, all, allAt;
		double length;
	}

	private record Arc(Vec3 from, Vec3 to, int at) {
	}

	private static final Map<Integer, Knife> KNIVES = new HashMap<>();
	private static final Map<Integer, Look> LOOKS = new HashMap<>();
	private static final List<Arc> ARCS = new ArrayList<>();
	private static final int ARC_TICKS = 6;
	private static final float SIZE = 0.55f;
	private static int clock, tagged = -1, tagUntil, tagAt;
	private static double range = 128;

	private static double num(String[] p, int i) {
		return Double.parseDouble(p[i]);
	}

	private static Vec3 vec(String[] p, int i) {
		return new Vec3(num(p, i), num(p, i + 1), num(p, i + 2));
	}

	public static void onPacket(int owner, String text) {
		String[] p = text.split(",");
		try {
			switch (p[0]) {
				case "knife" -> knife(owner, p);
				case "back" -> {
					Knife k = KNIVES.computeIfAbsent(Integer.parseInt(p[1]), FlashKnives::blank);
					k.owner = owner;
					k.at = k.old = vec(p, 2);
					if (k.dir == null) k.dir = new Vec3(0, 1, 0);
					k.speed = num(p, 5);
					k.in = -1;
					k.age = 0;
					k.back = true;
					k.until = clock + 60;
				}
				case "gone" -> {
					Knife k = KNIVES.remove(Integer.parseInt(p[1]));
					if (k != null && !k.back) spray(pos(k, 1), 5, 0.08);
				}
				case "arc" -> ARCS.add(new Arc(vec(p, 1), vec(p, 4), clock));
				case "range" -> range = num(p, 1);
				case "tag" -> {
					int id = Integer.parseInt(p[1]);
					if (id != tagged) tagAt = clock;
					tagged = id;
					tagUntil = clock + Integer.parseInt(p[2]);
				}
				case "wire" -> {
					Look l = look(owner);
					l.wire = clock + Integer.parseInt(p[1]);
					l.length = num(p, 2);
				}
				case "divert" -> look(owner).divert = clock + Integer.parseInt(p[1]);
				case "all" -> {
					Look l = look(owner);
					if (clock >= l.all) l.allAt = clock;
					l.all = clock + Integer.parseInt(p[1]);
				}
				case "over" -> {
					LOOKS.remove(owner);
					KNIVES.values().removeIf(k -> k.owner == owner);
				}
				default -> {
				}
			}
		} catch (NumberFormatException | ArrayIndexOutOfBoundsException ignored) {
			// not one of ours
		}
	}

	private static Knife blank(int id) {
		Knife k = new Knife();
		k.id = id;
		return k;
	}

	private static void knife(int owner, String[] p) {
		Knife k = KNIVES.computeIfAbsent(Integer.parseInt(p[1]), FlashKnives::blank);
		boolean fresh = k.at == null;
		k.owner = owner;
		Vec3 at = vec(p, 2);
		int in = Integer.parseInt(p[8]);
		// one we fly along ourselves: only put right when it is off by more than the line's lag
		boolean same = !fresh && k.in == in && k.age > 0 && Integer.parseInt(p[9]) > 0 && k.at.distanceToSqr(at) < 36;
		if (!same) {
			k.old = fresh || k.in != in ? at : k.at;
			k.at = at;
			k.age = Integer.parseInt(p[9]);
			k.dir = vec(p, 5);
		}
		k.in = in;
		k.back = false;
		k.phantom = p[10].equals("1");
		int fades = Integer.parseInt(p[11]);
		k.fades = fades == 0 ? 0 : clock + fades;
		k.until = clock + 50;
	}

	private static Look look(int owner) {
		return LOOKS.computeIfAbsent(owner, i -> new Look());
	}

	private static Entity entity(int id) {
		var level = Minecraft.getInstance().level;
		return level == null ? null : level.getEntity(id);
	}

	private static void spray(Vec3 at, int n, double speed) {
		var level = Minecraft.getInstance().level;
		if (level == null || at == null) return;
		var r = level.random;
		float keep = AuraClientConfig.effectKeep();
		for (int i = 0; i < n; i++) {
			if (r.nextFloat() < keep) level.addParticle(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, r.nextGaussian() * speed, r.nextGaussian() * speed, r.nextGaussian() * speed);
		}
	}

	private static float turn(Entity e, float partial) {
		return (e instanceof LivingEntity l ? Mth.rotLerp(partial, l.yBodyRotO, l.yBodyRot) : e.getYRot()) * Mth.DEG_TO_RAD;
	}

	/** Where its tip is now, or null while whoever it sits in is out of sight. */
	private static Vec3 pos(Knife k, float partial) {
		if (k.in < 0) return k.old.lerp(k.at, partial);
		Entity e = entity(k.in);
		return e == null ? null : e.getPosition(partial).add(k.at.yRot(-turn(e, partial)));
	}

	private static Vec3 dir(Knife k, float partial) {
		if (k.in < 0) return k.dir.lengthSqr() < 1.0e-6 ? new Vec3(0, -1, 0) : k.dir.normalize();
		Entity e = entity(k.in);
		return e == null ? k.dir : k.dir.yRot(-turn(e, partial));
	}

	@SubscribeEvent
	public static void onClientTick(ClientTickEvent.Post event) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null) {
			KNIVES.clear();
			LOOKS.clear();
			ARCS.clear();
			tagged = -1;
			return;
		}
		if (mc.isPaused()) return;
		clock++;
		ARCS.removeIf(a -> clock - a.at > ARC_TICKS);
		LOOKS.values().removeIf(l -> clock >= l.wire && clock >= l.divert && clock >= l.all);
		if (clock >= tagUntil) tagged = -1;
		KNIVES.values().removeIf(k -> clock >= k.until);
		for (Knife k : KNIVES.values()) {
			k.old = k.at;
			if (k.back) comeBack(k);
			else if (k.age > 0) fly(mc.level, k);
			Look l = LOOKS.get(k.owner);
			k.feet = null;
			if (l != null && clock < l.all && !k.phantom && !k.back && k.age == 0) image(mc.level, k);
		}
		for (var en : LOOKS.entrySet()) {
			Entity e = clock < en.getValue().divert ? mc.level.getEntity(en.getKey()) : null;
			if (e == null || e == mc.player && mc.options.getCameraType().isFirstPerson() && clock % 3 != 0) continue;
			double a = clock * 0.7;
			for (int i = 0; i < 2; i++, a += Math.PI) {
				mc.level.addParticle(ParticleTypes.ELECTRIC_SPARK, e.getX() + Math.cos(a) * 0.7, e.getY() + 0.3 + 0.7 * (1 + Math.sin(clock * 0.25)), e.getZ() + Math.sin(a) * 0.7, 0, 0.01, 0);
			}
		}
	}

	/** The same flight as ability/Flash; it stops at the wall, the server's word that it sticks follows. */
	private static void fly(ClientLevel level, Knife k) {
		if (k.age++ > Flash.STRAIGHT) k.dir = k.dir.add(0, -Flash.GRAVITY, 0);
		Vec3 to = k.at.add(k.dir);
		Entity any = level.getEntity(k.owner) != null ? level.getEntity(k.owner) : Minecraft.getInstance().player;
		var wall = level.clip(new ClipContext(k.at, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, any));
		if (wall.getType() != HitResult.Type.MISS) {
			to = wall.getLocation();
			if (k.phantom) k.until = clock + 1;
		}
		if (level.random.nextFloat() < AuraClientConfig.effectKeep()) level.addParticle(ParticleTypes.ELECTRIC_SPARK, k.at.x, k.at.y, k.at.z, 0, 0, 0);
		k.at = to;
	}

	private static void comeBack(Knife k) {
		Entity owner = entity(k.owner);
		if (owner == null) {
			k.until = clock;
			return;
		}
		Vec3 to = owner.position().add(0, owner.getBbHeight() * 0.6, 0).subtract(k.at);
		if (to.length() <= k.speed) k.until = clock + 1;
		// the point first, all the way
		k.dir = to.lengthSqr() < 1.0e-6 ? k.dir : to.normalize();
		k.at = k.at.add(k.dir.scale(Math.min(k.speed, to.length())));
		spray(k.old, 1, 0.02);
	}

	/** Where the afterimage at this knife stands: on the ground below, or behind whoever it sits in; it faces who is closest. */
	private static void image(ClientLevel level, Knife k) {
		Entity owner = level.getEntity(k.owner), in = k.in < 0 ? null : level.getEntity(k.in);
		if (owner == null || k.in >= 0 && in == null) return;
		if (in != null) k.feet = in.position().add(Vec3.directionFromRotation(0, turn(in, 1) * Mth.RAD_TO_DEG + 180).scale(in.getBbWidth() / 2 + 0.7));
		else {
			Vec3 at = k.at.subtract(k.dir.normalize().scale(0.4));
			var ground = level.clip(new ClipContext(at, at.add(0, -2.5, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, owner));
			k.feet = ground.getType() == HitResult.Type.MISS ? at.add(0, -1, 0) : ground.getLocation();
		}
		k.yaw = owner instanceof LivingEntity l ? l.yBodyRot : owner.getYRot();
		double near = 7 * 7;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(k.feet, k.feet).inflate(7), e -> e != owner && e.isAlive() && !e.isInvisible())) {
			double d = e.position().distanceToSqr(k.feet);
			if (d >= near || d < 0.01) continue;
			near = d;
			k.yaw = (float) (Mth.atan2(k.feet.x - e.getX(), e.getZ() - k.feet.z) * Mth.RAD_TO_DEG);
		}
	}

	// ---------------------------------------------------------------
	// Drawing
	// ---------------------------------------------------------------

	private static void draw(ModelResourceLocation model, PoseStack pose, MultiBufferSource buffers, int light) {
		pose.translate(-0.5f, -0.5f, -0.5f);
		EffectModels.render(model, pose, light == LightTexture.FULL_BRIGHT ? Unshaded.of(buffers) : buffers, light, OverlayTexture.NO_OVERLAY);
	}

	/** +z along {@code dir} from here on. */
	private static void aim(PoseStack pose, Vec3 dir) {
		pose.mulPose(Axis.YP.rotation((float) Mth.atan2(dir.x, dir.z)));
		pose.mulPose(Axis.XP.rotation((float) -Mth.atan2(dir.y, dir.horizontalDistance())));
	}

	@SubscribeEvent
	public static void onRenderLevel(RenderLevelStageEvent event) {
		if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || KNIVES.isEmpty() && ARCS.isEmpty() && tagged < 0) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null) return;
		Vec3 cam = event.getCamera().getPosition();
		float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false), now = clock + partial;
		PoseStack pose = event.getPoseStack();
		MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
		boolean eyes = mc.options.getCameraType().isFirstPerson();
		for (Knife k : KNIVES.values()) {
			Vec3 at = pos(k, partial);
			if (at == null || at.distanceToSqr(cam) > 160 * 160) continue;
			// about to fade: it flickers
			if (k.fades != 0 && k.fades - clock < 60 && (k.fades - clock) / 3 % 2 == 0) continue;
			// one in yourself would hang in your face
			if (k.in == mc.player.getId() && eyes) continue;
			Vec3 dir = dir(k, partial);
			pose.pushPose();
			pose.translate(at.x - cam.x, at.y - cam.y, at.z - cam.z);
			aim(pose, dir);
			pose.mulPose(Axis.XP.rotationDegrees(90));
			if (k.age > 0 || k.back) pose.mulPose(Axis.YP.rotationDegrees(now * 40));
			else pose.mulPose(Axis.YP.rotationDegrees(k.id * 67));
			pose.scale(SIZE, SIZE, SIZE);
			// the tip is at the point, stuck it goes a third of the blade in
			pose.translate(0, k.age > 0 || k.back ? -0.55f : -0.55f + 0.3f, 0);
			draw(EffectModels.MARKED_KNIFE, pose, buffers, LevelRenderer.getLightColor(mc.level, BlockPos.containing(at.subtract(dir.scale(0.4)))));
			pose.popPose();
		}
		// it flickers twice a second in calm mode, else every other tick
		int beat = AuraClientConfig.calm() ? clock / 10 : clock / 2;
		for (Arc a : ARCS) {
			float left = 1 - (now - a.at) / (ARC_TICKS + 1);
			if (left > 0) bolt(pose, buffers, cam, a.from, a.to, 0.16f * left, a.at * 31L + beat);
		}
		for (var en : LOOKS.entrySet()) if (clock < en.getValue().wire) wire(en.getKey(), en.getValue(), pose, buffers, cam, partial, beat);
		if (tagged >= 0 && mc.level.getEntity(tagged) instanceof LivingEntity e && e.isAlive() && !e.isInvisible()) {
			Vec3 at = e.getPosition(partial).add(0, e.getBbHeight() + 0.75 + (AuraClientConfig.calm() ? 0 : 0.05 * Mth.sin(now * 0.15f)), 0);
			float size = 0.55f * Mth.clamp((now - tagAt) / 4, 0, 1);
			pose.pushPose();
			pose.translate(at.x - cam.x, at.y - cam.y, at.z - cam.z);
			pose.mulPose(Axis.YP.rotationDegrees(now * 5));
			pose.scale(size, size, size);
			draw(EffectModels.KNIFE_MARK, pose, buffers, LightTexture.FULL_BRIGHT);
			pose.popPose();
		}
		images(pose, buffers, cam, partial, now, eyes);
		if (AuraClientConfig.KNIFE_MARKERS.get() && !mc.options.hideGui) markers(event, pose, buffers, cam, partial);
		buffers.endBatch();
	}

	private static void wire(int owner, Look l, PoseStack pose, MultiBufferSource buffers, Vec3 cam, float partial, int beat) {
		List<Knife> mine = new ArrayList<>();
		for (Knife k : KNIVES.values()) if (k.owner == owner && !k.phantom && !k.back) mine.add(k);
		for (int i = 0; i < mine.size(); i++) for (int j = i + 1; j < mine.size(); j++) {
			Vec3 a = pos(mine.get(i), partial), b = pos(mine.get(j), partial);
			if (a == null || b == null) continue;
			a = a.subtract(dir(mine.get(i), partial).scale(Flash.HILT));
			b = b.subtract(dir(mine.get(j), partial).scale(Flash.HILT));
			if (a.distanceTo(b) > l.length) continue;
			bolt(pose, buffers, cam, a, b, 0.09f, beat * 131L + i * 7L + j);
		}
	}

	/** A jagged line; the same {@code seed} looks the same. */
	private static void bolt(PoseStack pose, MultiBufferSource buffers, Vec3 cam, Vec3 from, Vec3 to, float wide, long seed) {
		double length = from.distanceTo(to);
		if (length < 0.2 || from.lerp(to, 0.5).distanceToSqr(cam) > 200 * 200) return;
		int n = Mth.clamp((int) (length / 1.1), 2, 48);
		RandomSource r = RandomSource.create(seed);
		r.nextInt();
		double off = Math.min(0.32, length * 0.1);
		Vec3 last = from;
		for (int i = 1; i <= n; i++) {
			Vec3 next = from.lerp(to, i / (double) n);
			if (i < n) next = next.add((r.nextDouble() - 0.5) * 2 * off, (r.nextDouble() - 0.5) * 2 * off, (r.nextDouble() - 0.5) * 2 * off);
			// not right through your eyes
			if (last.distanceToSqr(cam) > 0.9 && next.distanceToSqr(cam) > 0.9) {
				Vec3 d = next.subtract(last);
				pose.pushPose();
				pose.translate(last.x - cam.x, last.y - cam.y, last.z - cam.z);
				aim(pose, d);
				pose.scale(wide * 4, wide * 4, (float) d.length() * 1.04f);
				pose.translate(0, 0, 0.5f);
				draw(EffectModels.FLASH_ARC, pose, buffers, LightTexture.FULL_BRIGHT);
				pose.popPose();
			}
			last = next;
		}
	}

	/** A figure of light in gold, not a second you: the white body of light, tinted. */
	private static final int IMAGE = 0xFFFFDA4A;
	private static final ResourceLocation GLOW = ResourceLocation.fromNamespaceAndPath("aurapoints", "textures/entity/incandescent_body.png");

	private static void images(PoseStack pose, MultiBufferSource.BufferSource buffers, Vec3 cam, float partial, float now, boolean eyes) {
		Minecraft mc = Minecraft.getInstance();
		for (var en : LOOKS.entrySet()) {
			Look l = en.getValue();
			if (clock >= l.all || !(mc.level.getEntity(en.getKey()) instanceof AbstractClientPlayer p) || !(mc.getEntityRenderDispatcher().getRenderer(p) instanceof PlayerRenderer renderer)) continue;
			// they shoot up out of the ground at the start and are gone at the end
			float size = Mth.clamp((now - l.allAt) / 5, 0, 1) * Mth.clamp((l.all - now) / 5, 0, 1);
			if (size < 0.05f) continue;
			PlayerModel<AbstractClientPlayer> model = renderer.getModel();
			RenderType type = RenderType.entityCutoutNoCull(GLOW);
			for (Knife k : KNIVES.values()) {
				if (k.owner != p.getId() || k.feet == null) continue;
				// never around your own head
				if (cam.distanceToSqr(k.feet.add(0, 1, 0)) < 1.5 * 1.5) continue;
				pose.pushPose();
				pose.translate(k.feet.x - cam.x, k.feet.y - cam.y, k.feet.z - cam.z);
				pose.mulPose(Axis.YP.rotationDegrees(180f - k.yaw));
				pose.scale(-0.9375f, -0.9375f * size, 0.9375f);
				pose.translate(0f, -1.501f, 0f);
				model.attackTime = p.getAttackAnim(partial);
				model.riding = false;
				model.young = false;
				model.crouching = false;
				model.setAllVisible(true);
				model.prepareMobModel(p, 0, 0, partial);
				// through EntityModel: PAL only poses what is called that way
				((net.minecraft.client.model.EntityModel<AbstractClientPlayer>) model).setupAnim(p, 0, 0, now, 0, 0);
				model.renderToBuffer(pose, buffers.getBuffer(type), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, IMAGE);
				pose.popPose();
			}
			buffers.endBatch(type);
		}
	}

	/** Your own knives, seen through everything: small ones, and the bright one with the way to it where Flash would go. */
	private static void markers(RenderLevelStageEvent event, PoseStack pose, MultiBufferSource buffers, Vec3 cam, float partial) {
		Minecraft mc = Minecraft.getInstance();
		List<Vec3> spots = new ArrayList<>();
		for (Knife k : KNIVES.values()) {
			if (k.owner != mc.player.getId() || k.phantom || k.back) continue;
			Vec3 at = pos(k, partial);
			if (at != null && at.distanceToSqr(mc.player.position()) <= range * range) spots.add(at);
		}
		if (spots.isEmpty()) return;
		int go = Flash.nearest(mc.player.getEyePosition(partial), mc.player.getViewVector(partial), spots);
		Font font = mc.font;
		for (int i = 0; i < spots.size(); i++) {
			Vec3 to = spots.get(i).add(0, 0.45, 0).subtract(cam);
			double far = to.length();
			if (far < 2) continue;
			// drawn near enough to be on screen at any render distance, always the same size
			double near = Math.min(far, 40);
			to = to.scale(near / far);
			float s = (float) near * (i == go ? 0.0042f : 0.003f);
			pose.pushPose();
			pose.translate(to.x, to.y, to.z);
			pose.mulPose(event.getCamera().rotation());
			pose.scale(s, -s, s);
			String mark = i == go ? "◆" : "◇";
			font.drawInBatch(mark, -font.width(mark) / 2f, -4, i == go ? 0xFFFFE347 : 0xFFC9B45A, false, pose.last().pose(), buffers, Font.DisplayMode.SEE_THROUGH, 0, LightTexture.FULL_BRIGHT);
			if (i == go && far > 8) {
				String way = Math.round(far) + " m";
				font.drawInBatch(way, -font.width(way) / 2f, -15, 0xFFFFF3B8, false, pose.last().pose(), buffers, Font.DisplayMode.SEE_THROUGH, 0, LightTexture.FULL_BRIGHT);
			}
			pose.popPose();
		}
	}
}
