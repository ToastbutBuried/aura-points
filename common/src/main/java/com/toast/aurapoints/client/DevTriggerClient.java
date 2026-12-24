package com.toast.aurapoints.client;

import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.ClientTickEvent;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;

/**
 * DEV ONLY (system property aurapoints.triggerfilm = ticks to wait): your own player shows every move of the Trigger branch
 * (/auradev triggermove NAME), pictures on the tick: run/screenshots/trigger_*.png. aurapoints.triggeronly = some of them: coin,click
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class DevTriggerClient {

	private DevTriggerClient() {
	}

	private static final int WAIT = Integer.getInteger("aurapoints.triggerfilm", -1);
	private static final String ONLY = System.getProperty("aurapoints.triggeronly", "");

	/** The move, the camera, how far it looks down, ticks until the next one, and when to take a picture. */
	private record Scene(String move, String camera, float down, int length, int... shots) {
	}

	private static final String EYES = "eyes", BACK = "back", LEFT = "left", RIGHT = "right";
	/** Whoever looks on from in front. */
	private static net.minecraft.world.entity.decoration.ArmorStand onlooker;

	private static void camera(Minecraft mc, String from) {
		boolean on = from.equals(LEFT) || from.equals(RIGHT);
		mc.options.setCameraType(on || from.equals(BACK) ? CameraType.THIRD_PERSON_BACK : CameraType.FIRST_PERSON);
		mc.options.fov().set(on ? 50 : 70);
		if (!on) {
			mc.setCameraEntity(mc.player);
			return;
		}
		if (onlooker == null || onlooker.level() != mc.level) onlooker = new net.minecraft.world.entity.decoration.ArmorStand(net.minecraft.world.entity.EntityType.ARMOR_STAND, mc.level);
		var to = mc.player.position().add(0, 1.15, 0.3);
		var at = mc.player.position().add(from.equals(LEFT) ? 2.3 : -2.3, 1.5, 2.1);
		var way = to.subtract(at);
		// the camera stands four blocks behind them
		at = at.add(way.normalize().scale(4));
		onlooker.moveTo(at.x, at.y - onlooker.getEyeHeight(), at.z, (float) Math.toDegrees(Math.atan2(-way.x, way.z)), (float) -Math.toDegrees(Math.atan2(way.y, way.horizontalDistance())));
		onlooker.setYHeadRot(onlooker.getYRot());
		onlooker.setOldPosAndRot();
		onlooker.yHeadRotO = onlooker.getYRot();
		mc.setCameraEntity(onlooker);
	}
	private static final Scene[] SCENES = {
			// the poses, from in front of the right hand (RIGHT) and the left one (LEFT)
			new Scene("mobs", EYES, 5, 12), new Scene("prime", RIGHT, 5, 16, 1, 2, 3, 5, 8, 12), new Scene("click", RIGHT, 5, 20, 0, 1, 2, 3, 5, 8, 12), new Scene("prime", EYES, 5, 14, 1, 2, 3, 4, 6, 10),
			new Scene("click", EYES, 5, 24, 0, 1, 2, 3, 4, 6, 9, 14),
			new Scene("coin", RIGHT, 5, 26, 1, 2, 3, 4, 6, 9, 14, 24), new Scene("click", EYES, 10, 16, 1, 4), new Scene("coin", EYES, 5, 26, 1, 2, 4, 6, 20), new Scene("clear", EYES, 5, 6),
			new Scene("nomobs", EYES, 40, 5), new Scene("hold", RIGHT, 48, 24, 1, 3, 5, 8, 12, 20), new Scene("hold", EYES, 48, 24, 1, 3, 5, 8, 12, 20), new Scene("clear", EYES, 0, 6),
			new Scene("hold", RIGHT, 0, 16, 1, 2, 3, 5, 9, 14), new Scene("release", RIGHT, 0, 16, 1, 2, 4), new Scene("hold", EYES, 3, 24, 1, 2, 3, 5, 9, 14, 22), new Scene("release", EYES, 3, 16, 1, 2, 4), new Scene("clear", EYES, 0, 5),
			// somebody else's face, seen from in front
			new Scene("cow", EYES, 10, 10), new Scene("prime", LEFT, 14, 10, 4), new Scene("face", LEFT, 14, 30, 1, 2, 3, 4, 5, 6, 7, 9, 14, 26), new Scene("hit", LEFT, 14, 20, 1, 2, 3, 4, 5, 6, 8, 12),
			// the Seeker and the warm spot
			new Scene("nomobs", EYES, 5, 4), new Scene("seeker", RIGHT, 30, 24, 1, 2, 4, 6, 9, 14, 20), new Scene("mobs", EYES, 30, 40, 4, 10, 14, 18, 22, 26, 34), new Scene("clear", EYES, 30, 14, 1, 3, 6),
			new Scene("nomobs", EYES, 40, 4), new Scene("warm", LEFT, 55, 24, 1, 3, 5, 9, 14, 22), new Scene("none", EYES, 55, 30, 4, 20), new Scene("clear", EYES, 55, 40, 4, 14, 30),
			// Catch
			new Scene("mobs", EYES, 5, 6), new Scene("catch", LEFT, 5, 14, 1, 2, 3, 5, 8, 12), new Scene("hurt", LEFT, 5, 24, 1, 2, 3, 4, 6, 8, 11), new Scene("catch", LEFT, 5, 60, 38, 41, 43, 46), new Scene("nomobs", EYES, 0, 4),
			// the Ultimate: twice, so the second press takes it back
			new Scene("time", RIGHT, 5, 40, 1, 2, 4, 6, 8, 10, 14, 20, 30), new Scene("time", RIGHT, 5, 40, 1, 3, 6, 10, 14, 18, 21, 23, 26, 30), new Scene("time", EYES, 0, 40, 2, 5, 8, 12, 20, 38), new Scene("away", BACK, 14, 20, 10),
			new Scene("time", EYES, 0, 34, 1, 4, 8, 14, 20, 24), new Scene("clear", EYES, 0, 12, 3, 8), new Scene("home", EYES, 0, 8), new Scene("wall", EYES, 10, 30, 2, 6, 24), new Scene("nowall", EYES, 0, 8),
			// another player, and what you see of their New Face; then theirs on you
			new Scene("nomobs", EYES, 0, 4), new Scene("other", EYES, 0, 30, 20), new Scene("othercow", EYES, 5, 30, 1, 3, 4, 5, 6, 8, 12, 26), new Scene("otherhit", EYES, 5, 24, 1, 3, 4, 5, 6, 8, 20),
			new Scene("home", EYES, 0, 10), new Scene("otherface", EYES, 0, 40, 1, 3, 4, 5, 6, 8, 14, 36), new Scene("otherhit", EYES, 0, 20, 4, 14), new Scene("home", EYES, 0, 10), new Scene("takeface", LEFT, 0, 30, 2, 4, 6, 10, 26), new Scene("othergone", LEFT, 0, 30, 4, 20),
			new Scene("clear", EYES, 0, 12)};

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
				camera(mc, EYES);
				mc.setScreen(new HudEditorScreen());
				AuraShot.later(mc, "zz_aurahud");
				return;
			}
			Scene s = SCENES[scene];
			at = s.length;
			mc.player.setYRot(0);
			mc.player.setXRot(s.down);
			camera(mc, s.camera);
			if (s.move.equals("home")) mc.player.connection.sendCommand("tp @s 2000.5 -60 2000.5 0 0");
			else if (s.move.equals("away")) mc.player.connection.sendCommand("tp @s 2003.5 -60 2003.5 0 0");
			// the thumb and its sound come from the key press
			if (s.move.equals("click")) TriggerFx.onKey(1);
			if (!s.move.equals("none") && !s.move.equals("home") && !s.move.equals("away")) mc.player.connection.sendCommand("auradev triggermove " + s.move);
		}
		Scene s = SCENES[scene];
		for (int shot : s.shots) if (s.length - at == shot) grab(mc, String.format(java.util.Locale.ROOT, "%02d_%s_%s_%02d", scene, s.move, s.camera, shot));
	}

	private static void grab(Minecraft mc, String name) {
		Screenshot.grab(mc.gameDirectory, "trigger_" + name + ".png", mc.getMainRenderTarget(), m -> {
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
					com.toast.aurapoints.AuraPoints.LOGGER.info("[triggerpics] done");
				});
			}, "trigger shot");
			wait.setDaemon(true);
			wait.start();
		}
	}
}
