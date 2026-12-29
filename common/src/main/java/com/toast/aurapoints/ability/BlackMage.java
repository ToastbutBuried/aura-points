package com.toast.aurapoints.ability;

import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.data.AuraPlayerData;
import com.toast.aurapoints.network.BendingAnimPacket;
import com.toast.aurapoints.network.FxPacket;
import com.toast.aurapoints.network.NetworkHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.EvokerFangs;
import net.minecraft.world.entity.projectile.ShulkerBullet;
import net.minecraft.world.entity.projectile.windcharge.WindCharge;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The Mage's Black Mage branch (5.81.0): forbidden magic. Every spell breaks a rule of the game and feeds Corruption;
 * mana like the rest of the Mage ({@link Mage} holds the pool and the shared bolt machinery). Staff look 5.
 * <ul>
 * <li>Hex Bolt (staff right-click, Mage's Bolt): tap = a bolt that stops healing; hold = Drain Life (a channel).</li>
 * <li>No-clip (key 1): tap = Phase through a wall; hold = Ghost (no collision, slow flight; mixin/PlayerMixin + GhostState).</li>
 * <li>Cheat Death (key 2): tap = arm a window in which a killing blow misses; hold = Swap places with your target.</li>
 * <li>Theft (key 3): steal the target's last ability (a mob: its attack), then cast it once (a borrowed cast:
 * {@link AuraPlayerData#borrowed}, no cooldown or stats for the thief).</li>
 * <li>Forbidden Rite (Ultimate): half your health for free spells, Corruption twice as fast.</li>
 * <li>Corruption (passive): a meter; full = a random curse.</li>
 * </ul>
 */
public final class BlackMage {

	private BlackMage() {
	}

	public static final int HEX = 0x8E3BD9, VOID = 0x1E0B2B, BILE = 0x8FD14F, BLOOD = 0x7A0E1A, PALE = 0xD9C7F0;

	public static final ResourceKey<DamageType> RITE_DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath("aurapoints", "forbidden_rite"));
	public static final ResourceKey<DamageType> CORRUPTION_DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath("aurapoints", "corruption"));

	/** Dev test: fake players aren't in the player list, so lookups check here first (BlackMageDevTest). */
	public static final Map<UUID, ServerPlayer> TEST_PLAYERS = new HashMap<>();

	static ServerPlayer online(MinecraftServer server, UUID id) {
		ServerPlayer t = TEST_PLAYERS.isEmpty() ? null : TEST_PLAYERS.get(id);
		return t != null ? t : server.getPlayerList().getPlayer(id);
	}

	/** Teleports a player within its level (dev-test fake players ignore connection.teleport: they are placed directly). */
	private static void move(ServerPlayer p, ServerLevel level, double x, double y, double z, float yaw, float pitch) {
		p.teleportTo(level, x, y, z, yaw, pitch);
		if (!TEST_PLAYERS.isEmpty() && TEST_PLAYERS.containsKey(p.getUUID())) p.moveTo(x, y, z, yaw, pitch);
	}

	private static void sound(ServerLevel level, Vec3 at, Holder<SoundEvent> sound, float volume, float pitch) {
		level.playSound(null, at.x, at.y, at.z, sound, SoundSource.PLAYERS, volume, pitch);
	}

	static boolean isBlack(ServerPlayer p) {
		return p.getServer() != null && Branch.is(p, Branch.BLACK_MAGE) && Mage.data(p).aura == AuraType.MAGE;
	}

	private static long now(MinecraftServer server) {
		return server == null ? 0 : server.getTickCount();
	}

	private static boolean canAfford(ServerPlayer p, double need) {
		if (Mage.free(p) || Mage.mana(p) + 1.0e-6 >= need) return true;
		p.displayClientMessage(Component.literal(String.format(Locale.ROOT, "Not enough mana: %d / %d", (int) Math.floor(Mage.mana(p)), (int) Math.ceil(need)))
				.withStyle(ChatFormatting.BLUE), true);
		return false;
	}

	private static void say(ServerPlayer p, String text, ChatFormatting color) {
		p.displayClientMessage(Component.literal(text).withStyle(color), true);
	}

	private static DamageSource source(LivingEntity e, ResourceKey<DamageType> type) {
		Holder<DamageType> holder = e.level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(type);
		return new DamageSource(holder);
	}

	// ---------------------------------------------------------------
	// Corruption (passive) and its curses
	// ---------------------------------------------------------------

	/** player -> {value 0..MAX, the tick of the last forbidden spell}. Not saved. */
	private static final Map<UUID, double[]> CORRUPT = new HashMap<>();
	private static final Map<UUID, Integer> CORRUPT_SENT = new HashMap<>();
	/** player -> until (tick): Recoil (the next damaging spell turns on you), Blackout (no spells). */
	private static final Map<UUID, Long> RECOIL = new HashMap<>(), BLACKOUT = new HashMap<>();

	enum Curse {RECOIL, MANA_VOID, BLOOD_PRICE, BLACKOUT}

	/** A forbidden spell adds {@code amount} to the meter (twice as much in a Forbidden Rite); full = a curse. */
	static void corrupt(ServerPlayer p, double amount, long now) {
		if (amount <= 0 || AuraAbilities.cooldownsDisabled(p)) return;
		if (riteActive(p, now)) amount *= Math.max(0, AuraConfig.MAGE_BLACK_RITE_CORRUPTION_FACTOR);
		double max = Math.max(1, AuraConfig.MAGE_BLACK_CORRUPTION_MAX);
		double[] c = CORRUPT.computeIfAbsent(p.getUUID(), k -> new double[2]);
		c[0] = Math.min(max, c[0] + amount);
		c[1] = now;
		if (c[0] >= max) {
			c[0] = 0;
			curse(p, now);
		}
		sendCorruption(p, false);
	}

	public static double corruption(ServerPlayer p) {
		double[] c = CORRUPT.get(p.getUUID());
		return c == null ? 0 : c[0];
	}

	private static void sendCorruption(ServerPlayer p, boolean force) {
		int permille = (int) Math.round(Mth.clamp(corruption(p) / Math.max(1, AuraConfig.MAGE_BLACK_CORRUPTION_MAX), 0, 1) * 1000);
		Integer was = CORRUPT_SENT.get(p.getUUID());
		if (!force && was != null && Math.abs(was - permille) < 5 && !(permille == 0 && was != 0)) return;
		CORRUPT_SENT.put(p.getUUID(), permille);
		NetworkHandler.sendFx(p, FxPacket.BLACK, p.getId(), "corrupt," + permille);
	}

	/** A weighted random curse. Mana Void never during a Forbidden Rite (spells are free then, it would do nothing). */
	private static Curse pick(ServerPlayer p, long now) {
		int[] w = {Math.max(0, AuraConfig.MAGE_BLACK_CURSE_RECOIL_WEIGHT), riteActive(p, now) ? 0 : Math.max(0, AuraConfig.MAGE_BLACK_CURSE_MANA_VOID_WEIGHT),
				Math.max(0, AuraConfig.MAGE_BLACK_CURSE_BLOOD_PRICE_WEIGHT), Math.max(0, AuraConfig.MAGE_BLACK_CURSE_BLACKOUT_WEIGHT)};
		int sum = 0;
		for (int x : w) sum += x;
		if (sum <= 0) return null;
		int r = p.getRandom().nextInt(sum);
		for (int i = 0; i < w.length; i++) {
			if (r < w[i]) return Curse.values()[i];
			r -= w[i];
		}
		return null;
	}

	/** The meter ran full: one curse at random (devCurse forces one). */
	static void curse(ServerPlayer p, long now) {
		Curse c = devNextCurse != null ? devNextCurse : pick(p, now);
		devNextCurse = null;
		if (c == null) return;
		lastCurse.put(p.getUUID(), c);
		ServerLevel level = p.serverLevel();
		Vec3 at = AuraFx.chest(p);
		sound(level, at, AuraSounds.BLACK_CURSE, 1.0f, 1.0f);
		AuraFx.ring(level, p.getX(), p.getY() + 0.2, p.getZ(), 1.3, AuraFx.dust(HEX, 1.2f), 22);
		AuraFx.particles(level, ParticleTypes.SQUID_INK, at.x, at.y, at.z, 16, 0.4, 0.5, 0.4, 0.02);
		String name;
		switch (c) {
			case RECOIL -> {
				RECOIL.put(p.getUUID(), now + Math.max(1, AuraConfig.MAGE_BLACK_CURSE_RECOIL_TICKS));
				name = "recoil";
				say(p, "Cursed: your next spell turns on you", ChatFormatting.DARK_PURPLE);
			}
			case MANA_VOID -> {
				double m = Mage.mana(p);
				if (m > 0) Mage.drainFlat(p, m + 1);
				name = "void";
				say(p, "Cursed: your mana is gone", ChatFormatting.DARK_PURPLE);
			}
			case BLOOD_PRICE -> {
				selfHurt(p, AuraConfig.MAGE_BLACK_CURSE_BLOOD_PRICE_DAMAGE);
				name = "blood";
				say(p, "Cursed: the corruption takes its price", ChatFormatting.DARK_RED);
			}
			default -> {
				int t = Math.max(1, AuraConfig.MAGE_BLACK_CURSE_BLACKOUT_TICKS);
				BLACKOUT.put(p.getUUID(), now + t);
				p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, t + 20, 0, false, false, true));
				Mage.dropHeld(p);
				name = "blackout";
				say(p, "Cursed: the dark takes your spells", ChatFormatting.DARK_GRAY);
			}
		}
		NetworkHandler.sendFx(p, FxPacket.BLACK, p.getId(), "curse," + name);
		com.toast.aurapoints.AuraPoints.LOGGER.debug("[black] {} cursed: {}", p.getGameProfile().getName(), name);
	}

	/** Corruption damage on yourself: never kills unless MAGE_BLACK_CURSE_BLOOD_PRICE_LETHAL. */
	private static void selfHurt(ServerPlayer p, float amount) {
		if (amount <= 0 || !p.isAlive()) return;
		float take = AuraConfig.MAGE_BLACK_CURSE_BLOOD_PRICE_LETHAL ? amount : Math.min(amount, p.getHealth() + p.getAbsorptionAmount() - 1f);
		if (take <= 0) return;
		int inv = p.invulnerableTime;
		p.invulnerableTime = 0;
		p.hurt(source(p, CORRUPTION_DAMAGE), take);
		p.invulnerableTime = Math.max(p.invulnerableTime, inv);
		if (devFakeHurt) devSelfHurt += take;
	}

	/** Spell damage from a Black Mage: a pending Recoil turns it on the caster instead. */
	/** True if the spell went off on someone: it landed, or Recoil turned it on the caster. */
	static boolean strike(ServerPlayer p, LivingEntity target, float damage, long now) {
		Long r = RECOIL.get(p.getUUID());
		if (r != null) {
			RECOIL.remove(p.getUUID());
			if (now <= r) {
				Vec3 c = AuraFx.chest(p);
				AuraFx.line(p.serverLevel(), AuraFx.chest(target), c, AuraFx.dust(BILE, 0.8f), 10);
				selfHurt(p, damage);
				return true;
			}
		}
		return Mage.hit(p, target, damage);
	}

	private static boolean blackedOut(ServerPlayer p, long now) {
		Long until = BLACKOUT.get(p.getUUID());
		return until != null && now < until;
	}

	// ---------------------------------------------------------------
	// Hex Bolt (staff tap) and Drain Life (staff hold)
	// ---------------------------------------------------------------

	/** entity -> the tick its Hex ends. */
	private static final Map<UUID, Long> HEXED = new HashMap<>();

	/** A hexed creature heals nothing (from AuraPoints.onHeal). */
	public static boolean hexed(Entity e) {
		if (HEXED.isEmpty() || e.level().isClientSide || e.getServer() == null) return false;
		Long until = HEXED.get(e.getUUID());
		return until != null && e.getServer().getTickCount() < until;
	}

	static void hex(LivingEntity e, long now) {
		int t = e instanceof Player ? Incandescent.unbowed((net.minecraft.world.entity.LivingEntity) e, AuraConfig.MAGE_BLACK_HEX_PLAYER_TICKS) : AuraConfig.MAGE_BLACK_HEX_MOB_TICKS;
		if (t <= 0 || !e.isAlive()) return;
		HEXED.merge(e.getUUID(), now + t, Math::max);
		SpellMark.put(e, SpellMark.Kind.HEX, t);
	}

	static void fireBolt(ServerPlayer p, boolean charged, Vec3 tip, long now) {
		if (charged) {
			// the hold was Drain Life: the release ends it
			drainEnd(p);
			NetworkHandler.sendBendAnim(p, BendingAnimPacket.NONE);
			return;
		}
		ServerLevel level = p.serverLevel();
		double range = Math.max(4, AuraConfig.MAGE_BLACK_HEX_RANGE);
		LivingEntity target = Mage.lockOn(p, range);
		Vec3 end;
		if (target == null) {
			Vec3 eye = p.getEyePosition();
			end = level.clip(new ClipContext(eye, eye.add(p.getLookAngle().scale(range)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getLocation();
		} else {
			end = AuraFx.chest(target);
		}
		hexTrail(level, tip, end);
		sound(level, tip, AuraSounds.BLACK_HEX_BOLT, 0.9f, 1.0f);
		boolean landed = false;
		if (target != null) {
			landed = strike(p, target, AuraConfig.MAGE_BLACK_HEX_DAMAGE, now);
			hex(target, now);
			AuraFx.particles(level, ParticleTypes.WITCH, end.x, end.y, end.z, 10, 0.25, 0.3, 0.25, 0.02);
			sound(level, end, AuraSounds.BLACK_HEX_HIT, 1.0f, 1.0f);
		} else {
			AuraFx.particles(level, ParticleTypes.SMOKE, end.x, end.y, end.z, 6, 0.1, 0.1, 0.1, 0.01);
		}
		NetworkHandler.sendBendAnim(p, BendingAnimPacket.NONE);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_MAGE, 0);
		AuraAbilities.markUsed(p, Ability.HEX_BOLT, now);
		// Corruption only for a bolt that hit (Toast, 5.81.1): a miss or a hit eaten by hit immunity costs mana only
		if (landed && !WaveEcho.on()) corrupt(p, AuraConfig.MAGE_BLACK_CORRUPTION_HEX, now);
	}

	/** A dark, wavering bolt: violet core with sickly sparks. */
	private static void hexTrail(ServerLevel level, Vec3 from, Vec3 to) {
		Vec3 d = to.subtract(from);
		double len = d.length();
		if (len < 1.0e-3) return;
		int n = Math.max(4, (int) (len * 2.5));
		Vec3 side = d.cross(new Vec3(0, 1, 0));
		if (side.lengthSqr() < 1.0e-4) side = new Vec3(1, 0, 0);
		side = side.normalize();
		for (int i = 0; i <= n; i++) {
			double t = i / (double) n;
			Vec3 at = from.add(d.scale(t)).add(side.scale(Math.sin(t * Math.PI * 3) * 0.12));
			AuraFx.particles(level, AuraFx.dust(i % 3 == 0 ? BILE : HEX, 0.9f), at.x, at.y, at.z, 1, 0, 0, 0, 0);
		}
	}

	static void chargeFx(ServerLevel level, Vec3 tip, int t) {
		double a = t * 0.5;
		AuraFx.particles(level, AuraFx.dust(HEX, 0.6f), tip.x + Math.cos(a) * 0.22, tip.y, tip.z + Math.sin(a) * 0.22, 1, 0, 0, 0, 0);
	}

	private static final class Drain {
		LivingEntity target;
		int pulses;
	}

	private static final Map<UUID, Drain> DRAINS = new HashMap<>();

	/**
	 * Drain Life, one tick of the staff held past its hold time ({@code t} = ticks since). Returns false once it ends (no
	 * target, out of range or sight, out of mana, too long).
	 */
	static boolean drainTick(ServerPlayer p, int t, Vec3 tip, long now) {
		if (!isBlack(p) || blackedOut(p, now)) return false;
		ServerLevel level = p.serverLevel();
		double range = Math.max(2, AuraConfig.MAGE_BLACK_DRAIN_RANGE);
		Drain d = DRAINS.get(p.getUUID());
		if (d == null) {
			LivingEntity target = Mage.lockOn(p, range);
			if (target == null) {
				say(p, "Nothing to drain", ChatFormatting.GRAY);
				return false;
			}
			d = new Drain();
			d.target = target;
			DRAINS.put(p.getUUID(), d);
			NetworkHandler.sendBendAnim(p, BendingAnimPacket.WAND_RAISE);
			sound(level, tip, AuraSounds.BLACK_DRAIN_START, 1.0f, 1.0f);
		}
		LivingEntity e = d.target;
		if (!e.isAlive() || e.level() != level || e.distanceToSqr(p) > range * range
				|| level.clip(new ClipContext(p.getEyePosition(), AuraFx.chest(e), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getType() != HitResult.Type.MISS) {
			return false;
		}
		if (t > AuraAbilities.holdLimit(p, Math.max(1, AuraConfig.MAGE_BLACK_DRAIN_MAX_TICKS)) || !Mage.drain(p, Mage.price(p, Ability.HEX_BOLT, AuraConfig.MAGE_BLACK_DRAIN_MANA))) return false;
		SpellMark.put(e, SpellMark.Kind.DRAIN, 12);
		// the beam: motes flow from the victim to your crystal
		Vec3 from = AuraFx.chest(e);
		Vec3 span = tip.subtract(from);
		for (int i = 0; i < 6; i++) {
			double f = ((t * 0.12 + i / 6.0) % 1.0);
			Vec3 at = from.add(span.scale(f));
			AuraFx.particles(level, AuraFx.dust(i % 2 == 0 ? BLOOD : HEX, 0.9f), at.x, at.y, at.z, 1, 0.03, 0.03, 0.03, 0);
		}
		int pulse = Math.max(1, AuraConfig.MAGE_BLACK_DRAIN_PULSE_TICKS);
		if (t > 0 && t % pulse == 0) {
			float before = e.getHealth();
			strike(p, e, AuraConfig.MAGE_BLACK_DRAIN_DAMAGE, now);
			float took = Math.max(0, before - (e.isAlive() ? e.getHealth() : 0));
			if (took > 0 && AuraConfig.MAGE_BLACK_DRAIN_HEAL_FACTOR > 0) p.heal((float) (took * AuraConfig.MAGE_BLACK_DRAIN_HEAL_FACTOR));
			d.pulses++;
			AuraFx.particles(level, ParticleTypes.DAMAGE_INDICATOR, from.x, from.y, from.z, 2, 0.2, 0.2, 0.2, 0.05);
			sound(level, from, AuraSounds.BLACK_DRAIN_PULSE, 0.8f, 1.0f);
			corrupt(p, AuraConfig.MAGE_BLACK_CORRUPTION_DRAIN_PER_SECOND * pulse / 20.0, now);
		}
		return true;
	}

	static void drainEnd(ServerPlayer p) {
		Drain d = DRAINS.remove(p.getUUID());
		if (d != null) SpellMark.clear(d.target, SpellMark.Kind.DRAIN);
		if (d != null && d.pulses > 0 && p.getServer() != null) AuraAbilities.markUsed(p, Ability.HEX_BOLT, now(p.getServer()));
	}

	// ---------------------------------------------------------------
	// Keys: tap or hold, resolved like the Warden's
	// ---------------------------------------------------------------

	private static final class Charge {
		int t;
		/** Key 1 held: the running Ghost. */
		Ghost ghost;
		/** Held into a lockout or without mana: nothing happens on release. */
		boolean dead;
	}

	private static final Map<UUID, Charge> KEY1 = new HashMap<>(), KEY2 = new HashMap<>();

	// ---------------------------------------------------------------
	// No-clip (key 1): Phase (tap) / Ghost (hold)
	// ---------------------------------------------------------------

	private static final class Ghost {
		final Vec3 start;
		Vec3 lastValid;
		final ServerLevel level;
		final boolean hadMayfly, wasFlying;
		final float oldSpeed;
		int t;

		Ghost(ServerPlayer p) {
			this.start = p.position();
			this.lastValid = p.position();
			this.level = p.serverLevel();
			this.hadMayfly = p.getAbilities().mayfly;
			this.wasFlying = p.getAbilities().flying;
			this.oldSpeed = p.getAbilities().getFlyingSpeed();
		}
	}

	/** player -> the tick their next Ghost may start. */
	private static final Map<UUID, Long> GHOST_LOCKOUT = new HashMap<>();

	public static boolean ghosted(Entity e) {
		return e instanceof Player p && !p.level().isClientSide && GhostState.ghosted(p);
	}

	static boolean noClipPress(ServerPlayer p, long now) {
		if (KEY1.containsKey(p.getUUID()) || Mage.busy(p) || !isBlack(p)) return false;
		if (!Mage.castReady(p, now) || !canAfford(p, Mage.price(p, Ability.NO_CLIP, Math.min(AuraConfig.MAGE_BLACK_PHASE_COST, AuraConfig.MAGE_BLACK_GHOST_COST)))) return false;
		Mage.casted(p, now);
		KEY1.put(p.getUUID(), new Charge());
		return true;
	}

	public static void noClipRelease(ServerPlayer p, long now) {
		Charge c = KEY1.remove(p.getUUID());
		if (c == null) return;
		if (c.ghost != null) {
			endGhost(p, c.ghost, now);
		} else if (!c.dead && c.t < Math.max(1, AuraConfig.MAGE_BLACK_NOCLIP_HOLD_TICKS)) {
			phase(p, now);
		}
	}

	private static boolean tickKey1(ServerPlayer p, Charge c, long now) {
		if (!p.isAlive() || !isBlack(p)) {
			if (c.ghost != null) endGhost(p, c.ghost, now);
			return false;
		}
		c.t++;
		if (c.dead) return true;
		if (c.ghost == null) {
			if (c.t < Math.max(1, AuraConfig.MAGE_BLACK_NOCLIP_HOLD_TICKS)) return true;
			Long until = GHOST_LOCKOUT.get(p.getUUID());
			if (until != null && now < until) {
				c.dead = true;
				return true;
			}
			if (p.isSpectator() || !Mage.spend(p, Mage.price(p, Ability.NO_CLIP, AuraConfig.MAGE_BLACK_GHOST_COST))) {
				c.dead = true;
				return true;
			}
			c.ghost = startGhost(p);
			AuraAbilities.markUsed(p, Ability.NO_CLIP, now);
			return true;
		}
		Ghost g = c.ghost;
		g.t++;
		int max = AuraAbilities.holdLimit(p, Math.max(1, AuraConfig.MAGE_BLACK_GHOST_MAX_TICKS));
		double f = Mth.clamp((double) g.t / Math.max(1, AuraConfig.MAGE_BLACK_GHOST_MAX_TICKS), 0, 1);
		double drain = Mth.lerp(f, AuraConfig.MAGE_BLACK_GHOST_DRAIN_START, AuraConfig.MAGE_BLACK_GHOST_DRAIN_END);
		if (g.t > max || p.level() != g.level || !Mage.drain(p, Mage.price(p, Ability.NO_CLIP, drain))) {
			endGhost(p, g, now);
			return false;
		}
		tickGhost(p, g, now);
		return true;
	}

	/** Phase: through the wall ahead to the first free spot behind it. False (and nothing paid) if there is none. */
	static boolean phase(ServerPlayer p, long now) {
		ServerLevel level = p.serverLevel();
		Vec3 dir;
		if (Math.abs(p.getXRot()) > 50) {
			dir = p.getLookAngle();
		} else {
			double yaw = p.getYRot() * Mth.DEG_TO_RAD;
			dir = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
		}
		Vec3 to = phaseSpot(p, p.position(), dir);
		if (to == null) return false;
		if (!Mage.spend(p, Mage.price(p, Ability.NO_CLIP, AuraConfig.MAGE_BLACK_PHASE_COST))) return false;
		Vec3 from = p.position();
		shadowBurst(level, from);
		move(p, level, to.x, to.y, to.z, p.getYRot(), p.getXRot());
		p.fallDistance = 0;
		shadowBurst(level, to);
		sound(level, from, AuraSounds.BLACK_PHASE, 1.0f, 1.0f);
		sound(level, to, AuraSounds.BLACK_PHASE, 0.6f, 1.0f);
		AuraAbilities.markUsed(p, Ability.NO_CLIP, now);
		corrupt(p, AuraConfig.MAGE_BLACK_CORRUPTION_PHASE, now);
		return true;
	}

	/** Where a Phase from {@code start} along {@code dir} comes out, or null (with the reason told). */
	static Vec3 phaseSpot(ServerPlayer p, Vec3 start, Vec3 dir) {
		ServerLevel level = p.serverLevel();
		EntityDimensions dims = p.getDimensions(p.getPose());
		double step = 0.25;
		double range = Math.max(1, AuraConfig.MAGE_BLACK_PHASE_RANGE);
		double maxSolid = Math.max(1, AuraConfig.MAGE_BLACK_PHASE_DEPTH);
		boolean entered = false;
		double solid = 0;
		for (double s = step; s <= range + 1.0e-6; s += step) {
			Vec3 at = start.add(dir.scale(s));
			AABB box = dims.makeBoundingBox(at);
			if (sealed(level, box)) {
				say(p, "This wall won't let you through", ChatFormatting.DARK_PURPLE);
				return null;
			}
			if (!level.noCollision(p, box)) {
				entered = true;
				solid += step;
				if (solid > maxSolid + 1.0e-6) {
					say(p, "Too thick to pass through", ChatFormatting.GRAY);
					return null;
				}
			} else if (entered) {
				return at;
			}
		}
		say(p, entered ? "No free spot behind it" : "No wall to pass through", ChatFormatting.GRAY);
		return null;
	}

	/**
	 * True if {@code box} touches a block no one may pass: unbreakable ones (bedrock, barrier: the arena ring and rift
	 * seals), below the world or outside the border.
	 */
	static boolean sealed(ServerLevel level, AABB box) {
		if (box.minY < level.getMinBuildHeight() || !level.getWorldBorder().isWithinBounds(box)) return true;
		BlockPos lo = BlockPos.containing(box.minX + 1.0e-4, box.minY + 1.0e-4, box.minZ + 1.0e-4);
		BlockPos hi = BlockPos.containing(box.maxX - 1.0e-4, box.maxY - 1.0e-4, box.maxZ - 1.0e-4);
		for (BlockPos pos : BlockPos.betweenClosed(lo, hi)) {
			BlockState st = level.getBlockState(pos);
			if (st.isAir() || st.getDestroySpeed(level, pos) >= 0) continue;
			if (!st.getCollisionShape(level, pos).isEmpty()) return true;
		}
		return false;
	}

	private static void shadowBurst(ServerLevel level, Vec3 at) {
		AuraFx.particles(level, ParticleTypes.LARGE_SMOKE, at.x, at.y + 1.0, at.z, 10, 0.25, 0.5, 0.25, 0.01);
		AuraFx.particles(level, AuraFx.dust(HEX, 1.0f), at.x, at.y + 1.0, at.z, 12, 0.3, 0.6, 0.3, 0);
	}

	private static final Map<UUID, Ghost> GHOSTS = new HashMap<>();

	private static Ghost startGhost(ServerPlayer p) {
		Ghost g = new Ghost(p);
		GHOSTS.put(p.getUUID(), g);
		GhostState.SERVER.add(p.getUUID());
		p.noPhysics = true;
		if (!p.isCreative()) {
			var ab = p.getAbilities();
			ab.mayfly = true;
			ab.flying = true;
			ab.setFlyingSpeed(Math.max(0.005f, AuraConfig.MAGE_BLACK_GHOST_FLY_SPEED));
			p.onUpdateAbilities();
		}
		NetworkHandler.sendFx(p, FxPacket.BLACK, p.getId(), "ghost,on," + Math.max(1, AuraConfig.MAGE_BLACK_GHOST_MAX_TICKS));
		NetworkHandler.sendBendAnim(p, BendingAnimPacket.WAND_RAISE);
		ServerLevel level = p.serverLevel();
		shadowBurst(level, p.position());
		sound(level, p.position(), AuraSounds.BLACK_GHOST_ON, 1.0f, 1.0f);
		return g;
	}

	private static void tickGhost(ServerPlayer p, Ghost g, long now) {
		p.noPhysics = true;
		if (!p.isCreative() && !p.getAbilities().flying) {
			p.getAbilities().flying = true;
			p.onUpdateAbilities();
		}
		ServerLevel level = g.level;
		if (sealed(level, p.getBoundingBox())) {
			// bedrock, barriers, the void: back to the last spot that was allowed
			move(p, level, g.lastValid.x, g.lastValid.y, g.lastValid.z, p.getYRot(), p.getXRot());
		} else {
			g.lastValid = p.position();
		}
		if (g.t % 2 == 0) {
			Vec3 c = AuraFx.chest(p);
			AuraFx.particles(level, AuraFx.dust(VOID, 1.4f), c.x, c.y, c.z, 3, 0.25, 0.5, 0.25, 0);
			AuraFx.particles(level, ParticleTypes.SMOKE, c.x, c.y - 0.4, c.z, 1, 0.2, 0.3, 0.2, 0.01);
		}
		if (g.t % 20 == 0) sound(level, p.position(), AuraSounds.BLACK_GHOST_LOOP, 0.8f, 1.0f);
		corrupt(p, AuraConfig.MAGE_BLACK_CORRUPTION_GHOST_PER_SECOND / 20.0, now);
	}

	private static void endGhost(ServerPlayer p, Ghost g, long now) {
		GHOSTS.remove(p.getUUID());
		GhostState.SERVER.remove(p.getUUID());
		p.noPhysics = p.isSpectator();
		if (!p.isCreative() && !p.isSpectator()) {
			var ab = p.getAbilities();
			ab.mayfly = g.hadMayfly;
			ab.flying = g.wasFlying && g.hadMayfly;
			ab.setFlyingSpeed(g.oldSpeed);
			p.onUpdateAbilities();
		}
		p.fallDistance = 0;
		NetworkHandler.sendFx(p, FxPacket.BLACK, p.getId(), "ghost,off");
		NetworkHandler.sendBendAnim(p, BendingAnimPacket.NONE);
		GHOST_LOCKOUT.put(p.getUUID(), now + Math.max(0, AuraConfig.MAGE_BLACK_GHOST_LOCKOUT_TICKS));
		if (p.isAlive() && p.level() == g.level) pushOut(p, g);
		shadowBurst(g.level, p.position());
		sound(g.level, p.position(), AuraSounds.BLACK_GHOST_OFF, 1.0f, 1.0f);
	}

	/** Out of the wall: the nearest free spot within a few blocks, else back where the Ghost began. */
	private static void pushOut(ServerPlayer p, Ghost g) {
		ServerLevel level = g.level;
		AABB box = p.getBoundingBox();
		if (level.noCollision(p, box) && !sealed(level, box)) return;
		EntityDimensions dims = p.getDimensions(p.getPose());
		Vec3 centre = p.position().add(0, dims.height() / 2.0, 0);
		Optional<Vec3> free = level.findFreePosition(p, Shapes.create(AABB.ofSize(centre, 8, 8, 8)), centre, dims.width(), dims.height(), dims.width());
		Vec3 to = free.map(v -> v.add(0, -dims.height() / 2.0, 0)).filter(v -> !sealed(level, dims.makeBoundingBox(v))).orElse(g.start);
		move(p, level, to.x, to.y, to.z, p.getYRot(), p.getXRot());
	}

	// ---------------------------------------------------------------
	// Key 2: Cheat Death (tap) / Swap (hold)
	// ---------------------------------------------------------------

	/** player -> the tick the armed window ends. */
	private static final Map<UUID, Long> ARMED = new HashMap<>();
	/** player -> the tick Cheat Death may be armed again (after it saved you). */
	private static final Map<UUID, Long> REARM = new HashMap<>();

	static boolean barrierPress(ServerPlayer p, long now) {
		if (KEY2.containsKey(p.getUUID()) || Mage.busy(p) || !isBlack(p)) return false;
		if (!Mage.castReady(p, now) || !canAfford(p, Mage.price(p, Ability.CHEAT_DEATH, Math.min(AuraConfig.MAGE_BLACK_CHEAT_COST, AuraConfig.MAGE_BLACK_SWAP_COST)))) return false;
		Mage.casted(p, now);
		KEY2.put(p.getUUID(), new Charge());
		return true;
	}

	public static void barrierRelease(ServerPlayer p, long now) {
		Charge c = KEY2.remove(p.getUUID());
		if (c == null) return;
		NetworkHandler.sendBendAnim(p, BendingAnimPacket.NONE);
		if (!isBlack(p) || !p.isAlive()) return;
		if (c.t < Math.max(1, AuraConfig.MAGE_BLACK_BARRIER_HOLD_TICKS)) arm(p, now);
		else swap(p, now);
	}

	private static boolean tickKey2(ServerPlayer p, Charge c, long now) {
		if (!p.isAlive() || !isBlack(p)) return false;
		c.t++;
		if (c.t == Math.max(1, AuraConfig.MAGE_BLACK_BARRIER_HOLD_TICKS)) NetworkHandler.sendBendAnim(p, BendingAnimPacket.WAND_POINT);
		if (c.t >= Math.max(1, AuraConfig.MAGE_BLACK_BARRIER_HOLD_TICKS) && c.t % 3 == 0) {
			LivingEntity t = Mage.lockOn(p, Math.max(2, AuraConfig.MAGE_BLACK_SWAP_RANGE));
			if (t != null) {
				Vec3 tc = AuraFx.chest(t);
				AuraFx.particles(p.serverLevel(), AuraFx.dust(HEX, 0.7f), tc.x, tc.y + t.getBbHeight() * 0.6, tc.z, 2, 0.15, 0.1, 0.15, 0);
			}
		}
		return true;
	}

	/** Cheat Death armed: the price now, whatever comes. Only the caster hears it. */
	static boolean arm(ServerPlayer p, long now) {
		Long until = REARM.get(p.getUUID());
		if (until != null && now < until) {
			say(p, String.format(Locale.ROOT, "Death won't be cheated again so soon: %.1fs", (until - now) / 20f), ChatFormatting.GRAY);
			return false;
		}
		if (!Mage.spend(p, Mage.price(p, Ability.CHEAT_DEATH, AuraConfig.MAGE_BLACK_CHEAT_COST))) return false;
		ARMED.put(p.getUUID(), now + Math.max(1, AuraConfig.MAGE_BLACK_CHEAT_WINDOW_TICKS));
		p.playNotifySound(AuraSounds.BLACK_CHEAT_ARM.value(), SoundSource.PLAYERS, 1.0f, 1.0f);
		AuraAbilities.markUsed(p, Ability.CHEAT_DEATH, now);
		corrupt(p, AuraConfig.MAGE_BLACK_CORRUPTION_CHEAT_ARMED, now);
		return true;
	}

	/**
	 * A hit on a player after armor (from AuraPoints.onDamagePre, after the others): an armed Cheat Death turns a killing
	 * blow into a corpse and a step behind the killer. Returns what the player still takes.
	 */
	public static float cheatDeath(ServerPlayer victim, float damage, DamageSource source) {
		if (ARMED.isEmpty() || damage <= 0 || victim.getServer() == null) return damage;
		Long until = ARMED.get(victim.getUUID());
		long now = victim.getServer().getTickCount();
		if (until == null || now > until) return damage;
		if (source != null && source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return damage;
		if (damage < victim.getHealth() + victim.getAbsorptionAmount()) return damage;
		ARMED.remove(victim.getUUID());
		REARM.put(victim.getUUID(), now + Math.max(0, AuraConfig.MAGE_BLACK_CHEAT_REARM_TICKS));
		ServerLevel level = victim.serverLevel();
		Vec3 fell = victim.position();
		// the corpse: your shadow clone stays where you fell (mobs that hunted you lose you)
		PhantomDecoy.decoy(victim, fell, Math.max(1, AuraConfig.MAGE_BLACK_CHEAT_CORPSE_TICKS));
		AuraFx.particles(level, ParticleTypes.SOUL, fell.x, fell.y + 1, fell.z, 12, 0.3, 0.5, 0.3, 0.03);
		sound(level, fell, AuraSounds.PLAYER_DEATH, 1.0f, 0.8f);
		Entity killer = source == null ? null : source.getEntity();
		Vec3 to = killer instanceof LivingEntity le && le.level() == level ? behind(victim, le) : null;
		if (to == null) to = blinkAway(victim);
		if (to != null) {
			float yaw = victim.getYRot();
			if (killer != null) {
				Vec3 look = AuraFx.chest(killer).subtract(to.add(0, victim.getEyeHeight(), 0));
				yaw = (float) (Mth.atan2(look.z, look.x) * Mth.RAD_TO_DEG) - 90f;
			}
			move(victim, level, to.x, to.y, to.z, yaw, victim.getXRot());
		}
		victim.setHealth(Math.max(1f, Math.min(victim.getMaxHealth(), AuraConfig.MAGE_BLACK_CHEAT_HEALTH)));
		victim.clearFire();
		victim.fallDistance = 0;
		victim.invulnerableTime = Math.max(victim.invulnerableTime, 20);
		Vec3 at = victim.position();
		AuraFx.particles(level, ParticleTypes.REVERSE_PORTAL, at.x, at.y + 1, at.z, 20, 0.3, 0.6, 0.3, 0.05);
		sound(level, at, AuraSounds.BLACK_CHEAT_RETURN, 1.2f, 1.0f);
		NetworkHandler.sendFx(victim, FxPacket.BLACK, victim.getId(), "curse,cheat");
		say(victim, "You cheated death", ChatFormatting.DARK_PURPLE);
		com.toast.aurapoints.AuraPoints.LOGGER.info("[black] {} cheated death", victim.getGameProfile().getName());
		corrupt(victim, AuraConfig.MAGE_BLACK_CORRUPTION_CHEAT_TRIGGERED, now);
		return 0;
	}

	/** A free spot right behind {@code target} (then its sides, then in front), in sight of it. */
	private static Vec3 behind(ServerPlayer p, LivingEntity target) {
		Vec3 facing = Vec3.directionFromRotation(0, target.getYRot());
		Vec3 back = facing.scale(-1);
		Vec3 side = new Vec3(-facing.z, 0, facing.x);
		double gap = target.getBbWidth() / 2 + p.getBbWidth() / 2 + 0.6;
		for (Vec3 dir : new Vec3[]{back, back.add(side).normalize(), back.subtract(side).normalize(), side, side.scale(-1), facing}) {
			Vec3 at = target.position().add(dir.scale(gap));
			AABB box = p.getDimensions(p.getPose()).makeBoundingBox(at);
			if (p.level().noCollision(p, box) && !sealed(p.serverLevel(), box)
					&& p.level().clip(new ClipContext(AuraFx.chest(target), at.add(0, 1, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p))
					.getType() == HitResult.Type.MISS) return at;
		}
		return null;
	}

	/** No killer to stand behind (fall, fire, a shot from afar): a free spot a few blocks off. */
	private static Vec3 blinkAway(ServerPlayer p) {
		ServerLevel level = p.serverLevel();
		for (int i = 0; i < 12; i++) {
			double a = p.getRandom().nextDouble() * Math.PI * 2;
			double r = 3 + p.getRandom().nextDouble() * 2;
			Vec3 at = p.position().add(Math.cos(a) * r, 0, Math.sin(a) * r);
			for (int dy = 1; dy >= -2; dy--) {
				Vec3 c = at.add(0, dy, 0);
				AABB box = p.getDimensions(p.getPose()).makeBoundingBox(c);
				if (level.noCollision(p, box) && !level.noCollision(p, box.move(0, -0.5, 0)) && !sealed(level, box)) return c;
			}
		}
		return null;
	}

	/** Swap: trade places with the aimed target. */
	static boolean swap(ServerPlayer p, long now) {
		double range = Math.max(2, AuraConfig.MAGE_BLACK_SWAP_RANGE);
		LivingEntity t = Mage.lockOn(p, range);
		if (t == null) {
			say(p, "No one to swap with", ChatFormatting.GRAY);
			return false;
		}
		if (TimeScale.isBoss(t)) {
			say(p, "It is too strong to move", ChatFormatting.GRAY);
			return false;
		}
		if (!Mage.spend(p, Mage.price(p, Ability.CHEAT_DEATH, AuraConfig.MAGE_BLACK_SWAP_COST))) return false;
		ServerLevel level = p.serverLevel();
		Vec3 mine = p.position(), theirs = t.position();
		if (p.isPassenger()) p.stopRiding();
		if (t.isPassenger()) t.stopRiding();
		shadowBurst(level, mine);
		shadowBurst(level, theirs);
		move(p, level, theirs.x, theirs.y, theirs.z, p.getYRot(), p.getXRot());
		if (t instanceof ServerPlayer tp) {
			move(tp, level, mine.x, mine.y, mine.z, tp.getYRot(), tp.getXRot());
		} else {
			t.teleportTo(mine.x, mine.y, mine.z);
		}
		p.fallDistance = 0;
		t.fallDistance = 0;
		AuraFx.line(level, mine.add(0, 1, 0), theirs.add(0, 1, 0), AuraFx.dust(HEX, 0.9f), 14);
		sound(level, mine, AuraSounds.BLACK_SWAP, 1.0f, 1.0f);
		sound(level, theirs, AuraSounds.BLACK_SWAP, 1.0f, 1.0f);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_MAGE, 0);
		AuraAbilities.markUsed(p, Ability.CHEAT_DEATH, now);
		corrupt(p, AuraConfig.MAGE_BLACK_CORRUPTION_SWAP, now);
		return true;
	}

	// ---------------------------------------------------------------
	// Theft (key 3): mark, steal the next cast, keep it, cast it once
	// ---------------------------------------------------------------

	/**
	 * A Theft mark (Toast, 2026-12-09): a circle turns round the target, and the next ability it uses (a mob: its next
	 * shot or hit) goes to the thief. The target's own cast still goes off.
	 */
	private static final class Mark {
		final UUID thief;
		final LivingEntity target;
		final long until;
		int t;
		boolean toldBound;

		Mark(UUID thief, LivingEntity target, long until) {
			this.thief = thief;
			this.target = target;
			this.until = until;
		}
	}

	/** thief -> their mark (one at a time). */
	private static final Map<UUID, Mark> MARKS = new HashMap<>();

	/** A mob's attack, stolen. */
	enum MobMove {
		ARROW("Arrow"), FIREBALL("Fireball"), GHAST_FIREBALL("Ghast Fireball"), CREEPER_BLAST("Creeper Blast"), WIND_CHARGE("Wind Charge"),
		HARM_SPLASH("Harming Splash"), FANGS("Evoker Fangs"), SHULKER_BULLET("Shulker Bullet"), BRUTE_STRIKE("Brute Strike");

		final String displayName;

		MobMove(String displayName) {
			this.displayName = displayName;
		}
	}

	/** A stolen spell kept for later: an ability, or a mob's move (with its damage for a Brute Strike). */
	private record Stolen(Ability ability, MobMove move, float damage, String from, long until) {
		String name() {
			return ability != null ? ability.displayName : move.displayName;
		}
	}

	private static final Map<UUID, Stolen> STOLEN = new HashMap<>();

	/** A stolen ability being cast right now: borrowed until it is used (then a short grace for its own ticks) or times out. */
	private static final class Borrow {
		final Ability ability;
		final long until;
		long spentAt = -1;

		Borrow(Ability ability, long until) {
			this.ability = ability;
			this.until = until;
		}
	}

	private static final Map<UUID, Borrow> BORROW = new HashMap<>();
	/** After a borrowed cast is used, its own effects keep the borrow this long (a spike in flight, a channel's last tick). */
	private static final int BORROW_GRACE = 60;
	/** The same for a Mage branch spell: long enough for its longest lasting piece (Sanctum 160, Haste 160, Rune Wall 120). */
	private static final int BRANCH_GRACE = 200;

	/** From AuraHooks.abilityUsed: a marked player used an ability, so every thief marking them takes it. */
	public static void noteUsed(ServerPlayer p, Ability ability) {
		if (MARKS.isEmpty() || ability == null || p.getServer() == null) return;
		long now = p.getServer().getTickCount();
		for (Mark m : new ArrayList<>(MARKS.values())) {
			if (!m.target.getUUID().equals(p.getUUID())) continue;
			ServerPlayer thief = online(p.getServer(), m.thief);
			if (thief == null) {
				MARKS.remove(m.thief);
				continue;
			}
			if (!stealable(ability, thief)) {
				// an Ultimate, or a Mage branch spell below full Mastery: the mark waits for the next one
				boolean mastery = branchOf(ability) != null && branchOf(ability) != Branch.BLACK_MAGE && Ultimates.auraOf(ability) == null;
				if (!m.toldBound) say(thief, p.getName().getString() + " cast " + ability.displayName + (mastery
						? ": Arcane magic, yours to take at Mastery " + Mastery.roman(AuraConfig.MAGE_BLACK_STEAL_MAGE_MASTERY) : ": bound to its owner") + ". Still marked", ChatFormatting.GRAY);
				m.toldBound = true;
				continue;
			}
			took(thief, m, new Stolen(ability, null, 0, p.getName().getString(), now + Math.max(20, AuraConfig.MAGE_BLACK_STEAL_KEEP_TICKS)), now);
		}
	}

	/**
	 * A mob acted (from AuraPoints: it hurt something, or a projectile it owns entered the world): a marked mob gives up
	 * its attack to the thief.
	 */
	public static void mobActed(Entity e) {
		if (MARKS.isEmpty() || !(e instanceof LivingEntity mob) || mob instanceof Player || mob.level().isClientSide || mob.getServer() == null) return;
		long now = mob.getServer().getTickCount();
		for (Mark m : new ArrayList<>(MARKS.values())) {
			if (m.target != mob) continue;
			ServerPlayer thief = online(mob.getServer(), m.thief);
			Stolen s = mobStolen(mob, now);
			if (thief == null || s == null) {
				MARKS.remove(m.thief);
				continue;
			}
			took(thief, m, s, now);
		}
	}

	/**
	 * Can {@code thief} take this? Keyed actives only, never an Ultimate. The spells of the Mage's branches (Healer,
	 * Chronomancer, Warden) only at MAGE_BLACK_STEAL_MAGE_MASTERY (Mastery V by default, Toast 2026-12-09); the Black
	 * Mage's own never (you have them), nor the Summoner's (5.84.0: they command an army the thief doesn't have) or the Blood Mage's (5.89.0: paid with health).
	 * {@code thief} null = no Mastery (a mob's aura).
	 */
	static boolean stealable(Ability a, ServerPlayer thief) {
		// a card game takes more than one press, so does fire you catch first and throw later
		// (and Flash's three need the knives of the same hand)
		if (a == Ability.MARKED_KNIFE || a == Ability.FLASH || a == Ability.DIVERT) return false;
		// Spore's Hijack needs its own infection, the mushrooms its own spores
		if (a == Ability.PUFFBALL || a == Ability.HIJACK || a == Ability.TRAP_CAP) return false;
		// (nor Trigger's: a detonator is nothing without the bomb)
		if (a == Ability.PRIME || a == Ability.CLICK || a == Ability.SEEKER) return false;
		// (nor a Spirit's way out of the body and back, and their dead are their own)
		if (a == Ability.LEAVE_BODY || a == Ability.LAST_KILL) return false;
		if (a == Ability.CALL_FIRE || a == Ability.DRAW || a == Ability.SLEEVE || a == Ability.PICK_A_CARD) return false;
		if (a == null || !a.active || !AuraAbilities.KEY_ORDER.contains(a) || Ultimates.auraOf(a) != null) return false;
		Branch b = branchOf(a);
		if (b == null) return true;
		return b != Branch.BLACK_MAGE && b != Branch.SUMMONER && b != Branch.BLOOD_MAGE && thief != null && Mastery.level(thief) >= AuraConfig.MAGE_BLACK_STEAL_MAGE_MASTERY;
	}

	/** The Mage branch whose own kit has {@code a} (null: any other ability, the Apprentice's spells included). */
	static Branch branchOf(Ability a) {
		for (Branch b : Branch.values()) {
			if (b.aura == AuraType.MAGE && b.ownKit() != null && b.abilities().contains(a)) return b;
		}
		return null;
	}

	/**
	 * The Mage branch a stolen spell running now belongs to (null: none). The branch's own gates (Chronomancer.isChrono,
	 * Warden.isWarden) let the thief through while it runs, and for BRANCH_GRACE after (a Rune Wall, a Tempo Field).
	 */
	public static Branch borrowedBranch(ServerPlayer p) {
		if (BORROW.isEmpty()) return null;
		Borrow b = BORROW.get(p.getUUID());
		return b == null ? null : branchOf(b.ability);
	}

	/** A stolen cast already used: its key no longer starts it again (only its running effects keep the borrow). */
	public static boolean borrowSpent(ServerPlayer p, Ability ability) {
		if (BORROW.isEmpty()) return false;
		Borrow b = BORROW.get(p.getUUID());
		return b != null && b.ability == ability && b.spentAt >= 0;
	}

	/** True while {@code ability} is this player's borrowed (stolen) cast: no cooldown, no chain or trial counts. */
	public static boolean borrowing(ServerPlayer p, Ability ability) {
		if (BORROW.isEmpty()) return false;
		Borrow b = BORROW.get(p.getUUID());
		return b != null && b.ability == ability;
	}

	/**
	 * From markUsed/startCooldown: a borrowed cast was used. Returns true if it was one (then the thief gets no cooldown,
	 * stats or datapack hooks for it).
	 */
	static boolean borrowUsed(ServerPlayer p, Ability ability, long now) {
		if (BORROW.isEmpty()) return false;
		Borrow b = BORROW.get(p.getUUID());
		if (b == null || b.ability != ability) return false;
		if (b.spentAt < 0) {
			b.spentAt = now;
			if (isBlack(p)) NetworkHandler.sendFx(p, FxPacket.BLACK, p.getId(), "theft,none");
		}
		return true;
	}

	private static void endBorrow(ServerPlayer p) {
		Borrow b = BORROW.remove(p.getUUID());
		if (b == null) return;
		AuraPlayerData data = Mage.data(p);
		if (data.borrowed == b.ability) data.borrowed = null;
	}

	/**
	 * A borrowed cast for another branch's engine (Elementalist, 5.82.0): {@code a} works for this player until it is used
	 * (plus its grace), with no cooldown, stats, chain or trial counts. False (nothing kept) when it did not go off.
	 */
	static boolean borrowedCast(ServerPlayer p, Ability a, long now, CastMode mode) {
		AuraPlayerData data = Mage.data(p);
		BORROW.put(p.getUUID(), new Borrow(a, now + Math.max(20, AuraConfig.MAGE_BLACK_BORROW_TICKS)));
		data.borrowed = a;
		boolean fired;
		try {
			fired = AuraAbilities.tryActivate(p, a, now, mode);
		} catch (RuntimeException ex) {
			com.toast.aurapoints.AuraPoints.LOGGER.error("Borrowed " + a + " failed", ex);
			fired = false;
		}
		if (!fired) endBorrow(p);
		return fired;
	}

	/** A borrowed cast whose key still drives it (a held or multi-press ability not yet used). */
	static boolean borrowOpen(ServerPlayer p) {
		if (BORROW.isEmpty()) return false;
		Borrow b = BORROW.get(p.getUUID());
		return b != null && b.spentAt < 0;
	}

	static boolean borrowPress(ServerPlayer p, long now) {
		Borrow b = BORROW.get(p.getUUID());
		return b != null && b.spentAt < 0 && AuraAbilities.tryActivate(p, b.ability, now);
	}

	static void borrowRelease(ServerPlayer p, long now) {
		Borrow b = BORROW.get(p.getUUID());
		if (b != null) AuraAbilities.release(p, b.ability, now);
	}

	public static void borrowEnd(ServerPlayer p) {
		endBorrow(p);
	}

	static boolean theftPress(ServerPlayer p, long now) {
		if (!isBlack(p)) return false;
		Borrow b = BORROW.get(p.getUUID());
		// a held or multi-press stolen ability still running: the key keeps driving it
		if (b != null && b.spentAt < 0) return AuraAbilities.tryActivate(p, b.ability, now);
		if (Mage.busy(p) || !Mage.castReady(p, now)) return false;
		Stolen s = STOLEN.get(p.getUUID());
		if (s != null && now <= s.until()) return castStolen(p, s, now);
		if (s != null) STOLEN.remove(p.getUUID());
		Mark m = MARKS.get(p.getUUID());
		if (m != null) {
			say(p, String.format(Locale.ROOT, "Waiting for %s's next ability: %.0fs", m.target.getName().getString(), Math.max(0, m.until - now) / 20.0),
					ChatFormatting.LIGHT_PURPLE);
			return false;
		}
		return steal(p, now);
	}

	public static void theftRelease(ServerPlayer p, long now) {
		Borrow b = BORROW.get(p.getUUID());
		if (b != null) AuraAbilities.release(p, b.ability, now);
	}

	/** Mark the aimed target: its next ability (a mob: its next attack) is stolen. */
	static boolean steal(ServerPlayer p, long now) {
		if (!canAfford(p, Mage.price(p, Ability.THEFT, AuraConfig.MAGE_BLACK_STEAL_COST))) return false;
		LivingEntity t = Mage.lockOn(p, Math.max(2, AuraConfig.MAGE_BLACK_STEAL_RANGE));
		if (t == null) {
			say(p, "No one to mark", ChatFormatting.GRAY);
			return false;
		}
		return mark(p, t, now);
	}

	private static boolean mark(ServerPlayer p, LivingEntity t, long now) {
		String name = t.getName().getString();
		if (!(t instanceof Player) && mobStolen(t, now) == null) {
			say(p, name + " has nothing worth stealing", ChatFormatting.GRAY);
			return false;
		}
		if (!Mage.spend(p, Mage.price(p, Ability.THEFT, AuraConfig.MAGE_BLACK_STEAL_COST))) return false;
		Mage.casted(p, now);
		int ticks = Math.max(20, AuraConfig.MAGE_BLACK_STEAL_MARK_TICKS);
		Mark old = MARKS.put(p.getUUID(), new Mark(p.getUUID(), t, now + ticks));
		if (old != null && old.target != t) unmarked(old);
		ServerLevel level = p.serverLevel();
		Vec3 tip = Mage.tipPointed(p), tc = AuraFx.chest(t);
		AuraFx.line(level, tip, tc, AuraFx.dust(HEX, 0.6f), 14);
		markCircle(level, t, 0, 1.4f);
		AuraFx.particles(level, ParticleTypes.WITCH, tc.x, tc.y, tc.z, 8, 0.3, 0.4, 0.3, 0.02);
		sound(level, tc, AuraSounds.BLACK_MARK, 1.0f, 1.0f);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_MAGE, 0);
		say(p, "Marked " + name + ": their next ability is yours", ChatFormatting.LIGHT_PURPLE);
		if (t instanceof ServerPlayer victim) {
			NetworkHandler.sendFx(victim, FxPacket.BLACK, victim.getId(), "marked," + ticks + "," + p.getGameProfile().getName());
			victim.playNotifySound(AuraSounds.BLACK_MARK_WARN.value(), SoundSource.PLAYERS, 1.0f, 1.0f);
		}
		AuraAbilities.markUsed(p, Ability.THEFT, now);
		return true;
	}

	/** The circle round a marked target: a ring at its feet, turning ({@code t} = ticks marked). */
	private static void markCircle(ServerLevel level, LivingEntity t, int tick, float size) {
		double r = Math.max(0.6, t.getBbWidth() * 0.75 + 0.35);
		int n = 16;
		double spin = tick * 0.12;
		for (int i = 0; i < n; i++) {
			double a = spin + i * Math.PI * 2 / n;
			int rgb = i % 4 == 0 ? PALE : HEX;
			AuraFx.particles(level, AuraFx.dust(rgb, size), t.getX() + Math.cos(a) * r, t.getY() + 0.08, t.getZ() + Math.sin(a) * r, 1, 0, 0, 0, 0);
		}
	}

	/** A mark ended without a theft (it faded, the target died, a new mark): the target's warning goes away. */
	private static void unmarked(Mark m) {
		if (m.target instanceof ServerPlayer victim) NetworkHandler.sendFx(victim, FxPacket.BLACK, victim.getId(), "unmarked");
	}

	/** The theft: the mark is spent, the stolen spell is kept, and the thief snatches it out of the air (GESTURE_MAGE 8). */
	private static void took(ServerPlayer p, Mark m, Stolen took, long now) {
		MARKS.remove(p.getUUID());
		STOLEN.put(p.getUUID(), took);
		LivingEntity t = m.target;
		ServerLevel level = p.serverLevel();
		Vec3 tc = AuraFx.chest(t);
		// wisps torn out of the victim, pulled into the thief's open hand
		for (int i = 0; i < 4; i++) {
			int k = i;
			AuraFx.later(p.getServer(), i * 2, () -> {
				if (!p.isAlive() || p.level() != level) return;
				Vec3 hand = AuraFx.chest(p).add(p.getLookAngle().scale(0.6));
				AuraFx.line(level, tc.add(0, 0.2 * k, 0), hand, AuraFx.dust(k % 2 == 0 ? HEX : PALE, 0.7f), 10);
			});
		}
		AuraFx.later(p.getServer(), 8, () -> {
			if (!p.isAlive() || p.level() != level) return;
			Vec3 hand = AuraFx.chest(p).add(p.getLookAngle().scale(0.45));
			AuraFx.particles(level, ParticleTypes.REVERSE_PORTAL, hand.x, hand.y, hand.z, 14, 0.12, 0.12, 0.12, 0.04);
		});
		AuraFx.particles(level, ParticleTypes.WITCH, tc.x, tc.y, tc.z, 12, 0.3, 0.4, 0.3, 0.05);
		markCircle(level, t, m.t, 1.8f);
		// one sound: its 0.4 s pull ends on the catch (tick 8), when the wisps reach the hand
		sound(level, AuraFx.chest(p), AuraSounds.BLACK_SNATCH, 1.0f, 1.0f);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_MAGE, GESTURE_SNATCH);
		say(p, "Stolen from " + took.from() + ": " + took.name() + ". Press Theft to cast it", ChatFormatting.LIGHT_PURPLE);
		NetworkHandler.sendFx(p, FxPacket.BLACK, p.getId(), "theft," + (took.ability() != null ? took.ability().name() : took.move().name()));
		if (t instanceof ServerPlayer victim) {
			NetworkHandler.sendFx(victim, FxPacket.BLACK, victim.getId(), "unmarked");
			say(victim, p.getGameProfile().getName() + " stole your " + took.name(), ChatFormatting.DARK_PURPLE);
		}
		com.toast.aurapoints.AuraPoints.LOGGER.debug("[black] {} stole {} from {}", p.getGameProfile().getName(), took.name(), took.from());
		corrupt(p, AuraConfig.MAGE_BLACK_CORRUPTION_STEAL, now);
	}

	/** The Mage gesture of a theft: the free hand thrust out, clenched, pulled back to the chest (client AuraGestures). */
	public static final int GESTURE_SNATCH = 8;

	/** What a mob gives up when it acts: its aura's first key ability (a touched mob) or its attack; null = nothing (a cow). */
	private static Stolen mobStolen(LivingEntity t, long now) {
		long keep = now + Math.max(20, AuraConfig.MAGE_BLACK_STEAL_KEEP_TICKS);
		String from = t.getName().getString();
		AuraType touched = TouchedMobs.auraOf(t);
		if (touched != null && !touched.keySlots(null).isEmpty() && stealable(touched.keySlots(null).get(0), null)) {
			return new Stolen(touched.keySlots(null).get(0), null, 0, from, keep);
		}
		MobMove m = moveOf(t);
		if (m == null) return null;
		float dmg = 0;
		if (m == MobMove.BRUTE_STRIKE) {
			var attr = t.getAttribute(Attributes.ATTACK_DAMAGE);
			dmg = (float) Math.min(AuraConfig.MAGE_BLACK_MOB_BRUTE_MAX, (attr == null ? 2 : attr.getValue()) * Math.max(0, AuraConfig.MAGE_BLACK_MOB_BRUTE_FACTOR));
		}
		return new Stolen(null, m, dmg, from, keep);
	}

	private static void tickMarks(MinecraftServer server, long now) {
		if (MARKS.isEmpty()) return;
		for (Mark m : new ArrayList<>(MARKS.values())) {
			ServerPlayer thief = online(server, m.thief);
			LivingEntity t = m.target;
			boolean gone = thief == null || !t.isAlive() || t.isRemoved() || t.level() != thief.level() || now > m.until;
			if (gone) {
				MARKS.remove(m.thief);
				unmarked(m);
				if (thief != null) say(thief, "The mark on " + t.getName().getString() + " faded", ChatFormatting.GRAY);
				continue;
			}
			m.t++;
			if (m.t % 3 == 0) markCircle((ServerLevel) t.level(), t, m.t, 1.0f);
		}
	}

	/** The mob move a mob gives up (null: nothing to steal, a cow). */
	static MobMove moveOf(LivingEntity e) {
		EntityType<?> t = e.getType();
		if (t == EntityType.SKELETON || t == EntityType.STRAY || t == EntityType.BOGGED || t == EntityType.PILLAGER) return MobMove.ARROW;
		if (t == EntityType.BLAZE) return MobMove.FIREBALL;
		if (t == EntityType.GHAST) return MobMove.GHAST_FIREBALL;
		if (t == EntityType.CREEPER) return MobMove.CREEPER_BLAST;
		if (t == EntityType.BREEZE) return MobMove.WIND_CHARGE;
		if (t == EntityType.WITCH) return MobMove.HARM_SPLASH;
		if (t == EntityType.EVOKER) return MobMove.FANGS;
		if (t == EntityType.SHULKER) return MobMove.SHULKER_BULLET;
		var attr = e.getAttribute(Attributes.ATTACK_DAMAGE);
		if (e instanceof Mob && attr != null && attr.getValue() > 0) return MobMove.BRUTE_STRIKE;
		return null;
	}

	private static boolean castStolen(ServerPlayer p, Stolen s, long now) {
		if (s.move() != null) {
			if (!mobMove(p, s, now)) return false;
			STOLEN.remove(p.getUUID());
			NetworkHandler.sendFx(p, FxPacket.BLACK, p.getId(), "theft,none");
			corrupt(p, AuraConfig.MAGE_BLACK_CORRUPTION_STOLEN_CAST, now);
			return true;
		}
		Ability a = s.ability();
		AuraPlayerData data = Mage.data(p);
		BORROW.put(p.getUUID(), new Borrow(a, now + Math.max(20, AuraConfig.MAGE_BLACK_BORROW_TICKS)));
		data.borrowed = a;
		boolean fired;
		try {
			fired = AuraAbilities.tryActivate(p, a, now);
		} catch (RuntimeException ex) {
			com.toast.aurapoints.AuraPoints.LOGGER.error("Stolen " + a + " failed", ex);
			fired = false;
		}
		if (!fired) {
			// it didn't go off (no target, not here): the thief keeps it for another try
			endBorrow(p);
			return false;
		}
		STOLEN.remove(p.getUUID());
		Mage.casted(p, now);
		Vec3 c = AuraFx.chest(p);
		AuraFx.particles(p.serverLevel(), AuraFx.dust(HEX, 1.0f), c.x, c.y, c.z, 10, 0.4, 0.5, 0.4, 0);
		corrupt(p, AuraConfig.MAGE_BLACK_CORRUPTION_STOLEN_CAST, now);
		com.toast.aurapoints.AuraPoints.LOGGER.debug("[black] {} cast stolen {} (from {})", p.getGameProfile().getName(), a, s.from());
		return true;
	}

	/** A stolen mob attack, fired from your crystal where you aim. */
	private static boolean mobMove(ServerPlayer p, Stolen s, long now) {
		ServerLevel level = p.serverLevel();
		Vec3 look = p.getLookAngle();
		Vec3 tip = Mage.tipPointed(p);
		switch (s.move()) {
			case ARROW -> {
				Arrow arrow = new Arrow(level, p, new ItemStack(Items.ARROW), null);
				arrow.setPos(tip.x, tip.y, tip.z);
				arrow.pickup = AbstractArrow.Pickup.CREATIVE_ONLY;
				arrow.setBaseDamage(Math.max(0.5, AuraConfig.MAGE_BLACK_MOB_ARROW_DAMAGE / 3.0));
				arrow.shoot(look.x, look.y, look.z, 3.0f, 0.5f);
				level.addFreshEntity(arrow);
				sound(level, tip, AuraSounds.ARROW_SHOOT, 1.0f, 1.0f);
			}
			case FIREBALL -> {
				AuraAbilities.launchFireball(p, look, 1.0f, 1.0, 0);
				sound(level, tip, AuraSounds.BLAZE_SHOOT, 1.0f, 1.0f);
			}
			case GHAST_FIREBALL -> {
				AuraAbilities.launchFireball(p, look, 1.5f, 0.8, Math.max(0.5, AuraConfig.MAGE_BLACK_MOB_FIREBALL_BLAST));
				sound(level, tip, AuraSounds.GHAST_SHOOT, 1.0f, 1.0f);
			}
			case CREEPER_BLAST -> {
				Vec3 c = p.position();
				double r = Math.max(1, AuraConfig.MAGE_BLACK_MOB_CREEPER_RADIUS);
				for (LivingEntity e : Handhelds.enemies(p, level, c, r)) {
					double f = 1 - Math.min(1, e.distanceTo(p) / r) * 0.6;
					strike(p, e, (float) (AuraConfig.MAGE_BLACK_MOB_CREEPER_DAMAGE * f), now);
					Vec3 push = e.position().subtract(c).normalize().scale(1.0 * f);
					e.push(push.x, 0.35, push.z);
					e.hurtMarked = true;
				}
				AuraFx.particles(level, ParticleTypes.EXPLOSION_EMITTER, c.x, c.y + 0.5, c.z, 1, 0, 0, 0, 0);
				sound(level, c, AuraSounds.GENERIC_EXPLODE, 1.2f, 1.0f);
			}
			case WIND_CHARGE -> {
				WindCharge w = new WindCharge(p, level, tip.x, tip.y, tip.z);
				w.shoot(look.x, look.y, look.z, 1.5f, 0f);
				level.addFreshEntity(w);
				sound(level, tip, AuraSounds.WIND_CHARGE_THROW, 1.0f, 1.0f);
			}
			case HARM_SPLASH -> {
				Vec3 eye = p.getEyePosition();
				Vec3 at = level.clip(new ClipContext(eye, eye.add(look.scale(10)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getLocation();
				LivingEntity aimed = Mage.lockOn(p, 10);
				if (aimed != null) at = aimed.position();
				double r = Math.max(1, AuraConfig.MAGE_BLACK_MOB_SPLASH_RADIUS);
				for (LivingEntity e : Handhelds.enemies(p, level, at, r)) strike(p, e, AuraConfig.MAGE_BLACK_MOB_SPLASH_DAMAGE, now);
				AuraFx.particles(level, ParticleTypes.WITCH, at.x, at.y + 0.5, at.z, 30, r * 0.4, 0.4, r * 0.4, 0.1);
				AuraFx.particles(level, AuraFx.dust(0x430A09, 1.2f), at.x, at.y + 0.3, at.z, 20, r * 0.4, 0.2, r * 0.4, 0);
				sound(level, at, AuraSounds.GLASS_BREAK, 1.0f, 1.0f);
			}
			case FANGS -> {
				double yaw = p.getYRot() * Mth.DEG_TO_RAD;
				Vec3 dir = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
				int n = Math.max(1, AuraConfig.MAGE_BLACK_MOB_FANGS);
				for (int i = 0; i < n; i++) {
					Vec3 at = p.position().add(dir.scale(1.25 * (i + 1)));
					BlockPos feet = BlockPos.containing(at);
					int y = feet.getY();
					for (int dy = 2; dy >= -3; dy--) {
						BlockPos b = feet.offset(0, dy, 0);
						if (level.getBlockState(b.below()).isFaceSturdy(level, b.below(), Direction.UP) && level.getBlockState(b).getCollisionShape(level, b).isEmpty()) {
							y = b.getY();
							break;
						}
					}
					level.addFreshEntity(new EvokerFangs(level, at.x, y, at.z, p.getYRot() * Mth.DEG_TO_RAD, i * 2, p));
				}
				sound(level, p.position(), AuraSounds.EVOKER_CAST_SPELL, 1.0f, 1.0f);
			}
			case SHULKER_BULLET -> {
				LivingEntity aimed = Mage.lockOn(p, 24);
				if (aimed == null) {
					say(p, "A shulker's bullet needs a target", ChatFormatting.GRAY);
					return false;
				}
				ShulkerBullet b = new ShulkerBullet(level, p, aimed, Direction.Axis.Y);
				b.setPos(tip.x, tip.y, tip.z);
				level.addFreshEntity(b);
				sound(level, tip, AuraSounds.FIREWORK_ROCKET_LAUNCH, 0.6f, 1.6f);
			}
			case BRUTE_STRIKE -> {
				LivingEntity aimed = Mage.lockOn(p, 4.5);
				Vec3 dash = new Vec3(look.x, 0, look.z).normalize().scale(0.9);
				p.push(dash.x, 0.15, dash.z);
				p.hurtMarked = true;
				if (aimed != null) {
					strike(p, aimed, s.damage(), now);
					Vec3 kb = aimed.position().subtract(p.position()).normalize().scale(0.6);
					aimed.push(kb.x, 0.25, kb.z);
					aimed.hurtMarked = true;
					Vec3 ac = AuraFx.chest(aimed);
					AuraFx.particles(level, ParticleTypes.SWEEP_ATTACK, ac.x, ac.y, ac.z, 1, 0, 0, 0, 0);
				}
				sound(level, p.position(), AuraSounds.PLAYER_ATTACK_STRONG, 1.0f, 0.7f);
			}
		}
		Mage.casted(p, now);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_MAGE, 0);
		AuraAbilities.markUsed(p, Ability.THEFT, now);
		return true;
	}

	// ---------------------------------------------------------------
	// Forbidden Rite (Ultimate)
	// ---------------------------------------------------------------

	private static final Map<UUID, Long> RITES = new HashMap<>();

	private static boolean riteActive(ServerPlayer p, long now) {
		Long until = RITES.get(p.getUUID());
		return until != null && now < until;
	}

	/** Spells cost nothing in a Forbidden Rite (Mage.free). */
	static boolean riteFree(ServerPlayer p) {
		return !RITES.isEmpty() && p.getServer() != null && riteActive(p, p.getServer().getTickCount());
	}

	static boolean rite(ServerPlayer p, long now) {
		if (riteActive(p, now)) {
			say(p, "The rite still burns", ChatFormatting.GRAY);
			return false;
		}
		if (!isBlack(p) || Mage.busy(p)) return false;
		ServerLevel level = p.serverLevel();
		float h = p.getHealth();
		float pay = (float) Math.min(h - 1f, h * Mth.clamp(AuraConfig.MAGE_BLACK_RITE_HEALTH_SHARE, 0, 1));
		if (pay > 0) {
			int inv = p.invulnerableTime;
			p.invulnerableTime = 0;
			p.hurt(source(p, RITE_DAMAGE), pay);
			p.invulnerableTime = Math.max(p.invulnerableTime, inv);
			// absorption or a shield effect ate some of it: the rite takes its share from the health itself
			if (p.isAlive() && p.getHealth() > h - pay + 0.01f) p.setHealth(Math.max(1f, h - pay));
		}
		RITES.put(p.getUUID(), now + Math.max(20, AuraConfig.MAGE_BLACK_RITE_TICKS));
		Mage.sync(p, Mage.data(p), true);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_ULTIMATE, Ultimates.variant(Ability.FORBIDDEN_RITE));
		NetworkHandler.sendTitle(p, Component.empty(), Component.literal("✦ Forbidden Rite ✦").withStyle(s -> s.withColor(HEX).withBold(true)), 3, 26, 8);
		Vec3 c = p.position();
		AuraFx.telegraph(p, HEX, 2.5);
		AuraFx.ring(level, c.x, c.y + 0.1, c.z, 2.5, AuraFx.dust(BLOOD, 1.4f), 40);
		AuraFx.ring(level, c.x, c.y + 0.1, c.z, 1.6, AuraFx.dust(HEX, 1.2f), 28);
		AuraFx.particles(level, ParticleTypes.SOUL_FIRE_FLAME, c.x, c.y + 1, c.z, 24, 0.5, 0.8, 0.5, 0.03);
		sound(level, c, AuraSounds.BLACK_RITE, 1.5f, 1.0f);
		ImpactFeel.frame(p, c.add(0, 1, 0), 4, HEX, 60);
		com.toast.aurapoints.AuraPoints.LOGGER.info("[ultimate] {} used Forbidden Rite", p.getGameProfile().getName());
		AuraAbilities.markUsed(p, Ability.FORBIDDEN_RITE, now);
		return true;
	}

	// ---------------------------------------------------------------
	// Holds and lifecycle
	// ---------------------------------------------------------------

	/** A Black Mage hold running, a Ghost, or a Blackout: no other spell starts meanwhile. */
	static boolean busy(ServerPlayer p) {
		UUID id = p.getUUID();
		if (KEY1.containsKey(id) || KEY2.containsKey(id) || GHOSTS.containsKey(id)) return true;
		return !BLACKOUT.isEmpty() && p.getServer() != null && blackedOut(p, p.getServer().getTickCount());
	}

	static byte heldPose(ServerPlayer p) {
		UUID id = p.getUUID();
		if (GHOSTS.containsKey(id)) return BendingAnimPacket.WAND_RAISE;
		Charge c2 = KEY2.get(id);
		if (c2 != null && c2.t >= Math.max(1, AuraConfig.MAGE_BLACK_BARRIER_HOLD_TICKS)) return BendingAnimPacket.WAND_POINT;
		return BendingAnimPacket.NONE;
	}

	/** Frozen, stunned, dead: a Ghost ends (pushed out), a held key fizzles, a drain stops, a borrowed hold lets go. */
	static void dropHeld(ServerPlayer p) {
		UUID id = p.getUUID();
		long now = now(p.getServer());
		Charge c1 = KEY1.remove(id);
		if (c1 != null && c1.ghost != null) endGhost(p, c1.ghost, now);
		if (KEY2.remove(id) != null) NetworkHandler.sendBendAnim(p, BendingAnimPacket.NONE);
		DRAINS.remove(id);
		Borrow b = BORROW.get(id);
		if (b != null && b.spentAt < 0 && p.getServer() != null) AuraAbilities.release(p, b.ability, now);
	}

	static void tickAll(MinecraftServer server) {
		tickAll(server, server.getTickCount());
	}

	private static void tickAll(MinecraftServer server, long now) {
		tickCharges(server, KEY1, now, 1);
		tickCharges(server, KEY2, now, 2);
		tickMarks(server, now);
		if (!BORROW.isEmpty()) {
			for (var e : new ArrayList<>(BORROW.entrySet())) {
				Borrow b = e.getValue();
				int grace = branchOf(b.ability) != null ? BRANCH_GRACE : BORROW_GRACE;
				boolean over = b.spentAt >= 0 ? now - b.spentAt > grace : now > b.until;
				if (!over) continue;
				ServerPlayer p = online(server, e.getKey());
				if (p == null) {
					BORROW.remove(e.getKey());
					continue;
				}
				// timed out still held: let go of it first
				if (b.spentAt < 0) AuraAbilities.release(p, b.ability, now);
				endBorrow(p);
			}
		}
		if (!STOLEN.isEmpty()) {
			for (var e : new ArrayList<>(STOLEN.entrySet())) {
				if (now <= e.getValue().until()) continue;
				STOLEN.remove(e.getKey());
				ServerPlayer p = online(server, e.getKey());
				if (p != null) {
					say(p, "The stolen " + e.getValue().name() + " slips away", ChatFormatting.GRAY);
					NetworkHandler.sendFx(p, FxPacket.BLACK, p.getId(), "theft,none");
				}
			}
		}
		if (!RITES.isEmpty()) {
			for (var e : new ArrayList<>(RITES.entrySet())) {
				if (now < e.getValue()) {
					ServerPlayer p = online(server, e.getKey());
					if (p != null && (now - e.getValue()) % 10 == 0) {
						Vec3 c = AuraFx.chest(p);
						AuraFx.particles(p.serverLevel(), AuraFx.dust(BLOOD, 0.9f), c.x, c.y - 0.6, c.z, 3, 0.3, 0.1, 0.3, 0);
						if (!p.isInvisible()) AuraFx.ring(p.serverLevel(), p.getX(), p.getY() + 0.1, p.getZ(), 0.9, AuraFx.dust(HEX, 1.1f), 12);
					}
					continue;
				}
				RITES.remove(e.getKey());
				ServerPlayer p = online(server, e.getKey());
				if (p != null) {
					Mage.sync(p, Mage.data(p), true);
					say(p, "The rite is over", ChatFormatting.DARK_PURPLE);
				}
			}
		}
		// Corruption drains once the forbidden spells stop
		if (!CORRUPT.isEmpty() && now % 10 == 0) {
			double per = Math.max(0, AuraConfig.MAGE_BLACK_CORRUPTION_DECAY_PER_SECOND) / 2.0;
			for (var e : new ArrayList<>(CORRUPT.entrySet())) {
				double[] c = e.getValue();
				if (now - c[1] < Math.max(0, AuraConfig.MAGE_BLACK_CORRUPTION_DECAY_DELAY_TICKS) || c[0] <= 0) continue;
				c[0] = Math.max(0, c[0] - per);
				ServerPlayer p = online(server, e.getKey());
				if (p != null) sendCorruption(p, false);
				if (c[0] <= 0) {
					CORRUPT.remove(e.getKey());
					CORRUPT_SENT.remove(e.getKey());
				}
			}
		}
		if (now % 200 == 0) {
			if (!HEXED.isEmpty()) HEXED.values().removeIf(t -> now > t);
			if (!ARMED.isEmpty()) ARMED.values().removeIf(t -> now > t);
			if (!REARM.isEmpty()) REARM.values().removeIf(t -> now > t);
			if (!GHOST_LOCKOUT.isEmpty()) GHOST_LOCKOUT.values().removeIf(t -> now > t);
			if (!RECOIL.isEmpty()) RECOIL.values().removeIf(t -> now > t);
			if (!BLACKOUT.isEmpty()) BLACKOUT.values().removeIf(t -> now > t);
		}
	}

	private static void tickCharges(MinecraftServer server, Map<UUID, Charge> map, long now, int key) {
		if (map.isEmpty()) return;
		for (var e : new ArrayList<>(map.entrySet())) {
			ServerPlayer p = online(server, e.getKey());
			if (p == null) {
				map.remove(e.getKey());
				continue;
			}
			boolean alive;
			try {
				alive = key == 1 ? tickKey1(p, e.getValue(), now) : tickKey2(p, e.getValue(), now);
			} catch (Exception ex) {
				com.toast.aurapoints.AuraPoints.LOGGER.error("Black Mage key failed", ex);
				Charge c = e.getValue();
				if (c.ghost != null) endGhost(p, c.ghost, now);
				alive = false;
			}
			if (!alive) map.remove(e.getKey());
		}
	}

	/** Logged out: holds end (a Ghost pushes you out first), the stolen spell and the rite go. */
	static void onLogout(ServerPlayer p) {
		UUID id = p.getUUID();
		long now = now(p.getServer());
		Charge c1 = KEY1.remove(id);
		if (c1 != null && c1.ghost != null) endGhost(p, c1.ghost, now);
		Ghost g = GHOSTS.remove(id);
		if (g != null) endGhost(p, g, now);
		GhostState.SERVER.remove(id);
		KEY2.remove(id);
		DRAINS.remove(id);
		STOLEN.remove(id);
		Mark mk = MARKS.remove(id);
		if (mk != null) unmarked(mk);
		endBorrow(p);
		RITES.remove(id);
		ARMED.remove(id);
		RECOIL.remove(id);
		BLACKOUT.remove(id);
	}

	static void onRespawn(ServerPlayer p) {
		onLogout(p);
		UUID id = p.getUUID();
		CORRUPT.remove(id);
		CORRUPT_SENT.remove(id);
		REARM.remove(id);
		GHOST_LOCKOUT.remove(id);
		NetworkHandler.sendFx(p, FxPacket.BLACK, p.getId(), "corrupt,0");
	}

	/** The Black Mage branch was left: everything it had running ends now. */
	static void endBranch(ServerPlayer p) {
		onRespawn(p);
		NetworkHandler.sendFx(p, FxPacket.BLACK, p.getId(), "theft,none");
	}

	static void clearAll() {
		for (UUID id : new ArrayList<>(GHOSTS.keySet())) GhostState.SERVER.remove(id);
		GhostState.SERVER.clear();
		KEY1.clear();
		KEY2.clear();
		GHOSTS.clear();
		GHOST_LOCKOUT.clear();
		DRAINS.clear();
		HEXED.clear();
		ARMED.clear();
		REARM.clear();
		STOLEN.clear();
		BORROW.clear();
		MARKS.clear();
		RITES.clear();
		CORRUPT.clear();
		CORRUPT_SENT.clear();
		RECOIL.clear();
		BLACKOUT.clear();
		lastCurse.clear();
	}

	// ---------------------------------------------------------------
	// Dev test hooks (BlackMageDevTest)
	// ---------------------------------------------------------------

	static Curse devNextCurse;
	private static final Map<UUID, Curse> lastCurse = new HashMap<>();
	/** Dev: count self damage (fake players can't be hurt). */
	public static boolean devFakeHurt;
	public static float devSelfHurt;

	public static void devForceCurse(String name) {
		devNextCurse = name == null ? null : Curse.valueOf(name);
	}

	public static String devLastCurse(ServerPlayer p) {
		Curse c = lastCurse.get(p.getUUID());
		return c == null ? "none" : c.name();
	}

	/** How often each curse came up in {@code n} picks right now ("RECOIL=..,MANA_VOID=.."). */
	public static String devPicks(ServerPlayer p, int n, long now) {
		Map<Curse, Integer> seen = new java.util.EnumMap<>(Curse.class);
		for (Curse c : Curse.values()) seen.put(c, 0);
		for (int i = 0; i < n; i++) {
			Curse c = pick(p, now);
			if (c != null) seen.merge(c, 1, Integer::sum);
		}
		return seen.toString();
	}

	public static void devCorrupt(ServerPlayer p, double amount, long now) {
		corrupt(p, amount, now);
	}

	public static boolean devRecoilPending(ServerPlayer p) {
		return RECOIL.containsKey(p.getUUID());
	}

	public static boolean devBlackedOut(ServerPlayer p, long now) {
		return blackedOut(p, now);
	}

	public static void devHex(LivingEntity e, long now) {
		HEXED.remove(e.getUUID());
		hex(e, now);
	}

	public static boolean devArm(ServerPlayer p, long now) {
		return arm(p, now);
	}

	public static boolean devArmed(ServerPlayer p) {
		return ARMED.containsKey(p.getUUID());
	}

	public static boolean devSwap(ServerPlayer p, long now) {
		return swap(p, now);
	}

	public static boolean devPhase(ServerPlayer p, long now) {
		return phase(p, now);
	}

	public static Vec3 devPhaseSpot(ServerPlayer p, Vec3 start, Vec3 dir) {
		return phaseSpot(p, start, dir);
	}

	public static boolean devSealed(ServerLevel level, AABB box) {
		return sealed(level, box);
	}

	public static boolean devNoClipPress(ServerPlayer p, long now) {
		return noClipPress(p, now);
	}

	public static boolean devBarrierPress(ServerPlayer p, long now) {
		return barrierPress(p, now);
	}

	public static boolean devTheftPress(ServerPlayer p, long now) {
		return theftPress(p, now);
	}

	/** Dev: mark {@code t} straight away (fake players are not in the level, so no lock-on finds them). */
	public static boolean devMarkFrom(ServerPlayer p, LivingEntity t, long now) {
		if (!canAfford(p, Mage.price(p, Ability.THEFT, AuraConfig.MAGE_BLACK_STEAL_COST))) return false;
		return mark(p, t, now);
	}

	public static boolean devBusy(ServerPlayer p) {
		return Mage.busy(p);
	}

	public static boolean devGhost(ServerPlayer p) {
		return GHOSTS.containsKey(p.getUUID());
	}

	public static void devTickAll(MinecraftServer server, long now) {
		tickAll(server, now);
	}

	public static void devFireBolt(ServerPlayer p, long now) {
		fireBolt(p, false, Mage.tipPointed(p), now);
	}

	public static boolean devDrainTick(ServerPlayer p, int t, long now) {
		return drainTick(p, t, Mage.tipPointed(p), now);
	}

	public static void devDrainEnd(ServerPlayer p) {
		drainEnd(p);
	}

	public static String devStolen(ServerPlayer p) {
		Stolen s = STOLEN.get(p.getUUID());
		return s == null ? "none" : s.name();
	}

	public static boolean devBorrowing(ServerPlayer p) {
		return BORROW.containsKey(p.getUUID());
	}

	public static boolean devStealableBy(ServerPlayer p, Ability a) {
		return stealable(a, p);
	}

	public static boolean devBorrowSpent(ServerPlayer p, Ability a) {
		return borrowSpent(p, a);
	}

	public static String devMarked(ServerPlayer p) {
		Mark m = MARKS.get(p.getUUID());
		return m == null ? "none" : m.target.getName().getString();
	}

	public static void devNoteUsed(ServerPlayer p, Ability a) {
		noteUsed(p, a);
	}

	public static boolean devStealable(Ability a) {
		return stealable(a, null);
	}

	public static String devMoveOf(LivingEntity e) {
		MobMove m = moveOf(e);
		return m == null ? "none" : m.name();
	}

	public static boolean devRite(ServerPlayer p, long now) {
		return rite(p, now);
	}

	public static boolean devRiteFree(ServerPlayer p) {
		return riteFree(p);
	}

	public static void devEndBranch(ServerPlayer p) {
		endBranch(p);
	}

	public static void devRespawn(ServerPlayer p) {
		onRespawn(p);
	}
}
