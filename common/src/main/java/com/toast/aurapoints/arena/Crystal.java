package com.toast.aurapoints.arena;

import com.mojang.math.Transformation;
import com.toast.aurapoints.AuraPoints;
import com.toast.aurapoints.ability.AuraFx;
import com.toast.aurapoints.ability.AuraSounds;
import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.ability.Warden;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.mixin.DisplayAccessor;
import com.toast.aurapoints.mixin.ItemDisplayAccessor;
import com.toast.aurapoints.mixin.MobAccessor;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Brightness;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Ravager;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Hold the Crystal (5.89.0, Match.Mode.CRYSTAL): a crystal floats in the middle of the ring and wave mobs come through the
 * four gates to break it. There is no end: every CRYSTAL_WAVE_SECONDS is a wave, with more of them
 * and better kinds, and every CRYSTAL_STAGE_WAVES waves held bank Aura for everyone. Most mobs run for the crystal and turn on whoever hits them; every fourth is a
 * hunter that goes for the players. Match owns the players (knockouts, the way back in, the end); this owns the
 * crystal and the mobs.
 *
 * <p>What the mobs hit is an invisible, frozen Ravager (no loot or interaction of its own): only wave mobs can hurt it, and
 * it never really dies. What players see is the altar's crystal as an item display. Nothing is saved.
 */
public final class Crystal {

	private Crystal() {
	}

	private static final String TAG = "aurapoints_crystal";
	private static final int RGB = 0x8FE9FF, HURT_RGB = 0xFF5A5A;
	private static final float SCALE = 2.6f;

	/** One game: the crystal, its bar and the mobs that came for it. */
	static final class State {
		final Waves.Run run;
		final Ravager body;
		final Display.ItemDisplay look;
		final ServerBossEvent bar;
		final List<Mob> mobs = new ArrayList<>();
		/** The mobs that go for the players instead of the crystal. */
		final java.util.Set<Mob> hunters = new java.util.HashSet<>();
		int t, untilNext, wave, warned = 4;
		float yaw;
		boolean broken;
		long hurtAt = Long.MIN_VALUE / 2;

		State(Waves.Run run, Ravager body, Display.ItemDisplay look, ServerBossEvent bar) {
			this.run = run;
			this.body = body;
			this.look = look;
			this.bar = bar;
		}

		/** Waves held to their end. */
		int held() {
			return t / waveTicks();
		}

		/** Stages banked: CRYSTAL_STAGE_WAVES waves each. */
		int stages() {
			return held() / Math.max(1, AuraConfig.CRYSTAL_STAGE_WAVES);
		}

		/** What everyone in it gets when it ends or they leave. */
		int aura() {
			return stages() * Math.max(0, AuraConfig.CRYSTAL_STAGE_AURA);
		}

		float share() {
			return broken ? 0 : Math.max(0, Math.min(1, body.getHealth() / body.getMaxHealth()));
		}
	}

	/** The crystal in play: the damage hooks look here. */
	private static State live;

	static Vec3 middle() {
		return new Vec3(0.5, RingLayout.current.standY(0, 0), Arena.RING_Z + 0.5);
	}

	static int waveTicks() {
		return Math.max(5, AuraConfig.CRYSTAL_WAVE_SECONDS) * 20;
	}

