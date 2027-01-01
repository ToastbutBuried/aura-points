package com.toast.aurapoints.classes.client.moves;

import com.mojang.blaze3d.vertex.PoseStack;
import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.classes.client.AuraClient;
import com.toast.aurapoints.classes.client.moves.ClientMoves.Body;
import com.toast.aurapoints.classes.core.Net;
import com.toast.aurapoints.classes.moves.Move;
import dev.kosmx.playerAnim.api.firstPerson.FirstPersonMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.client.event.RenderNameTagEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.common.util.TriState;
import org.joml.Quaternionf;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

import static com.toast.aurapoints.classes.client.moves.Poses.*;

/**
 * CLIENT ONLY. Bodies of Freerunners (and the hand of a Loot Goblin): who slides, runs along a wall or picks a pocket right now,
 * how that bends the pose, and the whole body laid back for a slide or turned over in a roll. Also the door for client/classes
 * to the bare hands' own state.
 */
@EventBusSubscriber(modid = ClassesAddon.ID, value = Dist.CLIENT)
public final class RunnerBody {
	private RunnerBody() {
	}

	public static final int NONE = 0, SLIDE = 1, WALL = 2, PICK = 3, DODGE = 4, STEP = 5;

	private static final class Run {
		int state, side = 1, dodge = 1000, step = 1, stepped = 1000;
		float back, backO, lean, leanO;
	}

	private static final Map<Integer, Run> ALL = new HashMap<>();

	static {
		Net.onClient("run", t -> {
			LocalPlayer p = Minecraft.getInstance().player;
			int id = t.getInt("id"), s = t.getInt("s");
			// the own body is known here first; a dodge is not
			if (p == null || p.getId() != id || s == DODGE) state(id, s, t.getInt("side"));
		});
	}

	// ---- for client/classes

	/** The own player's hands and feet are free: not down, dazed, carried, thrown or carrying. */
	public static boolean free() {
		Body b = ClientMoves.me();
		return !b.down && b.stun <= 0 && b.by < 0 && !b.flying && b.carries < 0;
	}

	/** The bare hands' own code lays the own player flat right now: its forced pose is not ours to touch. */
	public static boolean flat() {
		Body b = ClientMoves.me();
		return b.down || b.by >= 0 || b.flying;
	}

	/** Shows a move on the own body at once, before the server says it. */
	public static void play(Move m, int target) {
		if (Minecraft.getInstance().player == null) return;
		ClientMoves.me().play(m, target);
		MovesCamera.started(m);
	}

	/** Empty main hand, or a place where that does not matter. */
	public static boolean bare() {
		LocalPlayer p = Minecraft.getInstance().player;
		return p != null && (p.getMainHandItem().isEmpty() || ClientMoves.anyHands);
	}

	/** What the own player does, at once. */
	public static void own(int state, int side) {
		LocalPlayer p = Minecraft.getInstance().player;
		if (p != null) state(p.getId(), state, side);
	}

	private static void state(int id, int state, int side) {
		Run r = ALL.computeIfAbsent(id, k -> new Run());
		if (state == DODGE) {
			r.dodge = 0;
			r.side = side < 0 ? -1 : 1;
			return;
		}
		if (state == STEP) {
			r.stepped = 0;
			r.step = side;
			return;
		}
		Body b = ClientMoves.of(id);
		if (state == NONE && held(b.move)) b.at = Math.max(b.at, hold(b.move));
		r.state = state;
		if (side != 0) r.side = side < 0 ? -1 : 1;
	}

	// ---- the clock

	private static boolean held(Move m) {
		return m == Move.SLIDE || m == Move.WALL_RUN || m == Move.PICKPOCKET;
	}

	private static float hold(Move m) {
		return m == Move.PICKPOCKET ? 50 : 14;
	}

	private static Move moveOf(int state) {
		return switch (state) {
			case SLIDE -> Move.SLIDE;
			case WALL -> Move.WALL_RUN;
			case PICK -> Move.PICKPOCKET;
			default -> Move.NONE;
		};
	}

