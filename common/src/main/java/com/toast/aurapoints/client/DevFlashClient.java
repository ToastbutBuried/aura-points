package com.toast.aurapoints.client;

import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.ClientTickEvent;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;

/**
 * DEV ONLY (system property aurapoints.flashfilm = ticks to wait): your own player shows every move of the Flash branch
 * (/auradev flashmove NAME), pictures on the tick: run/screenshots/flash_*.png. aurapoints.flashonly = some of them: fan,wire
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class DevFlashClient {

	private DevFlashClient() {
	}

	private static final int WAIT = Integer.getInteger("aurapoints.flashfilm", -1);
	private static final String ONLY = System.getProperty("aurapoints.flashonly", "");

	/** The move, the camera, how far it looks down, ticks until the next one, and when to take a picture. */
	private record Scene(String move, CameraType camera, float down, int length, int... shots) {
	}

	private static final CameraType EYES = CameraType.FIRST_PERSON, BACK = CameraType.THIRD_PERSON_BACK, FRONT = CameraType.THIRD_PERSON_FRONT;
	private static final Scene[] SCENES = {
			new Scene("mobs", EYES, 0, 10), new Scene("tag", EYES, 3, 14, 10), new Scene("knife", EYES, 3, 24, 1, 2, 16), new Scene("fan", BACK, 12, 26, 2, 5, 20),
			new Scene("flash", BACK, 12, 14, 1, 3, 8), new Scene("home", EYES, 0, 6), new Scene("nomobs", EYES, 0, 5), new Scene("fan", EYES, 5, 20, 2, 16), new Scene("wire", EYES, 5, 14, 5, 10),
			new Scene("all", BACK, 12, 50, 3, 12, 30), new Scene("hit", BACK, 12, 8, 2, 4), new Scene("near", EYES, 5, 10, 6), new Scene("hit", EYES, 5, 10, 2, 4), new Scene("home", EYES, 0, 6),
			new Scene("fan", BACK, 12, 14, 2, 4), new Scene("recall", BACK, 12, 14, 1, 3), new Scene("none", BACK, 0, 170), new Scene("mobs", BACK, 12, 6), new Scene("fan", BACK, 12, 20),
			new Scene("circuit", BACK, 12, 24, 1, 3, 6, 10), new Scene("home", EYES, 0, 6), new Scene("nomobs", EYES, 0, 5), new Scene("knife", EYES, 0, 12), new Scene("near", EYES, 0, 10, 6),
			new Scene("divert", FRONT, 8, 14, 8), new Scene("hurt", BACK, 12, 10, 1, 3), new Scene("flash", EYES, 0, 12, 1, 6), new Scene("clear", EYES, 0, 5)};

	private static int t = -1, scene = -1, at;

	@SubscribeEvent
	public static void onTick(ClientTickEvent.Post event) {
		if (WAIT < 0) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null || mc.isPaused() || ++t < WAIT) return;
		if (scene >= SCENES.length) return;
		if (scene < 0 || --at <= 0) {
			do scene++;
			while (scene < SCENES.length && !ONLY.isEmpty() && !("," + ONLY + ",").contains("," + SCENES[scene].move + ","));
			if (scene >= SCENES.length) {
				mc.options.setCameraType(EYES);
				mc.setScreen(new HudEditorScreen());
				AuraShot.later(mc, "zz_aurahud");
				return;
			}
			Scene s = SCENES[scene];
			at = s.length;
			mc.options.setCameraType(s.camera);
			// closer from outside
			mc.options.fov().set(70);
			mc.player.setYRot(0);
			mc.player.setXRot(s.down);
			if (s.move.equals("home")) mc.player.connection.sendCommand("tp @s 2000.5 -60 2000.5 0 0");
			else if (s.move.equals("near")) mc.player.connection.sendCommand("tp @s 2000.5 -60 2004.2 0 0");
			else if (!s.move.equals("none")) mc.player.connection.sendCommand("auradev flashmove " + s.move);
		}
		Scene s = SCENES[scene];
		for (int shot : s.shots) if (s.length - at == shot) grab(mc, String.format(java.util.Locale.ROOT, "%02d_%s_%s_%02d", scene, s.move, s.camera == EYES ? "eyes" : s.camera == BACK ? "back" : "front", shot));
	}

	private static void grab(Minecraft mc, String name) {
		Screenshot.grab(mc.gameDirectory, "flash_" + name + ".png", mc.getMainRenderTarget(), m -> {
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
					com.toast.aurapoints.AuraPoints.LOGGER.info("[flashpics] done");
				});
			}, "flash shot");
			wait.setDaemon(true);
			wait.start();
		}
	}
}
