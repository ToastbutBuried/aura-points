package com.toast.aurapoints.classes.client.kits;

import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.classes.kits.HunterGear;
import com.toast.aurapoints.classes.kits.HunterSpots;
import com.toast.aurapoints.classes.client.moves.ClientMoves;
import com.toast.aurapoints.classes.core.Net;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * CLIENT ONLY. The weak spots a hunter found, for the hunter and the friends around. Painted on the screen over the place on
 * the body, not into the world: sharp on every background and out of a shader pack's reach.
 */
@EventBusSubscriber(modid = ClassesAddon.ID, value = Dist.CLIENT)
final class ClientHunterMarks {
	private ClientHunterMarks() {
	}

	static final class Mark {
		int id, left, gone, silent;
		List<HunterSpots.Point> points = List.of();
		final float[] bitten = new float[HunterSpots.ZONES];
		/** Ticks since a zone broke, -1 = whole (or long ago). */
		final int[] popped = {-1, -1, -1};
		int age;
	}

	private static final Map<Integer, Mark> ALL = new HashMap<>();
	private static final Matrix4f VIEW = new Matrix4f();
	private static Vec3 camera = Vec3.ZERO;

	/** Loads the class, so that the packets have somebody to go to. */
	static void init() {
	}

	static {
		Net.onClient("hunspots", ClientHunterMarks::take);
	}

	private static void take(CompoundTag t) {
		int by = t.getInt("by"), id = t.getInt("id");
		if (id < 0) {
			if (t.getInt("rest") > 0) ClientHunter.rests(t.getInt("was"), t.getInt("rest"));
			Mark m = ALL.get(by);
			// the last spot still bursts
			if (m != null) m.left = Math.min(m.left, 8);
			return;
		}
		ClientHunter.studied(id);
		Mark m = ALL.get(by);
		if (m == null || m.id != id) ALL.put(by, m = new Mark());
		m.id = id;
		m.silent = 0;
		m.left = t.getInt("left");
		m.points = HunterSpots.load(t);
		int gone = t.getInt("gone");
		for (int z = 0; z < HunterSpots.ZONES; z++) {
			if ((gone >> z & 1) != 0 && (m.gone >> z & 1) == 0 && m.age > 0) m.popped[z] = 0;
			m.bitten[z] = t.getFloat("b" + z);
		}
		m.gone = gone;
	}

	@Nullable
	static Mark of(int hunter) {
		return ALL.get(hunter);
	}

	static void clear() {
		ALL.clear();
	}

	@SubscribeEvent
	public static void onTick(ClientTickEvent.Post event) {
		if (ALL.isEmpty() || Minecraft.getInstance().isPaused()) return;
		ALL.values().removeIf(m -> --m.left < 0 || ++m.silent > 40);
		for (Mark m : ALL.values()) {
			m.age++;
			for (int z = 0; z < HunterSpots.ZONES; z++) if (m.popped[z] >= 0 && ++m.popped[z] > 9) m.popped[z] = -1;
		}
	}

	@SubscribeEvent
	public static void onLeave(ClientPlayerNetworkEvent.LoggingOut event) {
		clear();
	}

	@SubscribeEvent
	public static void onStage(RenderLevelStageEvent event) {
		if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
		VIEW.set(event.getProjectionMatrix()).mul(event.getModelViewMatrix());
		camera = event.getCamera().getPosition();
	}

	/** Where on the screen a place in the world is ({x, y} in GUI pixels), null = behind us. */
	@Nullable
	static float[] screen(GuiGraphics g, Vec3 at) {
		Vector4f v = VIEW.transform(new Vector4f((float) (at.x - camera.x), (float) (at.y - camera.y), (float) (at.z - camera.z), 1));
		if (v.w <= 0.05f) return null;
		return new float[]{(v.x / v.w * 0.5f + 0.5f) * g.guiWidth(), (0.5f - v.y / v.w * 0.5f) * g.guiHeight()};
	}

	static Vec3 feet(LivingEntity e, float t) {
		return new Vec3(Mth.lerp(t, e.xo, e.getX()), Mth.lerp(t, e.yo, e.getY()), Mth.lerp(t, e.zo, e.getZ()));
	}

	/** The own spot under the crosshair, -1 = none. With a blade only within reach. */
	static int aimed(LocalPlayer p, float t) {
		Mark m = ALL.get(p.getId());
		if (m == null || m.left <= 8 || !(p.level().getEntity(m.id) instanceof LivingEntity e) || !e.isAlive() || ClientMoves.lying(m.id)) return -1;
		boolean bow = HunterGear.bow(p.getMainHandItem());
		if (!bow && !(Minecraft.getInstance().hitResult instanceof EntityHitResult eh && eh.getEntity() == e)) return -1;
		Vec3 feet = feet(e, t);
		AABB box = e.getBoundingBox().move(feet.subtract(e.position()));
		return HunterSpots.hit(m.points, m.gone, feet, Mth.rotLerp(t, e.yBodyRotO, e.yBodyRot), e.getBbWidth(), e.getBbHeight(), box, p.getEyePosition(t), p.getViewVector(t), bow ? 0.12 : 0.06);
	}

