package com.toast.aurapoints.classes.client.moves;

import com.toast.aurapoints.AuraPoints;
import com.toast.aurapoints.classes.ClassesAddon;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.Locale;

/** Dev only, -Paurapoints.swimhead=true: how far a player's head turns from frame to frame while they start and stop swimming (the log). */
@EventBusSubscriber(modid = ClassesAddon.ID, value = Dist.CLIENT)
public final class DevSwimHead {
	private DevSwimHead() {
	}

	private static final boolean ON = Boolean.getBoolean("aurapoints.swimhead");
	private static final int FRAMES = 3;
	private static int ticks;

	@SubscribeEvent
	public static void onTick(ClientTickEvent.Post event) throws ReflectiveOperationException {
		Minecraft mc = Minecraft.getInstance();
		if (!ON || mc.player == null || ++ticks != 60) return;
		for (int pitch : new int[]{60, 0, -60}) run(mc.player, pitch);
	}

	private static void run(AbstractClientPlayer p, int pitch) throws ReflectiveOperationException {
		PlayerModel<AbstractClientPlayer> model = ((PlayerRenderer) Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(p)).getModel();
		var now = LivingEntity.class.getDeclaredField("swimAmount");
		var old = LivingEntity.class.getDeclaredField("swimAmountO");
		now.setAccessible(true);
		old.setAccessible(true);
		Pose pose = p.getPose();
		StringBuilder line = new StringBuilder();
		float swim = 0, last = pitch, jump = 0;
		for (int t = 0; t < 36; t++) {
			boolean in = t >= 2 && t < 18;
			p.setPose(in ? Pose.SWIMMING : Pose.STANDING);
			old.setFloat(p, swim);
			swim = Mth.clamp(swim + (in ? 0.09f : -0.09f), 0, 1);
			now.setFloat(p, swim);
			for (int f = 0; f < FRAMES; f++) {
				float partial = f / (float) FRAMES;
				model.prepareMobModel(p, 0, 0, partial);
				((EntityModel<AbstractClientPlayer>) model).setupAnim(p, 0, 0, t + partial, 0, pitch);
				float head = model.head.xRot * Mth.RAD_TO_DEG;
				jump = Math.max(jump, Math.abs(head - last));
				last = head;
				if (f == 0) line.append(String.format(Locale.ROOT, "%.0f ", head));
			}
		}
		p.setPose(pose);
		old.setFloat(p, 0);
		now.setFloat(p, 0);
		AuraPoints.LOGGER.info("[swimhead] view {}: biggest jump between two frames {} degrees | {}", pitch, String.format(Locale.ROOT, "%.1f", jump), line);
	}
}
