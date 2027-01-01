package com.toast.aurapoints.classes.client.moves;

import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.classes.moves.Move;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

/** CLIENT ONLY. What your own moves do to the view: a small push that springs back. Follows the vanilla damage tilt setting. */
@EventBusSubscriber(modid = ClassesAddon.ID, value = Dist.CLIENT)
final class MovesCamera {
	private MovesCamera() {
	}

	private static final ClientMoves.Spring PITCH = new ClientMoves.Spring(0.3f, 0.62f), YAW = new ClientMoves.Spring(0.3f, 0.62f), ROLL = new ClientMoves.Spring(0.3f, 0.62f), FOV = new ClientMoves.Spring(0.25f, 0.6f);

	static void kick(float pitch, float yaw, float roll) {
		PITCH.v += pitch * 0.45f;
		YAW.v += yaw * 0.45f;
		ROLL.v += roll * 0.45f;
	}

	/** The body behind the move. */
	static void started(Move m) {
		switch (m) {
			case JAB -> kick(0.6f, 1.6f, 0.8f);
			case CROSS -> kick(0.9f, -2.4f, -1.4f);
			case HEAVY -> kick(-1.5f, -4f, 5f);
			case SPIN_KICK -> kick(-1, 8, -6);
			case UPPERCUT -> kick(5, 0, -2);
			case FLYING -> {
				kick(-4, 0, 3);
				FOV.v += 3;
			}
			case AXE -> kick(-6, 0, 0);
			case AXE_LAND -> kick(9, 0, 0);
			case TAKEDOWN -> kick(3, 0, 5);
			case LIFT, CATCH -> kick(-3, 0, 0);
			case THROW -> kick(7, 0, 0);
			case SLAM -> kick(12, 0, 3);
			case PUT -> kick(3, 0, 0);
			case PARRY -> kick(-1.5f, 4, 4);
			case BLOCK -> kick(-3, 0, 1.5f);
			case WALL_KICK -> kick(-3, 0, 6);
			case THROW_ARROW -> kick(3, -2, -1);
			// Freerunner, Loot Goblin
			case SLIDE -> {
				kick(-2, 0, 3);
				FOV.v += 3;
			}
			case SLIDE_KICK -> {
				kick(-4, 0, -3);
				FOV.v += 2;
			}
			case VAULT -> kick(5, 0, -4);
			case WALL_RUN -> FOV.v += 2;
			case STEP_DASH -> FOV.v += 2;
			case FLOW_KICK -> {
				kick(-5, 0, -5);
				FOV.v += 5;
			}
			case FINISH_KICKOFF -> {
				kick(-3, 0, 2);
				FOV.v += 2;
			}
			case CAUGHT -> kick(-7, 5, 4);
			case SLAP -> kick(1, -4, -3);
			case DISARM -> kick(2, -3, -2.5f);
			case TRINKET_TOSS -> kick(-2.5f, -1, -1);
			case FINISH_SWIPE -> {
				kick(5, 6, 6);
				FOV.v += 2;
			}
			case BIG_CHARGE -> kick(-1.5f, 2.5f, 2);
			case BIG_SWING -> {
				kick(3, -9, -6);
				FOV.v += 2;
			}
			case FINISH_CLEAVE -> kick(-5, 0, -2);
			case BOW_POWER -> {
				kick(-3.5f, 0, 1.5f);
				FOV.v += 4;
			}
			case DISH_TOSS -> kick(2, -2.5f, -1);
			case BONK -> kick(4, 0, -1);
			case PAN_UP -> kick(-1, 0, 0.6f);
			case PAN_CLANG -> kick(-5, 2, 3);
			case FINISH_PAN -> {
				kick(7, 0, -2);
				FOV.v += 2;
			}
			// Bulwark
			case SHIELD_BASH -> {
				kick(3.5f, 3, 3);
				FOV.v += 2;
			}
			case SHIELD_THROW -> kick(2, -5, -4);
			case SHIELD_CATCH -> kick(-3, 1.5f, 2.5f);
			case COVER_LEAP -> {
				kick(-4, 0, 3);
				FOV.v += 4;
			}
			case SPRING -> kick(-5, 0, 0);
			case BASH_WIDE -> {
				kick(1.5f, -7, -5);
				FOV.v += 3;
			}
			case FINISH_SHIELD -> kick(-5, 0, -1.5f);
			// Duelist
			case SWORD_READY -> kick(-0.6f, -0.8f, -0.8f);
			case SWORD_PARRY -> {
				kick(-5, 6, 7);
				FOV.v -= 3;
			}
			case PARRY_MISS -> kick(4, 3, 6);
			case RIPOSTE -> {
				kick(1.5f, -2.5f, -2);
				FOV.v += 3;
			}
			case DRAW_CUT -> {
				kick(1, 3, -4);
				FOV.v += 4;
			}
			case RIPOSTE_PASS -> {
				kick(2, 3, -5);
				FOV.v += 4;
			}
			case RIPOSTE_FALL -> {
				kick(-4, 0, 1);
				FOV.v += 2;
			}
			case FINISH_CUT -> {
				kick(1, 4, 4);
				FOV.v += 3;
			}
			default -> {
			}
		}
	}