	static void render(GuiGraphics g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer p = mc.player;
		if (p == null || ALL.isEmpty() || mc.options.hideGui) return;
		float t = delta.getGameTimeDeltaPartialTick(true);
		int aimed = aimed(p, t);
		for (var entry : ALL.entrySet()) {
			Mark m = entry.getValue();
			if (!(mc.level.getEntity(m.id) instanceof LivingEntity e) || e == p || ClientMoves.lying(m.id)) continue;
			boolean own = entry.getKey() == p.getId();
			Vec3 feet = feet(e, t);
			float yaw = Mth.rotLerp(t, e.yBodyRotO, e.yBodyRot), w = e.getBbWidth(), h = e.getBbHeight();
			AABB box = e.getBoundingBox().move(feet.subtract(e.position()));
			for (HunterSpots.Point s : m.points) {
				int z = s.zone();
				boolean gone = (m.gone >> z & 1) != 0;
				if (gone && m.popped[z] < 0 || !gone && (!e.isAlive() || m.left <= 8)) continue;
				Vec3 at = HunterSpots.at(s, feet, yaw, w, h);
				if (!HunterSpots.near(at, camera, box, w) || walled(p, at)) continue;
				float[] xy = screen(g, at);
				if (xy == null) continue;
				// as big as the spot is, within reason
				float size = Mth.clamp((float) (0.55 * g.guiHeight() * s.r() / Math.max(0.5, at.distanceTo(camera))), 5.5f, 16);
				if (gone) burst(g, xy, size, (m.popped[z] + t) / 10);
				else icon(g, xy, size, z, own && aimed == z, m.bitten[z], m.left, m.age + t);
			}
		}
	}

	private static boolean walled(LocalPlayer p, Vec3 at) {
		// from behind the own back: not through the own body
		if (!Minecraft.getInstance().options.getCameraType().isFirstPerson() && p.getBoundingBox().clip(camera, at).isPresent()) return true;
		HitResult hit = p.level().clip(new ClipContext(camera, at, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, p));
		return hit.getType() == HitResult.Type.BLOCK && hit.getLocation().distanceTo(at) > 0.35;
	}

	/** An eye for the head, crossed cuts for the arms, a falling arrow for the legs. */
	private static final String[][] SHAPES = {
			{"..###..", ".#...#.", "#..#..#", "#.###.#", "#..#..#", ".#...#.", "..###.."},
			{"##...##", "###.###", ".#####.", "..###..", ".#####.", "###.###", "##...##"},
			{"#..#..#", "#..#..#", "...#...", "...#...", "#######", ".#####.", "...#..."}};

	private static void icon(GuiGraphics g, float[] at, float size, int zone, boolean aimed, float bitten, int left, float age) {
		// the last two seconds it blinks
		if (left < 40 && left / 3 % 2 == 0) return;
		int rgb = aimed ? 0xFFFFFF : bitten > 0 ? 0xFF7A3C : 0xFFC83D;
		float grow = aimed ? 1.25f : 1 + 0.6f * Math.max(0, 1 - age / 6);
		draw(g, SHAPES[zone], at, size / 7 * grow, rgb);
	}

	private static void draw(GuiGraphics g, String[] shape, float[] at, float scale, int rgb) {
		var pose = g.pose();
		pose.pushPose();
		pose.translate(at[0], at[1], -50);
		pose.scale(scale, scale, 1);
		pose.translate(-3.5f, -3.5f, 0);
		// all of the dark edge first, then the light on it
		for (int pass = 0; pass < 2; pass++)
			for (int y = 0; y < 7; y++) {
				String row = shape[y];
				for (int x = 0; x < 7; x++) {
					if (row.charAt(x) != '#') continue;
					int end = x;
					while (end < 7 && row.charAt(end) == '#') end++;
					if (pass == 0) g.fill(x - 1, y - 1, end + 1, y + 2, 0xFF1A120A);
					else g.fill(x, y, end, y + 1, 0xFF000000 | rgb);
					x = end;
				}
			}
		pose.popPose();
	}

	/** It broke: the pieces fly apart. */
	private static void burst(GuiGraphics g, float[] at, float size, float u) {
		float far = size * (0.5f + 1.6f * (1 - (1 - u) * (1 - u))), s = Math.max(0.5f, size * 0.22f * (1 - u));
		for (int i = 0; i < 8; i++) {
			double a = Math.PI / 4 * i + 0.3;
			var pose = g.pose();
			pose.pushPose();
			pose.translate(at[0] + Math.cos(a) * far, at[1] + Math.sin(a) * far, -50);
			pose.scale(s, s, 1);
			g.fill(-2, -2, 2, 2, 0xFF1A120A);
			g.fill(-1, -1, 1, 1, i % 2 == 0 ? 0xFFFFFFFF : 0xFFFFC83D);
			pose.popPose();
		}
	}

	@EventBusSubscriber(modid = ClassesAddon.ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
	static final class Layers {
		private Layers() {
		}

		@SubscribeEvent
		public static void layers(RegisterGuiLayersEvent event) {
			event.registerBelow(VanillaGuiLayers.CROSSHAIR, ClassesAddon.id("hunter_marks"), ClientHunterMarks::render);
		}
	}
}
