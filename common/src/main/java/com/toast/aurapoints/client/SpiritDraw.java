package com.toast.aurapoints.client;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.toast.aurapoints.config.AuraClientConfig;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustColorTransitionOptions;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** CLIENT ONLY. What the pictures of the Spirit aura share: figures of players who are not there, model parts on motion tables, flat bands, signs, particles. */
final class SpiritDraw {

	private SpiritDraw() {
	}

	static final DustParticleOptions MIST = new DustParticleOptions(new Vector3f(0.56f, 0.89f, 0.81f), 0.8f), COLD = new DustParticleOptions(new Vector3f(0.18f, 0.42f, 0.48f), 1.0f);
	/** Nearly white, going cold: a bit of a soul that comes off. */
	static final DustColorTransitionOptions WISP = new DustColorTransitionOptions(new Vector3f(0.92f, 1, 0.97f), new Vector3f(0.2f, 0.5f, 0.55f), 1.15f);

	// ---------------------------------------------------------------
	// Motion
	// ---------------------------------------------------------------

	static float ease(float t) {
		t = Mth.clamp(t, 0, 1);
		return t * t * (3 - 2 * t);
	}

	/** Keys as tick, value, tick, value ...; it eases from one to the next (the model's motion tables). */
	static float key(float t, float... keys) {
		if (t <= keys[0]) return keys[1];
		for (int i = 2; i < keys.length; i += 2) if (t < keys[i]) return Mth.lerp(ease((t - keys[i - 2]) / (keys[i] - keys[i - 2])), keys[i - 1], keys[i + 1]);
		return keys[keys.length - 1];
	}

	// ---------------------------------------------------------------
	// Somebody who is not there
	// ---------------------------------------------------------------

	/** The likeness of a player: never in the world, moved and drawn by hand. */
	static final class Figure extends RemotePlayer {

		private static int count;
		/** 0 = stands by itself, 1 = nobody in it. */
		float limp, limpO;

		private Figure(ClientLevel level, GameProfile who) {
			super(level, who);
			setId(-1_000_000 - count++);
		}

		/** As they are now, with everything they hold and wear. */
		static Figure of(AbstractClientPlayer p) {
			Figure f = new Figure(p.clientLevel, p.getGameProfile());
			f.entityData.set(DATA_PLAYER_MODE_CUSTOMISATION, p.getEntityData().get(DATA_PLAYER_MODE_CUSTOMISATION));
			f.dress(p);
			f.walkAnimation.update(0, 1);
			return f;
		}

		static Figure of(ClientLevel level, GameProfile who) {
			Figure f = new Figure(level, who);
			f.entityData.set(DATA_PLAYER_MODE_CUSTOMISATION, (byte) 0x7F);
			return f;
		}

		void dress(AbstractClientPlayer p) {
			setMainArm(p.getMainArm());
			getInventory().replaceWith(p.getInventory());
			getInventory().selected = p.getInventory().selected;
		}

		void put(Vec3 at, float yaw, float pitch) {
			setPos(at);
			setYRot(yaw);
			setXRot(pitch);
			yBodyRot = yHeadRot = yaw;
			still();
		}

		/** Where it is now is where it was. */
		void still() {
			setOldPosAndRot();
			yBodyRotO = yBodyRot;
			yHeadRotO = yHeadRot;
			xCloak = xCloakO = getX();
			yCloak = yCloakO = getY();
			zCloak = zCloakO = getZ();
		}

		/** No name over it: that is the living one's. */
		@Override
		public boolean isVehicle() {
			return true;
		}

		@Override
		public boolean isSpectator() {
			return false;
		}
	}

	/** Draws a figure (or a mob nobody put into the world) where it stands, in the light that is there. */
	static void figure(LivingEntity f, Vec3 cam, float partial, PoseStack pose, MultiBufferSource buffers) {
		var dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
		Vec3 at = f.getPosition(partial).subtract(cam);
		dispatcher.render(f, at.x, at.y, at.z, Mth.rotLerp(partial, f.yRotO, f.getYRot()), partial, pose, buffers, dispatcher.getPackedLightCoords(f, partial));
	}

	/** Somebody standing here would be all you see. */
	static boolean inTheWay(Vec3 feet, double tall, Vec3 cam, double room) {
		double x = feet.x - cam.x, z = feet.z - cam.z;
		return x * x + z * z < room * room && cam.y > feet.y - 0.4 && cam.y < feet.y + tall + 0.4;
	}

	// ---------------------------------------------------------------
	// Models
	// ---------------------------------------------------------------

	/** Around the middle of its 16 pixel box from here on. */
	static void model(String name, PoseStack pose, MultiBufferSource buffers, int light) {
		pose.pushPose();
		pose.translate(-0.5f, -0.5f, -0.5f);
		EffectModels.render(EffectModels.SPIRIT.get(name), pose, light == LightTexture.FULL_BRIGHT ? Unshaded.of(buffers) : buffers, light, OverlayTexture.NO_OVERLAY);
		pose.popPose();
	}

