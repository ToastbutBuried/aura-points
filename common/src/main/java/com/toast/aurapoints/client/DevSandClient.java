package com.toast.aurapoints.client;

import com.toast.aurapoints.AuraPoints;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.ClientTickEvent;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * DEV ONLY (system property aurapoints.sandtest = ticks to wait): Sand's moves one after the other (/auradev sandcast), with a
 * screenshot (run/screenshots/sand_*.png) at every step. aurapoints.sandcasts = "slip,wall-eyes,caught-eyes": the move, and
 * "eyes" for first person; else from a camera that stays where it is, to the side.
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class DevSandClient {

	private DevSandClient() {
	}

	private static final int WAIT = Integer.getInteger("aurapoints.sandtest", -1), EVERY = 95;
	private static final String[] CASTS = System.getProperty("aurapoints.sandcasts", "caught-eyes,slip,burrow,devil,blast,flight,quicksand,spear,wall,tomb,shatter,dune,storm,storm-eyes").split(",");
	/** Ticks of the shots; the move is made at 15. */
	private static final int[] SHOTS = {16, 17, 18, 19, 20, 24, 30, 40, 55, 58, 62, 75};
	private static final Vec3 HOME = new Vec3(4100.5, -60, 0.5);
	private static int t = -1;

	private static boolean eyes(int item) {
		return item < CASTS.length && CASTS[item].endsWith("-eyes");
	}

	/** Where the camera goes (mixin/CameraMixin), null = where it belongs. */
	public static double[] pose(float partial) {
		if (WAIT < 0 || t < WAIT) return null;
		int item = (t - WAIT) / EVERY;
		if (item >= CASTS.length || eyes(item)) return null;
		boolean wide = CASTS[item].equals("storm") || CASTS[item].equals("dune");
		Vec3 at = HOME.add(0, wide ? 2 : 1.3, 4), cam = HOME.add(wide ? 13 : 6.5, wide ? 7 : 3, wide ? -8 : -1.5), d = at.subtract(cam);
		return new double[]{cam.x, cam.y, cam.z, Mth.atan2(d.z, d.x) * Mth.RAD_TO_DEG - 90, -Mth.atan2(d.y, d.horizontalDistance()) * Mth.RAD_TO_DEG};
	}

	@SubscribeEvent
	public static void onTick(ClientTickEvent.Pre event) {
		if (WAIT < 0) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null || mc.isPaused()) return;
		int n = ++t - WAIT;
		if (n < 0) return;
		int item = n / EVERY, c = n % EVERY;
		if (item >= CASTS.length) {
			if (n == CASTS.length * EVERY) AuraPoints.LOGGER.info("[sandshow] done");
			return;
		}
		String cast = CASTS[item].split("-")[0];
		mc.options.setCameraType(eyes(item) ? CameraType.FIRST_PERSON : CameraType.THIRD_PERSON_BACK);
		mc.options.hideGui = !eyes(item);
		if (c == 0) {
			mc.player.connection.sendUnsignedCommand("kill @e[type=husk]");
			mc.player.connection.sendUnsignedCommand("tp @s " + HOME.x + " " + HOME.y + " " + HOME.z + " 0 8");
		}
		if (c == 10 && !cast.equals("caught")) mc.player.connection.sendUnsignedCommand("auradev sandcast " + cast);
		if (c == 10 && cast.equals("caught")) SandstormSky.start(70, "caught");
		for (int s : SHOTS) {
			if (c == s) Screenshot.grab(mc.gameDirectory, "sand_" + CASTS[item] + "_" + (s < 10 ? "0" : "") + s + ".png", mc.getMainRenderTarget(), m -> {
			});
		}
	}
}
