package com.toast.aurapoints.ability;

import com.toast.aurapoints.AuraPoints;
import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.network.FxPacket;
import com.toast.aurapoints.network.NetworkHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Avalanche, the Skater's Ultimate (Frost branch). A wall of snow breaks loose behind the skater, who rides its front and steers
 * it by looking. While they ride, the wave is wherever they are (their own client moves them: client/SkateDrive; everybody draws
 * the snow round them: client/SkateWave). Jumping off lets it roll straight on alone. Enemies are hit, carried along and buried
 * where it comes to rest; bosses only take the damage. No block is placed or broken.
 */
public final class Avalanche {

	private Avalanche() {
	}

	private static final ResourceLocation CLIMB = ResourceLocation.fromNamespaceAndPath("aurapoints", "frost_skater_avalanche");
	private static final ResourceLocation BURIED = ResourceLocation.fromNamespaceAndPath("aurapoints", "frost_skater_buried");
	/** Ticks until the snow has caught up with the skater, and how far it reaches in front of and behind them. */
	public static final int BREAK_LOOSE = 16;
	private static final double AHEAD = 1.8, HORNS = 2.4, BEHIND = 6;

	private static final class Caught {
		final LivingEntity e;
		/** Where in the snow: to the side, how far back; its own beat of tumbling. */
		double side, back;
		int since, away;

		Caught(LivingEntity e, double side, double back) {
			this.e = e;
			this.side = side;
			this.back = back;
		}
	}

	private static final class Wave {
		final ServerLevel level;
		final Map<UUID, Caught> caught = new HashMap<>();
		final Map<UUID, Integer> hurt = new HashMap<>();
		Vec3 at;
		float yaw;
		boolean ridden = true;
		int age, slow, end = AuraConfig.FROST_SKATER_ULT_TICKS;

		Wave(ServerLevel level, Vec3 at, float yaw) {
			this.level = level;
			this.at = at;
			this.yaw = yaw;
		}

		Vec3 fwd() {
			return new Vec3(-Mth.sin(yaw * Mth.DEG_TO_RAD), 0, Mth.cos(yaw * Mth.DEG_TO_RAD));
		}
	}

	private static final Map<UUID, Wave> WAVES = new HashMap<>();

	public static boolean riding(ServerPlayer p) {
		Wave w = WAVES.get(p.getUUID());
		return w != null && w.ridden;
	}

	private static void sound(ServerLevel level, Vec3 at, SoundEvent sound, float volume, float pitch) {
		level.playSound(null, at.x, at.y, at.z, sound, SoundSource.PLAYERS, volume, pitch);
	}

	private static void tell(ServerPlayer p, String text) {
		NetworkHandler.sendFxTracking(p, FxPacket.SKATE, p.getId(), text);
	}

	private static double speed() {
		return AuraConfig.FROST_SKATER_ULT_SPEED / 20;
	}

	/** The Ultimate key. */
	static boolean start(ServerPlayer p, long now) {
		if (WAVES.containsKey(p.getUUID())) return false;
		if (!Skater.skating(p) && !Skater.putOn(p)) {
			p.displayClientMessage(Component.literal("You can't skate here.").withStyle(ChatFormatting.GRAY), true);
			return false;
		}
		Wave w = new Wave(p.serverLevel(), p.position(), p.getYRot());
		WAVES.put(p.getUUID(), w);
		climb(p, true);
		tell(p, String.format(Locale.ROOT, "wave,ride,%.3f,%.3f,%.3f,%.3f,%d", speed(), AuraConfig.FROST_SKATER_ULT_TURN, AuraConfig.FROST_SKATER_ULT_WIDTH / 2, AuraConfig.FROST_SKATER_ULT_HEIGHT, AuraConfig.FROST_SKATER_ULT_TICKS));
		AuraFx.telegraph(p, AuraType.FROST.rgb, 4);
		NetworkHandler.sendTitle(p, Component.empty(), Component.literal("✦ Avalanche ✦").withStyle(s -> s.withColor(AuraType.FROST.rgb).withBold(true)), 3, 26, 8);
		// its roar is a loop on the clients (client/SkateSounds)
		Skater.say(p, AuraSounds.SKATE_AVALANCHE_BREAK, 2.5);
		AuraAbilities.markUsed(p, Ability.AVALANCHE, now);
		return true;
	}

