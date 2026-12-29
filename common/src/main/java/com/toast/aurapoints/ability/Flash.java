package com.toast.aurapoints.ability;

import com.toast.aurapoints.AuraPoints;
import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.arena.Arena;
import com.toast.aurapoints.arena.ArenaNpc;
import com.toast.aurapoints.arena.TrainingDummy;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.data.AuraPlayerData;
import com.toast.aurapoints.data.AuraState;
import com.toast.aurapoints.network.BendingAnimPacket;
import com.toast.aurapoints.network.FxPacket;
import com.toast.aurapoints.network.NetworkHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Flash, Thunder's third branch: up to three marked knives, and you are wherever one of them is. The knives are records here, no
 * entities and no items: thrown, stuck in a block or somebody, flying back. The clients draw them (client/FlashKnives,
 * FxPacket.FLASH) and fly them along by the same numbers. All of it hangs on the knives: without one there is little to do.
 */
public final class Flash {

	private Flash() {
	}

	static final int BOLT = 0xFFE347;
	/** A thrown knife goes straight for this many ticks, then it drops (client/FlashKnives flies it the same way). */
	public static final int STRAIGHT = 16;
	public static final double GRAVITY = 0.05;
	/** From a knife's tip to where the Live Wire is tied on. */
	public static final double HILT = 0.6;
	private static final int MAX_FLIGHT = 200;
	/** Everyone this near a knife (or its thrower) is told about it. */
	private static final double SEEN = 160;

	private static final class Knife {
		final int id;
		final ServerLevel level;
		/** The tip, or in somebody ({@link #in}) the place on them, turned with their body; {@link #dir} likewise. */
		Vec3 at, dir;
		Vec3 v = Vec3.ZERO;
		LivingEntity in;
		boolean flying, back, phantom, fan;
		int age;
		float damage;
		/** Last thrown or used, and when the Summon key takes it (0 = not). */
		long used, gone;
		final Set<Integer> hit = new HashSet<>();

		Knife(int id, ServerLevel level) {
			this.id = id;
			this.level = level;
		}

		Vec3 pos() {
			return in == null ? at : in.position().add(at.yRot(-in.yBodyRot * Mth.DEG_TO_RAD));
		}

		/** The ring at its end, HILT behind the tip: where the Live Wire is tied on, clear of the wall. */
		Vec3 hilt() {
			return pos().subtract((in == null ? dir : dir.yRot(-in.yBodyRot * Mth.DEG_TO_RAD)).scale(HILT));
		}

		boolean still() {
			return !flying && !back;
		}
	}

	private static final class State {
		/** The oldest first. */
		final List<Knife> knives = new ArrayList<>();
		LivingEntity tag;
		long tagUntil, divertUntil, arrivalUntil, wireUntil, everywhereUntil;
		final Map<Integer, Long> shocked = new HashMap<>();
		/** The knives a Circuit still has to pass, and the ticks to the next. */
		List<Knife> circuit;
		int nextHop;
		long lastSwing;
		boolean hadSwing;
		/** When a picked up knife may shorten the cooldowns again. */
		long catchFrom;
	}

	private static final Map<UUID, State> STATES = new HashMap<>();
	private static int nextId;

	private static State state(ServerPlayer p) {
		return STATES.computeIfAbsent(p.getUUID(), k -> new State());
	}

	private static long now(ServerPlayer p) {
		return p.getServer() == null ? 0 : p.getServer().getTickCount();
	}

	private static void say(ServerPlayer p, String text, ChatFormatting color) {
		p.displayClientMessage(Component.literal(text).withStyle(color), true);
	}

	private static boolean no(ServerPlayer p, String why) {
		say(p, why, ChatFormatting.GRAY);
		return false;
	}

	private static void sound(ServerLevel level, Vec3 at, SoundEvent sound, float volume, float pitch) {
		level.playSound(null, at.x, at.y, at.z, sound, SoundSource.PLAYERS, volume, pitch);
	}

	private static void sparks(ServerLevel level, Vec3 at, int n, double spread) {
		AuraFx.particles(level, ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, n, spread, spread, spread, 0.12);
		AuraFx.particles(level, AuraFx.dust(BOLT, 1.0f), at.x, at.y, at.z, n / 2, spread, spread, spread, 0);
	}

	// ---------------------------------------------------------------
	// Telling the clients
	// ---------------------------------------------------------------

	private static void tell(ServerPlayer p, ServerLevel level, Vec3 at, String text) {
		boolean self = false;
		for (ServerPlayer o : level.players()) {
			if (o != p && o.distanceToSqr(at) > SEEN * SEEN && (o.level() != p.level() || o.distanceToSqr(p) > SEEN * SEEN)) continue;
			NetworkHandler.sendFx(o, FxPacket.FLASH, p.getId(), text);
			self |= o == p;
		}
		if (!self) NetworkHandler.sendFx(p, FxPacket.FLASH, p.getId(), text);
	}

	private static void own(ServerPlayer p, String text) {
		NetworkHandler.sendFx(p, FxPacket.FLASH, p.getId(), text);
	}

	private static String xyz(Vec3 v) {
		return String.format(Locale.ROOT, "%.3f,%.3f,%.3f", v.x, v.y, v.z);
	}

	/** "knife,ID,at,dir or velocity,IN,AGE,PHANTOM,GONE". */
	private static void show(ServerPlayer p, Knife k) {
		tell(p, k.level, k.pos(), "knife," + k.id + "," + xyz(k.at) + "," + xyz(k.flying ? k.v : k.dir) + "," + (k.in == null ? -1 : k.in.getId()) + ","
				+ (k.flying ? k.age + 1 : 0) + "," + (k.phantom ? 1 : 0) + "," + (k.gone == 0 ? 0 : Math.max(1, k.gone - now(p))));
	}

	private static void hide(ServerPlayer p, Knife k) {
		tell(p, k.level, k.pos(), "gone," + k.id);
	}

	/** A jagged bolt that stands for a moment. */
	private static void arc(ServerPlayer p, ServerLevel level, Vec3 from, Vec3 to) {
		tell(p, level, from.lerp(to, 0.5), "arc," + xyz(from) + "," + xyz(to));
	}

	// ---------------------------------------------------------------
	// Knives
	// ---------------------------------------------------------------

	/** The way from {@code eye} that is closest to the look, -1 without any. The clients mark the same one. */
	public static int nearest(Vec3 eye, Vec3 look, List<Vec3> spots) {
		int best = -1;
		double dot = -2;
		for (int i = 0; i < spots.size(); i++) {
			Vec3 to = spots.get(i).subtract(eye);
			double d = to.lengthSqr() < 1.0e-6 ? 1 : to.normalize().dot(look);
			if (d <= dot) continue;
			dot = d;
			best = i;
		}
		return best;
	}

