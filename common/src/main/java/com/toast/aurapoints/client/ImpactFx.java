package com.toast.aurapoints.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.toast.aurapoints.ability.ImpactFeel;
import com.toast.aurapoints.config.AuraClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;

/**
 * CLIENT ONLY. Impact feel (5.73, plan X6 + Y8): your own hits kick the camera and punch the FOV by their size
 * ({@link ImpactFeel}), big hits get a short hit-stop (the first-person swing holds still for a moment), hits that land
 * on something standing on the ground throw a ring of that block's dust, and your casts make the hand recoil, sized by
 * the move's gesture (CameraFx times them). Hand parts run in mixin/ItemInHandRendererMixin, the same on both loaders.
 * Option combat.impactFeel (0 = off); camera shake / zoom punch / reduced motion apply on top.
 */
public final class ImpactFx {

	private ImpactFx() {
	}

	private static long lastAt = 0, holdUntil = 0, lastFrame = 0;
	private static float lastSize = 0, recoil = 0, heldAnim = 0;
	private static boolean holding = false;

	/** The option's strength, 0 with reduced motion. */
	private static float strength() {
		return AuraClientConfig.calm() ? 0f : (float) (double) AuraClientConfig.IMPACT_FEEL.get();
	}

	/** FxPacket.DAMAGE: one of your hits landed (flags as in DamageNumbers). */
	public static void onHit(Minecraft mc, Entity victim, float damage, int flags) {
		ImpactFrame.onHit(victim, damage, flags);
		float k = strength();
		if (k <= 0 || mc.player == null) return;
		boolean kill = (flags & 2) != 0, crit = (flags & ImpactFeel.FLAG_CRIT) != 0;
		float size = Math.min(1f, ImpactFeel.size(damage) + (crit ? 0.1f : 0f));
		long now = System.currentTimeMillis();
		// an area hit sends one packet per victim in the same tick: the biggest one counts, the rest only throw dust
		boolean fresh = now - lastAt > 60 || size > lastSize;
		if (fresh) {
			lastAt = now;
			lastSize = size;
			CameraFx.punch((0.05f + 0.5f * size + (kill ? 0.15f : 0f)) * k, (0.004f + 0.03f * size + (kill ? 0.01f : 0f)) * Math.min(1f, k));
			int hold = ImpactFeel.holdMillis(damage, kill);
			if (hold > 0) holdUntil = Math.max(holdUntil, now + Math.round(hold * Math.min(1f, k)));
		}
		if (size >= 0.35f && victim.onGround()) groundRing(mc, victim, size);
	}

	/** A ring of the ground block's dust round the victim's feet. */
	private static void groundRing(Minecraft mc, Entity v, float size) {
		if (mc.level == null) return;
		BlockState ground = mc.level.getBlockState(BlockPos.containing(v.getX(), v.getY() - 0.2, v.getZ()));
		if (ground.isAir() || ground.getRenderShape() == RenderShape.INVISIBLE) return;
		int n = Math.round((10 + 16 * size) * AuraClientConfig.effectKeep());
		double r = v.getBbWidth() * 0.5 + 0.3;
		BlockParticleOption dust = new BlockParticleOption(ParticleTypes.BLOCK, ground);
		for (int i = 0; i < n; i++) {
			double a = Math.PI * 2 * i / n;
			double c = Math.cos(a), s = Math.sin(a), speed = 0.12 + 0.2 * size;
			mc.level.addParticle(dust, v.getX() + c * r, v.getY() + 0.05, v.getZ() + s * r, c * speed, 0.06 + 0.08 * size, s * speed);
		}
	}

	/** CameraFx: a cast's weight landed ({@code amount} = its shake, 0.1 light .. 1.5 an Ultimate's peak). */
	static void recoil(float amount) {
		float k = strength();
		if (k > 0) recoil = Math.min(1.2f, recoil + amount * 0.6f * k);
	}

	/** Hit-stop: while it holds, the first-person swing stays where it was when the hit landed. */
	public static float attackAnim(float real) {
		if (System.currentTimeMillis() < holdUntil) {
			if (!holding) {
				holding = true;
				heldAnim = real;
			}
			return heldAnim;
		}
		holding = false;
		return real;
	}

	/** Before the hands are drawn: the recoil pushes them back and tips them up, then eases out. */
	public static void applyHand(PoseStack pose) {
		long now = System.currentTimeMillis();
		float dt = lastFrame == 0 ? 0 : Math.min(0.1f, (now - lastFrame) / 1000f);
		lastFrame = now;
		recoil *= (float) Math.exp(-dt * 9.0);
		if (recoil < 0.002f) {
			recoil = 0;
			return;
		}
		pose.translate(0, -0.035f * recoil, 0.12f * recoil);
		pose.mulPose(Axis.XP.rotationDegrees(7f * recoil));
	}
}
