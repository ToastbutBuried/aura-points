package com.toast.aurapoints.classes.client.moves;

import com.mojang.blaze3d.vertex.PoseStack;
import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.classes.client.AuraClient;
import com.toast.aurapoints.classes.client.moves.ClientMoves.Body;
import com.toast.aurapoints.classes.moves.Move;
import com.toast.aurapoints.client.anim.Vec3f;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LightLayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix3f;
import org.joml.Vector3f;

/**
 * CLIENT ONLY. Your own fists and feet in first person. The poses are in the view's own frame (right, up, back from the eye, in
 * model pixels; an arm with x = 90 points where you look), so a punch goes at the crosshair however you look. Player Animator
 * draws the arms; it hides the legs, so the kicking leg is drawn here.
 */
@EventBusSubscriber(modid = ClassesAddon.ID, value = Dist.CLIENT)
final class FirstPerson {
	private FirstPerson() {
	}

	/** Right shoulder (3), right arm (3), left shoulder (3), left arm (3). */
	private static final int N = 12;

	private static float[] f(float rx, float ry, float rz, float rax, float ray, float raz, float lx, float ly, float lz, float lax, float lay, float laz) {
		return new float[]{rx, ry, rz, rax, ray, raz, lx, ly, lz, lax, lay, laz};
	}

	/** Out of sight, low at the sides. */
	private static final float[] AWAY = f(7, -13, 3, 50, 0, 0, -7, -13, 3, 50, 0, 0);
	private static final float[] READY = f(7, -9, 0, 104, 16, 0, -7, -9.5f, -1, 100, -14, 0);
	private static final float[] GUARD = f(6, -9.5f, -3, 128, 34, 0, -6, -9.5f, -3, 124, -34, 0);
	private static final float[] JAB = f(8, -10, 1, 108, 20, 0, -5, -6, -5, 100, -24, 0);
	private static final float[] CROSS = f(5, -5.5f, -7, 99, 24, 0, -8, -10, 1, 108, -20, 0);
	private static final float[] UPPER_LOW = f(6, -14, -2, 70, 10, 0, -7, -9, -1, 104, -16, 0);
	private static final float[] UPPER = f(3, -4, -7, 140, 10, 0, -9, -12, 2, 80, -10, 0);
	private static final float[] SWUNG = f(10, -9, 0, 70, -30, 30, -10, -8, -1, 84, 34, -20);
	private static final float[] REACH = f(6, -8, -6, 96, 4, 0, -6, -8, -6, 96, -4, 0);
	private static final float[] CLUTCH = f(6, -8, -4, 98, 30, 0, -6, -8, -4, 98, -30, 0);
	private static final float[] HOLD = f(11.5f, -1.5f, -2, 152, 8, 0, -11.5f, -1.5f, -2, 152, -8, 0);
	private static final float[] TRAY = f(7, -10, -2, 92, 6, 0, -7, -10, -2, 92, -6, 0);
	private static final float[] DRAWN = f(11.5f, 0, 1, 164, 6, 0, -11.5f, 0, 1, 164, -6, 0);
	private static final float[] THROWN = f(6, -7, -7, 84, 6, 0, -6, -7, -7, 84, -6, 0);
	private static final float[] SLAMMED = f(5, -11, -6, 66, 6, 0, -5, -11, -6, 66, -6, 0);
	private static final float[] SWEEP = f(7, -9, -2, 112, 24, 0, -6, -6, -5, 112, 22, -16);
	private static final float[] JOLT = f(5, -8.5f, -1, 134, 38, 0, -5, -8.5f, -1, 130, -38, 0);
	private static final float[] CHOKE = f(5, -7, -5, 98, 46, 0, -5, -8, -5, 92, -46, 0);

	private record Clip(float[] times, float[][] keys) {
	}

	private static Clip c(Object... parts) {
		float[] t = new float[parts.length / 2];
		float[][] k = new float[t.length][];
		for (int i = 0; i < t.length; i++) {
			t[i] = ((Number) parts[2 * i]).floatValue();
			k[i] = (float[]) parts[2 * i + 1];
		}
		return new Clip(t, k);
	}