	/** The knives they can go to or use: not on their way back, in this world, in reach and in a loaded place. */
	private static List<Knife> usable(ServerPlayer p, State s, double range) {
		List<Knife> out = new ArrayList<>();
		for (Knife k : s.knives) {
			if (!k.back && k.level == p.serverLevel() && k.pos().distanceToSqr(p.position()) <= range * range && k.level.isLoaded(BlockPos.containing(k.pos()))) out.add(k);
		}
		return out;
	}

	private static Knife launch(ServerPlayer p, Vec3 from, Vec3 dir, float damage, boolean fan, boolean phantom) {
		State s = state(p);
		Knife k = new Knife(++nextId, p.serverLevel());
		k.at = from;
		k.dir = dir;
		k.v = dir.scale(Math.max(0.2, AuraConfig.THUNDER_FLASH_KNIFE_SPEED));
		k.flying = true;
		k.damage = damage;
		k.fan = fan;
		k.phantom = phantom;
		k.used = now(p);
		if (!phantom) while (living(s) >= Math.max(1, AuraConfig.THUNDER_FLASH_KNIFE_MAX)) {
			Knife old = s.knives.stream().filter(o -> !o.phantom).findFirst().orElseThrow();
			s.knives.remove(old);
			hide(p, old);
		}
		s.knives.add(k);
		show(p, k);
		return k;
	}

	private static int living(State s) {
		int n = 0;
		for (Knife k : s.knives) if (!k.phantom) n++;
		return n;
	}

	/** One tick of a knife; false = it is gone. */
	private static boolean tick(ServerPlayer p, State s, Knife k, long now) {
		if (k.level != p.serverLevel() || !k.phantom && (now - k.used > Math.max(20, AuraConfig.THUNDER_FLASH_KNIFE_IDLE_TICKS) || k.gone != 0 && now >= k.gone)) {
			sparks(k.level, k.pos(), 6, 0.1);
			return false;
		}
		if (k.back) return comeBack(p, k);
		if (k.flying) return fly(p, k);
		if (k.in != null) {
			// whoever it sat in is gone: it drops where they were
			if (!k.in.isAlive() || k.in.isRemoved() || k.in.level() != k.level) drop(p, k, k.in.level() == k.level ? k.pos() : p.position().add(0, 1, 0));
			return true;
		}
		// the block it sat in is gone
		if ((now + k.id) % 10 == 0) {
			BlockPos in = BlockPos.containing(k.at.add(k.dir.scale(0.1)));
			if (k.level.isLoaded(in) && k.level.getBlockState(in).getCollisionShape(k.level, in).isEmpty()) {
				drop(p, k, k.at.subtract(k.dir.scale(0.3)));
				return true;
			}
		}
		return !caught(p, k, now);
	}

	private static void drop(ServerPlayer p, Knife k, Vec3 at) {
		k.at = at;
		k.in = null;
		k.dir = new Vec3(0, -1, 0);
		k.v = Vec3.ZERO;
		k.flying = true;
		k.age = STRAIGHT;
		show(p, k);
	}

	private static boolean fly(ServerPlayer p, Knife k) {
		if (++k.age > MAX_FLIGHT || k.at.y < k.level.getMinBuildHeight() - 16 || !k.level.isLoaded(BlockPos.containing(k.at))) return false;
		if (k.age > STRAIGHT) k.v = k.v.add(0, -GRAVITY, 0);
		Vec3 to = k.at.add(k.v);
		BlockHitResult wall = k.level.clip(new ClipContext(k.at, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		if (wall.getType() != HitResult.Type.MISS) to = wall.getLocation();
		// one that only drops hurts nobody
		if (k.v.length() > 0.8) {
			var struck = ProjectileUtil.getEntityHitResult(k.level, p, k.at, to, new AABB(k.at, to).inflate(1), e -> Handhelds.enemy(p, e), 0.3f);
			if (struck != null && struck.getEntity() instanceof LivingEntity e) {
				if (k.fan) e.invulnerableTime = 0;
				HitOrigin.flying(e, k.v.normalize());
				Handhelds.hurt(p, e, k.damage);
				Vec3 at = struck.getLocation();
				sparks(k.level, at, 8, 0.15);
				sound(k.level, at, AuraSounds.PLAYER_ATTACK_STRONG.value(), 0.8f, 1.5f);
				if (k.phantom) return false;
				if (!e.isAlive()) {
					drop(p, k, at);
					return true;
				}
				float turn = e.yBodyRot * Mth.DEG_TO_RAD;
				// where it went in, on their body and not beside it
				double half = e.getBbWidth() / 2;
				Vec3 off = at.subtract(e.position());
				k.at = new Vec3(Mth.clamp(off.x, -half, half) * 0.75, Mth.clamp(off.y, 0.1, e.getBbHeight()), Mth.clamp(off.z, -half, half) * 0.75).yRot(turn);
				k.dir = k.v.normalize().yRot(turn);
				k.in = e;
				k.flying = false;
				show(p, k);
				return true;
			}
		}
		if (wall.getType() != HitResult.Type.MISS) {
			if (k.phantom) return false;
			k.dir = k.v.normalize();
			k.at = to;
			k.flying = false;
			k.age = 0;
			sparks(k.level, to, 6, 0.05);
			sound(k.level, to, AuraSounds.AMETHYST_CLUSTER_HIT.value(), 1.0f, 1.7f);
			sound(k.level, to, AuraSounds.WOOD_HIT.value(), 0.7f, 1.6f);
			show(p, k);
			return true;
		}
		k.at = to;
		return true;
	}

	/** Knife Catch: walking up to a knife that sticks in a block picks it up (sneak to leave it); some cooldown comes back. */
	private static boolean caught(ServerPlayer p, Knife k, long now) {
		State s = state(p);
		// it is needed where it is
		if (now < s.wireUntil || now < s.everywhereUntil) return false;
		if (now - k.used < 15 || p.isShiftKeyDown() || p.isSpectator() || !AuraAbilities.hasAbility(AuraState.get(p.getServer()).getOrCreate(p.getUUID()), Ability.KNIFE_CATCH)) return false;
		if (!p.getBoundingBox().inflate(0.45, 0.3, 0.45).contains(k.at.subtract(k.dir.scale(0.3)))) return false;
		if (now >= s.catchFrom) for (Ability a : List.of(Ability.MARKED_KNIFE, Ability.FLASH, Ability.DIVERT)) {
			s.catchFrom = now + Math.max(0, AuraConfig.THUNDER_FLASH_CATCH_EVERY_TICKS);
			int left = AuraAbilities.cooldownTicksLeft(p, a, now);
			if (left > 0) AuraAbilities.setCooldown(p, a, Math.max(0, left - Math.max(0, AuraConfig.THUNDER_FLASH_CATCH_TICKS)), now);
		}
		sound(k.level, p.position(), AuraSounds.ARMOR_EQUIP_CHAIN.value(), 0.9f, 1.8f);
		sound(k.level, p.position(), AuraSounds.EXPERIENCE_ORB_PICKUP.value(), 0.35f, 1.7f);
		sparks(k.level, k.at, 5, 0.1);
		return true;
	}

	// ---------------------------------------------------------------
	// Key 1: Marked Knife, Tag, Fan
	// ---------------------------------------------------------------

	static boolean knife(ServerPlayer p, long now) {
		if (!AuraAbilities.checkCooldown(p, Ability.MARKED_KNIFE, Ability.MARKED_KNIFE.cooldownTicks(), now)) return false;
		hurl(p, 1, AuraConfig.THUNDER_FLASH_KNIFE_DAMAGE);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_THUNDERBOLT, 0);
		AuraAbilities.startCooldown(p, Ability.MARKED_KNIFE, AuraConfig.THUNDER_FLASH_KNIFE_COOLDOWN_TICKS, now);
		return true;
	}

	/** Fan: all of them at once, spread to the sides. */
	static boolean fan(ServerPlayer p, long now) {
		if (!AuraAbilities.checkCooldown(p, Ability.MARKED_KNIFE, Ability.MARKED_KNIFE.cooldownTicks(), now)) return false;
		hurl(p, Math.max(1, AuraConfig.THUNDER_FLASH_KNIFE_MAX), AuraConfig.THUNDER_FLASH_FAN_DAMAGE);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_LIGHT, 0);
		AuraAbilities.startCooldown(p, Ability.MARKED_KNIFE, AuraConfig.THUNDER_FLASH_FAN_COOLDOWN_TICKS, now);
		return true;
	}

