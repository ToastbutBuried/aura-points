package com.toast.aurapoints.client;

import com.toast.aurapoints.ability.AuraSounds;
import com.toast.aurapoints.config.AuraClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

/** CLIENT ONLY. The loops of the Spirit aura, and what the caster hears at the press already (the server leaves those out for them). Loops pass by the volume slider in client/ClientSounds, so they ask it themselves. */
final class SpiritSounds {

	private SpiritSounds() {
	}

	private static final Map<Object, Loop> LOOPS = new HashMap<>();
	private static int left = -100, back = -100, pulled;

	private static void play(SoundEvent what, Vec3 at, float volume, float pitch) {
		Minecraft.getInstance().level.playLocalSound(at.x, at.y, at.z, what, SoundSource.PLAYERS, volume, pitch, false);
	}

	private static float about(float by) {
		return 1 + by * (Minecraft.getInstance().level.random.nextFloat() * 2 - 1);
	}

	/** You step out: at the key, or when the server says so if the key did not know. */
	static void leave(Vec3 at) {
		if (SpiritFx.clock - left < 25) return;
		left = SpiritFx.clock;
		play(AuraSounds.SPIRIT_LEAVE.value(), at, 0.8f, about(0.04f));
	}

	static void snapBack(Vec3 at) {
		if (SpiritFx.clock - back < 25) return;
		back = SpiritFx.clock;
		play(AuraSounds.SPIRIT_SNAP_BACK.value(), at, 0.9f, about(0.04f));
	}

	/** You are at the end of the thread. */
	static void pull(Vec3 at, float tight) {
		if (SpiritFx.clock - pulled < 12) return;
		pulled = SpiritFx.clock;
		play(AuraSounds.SPIRIT_THREAD_PULL.value(), at, 0.7f, 0.95f + 0.13f * Mth.clamp((tight - 0.9f) / 0.1f, 0, 1));
	}

	static void clear() {
		LOOPS.clear();
		left = back = pulled = SpiritFx.clock - 100;
	}

	static void tick() {
		LOOPS.values().removeIf(AbstractTickableSoundInstance::isStopped);
		var me = Minecraft.getInstance().player;
		SpiritFx.OUT.forEach((id, o) -> {
			boolean own = id == me.getId();
			Entity e = SpiritFx.entity(id);
			if (e == null || !own && e.distanceTo(me) > 14) return;
			loop(o, AuraSounds.SPIRIT_SOUL_LOOP.value(), own ? 0.6f : 0.35f, 10, 8, () -> SpiritFx.OUT.get(id) == o && !e.isRemoved() ? e.position().add(0, 1, 0) : null, null);
		});
		for (var l : SpiritLanterns.LANTERNS.values())
			if (l.gone < 0 && SpiritFx.clock - l.born > 8) loop(l, AuraSounds.SPIRIT_LANTERN_LOOP.value(), 0.7f, 10, 8, () -> l.gone < 0 && SpiritLanterns.LANTERNS.containsValue(l) ? l.at : null, null);
		for (var s : SpiritSeance.SEANCES.values())
			if (s.at != null && s.gone < 0) loop(s, AuraSounds.SPIRIT_SEANCE_LOOP.value(), 0.8f, 16, 15, () -> s.gone < 0 && SpiritSeance.SEANCES.containsValue(s) ? s.at : null, null);
		SpiritHunt.HUNTS.forEach((id, h) -> {
			// the horn first
			if (h.over < 0 && SpiritFx.clock - h.born > 27) loop(h, AuraSounds.SPIRIT_HUNT_GALLOP.value(), 1.5f, 8, 10, () -> h.over < 0 && SpiritHunt.HUNTS.get(id) == h ? h.last : null, () -> SpiritHunt.speed(id));
		});
	}

	/** Also for the other auras that draw their own things (client/RedstoneFx). */
	static void loop(Object key, SoundEvent what, float volume, int in, int out, Supplier<Vec3> where, Supplier<Float> speed) {
		loop(key, what, volume, in, out, where, speed, null);
	}

	/** {@code tune}: how loud (of its volume) and how high it is now, as {loud, pitch}; null = as it is. */
	static void loop(Object key, SoundEvent what, float volume, int in, int out, Supplier<Vec3> where, Supplier<Float> speed, Supplier<float[]> tune) {
		if (LOOPS.containsKey(key)) return;
		Loop loop = new Loop(what, volume, in, out, where, speed, tune);
		LOOPS.put(key, loop);
		Minecraft.getInstance().getSoundManager().play(loop);
	}

	/** Goes where it belongs; when that is gone (null) it fades out. With a speed it is silent while nothing moves. */
	private static final class Loop extends AbstractTickableSoundInstance {
		private final float full;
		private final int in, out;
		private final Supplier<Vec3> where;
		private final Supplier<Float> speed;
		private final Supplier<float[]> tune;
		private float shown, loud = 1;

		Loop(SoundEvent what, float full, int in, int out, Supplier<Vec3> where, Supplier<Float> speed, Supplier<float[]> tune) {
			super(what, SoundSource.PLAYERS, SoundInstance.createUnseededRandom());
			this.full = full;
			this.in = in;
			this.out = out;
			this.where = where;
			this.speed = speed;
			this.tune = tune;
			looping = true;
			delay = 0;
			volume = 0.001f;
			Vec3 at = where.get();
			if (at != null) {
				x = at.x;
				y = at.y;
				z = at.z;
			}
		}

		@Override
		public boolean canStartSilent() {
			return true;
		}

		@Override
		public void tick() {
			Vec3 at = Minecraft.getInstance().level == null ? null : where.get();
			boolean on = at != null;
			if (on) {
				x = at.x;
				y = at.y;
				z = at.z;
				if (speed != null) {
					float v = speed.get();
					pitch = Mth.clamp(0.95f + 0.13f * v, 0.95f, 1.08f);
					on = v > 0.12f;
				}
				if (tune != null) {
					float[] now = tune.get();
					loud = now[0];
					pitch = now[1];
				}
			}
			shown = on ? Math.min(1, shown + 1f / in) : Math.max(0, shown - 1f / out);
			if (at == null && shown <= 0) stop();
			else volume = Math.max(0.001f, full * loud * shown * (float) (double) AuraClientConfig.ABILITY_VOLUME.get());
		}
	}
}