	/** On the wave the skates climb over small walls, and no blow throws them off it (a stun does). */
	private static void climb(ServerPlayer p, boolean on) {
		var step = p.getAttribute(Attributes.STEP_HEIGHT);
		if (step == null) return;
		step.removeModifier(CLIMB);
		var firm = p.getAttribute(Attributes.KNOCKBACK_RESISTANCE);
		if (firm != null) firm.removeModifier(CLIMB);
		if (on && firm != null) firm.addTransientModifier(new AttributeModifier(CLIMB, 1, AttributeModifier.Operation.ADD_VALUE));
		if (on) step.addTransientModifier(new AttributeModifier(CLIMB, AuraConfig.FROST_SKATER_ULT_CLIMB, AttributeModifier.Operation.ADD_VALUE));
	}

	/** They jumped off (their client says so), were knocked off or took their skates off: it rolls on alone, straight. */
	public static void leave(ServerPlayer p) {
		Wave w = WAVES.get(p.getUUID());
		if (w == null || !w.ridden) return;
		w.ridden = false;
		climb(p, false);
		w.end = Math.min(w.end, w.age + AuraConfig.FROST_SKATER_ULT_LOOSE_TICKS);
		tell(p, String.format(Locale.ROOT, "wave,loose,%.3f,%.3f,%.3f,%.2f,%.3f", w.at.x, w.at.y, w.at.z, w.yaw, speed()));
	}

	/** One tick; true = it has come to rest. */
	private static boolean tick(ServerPlayer p, Wave w) {
		w.age++;
		Vec3 before = w.at;
		if (w.ridden) {
			if (!p.isAlive() || p.serverLevel() != w.level || !Skater.skating(p)) leave(p);
			else {
				Vec3 moved = p.position().subtract(w.at);
				if (moved.horizontalDistanceSqr() > 0.01 && moved.horizontalDistanceSqr() < 16) w.yaw = (float) (Mth.atan2(moved.z, moved.x) * Mth.RAD_TO_DEG) - 90;
				w.at = p.position();
				p.resetFallDistance();
				// up against something too high to roll over
				w.slow = w.age > BREAK_LOOSE + 10 && moved.horizontalDistance() < speed() * 0.25 ? w.slow + 1 : 0;
				if (w.slow > 7) w.end = w.age;
			}
		}
		if (!w.ridden) {
			Vec3 next = w.at.add(w.fwd().scale(speed()));
			double y = floor(w.level, next, w.at.y);
			if (Double.isNaN(y)) w.end = Math.min(w.end, w.age);
			else w.at = new Vec3(next.x, y, next.z);
		}
		if (w.age >= BREAK_LOOSE - 4) sweep(p, w, before);
		return w.age >= w.end;
	}

	/** The ground the loose snow rolls on: up to its climb higher, or 6 lower; NaN = a wall or a cliff. */
	private static double floor(ServerLevel level, Vec3 at, double near) {
		int up = (int) Math.ceil(AuraConfig.FROST_SKATER_ULT_CLIMB + 1);
		double y = RootCanvas.surfaceY(level, new Vec3(at.x, near + 0.1, at.z), up, 6);
		return !Double.isNaN(y) && y - near > up ? Double.NaN : y;
	}

