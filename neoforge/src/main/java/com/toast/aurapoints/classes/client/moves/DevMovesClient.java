package com.toast.aurapoints.classes.client.moves;

import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.classes.client.ClassesClient;
import com.toast.aurapoints.classes.core.Net;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** CLIENT ONLY, dev runs only (-Paurapoints.devtest=true): lets the test command press keys, take pictures and measure how smooth a ride is. */
@EventBusSubscriber(modid = ClassesAddon.ID, value = Dist.CLIENT)
final class DevMovesClient {
	private DevMovesClient() {
	}

	private static final boolean DEV = Boolean.getBoolean("aurapoints.devtest");
	private static final Map<KeyMapping, Integer> DOWN = new HashMap<>();
	private static final List<String> SHOTS = new ArrayList<>();
	private static int measure, shotEvery, shotsLeft, shotNumber, sinceShot;
	private static String shotName = "";
	private static final List<double[]> SAMPLES = new ArrayList<>();

	static {
		if (DEV) Net.onClient("dev", t -> {
			Minecraft mc = Minecraft.getInstance();
			String what = t.getString("k"), arg = t.getString("a");
			int n = t.getInt("n");
			switch (what) {
				case "key" -> {
					KeyMapping k = switch (arg) {
						case "attack" -> mc.options.keyAttack;
						case "use" -> mc.options.keyUse;
						case "jump" -> mc.options.keyJump;
						case "sneak" -> mc.options.keyShift;
						case "sprint" -> mc.options.keySprint;
						case "forward" -> mc.options.keyUp;
						case "back" -> mc.options.keyDown;
						case "left" -> mc.options.keyLeft;
						default -> ClassesClient.GRAB;
					};
					KeyMapping.click(k.getKey());
					k.setDown(true);
					DOWN.put(k, Math.max(1, n));
				}
				case "cam" -> {
					mc.options.setCameraType(CameraType.values()[Mth.clamp(n, 0, 2)]);
					mc.options.hideGui = arg.equals("nogui");
				}
				case "shots" -> {
					// every so many ticks one picture
					String[] a = arg.split(",");
					shotName = a[0];
					shotEvery = Integer.parseInt(a[1]);
					shotsLeft = n;
					shotNumber = 0;
					sinceShot = shotEvery;
				}
				case "gui" -> {
					mc.options.guiScale().set(n);
					mc.resizeDisplay();
				}
				case "fov" -> mc.options.fov().set(Mth.clamp(n, 30, 110));
				case "measure" -> {
					SAMPLES.clear();
					measure = n;
				}
				default -> {
				}
			}
		});
	}

	@SubscribeEvent
	public static void onTick(ClientTickEvent.Post event) {
		if (!DEV) return;
		for (var e : new ArrayList<>(DOWN.entrySet())) {
			if (e.getValue() <= 1) {
				e.getKey().setDown(false);
				DOWN.remove(e.getKey());
			} else {
				DOWN.put(e.getKey(), e.getValue() - 1);
				e.getKey().setDown(true);
			}
		}
		if (shotsLeft > 0 && ++sinceShot >= shotEvery) {
			sinceShot = 0;
			SHOTS.add(shotName + "_" + String.format(java.util.Locale.ROOT, "%02d", shotNumber++));
			shotsLeft--;
		}
		if (measure > 0 && --measure == 0) report();
	}

	@SubscribeEvent
	public static void onFrame(RenderFrameEvent.Post event) {
		if (!DEV) return;
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer p = mc.player;
		if (p == null) return;
		if (!SHOTS.isEmpty()) {
			String name = SHOTS.removeFirst();
			Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), c -> {
			});
		}
		if (measure > 0) {
			float t = event.getPartialTick().getGameTimeDeltaPartialTick(true);
			Entity other = p.getVehicle() != null ? p.getVehicle() : p.getFirstPassenger();
			if (other == null) return;
			Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
			SAMPLES.add(new double[]{ClientMoves.clock() + t, Mth.lerp(t, p.xo, p.getX()), Mth.lerp(t, p.yo, p.getY()), Mth.lerp(t, p.zo, p.getZ()),
					Mth.lerp(t, other.xo, other.getX()), Mth.lerp(t, other.yo, other.getY()), Mth.lerp(t, other.zo, other.getZ()), cam.x, cam.y, cam.z});
		}
	}

	private static void report() {
		// how even is the way of both, and does the gap between them stay the same?
		double worstGap = 0, worstJump = 0, way = 0;
		double[] first = SAMPLES.isEmpty() ? null : SAMPLES.getFirst(), last = null;
		double lastSpeed = -1;
		for (double[] s : SAMPLES) {
			double gx = s[1] - s[4] - (first[1] - first[4]), gy = s[2] - s[5] - (first[2] - first[5]), gz = s[3] - s[6] - (first[3] - first[6]);
			worstGap = Math.max(worstGap, Math.sqrt(gx * gx + gy * gy + gz * gz));
			if (last != null && s[0] - last[0] > 0.05) {
				double d = Math.sqrt(Math.pow(s[7] - last[7], 2) + Math.pow(s[9] - last[9], 2)), speed = d / (s[0] - last[0]);
				way += d;
				if (lastSpeed >= 0) worstJump = Math.max(worstJump, Math.abs(speed - lastSpeed));
				lastSpeed = speed;
			}
			last = s;
		}
		ClassesAddon.LOG.info("[heisttest] ride seen from {}: {} frames, way {} blocks, gap to the other changes by {} (must be under 0.05), biggest change of camera speed {} blocks per tick (must be under 0.12)",
				Minecraft.getInstance().getUser().getName(), SAMPLES.size(), String.format(java.util.Locale.ROOT, "%.2f", way), String.format(java.util.Locale.ROOT, "%.4f", worstGap), String.format(java.util.Locale.ROOT, "%.4f", worstJump));
	}
}