	private static Clip clip(Move m) {
		return switch (m) {
			case JAB -> C_JAB;
			case CROSS -> C_CROSS;
			case HEAVY, SPIN_KICK -> C_KICK;
			case FLYING -> C_FLY;
			case AXE -> C_AXE;
			case AXE_LAND -> C_AXE_LAND;
			case UPPERCUT -> C_UPPER;
			case TAKEDOWN -> C_TAKE;
			case REACH -> C_REACH;
			case LIFT, CATCH -> C_LIFT;
			case THROW -> C_THROW;
			case SLAM -> C_SLAM;
			case PUT -> C_PUT;
			case PARRY -> C_PARRY;
			case BLOCK -> C_BLOCK;
			case WALL_KICK -> C_FLY;
			case THROW_ARROW -> C_CROSS;
			case SLIDE -> C_SLIDE;
			case SLIDE_KICK -> C_SLIDE_KICK;
			case VAULT -> C_VAULT;
			case WALL_RUN -> C_WALL_RUN;
			case ROLL -> C_ROLL;
			case STEP_DASH -> C_STEP;
			case FLOW_KICK -> C_FLOW_KICK;
			case FINISH_KICKOFF -> C_KICKOFF;
			case PICKPOCKET -> C_PICK;
			case CAUGHT -> C_CAUGHT;
			case SLAP -> C_SLAP;
			case DISARM -> C_DISARM;
			case TRINKET_TOSS -> C_TOSS;
			case FINISH_SWIPE -> C_SWIPE;
			case DISH_TOSS -> C_DISH;
			// classes: none of their own yet
			default -> null;
		};
	}

	private static final Clip C_JAB = c(0, READY, 1.1, JAB, 2.4, JAB, 5, READY, 7, AWAY), C_CROSS = c(0, READY, 1.2, CROSS, 3, CROSS, 5.5, READY, 8, AWAY),
			C_KICK = c(0, READY, 1.4, READY, 3, SWUNG, 7, SWUNG, 10, READY, 13, AWAY), C_FLY = c(0, READY, 2, SWUNG, 9, SWUNG, 14, AWAY),
			C_AXE = c(0, READY, 4, SWUNG, 40, SWUNG), C_AXE_LAND = c(0, SWUNG, 1.2, SLAMMED, 6, SLAMMED, 12, AWAY),
			C_UPPER = c(0, READY, 2.6, UPPER_LOW, 4.1, UPPER, 8, UPPER, 13, READY, 17, AWAY), C_TAKE = c(0, REACH, 2.6, REACH, 5, CHOKE, 13, CHOKE, 16, SLAMMED, 20, AWAY),
			C_REACH = c(0, AWAY, 2.2, REACH, 4.4, CLUTCH, 8, AWAY), C_LIFT = c(0, REACH, 2, CLUTCH, 7, HOLD, 9, HOLD), C_THROW = c(0, DRAWN, 1.6, THROWN, 5, THROWN, 11, AWAY),
			C_SLAM = c(0, HOLD, 1.5, SLAMMED, 7, SLAMMED, 14, AWAY), C_PUT = c(0, HOLD, 3.4, SLAMMED, 5, SLAMMED, 9, AWAY),
			C_PARRY = c(0, GUARD, 1, SWEEP, 3.5, SWEEP, 9, GUARD), C_BLOCK = c(0, GUARD, 1, JOLT, 6, GUARD);