	private static void sweep(ServerPlayer p, Wave w, Vec3 before) {
		Vec3 fwd = w.fwd(), right = new Vec3(-fwd.z, 0, fwd.x);
		double half = AuraConfig.FROST_SKATER_ULT_WIDTH / 2, high = AuraConfig.FROST_SKATER_ULT_HEIGHT;
		AABB area = new AABB(w.at, before).inflate(half + BEHIND, high + 1, half + BEHIND);
		for (LivingEntity e : w.level.getEntitiesOfClass(LivingEntity.class, area, e -> Handhelds.enemy(p, e))) {
			Caught c = w.caught.get(e.getUUID());
			Vec3 l = e.position().subtract(w.at);
			double x = l.dot(right), z = l.dot(fwd), r = e.getBbWidth() / 2;
			if (c == null) {
				// the ends of the wave run ahead of its middle
				double front = AHEAD + HORNS * (x / half) * (x / half);
				if (Math.abs(x) > half + r || z > front + r || z < -BEHIND || l.y > high || l.y + e.getBbHeight() < -1.5) continue;
				boolean first = !w.hurt.containsKey(e.getUUID());
				if (first || w.age - w.hurt.get(e.getUUID()) >= 20) {
					w.hurt.put(e.getUUID(), w.age);
					HitOrigin.mark(e, w.at);
					Handhelds.hurt(p, e, first ? AuraConfig.FROST_SKATER_ULT_HIT_DAMAGE : AuraConfig.FROST_SKATER_ULT_DRAG_DAMAGE);
					if (first) sound(w.level, e.position(), AuraSounds.SKATE_AVALANCHE_HIT.value(), 1.2f, 0.95f + 0.1f * w.level.random.nextFloat());
				}
				// too big to carry
				if (!e.isAlive() || TimeScale.isBoss(e) || e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) >= 1) continue;
				e.stopRiding();
				w.caught.put(e.getUUID(), new Caught(e, beside(x, half), -0.4 - e.getRandom().nextDouble() * 1.6));
			}
		}
		for (Iterator<Caught> it = w.caught.values().iterator(); it.hasNext(); ) {
			Caught c = it.next();
			LivingEntity e = c.e;
			// tumbling in the face of the wave
			double beat = (w.age + e.getId() * 7) * 0.35;
			Vec3 to = w.at.add(right.scale(c.side)).add(fwd.scale(c.back + 0.5 * Math.sin(beat))).add(0, 0.7 + 0.55 * Math.cos(beat), 0);
			Vec3 way = to.subtract(e.position());
			c.away = way.lengthSqr() > 30 ? c.away + 1 : 0;
			if (!e.isAlive() || e.level() != w.level || e.isSpectator() || c.away > 5 || !Handhelds.enemy(p, e)) {
				it.remove();
				continue;
			}
			// with the wave's own speed on top, or they would always trail a tick behind
			Vec3 go = way.scale(0.5).add(fwd.scale(speed() * 0.9));
			if (go.lengthSqr() > 4) go = go.normalize().scale(2);
			e.setDeltaMovement(go);
			e.hurtMarked = true;
			e.resetFallDistance();
			if (e instanceof Mob mob) mob.setTarget(null);
			e.setTicksFrozen(Math.max(e.getTicksFrozen(), Math.min(100, e.getTicksRequiredToFreeze() - 1)));
			if (++c.since % 20 == 0) {
				HitOrigin.mark(e, w.at);
				Handhelds.hurt(p, e, AuraConfig.FROST_SKATER_ULT_DRAG_DAMAGE);
			}
		}
	}

	/** Where in the snow they are carried: not right behind the skater, they would push and hide each other. */
	private static double beside(double x, double half) {
		return (x < 0 ? -1 : 1) * Mth.clamp(Math.abs(x), 1.5, Math.max(1.5, half - 0.8));
	}

	/** It comes to rest: the skater is thrown on ahead, whoever was in it lies buried. */
	private static void rest(ServerPlayer p, Wave w) {
		Vec3 fwd = w.fwd(), right = new Vec3(-fwd.z, 0, fwd.x);
		if (p != null) {
			tell(p, "wave,end," + (w.ridden ? 1 : 0));
			if (w.ridden) {
				climb(p, false);
				// straight on into a Skate Slash
				AuraAbilities.startCooldown(p, Ability.SKATE_SLASH, 1, p.getServer().getTickCount());
			}
		}
		double half = AuraConfig.FROST_SKATER_ULT_WIDTH / 2;
		for (Caught c : w.caught.values()) {
			if (!c.e.isAlive() || c.e.level() != w.level) continue;
			if (p != null) {
				HitOrigin.mark(c.e, w.at);
				c.e.invulnerableTime = 0;
				Handhelds.hurt(p, c.e, AuraConfig.FROST_SKATER_ULT_BURY_DAMAGE);
			}
			if (c.e.isAlive()) bury(c.e, w.level.getServer().getTickCount());
		}
		BlockState snow = Blocks.SNOW_BLOCK.defaultBlockState();
		for (int i = -3; i <= 3; i++) {
			Vec3 at = w.at.add(right.scale(half * i / 3)).add(fwd.scale(0.5));
			AuraFx.particles(w.level, new BlockParticleOption(ParticleTypes.BLOCK, snow), at.x, at.y + 1, at.z, 26, 0.8, 0.8, 0.8, 0.25);
			AuraFx.particles(w.level, ParticleTypes.SNOWFLAKE, at.x, at.y + 1.2, at.z, 14, 0.9, 0.8, 0.9, 0.12);
			AuraFx.particles(w.level, ParticleTypes.CLOUD, at.x, at.y + 0.6, at.z, 5, 0.8, 0.4, 0.8, 0.06);
		}
		sound(w.level, w.at, AuraSounds.SKATE_AVALANCHE_REST.value(), 2.5f, 1.0f);
		if (p != null && !w.caught.isEmpty()) ImpactFeel.frame(p, w.at.add(0, 1.5, 0), half + 2, AuraType.FROST.rgb, 120);
	}

	// ---------------------------------------------------------------
	// Buried
	// ---------------------------------------------------------------

	private static final class Heap {
		final LivingEntity e;
		final RootCanvas canvas;
		final Vec3 at;
		final long until;
		int struggled, age, keys;
		float health;

		Heap(LivingEntity e, RootCanvas canvas, long until) {
			this.e = e;
			this.canvas = canvas;
			this.at = e.position();
			this.until = until;
			this.health = e.getHealth();
		}
	}

	private static final Map<UUID, Heap> HEAPS = new HashMap<>();

	public static boolean buried(LivingEntity e) {
		return HEAPS.containsKey(e.getUUID());
	}

	private static void bury(LivingEntity e, long now) {
		if (HEAPS.containsKey(e.getUUID())) return;
		ServerLevel level = (ServerLevel) e.level();
		double y = RootCanvas.surfaceY(level, e.position(), 1, 4);
		if (!Double.isNaN(y)) {
			if (e instanceof ServerPlayer v) v.connection.teleport(e.getX(), y, e.getZ(), e.getYRot(), e.getXRot());
			else e.teleportTo(e.getX(), y, e.getZ());
		}
		e.setDeltaMovement(Vec3.ZERO);
		e.hurtMarked = true;
		int ticks = e instanceof ServerPlayer ? AuraConfig.FROST_SKATER_ULT_BURY_PLAYER_TICKS : AuraConfig.FROST_SKATER_ULT_BURY_TICKS;
		if (ticks <= 0) return;
		RootCanvas canvas = new RootCanvas(level, BlockPos.containing(e.position()).above(1));
		Heap h = new Heap(e, canvas, now + ticks);
		HEAPS.put(e.getUUID(), h);
		hold(e, true);
		float w = Math.max(0.6f, e.getBbWidth()), high = e.getBbHeight();
		var random = level.random;
		// a big lump up to the shoulders, smaller ones leaning on it all round
		for (int i = 0; i < 8; i++) {
			double a = i * 0.9 + random.nextDouble() * 0.4, out = i == 0 ? 0 : w * 1.05;
			float size = i == 0 ? w * 1.9f : w * (0.95f + random.nextFloat() * 0.5f), tall = i == 0 ? high * 0.72f : high * (0.28f + random.nextFloat() * 0.28f);
			Vec3 c = h.at.add(Math.cos(a) * out, tall / 2 - 0.05, Math.sin(a) * out);
			var d = canvas.piece((i % 3 == 2 ? Blocks.POWDER_SNOW : Blocks.SNOW_BLOCK).defaultBlockState(), h.at);
			Quaternionf rot = new Quaternionf().rotateY(random.nextFloat() * 3).rotateX((random.nextFloat() - 0.5f) * 0.25f);
			RootCanvas.cube(d, new Vec3(c.x, h.at.y, c.z), rot, new Vector3f(size, 0.05f, size), 0);
			AuraFx.later(level.getServer(), 1, () -> {
				if (!d.isRemoved()) RootCanvas.cube(d, c, rot, new Vector3f(size, tall, size), 3);
			});
		}
		if (e instanceof ServerPlayer v) v.displayClientMessage(Component.literal("Buried! Mash your movement keys to dig yourself out.").withStyle(ChatFormatting.WHITE), true);
	}

	/** Stuck: no step and no jump. */
	private static void hold(LivingEntity e, boolean on) {
		for (var kind : List.of(Attributes.MOVEMENT_SPEED, Attributes.JUMP_STRENGTH)) {
			var a = e.getAttribute(kind);
			if (a == null) continue;
			a.removeModifier(BURIED);
			if (on) a.addTransientModifier(new AttributeModifier(BURIED, -1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
	}

	/** The movement keys a player holds changed: one more push against the snow. */
	public static void keys(ServerPlayer p, int mask) {
		Heap h = HEAPS.isEmpty() ? null : HEAPS.get(p.getUUID());
		if (h == null || mask == h.keys) return;
		// only pressing counts, not letting go
		if ((mask & ~h.keys) != 0) {
			h.struggled++;
			AuraFx.particles(p.serverLevel(), new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState()), h.at.x, h.at.y + 1, h.at.z, 8, 0.4, 0.3, 0.4, 0.1);
			sound(p.serverLevel(), h.at, AuraSounds.SKATE_DIG.value(), 1.0f, 0.95f + 0.1f * p.getRandom().nextFloat());
		}
		h.keys = mask;
	}

	private static boolean tickHeap(Heap h, long now) {
		LivingEntity e = h.e;
		h.age++;
		if (!e.isAlive() || e.level() != h.canvas.level || now >= h.until || h.struggled >= AuraConfig.FROST_SKATER_ULT_STRUGGLE || e.distanceToSqr(h.at) > 4) return true;
		// a hit knocks the snow off
		if (h.age > 3 && e.getHealth() < h.health - 0.01f) return true;
		h.health = e.getHealth();
		if (e instanceof Mob mob) {
			mob.setTarget(null);
			// the others must not shove them out of their snow
			if (e.position().subtract(h.at).horizontalDistanceSqr() > 0.0025) e.setPos(h.at.x, e.getY(), h.at.z);
			e.setDeltaMovement(0, Math.min(0, e.getDeltaMovement().y), 0);
		}
		e.setTicksFrozen(Math.max(e.getTicksFrozen(), Math.min(60, e.getTicksRequiredToFreeze() - 1)));
		return false;
	}

	private static void digOut(Heap h) {
		h.canvas.discardAll();
		hold(h.e, false);
		AuraFx.particles(h.canvas.level, new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SNOW_BLOCK.defaultBlockState()), h.at.x, h.at.y + 0.7, h.at.z, 40, 0.5, 0.5, 0.5, 0.2);
		sound(h.canvas.level, h.at, AuraSounds.SKATE_DIG_OUT.value(), 1.2f, 1.0f);
	}

	// ---------------------------------------------------------------
	// Life
	// ---------------------------------------------------------------

	public static void tickAll(MinecraftServer server) {
		for (Iterator<Map.Entry<UUID, Wave>> it = WAVES.entrySet().iterator(); it.hasNext(); ) {
			var entry = it.next();
			ServerPlayer p = Handhelds.player(server, entry.getKey());
			boolean over = true;
			try {
				over = p == null || tick(p, entry.getValue());
			} catch (Exception ex) {
				AuraPoints.LOGGER.error("Avalanche failed", ex);
			}
			if (!over) continue;
			it.remove();
			rest(p, entry.getValue());
		}
		if (HEAPS.isEmpty()) return;
		long now = server.getTickCount();
		for (Iterator<Heap> it = HEAPS.values().iterator(); it.hasNext(); ) {
			Heap h = it.next();
			if (!tickHeap(h, now)) continue;
			it.remove();
			digOut(h);
		}
	}

	public static void forget(ServerPlayer p) {
		Wave w = WAVES.remove(p.getUUID());
		if (w != null) {
			climb(p, false);
			rest(null, w);
		}
		Heap h = HEAPS.remove(p.getUUID());
		if (h != null) digOut(h);
	}

	public static void clearAll() {
		WAVES.clear();
		List<Heap> heaps = new ArrayList<>(HEAPS.values());
		HEAPS.clear();
		for (Heap h : heaps) {
			hold(h.e, false);
			h.canvas.discardAll();
		}
	}

	/** DEV: buried on the spot. */
	public static void devBury(LivingEntity e) {
		bury(e, e.getServer().getTickCount());
	}

	/** DEV: how many it carries, how many lie buried. */
	public static String devState(ServerPlayer p) {
		Wave w = WAVES.get(p.getUUID());
		return (w == null ? "no wave" : (w.ridden ? "ridden" : "loose") + " age " + w.age + " carries " + w.caught.size()) + ", buried " + HEAPS.size() + (HEAPS.isEmpty() ? "" : " under " + HEAPS.values().stream().mapToLong(h -> h.canvas.pieces.stream().filter(d -> !d.isRemoved()).count()).sum() + " lumps");
	}
}
