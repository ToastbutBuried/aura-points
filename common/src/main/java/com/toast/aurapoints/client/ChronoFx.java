package com.toast.aurapoints.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.ClientTickEvent;
import com.toast.aurapoints.shim.neoforge.client.event.RegisterGuiLayersEvent;
import com.toast.aurapoints.shim.neoforge.client.event.RenderLevelStageEvent;
import com.toast.aurapoints.shim.neoforge.client.gui.VanillaGuiLayers;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * CLIENT ONLY. The Chronomancer's Time Skip on screen (FxPacket.CHRONO, 5.78.0):
 * <ul>
 * <li>Your own Time Skip: a teal tint and rim; past half strain the screen glitches with bars (reduced motion: a steady
 * red rim). World sounds play lower and quieter (ClientSounds.onPlaySound asks {@link #muffling}).</li>
 * <li>Anyone's Time Skip: coloured afterimages, the player model drawn at its pose of a moment ago, solid (no
 * half-transparency, shader packs), each older one in the next colour, cyan to violet. Your own in first person only
 * with effects.chronoAfterimagesFirstPerson, and never where they would block the view ({@link #blocksView}).</li>
 * <li>A Stopped Clock near you: a short amber pulse on the rim.</li>
 * </ul>
 * Options effects.timeSkipScreen, effects.chronoAfterimages, sound.timeSkipMuffle.
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class ChronoFx {

	private ChronoFx() {
	}

	public static final float MUFFLE_VOLUME = 0.65f, MUFFLE_PITCH = 0.72f;
	private static final int TEAL = 0x4FD1C5, AMBER = 0xFFB347, STRAIN_RED = 0xD23A3A;
	/** Afterimage colour stops, newest first; the images in between blend from one stop to the next. */
	private static final int[] TRAIL = {0x4FF0D8, 0x3FB4FF, 0x4F6BFF, 0x8A5CFF, 0xC95CFF, 0xFF5CC8};
	/** 12 images, one every 2 ticks: the trail reaches 1.2 s back (Toast 2026-12-08: longer, 6 was too short). */
	private static final int SNAPS = 12, EVERY = 2;
	private static final long FADE = 300, TIMEOUT = 7000;

	/** Your own Time Skip: when it began / ended (ms), and the strain the server last told (0..1). */
	private static long selfFrom = 0, selfUntil = 0;
	private static boolean selfOn = false;
	private static float strain = 0;
	private static long clockUntil = 0;

	private record Snap(double x, double y, double z, float bodyYaw, float headYaw, float pitch, float limbPos, float limbSpeed, float age, boolean crouching) {
	}

	private static final class Skipper {
		final ArrayDeque<Snap> snaps = new ArrayDeque<>();
		boolean on = true;
		long since = System.currentTimeMillis();
	}

	/** entity id -> its afterimages. */
	private static final Map<Integer, Skipper> SKIPPERS = new HashMap<>();
	private static int tick;

	/** From ScreenFx: value = the Chronomancer's entity id, text = "skip,STRAIN" / "off,STRAIN" / "strain,STRAIN" / "clock,TICKS". */
	public static void onPacket(int id, String text) {
		Minecraft mc = Minecraft.getInstance();
		String[] parts = text.split(",", 2);
		int n = 0;
		try {
			n = parts.length > 1 ? Integer.parseInt(parts[1].trim()) : 0;
		} catch (NumberFormatException ignored) {
		}
		boolean self = mc.player != null && mc.player.getId() == id;
		long now = System.currentTimeMillis();
		switch (parts[0]) {
			case "skip" -> {
				Skipper s = SKIPPERS.computeIfAbsent(id, k -> new Skipper());
				s.on = true;
				s.since = now;
				if (self) {
					if (!selfOn) selfFrom = now;
					selfOn = true;
					strain = n / 1000f;
				}
			}
			case "off" -> {
				Skipper s = SKIPPERS.get(id);
				if (s != null) s.on = false;
				if (self) {
					selfOn = false;
					selfUntil = now;
					strain = n / 1000f;
				}
			}
			case "strain" -> {
				if (self) strain = n / 1000f;
			}
			// ticket #29 (5.84.7): someone's Time Skip has you; refreshed every 5 ticks while you stay in it
			case "caught" -> {
				if (!self) {
					if (now > caughtUntil) caughtFrom = now;
					caughtUntil = now + 450;
				}
			}
			case "clock" -> clockUntil = now + 600;
			// your own Rewind: the client plays your path back (RewindFx)
			case "rewind" -> {
				if (self) RewindFx.onPacket(true, n);
			}
			case "rewound" -> {
				if (self) RewindFx.onPacket(false, 0);
			}
			case "flip" -> StaffHourglass.flip(id);
			default -> {
			}
		}
	}

	/** Caught in someone else's Time Skip (ticket #29): when it began and when the rim fades (ms). */
	private static long caughtFrom, caughtUntil;

	/** 0..1: how strong the "caught" rim is now (fades in over 0.25 s, out over 0.3 s after the last packet). */
	private static float caughtStrength(long now) {
		if (now >= caughtUntil + 300) return 0;
		float in = Mth.clamp((now - caughtFrom) / 250f, 0f, 1f);
		float out = now <= caughtUntil ? 1f : 1f - (now - caughtUntil) / 300f;
		return in * out;
	}

	/** 0..1 of the strain meter (for the mana bar). */
	public static float strain() {
		return strain;
	}

	/** True while your own Time Skip runs and the muffle option is on. */
	public static boolean muffling() {
		return selfOn && AuraClientConfig.TIME_SKIP_MUFFLE.get();
	}

	/** 0..1: how strong your own Time Skip screen is now (fades in and out). */
	private static float selfStrength() {
		long now = System.currentTimeMillis();
		if (selfOn) return Mth.clamp((now - selfFrom) / (float) FADE, 0f, 1f);
		return Mth.clamp(1f - (now - selfUntil) / (float) FADE, 0f, 1f);
	}

	// ---------------------------------------------------------------
	// Afterimages: poses kept every EVERY ticks, drawn after the entities
	// ---------------------------------------------------------------

	@SubscribeEvent
	public static void onClientTick(ClientTickEvent.Post event) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) {
			SKIPPERS.clear();
			StaffHourglass.clear();
			selfOn = false;
			strain = 0;
			return;
		}
		StaffHourglass.devTick(mc);
		if (mc.isPaused() || SKIPPERS.isEmpty()) return;
		tick++;
		if (tick % EVERY != 0) return;
		long now = System.currentTimeMillis();
		for (Iterator<Map.Entry<Integer, Skipper>> it = SKIPPERS.entrySet().iterator(); it.hasNext(); ) {
			var e = it.next();
			Skipper s = e.getValue();
			// no "off" heard (out of range, a lost packet): a Time Skip never lasts this long
			if (s.on && now - s.since > TIMEOUT) s.on = false;
			Entity ent = mc.level.getEntity(e.getKey());
			if (s.on && ent instanceof AbstractClientPlayer p && p.isAlive()) {
				s.snaps.addFirst(new Snap(p.getX(), p.getY(), p.getZ(), p.yBodyRot, p.getYHeadRot(), p.getXRot(),
						p.walkAnimation.position(), p.walkAnimation.speed(), p.tickCount, p.isCrouching()));
				while (s.snaps.size() > SNAPS) s.snaps.removeLast();
			} else {
				// it ended: the trail runs out one image at a time
				s.snaps.pollLast();
				if (s.snaps.isEmpty()) it.remove();
			}
		}
	}

	@SubscribeEvent
	public static void onRenderLevel(RenderLevelStageEvent event) {
		if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || SKIPPERS.isEmpty()) return;
		if (!AuraClientConfig.CHRONO_AFTERIMAGES.get()) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return;
		Vec3 cam = event.getCamera().getPosition();
		Vec3 look = new Vec3(event.getCamera().getLookVector());
		PoseStack pose = event.getPoseStack();
		MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
		for (var e : SKIPPERS.entrySet()) {
			if (!(mc.level.getEntity(e.getKey()) instanceof AbstractClientPlayer p) || p.isInvisible()) continue;
			// your own trail in first person only with its option (5.79.2), and then never where it would block the view
			boolean ownFirst = p == mc.player && mc.options.getCameraType().isFirstPerson();
			if (ownFirst && !AuraClientConfig.CHRONO_AFTERIMAGES_FIRST_PERSON.get()) continue;
			if (!(mc.getEntityRenderDispatcher().getRenderer(p) instanceof PlayerRenderer renderer)) continue;
			PlayerModel<AbstractClientPlayer> model = renderer.getModel();
			ResourceLocation skin = p.getSkin().texture();
			RenderType type = RenderType.entityCutoutNoCull(skin);
			int i = 0;
			for (Snap s : e.getValue().snaps) {
				int color = trailColor(i++);
				// one standing on the player itself (or on your own camera) is skipped
				if (p.distanceToSqr(s.x, s.y, s.z) < 0.35 * 0.35) continue;
				if (cam.distanceToSqr(s.x, s.y + 1.5, s.z) < 0.8 * 0.8) continue;
				if (ownFirst && blocksView(s, cam, look)) continue;
				drawImage(pose, buffers, type, model, p, s, cam, 0xFF000000 | color);
			}
			buffers.endBatch(type);
		}
	}

	/**
	 * Your own image in first person would block the view (Toast 2026-12-08: never inside you, never in the way):
	 * <ul>
	 * <li>it stands inside or right beside you: the camera would sit in its body, which then fills the screen;</li>
	 * <li>it is very near and ahead (walking backwards puts the trail in front of you);</li>
	 * <li>it covers your crosshair, up to 12 blocks out: what you aim at always stays in sight.</li>
	 * </ul>
	 * The rest show at the sides and further out, as you strafe or turn.
	 */
	private static boolean blocksView(Snap s, Vec3 cam, Vec3 look) {
		double dx = s.x - cam.x, dz = s.z - cam.z;
		// the body and its swinging arms reach about 0.7 out from its centre: well clear of the camera
		double h2 = dx * dx + dz * dz;
		if (h2 < 1.4 * 1.4) return true;
		double bottom = s.y, top = s.y + (s.crouching ? 1.5 : 1.8);
		// very near and ahead: within 25 degrees of the view centre (plus the body's own width) and 2.5 blocks
		Vec3 to = new Vec3(dx, Mth.clamp(cam.y, bottom, top) - cam.y, dz);
		double dist = to.length();
		if (dist < 2.5 && look.dot(to.scale(1 / dist)) > Math.cos(Math.toRadians(25) + Math.atan2(0.5, dist))) return true;
		// the crosshair: where the look ray passes the body (closest in the horizontal plane), it is inside it
		double lh2 = look.x * look.x + look.z * look.z;
		if (lh2 < 1.0e-4) return false;
		double t = (dx * look.x + dz * look.z) / lh2;
		if (t <= 0) return false;
		double px = look.x * t - dx, pz = look.z * t - dz, py = cam.y + look.y * t;
		return t * Math.sqrt(lh2) < 12 && px * px + pz * pz < 0.75 * 0.75 && py > bottom - 0.25 && py < top + 0.25;
	}

	/** The colour of the {@code i}-th image (0 = newest), blended along TRAIL over all SNAPS images. */
	private static int trailColor(int i) {
		float f = Mth.clamp(i / (float) Math.max(1, SNAPS - 1), 0f, 1f) * (TRAIL.length - 1);
		int a = Math.min((int) f, TRAIL.length - 2);
		float t = f - a;
		int c0 = TRAIL[a], c1 = TRAIL[a + 1];
		int r = Math.round(Mth.lerp(t, c0 >> 16 & 0xFF, c1 >> 16 & 0xFF));
		int g = Math.round(Mth.lerp(t, c0 >> 8 & 0xFF, c1 >> 8 & 0xFF));
		int b = Math.round(Mth.lerp(t, c0 & 0xFF, c1 & 0xFF));
		return r << 16 | g << 8 | b;
	}

	private static void drawImage(PoseStack pose, MultiBufferSource buffers, RenderType type, PlayerModel<AbstractClientPlayer> model,
			AbstractClientPlayer p, Snap s, Vec3 cam, int argb) {
		pose.pushPose();
		pose.translate(s.x - cam.x, s.y - cam.y + (s.crouching ? -0.125 : 0), s.z - cam.z);
		pose.mulPose(Axis.YP.rotationDegrees(180f - s.bodyYaw));
		pose.scale(-1f, -1f, 1f);
		pose.scale(0.9375f, 0.9375f, 0.9375f);
		pose.translate(0f, -1.501f, 0f);
		model.attackTime = 0;
		model.riding = false;
		model.young = false;
		model.crouching = s.crouching;
		model.prepareMobModel(p, s.limbPos, s.limbSpeed, 0f);
		// through EntityModel: PAL only poses what is called that way
		((net.minecraft.client.model.EntityModel<AbstractClientPlayer>) model).setupAnim(p, s.limbPos, s.limbSpeed, s.age, Mth.wrapDegrees(s.headYaw - s.bodyYaw), s.pitch);
		// full bright: the images glow in their colour
		model.renderToBuffer(pose, buffers.getBuffer(type), 0xF000F0, OverlayTexture.NO_OVERLAY, argb);
		pose.popPose();
	}

	// ---------------------------------------------------------------
	// Your own screen
	// ---------------------------------------------------------------

	@SubscribeEvent
	public static void onRegisterGuiLayers(RegisterGuiLayersEvent event) {
		event.registerAbove(VanillaGuiLayers.CAMERA_OVERLAYS, ResourceLocation.fromNamespaceAndPath("aurapoints", "time_skip"), ChronoFx::render);
	}

	private static void render(GuiGraphics g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.options.hideGui) return;
		int w = g.guiWidth(), h = g.guiHeight();
		long now = System.currentTimeMillis();
		if (now < clockUntil) {
			float c = (clockUntil - now) / 600f;
			StatusOverlays.edges(g, w, h, AMBER, 0.45f * c, Math.round(h * 0.12f));
		}
		if (!AuraClientConfig.TIME_SKIP_SCREEN.get()) return;
		float caught = caughtStrength(now);
		if (caught > 0) {
			// a slow teal rim that breathes like a clock's tick (steady with reduced motion)
			float beat = AuraClientConfig.calm() ? 1f : 0.8f + 0.2f * Mth.cos((now % 1000) / 1000f * Mth.TWO_PI);
			StatusOverlays.edges(g, w, h, TEAL, 0.38f * caught * beat, Math.round(h * 0.16f));
		}
		float s = selfStrength();
		if (s <= 0) return;
		g.fill(StatusOverlays.FX, 0, 0, w, h, HudColors.argb(0.06f * s, TEAL));
		StatusOverlays.edges(g, w, h, TEAL, 0.42f * s, Math.round(h * 0.14f));
		if (strain <= 0.5f) return;
		float over = Mth.clamp((strain - 0.5f) * 2f, 0f, 1f);
		if (AuraClientConfig.calm()) {
			// reduced motion: no flicker, a steady red rim that deepens with the strain
			StatusOverlays.edges(g, w, h, STRAIN_RED, 0.5f * over * s, Math.round(h * 0.08f));
			return;
		}
		// glitch bars: a new pattern every 70 ms, more of them as strain rises
		long seed = now / 70;
		java.util.Random r = new java.util.Random(seed * 31 + 7);
		int bars = 1 + Math.round(over * 7);
		if (r.nextFloat() > 0.35f + over * 0.6f) bars = 0;
		for (int i = 0; i < bars; i++) {
			int y = r.nextInt(Math.max(1, h)), bh = 1 + r.nextInt(3), x = r.nextInt(Math.max(1, w / 3)), bw = w / 4 + r.nextInt(Math.max(1, w / 2));
			int color = r.nextBoolean() ? 0xFF4FD8 : 0x4FF0D8;
			g.fill(StatusOverlays.FX, x, y, Math.min(w, x + bw), Math.min(h, y + bh), HudColors.argb((0.25f + 0.3f * over) * s, color));
		}
		StatusOverlays.edges(g, w, h, STRAIN_RED, 0.35f * over * s, Math.round(h * 0.06f));
	}
}