	@SubscribeEvent(priority = EventPriority.LOW)
	public static void onTick(ClientTickEvent.Post event) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.isPaused() || ALL.isEmpty()) return;
		for (Iterator<Map.Entry<Integer, Run>> it = ALL.entrySet().iterator(); it.hasNext(); ) {
			var e = it.next();
			Run r = e.getValue();
			Body b = ClientMoves.of(e.getKey());
			if (mc.level.getEntity(e.getKey()) == null) {
				it.remove();
				continue;
			}
			if (r.state != NONE) {
				Move m = moveOf(r.state);
				if (b.move == Move.NONE) {
					b.play(m, -1);
					b.at = b.atO = 3;
				}
				// it lasts as long as they do it, not as long as the clip
				if (b.move == m && b.at >= hold(m)) b.at = b.atO = hold(m) - 0.01f;
			}
			r.dodge++;
			r.stepped++;
			r.backO = r.back;
			r.leanO = r.lean;
			r.back = Mth.clamp(r.back + (r.state == SLIDE ? 0.34f : -0.25f), 0, 1);
			r.lean = Mth.clamp(r.lean + (r.state == WALL ? 0.3f : -0.25f), 0, 1);
			if (r.state == NONE && r.dodge > 20 && r.stepped > 12 && r.back <= 0 && r.lean <= 0) it.remove();
		}
	}

	@SubscribeEvent
	public static void onLeave(ClientPlayerNetworkEvent.LoggingOut event) {
		ALL.clear();
	}

	// ---- the pose

	/** From {@link Rig}: the parts of a pose that depend on the moment. */
	static void bend(Rig rig, AbstractClientPlayer p, Body b, float[] pose, float partial) {
		Run r = ALL.get(b.id);
		float time = p.tickCount + partial;
		switch (b.move) {
			case SLIDE, SLIDE_KICK -> {
				// the body lies back, the chin stays on the chest: they see where they go
				pose[HEAD] = -52 - 0.5f * Mth.clamp(p.getViewXRot(partial), -40, 40);
				rig.headOwn = Math.max(rig.headOwn, r == null ? 0 : ease(Mth.lerp(partial, r.backO, r.back)));
				pose[ARM_L] += 5 * Mth.sin(time * 0.9f);
				pose[ARM_L + 2] += 5 * Mth.cos(time * 0.7f);
				pose[UPPER + 2] += 2.5f * Mth.sin(time * 1.3f);
			}
			case ROLL -> {
				pose[HEAD] = -40;
				rig.headOwn = 1;
			}
			case WALL_RUN -> {
				float in = ease(Mth.lerp(partial, b.atO, b.at) / 3), step = time * 0.95f;
				pose[LEG_R] += in * (12 + 52 * Mth.sin(step));
				pose[LEG_L] += in * (12 - 52 * Mth.sin(step));
				pose[POS + 1] += in * 1.2f * Math.abs(Mth.cos(step));
				pose[UPPER + 1] += in * 9 * Mth.sin(step);
				if (r != null && r.side < 0) mirror(pose);
			}
			case STEP_DASH -> {
				if (r == null) return;
				if (r.step == 2) at(STEP_BACK, Mth.lerp(partial, b.atO, b.at), pose);
				else if (r.step < 0) mirror(pose);
			}
			case PICKPOCKET -> {
				float t = Mth.lerp(partial, b.atO, b.at);
				// fingers at work
				pose[ARM_R] += 4 * Mth.sin(time * 1.1f) * ease((t - 8) / 6);
				pose[ARM_R + 1] += 6 * Mth.sin(time * 0.8f + 1) * ease((t - 8) / 6);
			}
			default -> {
			}
		}
	}

	private static void mirror(float[] p) {
		p[BODY + 1] *= -1;
		p[BODY + 2] *= -1;
		p[UPPER + 1] *= -1;
		p[UPPER + 2] *= -1;
		swap(p, LEG_R, LEG_L);
		swap(p, ARM_R, ARM_L);
	}

	private static void swap(float[] p, int a, int b) {
		for (int i = 0; i < 3; i++) {
			float s = i == 0 ? 1 : -1, x = p[a + i];
			p[a + i] = s * p[b + i];
			p[b + i] = s * x;
		}
	}

	// ---- the whole body

	private static boolean pushed;

	private static Quaternionf yaw(float degrees) {
		return new Quaternionf().rotationY((180 - degrees) * Mth.DEG_TO_RAD);
	}

	@SubscribeEvent(priority = EventPriority.LOW)
	public static void before(RenderLivingEvent.Pre<?, ?> event) {
		pushed = false;
		if (!(event.getEntity() instanceof AbstractClientPlayer p) || FirstPersonMode.isFirstPersonPass() || !AuraClient.animations() || p.isDeadOrDying()) return;
		Run r = ALL.get(p.getId());
		Body b = ClientMoves.get(p.getId());
		if (b == null || r == null && !turns(b.move) || b.by >= 0 || b.flying || b.down) return;
		float t = event.getPartialTick(), back = r == null ? 0 : ease(Mth.lerp(t, r.backO, r.back)), dodge = r != null && r.dodge < 12 ? Mth.sin(Mth.clamp((r.dodge + t) / 12f, 0, 1) * Mth.PI) : 0;
		float roll = b.move == Move.ROLL ? Mth.clamp(Mth.lerp(t, b.atO, b.at) / 10f, 0, 1) : 0;
		float at = Mth.lerp(t, b.atO, b.at), tilt = 0;
		// the Flow kick lies back behind the foot; the finisher does too, and goes on over backwards
		if (b.move == Move.FLOW_KICK) tilt = 24 * ease(at / 1.9f) * (1 - ease((at - 8) / 4));
		else if (b.move == Move.FINISH_KICKOFF) tilt = at < 13 ? 32 * ease(at / 2.7f) + 328 * flip(at) : 0;
		if (back <= 0 && dodge <= 0 && roll <= 0 && tilt <= 0) return;
		float vanilla = Mth.rotLerp(t, p.yBodyRotO, p.yBodyRot);
		Quaternionf turn = yaw(vanilla);
		PoseStack pose = event.getPoseStack();
		pose.pushPose();
		pushed = true;
		float middle = 0, ahead = 0;
		if (roll > 0) {
			// a ball that goes over once: lowest in the middle
			float ball = Mth.sin(roll * Mth.PI);
			middle = 0.72f;
			// tucked up, most of them is in front of the hips
			ahead = 0.3f * Math.min(1, ball * 1.6f);
			pose.translate(0, Mth.lerp(ease(Math.min(1, ball * 1.6f)), middle, 0.42f), 0);
			turn.rotateX(-Mth.TWO_PI * (roll * roll * (3 - 2 * roll) * 0.35f + roll * 0.65f));
		} else if (back > 0) {
			middle = 0.75f * back;
			pose.translate(0, 0.17f * back, 0);
			turn.rotateX(76 * Mth.DEG_TO_RAD * back);
		} else if (tilt > 0) {
			middle = 0.85f;
			pose.translate(0, middle, 0);
			turn.rotateX(tilt * Mth.DEG_TO_RAD);
		}
		if (dodge > 0) turn.rotateZ(r.side * 0.75f * dodge).rotateX(0.35f * dodge);
		pose.mulPose(turn);
		pose.translate(0, -middle, ahead);
		// and back what vanilla is about to do with somebody this low
		if (p.getSwimAmount(t) > 0 && !p.isFallFlying()) {
			if (p.isVisuallySwimming()) pose.translate(0, 1, -0.3f);
			float swim = p.isInWater() ? -90 - p.getXRot() : -90;
			pose.mulPose(new Quaternionf().rotationX(-Mth.lerp(p.getSwimAmount(t), 0, swim) * Mth.DEG_TO_RAD));
		}
		pose.mulPose(yaw(vanilla).conjugate());
	}

	/** Moves that turn the whole body over. */
	private static boolean turns(Move m) {
		return m == Move.ROLL || m == Move.FLOW_KICK || m == Move.FINISH_KICKOFF;
	}

	/** 0..1, how far over the backflip off somebody is: quickest in the middle. */
	private static float flip(float at) {
		return ease((at - 3.6f) / 9.4f);
	}

	/** After BodyDraw has taken its own away. */
	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void after(RenderLivingEvent.Post<?, ?> event) {
		if (!pushed) return;
		pushed = false;
		event.getPoseStack().popPose();
	}

	@SubscribeEvent
	public static void onName(RenderNameTagEvent event) {
		Run r = ALL.get(event.getEntity().getId());
		Body b = ClientMoves.get(event.getEntity().getId());
		if (event.getEntity() instanceof LivingEntity && (r != null && r.back > 0 || b != null && turns(b.move) && b.at < 13)) event.setCanRender(TriState.FALSE);
	}

	// ---- through the own eyes

	/** A class move with something in the hand: the hand stays vanilla's. */
	static boolean armed(Move m) {
		return m.ordinal() >= Move.SLIDE.ordinal() && m.ordinal() <= Move.SLIDE_KICK.ordinal() && !bare() || m == Move.STEP_DASH && !bare();
	}

	@SubscribeEvent
	public static void onAngles(ViewportEvent.ComputeCameraAngles event) {
		Minecraft mc = Minecraft.getInstance();
		Run r = mc.player == null ? null : ALL.get(mc.player.getId());
		Body b = mc.player == null ? null : ClientMoves.get(mc.player.getId());
		if (r == null && (b == null || !turns(b.move))) return;
		float t = (float) event.getPartialTick(), k = mc.options.damageTiltStrength().get().floatValue() * (mc.options.getCameraType().isFirstPerson() ? 1 : 0.3f);
		float roll = r == null ? 0 : 9 * r.side * ease(Mth.lerp(t, r.leanO, r.lean)) * -1 + 2.5f * ease(Mth.lerp(t, r.backO, r.back));
		if (r != null && r.dodge < 12) roll += r.side * 9 * Mth.sin((r.dodge + t) / 12f * Mth.PI);
		// over backwards: the view only leans back and comes down again, nobody wants the whole turn
		float over = b != null && b.move == Move.FINISH_KICKOFF ? Mth.sin(flip(Mth.lerp(t, b.atO, b.at)) * Mth.PI) : 0;
		float dip = b != null && b.move == Move.ROLL ? Mth.sin(Mth.clamp(Mth.lerp(t, b.atO, b.at) / 10f, 0, 1) * Mth.PI) : 0;
		event.setPitch(event.getPitch() + (38 * dip - 20 * over) * k);
		event.setRoll(event.getRoll() + (roll + 10 * dip) * k);
	}
}