	static State begin(ServerLevel arena, int players) {
		Vec3 c = middle();
		Ravager body = new Ravager(EntityType.RAVAGER, arena);
		body.moveTo(c.x, c.y, c.z, 0, 0);
		body.setNoAi(true);
		body.setNoGravity(true);
		body.setSilent(true);
		// the effect, not setInvisible: a living entity without it turns itself visible again
		body.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.INVISIBILITY, -1, 0, false, false));
		body.setPersistenceRequired();
		body.addTag(TAG);
		body.setCustomName(Component.literal("The Crystal").withStyle(ChatFormatting.AQUA));
		double hp = Math.max(1, AuraConfig.CRYSTAL_HEALTH + Math.max(0, players - 1) * AuraConfig.CRYSTAL_HEALTH_PER_PLAYER);
		body.getAttribute(Attributes.MAX_HEALTH).setBaseValue(Math.min(1024, hp));
		body.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
		body.setHealth(body.getMaxHealth());
		arena.addFreshEntity(body);
		Display.ItemDisplay look = new Display.ItemDisplay(EntityType.ITEM_DISPLAY, arena);
		look.setPos(c.x, c.y + 1.7, c.z);
		((ItemDisplayAccessor) look).aurapoints$setItemStack(new ItemStack(AuraPoints.ALTAR_CORE.get()));
		((ItemDisplayAccessor) look).aurapoints$setItemTransform(ItemDisplayContext.FIXED);
		DisplayAccessor acc = (DisplayAccessor) look;
		acc.aurapoints$setPosRotInterpolationDuration(3);
		acc.aurapoints$setViewRange(3.0f);
		acc.aurapoints$setBrightnessOverride(new Brightness(15, 15));
		look.addTag(TAG);
		pose(look, SCALE, 0, 0);
		arena.addFreshEntity(look);
		ServerBossEvent bar = new ServerBossEvent(Component.literal("The Crystal"), BossEvent.BossBarColor.BLUE, BossEvent.BossBarOverlay.PROGRESS);
		Waves.Run run = new Waves.Run(arena.getRandom().nextLong());
		run.wave = 1;
		State s = new State(run, body, look, bar);
		live = s;
		AuraFx.burst(arena, c.x, c.y + 1.7, c.z, ParticleTypes.END_ROD, 30, 0.6, 0.15);
		arena.playSound(null, c.x, c.y, c.z, AuraSounds.AMETHYST_BLOCK_RESONATE.value(), net.minecraft.sounds.SoundSource.PLAYERS, 2f, 0.7f);
		showBar(arena, s);
		return s;
	}

	private static void pose(Display.ItemDisplay d, float scale, float yaw, int ticks) {
		DisplayAccessor acc = (DisplayAccessor) d;
		acc.aurapoints$setTransformation(new Transformation(new Vector3f(), new Quaternionf().rotationY(yaw), new Vector3f(scale), null));
		acc.aurapoints$setInterpolationDuration(ticks);
		d.getEntityData().set(DisplayAccessor.aurapoints$startDelta(), 0, true);
	}

	/** Idle turning and the bar: also during the countdown. */
	static void idle(ServerLevel arena, State s) {
		long now = arena.getGameTime();
		Vec3 c = middle();
		// nothing moves it: a frozen mob can still be shoved by a piston or a spell
		if (s.body.position().distanceToSqr(c) > 1.0e-4) s.body.teleportTo(c.x, c.y, c.z);
		if (now % 10 == 0) {
			boolean hurt = now - s.hurtAt < 10;
			s.yaw += hurt ? 1.2f : 0.5f;
			pose(s.look, SCALE * (hurt ? 0.9f : 1f), s.yaw, 10);
			showBar(arena, s);
		}
		if (now % 4 == 0) {
			int rgb = s.share() < 0.3 && now % 20 < 10 ? HURT_RGB : RGB;
			AuraFx.ring(arena, c.x, c.y + 0.1, c.z, 1.8, AuraFx.dust(rgb, 1.3f), 22);
		}
	}

	private static void showBar(ServerLevel arena, State s) {
		s.bar.setName(Component.literal("❖ The Crystal  " + (int) Math.ceil(s.broken ? 0 : s.body.getHealth()) + " / " + (int) s.body.getMaxHealth() + "   ·   Wave " + (s.held() + 1)
				+ (s.aura() > 0 ? "   ·   " + s.aura() + " Aura" : "")).withStyle(ChatFormatting.AQUA));
		s.bar.setProgress(s.share());
		s.bar.setColor(s.share() < 0.3 ? BossEvent.BossBarColor.RED : s.share() < 0.6 ? BossEvent.BossBarColor.YELLOW : BossEvent.BossBarColor.BLUE);
		for (ServerPlayer p : arena.players()) if (!s.bar.getPlayers().contains(p)) s.bar.addPlayer(p);
		for (ServerPlayer p : new ArrayList<>(s.bar.getPlayers())) if (p.level() != arena || p.isRemoved()) s.bar.removePlayer(p);
	}

	/** Mobs at once in wave {@code wave} (from 1): more for every player and every wave, never past WAVES_MAX_ALIVE. */
	static int cap(int wave, int players) {
		return Math.max(1, Math.min(AuraConfig.WAVES_MAX_ALIVE, AuraConfig.CRYSTAL_MOBS_BASE + AuraConfig.CRYSTAL_MOBS_PER_PLAYER * players + AuraConfig.CRYSTAL_MOBS_PER_WAVE * (wave - 1)));
	}

	/** Ticks between two mobs: SPAWN_TICKS, less every wave down to SPAWN_TICKS_MIN, shorter for a bigger party. */
	static int gap(int wave, int players) {
		int ticks = Math.max(AuraConfig.CRYSTAL_SPAWN_TICKS_MIN, AuraConfig.CRYSTAL_SPAWN_TICKS - AuraConfig.CRYSTAL_SPAWN_TICKS_PER_WAVE * (wave - 1));
		return Math.max(4, (int) Math.round(ticks / (1 + Math.max(0, players - 1) * Math.max(0, AuraConfig.WAVES_EXTRA_PLAYER_BONUS))));
	}

	/** One tick of the fight. False = the crystal is broken. */
	static boolean tick(ServerLevel arena, State s, List<ServerPlayer> fighters, List<ServerPlayer> everyone) {
		idle(arena, s);
		if (s.broken || s.body.isRemoved()) return false;
		long now = arena.getGameTime();
		int wave = s.held() + 1;
		if (wave != s.wave) {
			s.wave = wave;
			// the kinds, the touched share and the strength of Wave Survival's waves 1, 3, 5 ...
			s.run.wave = 1 + (wave - 1) * Math.max(0, AuraConfig.CRYSTAL_STRENGTH_PER_WAVE);
			if (wave == 1) ArenaBuilder.setGates(arena, false);
			else announce(arena, s, everyone);
		}
		s.t++;
		s.mobs.removeIf(m -> m.isRemoved() || !m.isAlive());
		s.hunters.retainAll(s.mobs);
		int players = Math.max(1, everyone.size());
		if (--s.untilNext <= 0 && s.mobs.size() < cap(wave, players)) {
			s.untilNext = gap(wave, players);
			spawn(arena, s);
		}
		if (now % 10 == 0) for (Mob m : s.mobs) steer(arena, s, m, fighters);
		if (now % 8 == 0) {
			for (int i = 0; i < 4; i++) {
				Vec3 g = Waves.gate(i);
				AuraFx.ring(arena, g.x, g.y + 0.1, g.z, 1.4, AuraFx.dust(0xFFC83D, 1.2f), 12);
			}
		}
		int quarter = (int) Math.ceil(s.share() * 4);
		if (quarter < s.warned) {
			for (ServerPlayer p : everyone) {
				p.displayClientMessage(Component.literal("❖ The crystal is down to " + Math.round(s.share() * 100) + "%!").withStyle(quarter <= 1 ? ChatFormatting.RED : ChatFormatting.YELLOW, ChatFormatting.BOLD), true);
				AuraFx.sound(arena, p, AuraSounds.AMETHYST_CLUSTER_BREAK.value(), 1.2f, 0.6f);
			}
		}
		// a healed crystal warns again on its way down
		s.warned = quarter;
		return true;
	}

	/** A new wave: one line above the hotbar; a stage banked: a title, and some of the crystal's health back. */
	private static void announce(ServerLevel arena, State s, List<ServerPlayer> everyone) {
		boolean stage = s.held() % Math.max(1, AuraConfig.CRYSTAL_STAGE_WAVES) == 0;
		if (stage) {
			Vec3 c = middle();
			s.body.heal((float) (s.body.getMaxHealth() * Math.max(0, AuraConfig.CRYSTAL_STAGE_HEAL)));
			AuraFx.burst(arena, c.x, c.y + 1.7, c.z, ParticleTypes.END_ROD, 30, 0.6, 0.15);
			arena.playSound(null, c.x, c.y, c.z, AuraSounds.AMETHYST_BLOCK_RESONATE.value(), net.minecraft.sounds.SoundSource.PLAYERS, 2f, 1.2f);
		}
		for (ServerPlayer p : everyone) {
			if (stage) ArenaFx.title(p, Component.literal(s.held() + " waves held").withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD),
					Component.literal(s.aura() + " Aura banked").withStyle(ChatFormatting.YELLOW));
			else p.displayClientMessage(Component.literal("Wave " + s.wave).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD), true);
			if (stage && s.stages() == 1 && s.aura() > 0) p.sendSystemMessage(Component.literal("❖ Banked Aura is yours when the crystal falls, or when you go: /aura leave").withStyle(ChatFormatting.AQUA));
			AuraFx.sound(arena, p, AuraSounds.BELL_BLOCK.value(), 1f, stage ? 1.2f : 0.9f);
		}
	}

	private static void spawn(ServerLevel arena, State s) {
		List<Waves.Kind> open = new ArrayList<>();
		for (Waves.Kind k : Waves.KINDS) if (k.fromWave() <= s.run.wave) open.add(k);
		// cheap kinds more often: a zombie is three times as likely as a creeper
		double all = 0;
		for (Waves.Kind k : open) all += 1.0 / Math.max(1, k.cost());
		double roll = arena.getRandom().nextDouble() * all;
		Waves.Kind kind = open.get(0);
		for (Waves.Kind k : open) {
			roll -= 1.0 / Math.max(1, k.cost());
			if (roll <= 0) {
				kind = k;
				break;
			}
		}
		AuraType[] auras = AuraType.values();
		AuraType aura = arena.getRandom().nextDouble() < Waves.touchedShare(s.run.wave) ? auras[arena.getRandom().nextInt(auras.length)] : null;
		Mob m = Waves.spawn(arena, s.run, kind, aura, Waves.gate(arena.getRandom().nextInt(4)));
		if (m == null) return;
		take(s, m, arena.getRandom().nextDouble() < AuraConfig.CRYSTAL_HUNTER_SHARE);
		// a rider that came along (a spider's skeleton) is one of them too
		for (Entity e : m.getIndirectPassengers()) if (e instanceof Mob rider) {
			rider.addTag(Waves.TAG);
			rider.setPersistenceRequired();
			take(s, rider, false);
		}
	}

	private static void take(State s, Mob m, boolean hunter) {
		// it goes where it is sent (steer), not after the next golem or villager
		((MobAccessor) m).aurapoints$targets().removeAllGoals(g -> true);
		var sight = m.getAttribute(Attributes.FOLLOW_RANGE);
		if (sight != null) sight.setBaseValue(Math.max(64, sight.getBaseValue()));
		s.mobs.add(m);
		if (hunter) s.hunters.add(m);
	}

	private static void steer(ServerLevel arena, State s, Mob m, List<ServerPlayer> fighters) {
		// off the ring floor: back through a gate, as in Wave Survival
		double dx = m.getX() - 0.5, dz = m.getZ() - Arena.RING_Z - 0.5;
		if (dx * dx + dz * dz > (Arena.RING_R - 0.5) * (Arena.RING_R - 0.5) || m.getY() < Arena.RING_FLOOR - 1 || m.getY() > Arena.FLOOR + 3) {
			Vec3 g = Waves.gate(arena.getRandom().nextInt(4));
			m.teleportTo(g.x, g.y, g.z);
			m.setDeltaMovement(Vec3.ZERO);
		}
		if (Warden.taunted(m)) return;
		LivingEntity by = m.getLastHurtByMob();
		LivingEntity want = s.body;
		if (by instanceof ServerPlayer p && fighters.contains(p) && m.tickCount - m.getLastHurtByMobTimestamp() < Math.max(0, AuraConfig.CRYSTAL_ANGER_TICKS)) want = p;
		else if (s.hunters.contains(m)) {
			double best = Double.MAX_VALUE;
			for (ServerPlayer p : fighters) {
				double d = p.distanceToSqr(m);
				if (d >= best) continue;
				best = d;
				want = p;
			}
		}
		if (m.getTarget() != want) m.setTarget(want);
	}

	/** Over: crystal, bar and mobs go. */
	static void end(ServerLevel arena, State s) {
		if (live == s) live = null;
		s.bar.removeAllPlayers();
		Vec3 c = middle();
		if (arena != null) {
			if (s.broken) {
				AuraFx.burst(arena, c.x, c.y + 1.7, c.z, ParticleTypes.END_ROD, 60, 0.5, 0.4);
				AuraFx.burst(arena, c.x, c.y + 1.7, c.z, AuraFx.dust(RGB, 2f), 60, 0.9, 0);
				arena.playSound(null, c.x, c.y, c.z, AuraSounds.AMETHYST_BLOCK_BREAK.value(), net.minecraft.sounds.SoundSource.PLAYERS, 3f, 0.5f);
				arena.playSound(null, c.x, c.y, c.z, AuraSounds.GLASS_BREAK.value(), net.minecraft.sounds.SoundSource.PLAYERS, 3f, 0.6f);
			}
			Waves.cleanup(arena, s.run);
		}
		for (Mob m : s.mobs) m.discard();
		s.mobs.clear();
		s.hunters.clear();
		s.body.discard();
		s.look.discard();
	}

	static void clearAll() {
		if (live != null) end(null, live);
	}

	// ---- asked by the damage, target and entity hooks

	/** The crystal's body: no ability, minion or aim may pick it. */
	public static boolean is(Entity e) {
		return live != null && e == live.body;
	}

	/** Left over from a game that never ended (a crash): not let back into the world. */
	public static boolean isLeftover(Entity e) {
		return e.getTags().contains(TAG);
	}

	/** Only the mobs that came for it can hurt the crystal. */
	public static boolean blocksDamage(LivingEntity victim, DamageSource source) {
		return is(victim) && !(source.getEntity() instanceof Mob m && Waves.isWaveMob(m));
	}

	/** Every hit that lands on it, as the last word on the damage. True = it would have killed: the crystal is broken (set the damage to 0). */
	public static boolean onHit(LivingEntity victim, float damage) {
		if (damage <= 0 || !is(victim)) return false;
		State s = live;
		ServerLevel arena = (ServerLevel) victim.level();
		Vec3 c = victim.position();
		s.hurtAt = arena.getGameTime();
		AuraFx.particles(arena, AuraFx.dust(HURT_RGB, 1.4f), c.x, c.y + 1.7, c.z, 10, 0.5, 0.6, 0.5, 0);
		arena.playSound(null, c.x, c.y, c.z, AuraSounds.AMETHYST_CLUSTER_HIT.value(), net.minecraft.sounds.SoundSource.PLAYERS, 1.2f, 0.7f);
		if (damage < victim.getHealth()) return false;
		s.broken = true;
		return true;
	}

	// ---- dev test hooks (ArenaDevTest)

	static Map<String, Object> dev() {
		Map<String, Object> m = new HashMap<>();
		if (live == null) return m;
		int onCrystal = 0, onPlayers = 0;
		for (Mob x : live.mobs) {
			if (x.getTarget() == live.body) onCrystal++;
			else if (x.getTarget() instanceof ServerPlayer) onPlayers++;
		}
		m.put("health", live.body.getHealth());
		m.put("max", live.body.getMaxHealth());
		m.put("wave", live.wave);
		m.put("aura", live.aura());
		m.put("mobs", live.mobs.size());
		m.put("onCrystal", onCrystal);
		m.put("onPlayers", onPlayers);
		return m;
	}

	static LivingEntity devBody() {
		return live == null ? null : live.body;
	}

	static List<Mob> devMobs() {
		return live == null ? List.of() : new ArrayList<>(live.mobs);
	}

	/** Jumps to one second before wave {@code n} is held. */
	static void devWave(int n) {
		if (live != null) live.t = n * waveTicks() - 20;
	}
}