	private static void hurl(ServerPlayer p, int n, float damage) {
		ServerLevel level = p.serverLevel();
		Vec3 hand = Light.pointingHand(p), eye = p.getEyePosition(), aim = Handhelds.aim(p, 48);
		// right in front of a wall the hand is already in it: from the eyes then
		if (eye.distanceTo(aim) < 1.5 || level.clip(new ClipContext(eye, hand, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getType() != HitResult.Type.MISS) hand = eye;
		Vec3 to = aim.subtract(hand), dir = to.lengthSqr() < 0.01 ? p.getLookAngle() : to.normalize();
		// to the sides of the view, also when looking up or down
		Vec3 side = Vec3.directionFromRotation(0, p.getYRot() + 90);
		List<Vec3> images = everywhere(p, now(p)) ? images(p) : List.of();
		for (int i = 0; i < n; i++) {
			double off = Math.tan(Math.toRadians((i - (n - 1) / 2.0) * AuraConfig.THUNDER_FLASH_FAN_DEGREES));
			launch(p, hand, dir.add(side.scale(off)).normalize(), damage, n > 1, false);
		}
		for (Vec3 at : images) {
			LivingEntity e = closest(p, at, 20, true);
			launch(p, at, e == null ? dir : AuraFx.chest(e).subtract(at).normalize(), AuraConfig.THUNDER_FLASH_ULT_DAMAGE, true, true);
		}
		sound(level, hand, AuraSounds.TRIDENT_THROW.value(), 0.9f, n > 1 ? 1.5f : 1.8f);
		sound(level, hand, AuraSounds.ARMOR_EQUIP_CHAIN.value(), 0.7f, 1.7f);
	}

	static boolean canMove(LivingEntity e) {
		return !TimeScale.isBoss(e) && !(e instanceof ArenaNpc) && !(e instanceof ArmorStand);
	}

	private static boolean ally(ServerPlayer p, LivingEntity e) {
		return e != p && e.isAlive() && (Light.friend(p, e) || e instanceof OwnableEntity pet && p.getUUID().equals(pet.getOwnerUUID()) || Summoner.ownerOf(e) == p);
	}

	/** Tag: the ally at the crosshair, else the enemy there. Only you are told. */
	static boolean tag(ServerPlayer p, long now) {
		if (!AuraAbilities.checkCooldown(p, Ability.MARKED_KNIFE, Ability.MARKED_KNIFE.cooldownTicks(), now)) return false;
		LivingEntity e = aimedAt(p, Math.max(2, AuraConfig.THUNDER_FLASH_TAG_RANGE));
		if (e == null) return no(p, "Look at somebody to tag them.");
		if (!canMove(e)) return no(p, "Too mighty to be moved.");
		State s = state(p);
		s.tag = e;
		s.tagUntil = now + Math.max(20, AuraConfig.THUNDER_FLASH_TAG_TICKS);
		own(p, "tag," + e.getId() + "," + AuraConfig.THUNDER_FLASH_TAG_TICKS);
		p.playNotifySound(AuraSounds.AMETHYST_BLOCK_CHIME.value(), SoundSource.PLAYERS, 0.8f, 1.8f);
		say(p, "Tagged: " + e.getDisplayName().getString(), ChatFormatting.YELLOW);
		AuraAbilities.startCooldown(p, Ability.MARKED_KNIFE, AuraConfig.THUNDER_FLASH_TAG_COOLDOWN_TICKS, now);
		return true;
	}

	/** The one nearest the crosshair in plain sight; an ally (looser aim) goes before any enemy. */
	private static LivingEntity aimedAt(ServerPlayer p, double range) {
		Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
		LivingEntity best = null;
		boolean bestAlly = false;
		double off = Double.MAX_VALUE;
		for (LivingEntity e : p.serverLevel().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(range + 1), e -> e != p && e.isAlive() && !e.isSpectator())) {
			boolean ally = ally(p, e);
			if (bestAlly && !ally || !ally && !Handhelds.enemy(p, e)) continue;
			// to them the way they can be seen: along their whole height
			double along = AuraFx.chest(e).subtract(eye).dot(look);
			if (along < 0 || along > range) continue;
			Vec3 at = eye.add(look.scale(along));
			Vec3 body = new Vec3(e.getX(), Mth.clamp(at.y, e.getY(), e.getY() + e.getBbHeight()), e.getZ());
			double miss = at.distanceTo(body) - e.getBbWidth() / 2;
			if (miss > (ally ? 1.5 : 0.7) || ally == bestAlly && miss >= off || !sees(p.serverLevel(), p, eye, AuraFx.chest(e)) && !sees(p.serverLevel(), p, eye, e.getEyePosition())) continue;
			best = e;
			bestAlly = ally;
			off = miss;
		}
		return best;
	}

	static boolean sees(ServerLevel level, ServerPlayer p, Vec3 from, Vec3 to) {
		return level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getType() == HitResult.Type.MISS;
	}

	// ---------------------------------------------------------------
	// Going there
	// ---------------------------------------------------------------

	/** Nobody jumps into a fight in the arena, or out of one. */
	static boolean sameGround(LivingEntity who, Vec3 to) {
		if (!Arena.in(who)) return true;
		return ring(who.position()) == ring(to) && pit(who.position()) == pit(to);
	}

	private static boolean ring(Vec3 at) {
		double x = at.x - 0.5, z = at.z - Arena.RING_Z - 0.5;
		return x * x + z * z <= Arena.RING_R * Arena.RING_R;
	}

	private static boolean pit(Vec3 at) {
		double x = at.x - 0.5, z = at.z - Arena.SPAR_Z - 0.5;
		return x * x + z * z <= (Arena.SPAR_R + 1) * (Arena.SPAR_R + 1);
	}

	static boolean fits(LivingEntity who, Vec3 feet) {
		ServerLevel level = (ServerLevel) who.level();
		return level.getWorldBorder().isWithinBounds(BlockPos.containing(feet)) && level.noCollision(who, who.getDimensions(who.getPose()).makeBoundingBox(feet));
	}

	private static final double[] UP = {-1, -0.5, 0.02, 0.3, 0.6, 1, -1.6, -1.95};

	/** Where you stand when you are at this knife, or null: behind whoever it sits in, else right beside it and never beyond the wall. */
	private static Vec3 spot(ServerPlayer p, Knife k) {
		if (k.in != null) return behind(p, k.in);
		Vec3 at = k.at.subtract(k.dir.scale(k.flying ? 0 : 0.15)), out = new Vec3(-k.dir.x, 0, -k.dir.z);
		out = out.lengthSqr() < 1.0e-4 ? Vec3.ZERO : out.normalize();
		for (double away : out == Vec3.ZERO ? new double[]{0} : new double[]{0.8, 0.45, 0.35, 0, 1.2}) for (double up : UP) {
			Vec3 feet = at.add(out.scale(away)).add(0, up, 0);
			if (stand(p, at, feet)) return feet;
		}
		for (int i = 0; i < 8; i++) for (double up : UP) {
			Vec3 feet = at.add(new Vec3(0.55, up, 0).yRot(i * Mth.PI / 4));
			if (stand(p, at, feet)) return feet;
		}
		return null;
	}

	static boolean stand(ServerPlayer p, Vec3 at, Vec3 feet) {
		return fits(p, feet) && sees(p.serverLevel(), p, at, new Vec3(feet.x, Mth.clamp(at.y, feet.y + 0.1, feet.y + 1.7), feet.z)) && sameGround(p, feet);
	}

	private static Vec3 behind(ServerPlayer p, LivingEntity e) {
		Vec3 mid = AuraFx.chest(e);
		double far = e.getBbWidth() / 2 + 0.9;
		for (int turn : new int[]{180, 140, 220, 90, 270, 45, 315, 0}) for (double up : new double[]{0.02, 0.5, 1.02, -0.5, -1}) {
			Vec3 feet = e.position().add(Vec3.directionFromRotation(0, e.yBodyRot + turn).scale(far)).add(0, up, 0);
			if (fits(p, feet) && sees(p.serverLevel(), p, mid, feet.add(0, 0.9, 0)) && sameGround(p, feet)) return feet;
		}
		return fits(p, e.position()) && sameGround(p, e.position()) ? e.position() : null;
	}

	static void move(LivingEntity e, Vec3 to, float yaw, float pitch) {
		if (e.isPassenger()) e.stopRiding();
		if (e instanceof ServerPlayer p) p.teleportTo(p.serverLevel(), to.x, to.y, to.z, yaw, pitch);
		else e.teleportTo(to.x, to.y, to.z);
		// a fake player's connection ignores it
		if (e.position().distanceToSqr(to) > 1.0e-3) e.moveTo(to.x, to.y, to.z, yaw, pitch);
		e.fallDistance = 0;
		e.setDeltaMovement(Vec3.ZERO);
		e.hurtMarked = true;
	}

	/** At the knife: the bolt you came as, and the knife back in your hand (in the Ultimate it stays). */
	private static boolean arrive(ServerPlayer p, State s, Knife k, boolean turn) {
		Vec3 to = spot(p, k);
		if (to == null) return false;
		ServerLevel level = p.serverLevel();
		Vec3 from = AuraFx.chest(p);
		float yaw = p.getYRot(), pitch = p.getXRot();
		if (turn && k.in != null) {
			Vec3 d = k.in.getEyePosition().subtract(to.add(0, p.getEyeHeight(), 0));
			yaw = (float) (Mth.atan2(-d.x, d.z) * Mth.RAD_TO_DEG);
			pitch = (float) Mth.clamp(-Mth.atan2(d.y, d.horizontalDistance()) * Mth.RAD_TO_DEG, -60, 60);
		}
		move(p, to, yaw, pitch);
		Vec3 there = AuraFx.chest(p);
		arc(p, level, from, there);
		sparks(level, from, 16, 0.35);
		sparks(level, there, 6, 0.35);
		sound(level, from, AuraSounds.FIREWORK_ROCKET_BLAST.value(), 0.7f, 1.8f);
		sound(level, there, AuraSounds.LIGHTNING_BOLT_IMPACT.value(), 0.45f, 1.9f);
		sound(level, there, AuraSounds.FIREWORK_ROCKET_TWINKLE.value(), 0.5f, 1.8f);
		if (everywhere(p, now(p))) k.used = now(p);
		else {
			s.knives.remove(k);
			hide(p, k);
		}
		return true;
	}

	/** Arrival: the first hit after you went somewhere. */
	private static void arrived(ServerPlayer p, State s) {
		if (AuraAbilities.hasAbility(AuraState.get(p.getServer()).getOrCreate(p.getUUID()), Ability.ARRIVAL)) s.arrivalUntil = now(p) + Math.max(1, AuraConfig.THUNDER_FLASH_ARRIVAL_TICKS);
	}

	/** A hit of theirs (AuraPoints.applyAttackerBonuses). */
	public static float onHit(ServerPlayer p, LivingEntity victim, float amount) {
		State s = STATES.get(p.getUUID());
		if (s == null || s.arrivalUntil == 0 || amount <= 0 || victim == p) return amount;
		boolean on = now(p) < s.arrivalUntil;
		s.arrivalUntil = 0;
		if (!on) return amount;
		sparks((ServerLevel) victim.level(), AuraFx.chest(victim), 14, 0.3);
		sound((ServerLevel) victim.level(), victim.position(), AuraSounds.PLAYER_ATTACK_CRIT.value(), 0.9f, 1.4f);
		return amount * (float) (1 + Math.max(0, AuraConfig.THUNDER_FLASH_ARRIVAL_DAMAGE));
	}

	// ---------------------------------------------------------------
	// Key 2: Flash, Switch, Circuit
	// ---------------------------------------------------------------

	static boolean flash(ServerPlayer p, long now) {
		if (!AuraAbilities.checkCooldown(p, Ability.FLASH, Ability.FLASH.cooldownTicks(), now)) return false;
		State s = state(p);
		if (living(s) == 0) return no(p, "No knife out.");
		List<Knife> knives = usable(p, s, Math.max(4, AuraConfig.THUNDER_FLASH_RANGE));
		knives.removeIf(k -> k.phantom);
		if (knives.isEmpty()) return no(p, "Your knives are too far away.");
		Knife k = knives.get(nearest(p.getEyePosition(), p.getLookAngle(), knives.stream().map(Knife::pos).toList()));
		if (!arrive(p, s, k, true)) return no(p, "No room at that knife.");
		arrived(p, s);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_DASH, 0);
		AuraAbilities.startCooldown(p, Ability.FLASH, AuraConfig.THUNDER_FLASH_COOLDOWN_TICKS, now);
		return true;
	}