	/** A part of a model standing on this spot ((8, 0, 8) of it): turned and scaled round its pivot, then moved, all in its pixels. */
	static void part(String name, PoseStack pose, MultiBufferSource buffers, int light, float px, float py, float pz, float up, float rx, float ry, float rz, float sx, float sy, float sz) {
		if (Math.max(sx, sz) < 0.01f || sy < 0.01f) return;
		pose.pushPose();
		pose.translate((px - 8) / 16, (py + up) / 16, (pz - 8) / 16);
		if (ry != 0) pose.mulPose(Axis.YP.rotationDegrees(ry));
		if (rx != 0) pose.mulPose(Axis.XP.rotationDegrees(rx));
		if (rz != 0) pose.mulPose(Axis.ZP.rotationDegrees(rz));
		pose.scale(sx, sy, sz);
		pose.translate(-px / 16, -py / 16, -pz / 16);
		EffectModels.render(EffectModels.SPIRIT.get(name), pose, light == LightTexture.FULL_BRIGHT ? Unshaded.of(buffers) : buffers, light, OverlayTexture.NO_OVERLAY);
		pose.popPose();
	}

	static int light(Vec3 at) {
		return LevelRenderer.getLightColor(Minecraft.getInstance().level, BlockPos.containing(at));
	}

	/** Plain white, to be tinted. */
	private static final RenderType BAND = RenderType.entityCutoutNoCull(ResourceLocation.fromNamespaceAndPath("aurapoints", "textures/entity/incandescent_body.png"));

	static VertexConsumer band(MultiBufferSource buffers) {
		return buffers.getBuffer(BAND);
	}

	/** A flat piece, its corners in order, seen from both sides. */
	static void quad(VertexConsumer to, PoseStack.Pose pose, Vec3 cam, int argb, Vec3 a, Vec3 b, Vec3 c, Vec3 d) {
		for (Vec3 v : new Vec3[]{a, b, c, d}) to.addVertex(pose, (float) (v.x - cam.x), (float) (v.y - cam.y), (float) (v.z - cam.z)).setColor(argb).setUv(0.2f, 0.2f)
				.setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0, 1, 0);
	}

	/** The ground under a point, from a little above it, or null. */
	static Vec3 ground(Vec3 at, double up, double down) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null) return null;
		var hit = mc.level.clip(new ClipContext(at.add(0, up, 0), at.add(0, -down, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
		return hit.getType() == HitResult.Type.MISS || hit.isInside() ? null : hit.getLocation();
	}

	// ---------------------------------------------------------------
	// Signs, seen through everything, always the same size
	// ---------------------------------------------------------------

	/** {@code size}: 1 = as large as the other branches' markers. */
	static void sign(PoseStack pose, MultiBufferSource buffers, Camera camera, Vec3 at, float size, String sign, int color, String under, int underColor) {
		Vec3 to = at.subtract(camera.getPosition());
		double far = to.length();
		if (far < 1.5) return;
		double near = Math.min(far, 40);
		to = to.scale(near / far);
		float s = (float) near * 0.0036f * size;
		pose.pushPose();
		pose.translate(to.x, to.y, to.z);
		pose.mulPose(camera.rotation());
		pose.scale(s, -s, s);
		Font font = Minecraft.getInstance().font;
		font.drawInBatch(sign, -font.width(sign) / 2f, -4, color, false, pose.last().pose(), buffers, Font.DisplayMode.SEE_THROUGH, 0, LightTexture.FULL_BRIGHT);
		if (under != null) font.drawInBatch(under, -font.width(under) / 2f, -15, underColor, false, pose.last().pose(), buffers, Font.DisplayMode.SEE_THROUGH, 0, LightTexture.FULL_BRIGHT);
		pose.popPose();
	}

	// ---------------------------------------------------------------
	// Particles
	// ---------------------------------------------------------------

	private static boolean onTheCamera(double x, double y, double z) {
		return Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceToSqr(x, y, z) < 1;
	}

	/** One, if there is room for it: never at your eyes. */
	static void mote(ParticleOptions what, double x, double y, double z, double vx, double vy, double vz) {
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null || level.random.nextFloat() >= AuraClientConfig.effectKeep() || onTheCamera(x, y, z)) return;
		level.addParticle(what, x, y, z, vx, vy, vz);
	}

	/** {@code n} of them all over a body, drifting {@code up}. */
	static void shed(ParticleOptions what, Entity e, int n, double out, double up) {
		RandomSource r = e.getRandom();
		for (int i = 0; i < n; i++) mote(what, e.getRandomX(0.7), e.getRandomY(), e.getRandomZ(0.7), r.nextGaussian() * out, up, r.nextGaussian() * out);
	}

	static void burst(ParticleOptions what, Vec3 at, int n, double wide, double speed) {
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null) return;
		RandomSource r = level.random;
		for (int i = 0; i < n; i++) {
			Vec3 d = new Vec3(r.nextGaussian(), r.nextGaussian(), r.nextGaussian()).normalize();
			mote(what, at.x + d.x * wide, at.y + d.y * wide, at.z + d.z * wide, d.x * speed, d.y * speed, d.z * speed);
		}
	}

	/** A flat ring that opens (or closes, with a speed below zero). */
	static void ring(ParticleOptions what, Vec3 at, int n, double radius, double speed) {
		for (int i = 0; i < n; i++) {
			double a = Math.PI * 2 * i / n, x = Math.cos(a), z = Math.sin(a);
			mote(what, at.x + x * radius, at.y, at.z + z * radius, x * speed, 0.01, z * speed);
		}
	}
}
