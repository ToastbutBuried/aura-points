package com.toast.aurapoints.client;

import com.toast.aurapoints.ability.Mage;
import com.toast.aurapoints.network.BendingAnimPacket;
import com.toast.aurapoints.network.ClientAuraState;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.ClientTickEvent;

/**
 * DEV ONLY (system property aurapoints.staffaim=true): client-side only. Holds the Mage's aimed-staff pose (WAND_POINT) on
 * the local player at each staff tilt and look angle, seen from a side camera, with a red marker where the server starts
 * the bolt ({@link Mage#aimedTip}); saves run/screenshots/sa_*.png. The staff must be in the main hand (scenario command).
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class DevStaffAimClient {

	private DevStaffAimClient() {
	}

	private static boolean started;
	private static int t;
	private static ArmorStand cam;

	/** {tilt (radians), pitch (degrees), name} */
	private static final Object[][] PHASES = {
			{0f, 0f, "warmup"}, {0f, 0f, "level_0"}, {0f, -25f, "level_up"}, {0f, 25f, "level_down"},
			{0.8f, 0f, "thrust_0"}, {0.8f, -25f, "thrust_up"}, {0.8f, 25f, "thrust_down"},
	};
	private static final int PHASE = 50;

	@SubscribeEvent
	public static void onTick(ClientTickEvent.Post event) {
		if (!Boolean.getBoolean("aurapoints.staffaim")) return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null) return;
		if (!started) {
			started = true;
			t = -120; // let the world settle and the scenario commands run
			// a player standing still gets idle animations, which override the held pose (never during a real cast)
			com.toast.aurapoints.config.AuraClientConfig.SHOW_IDLE_ANIMATIONS.set(false);
		}
		t++;
		if (t < 0) return;
		int i = t / PHASE;
		if (i >= PHASES.length) {
			if (t == PHASES.length * PHASE) {
				ClientAuraState.setBendState(mc.player.getId(), BendingAnimPacket.NONE);
				Mage.STAFF_AIM_TILT = 0.8f;
				com.toast.aurapoints.config.AuraClientConfig.SHOW_IDLE_ANIMATIONS.set(true);
				com.toast.aurapoints.AuraPoints.LOGGER.info("[staffaim] done");
			}
			return;
		}
		Object[] ph = PHASES[i];
		mc.options.hideGui = true;
		if (cam == null) {
			cam = new ArmorStand(mc.level, mc.player.getX() - 3.2, mc.player.getY() + 0.6, mc.player.getZ() + 1.0);
			cam.setInvisible(true);
			cam.setNoGravity(true);
			mc.level.addEntity(cam);
		}
		Mage.STAFF_AIM_TILT = (float) ph[0];
		ClientAuraState.setBendState(mc.player.getId(), BendingAnimPacket.WAND_POINT);
		mc.player.setYRot(0f);
		mc.player.setYHeadRot(0f);
		mc.player.yBodyRot = 0f;
		mc.player.setXRot((float) ph[1]);
		// the side camera: west of the player and a little ahead, looking east (the staff arm faces it)
		cam.moveTo(mc.player.getX() - 3.2, mc.player.getY() + 0.6, mc.player.getZ() + 1.0, -90f, 0f);
		cam.setYHeadRot(-90f);
		cam.yHeadRotO = -90f;
		cam.yRotO = -90f;
		cam.xRotO = 0f;
		mc.options.setCameraType(CameraType.FIRST_PERSON);
		mc.setCameraEntity(cam);
		// where the server starts the bolt
		Vec3 tip = Mage.aimedTip(mc.player.position(), 0f, (float) ph[1], false, 1, (float) ph[0]);
		mc.level.addParticle(new DustParticleOptions(new Vector3f(1f, 0.1f, 0.1f), 0.6f), tip.x, tip.y, tip.z, 0, 0, 0);
		int in = t % PHASE;
		if (in == 0) com.toast.aurapoints.AuraPoints.LOGGER.info("[staffaim] phase {} tip {}", ph[2], tip);
		if (in == PHASE - 6) {
			BendingAnimation anim = BendingAnimation.of(mc.player);
			if (anim != null) {
				var zero = new com.toast.aurapoints.client.anim.Vec3f(0, 0, 0);
				var r = anim.get3DTransform("rightArm", com.toast.aurapoints.client.anim.TransformType.ROTATION, 0, zero);
				var l = anim.get3DTransform("leftArm", com.toast.aurapoints.client.anim.TransformType.ROTATION, 0, zero);
				com.toast.aurapoints.AuraPoints.LOGGER.info("[staffaim] {} xRot {} right ({}, {}, {}) left ({}, {}, {})", ph[2], mc.player.getViewXRot(0),
						r.getX(), r.getY(), r.getZ(), l.getX(), l.getY(), l.getZ());
			}
		}
		if (in == PHASE - 5) {
			Screenshot.grab(mc.gameDirectory, "sa_" + ph[2] + ".png", mc.getMainRenderTarget(), msg -> {
			});
			com.toast.aurapoints.AuraPoints.LOGGER.info("[staffaim] shot {}", ph[2]);
		}
	}
}
