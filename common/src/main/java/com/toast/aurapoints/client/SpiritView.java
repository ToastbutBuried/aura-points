package com.toast.aurapoints.client;

import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.network.ClientAuraState;
import com.toast.aurapoints.network.SwingMissPacket;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.InputEvent;
import com.toast.aurapoints.shim.neoforge.client.event.MovementInputUpdateEvent;
import com.toast.aurapoints.shim.neoforge.client.event.ViewportEvent;
import com.toast.aurapoints.shim.neoforge.network.PacketDistributor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** CLIENT ONLY. Your own eyes, hands and keys while Spirit has them: the camera in a possessed mob or on its way back into your body, a soul's see-through hand, what a soul can't do. */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class SpiritView {

	private SpiritView() {
	}

	private static int stumble = -1, pulledAt = -100;
	/** The way back of your eyes, null = your body came to you. */
	private static Vec3 pullFrom, pullTo;
	private static final int PULL = 6;

	static void clear() {
		stumble = -1;
		pulledAt = SpiritFx.clock - 100;
		pullFrom = null;
	}

	static void stumble(int ticks) {
		stumble = SpiritFx.clock + ticks;
	}

	static boolean stumbles() {
		return SpiritFx.clock < stumble;
	}

	/** {@code soul}: where you were, or null if the body came to you. */
	static void pulled(Vec3 soul, Vec3 body) {
		pulledAt = SpiritFx.clock;
		pullFrom = null;
		LocalPlayer me = Minecraft.getInstance().player;
		if (soul == null) return;
		SpiritSounds.snapBack(body);
		double eyes = me.getEyeHeight();
		Vec3 from = soul.add(0, eyes, 0), to = body.add(0, eyes, 0);
		if (AuraClientConfig.calm() || from.distanceToSqr(to) < 4 || from.distanceToSqr(to) > 40 * 40) return;
		// never through a wall
		if (me.level().clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, me)).getType() != HitResult.Type.MISS) return;
		pullFrom = from;
		pullTo = to;
	}

	private static SpiritFx.Steer own() {
		LocalPlayer me = Minecraft.getInstance().player;
		return SpiritFx.STEERED.isEmpty() || me == null ? null : SpiritFx.STEERED.get(me.getId());
	}

	/** You look out of this one's head. */
	static boolean eyesIn(int id) {
		SpiritFx.Steer s = own();
		return s != null && s.mob == id && Minecraft.getInstance().options.getCameraType().isFirstPerson();
	}

	/** You are a soul right now (or steer something). */
	private static boolean soul() {
		LocalPlayer me = Minecraft.getInstance().player;
		return me != null && (SpiritFx.OUT.containsKey(me.getId()) || own() != null);
	}

	/** CameraMixin: x, y, z, yaw, pitch; null = as always. */
	public static double[] pose(float partial) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer me = mc.player;
		if (me == null || mc.getCameraEntity() != me) return null;
		float yaw = me.getViewYRot(partial), pitch = me.getViewXRot(partial), now = SpiritFx.clock + partial;
		SpiritFx.Steer s = own();
		if (s != null) {
			Entity mob = SpiritFx.entity(s.mob);
			if (mob == null) return null;
			Vec3 eye = mob.getEyePosition(partial), way = Vec3.directionFromRotation(pitch, yaw);
			if (mc.options.getCameraType().isFirstPerson()) return new double[]{eye.x, eye.y, eye.z, yaw, pitch};
			boolean front = mc.options.getCameraType().isMirrored();
			Vec3 to = eye.add(way.scale(front ? 4 : -4));
			var hit = me.level().clip(new ClipContext(eye, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, me));
			if (hit.getType() != HitResult.Type.MISS) to = hit.getLocation().lerp(eye, 0.12);
			return new double[]{to.x, to.y, to.z, front ? yaw + 180 : yaw, front ? -pitch : pitch};
		}
		if (pullFrom != null && now - pulledAt < PULL && mc.options.getCameraType().isFirstPerson()) {
			float t = (now - pulledAt) / PULL;
			Vec3 at = pullFrom.lerp(pullTo, t * t);
			return new double[]{at.x, at.y, at.z, yaw, pitch};
		}
		return null;
	}

	/** Wider while the thread has you, and for a moment when you slip into something. */
	@SubscribeEvent
	public static void onFov(ViewportEvent.ComputeFov event) {
		if (AuraClientConfig.calm()) return;
		double now = SpiritFx.clock + event.getPartialTick(), wide = 0;
		double t = (now - pulledAt) / (PULL + 6);
		if (t > 0 && t < 1) wide = 0.09 * Math.sin(t * Math.PI);
		SpiritFx.Steer s = own();
		if (s != null && now - s.born < 8) wide = -0.14 * (1 - (now - s.born) / 8);
		if (wide != 0) event.setFOV(event.getFOV() * (1 + wide));
	}

	@SubscribeEvent
	public static void onAngles(ViewportEvent.ComputeCameraAngles event) {
		if (!stumbles() || AuraClientConfig.calm()) return;
		float now = (float) (SpiritFx.clock + event.getPartialTick()), left = Math.min(1, (stumble - now) / 8);
		event.setRoll(event.getRoll() + 5 * left * Mth.sin(now * 0.45f));
	}

	// ---------------------------------------------------------------
	// Keys
	// ---------------------------------------------------------------

	@SubscribeEvent
	public static void onMovementInput(MovementInputUpdateEvent event) {
		var in = event.getInput();
		if (own() != null) {
			// they move the mob (the server reads the keys), your body stays
			in.forwardImpulse = in.leftImpulse = 0;
			in.up = in.down = in.left = in.right = in.jumping = in.shiftKeyDown = false;
		} else if (stumbles()) {
			in.leftImpulse = Mth.clamp(in.leftImpulse * 0.4f + 0.7f * Mth.sin(SpiritFx.clock * 0.45f), -1, 1);
			in.forwardImpulse = Mth.clamp(in.forwardImpulse * 0.4f + 0.25f * Mth.cos(SpiritFx.clock * 0.31f), -1, 1);
			in.jumping = false;
		}
	}

	/** A soul touches nothing. Steering a mob, the attack key is reported as a swing at nothing: the server lets the mob strike on it. */
	@SubscribeEvent
	public static void onInteract(InputEvent.InteractionKeyMappingTriggered event) {
		if (!soul()) return;
		event.setCanceled(true);
		event.setSwingHand(false);
		LocalPlayer me = Minecraft.getInstance().player;
		if (event.getButton() == 0 && own() != null && !me.swinging) {
			me.swing(InteractionHand.MAIN_HAND);
			PacketDistributor.sendToServer(new SwingMissPacket());
		}
	}

	private static long pressed;

	/** An Ability key went down or up (network/ClientKeyHandler): what the caster has to hear at once. */
	public static void onKey(int slot, boolean down) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer me = mc.player;
		var slots = ClientAuraState.keySlots();
		if (me == null || mc.level == null || slot < 0 || slot >= slots.size() || slots.get(slot) != Ability.LEAVE_BODY || !me.isAlive() || me.isSpectator()
				|| !ClientAuraState.isOwned(Ability.LEAVE_BODY) || ClientAuraState.isDisabled(Ability.LEAVE_BODY)) return;
		SpiritFx.Out o = SpiritFx.OUT.get(me.getId());
		long now = System.currentTimeMillis();
		if (down) {
			pressed = now;
			if (o != null && !me.isShiftKeyDown()) SpiritSounds.snapBack(o.at);
			return;
		}
		// tap or hold is only known when it comes up
		long[] cooldown = ClientAuraState.cooldown(Ability.LEAVE_BODY, null);
		if (o == null && own() == null && SpiritFx.clock - pulledAt > 20 && !me.isShiftKeyDown() && now - pressed < AuraConfig.CAST_CHARGE_TICKS * 50L && (cooldown == null || cooldown[1] <= now)) SpiritSounds.leave(me.position());
	}

	// ---------------------------------------------------------------
	// Hands
	// ---------------------------------------------------------------

	/** ItemInHandRendererMixin: they are somewhere else. */
	public static boolean noHands() {
		return own() != null;
	}

	/** What you hold stays with your body. */
	public static boolean bareHands() {
		return soul();
	}

	/** PlayerRendererMixin: you see through your own hand. */
	public static MultiBufferSource hand(MultiBufferSource buffers) {
		LocalPlayer me = Minecraft.getInstance().player;
		return soul() || me != null && SpiritFx.SOULS.containsKey(me.getId()) ? SpiritGhosts.of(buffers, new SpiritGhosts.Look(SpiritGhosts.SOUL, true, false), 0) : buffers;
	}

	static void tick() {
		if (pullFrom != null && SpiritFx.clock - pulledAt >= PULL) pullFrom = null;
		LocalPlayer me = Minecraft.getInstance().player;
		SpiritFx.Out o = SpiritFx.OUT.get(me.getId());
		if (o == null) return;
		if (SpiritFx.clock == o.born + 1) SpiritSounds.leave(o.at);
		if (own() != null) return;
		float tight = (float) (me.position().distanceTo(o.at) / SpiritFx.range);
		if (tight > 0.93f) SpiritSounds.pull(me.getEyePosition(), tight);
	}
}