	// Freerunner, Loot Goblin
	private static final Clip C_SLIDE = c(0, READY, 3, f(9, -13, 2, 60, -20, 20, -7, -4.5f, -6, 100, 26, -30), 14, f(9, -13, 2, 60, -20, 20, -7, -4.5f, -6, 100, 26, -30), 20, AWAY),
			C_SLIDE_KICK = c(0, f(9, -13, 2, 60, -20, 20, -7, -4.5f, -6, 100, 26, -30), 2, SWUNG, 7, SWUNG, 11, AWAY),
			C_VAULT = c(0, REACH, 2, f(6, -9, -7, 78, 0, 0, -8, -8, -4, 96, 20, 0), 6, f(6, -14, -3, 46, 0, 0, -9, -10, -1, 80, 30, -20), 11, AWAY),
			C_WALL_RUN = c(0, READY, 3, f(6, -7, -5, 98, -26, 10, -5, -6, -6, 100, 24, 0), 14, f(6, -7, -5, 98, -26, 10, -5, -6, -6, 100, 24, 0), 20, AWAY),
			C_ROLL = c(0, REACH, 2, f(5, -7, -6, 104, 30, 0, -5, -7, -6, 104, -30, 0), 7, f(5, -10, -2, 120, 44, 0, -5, -10, -2, 120, -44, 0), 12, AWAY),
			C_PICK = c(0, AWAY, 6, f(5, -9, -4, 88, 10, 0, -7, -13, 3, 50, 0, 0), 50, f(4, -7.5f, -8, 88, 12, 0, -7, -13, 3, 50, 0, 0), 60, AWAY),
			C_CAUGHT = c(0, REACH, 2, f(9, -5, -2, 140, -20, 20, -9, -5, -2, 140, 20, -20), 9, f(9, -5, -2, 136, -20, 20, -9, -5, -2, 136, 20, -20), 16, AWAY);
	private static final Clip C_STEP = c(0, AWAY, 1.4, f(9, -9, -2, 92, -24, 16, -9, -9, -2, 92, 24, -16), 4, f(8, -10, -1, 96, -8, 8, -8, -10, -1, 96, 8, -8), 8, AWAY),
			C_FLOW_KICK = c(0, READY, 2, f(11, -8, 0, 72, -34, 30, -5, -7, -5, 108, -20, -10), 8, f(11, -8, 0, 70, -36, 32, -5, -7.5f, -5, 106, -18, -10), 11, READY, 15, AWAY),
			C_KICKOFF = c(0, READY, 2.7, f(11, -6, 1, 86, -40, 26, -11, -6, 1, 86, 40, -26), 5, f(9, -3, -3, 146, -10, 10, -9, -3, -3, 146, 10, -10), 9, f(6, -9, -5, 104, 30, 0, -6, -9, -5, 104, -30, 0), 13, f(9, -11, -1, 78, -16, 14, -9, -11, -1, 78, 16, -14), 18, AWAY),
			C_SLAP = c(0, f(12, -4, 0, 110, -50, 20, -7, -13, 3, 50, 0, 0), 1.5, f(2, -6, -6, 98, 50, 0, -7, -13, 3, 50, 0, 0), 4, f(-1, -7, -5, 96, 64, 0, -7, -13, 3, 50, 0, 0), 10, AWAY),
			C_DISARM = c(0, f(11, -8, 1, 96, -30, 10, -7, -13, 3, 50, 0, 0), 2, f(3, -6, -9, 96, 14, 0, -7, -13, 3, 50, 0, 0), 4.2, f(9, -9, 0, 110, -14, 16, -7, -13, 3, 50, 0, 0),
					8, f(8, -8, -2, 126, 4, 10, -7, -13, 3, 50, 0, 0), 14, AWAY),
			C_TOSS = c(0, f(8, -12, 2, 64, 0, 0, -7, -13, 3, 50, 0, 0), 1.1, f(9, -15, 3, 40, -6, 0, -7, -13, 3, 50, 0, 0), 2.4, f(5, -5.5f, -6, 122, 8, 0, -7, -13, 3, 50, 0, 0),
					5, f(5, -3, -5, 146, 6, 0, -7, -13, 3, 50, 0, 0), 12, AWAY),
			C_SWIPE = c(0, READY, 1.5, f(6, -10, -3, 100, 30, 0, -9, -9, -1, 90, 20, -20), 3.1, SWUNG, 7, SWUNG, 11, READY, 18, AWAY);
	private static final Clip C_DISH = c(0, f(9, -12, 2, 70, -20, 0, -7, -13, 3, 50, 0, 0), 2, f(3, -6, -7, 108, 22, 0, -7, -13, 3, 50, 0, 0), 5, f(1, -6.5f, -7, 104, 34, 0, -7, -13, 3, 50, 0, 0), 11, AWAY);

