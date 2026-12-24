package com.toast.aurapoints.client;

import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.ClientTickEvent;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;

/**
 * DEV ONLY (system property aurapoints.sporefilm = ticks to wait): your own player shows every move of the Spore branch
 * (/auradev sporemove NAME), pictures on the tick: run/screenshots/spore_*.png.
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class DevSporeClient {

	private DevSporeClient() {
	}

	private static final int WAIT = Integer.getInteger("aurapoints.sporefilm", -1);
	/** aurapoints.sporefrom / sporeto: only the scenes with these numbers. */
	private static final int FROM = Integer.getInteger("aurapoints.sporefrom", 0), TO = Integer.getInteger("aurapoints.sporeto", 999);

	/** The move, the camera, how far it looks down, ticks until the next one, and when to take a picture. */
	private record Scene(String move, CameraType camera, float down, int length, int... shots) {
	}

	private static final CameraType EYES = CameraType.FIRST_PERSON, SIDE = null, BACK = CameraType.THIRD_PERSON_BACK, FRONT = CameraType.THIRD_PERSON_FRONT;
	private static final Scene[] SCENES = {
			new Scene("home", EYES, 0, 10), new Scene("mobs", EYES, 0, 10), new Scene("puff", EYES, 0, 30, 2, 5, 7, 9, 10, 12, 20, 28), new Scene("puff", BACK, 10, 100, 2, 4, 6, 20, 60), new Scene("nomobs", EYES, 0, 5),
			new Scene("bounce", EYES, 22, 40, 1, 4, 6, 8, 11, 30), new Scene("bounce", BACK, 25, 20, 3, 6), new Scene("jump", BACK, 20, 50, 3, 5, 6, 7, 8, 10, 14, 24), new Scene("home", EYES, 0, 25),
			new Scene("clear", EYES, 0, 12), new Scene("trap", EYES, 25, 40, 2, 5, 8, 12, 16, 38), new Scene("mobs", EYES, 25, 4), new Scene("bait", EYES, 25, 24, 1, 2, 3, 4, 5, 7, 9, 12), new Scene("nomobs", EYES, 0, 70),
			new Scene("trip", EYES, 25, 40, 1, 4, 7, 10, 12, 30), new Scene("clear", EYES, 25, 16, 2, 5, 8),
			new Scene("mobs", EYES, 0, 4), new Scene("infect1", EYES, 0, 16, 3, 6, 14), new Scene("infect3", EYES, 0, 30, 4, 8, 28), new Scene("sprout", EYES, 0, 24, 2, 5, 8, 20), new Scene("drop", EYES, 12, 10, 1, 4, 8),
			new Scene("drop", BACK, 12, 20, 18), new Scene("pop", EYES, 0, 24, 3, 5, 6, 7, 8, 10, 14), new Scene("infect2", BACK, 12, 6), new Scene("sprout", BACK, 12, 20, 4, 8, 12), new Scene("pop", BACK, 12, 20, 2, 4, 6),
			new Scene("live", EYES, 0, 4), new Scene("infect2", EYES, 0, 12), new Scene("hijack", EYES, 0, 60, 3, 6, 10, 30, 55), new Scene("clear", EYES, 0, 10), new Scene("mobs", EYES, 0, 4), new Scene("infect2", EYES, 5, 6),
			new Scene("hijack", BACK, 8, 20, 4, 8, 12), new Scene("kill", EYES, 8, 30, 3, 8, 14, 28), new Scene("nomobs", EYES, 0, 5), new Scene("hungry", EYES, 0, 5),
			new Scene("clear", EYES, 0, 15), new Scene("bounce", EYES, 12, 20), new Scene("away", EYES, 0, 20, 15), new Scene("root", EYES, 10, 60, 2, 5, 9, 12, 14, 16, 18, 20, 24, 30, 40), new Scene("away", BACK, 10, 20),
			new Scene("root", BACK, 15, 60, 2, 5, 8, 11, 14, 16, 18, 20, 22, 26, 34), new Scene("clear", BACK, 0, 20),
			new Scene("crust", FRONT, 5, 40, 1, 3, 5, 8, 11, 14, 30), new Scene("hurt", FRONT, 5, 14, 1, 2, 4, 8), new Scene("hurt", FRONT, 5, 14, 2, 5), new Scene("hurt", FRONT, 5, 20, 1, 2, 3, 5, 8),
			new Scene("crustfull", FRONT, 5, 30, 4, 12, 28), new Scene("none", BACK, 5, 10, 5), new Scene("clear", FRONT, 5, 14, 1, 3, 5, 7), new Scene("trip", BACK, 12, 30, 4, 8, 12, 16), new Scene("trap", BACK, 12, 20, 3, 5),
			new Scene("clear", EYES, 0, 10), new Scene("mobs", EYES, 0, 5), new Scene("copies", EYES, 0, 110, 4, 10, 40, 95), new Scene("home", EYES, 0, 10), new Scene("titan", FRONT, 10, 75, 2, 6, 10, 16, 24, 32, 38, 42, 50, 56, 62, 70),
			new Scene("mobs", FRONT, 10, 60, 5, 10, 14, 20, 40), new Scene("walk", BACK, 15, 40, 6, 10, 14, 18, 22, 30), new Scene("none", EYES, 15, 30, 10, 25), new Scene("off", BACK, 10, 45, 2, 8, 14, 20, 28), new Scene("nomobs", EYES, 0, 5), new Scene("foe", EYES, 0, 40, 10), new Scene("clear", EYES, 0, 5),
			// from 64 on: what the first round didn't show well
			new Scene("home", EYES, 30, 10), new Scene("nomobs", EYES, 30, 8), new Scene("trap", EYES, 30, 40, 2, 5, 8, 12, 16, 38), new Scene("bait", EYES, 30, 24, 1, 2, 3, 4, 5, 6, 7, 8, 10, 12, 14), new Scene("nomobs", EYES, 0, 60),
			new Scene("mobs", EYES, 5, 6), new Scene("puff", EYES, 5, 90, 4, 6, 8, 12, 20, 40, 80), new Scene("hungry", EYES, 12, 4), new Scene("kill", EYES, 12, 50, 2, 5, 8, 12, 30), new Scene("eat", SIDE, 0, 16, 1, 3, 5, 8),
			new Scene("home", FRONT, 5, 6), new Scene("nomobs", FRONT, 5, 60), new Scene("crust", FRONT, 5, 30, 28), new Scene("hurt", FRONT, 5, 14, 1, 2, 4, 8), new Scene("hurt", FRONT, 5, 20, 1, 2, 3, 4, 5, 6, 8),
			new Scene("crustfull", FRONT, 5, 40, 2, 4, 6, 8, 10, 14, 38), new Scene("hurt", FRONT, 5, 14, 2, 6), new Scene("clear", FRONT, 5, 14, 1, 2, 3, 4, 5, 6, 8), new Scene("nomobs", FRONT, 5, 5),
			new Scene("bounce", SIDE, 60, 20, 2, 4, 6, 8, 10), new Scene("jump", SIDE, 60, 30, 2, 3, 4, 5, 6, 7, 8, 10, 12), new Scene("away", SIDE, 45, 30), new Scene("root", SIDE, 45, 50, 3, 6, 9, 12, 14, 15, 16, 17, 18, 20, 22, 26, 30),
			new Scene("clear", SIDE, 0, 20), new Scene("home", SIDE, 0, 10), new Scene("titan", SIDE, 0, 60, 1, 2, 4, 8, 14, 20, 26, 32, 37, 39, 41, 44, 55), new Scene("live", SIDE, 0, 70, 20, 26, 30, 33, 35, 37, 39, 42, 46, 60),
			new Scene("walk", SIDE, 0, 60, 4, 7, 10, 13, 16, 19, 22, 40), new Scene("off", SIDE, 0, 45, 2, 6, 10, 14, 18, 22, 28), new Scene("clear", EYES, 0, 5),
			new Scene("home", EYES, 45, 10), new Scene("nomobs", EYES, 45, 10), new Scene("bounce", EYES, 45, 30), new Scene("away", EYES, 0, 40), new Scene("root", EYES, 0, 50, 2, 5, 8, 11, 13, 14, 15, 16, 17, 18, 20, 24, 30),
			new Scene("clear", EYES, 0, 5), new Scene("home", SIDE, 45, 10), new Scene("bounce", SIDE, 45, 30), new Scene("away", SIDE, 0, 280), new Scene("root", SIDE, 0, 50, 2, 5, 8, 11, 13, 14, 15, 16, 17, 18, 20, 24, 30), new Scene("clear", EYES, 0, 5),
			// what a player feels who gets hijacked
			new Scene("home", EYES, 10, 10), new Scene("stumble", EYES, 10, 40, 1, 3, 5, 7, 9, 11, 13, 15, 17, 19, 22, 26, 34), new Scene("stumble", BACK, 10, 40, 1, 4, 7, 10, 13, 16, 19, 22, 30), new Scene("clear", EYES, 0, 5)};

	/** Dev film: eight blocks to the side of you, looking at you (mixin/CameraMixin); null = the game's own camera. */
	public static double[] pose(float partial) {
		var p = Minecraft.getInstance().player;
		if (WAIT < 0 || p == null || scene < 0 || scene >= SCENES.length || SCENES[scene].camera != SIDE) return null;
		var at = p.getPosition(partial);
		double low = p.isPassenger() ? 2 : 0;
		return new double[]{at.x - 6 - low * 1.5, at.y + 1.6 - low, at.z + 1.5, -90 - 14, 6};
	}

	/** Forward is held down until then. */
	private static int walk;
	private static int t = -1, scene = -1, at;

	@SubscribeEvent
	public static void onTick(ClientTickEvent.Post event) {
		if (WAIT < 0) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null || mc.isPaused() || ++t < WAIT) return;
		if (scene >= SCENES.length) return;
		if (scene < 0 || --at <= 0) {
			do scene++;
			while (scene < SCENES.length && (scene < FROM || scene > TO));
			if (scene >= SCENES.length) {
				mc.options.setCameraType(EYES);
				mc.setScreen(new HudEditorScreen());
				AuraShot.later(mc, "zz_aurahud");
				return;
			}
			Scene s = SCENES[scene];
			at = s.length;
			mc.options.setCameraType(s.camera == SIDE ? BACK : s.camera);
			// closer from outside
			mc.options.fov().set(70);
			mc.player.setYRot(0);
			mc.player.setXRot(s.down);
			if (s.move.equals("home")) mc.player.connection.sendCommand("tp @s 2000.5 -60 2000.5 0 0");
			else if (s.move.equals("away")) mc.player.connection.sendCommand("tp @s 2000.5 -60 1990.5 0 0");
			else if (s.move.equals("walk")) walk = s.length;
			else if (!s.move.equals("none")) mc.player.connection.sendCommand("auradev sporemove " + s.move);
		}
		mc.options.keyUp.setDown(walk-- > 0);
		// the server has to know where the next one looks before its command comes
		if (at <= 3 && scene + 1 < SCENES.length) mc.player.setXRot(SCENES[scene + 1].down);
		Scene s = SCENES[scene];
		for (int shot : s.shots) if (s.length - at == shot) grab(mc, String.format(java.util.Locale.ROOT, "%02d_%s_%s_%02d", scene, s.move, s.camera == EYES ? "eyes" : s.camera == BACK ? "back" : s.camera == SIDE ? "side" : "front", shot));
	}

	private static void grab(Minecraft mc, String name) {
		Screenshot.grab(mc.gameDirectory, "spore_" + name + ".png", mc.getMainRenderTarget(), m -> {
		});
	}

	/** One picture a moment from now. */
	private static final class AuraShot {
		static void later(Minecraft mc, String name) {
			Thread wait = new Thread(() -> {
				try {
					Thread.sleep(1500);
				} catch (InterruptedException ignored) {
					return;
				}
				mc.execute(() -> {
					grab(mc, name);
					com.toast.aurapoints.AuraPoints.LOGGER.info("[sporepics] done");
				});
			}, "spore shot");
			wait.setDaemon(true);
			wait.start();
		}
	}
}
