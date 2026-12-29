package com.toast.aurapoints.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.toast.aurapoints.ability.AuraSounds;
import com.toast.aurapoints.client.SpiritDraw.Figure;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.Vec3;

import java.util.Random;

/** CLIENT ONLY. You are haunted: steps behind you, somebody breathing at your ear, and the one who did it standing where they are not. Nobody else hears or sees any of it. */
final class SpiritHaunt {

	private SpiritHaunt() {
	}

	private static int until = -1, caster, step, whisper, appear;
	private static Random random = new Random();
	private static float turned;
	/** How far behind you the steps are. */
	private static double behind;
	private static boolean left;
	private static Figure figure;
	/** When it came, how long you have looked straight at it, when it goes. */
	private static int came, seen, goes = -1;
	private static final int GOES = 8;

	static void start(int who, int ticks, long seed) {
		random = new Random(seed);
		caster = who;
		until = SpiritFx.clock + ticks;
		step = SpiritFx.clock + 4;
		whisper = SpiritFx.clock + 16 + random.nextInt(14);
		appear = SpiritFx.clock + 24 + random.nextInt(16);
		behind = 4;
		figure = null;
		goes = -1;
		LocalPlayer me = Minecraft.getInstance().player;
		if (me != null) turned = me.getYRot();
	}

	static void clear() {
		until = -1;
		figure = null;
	}

	static boolean idle() {
		return figure == null;
	}

	/** How strong it is right now, for the edges of the screen. */
	static float strength(float now) {
		return until < 0 || now >= until ? 0 : Math.min(1, (until - now) / 20);
	}

	private static void play(SoundEvent what, Vec3 at, float volume, float pitch) {
		Minecraft.getInstance().level.playLocalSound(at.x, at.y, at.z, what, SoundSource.PLAYERS, volume, pitch, false);
	}

	static void tick() {
		if (until < 0) return;
		int clock = SpiritFx.clock;
		LocalPlayer me = Minecraft.getInstance().player;
		if (clock >= until && figure == null || !me.isAlive()) {
			clear();
			return;
		}
		boolean on = clock < until;
		Vec3 way = Vec3.directionFromRotation(0, me.getYRot()), side = new Vec3(-way.z, 0, way.x);
		// you turned round: nobody is there, and it is quiet for a moment
		if (Math.abs(Mth.wrapDegrees(me.getYRot() - turned)) > 70) {
			turned = me.getYRot();
			step = Math.max(step, clock + 22 + random.nextInt(14));
			behind = 4;
		} else turned = Mth.rotLerp(0.06f, turned, me.getYRot());
		if (on && clock >= step) {
			left = !left;
			play(AuraSounds.SPIRIT_HAUNT_STEP.value(), me.position().subtract(way.scale(behind)).add(side.scale(left ? -0.25 : 0.25)), 0.7f, 0.94f + 0.12f * random.nextFloat());
			behind = Math.max(2, behind - 0.3);
			// now and then it waits
			step = clock + (random.nextInt(6) == 0 ? 19 : 6 + random.nextInt(4));
		}
		if (on && clock >= whisper) {
			play(AuraSounds.SPIRIT_HAUNT_WHISPER.value(), me.getEyePosition().add(side.scale(random.nextBoolean() ? 1 : -1)).subtract(way.scale(random.nextDouble() * 0.6)), 0.7f, 0.92f + 0.16f * random.nextFloat());
			whisper = clock + 30 + random.nextInt(30);
		}
		if (figure == null) {
			if (on && clock >= appear) stand(me, way);
			return;
		}
		figure.tickCount++;
		Vec3 to = figure.getEyePosition().subtract(me.getEyePosition());
		if (goes < 0) {
			if (to.normalize().dot(me.getViewVector(1)) > 0.985) seen++;
			if (seen > 9 || to.length() < 3.5 || clock - came > 70 || !on) goes = clock;
		} else if (clock - goes >= GOES) {
			SpiritDraw.burst(SpiritDraw.MIST, figure.position().add(0, 1, 0), 14, 0.3, 0.04);
			figure = null;
			goes = -1;
			appear = clock + 22 + random.nextInt(24);
		}
	}

	/** At the edge of what you see, on solid ground, looking at you. */
	private static void stand(LocalPlayer me, Vec3 way) {
		appear = SpiritFx.clock + 10;
		if (!(SpiritFx.entity(caster) instanceof AbstractClientPlayer who)) return;
		for (int i = 0; i < 6; i++) {
			double a = Math.toRadians((random.nextBoolean() ? 1 : -1) * (18 + random.nextInt(26))), far = 6 + random.nextDouble() * 6;
			Vec3 at = SpiritDraw.ground(me.position().add(way.yRot((float) a).scale(far)), 2.5, 4);
			if (at == null || !me.level().noCollision(who.getDimensions(Pose.STANDING).makeBoundingBox(at).deflate(0.05))) continue;
			figure = Figure.of(who);
			figure.put(at, (float) (Mth.atan2(-(me.getX() - at.x), me.getZ() - at.z) * Mth.RAD_TO_DEG), 0);
			came = SpiritFx.clock;
			seen = 0;
			return;
		}
	}

	static void render(PoseStack pose, MultiBufferSource buffers, Camera camera, float partial, float now) {
		if (figure == null) return;
		Vec3 cam = camera.getPosition(), at = figure.position();
		if (goes < 0) {
			SpiritDraw.figure(figure, cam, partial, pose, buffers);
			return;
		}
		// it was never them: what is under the face looks at you once and is gone (haunt_mask, "looks at you")
		float t = now - goes, size = 0.6f * SpiritDraw.key(t, 0, 1, 5, 1.7f, 7, 1.7f, 8, 0), high = 0.6f * SpiritDraw.key(t, 0, 1, 5, 1.7f, 7, 0.1f, 8, 0);
		SpiritGhosts.draw(figure, at.x - cam.x, at.y - cam.y, at.z - cam.z, partial, pose, buffers, new SpiritGhosts.Look(SpiritGhosts.level(0.7f * (1 - t / GOES)), true, false));
		Vec3 face = figure.getEyePosition().add(figure.getViewVector(1).scale(0.3 - SpiritDraw.key(t, 0, 0, 2, 2, 5, -12, 8, -14) / 16));
		pose.pushPose();
		pose.translate(face.x - cam.x, face.y - cam.y, face.z - cam.z);
		pose.mulPose(Axis.YP.rotationDegrees(180 - figure.getYRot()));
		pose.scale(size, high, size);
		SpiritDraw.model("haunt_mask", pose, buffers, LightTexture.FULL_BRIGHT);
		pose.popPose();
	}
}