	private static final float[] OUT = new float[N];
	private static float outAt = -1;
	private static int outTick = -1;

	static boolean shows(Body b, float partial) {
		// a runner with a sword in the hand keeps seeing the sword
		if (RunnerBody.armed(b.move)) return Mth.lerp(partial, b.carryO, b.carryW) > 0.02f;
		// a class move without arms of its own here leaves the item in the hand to the game (or to its kit)
		return clip(b.move) != null || Mth.lerp(partial, b.guardO, b.guardW) > 0.02f || Mth.lerp(partial, b.carryO, b.carryW) > 0.02f;
	}

	private static void solve(LocalPlayer p, Body b, float partial) {
		if (outAt == partial && outTick == ClientMoves.clock()) return;
		outAt = partial;
		outTick = ClientMoves.clock();
		float time = p.tickCount + partial;
		System.arraycopy(AWAY, 0, OUT, 0, N);
		mix(GUARD, Poses.ease(Mth.lerp(partial, b.guardO, b.guardW)));
		float carry = Poses.ease(Mth.lerp(partial, b.carryO, b.carryW));
		if (carry > 0) {
			mix(HOLD, carry);
			mix(TRAY, carry * Poses.ease(Mth.lerp(partial, b.lowO, b.lowW)));
			float charge = Math.max(0, MovesInput.charge(partial));
			mix(DRAWN, Poses.ease(charge));
			float heavy = Mth.clamp(b.weight, 0, 1.6f) * carry, step = Mth.sin(p.walkAnimation.position(partial) * 0.6662f) * Mth.clamp(p.walkAnimation.speed(partial) * 2, 0, 1);
			float shaken = Mth.lerp(partial, b.shakeO, b.shake) * Mth.sin(time * 2.4f);
			for (int i = 0; i < N; i += 6) {
				OUT[i] += 1.1f * shaken;
				OUT[i + 1] += -0.8f * heavy * Math.abs(step) + (0.08f + 0.12f * heavy) * Mth.sin(time * 1.9f + i) * (1 + 2 * charge);
				OUT[i] += 0.7f * heavy * step;
			}
		}
		if (clip(b.move) != null) {
			Clip c = clip(b.move);
			float t = Mth.lerp(partial, b.atO, b.at);
			if (b.move == Move.FLYING && !p.onGround()) t = Math.min(t, 9);
			int i = 0;
			while (i < c.times.length - 2 && t >= c.times[i + 1]) i++;
			float u = Mth.clamp((t - c.times[i]) / (c.times[i + 1] - c.times[i]), 0, 1);
			if (b.move == Move.PICKPOCKET) t = Math.min(t, 50);
			// out fast and to a stop, back softly
			u = i == 0 ? 1 - (1 - u) * (1 - u) : u * u * (3 - 2 * u);
			float w = Mth.clamp(t / 0.7f + 0.3f, 0, 1);
			boolean back = b.guardW > 0 || b.carryW > 0;
			if (back) w *= 1 - Poses.ease((t - b.move.length * 0.6f) / (b.move.length * 0.4f));
			for (int k = 0; k < N; k++) OUT[k] = Mth.lerp(w, OUT[k], Mth.lerp(u, c.keys[i][k], c.keys[i + 1][k]));
		}
	}

	private static void mix(float[] to, float w) {
		if (w <= 0) return;
		for (int i = 0; i < N; i++) OUT[i] = Mth.lerp(w, OUT[i], to[i]);
	}