	/** It landed on somebody: a short jolt against the direction of the fist. */
	static void landed(Move m) {
		switch (m) {
			case JAB -> kick(-1.6f, -0.8f, 0);
			case CROSS -> kick(-2.4f, 1.4f, 1);
			case HEAVY, SPIN_KICK, FLYING -> {
				kick(-4, 2, -3);
				FOV.v -= 2;
			}
			case UPPERCUT -> {
				kick(-7, 0, 2);
				FOV.v -= 3;
			}
			case RIPOSTE -> {
				kick(-3, 1.5f, 1);
				FOV.v -= 3;
			}
			case DRAW_CUT, RIPOSTE_PASS -> {
				kick(-2, 6, 5);
				FOV.v -= 4;
			}
			case FLOW_KICK -> {
				kick(-6, 3, -5);
				FOV.v -= 5;
			}
			case FINISH_KICKOFF -> {
				kick(-5, 0, 0);
				FOV.v -= 3;
			}
			case RIPOSTE_FALL -> {
				kick(7, 0, 1);
				FOV.v -= 3;
			}
			case FINISH_CUT -> {
				kick(-2, -7, -6);
				FOV.v -= 5;
			}
			default -> kick(-2, 0, 0);
		}
	}

	static void struck(float yaw, float power) {
		float a = Mth.wrapDegrees(yaw) * Mth.DEG_TO_RAD;
		kick(3 * power * Mth.cos(a), 0, 5 * power * Mth.sin(a));
	}

	@SubscribeEvent
	public static void onTick(ClientTickEvent.Post event) {
		if (Minecraft.getInstance().isPaused()) return;
		PITCH.to(0);
		YAW.to(0);
		ROLL.to(0);
		FOV.to(0);
	}

	@SubscribeEvent
	public static void onAngles(ViewportEvent.ComputeCameraAngles event) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) return;
		float k = mc.options.damageTiltStrength().get().floatValue(), t = (float) event.getPartialTick();
		if (!mc.options.getCameraType().isFirstPerson()) k *= 0.35f;
		float roll = ROLL.at(t);
		ClientMoves.Body b = ClientMoves.get(mc.player.getId());
		if (b != null) {
			// seeing stars, being shaken about in somebody's arms
			float stun = Mth.lerp(t, b.stunO, b.stunW), time = mc.player.tickCount + t, wriggle = Mth.lerp(t, b.wriggleO, b.wriggle) * (b.by >= 0 ? 1 : 0.4f);
			roll += stun * 5 * Mth.sin(time * 0.3f) + wriggle * 3 * Mth.sin(time * 1.5f);
			if (b.carries >= 0) roll += Mth.clamp(b.weight, 0, 1.5f) * 0.9f * Mth.sin(mc.player.walkAnimation.position(t) * 0.6662f) * Mth.clamp(mc.player.walkAnimation.speed(t), 0, 1);
			if (b.flying) roll += 6 * Mth.sin(b.flyFor * 0.25f + t * 0.25f);
			event.setPitch(event.getPitch() + stun * 2 * Mth.sin(time * 0.21f) * k);
		}
		event.setPitch(event.getPitch() + PITCH.at(t) * k);
		event.setYaw(event.getYaw() + YAW.at(t) * k);
		event.setRoll(event.getRoll() + roll * k);
	}

	@SubscribeEvent
	public static void onFov(ViewportEvent.ComputeFov event) {
		if (!event.usedConfiguredFov()) return;
		float f = FOV.at((float) event.getPartialTick()) * Minecraft.getInstance().options.fovEffectScale().get().floatValue();
		if (Math.abs(f) > 0.01f) event.setFOV(event.getFOV() + f);
	}
}
