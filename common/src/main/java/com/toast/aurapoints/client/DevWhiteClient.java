package com.toast.aurapoints.client;

import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.ClientTickEvent;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;

/**
 * DEV ONLY (system property aurapoints.whitetest = ticks to wait): your own player shows every move of the Incandescent
 * (/auradev white NAME), pictures on the tick: run/screenshots/white_*.png. aurapoints.whiteonly = some of them: blade,light
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class DevWhiteClient {

	private DevWhiteClient() {
	}

	private static final int WAIT = Integer.getInteger("aurapoints.whitetest", -1);
	private static final String ONLY = System.getProperty("aurapoints.whiteonly", "");

	/** The move, the camera, how far it looks down, ticks until the next one, and when to take a picture. */
	private record Scene(String move, CameraType camera, float down, int length, int... shots) {
	}

	private static final CameraType EYES = CameraType.FIRST_PERSON, BACK = CameraType.THIRD_PERSON_BACK, FRONT = CameraType.THIRD_PERSON_FRONT;
	private static final Scene[] SCENES = {
			new Scene("kindle", EYES, 5, 34, 30), new Scene("none", FRONT, 5, 6, 4), new Scene("blade", EYES, 8, 18, 3, 6, 8, 10), new Scene("blade", BACK, 20, 18, 3, 6, 8, 10),
			new Scene("call", FRONT, 8, 26, 4, 20), new Scene("none", EYES, 5, 8, 5), new Scene("comet", BACK, 14, 14, 2, 4, 6),
			new Scene("star", BACK, 5, 14, 10), new Scene("streak", BACK, 15, 14, 3, 8), new Scene("sear", BACK, 15, 12, 2),
			new Scene("light", FRONT, 5, 36, 12, 32), new Scene("none", BACK, 5, 8, 5)};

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
			mc.options.fov().set(s.camera == EYES ? 70 : s.move.equals("star") || s.move.equals("blade") || s.move.equals("streak") ? 60 : 32);
			mc.player.setYRot(0);
			mc.player.setXRot(s.down);
			if (!s.move.equals("none")) mc.player.connection.sendCommand("auradev white " + s.move);
		}
		Scene s = SCENES[scene];
		for (int shot : s.shots) if (s.length - at == shot) grab(mc, String.format(java.util.Locale.ROOT, "%02d_%s_%s_%02d", scene, s.move, s.camera == EYES ? "eyes" : s.camera == BACK ? "back" : "front", shot));
	}

	private static void grab(Minecraft mc, String name) {
		Screenshot.grab(mc.gameDirectory, "white_" + name + ".png", mc.getMainRenderTarget(), m -> {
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
					com.toast.aurapoints.AuraPoints.LOGGER.info("[whitepics] done");
				});
			}, "white shot");
			wait.setDaemon(true);
			wait.start();
		}
	}
}