	/** The arms for Player Animator's first-person pass. */
	static Vec3f arm(AbstractClientPlayer p, Body b, String part, boolean rot, float partial, Vec3f value0) {
		boolean right = part.equals("rightArm");
		if (!right && !part.equals("leftArm") || !(p instanceof LocalPlayer own) || !shows(b, partial)) return value0;
		solve(own, b, partial);
		int o = right ? 0 : 6;
		float yaw = Mth.wrapDegrees(p.getViewYRot(partial) - Mth.rotLerp(partial, p.yBodyRotO, p.yBodyRot)), pitch = p.getViewXRot(partial);
		// the view against the body: yaw to the right is a negative turn in the poses' terms, looking down a negative tilt
		Matrix3f view = new Matrix3f().rotationZYX(0, -yaw * Mth.DEG_TO_RAD, -pitch * Mth.DEG_TO_RAD);
		if (!rot) {
			Vector3f at = view.transform(new Vector3f(OUT[o], OUT[o + 1], OUT[o + 2]));
			float eye = p.getEyeHeight() / 0.9375f * 16;
			// model space: x mirrored, y down from the neck (24 pixels up)
			return new Vec3f(-at.x, 24 - (eye + at.y), at.z);
		}
		Matrix3f r = view.mul(new Matrix3f().rotationZYX(OUT[o + 5] * Mth.DEG_TO_RAD, OUT[o + 4] * Mth.DEG_TO_RAD, OUT[o + 3] * Mth.DEG_TO_RAD));
		Vector3f e = r.getEulerAnglesZYX(new Vector3f());
		return new Vec3f(-e.x, -e.y, e.z);
	}

	// ---- the leg

	/** {when, hip right, up, back, then the leg's x, y, z}; a leg with x = 90 points where you look. */
	private static final float[][] KICK = {{0, 7, -19, 4, 20, 0, 0}, {1.4f, 10, -17, 3, 40, -40, 20}, {3, 5, -8.5f, -4, 88, 22, 0}, {4.6f, 1, -8.5f, -4, 88, 52, 0}, {8, -3, -17, 0, 60, 70, 0}, {11, 4, -22, 4, 20, 20, 0}},
			FLY = {{0, 4, -20, 4, 30, 0, 0}, {2, 2.5f, -9, -4, 84, 6, 0}, {9, 2.5f, -9.5f, -4, 83, 6, 0}, {12, 3, -20, 2, 40, 0, 0}},
			AXE = {{0, 3, -20, 4, 50, 0, 0}, {3.5f, 3, -9, -2, 122, 4, 0}, {40, 3, -9, -2, 124, 4, 0}}, SLIDING = {{0, 3, -20, 2, 40, 0, 0}, {3, 3, -4.8f, -6, 82, 6, 0}, {14, 3, -4.8f, -6, 82, 6, 0}, {20, 3, -22, 2, 40, 0, 0}},
			SLIDE_KICKING = {{0, 3, -4.8f, -3, 82, 6, 0}, {2, 1.2f, -3.2f, -11, 91, 3, 0}, {5, 1.2f, -3.2f, -11, 91, 3, 0}, {11, 3, -4.8f, -6, 82, 6, 0}}, AXE_DOWN = {{0, 3, -9, -2, 118, 4, 0}, {1.2f, 3, -14, -6, 62, 4, 0}, {5, 3, -15, -5, 60, 4, 0}, {9, 3, -24, 2, 30, 0, 0}},
			SWEEPING = {{0, 7, -20, 3, 30, -10, 0}, {1.5f, 10, -13, 0, 66, -56, 0}, {3.1f, 3, -10.5f, -5, 74, 4, 0}, {6, -3, -11, -4, 72, 56, 0}, {8.5f, -4, -20, 1, 44, 60, 0}, {11, 2, -26, 4, 20, 20, 0}};