	/** Switch: you and the one you tagged, or who carries a knife of yours, change places. */
	static boolean swap(ServerPlayer p, long now) {
		if (!AuraAbilities.checkCooldown(p, Ability.FLASH, Ability.FLASH.cooldownTicks(), now)) return false;
		State s = state(p);
		double range = Math.max(4, AuraConfig.THUNDER_FLASH_SWITCH_RANGE);
		List<LivingEntity> marked = new ArrayList<>();
		if (s.tag != null) marked.add(s.tag);
		for (Knife k : s.knives) if (k.in != null && !k.back && !marked.contains(k.in)) marked.add(k.in);
		if (marked.isEmpty()) return no(p, "Nobody is marked. Tag somebody, or put a knife in them.");
		marked.removeIf(e -> e.level() != p.level() || e.distanceToSqr(p) > range * range || e.isSpectator());
		if (marked.isEmpty()) return no(p, "They are too far away.");
		marked.removeIf(e -> !canMove(e));
		if (marked.isEmpty()) return no(p, "Too mighty to be moved.");
		LivingEntity e = marked.get(nearest(p.getEyePosition(), p.getLookAngle(), marked.stream().map(AuraFx::chest).toList()));
		Vec3 mine = p.position(), theirs = e.position();
		if (!sameGround(p, theirs) || !sameGround(e, mine)) return no(p, "Not from here.");
		Vec3 to = fits(p, theirs) ? theirs : null;
		if (to == null || !fits(e, mine)) return no(p, "No room to switch.");
		ServerLevel level = p.serverLevel();
		Vec3 a = AuraFx.chest(p), b = AuraFx.chest(e);
		float yaw = e.getYRot(), pitch = e.getXRot();
		move(p, to, p.getYRot(), p.getXRot());
		move(e, mine, yaw, pitch);
		for (Knife k : s.knives) if (k.in == e) k.used = now;
		arc(p, level, a, b);
		sparks(level, a, 18, 0.35);
		sparks(level, b, 18, 0.35);
		sound(level, a, AuraSounds.LIGHTNING_BOLT_IMPACT.value(), 0.45f, 1.7f);
		sound(level, b, AuraSounds.LIGHTNING_BOLT_IMPACT.value(), 0.45f, 1.9f);
		sound(level, b, AuraSounds.CHORUS_FRUIT_TELEPORT.value(), 0.5f, 1.7f);
		arrived(p, s);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_VOID, 1);
		AuraAbilities.startCooldown(p, Ability.FLASH, AuraConfig.THUNDER_FLASH_SWITCH_COOLDOWN_TICKS, now);
		return true;
	}

	/** A Circuit is at the next knife every this many ticks. */
	private static final int HOP = 4;

	static boolean circuit(ServerPlayer p, long now) {
		if (!AuraAbilities.checkCooldown(p, Ability.FLASH, Ability.FLASH.cooldownTicks(), now)) return false;
		State s = state(p);
		if (living(s) == 0) return no(p, "No knife out.");
		List<Knife> left = usable(p, s, Math.max(4, AuraConfig.THUNDER_FLASH_RANGE)), order = new ArrayList<>();
		left.removeIf(k -> k.phantom);
		if (left.isEmpty()) return no(p, "Your knives are too far away.");
		if (left.stream().allMatch(k -> spot(p, k) == null)) return no(p, "No room at your knives.");
		// always on to the nearest one left
		Vec3 at = p.position();
		while (!left.isEmpty()) {
			Vec3 from = at;
			Knife next = left.stream().min(java.util.Comparator.comparingDouble(k -> k.pos().distanceToSqr(from))).orElseThrow();
			left.remove(next);
			order.add(next);
			at = next.pos();
		}
		s.circuit = order;
		s.nextHop = 1;
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_CHIDORI, 0);
		AuraAbilities.startCooldown(p, Ability.FLASH, AuraConfig.THUNDER_FLASH_CIRCUIT_COOLDOWN_TICKS, now);
		return true;
	}

	private static void hop(ServerPlayer p, State s) {
		if (--s.nextHop > 0) return;
		s.nextHop = HOP;
		while (!s.circuit.isEmpty()) {
			Knife k = s.circuit.remove(0);
			if (!s.knives.contains(k) || k.back || !k.level.isLoaded(BlockPos.containing(k.pos())) || !arrive(p, s, k, false)) continue;
			ServerLevel level = p.serverLevel();
			Vec3 c = AuraFx.chest(p);
			for (LivingEntity e : Handhelds.enemies(p, level, c, Math.max(1, AuraConfig.THUNDER_FLASH_CIRCUIT_RADIUS))) {
				if (!sees(level, p, c, AuraFx.chest(e))) continue;
				e.invulnerableTime = 0;
				Handhelds.hurt(p, e, AuraConfig.THUNDER_FLASH_CIRCUIT_DAMAGE);
			}
			AuraFx.particles(level, ParticleTypes.SWEEP_ATTACK, c.x, c.y, c.z, 3, 0.8, 0.2, 0.8, 0);
			sound(level, c, AuraSounds.PLAYER_ATTACK_SWEEP.value(), 0.9f, 1.5f);
			if (!s.circuit.isEmpty()) return;
			break;
		}
		if (s.circuit.isEmpty()) {
			s.circuit = null;
			arrived(p, s);
		}
	}

	// ---------------------------------------------------------------
	// Key 3: Divert, Recall, Live Wire
	// ---------------------------------------------------------------

	static boolean divert(ServerPlayer p, long now) {
		if (!AuraAbilities.checkCooldown(p, Ability.DIVERT, Ability.DIVERT.cooldownTicks(), now)) return false;
		State s = state(p);
		if (living(s) == 0) return no(p, "No knife out.");
		s.divertUntil = now + Math.max(1, AuraConfig.THUNDER_FLASH_DIVERT_TICKS);
		tell(p, p.serverLevel(), p.position(), "divert," + AuraConfig.THUNDER_FLASH_DIVERT_TICKS);
		sound(p.serverLevel(), p.position(), AuraSounds.BEACON_POWER_SELECT.value(), 0.6f, 1.9f);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_VANISH, 0);
		AuraAbilities.startCooldown(p, Ability.DIVERT, AuraConfig.THUNDER_FLASH_DIVERT_COOLDOWN_TICKS, now);
		return true;
	}

	/** A hit on somebody (AuraPoints): true = it never reaches them, it comes out at one of their knives. */
	public static boolean diverts(LivingEntity victim, DamageSource source, float amount) {
		if (!(victim instanceof ServerPlayer p) || amount <= 0) return false;
		State s = STATES.get(p.getUUID());
		if (s == null || s.divertUntil == 0 || now(p) >= s.divertUntil) return false;
		if (source.getEntity() == null && source.getDirectEntity() == null || source.getEntity() == p || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return false;
		// somebody it sits in, else somebody next to one, else the nearest
		Knife out = null;
		LivingEntity hit = null;
		for (Knife k : usable(p, s, SEEN)) {
			if (k.phantom) continue;
			LivingEntity e = k.in != null && Handhelds.enemy(p, k.in) ? k.in : closest(p, k.pos(), Math.max(0.5, AuraConfig.THUNDER_FLASH_DIVERT_RADIUS), false);
			if (out == null || e != null && (hit == null || k.in == e && out.in != hit)) {
				out = k;
				hit = e;
			}
		}
		if (out == null) return false;
		s.divertUntil = 0;
		out.used = now(p);
		ServerLevel level = p.serverLevel();
		Vec3 at = out.pos();
		tell(p, level, p.position(), "divert,0");
		arc(p, level, AuraFx.chest(p), at);
		sparks(level, AuraFx.chest(p), 14, 0.35);
		sparks(level, at, 24, 0.4);
		sound(level, p.position(), AuraSounds.AMETHYST_CLUSTER_BREAK.value(), 1.0f, 1.6f);
		sound(level, at, AuraSounds.LIGHTNING_BOLT_IMPACT.value(), 0.7f, 1.5f);
		LivingEntity target = hit;
		float damage = Math.min(amount, Math.max(0, AuraConfig.THUNDER_FLASH_DIVERT_MAX));
		// a tick later: not inside the hit that is being called off
		if (target != null) AuraFx.later(p.getServer(), 1, () -> {
			if (!target.isAlive() || p.isRemoved() || target.level() != p.level()) return;
			target.invulnerableTime = 0;
			HitOrigin.mark(target, at);
			Handhelds.hurt(p, target, damage);
		});
		return true;
	}

	/** Recall: they fly to your hand through everything and cut who is in the way. */
	static boolean recall(ServerPlayer p, long now) {
		if (!AuraAbilities.checkCooldown(p, Ability.DIVERT, Ability.DIVERT.cooldownTicks(), now)) return false;
		State s = state(p);
		List<Knife> out = usable(p, s, SEEN);
		out.removeIf(k -> k.phantom);
		if (out.isEmpty()) return no(p, "No knife out.");
		for (Knife k : out) {
			k.at = k.pos();
			k.in = null;
			k.flying = false;
			k.back = true;
			k.age = 0;
			tell(p, k.level, k.at, "back," + k.id + "," + xyz(k.at) + "," + String.format(Locale.ROOT, "%.2f", AuraConfig.THUNDER_FLASH_RECALL_SPEED));
			sparks(k.level, k.at, 6, 0.1);
			sound(k.level, k.at, AuraSounds.AMETHYST_CLUSTER_HIT.value(), 0.9f, 1.9f);
		}
		sound(p.serverLevel(), p.position(), AuraSounds.TRIDENT_RETURN.value(), 1.0f, 1.6f);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_VOID, 0);
		AuraAbilities.startCooldown(p, Ability.DIVERT, AuraConfig.THUNDER_FLASH_RECALL_COOLDOWN_TICKS, now);
		return true;
	}

	private static boolean comeBack(ServerPlayer p, Knife k) {
		Vec3 to = AuraFx.chest(p).subtract(k.at);
		double speed = Math.max(0.5, AuraConfig.THUNDER_FLASH_RECALL_SPEED);
		if (++k.age > MAX_FLIGHT) return false;
		Vec3 next = to.length() <= speed ? AuraFx.chest(p) : k.at.add(to.normalize().scale(speed)), from = k.at;
		for (LivingEntity e : k.level.getEntitiesOfClass(LivingEntity.class, new AABB(from, next).inflate(1), e -> !k.hit.contains(e.getId()) && Handhelds.enemy(p, e))) {
			AABB body = e.getBoundingBox().inflate(0.45);
			if (!body.contains(from) && body.clip(from, next).isEmpty()) continue;
			k.hit.add(e.getId());
			e.invulnerableTime = 0;
			HitOrigin.mark(e, from);
			if (Handhelds.hurt(p, e, AuraConfig.THUNDER_FLASH_RECALL_DAMAGE)) sound(k.level, e.position(), AuraSounds.PLAYER_ATTACK_SWEEP.value(), 0.7f, 1.8f);
			sparks(k.level, AuraFx.chest(e), 6, 0.2);
		}
		k.at = next;
		if (to.length() > speed) return true;
		sound(k.level, next, AuraSounds.ARMOR_EQUIP_CHAIN.value(), 0.8f, 1.8f);
		return false;
	}

	static boolean wire(ServerPlayer p, long now) {
		if (!AuraAbilities.checkCooldown(p, Ability.DIVERT, Ability.DIVERT.cooldownTicks(), now)) return false;
		State s = state(p);
		if (lines(p, s).isEmpty()) return no(p, living(s) < 2 ? "It takes two knives." : "Your knives are too far apart.");
		s.wireUntil = now + Math.max(1, AuraConfig.THUNDER_FLASH_WIRE_TICKS);
		s.shocked.clear();
		for (Knife k : s.knives) k.used = now;
		sendWire(p, s, now);
		sound(p.serverLevel(), p.position(), AuraSounds.TRIDENT_THUNDER.value(), 0.5f, 1.9f);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_STORM_EYE, 0);
		AuraAbilities.startCooldown(p, Ability.DIVERT, AuraConfig.THUNDER_FLASH_WIRE_COOLDOWN_TICKS, now);
		return true;
	}

	private static void sendWire(ServerPlayer p, State s, long now) {
		tell(p, p.serverLevel(), p.position(), "wire," + Math.max(0, s.wireUntil - now) + "," + String.format(Locale.ROOT, "%.1f", AuraConfig.THUNDER_FLASH_WIRE_LENGTH));
	}

	private static List<Vec3[]> lines(ServerPlayer p, State s) {
		List<Vec3[]> out = new ArrayList<>();
		List<Knife> knives = usable(p, s, SEEN);
		knives.removeIf(k -> k.phantom);
		for (int i = 0; i < knives.size(); i++) for (int j = i + 1; j < knives.size(); j++) {
			Vec3 a = knives.get(i).hilt(), b = knives.get(j).hilt();
			if (a.distanceTo(b) <= AuraConfig.THUNDER_FLASH_WIRE_LENGTH) out.add(new Vec3[]{a, b});
		}
		return out;
	}

	private static void tickWire(ServerPlayer p, State s, long now) {
		if (now >= s.wireUntil) {
			s.wireUntil = 0;
			s.shocked.clear();
			return;
		}
		ServerLevel level = p.serverLevel();
		for (Vec3[] l : lines(p, s)) {
			if (now % 12 == 0) sound(level, l[0].lerp(l[1], 0.5), AuraSounds.BEACON_AMBIENT.value(), 0.5f, 2.0f);
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(l[0], l[1]).inflate(1), e -> Handhelds.enemy(p, e))) {
				if (s.shocked.getOrDefault(e.getId(), 0L) > now) continue;
				AABB body = e.getBoundingBox().inflate(0.2);
				var at = body.contains(l[0]) ? java.util.Optional.of(l[0]) : body.clip(l[0], l[1]);
				if (at.isEmpty()) continue;
				s.shocked.put(e.getId(), now + Math.max(1, AuraConfig.THUNDER_FLASH_WIRE_EVERY_TICKS));
				HitOrigin.mark(e, at.get());
				if (!Handhelds.hurt(p, e, AuraConfig.THUNDER_FLASH_WIRE_DAMAGE)) continue;
				if (!TimeScale.isBoss(e)) e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, Math.max(1, AuraConfig.THUNDER_FLASH_WIRE_SLOW_TICKS), 2, false, true));
				sparks(level, at.get(), 12, 0.25);
				sound(level, at.get(), AuraSounds.LIGHTNING_BOLT_IMPACT.value(), 0.35f, 2.0f);
			}
		}
	}

	// ---------------------------------------------------------------
	// Everywhere at Once
	// ---------------------------------------------------------------

	private static boolean everywhere(ServerPlayer p, long now) {
		State s = STATES.get(p.getUUID());
		return s != null && now < s.everywhereUntil;
	}

	public static boolean isEverywhere(ServerPlayer p) {
		return everywhere(p, now(p));
	}

	static boolean everywhereAtOnce(ServerPlayer p, long now) {
		if (!AuraAbilities.checkCooldown(p, Ability.EVERYWHERE_AT_ONCE, Ability.EVERYWHERE_AT_ONCE.cooldownTicks(), now)) return false;
		State s = state(p);
		if (everywhere(p, now)) return false;
		if (living(s) == 0) return no(p, "Throw a knife first: you will stand at every one.");
		s.everywhereUntil = now + Math.max(20, AuraConfig.THUNDER_FLASH_ULT_TICKS);
		ServerLevel level = p.serverLevel();
		for (Knife k : s.knives) {
			k.used = now;
			k.gone = 0;
			if (!k.phantom) arc(p, level, AuraFx.chest(p), k.pos());
		}
		tell(p, level, p.position(), "all," + AuraConfig.THUNDER_FLASH_ULT_TICKS);
		sparks(level, AuraFx.chest(p), 40, 0.5);
		sound(level, p.position(), AuraSounds.TRIDENT_THUNDER.value(), 1.2f, 1.5f);
		sound(level, p.position(), AuraSounds.ILLUSIONER_MIRROR_MOVE.value(), 1.0f, 1.5f);
		ImpactFeel.frame(p, AuraFx.chest(p), 6, BOLT, 60);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_ULTIMATE, Ultimates.variant(Ability.EVERYWHERE_AT_ONCE));
		NetworkHandler.sendTitle(p, Component.empty(), Component.literal("⚡ " + Ability.EVERYWHERE_AT_ONCE.displayName + " ⚡").withStyle(t -> t.withColor(BOLT).withBold(true)), 3, 26, 8);
		AuraAbilities.markUsed(p, Ability.EVERYWHERE_AT_ONCE, now);
		return true;
	}

	/** The middle of every afterimage: one at each knife that has landed. */
	private static List<Vec3> images(ServerPlayer p) {
		List<Vec3> out = new ArrayList<>();
		for (Knife k : usable(p, state(p), SEEN)) if (!k.phantom && k.still()) out.add(k.pos().subtract(k.in == null ? k.dir.scale(0.4) : Vec3.ZERO));
		return out;
	}

	/** You swung (hit or not): every afterimage strikes who is next to it, nobody twice for one swing. */
	private static void swing(ServerPlayer p, State s, long now) {
		if (now - s.lastSwing < Math.max(1, AuraConfig.THUNDER_FLASH_ULT_SWING_TICKS)) return;
		s.lastSwing = now;
		Set<LivingEntity> struck = new HashSet<>();
		for (Vec3 at : images(p)) {
			ServerLevel level = p.serverLevel();
			LivingEntity best = null;
			double near = Double.MAX_VALUE;
			for (LivingEntity e : Handhelds.enemies(p, level, at, Math.max(1, AuraConfig.THUNDER_FLASH_ULT_REACH))) {
				double d = AuraFx.chest(e).distanceToSqr(at);
				if (d >= near || struck.contains(e) || !sees(level, p, at, AuraFx.chest(e))) continue;
				near = d;
				best = e;
			}
			if (best == null) continue;
			struck.add(best);
			best.invulnerableTime = 0;
			HitOrigin.mark(best, at);
			Handhelds.hurt(p, best, AuraConfig.THUNDER_FLASH_ULT_DAMAGE);
			Vec3 c = AuraFx.chest(best);
			AuraFx.particles(level, ParticleTypes.SWEEP_ATTACK, c.x, c.y, c.z, 1, 0, 0, 0, 0);
			sparks(level, c, 8, 0.25);
			sound(level, c, AuraSounds.PLAYER_ATTACK_STRONG.value(), 0.8f, 1.6f);
		}
	}

	/** AttackEntityEvent: a real hit always counts as a swing. */
	public static void onAttack(ServerPlayer p) {
		State s = STATES.get(p.getUUID());
		if (s != null && now(p) < s.everywhereUntil) swing(p, s, now(p));
	}

	private static LivingEntity closest(ServerPlayer p, Vec3 at, double r, boolean seen) {
		LivingEntity best = null;
		double near = Double.MAX_VALUE;
		for (LivingEntity e : p.serverLevel().getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(r), e -> Handhelds.enemy(p, e))) {
			double d = e.getBoundingBox().distanceToSqr(at);
			if (d > r * r || d >= near || seen && !sees(p.serverLevel(), p, at, AuraFx.chest(e))) continue;
			near = d;
			best = e;
		}
		return best;
	}

	// ---------------------------------------------------------------
	// Summon key, ticks, leaving
	// ---------------------------------------------------------------

	/** The Summon key: the knives fade (THUNDER_FLASH_CLEAR_TICKS). False = none out that is not fading already, the key does its other things. */
	public static boolean clearKey(ServerPlayer p) {
		State s = STATES.get(p.getUUID());
		if (s == null) return false;
		long until = now(p) + Math.max(1, AuraConfig.THUNDER_FLASH_CLEAR_TICKS);
		boolean any = false;
		for (Knife k : s.knives) {
			if (k.phantom || k.back || k.gone != 0) continue;
			k.gone = until;
			any = true;
			show(p, k);
		}
		if (!any) return false;
		p.playNotifySound(AuraSounds.BEACON_DEACTIVATE.value(), SoundSource.PLAYERS, 0.4f, 1.9f);
		say(p, "Your knives fade in " + AuraAbilities.fmt(AuraConfig.THUNDER_FLASH_CLEAR_TICKS / 20f) + "s.", ChatFormatting.YELLOW);
		return true;
	}

	public static void tickAll(MinecraftServer server) {
		if (STATES.isEmpty()) return;
		long now = server.getTickCount();
		for (UUID id : new ArrayList<>(STATES.keySet())) {
			State s = STATES.get(id);
			ServerPlayer p = Handhelds.player(server, id);
			if (s == null) continue;
			if (p == null || p.isRemoved()) {
				STATES.remove(id);
				continue;
			}
			try {
				AuraPlayerData data = AuraState.get(server).getOrCreate(id);
				if (!p.isAlive() || data.aura != AuraType.THUNDER || Branch.current(data) != Branch.FLASH || data.locked || AuraAbilities.allLocked) drop(p, s);
				else tick(p, s, now);
			} catch (Exception e) {
				AuraPoints.LOGGER.error("Flash failed", e);
				STATES.remove(id);
			}
		}
	}

	private static void tick(ServerPlayer p, State s, long now) {
		if (s.circuit != null) hop(p, s);
		for (Knife k : new ArrayList<>(s.knives)) {
			if (!s.knives.contains(k) || tick(p, s, k, now)) continue;
			s.knives.remove(k);
			hide(p, k);
		}
		if (s.wireUntil != 0) tickWire(p, s, now);
		if (s.tag != null && (now >= s.tagUntil || !s.tag.isAlive() || s.tag.isRemoved() || s.tag.level() != p.level())) {
			s.tag = null;
			own(p, "tag,-1,0");
		}
		if (s.everywhereUntil != 0) {
			if (p.swinging && p.swingTime <= 0) swing(p, s, now);
			if (now >= s.everywhereUntil) {
				s.everywhereUntil = 0;
				for (Vec3 at : images(p)) sparks(p.serverLevel(), at, 14, 0.4);
				tell(p, p.serverLevel(), p.position(), "all,0");
				sound(p.serverLevel(), p.position(), AuraSounds.BEACON_DEACTIVATE.value(), 0.7f, 1.8f);
			}
		}
		// what lasts is repeated for whoever comes near later
		if (now % 20 == 0) {
			if (!s.knives.isEmpty()) own(p, "range," + String.format(Locale.ROOT, "%.1f", AuraConfig.THUNDER_FLASH_RANGE));
			for (Knife k : s.knives) if (!k.back) show(p, k);
			if (s.wireUntil > now) sendWire(p, s, now);
			if (s.everywhereUntil > now) tell(p, p.serverLevel(), p.position(), "all," + (s.everywhereUntil - now));
			if (s.tag != null) own(p, "tag," + s.tag.getId() + "," + (s.tagUntil - now));
		}
		if (s.knives.isEmpty() && s.tag == null && s.divertUntil <= now && s.arrivalUntil <= now && s.everywhereUntil <= now && s.circuit == null) STATES.remove(p.getUUID());
	}

	/** Another branch, dead or gone: everything of this one goes. */
	private static void drop(ServerPlayer p, State s) {
		for (Knife k : s.knives) hide(p, k);
		own(p, "tag,-1,0");
		tell(p, p.serverLevel(), p.position(), "over");
		STATES.remove(p.getUUID());
	}

	/** Stunned or frozen: a Circuit ends where you are. */
	static void breakHolds(ServerPlayer p) {
		State s = STATES.get(p.getUUID());
		if (s != null) s.circuit = null;
	}

	public static void forget(ServerPlayer p) {
		State s = STATES.get(p.getUUID());
		if (s != null) drop(p, s);
	}

	public static void clearAll() {
		STATES.clear();
	}

	/** For the dev test: "knives 3 (1 flying, 1 in somebody), tag .., divert .., wire .., everywhere ..". */
	public static String devState(ServerPlayer p) {
		State s = state(p);
		long now = now(p);
		return String.format(Locale.ROOT, "knives %d (%d flying, %d in somebody), tag %s, divert %s, wire %s, everywhere %s", living(s), s.knives.stream().filter(k -> k.flying && !k.phantom).count(),
				s.knives.stream().filter(k -> k.in != null).count(), s.tag == null ? "none" : s.tag.getType().toShortString(), s.divertUntil > now, s.wireUntil > now, s.everywhereUntil > now);
	}

	/** Dev test only: this fake player's knives tick as well. */
	public static void devPlayer(ServerPlayer p) {
		Handhelds.devPlayer = p;
	}

	/** Dev test only: where they are, the oldest first. */
	public static List<Vec3> devKnives(ServerPlayer p) {
		return state(p).knives.stream().filter(k -> !k.phantom).map(Knife::pos).toList();
	}

	/** Dev test only: as if nobody had touched them for that long. */
	public static void devAge(ServerPlayer p, int ticks) {
		for (Knife k : state(p).knives) k.used -= ticks;
	}
}
