package com.toast.aurapoints.classes.client.moves;

import com.mojang.blaze3d.vertex.PoseStack;
import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.classes.client.AuraClient;
import com.toast.aurapoints.classes.client.moves.ClientMoves.Body;
import com.toast.aurapoints.classes.moves.Seat;
import dev.kosmx.playerAnim.api.firstPerson.FirstPersonMode;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.common.util.TriState;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.client.event.RenderNameTagEvent;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import static com.toast.aurapoints.classes.client.moves.Poses.ease;

/**
 * CLIENT ONLY. Lays whole bodies down, mobs and players alike: across a carrier's hands, tumbling through the air, tripped on
 * the ground; and lets them sway when they see stars or jerk when they are hit. It takes back the turn the renderer is about to
 * make and puts its own in front, so it works for every living thing.
 */
@EventBusSubscriber(modid = ClassesAddon.ID, value = Dist.CLIENT)
final class BodyDraw {
	private BodyDraw() {
	}

	private static boolean pushed;

	private static Quaternionf yaw(float degrees) {
		return new Quaternionf().rotationY((180 - degrees) * Mth.DEG_TO_RAD);
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void before(RenderLivingEvent.Pre<?, ?> event) {
		pushed = false;
		LivingEntity e = event.getEntity();
		Body b = ClientMoves.get(e.getId());
		if (b == null || FirstPersonMode.isFirstPersonPass() || e.isDeadOrDying() || !AuraClient.animations() || e.hasPose(Pose.SLEEPING)) return;
		float t = event.getPartialTick();
		float held = b.by >= 0 && ClientMoves.entity(b.by) instanceof LivingEntity ? 1 : 0, fly = ease(Mth.lerp(t, b.flyO, b.flyW)), prone = ease(Mth.lerp(t, b.proneO, b.proneW)),
				stun = ease(Mth.lerp(t, b.stunO, b.stunW));
		float jerk = b.hitFor < 7 ? b.hitPower * jerk(b.hitFor + t) : 0;
		if (held <= 0 && fly <= 0 && prone <= 0 && stun <= 0 && jerk == 0) return;

		boolean player = e instanceof AbstractClientPlayer;
		var stand = e.getDimensions(Pose.STANDING);
		float w = stand.width(), h = stand.height();
		// long bodies are laid flat, broad ones (a cow) and little ones (a chicken) stay upright
		boolean flat = player || h > 1.25f * w && h > 0.9f;
		float vanilla = vanillaYaw(e, t), time = e.tickCount + t;

		Vector3f at = new Vector3f();
		Quaternionf turn = yaw(vanilla);
		float middle = 0; // the point of the body the turn goes about, from the feet

		if (held > 0) {
			LivingEntity c = (LivingEntity) ClientMoves.entity(b.by);
			Body cb = ClientMoves.of(b.by);
			float cy = Mth.rotLerp(t, c.yBodyRotO, c.yBodyRot) * Mth.DEG_TO_RAD, low = ease(Mth.lerp(t, cb.lowO, cb.lowW));
			float charge = ease(Mth.lerp(t, cb.chargeO, cb.chargeW)), kick = Mth.lerp(t, b.wriggleO, b.wriggle);
			float heavy = Mth.clamp(cb.weight, 0, 1.6f);
			float step = Mth.sin(c.walkAnimation.position(t) * 0.6662f) * Mth.clamp(c.walkAnimation.speed(t) * 2.2f, 0, 1);
			// the hands: a little in front of the head, behind it when the throw is drawn
			float ahead = Mth.lerp(low, 0.12f - 0.42f * charge + 0.25f * cb.fwd.at(t), 0.55f), up = Mth.lerp(low, 2.02f - 0.12f * charge - 0.05f * heavy * (1 + Math.abs(step)), 1.12f);
			if (c == net.minecraft.client.Minecraft.getInstance().getCameraEntity() && net.minecraft.client.Minecraft.getInstance().options.getCameraType().isFirstPerson()) {
				// through their own eyes: higher and further back, or it hides where they go
				ahead -= 0.22f * (1 - low);
				up += Mth.lerp(low, 0.17f, -0.3f);
			}
			float thick = flat ? Math.min(0.22f, w * 0.35f) : 0;
			float scale = c.getScale();
			Vec3 seat = seat(e, c, t);
			at.set(-Mth.sin(cy) * ahead, up * scale + thick, Mth.cos(cy) * ahead).sub(seat.toVector3f());
			Quaternionf lie = yaw(cy * Mth.RAD_TO_DEG);
			float lean = Mth.DEG_TO_RAD * ((2.5f + 4 * heavy) * step - 10 * cb.turn.at(t) + kick * 10 * Mth.sin(time * 1.5f));
			lie.rotateZ(lean);
			if (flat) lie.rotateZ(-Mth.HALF_PI).rotateY(Mth.HALF_PI + kick * 0.5f * Mth.sin(time * 1.1f));
			else lie.rotateY(Mth.HALF_PI).rotateX(kick * 0.35f * Mth.sin(time * 1.3f));
			middle = flat ? h / 2 : w > 0.7f ? h * 0.42f : 0.05f;
			// picked up from where it stood, not beamed there
			float rise = ease((b.heldFor + t) / 6f);
			if (rise < 1) {
				Vector3f from = b.liftFrom.toVector3f().sub(seat.toVector3f()).add(0, middle, 0);
				at.set(from.lerp(at, rise));
				at.y += 0.25f * Mth.sin(rise * Mth.PI);
				turn = yaw(b.liftYaw).slerp(lie, rise);
			} else {
				turn = lie;
			}
		} else if (fly > 0) {
			middle = h / 2;
			float yaw = (float) (Mth.atan2(-b.v.x, b.v.z) * Mth.RAD_TO_DEG);
			Quaternionf spin = yaw(yaw);
			float a = b.flyFor + t;
			// a friend flies head first, a mob goes head over heels
			if (player) spin.rotateX((-80 - 4 * b.rise.at(t) * 20) * Mth.DEG_TO_RAD).rotateY(0.35f * Mth.sin(a * 0.3f));
			else spin.rotateX(-(Mth.HALF_PI + a * 0.42f));
			turn = turn.slerp(spin, fly);
			at.set(0, Mth.lerp(fly, middle, player ? 0.35f : Math.max(0.35f, h * 0.45f)), 0);
		} else {
			if (prone > 0) {
				middle = h / 2 * prone;
				float bump = Mth.sin(prone * Mth.PI) * 0.12f;
				if (flat) turn.rotateX(Mth.HALF_PI * 0.98f * prone);
				else turn.rotateZ(Mth.HALF_PI * 0.95f * prone);
				at.set(0, Mth.lerp(prone, 0, flat ? Math.min(0.2f, w * 0.3f) : w * 0.42f) + bump, 0);
			}
			if (stun > 0) {
				turn.rotateZ(stun * 0.13f * Mth.sin(time * 0.32f)).rotateX(stun * 0.1f * Mth.sin(time * 0.23f + 1));
			}
			if (jerk != 0) {
				// away from the fist
				float dir = (b.hitYaw - vanilla) * Mth.DEG_TO_RAD;
				turn.rotateAxis(jerk * 0.34f, new Vector3f(-Mth.cos(dir), 0, -Mth.sin(dir)));
			}
		}

		PoseStack pose = event.getPoseStack();
		pose.pushPose();
		pushed = true;
		pose.translate(at.x, at.y, at.z);
		pose.mulPose(turn);
		pose.translate(0, -middle, 0);
		// and back what vanilla is about to do
		if (player && e.getSwimAmount(t) > 0 && !e.isFallFlying()) {
			if (e.isVisuallySwimming()) pose.translate(0, 1, -0.3f);
			float swim = e.isInWater() ? -90 - e.getXRot() : -90;
			pose.mulPose(new Quaternionf().rotationX(-Mth.lerp(e.getSwimAmount(t), 0, swim) * Mth.DEG_TO_RAD));
		}
		pose.mulPose(yaw(vanilla).conjugate());
	}

	/** Out in a tick, back over five, a little past the middle. */
	private static float jerk(float t) {
		return t < 1.2f ? t / 1.2f : (float) (Math.exp(-(t - 1.2f) * 0.6f) * Math.cos((t - 1.2f) * 0.75f));
	}

	/** Where the body's feet are drawn, seen from the carrier's. */
	private static Vec3 seat(LivingEntity e, LivingEntity c, float t) {
		return new Vec3(Mth.lerp(t, e.xo, e.getX()) - Mth.lerp(t, c.xo, c.getX()), Mth.lerp(t, e.yo, e.getY()) - Mth.lerp(t, c.yo, c.getY()), Mth.lerp(t, e.zo, e.getZ()) - Mth.lerp(t, c.zo, c.getZ()));
	}

	/** The same sum as LivingEntityRenderer.render: which way it is about to turn the body. */
	private static float vanillaYaw(LivingEntity e, float t) {
		float f = Mth.rotLerp(t, e.yBodyRotO, e.yBodyRot);
		if (e.isPassenger() && e.getVehicle() instanceof LivingEntity v && v.shouldRiderSit()) {
			float head = Mth.rotLerp(t, e.yHeadRotO, e.yHeadRot), f7 = Mth.clamp(Mth.wrapDegrees(head - Mth.rotLerp(t, v.yBodyRotO, v.yBodyRot)), -85, 85);
			f = head - f7;
			if (f7 * f7 > 2500) f += f7 * 0.2f;
		}
		return f;
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void after(RenderLivingEvent.Post<?, ?> event) {
		if (!pushed) return;
		pushed = false;
		event.getPoseStack().popPose();
	}

	/** A name tag would tilt with the body. */
	@SubscribeEvent
	public static void onName(RenderNameTagEvent event) {
		Body b = ClientMoves.get(event.getEntity().getId());
		if (b != null && (b.by >= 0 || b.flying || b.proneW > 0)) event.setCanRender(TriState.FALSE);
	}
}
