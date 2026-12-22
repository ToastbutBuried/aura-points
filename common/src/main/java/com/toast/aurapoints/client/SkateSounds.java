package com.toast.aurapoints.client;

import com.toast.aurapoints.ability.AuraSounds;
import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.ClientTickEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.EntityBoundSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * CLIENT ONLY. What a Skater sounds like. A skater outruns a sound that stays where it was made, so theirs travel with them; and three loops:
 * the blades on the ice (every skater, only while they touch it, louder and higher with speed and in hard turns), the air in your own ears,
 * and the avalanche. Tickable sounds pass by the volume slider in client/ClientSounds, so all of these ask it themselves.
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class SkateSounds {

	private SkateSounds() {
	}

	private static float slider() {
		return (float) (double) AuraClientConfig.ABILITY_VOLUME.get();
	}

	/** A sound that goes along with {@code e}. */
	static void play(Entity e, SoundEvent sound, float volume, float pitch) {
		float v = volume * slider();
		if (v <= 0.001f) return;
		Minecraft.getInstance().getSoundManager().play(new EntityBoundSoundInstance(sound, SoundSource.PLAYERS, v, pitch, e, e.level().random.nextLong()));
	}

	/** say,PATH,volume (Skater.say). */
	static void onPacket(int id, String[] p) {
		Minecraft mc = Minecraft.getInstance();
		Entity e = mc.level == null ? null : mc.level.getEntity(id);
		if (e == null || p.length < 3) return;
		SoundEvent sound = BuiltInRegistries.SOUND_EVENT.get(ResourceLocation.fromNamespaceAndPath("aurapoints", p[1]));
		if (sound == null) return;
		try {
			play(e, sound, Mth.clamp(Float.parseFloat(p[2]), 0, 4), 1);
		} catch (NumberFormatException ignored) {
			// not one of ours
		}
	}

	private static final Map<Integer, Blades> BLADES = new HashMap<>();
	private static final Map<SkateWave.Wave, Roar> ROARS = new HashMap<>();
	private static Rush rush;

	@SubscribeEvent
	public static void onClientTick(ClientTickEvent.Post event) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null) {
			BLADES.clear();
			ROARS.clear();
			rush = null;
			return;
		}
		if (mc.isPaused()) return;
		forgetOver(BLADES);
		forgetOver(ROARS);
		for (Skating.Rider r : Skating.all()) {
			if (Blades.loud(r) < 0.05f || BLADES.containsKey(r.id)) continue;
			Blades b = new Blades(r);
			BLADES.put(r.id, b);
			mc.getSoundManager().play(b);
		}
		for (SkateWave.Wave w : SkateWave.all()) {
			if (!w.placed || w.ended >= 0 || ROARS.containsKey(w)) continue;
			Roar roar = new Roar(w);
			ROARS.put(w, roar);
			mc.getSoundManager().play(roar);
		}
		Skating.Rider own = Skating.own();
		if (own != null && own.bar > 0.1f && (rush == null || rush.isStopped())) mc.getSoundManager().play(rush = new Rush());
	}

	private static <K, V extends AbstractTickableSoundInstance> void forgetOver(Map<K, V> all) {
		for (Iterator<V> it = all.values().iterator(); it.hasNext(); ) if (it.next().isStopped()) it.remove();
	}

	/** A loop that starts silent and sets its own volume. */
	private abstract static class Loop extends AbstractTickableSoundInstance {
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
		}

		/** false = over. */
		abstract boolean go();
	}

	private static final class Blades extends Loop {
		private final Skating.Rider r;
		private float shown;
		private int quiet;

		Blades(Skating.Rider r) {
			super(AuraSounds.SKATE_GLIDE.value());
			this.r = r;
			at();
		}

		private void at() {
			x = r.x;
			y = r.y;
			z = r.z;
		}

		/** 0..1: nothing in the air or in the snow of an avalanche. */
		static float loud(Skating.Rider r) {
			if (!r.on || !r.ground || !r.placed) return 0;
			float speed = (float) Mth.clamp(r.speed / r.params.top(), 0, 1);
			return Mth.clamp(speed * (0.55f + 0.3f * Math.abs(r.turn) + 0.5f * r.brake + 0.15f * r.over), 0, 1) * (1 - r.wave);
		}

		@Override
		boolean go() {
			float want = loud(r);
			// off the ice at once, back on it nearly so
			shown += (want - shown) * (want < shown ? 0.6f : 0.45f);
			quiet = want < 0.02f ? quiet + 1 : 0;
			at();
			volume = Math.max(0.001f, shown * slider());
			pitch = 0.82f + 0.3f * r.bar + 0.12f * r.over + 0.08f * Math.abs(r.turn);
			return quiet < 60;
		}
	}

	/** The rush of air in your ears, only yours, as loud as you are fast; it stays when you leave the ground. */
	private static final class Rush extends Loop {
		private float shown;

		Rush() {
			super(AuraSounds.SKATE_RUSH.value());
			relative = true;
			attenuation = Attenuation.NONE;
		}

		@Override
		boolean go() {
			Skating.Rider r = Skating.own();
			shown += ((r == null ? 0 : r.bar * (0.7f + 0.15f * Math.max(r.down, r.tuck) + 0.15f * r.over)) - shown) * 0.15f;
			volume = Math.max(0.001f, 0.3f * shown * shown * slider());
			pitch = 0.85f + 0.35f * shown;
			return r != null || shown > 0.02f;
		}
	}

	private static final class Roar extends Loop {
		private final SkateWave.Wave w;
		private float shown;

		Roar(SkateWave.Wave w) {
			super(AuraSounds.SKATE_AVALANCHE_LOOP.value());
			this.w = w;
			at();
		}

		private void at() {
			x = w.x;
			y = w.y + 1;
			z = w.z;
		}

		@Override
		boolean go() {
			boolean over = w.ended >= 0 || w.age() > w.ticks + 200;
			// it swells while the slope lets go
			float want = over ? 0 : Mth.clamp((w.age() - 4) / 16f, 0, 1);
			shown += (want - shown) * (over ? 0.12f : 0.3f);
			at();
			volume = Math.max(0.001f, 0.85f * shown * slider());
			return !over || shown > 0.02f;
		}
	}
}
