package com.toast.aurapoints.client;

import com.toast.aurapoints.AuraPoints;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.ClientTickEvent;
import com.toast.aurapoints.shim.neoforge.client.event.MovementInputUpdateEvent;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.Locale;

/**
 * DEV ONLY (system property aurapoints.fatetest = ticks to wait): Fate's cards one after the other (/auradev fatecard), with a
 * screenshot (run/screenshots/fate_*.png) at every step. aurapoints.fatecards = "piano-tap,boat-sneak-eyes": card, mode
 * (tap, sneak, slam) and "eyes" for first person; else from a camera beside the player.
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class DevFateClient {

	private DevFateClient() {
	}

	private static final int WAIT = Integer.getInteger("aurapoints.fatetest", -1), EVERY = Integer.getInteger("aurapoints.fateevery", 110);
	private static final String[] CARDS = System.getProperty("aurapoints.fatecards", "piano-tap").split(",");
	/** Ticks of the shots; 30 = the card is used. */
	private static final int[] SHOTS = {26, 36, 42, 50, 60, 75, 95};
	/** House Rules ("lava-rule"): longer, from further back; what is not in LONG is cut off. */
	private static final int[] RULE_SHOTS = {18, 27, 33, 44, 70, 98, 125, 155, 180, 240, 299, 304, 307, 312, 325, 341, 345, 348, 354};
	private static final java.util.Map<String, Integer> LONG = java.util.Map.of("chairs", 390, "lava", 340, "light", 170, "moon", 170, "seat", 170, "swap", 170);
	private static int item, since;
	private static int t = -1;
	private static boolean eyes, walk;

	/** Where the camera goes (mixin/CameraMixin), null = where it belongs. */
	public static double[] pose(float partial) {
		Minecraft mc = Minecraft.getInstance();
		if (WAIT < 0 || eyes || t < WAIT || mc.player == null) return null;
		Vec3 me = mc.player.getPosition(partial), at = me.add(0, 1.7, 3.2), cam = me.add(6.2, 3.1, -3.4), d = at.subtract(cam);
		if (item < CARDS.length && CARDS[item].contains("-rule") && !CARDS[item].startsWith("ace") && !CARDS[item].startsWith("falls")) {
			at = me.add(0, 4.2, 9);
			cam = me.add(5, 4.5, -5);
			d = at.subtract(cam);
		}
		return new double[]{cam.x, cam.y, cam.z, Mth.atan2(d.z, d.x) * Mth.RAD_TO_DEG - 90, -Mth.atan2(d.y, d.horizontalDistance()) * Mth.RAD_TO_DEG};
	}

	@SubscribeEvent
	public static void onInput(MovementInputUpdateEvent event) {
		if (WAIT < 0 || t < WAIT) return;
		event.getInput().forwardImpulse = walk ? 1 : 0;
		int i = item, c = t - WAIT - since;
		if (i < CARDS.length && CARDS[i].startsWith("rubber-sneak")) event.getInput().jumping = c > 38 && c < 46;
	}

	@SubscribeEvent
	public static void onTick(ClientTickEvent.Pre event) {
		if (WAIT < 0) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null || mc.isPaused()) return;
		int n = ++t - WAIT;
		if (n < 0) return;
		if (n == 0) item = since = 0;
		int long_ = item >= CARDS.length ? 0 : CARDS[item].contains("-rule") ? LONG.getOrDefault(CARDS[item].split("-")[0], 100) : EVERY;
		if (item < CARDS.length && n - since >= long_) {
			item++;
			since = n;
		}
		int i = item, c = n - since;
		if (i >= CARDS.length) {
			if (c == 0) AuraPoints.LOGGER.info("[fateshow] done");
			walk = false;
			return;
		}
		String[] what = CARDS[i].split("-");
		eyes = what.length > 2;
		mc.options.setCameraType(eyes ? CameraType.FIRST_PERSON : CameraType.THIRD_PERSON_BACK);
		mc.options.hideGui = !eyes;
		if (c == 0) {
			mc.player.connection.sendUnsignedCommand("tp @s 3100 -60 0 0 " + (what[1].equals("sneak") ? 12 : 4));
			mc.player.connection.sendUnsignedCommand(what[1].equals("rule") ? "auradev faterule " + what[0] : what[1].equals("key") ? "auradev fatekey " + what[0] : "auradev fatecard " + what[0] + " " + what[1]);
		}
		if (what[0].equals("marked") && (c == 40 || c == 55)) FateFx.scroll(mc.player.getInventory(), -1);
		// what is played on yourself is there to be walked with
		walk = what[1].equals("sneak") && c > 42 && (what[0].equals("boat") || what[0].equals("chicken") || what[0].equals("death") || what[0].equals("treadmill") || what[0].equals("lag") || what[0].equals("rubber") || what[0].equals("horns"));
		for (int s : what[1].equals("rule") ? RULE_SHOTS : SHOTS) {
			if (s == c) Screenshot.grab(mc.gameDirectory, "fate_" + String.format(Locale.ROOT, "%02d_%s_%03d.png", i, CARDS[i], c), mc.getMainRenderTarget(), m -> {
			});
		}
	}
}
