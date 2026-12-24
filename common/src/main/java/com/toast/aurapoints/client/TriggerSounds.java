package com.toast.aurapoints.client;

import com.toast.aurapoints.ability.AuraSounds;
import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.geo.SeekerTank;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.ClientTickEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;

import java.util.HashMap;
import java.util.Map;

/** CLIENT ONLY. The two loops of the Trigger branch: the Air Bomb's hum and the Seeker's tracks. They pass by the volume slider in client/ClientSounds, so they ask it themselves. */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class TriggerSounds {

	private TriggerSounds() {
	}

	private static final Map<Object, Loop> LOOPS = new HashMap<>();

	@SubscribeEvent
	public static void onClientTick(ClientTickEvent.Post event) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) {
			LOOPS.clear();
			return;
		}
		if (mc.isPaused()) return;
		LOOPS.values().removeIf(AbstractTickableSoundInstance::isStopped);
		for (TriggerFx.Bubble b : TriggerFx.BUBBLES.values()) if (b.over < 0 && !LOOPS.containsKey(b)) start(b, new Hum(b));
		if (mc.level.getGameTime() % 4 != 0) return;
		for (Entity e : mc.level.entitiesForRendering()) if (e instanceof SeekerTank tank && !LOOPS.containsKey(tank)) start(tank, new Tracks(tank));
	}

	private static void start(Object key, Loop loop) {
		LOOPS.put(key, loop);
		Minecraft.getInstance().getSoundManager().play(loop);
	}

	private abstract static class Loop extends AbstractTickableSoundInstance {
		float shown;

		Loop(SoundEvent sound) {
			super(sound, SoundSource.PLAYERS, SoundInstance.createUnseededRandom());
			looping = true;
			delay = 0;
			volume = 0.001f;
		}

		@Override
		public boolean canStartSilent() {
			return true;
		}

		@Override
		public void tick() {
			if (Minecraft.getInstance().level == null || !go()) stop();
			else volume = Math.max(0.001f, shown * (float) (double) AuraClientConfig.ABILITY_VOLUME.get());
		}

		/** false = over. */
		abstract boolean go();
	}

	private static final class Hum extends Loop {
		private final TriggerFx.Bubble b;

		Hum(TriggerFx.Bubble b) {
			super(AuraSounds.TRIGGER_BUBBLE_LOOP.value());
			this.b = b;
			go();
		}

		@Override
		boolean go() {
			x = b.at.x;
			y = b.at.y;
			z = b.at.z;
			shown = Math.min(0.6f, shown + 0.12f);
			pitch = 0.9f + 0.25f * (float) Mth.clamp(b.at.distanceTo(b.old) / 0.5, 0, 1);
			return b.over < 0 && TriggerFx.BUBBLES.containsValue(b);
		}
	}

	private static final class Tracks extends Loop {
		private final SeekerTank tank;

		Tracks(SeekerTank tank) {
			super(AuraSounds.TRIGGER_SEEKER_DRIVE.value());
			this.tank = tank;
			go();
		}

		@Override
		boolean go() {
			x = tank.getX();
			y = tank.getY();
			z = tank.getZ();
			float speed = (float) Mth.clamp(Math.sqrt(tank.distanceToSqr(tank.xo, tank.yo, tank.zo)) / 0.3, 0, 1.3);
			shown += ((speed > 0.1f ? 0.8f : 0) - shown) * 0.4f;
			pitch = Mth.clamp(0.85f + 0.3f * speed, 0.85f, 1.2f);
			return !tank.isRemoved();
		}
	}
}