	private static final float[][] FLOW_KICKING = {{0, 6, -18, 3, 40, -26, 12}, {1.9f, 2, -6.5f, -8, 88, 10, 0}, {8, 2, -7, -7, 87, 10, 0}, {11, 5, -21, 2, 40, 10, 0}},
			KICKING_OFF = {{0, 4, -20, 3, 46, 0, 0}, {2.7f, 2.5f, -8, -4, 86, 4, 0}, {4.2f, 2.5f, -8, -8.5f, 88, 4, 0}, {6, 3, -13, -6, 104, 4, 0}, {8, 3, -26, 0, 110, 0, 0}};

	private static float[][] leg(Move m) {
		return switch (m) {
			case HEAVY, SPIN_KICK -> KICK;
			case FLYING -> FLY;
			case AXE -> AXE;
			case AXE_LAND -> AXE_DOWN;
			case SLIDE -> SLIDING;
			case SLIDE_KICK -> SLIDE_KICKING;
			case FLOW_KICK -> FLOW_KICKING;
			case FINISH_KICKOFF -> KICKING_OFF;
			case FINISH_SWIPE -> SWEEPING;
			default -> null;
		};
	}

	@SubscribeEvent
	public static void onRender(RenderLevelStageEvent event) {
		if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer p = mc.player;
		if (p == null || !mc.options.getCameraType().isFirstPerson() || mc.getCameraEntity() != p || p.isInvisible() || !AuraClient.firstPerson()) return;
		Body b = ClientMoves.get(p.getId());
		float[][] keys = b == null ? null : leg(b.move);
		if (keys == null) return;
		float partial = event.getPartialTick().getGameTimeDeltaPartialTick(true), t = Mth.lerp(partial, b.atO, b.at);
		if (b.move == Move.SPIN_KICK) t = Math.max(0, t - 1);
		if (b.move == Move.FLYING && !p.onGround()) t = Math.min(t, 9);
		if (t >= keys[keys.length - 1][0] && b.move != Move.AXE) return;
		int i = 0;
		while (i < keys.length - 2 && t >= keys[i + 1][0]) i++;
		float u = Mth.clamp((t - keys[i][0]) / (keys[i + 1][0] - keys[i][0]), 0, 1);
		u = i < 2 ? 1 - (1 - u) * (1 - u) : u * u * (3 - 2 * u);
		float[] k = new float[7];
		for (int n = 1; n < 7; n++) k[n] = Mth.lerp(u, keys[i][n], keys[i + 1][n]);

		if (!(mc.getEntityRenderDispatcher().getRenderer(p) instanceof PlayerRenderer renderer)) return;
		PlayerModel<AbstractClientPlayer> model = renderer.getModel();
		PoseStack pose = new PoseStack();
		pose.mulPose(event.getCamera().rotation());
		float px = 0.9375f / 16;
		pose.translate(k[1] * px, k[2] * px, k[3] * px);
		pose.mulPose(new org.joml.Quaternionf().rotationZYX(k[6] * Mth.DEG_TO_RAD, k[5] * Mth.DEG_TO_RAD, k[4] * Mth.DEG_TO_RAD));
		pose.scale(-0.9375f, -0.9375f, 0.9375f);
		BlockPos eye = BlockPos.containing(p.getEyePosition());
		int light = LightTexture.pack(p.level().getBrightness(LightLayer.BLOCK, eye), p.level().getBrightness(LightLayer.SKY, eye));
		var buffers = mc.renderBuffers().bufferSource();
		var type = RenderType.entityTranslucent(p.getSkin().texture());
		part(model.rightLeg, pose, buffers.getBuffer(type), light);
		part(model.rightPants, pose, buffers.getBuffer(type), light);
		buffers.endBatch(type);
	}

	private static void part(ModelPart part, PoseStack pose, com.mojang.blaze3d.vertex.VertexConsumer to, int light) {
		PartPose was = part.storePose();
		boolean shown = part.visible;
		part.visible = true;
		part.loadPose(PartPose.ZERO);
		part.render(pose, to, light, OverlayTexture.NO_OVERLAY);
		part.loadPose(was);
		part.visible = shown;
	}
}
