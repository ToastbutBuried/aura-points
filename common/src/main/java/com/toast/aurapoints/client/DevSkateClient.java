package com.toast.aurapoints.client;

import com.toast.aurapoints.network.AbilityKeyPacket;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.ClientTickEvent;
import com.toast.aurapoints.shim.neoforge.client.event.MovementInputUpdateEvent;
import com.toast.aurapoints.shim.neoforge.network.PacketDistributor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * DEV ONLY (system property aurapoints.skatetest = ticks to wait): your own player skates a fixed course towards +z (flat, a spin jump,
 * a hill, water, curves, a brake), seen from a camera beside them; screenshots run/screenshots/skate_*.png and a log line
 * every few ticks. The scenario's commands build the course and pick the branch.
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class DevSkateClient {

	private DevSkateClient() {
	}

	private static final int WAIT = Integer.getInteger("aurapoints.skatetest", -1);
	/** First person all the way (the HUD, the ice ahead). */
	private static final boolean OWN_EYES = Boolean.getBoolean("aurapoints.skateeyes");
	/** With this, instead of the course: every move once from the side and once through your own eyes (ability/SkateMoves). */
	private static final boolean MOVES = System.getProperty("aurapoints.skatemoves") != null;
	/** All of them, or the ones named in the property: slash,lance */
	private static final String[] NAMES = System.getProperty("aurapoints.skatemoves", "true").equals("true") ? new String[]{"slash", "stop", "whirl", "lance", "ramp", "slick", "burst", "wall"}
			: System.getProperty("aurapoints.skatemoves").split(",");
	private static final boolean LONG = System.getProperty("aurapoints.skatemoves", "").matches(".*(avalanche|leap).*");
	private static final boolean HOPS = System.getProperty("aurapoints.skatemoves", "").startsWith("hop");
	private static final int EVERY = LONG ? 330 : HOPS ? 150 : 64, AT = 36;
	private static int t = -1;
	private static float yaw;
	private static boolean jump, brake, tuck;

	/** Ticks of the shots: name, camera angle to the way of travel (0 = from ahead, 90 = from the right, 180 = from behind). */
	private static final Object[][] SHOTS = {{70, "e_look", 0}, {78, "e_down", 0}, {100, "e_fast", 0}};
	private static int spin2 = -1;

	private static double shotAngle = 80, far = 2.6;
	/** For a stretch of the way it looks through your own eyes, HUD and all. */
	private static boolean eyes;

	static {
		if (WAIT >= 0) com.toast.aurapoints.AuraPoints.LOGGER.info("[skatetest] waiting {} ticks", WAIT);
	}

	/** Where the camera goes (mixin/CameraMixin), null = where it belongs. */
	public static double[] pose(float partial) {
		Minecraft mc = Minecraft.getInstance();
		if (WAIT < 0 || eyes || t < WAIT || mc.player == null) return null;
		Skating.Rider r = Skating.own();
		Vec3 at = mc.player.getPosition(partial).add(0, 0.95 + (r == null ? 0 : Mth.lerp(partial, r.stepO, r.step)), 0);
		double a = Math.toRadians(yaw + 180 - shotAngle);
		Vec3 cam = at.add(Math.sin(a) * far, far > 3 ? 3.2 : 0.3, -Math.cos(a) * far), d = at.subtract(cam);
		return new double[]{cam.x, cam.y, cam.z, Mth.atan2(d.z, d.x) * Mth.RAD_TO_DEG - 90, -Mth.atan2(d.y, d.horizontalDistance()) * Mth.RAD_TO_DEG};
	}

	@SubscribeEvent
	public static void onInput(MovementInputUpdateEvent event) {
		if (WAIT < 0 || t < WAIT) return;
		var in = event.getInput();
		in.forwardImpulse = brake ? -1 : 1;
		in.jumping = jump;
		in.shiftKeyDown = tuck;
	}

	@SubscribeEvent
	public static void onTick(ClientTickEvent.Pre event) {
		if (WAIT < 0) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null || mc.isPaused()) return;
		int n = ++t - WAIT;
		if (n < 0) return;
		if (n == 0) {
			PacketDistributor.sendToServer(new AbilityKeyPacket(0, true));
			PacketDistributor.sendToServer(new AbilityKeyPacket(0, false));
		}
		if (MOVES) {
			moves(mc, n);
			return;
		}
		double z = mc.player.getZ();
		if (spin2 < 0 && z > 176) spin2 = n;
		int s2 = spin2 < 0 ? -1 : n - spin2;
		jump = n == 30 || n == 104 || s2 == 0;
		// past the water: a long right curve, a tight left one, then the brake
		int c = curve >= 0 ? n - curve : -1;
		if (curve < 0 && z > 222) curve = n;
		if (c >= 0) yaw += c < 45 ? 3.5f : c < 85 ? -9f : 0;
		brake = c > 160;
		mc.player.setYRot(yaw);
		boolean hops = c > 95 && c < 160, outside = z > 138 && z < 174 && c < 0 || hops || c > 176 && c < 190;
		far = c > 0 ? 7 : 2.6;
		if (hops && c < 150) jump = true;
		tuck = n >= 46 && n < 62 || z > 84 && z < 92 && c < 0 || z > 138 && c < 0;
		eyes = !outside;
		mc.options.setCameraType(outside ? net.minecraft.client.CameraType.THIRD_PERSON_BACK : net.minecraft.client.CameraType.FIRST_PERSON);
		mc.options.hideGui = !eyes;
		mc.player.setXRot(eyes ? n > 62 && n < 74 ? 60 : n > 73 && n < 82 ? 80 : s2 >= 0 && c < 0 ? 40 : 10 : 0);
		Skating.Rider r = Skating.own();
		for (Object[] s : SHOTS) if (n >= (int) s[0] - 4 && n <= (int) s[0]) shotAngle = ((Number) s[2]).doubleValue();
		String shot = null;
		for (Object[] s : SHOTS) if ((int) s[0] == n && n > 0) shot = (String) s[1];
		if (z > 82 && c < 0 && n % 8 == 0) shot = "z" + (int) z;
		if (c > 0 && c < 190 && c % 6 == 0) shot = "curve" + c;
		if (n >= 46 && n < 62 && n % 5 == 0) shot = "duck";
		if (n >= 104 && n < 128 && n % 2 == 0) shot = "spin";
		if (s2 >= 0 && s2 < 24 && s2 % 2 == 0) shot = "tilt" + s2;
		if (z > 82 && c < 0) shotAngle = z > 158 ? 25 : 80;
		if (c > 0) shotAngle = 150;
		if (shot != null) Screenshot.grab(mc.gameDirectory, "skate_" + String.format(java.util.Locale.ROOT, "%03d_", n) + shot + ".png", mc.getMainRenderTarget(), m -> {
		});
		if (r != null && z > 74 && c < 0) com.toast.aurapoints.AuraPoints.LOGGER.info(String.format(java.util.Locale.ROOT, "[skateheight] z %.2f feet %.2f eyes %.3f ice %.3f", z, r.y, r.y + r.step, r.y + r.ramp));
		if (r != null && n % 4 == 0 || shot != null) {
			com.toast.aurapoints.AuraPoints.LOGGER.info(String.format(java.util.Locale.ROOT, "[skatetest] n=%d %s pos %.2f %.2f %.2f %s", n, shot == null ? "" : shot, mc.player.getX(), mc.player.getY(), z,
					r == null ? "no skates" : String.format(java.util.Locale.ROOT, "speed %.3f bar %.2f slope %.2f down %.2f turn %.2f push %.2f brake %.2f air %.2f jump %.2f spin %.0f ice %d", r.speed, r.bar, r.slope, r.down,
							r.turn, r.push, r.brake, r.air, r.jump, r.spin, r.trail.size())));
		}
		if (c == 195) com.toast.aurapoints.AuraPoints.LOGGER.info("[skatetest] done");
	}

	private static void moves(Minecraft mc, int n) {
		int i = n / EVERY, c = n % EVERY - AT, which = i % NAMES.length;
		if (i >= NAMES.length * (HOPS ? 1 : 2)) {
			jump = false;
			if (i == NAMES.length * (HOPS ? 1 : 2) && c == -AT) com.toast.aurapoints.AuraPoints.LOGGER.info("[skatetest] done");
			brake = true;
			return;
		}
		String name = NAMES[which];
		eyes = i >= NAMES.length;
		yaw = 0;
		mc.player.setYRot(0);
		mc.player.setXRot(10);
		far = name.equals("ramp") ? 4 : name.equals("drop") ? 5 : 2.7;
		shotAngle = name.equals("ramp") ? 100 : 40;
		// ducking gets them up to speed in time
		tuck = c < -14 && !name.equals("bury");
		brake = name.equals("bury");
		mc.options.setCameraType(eyes ? net.minecraft.client.CameraType.FIRST_PERSON : net.minecraft.client.CameraType.THIRD_PERSON_BACK);
		mc.options.hideGui = !eyes;
		if (c == 0) mc.player.connection.sendUnsignedCommand("auradev skatermove " + name);
		if (HOPS) {
			// hop = timed, hophold = the key held down, hopmash = every other tick, hoplate = one jump and then too early, hopside = looking away, hopledge = off a ledge
			eyes = true;
			mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
			mc.options.hideGui = false;
			if (c == -AT) mc.player.connection.sendUnsignedCommand(name.equals("hopledge") ? "tp @s 3120 -54 0 0 0" : "tp @s 3100 -60 0 0 0");
			tuck = name.equals("hopcap") && c < 0;
			mc.player.setXRot(name.equals("hopledge") ? 25 : 10);
			mc.player.setYRot(name.equals("hopside") && SkateHop.landIn >= 0 ? 50 : 0);
			int left = SkateHop.landIn;
			boolean first = c == 0 && !name.equals("hopledge");
			jump = c >= 0 && c < 100 && (first || switch (name) {
				case "hophold" -> true;
				case "hopmash" -> c % 2 == 0;
				case "hopearly" -> left == 6;
				// two ticks before the landing still counts, three does not
				case "hopok" -> left == 3;
				case "hopstrict" -> left == 4;
				default -> left == 1 || left == 2;
			});
			if (c >= 0 && c < 100 && (name.equals("hop") || name.equals("hopside") || name.equals("hopearly") || name.equals("hopledge")) && c < 34 && c % 2 == 0) Screenshot.grab(mc.gameDirectory, "skate_h" + which + "_" + name + String.format(java.util.Locale.ROOT, "_%03d.png", c), mc.getMainRenderTarget(), m -> {
			});
			Skating.Rider r = Skating.own();
			if (r != null && c >= -2 && c <= 100 && c % 3 == 0) com.toast.aurapoints.AuraPoints.LOGGER.info(String.format(java.util.Locale.ROOT, "[skatetest] %s c=%d y %.2f z %.1f speed %.1f b/s land in %d fits %s hops %d%s", name, c, mc.player.getY(), mc.player.getZ(), r.speed * 20, left, SkateHop.fits, SkateHop.chain, SkateHop.chain > 0 && SkateHop.perfect ? " perfect" : ""));
			return;
		}
		if (LONG) {
			// a long right curve, then straight on over what stands there; the camera wanders from the front round to the back
			int side = eyes ? -1 : 1;
			yaw = c < 30 || name.equals("avalanchewall") ? 0 : side * Math.min(90, (c - 30) * 1.5f);
			mc.player.setYRot(yaw);
			tuck = c < -14;
			far = 9;
			if (c == -AT) mc.player.connection.sendUnsignedCommand(name.equals("avalanchewall") ? "tp @s 3160 -60 0 0 0" : eyes ? "tp @s 2900 -60 0 0 0" : "tp @s 3100 -60 0 0 0");
			shotAngle = Mth.clamp(20 + c * 0.9, 20, 160);
			jump = name.equals("leap") && c >= 70 && c < 74;
			brake = c > (name.equals("avalanchewall") ? 66 : 82);
			// a look back at who lies buried
			if (c > 150 || name.equals("avalanchewall") && c > 85) {
				eyes = true;
				mc.player.setYRot(yaw + (c < 165 ? 180 : 150));
				mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
			}
			if (c >= 0 && c <= 210 && c % 10 == 0) Screenshot.grab(mc.gameDirectory, "skate_" + (eyes ? "b" : "a") + which + "_" + name + String.format(java.util.Locale.ROOT, "_%03d.png", c), mc.getMainRenderTarget(), m -> {
			});
			Skating.Rider r = Skating.own();
			if (r != null && c >= 0 && c <= 200 && c % 5 == 0) com.toast.aurapoints.AuraPoints.LOGGER.info(String.format(java.util.Locale.ROOT, "[skatetest] %s c=%d pos %.2f %.2f %.2f speed %.3f heading %.0f raise %.2f wave %.2f", name, c, mc.player.getX(), mc.player.getY(), mc.player.getZ(), r.speed, r.heading, r.raise, r.wave));
			return;
		}
		if (name.equals("bury") ? c >= 2 && c % 4 == 0 : c >= 4 && c <= (name.equals("drop") ? 26 : 14) && c % 2 == 0) {
			Screenshot.grab(mc.gameDirectory, "skate_" + (eyes ? "b" : "a") + which + "_" + name + String.format(java.util.Locale.ROOT, "_%02d.png", c), mc.getMainRenderTarget(), m -> {
			});
		}
		Skating.Rider r = Skating.own();
		if (r != null && c >= -1 && c <= 27 && c % (name.equals("drop") ? 1 : 4) == 0) com.toast.aurapoints.AuraPoints.LOGGER.info(String.format(java.util.Locale.ROOT, "[skatetest] %s c=%d pos %.2f %.2f %.2f speed %.3f move %d", name, c, mc.player.getX(), mc.player.getY(), mc.player.getZ(), r.speed, r.move));
	}

	private static int curve = -1;
}
