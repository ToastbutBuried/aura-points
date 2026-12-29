package com.toast.aurapoints.ability;

import com.toast.aurapoints.AuraPoints;
import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.data.AuraPlayerData;
import com.toast.aurapoints.data.AuraState;
import com.toast.aurapoints.entity.IronForm;
import com.toast.aurapoints.item.IronShardItem;
import com.toast.aurapoints.network.BendingAnimPacket;
import com.toast.aurapoints.network.NetworkHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterials;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Ironbound, Earth's third branch: metal pulled out of the ground. Up to EARTH_IRON_SHARDS_MAX shards orbit you, each one a
 * bit of armor, and every ability spends or borrows them: Metal Cable (pulls you to a block; sneak chains an enemy to a
 * block, either end first; charged slings you on), Shard Volley (a shard a tap; sneak calls the stuck ones back, charged throws all as
 * one lance), Iron Grip (roots a target; sneak = a dome that stops projectiles, charged = crushes). The Ultimate is
 * Thousand Blades. Living Metal (the refill) and Magnetism (more damage against metal armor) are always on.
 * Everything seen is an {@link IronForm}; nothing is placed or broken.
 */
public final class Ironbound {

	private Ironbound() {
	}

	private static final BlockState IRON = Blocks.IRON_BLOCK.defaultBlockState(), SOIL = Blocks.DIRT.defaultBlockState();
	private static final ResourceLocation ARMOR = ResourceLocation.fromNamespaceAndPath("aurapoints", "earth_iron_shards");

	/** A player's metal: {@code shards()} are theirs right now, {@code borrowed} of them are in a cable or a chain (they come back). */
	private static final class Metal {
		/** One entry per shard: how worn it is (a throw = {@link #unit()}, a hit with it in the hand = 1), the freshest first. */
		final List<Integer> thrown = new ArrayList<>();
		int borrowed, refill, idle;
		IronForm orbit;
		Hand hand;

		int shards() {
			return thrown.size();
		}

		int free() {
			return Math.max(0, shards() - borrowed);
		}

		void add(int times) {
			if (shards() >= max()) return;
			int i = 0;
			while (i < thrown.size() && thrown.get(i) <= times) i++;
			thrown.add(i, times);
		}

		/** Takes {@code n} shards away, the most worn first, and says how worn they are. */
		List<Integer> take(int n) {
			List<Integer> last = thrown.subList(Math.max(0, shards() - n), shards()), out = new ArrayList<>(last);
			last.clear();
			return out;
		}
	}

	/** What one throw wears a shard. */
	private static int unit() {
		return Math.max(1, AuraConfig.EARTH_IRON_SHARD_MELEE_HITS);
	}

	/** Worn as far as a shard can be: it shatters. */
	private static boolean spent(int worn) {
		return AuraConfig.EARTH_IRON_SHARD_THROWS > 0 && worn >= AuraConfig.EARTH_IRON_SHARD_THROWS * unit();
	}

	/** How a shard looks: 0 fresh, 1 worn, 2 the next throw is its last. */
	private static int wear(int worn) {
		return AuraConfig.EARTH_IRON_SHARD_THROWS <= 0 || worn <= 0 ? 0 : spent(worn + unit()) ? 2 : 1;
	}

	private static void shatter(ServerLevel level, Vec3 at, int n) {
		crumbs(level, at, IRON, 6 + 6 * n, 0.15);
		crumbs(level, at, Blocks.RAW_IRON_BLOCK.defaultBlockState(), 6 + 6 * n, 0.15);
		sound(level, at, AuraSounds.CHAIN_BREAK, 0.9f, 0.6f);
		sound(level, at, AuraSounds.IRON_GOLEM_DAMAGE, 0.5f, 1.7f);
	}

	/** DEV ONLY: shards that were thrown this often. */
	public static void devWorn(ServerPlayer p, int... thrown) {
		devShards(p, 0);
		for (int t : thrown) metal(p).add(t * unit());
	}

	/** DEV ONLY: how often each of the player's shards was thrown. */
	public static List<Integer> devThrown(ServerPlayer p) {
		return metal(p).thrown.stream().map(t -> t / unit()).toList();
	}

	private static final Map<UUID, Metal> METAL = new HashMap<>();

	private static int max() {
		return Mth.clamp(AuraConfig.EARTH_IRON_SHARDS_MAX, 1, 12);
	}

	/** Shards this player has ready (dev tests, the HUD). */
	public static int shards(ServerPlayer p) {
		Metal m = METAL.get(p.getUUID());
		return m == null ? 0 : m.free();
	}

	private static Metal metal(ServerPlayer p) {
		return METAL.computeIfAbsent(p.getUUID(), k -> new Metal());
	}

	/** DEV ONLY: hands the (fake) player {@code n} shards and lets the ticks find them (they are not in the player list). */
	public static void devShards(ServerPlayer p, int n) {
		Handhelds.devPlayer = p;
		Metal m = metal(p);
		m.thrown.clear();
		for (int i = Mth.clamp(n, 0, max()); i > 0; i--) m.add(0);
	}

	/** DEV ONLY: the armor the shards give, and how many forms this player has in the world. */
	public static double devArmor(ServerPlayer p) {
		AttributeInstance inst = p.getAttribute(Attributes.ARMOR);
		AttributeModifier mod = inst == null ? null : inst.getModifier(ARMOR);
		return mod == null ? 0 : mod.amount();
	}

	public static int devForms(ServerPlayer p) {
		int n = 0;
		for (Entity e : p.serverLevel().getAllEntities()) if (e instanceof IronForm f && !f.isRemoved() && f.ownerId() == p.getId()) n++;
		return n;
	}

	/** DEV ONLY: the Ultimate for a player without the awakening. */
	public static boolean devBlades(ServerPlayer p) {
		Handhelds.devPlayer = p;
		return thousandBlades(p, p.getServer().getTickCount());
	}

	// ---------------------------------------------------------------
	// Shared
	// ---------------------------------------------------------------

	private static void sound(ServerLevel level, Vec3 at, Holder<SoundEvent> sound, float volume, float pitch) {
		level.playSound(null, at.x, at.y, at.z, sound.value(), SoundSource.PLAYERS, volume, pitch);
	}

	private static void crumbs(ServerLevel level, Vec3 at, BlockState block, int count, double spread) {
		AuraFx.particles(level, new BlockParticleOption(ParticleTypes.BLOCK, block), at.x, at.y, at.z, count, spread, spread, spread, 0.05);
	}

	private static void say(ServerPlayer p, String text) {
		p.displayClientMessage(Component.literal(text).withStyle(ChatFormatting.GRAY), true);
	}

	private static IronForm form(ServerLevel level, ServerPlayer owner, int kind, Vec3 at) {
		IronForm f = AuraPoints.IRON_FORM.get().create(level);
		if (f == null) throw new IllegalStateException("iron_form could not be made");
		f.setKind(kind);
		f.setOwnerId(owner.getId());
		f.setPos(at.x, at.y, at.z);
		return f;
	}

	private static void drop(IronForm f) {
		if (f != null) f.discard();
	}

	/** True with at least {@code n} free shards; else says so. */
	private static boolean needs(ServerPlayer p, int n) {
		if (metal(p).free() >= n) return true;
		say(p, n == 1 ? "You have no shards left - stand on natural ground to pull up more." : "That takes " + n + " shards - stand on natural ground to pull up more.");
		return false;
	}

	/** The mob or player under the crosshair within {@code range} (walls block it), or null. */
	private static LivingEntity aimed(ServerPlayer p, double range) {
		Vec3 eye = p.getEyePosition();
		Vec3 to = p.level().clip(new ClipContext(eye, eye.add(p.getLookAngle().scale(range)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getLocation();
		var hit = ProjectileUtil.getEntityHitResult(p.level(), p, eye, to, new AABB(eye, to).inflate(1.0), e -> Handhelds.enemy(p, e), 0.5f);
		return hit != null && hit.getEntity() instanceof LivingEntity l ? l : null;
	}

	/** The block face under the crosshair within {@code range}, or null. */
	private static BlockHitResult block(ServerPlayer p, double range) {
		Vec3 eye = p.getEyePosition();
		BlockHitResult hit = p.level().clip(new ClipContext(eye, eye.add(p.getLookAngle().scale(range)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		return hit.getType() == HitResult.Type.BLOCK ? hit : null;
	}

	/** A hit of a volley: several can land on one target within its hit immunity. */
	/** The point on the crosshair's line where it meets a block or an enemy. ({@link Handhelds#aim} gives an enemy's feet: half the shards dug into the floor.) */
	private static Vec3 crosshair(ServerPlayer p, double range) {
		Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
		return eye.add(look.scale(Mth.clamp(Handhelds.aim(p, range).subtract(eye).dot(look), 1, range)));
	}

	private static void cut(ServerPlayer p, LivingEntity e, Vec3 from, float damage) {
		e.invulnerableTime = 0;
		HitOrigin.mark(e, from);
		Vec3 before = e.getDeltaMovement();
		if (!Handhelds.hurt(p, e, damage)) return;
		// only a nudge: full knockback from the first shard would throw them out of the way of the rest
		e.setDeltaMovement(before.add(e.getDeltaMovement().subtract(before).scale(0.15)));
	}

	private static boolean solid(ServerLevel level, BlockPos pos) {
		return !level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
	}

	// ---------------------------------------------------------------
	// Metal Cable: the pull
	// ---------------------------------------------------------------

	private static final class Cable {
		final UUID owner;
		final ServerLevel level;
		final IronForm form;
		final Vec3 to;
		final BlockPos block;
		/** {@code grace}: ticks in which getting no closer is fine (it first has to turn them round). */
		final int borrowed, limit, grace;
		final boolean sling;
		final Set<Entity> rammed = new HashSet<>();
		int t, stuck, ending;
		double best = Double.MAX_VALUE;

		Cable(UUID owner, ServerLevel level, IronForm form, Vec3 to, BlockPos block, int borrowed, boolean sling, int limit, int grace) {
			this.owner = owner;
			this.level = level;
			this.form = form;
			this.to = to;
			this.block = block;
			this.borrowed = borrowed;
			this.sling = sling;
			this.limit = limit;
			this.grace = grace;
		}
	}

	private static final Map<UUID, Cable> CABLES = new HashMap<>();

	/** Lifted up a wall at the end of a pull: a push along {@code dir} once the feet are over the edge at {@code ledge}. */
	private record Climb(ServerLevel level, double ledge, Vec3 dir, double push, int until) {
	}

	private static final Map<UUID, Climb> CLIMBS = new HashMap<>();

	/** The top of the wall right in front (lowest place to stand on, up to the climb height above the feet), or NaN. */
	private static double ledge(ServerPlayer p, Vec3 dir) {
		ServerLevel level = p.serverLevel();
		double feet = p.getY(), most = AuraConfig.EARTH_IRON_CABLE_CLIMB;
		for (double ahead = 0.6; ahead < 1.7; ahead += 0.5) {
			BlockPos.MutableBlockPos at = BlockPos.containing(p.position().add(dir.scale(ahead))).mutable();
			double top = Double.NaN;
			for (int y = Mth.floor(feet); y <= feet + most; y++) {
				var shape = level.getBlockState(at.setY(y)).getCollisionShape(level, at);
				if (!shape.isEmpty()) top = y + shape.max(Direction.Axis.Y);
				else if (!Double.isNaN(top) && level.getBlockState(at.setY(y + 1)).getCollisionShape(level, at).isEmpty()) break;
			}
			if (Double.isNaN(top)) continue;
			// the top has to be in reach, with room to stand on it and nothing over the head on the way
			double up = top - feet;
			AABB box = p.getBoundingBox().deflate(0.05, 0, 0.05);
			AABB there = box.move(dir.x * (ahead + 0.2), up + 0.05, dir.z * (ahead + 0.2));
			return up > 0.1 && up <= most && level.noCollision(p, box.move(0, 0.05, 0).expandTowards(0, up, 0)) && level.noCollision(p, there) ? top : Double.NaN;
		}
		return Double.NaN;
	}

	/** The upward speed that carries a player {@code height} blocks high. */
	private static double lift(ServerPlayer p, double height) {
		double g = Math.max(0.01, p.getGravity());
		for (double v = 0.48; v < 1.6; v += 0.02) {
			double y = 0;
			for (double s = v; s > 0; s = (s - g) * 0.98) y += s;
			if (y >= height) return v;
		}
		return 1.6;
	}

	/** Just off a cable: the way it pulled, and until when a jump still counts. */
	private record Off(Vec3 dir, double speed, int until) {
	}

	private static final Map<UUID, Off> OFF = new HashMap<>();

	/** The jump key during the pull, or right after it while still in the air: off the chain, up, with most of the speed. Once per cable. */
	public static void jump(ServerPlayer p) {
		if (AuraConfig.EARTH_IRON_CABLE_JUMP <= 0 || !p.isAlive() || Stun.isStunned(p) || IceSpike.isFrozen(p) || Reactions.isRooted(p)) return;
		int now = p.getServer().getTickCount();
		Cable c = CABLES.get(p.getUUID());
		Off off = OFF.get(p.getUUID());
		Vec3 dir;
		double speed;
		if (c != null && c.ending == 0) {
			// not before the chain has bitten
			if (c.t < 4) return;
			dir = c.to.subtract(p.position().add(0, p.getBbHeight() * 0.6, 0)).normalize();
			speed = cableSpeed(c.sling);
			endCable(p, c);
		} else if (off != null && now <= off.until && !p.onGround()) {
			dir = off.dir;
			speed = off.speed * 0.4;
		} else {
			return;
		}
		OFF.remove(p.getUUID());
		CLIMBS.remove(p.getUUID());
		double up = AuraConfig.EARTH_IRON_CABLE_JUMP + Math.max(0, dir.y) * speed * 0.4;
		Vec3 flat = new Vec3(dir.x, 0, dir.z);
		if (flat.lengthSqr() > 1.0e-4) {
			// a wall in front with its edge in reach: over it, not along it
			double ledge = ledge(p, flat.normalize());
			if (!Double.isNaN(ledge)) {
				up = Math.max(up, lift(p, ledge - p.getY() + 0.3));
				CLIMBS.put(p.getUUID(), new Climb(p.serverLevel(), ledge, flat.normalize(), 0.2, now + 25));
			}
		}
		p.setDeltaMovement(dir.x * speed * 0.8, up, dir.z * speed * 0.8);
		p.hurtMarked = true;
		Earth.safeFall(p);
		ServerLevel level = p.serverLevel();
		crumbs(level, p.position(), IRON, 14, 0.2);
		sound(level, p.position(), AuraSounds.CHAIN_BREAK, 1.1f, 0.8f);
		sound(level, p.position(), AuraSounds.TRIDENT_THROW, 0.9f, 1.3f);
	}

	private static boolean tickClimb(MinecraftServer server, UUID id, Climb c) {
		ServerPlayer p = Handhelds.player(server, id);
		if (p == null || !p.isAlive() || p.serverLevel() != c.level || server.getTickCount() > c.until || pulling(p)) return false;
		if (p.getY() < c.ledge) return true;
		p.setDeltaMovement(c.dir.x * c.push, 0.15, c.dir.z * c.push);
		p.hurtMarked = true;
		return false;
	}

	private static double reach(int shards) {
		return Math.max(2, AuraConfig.EARTH_IRON_CABLE_RANGE_BASE + AuraConfig.EARTH_IRON_CABLE_RANGE_PER_SHARD * shards);
	}

	/** /aura cooldowns off: cables and chains have no length limit. Not the Training Hall's free cooldowns: practice keeps the real reach. */
	private static boolean endless(ServerPlayer p) {
		return AuraState.get(p.getServer()).cooldownsDisabled;
	}

	/** How far an endless cable can look: to the edge of the loaded chunks (a longer ray would load more of them), at most 512 blocks. */
	private static double sight(ServerPlayer p) {
		Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
		double d = 0;
		while (d < 512) {
			Vec3 at = eye.add(look.scale(d + 4));
			if (!p.serverLevel().hasChunk(Mth.floor(at.x) >> 4, Mth.floor(at.z) >> 4)) break;
			d += 4;
		}
		return Math.max(2, d);
	}

	/** Whether a cable is pulling this player right now. */
	public static boolean pulling(ServerPlayer p) {
		Cable c = CABLES.get(p.getUUID());
		return c != null && c.ending == 0;
	}

	/** The key pressed during a pull (NetworkHandler): acts at once, no charging. A Slingshot stays one. */
	public static void pressPulling(ServerPlayer p, long now) {
		Cable c = CABLES.get(p.getUUID());
		if (c != null) AuraAbilities.tryActivate(p, Ability.METAL_CABLE, now, c.sling ? CastMode.CHARGED : CastMode.TAP);
	}

	/** The block a cable would bite into with {@code n} shards, or null. */
	private static BlockHitResult cableBlock(ServerPlayer p, int n, boolean sling) {
		return block(p, endless(p) ? sight(p) : reach(n) * (sling ? AuraConfig.EARTH_IRON_SLING_RANGE_FACTOR : 1));
	}

	/**
	 * Metal Cable; CHARGED = Slingshot (further, faster, past the block, ramming whoever is in the way). Again during the
	 * pull: with no block in reach under the crosshair it lets go (always); at another block it goes there instead, with
	 * the speed you have (only while cooldowns are switched off).
	 */
	static boolean cable(ServerPlayer p, long now, CastMode mode) {
		boolean sling = mode == CastMode.CHARGED, pulling = pulling(p);
		Cable old = CABLES.get(p.getUUID());
		if (pulling) {
			// the Echo blessing's second cast is no press of theirs
			if (WaveEcho.on()) return false;
			BlockHitResult to = cableBlock(p, old.borrowed, old.sling);
			if (to == null) {
				// the speed they have carries them on
				Earth.safeFall(p);
				endCable(p, old);
				OFF.put(p.getUUID(), new Off(old.to.subtract(p.position()).normalize(), cableSpeed(old.sling), p.getServer().getTickCount() + 12));
				sound(old.level, p.position(), AuraSounds.CHAIN_BREAK, 0.8f, 1.3f);
				AuraAbilities.markOnly = true;
				return true;
			}
			if (endless(p) && to.getBlockPos().equals(old.block)) return false;
		}
		if (!AuraAbilities.checkCooldown(p, Ability.METAL_CABLE, AuraConfig.EARTH_IRON_CABLE_COOLDOWN_TICKS, now)) return false;
		if (pulling && !endless(p)) return false;
		Metal m = metal(p);
		// the shards of a cable that is still out are thrown again
		int n = m.free() + (old == null ? 0 : old.borrowed);
		if (n < 1 && !needs(p, 1)) return false;
		BlockHitResult hit = cableBlock(p, n, sling);
		if (hit == null) {
			say(p, endless(p) ? "No block in sight for the cable." : "No block in reach for the cable (" + Math.round(reach(n)) + " blocks with " + n + " shards).");
			return false;
		}
		if (old != null) {
			m.borrowed = Math.max(0, m.borrowed - old.borrowed);
			old.form.setState(IronForm.SECOND);
			AuraFx.later(p.getServer(), 6, old.form::discard);
			Earth.safeFall(p);
		}
		// a chain still waiting for its other end is let go
		Lock waiting = LOCKS.get(p.getUUID());
		if (waiting != null && !waiting.done()) letGo(p, waiting);
		ServerLevel level = p.serverLevel();
		IronForm f = form(level, p, IronForm.LINK, p.position());
		f.setEndA(p.getId(), p.position());
		f.setEndB(-1, hit.getLocation());
		f.setCount(0);
		level.addFreshEntity(f);
		m.borrowed += n;
		// time enough for the whole way, however long
		int limit = Math.max(60, 20 + (int) (hit.getLocation().distanceTo(p.position()) / cableSpeed(sling) * 1.5));
		CABLES.put(p.getUUID(), new Cable(p.getUUID(), level, f, hit.getLocation(), hit.getBlockPos(), n, sling, limit, pulling ? 14 : 0));
		sound(level, p.position(), AuraSounds.CHAIN_PLACE, 1.2f, sling ? 0.6f : 0.8f);
		sound(level, p.position(), AuraSounds.TRIDENT_THROW, 0.8f, 0.7f);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_EARTH, 3);
		Casts.used(p, Ability.METAL_CABLE, now, mode);
		return true;
	}

	private static double cableSpeed(boolean sling) {
		return Math.max(0.2, AuraConfig.EARTH_IRON_CABLE_SPEED) * (sling ? AuraConfig.EARTH_IRON_SLING_SPEED_FACTOR : 1);
	}

	private static void endCable(ServerPlayer p, Cable c) {
		if (c.ending > 0) return;
		c.ending = 1;
		c.form.setState(IronForm.SECOND);
		sound(c.level, c.to, AuraSounds.CHAIN_BREAK, 0.9f, 1.2f);
	}

	/** Returns false when it is over. */
	private static boolean tickCable(MinecraftServer server, Cable c) {
		ServerPlayer p = Handhelds.player(server, c.owner);
		Metal m = METAL.get(c.owner);
		if (p == null || m == null || !p.isAlive() || p.serverLevel() != c.level) {
			if (m != null) m.borrowed = Math.max(0, m.borrowed - c.borrowed);
			drop(c.form);
			return false;
		}
		c.form.keepAlive();
		c.form.setPos(p.getX(), p.getY(), p.getZ());
		c.t++;
		if (c.ending > 0) {
			if (c.ending++ < 6) return true;
			m.borrowed = Math.max(0, m.borrowed - c.borrowed);
			drop(c.form);
			return false;
		}
		if (c.t < 4) return true;
		if (c.t == 4) {
			// it bites
			crumbs(c.level, c.to, c.level.getBlockState(c.block).isAir() ? IRON : c.level.getBlockState(c.block), 14, 0.15);
			crumbs(c.level, p.position().add(p.getLookAngle().scale(0.8)).add(0, 1.2, 0), SOIL, 8, 0.15);
			sound(c.level, c.to, AuraSounds.CHAIN_HIT, 1.4f, 0.7f);
			sound(c.level, c.to, AuraSounds.ANVIL_LAND, 0.35f, 1.7f);
			p.stopRiding();
		}
		if (Stun.isStunned(p) || IceSpike.isFrozen(p) || Reactions.isRooted(p) || !solid(c.level, c.block)) {
			endCable(p, c);
			return true;
		}
		Vec3 body = p.position().add(0, p.getBbHeight() * 0.6, 0), pull = c.to.subtract(body);
		double d = pull.length();
		double speed = cableSpeed(c.sling);
		Vec3 dir = pull.scale(1 / Math.max(0.01, d));
		// no closer for a few ticks (a ledge, a wall in between): that is as far as it goes
		boolean turning = c.t < c.grace;
		c.stuck = turning || d < c.best - 0.08 ? 0 : c.stuck + 1;
		c.best = turning ? d : Math.min(c.best, d);
		Earth.safeFall(p);
		if (c.sling) ram(p, c);
		if (d < (c.sling ? 2.4 : 1.5) || c.t > c.limit || c.stuck > 5) {
			// arriving: a hop up onto the ledge; the sling throws you on instead
			Vec3 v = c.sling ? dir.scale(speed * 0.95).add(0, 0.55, 0) : new Vec3(dir.x * 0.25, 0.48, dir.z * 0.25);
			// below the edge of a wall: enough lift to get over it
			Vec3 flat = new Vec3(dir.x, 0, dir.z);
			if (flat.lengthSqr() < 0.01) flat = new Vec3(p.getLookAngle().x, 0, p.getLookAngle().z);
			flat = flat.normalize();
			double ledge = ledge(p, flat);
			if (!Double.isNaN(ledge)) {
				v = new Vec3(v.x, Math.max(v.y, lift(p, ledge - p.getY() + 0.3)), v.z);
				CLIMBS.put(p.getUUID(), new Climb(c.level, ledge, flat, c.sling ? speed * 0.7 : 0.2, server.getTickCount() + 25));
			}
			p.setDeltaMovement(v);
			p.hurtMarked = true;
			OFF.put(p.getUUID(), new Off(dir, speed, server.getTickCount() + 12));
			endCable(p, c);
			return true;
		}
		double ease = Math.min(1, (c.t - 3) / 4.0);
		p.setDeltaMovement(p.getDeltaMovement().scale(1 - ease).add(dir.scale(speed * ease)).add(0, 0.04, 0));
		p.hurtMarked = true;
		if (c.t % 3 == 0) sound(c.level, p.position(), AuraSounds.CHAIN_PLACE, 0.5f, 1.3f + c.t * 0.02f);
		return true;
	}

	private static void ram(ServerPlayer p, Cable c) {
		for (LivingEntity e : c.level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(0.7), e -> Handhelds.enemy(p, e))) {
			if (!c.rammed.add(e)) continue;
			cut(p, e, p.position(), AuraConfig.EARTH_IRON_SLING_DAMAGE);
			Vec3 v = p.getDeltaMovement();
			e.setDeltaMovement(v.x * 0.9, 0.45, v.z * 0.9);
			e.hurtMarked = true;
			crumbs(c.level, AuraFx.chest(e), IRON, 12, 0.25);
			sound(c.level, e.position(), AuraSounds.IRON_GOLEM_DAMAGE, 1.0f, 0.8f);
		}
	}

	// ---------------------------------------------------------------
	// Metal Cable: the chain (sneak)
	// ---------------------------------------------------------------

	/** An enemy and a block, locked one after the other in either order; the chain runs to the owner's hand until both are. */
	private static final class Lock {
		final UUID owner;
		final ServerLevel level;
		final IronForm form;
		final int borrowed;
		LivingEntity target;
		Vec3 anchor;
		BlockPos block;
		int waited, held, ending, hold;

		Lock(UUID owner, ServerLevel level, IronForm form, int borrowed) {
			this.owner = owner;
			this.level = level;
			this.form = form;
			this.borrowed = borrowed;
		}

		boolean done() {
			return target != null && anchor != null;
		}
	}

	private static final Map<UUID, Lock> LOCKS = new HashMap<>();

	/** Whether this player's chain has a first end waiting (dev tests). */
	public static boolean chainWaiting(ServerPlayer p) {
		Lock k = LOCKS.get(p.getUUID());
		return k != null && !k.done() && k.ending == 0;
	}

	/** Whether this mob or player hangs on an Ironbound's chain (dev tests). */
	public static boolean chained(LivingEntity e) {
		for (Lock k : LOCKS.values()) if (k.done() && k.ending == 0 && k.target == e) return true;
		return false;
	}

	static boolean chain(ServerPlayer p, long now) {
		if (!AuraAbilities.checkCooldown(p, Ability.METAL_CABLE, AuraConfig.EARTH_IRON_CABLE_COOLDOWN_TICKS, now)) return false;
		Lock k = LOCKS.get(p.getUUID());
		if (k != null && (k.done() || k.ending > 0)) return false;
		if (k == null && !needs(p, 1)) return false;
		double range = endless(p) ? sight(p) : reach(k == null ? metal(p).free() : metal(p).shards());
		ServerLevel level = p.serverLevel();
		LivingEntity enemy = k != null && k.target != null ? null : aimed(p, range);
		BlockHitResult hit = enemy != null || k != null && k.anchor != null ? null : block(p, range);
		if (enemy == null && hit == null) {
			say(p, k == null ? "Aim at an enemy or a block to lock the chain onto." : k.target != null ? "Now aim at a block." : "Now aim at an enemy.");
			return false;
		}
		Vec3 at = enemy != null ? AuraFx.chest(enemy) : hit.getLocation();
		if (k == null) {
			Metal m = metal(p);
			int n = Math.min(m.free(), 3);
			m.borrowed += n;
			IronForm f = form(level, p, IronForm.LINK, p.position());
			f.setCount(0);
			f.setEndA(p.getId(), p.position());
			f.setEndB(enemy == null ? -1 : enemy.getId(), at);
			level.addFreshEntity(f);
			k = new Lock(p.getUUID(), level, f, n);
			LOCKS.put(p.getUUID(), k);
		} else {
			Vec3 other = k.target != null ? AuraFx.chest(k.target) : k.anchor;
			if (!endless(p) && other.distanceTo(at) > AuraConfig.EARTH_IRON_CHAIN_LENGTH) {
				say(p, "The chain only reaches " + AuraAbilities.fmt((float) AuraConfig.EARTH_IRON_CHAIN_LENGTH) + " blocks from one end to the other.");
				return false;
			}
			k.form.setEndA(enemy == null ? -1 : enemy.getId(), at);
		}
		if (enemy != null) k.target = enemy;
		else {
			k.anchor = at;
			k.block = hit.getBlockPos();
		}
		sound(level, at, AuraSounds.CHAIN_HIT, 1.3f, 0.7f);
		sound(level, p.position(), AuraSounds.CHAIN_PLACE, 1.0f, 0.8f);
		crumbs(level, at, IRON, 10, 0.2);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_EARTH, 3);
		if (!k.done()) {
			p.displayClientMessage(Component.literal(enemy != null ? "✦ " + enemy.getName().getString() + " hooked - now aim at a block ✦" : "✦ Block hooked - now aim at an enemy ✦").withStyle(ChatFormatting.GOLD), true);
			AuraAbilities.markOnly = true;
			return true;
		}
		k.hold = k.target instanceof ServerPlayer ? AuraConfig.EARTH_IRON_CHAIN_PLAYER_TICKS : AuraConfig.EARTH_IRON_CHAIN_TICKS;
		k.form.setCount((int) Math.round(AuraConfig.EARTH_IRON_CHAIN_LEASH * 10));
		k.target.stopRiding();
		cut(p, k.target, k.anchor, AuraConfig.EARTH_IRON_CHAIN_DAMAGE);
		sound(level, at, AuraSounds.ANVIL_LAND, 0.4f, 1.4f);
		p.displayClientMessage(Component.literal("✦ " + k.target.getName().getString() + " chained ✦").withStyle(ChatFormatting.GOLD), true);
		Casts.used(p, Ability.METAL_CABLE, now, AuraConfig.EARTH_IRON_CHAIN_COOLDOWN_FACTOR);
		return true;
	}

	private static void letGo(ServerPlayer p, Lock k) {
		if (k.ending > 0) return;
		k.ending = 1;
		k.form.setState(IronForm.SECOND);
		Vec3 at = k.target != null ? AuraFx.chest(k.target) : k.anchor;
		sound(k.level, at, AuraSounds.CHAIN_BREAK, 1.1f, 0.8f);
		crumbs(k.level, at, IRON, 12, 0.25);
	}

	private static boolean tickLock(MinecraftServer server, Lock k) {
		ServerPlayer p = Handhelds.player(server, k.owner);
		Metal m = METAL.get(k.owner);
		if (p == null || m == null || !p.isAlive() || p.serverLevel() != k.level || k.ending > 6) {
			if (m != null) m.borrowed = Math.max(0, m.borrowed - k.borrowed);
			drop(k.form);
			return false;
		}
		k.form.keepAlive();
		Vec3 middle = k.anchor != null ? k.anchor : k.target.position();
		boolean endless = endless(p);
		// an end far away would be out of the form's tracking range: it stays with the owner then
		Vec3 seen = middle.distanceTo(p.position()) > 64 ? p.position() : middle;
		k.form.setPos(seen.x, seen.y, seen.z);
		if (k.ending > 0) {
			k.ending++;
			return true;
		}
		boolean gone = k.target != null && (!k.target.isAlive() || k.target.level() != k.level || !Handhelds.enemy(p, k.target)) || k.block != null && !solid(k.level, k.block);
		if (gone) {
			letGo(p, k);
			return true;
		}
		if (!k.done()) {
			if (++k.waited > AuraConfig.EARTH_IRON_CHAIN_WAIT_TICKS || !endless && middle.distanceTo(p.position()) > reach(max()) * 1.4) {
				say(p, "The chain let go - it needs an enemy and a block.");
				letGo(p, k);
			}
			return true;
		}
		Vec3 back = k.anchor.subtract(AuraFx.chest(k.target));
		double d = back.length(), leash = Math.max(1, AuraConfig.EARTH_IRON_CHAIN_LEASH);
		if (++k.held > k.hold || !endless && d > AuraConfig.EARTH_IRON_CHAIN_LENGTH + 6) {
			letGo(p, k);
			return true;
		}
		if (d > leash) {
			// the chain is tight: back towards the block, harder the further out; heavy things feel it less
			AttributeInstance heavy = k.target.getAttribute(Attributes.KNOCKBACK_RESISTANCE);
			double grip = k.target instanceof ServerPlayer || heavy == null ? 1 : 1 - Mth.clamp(heavy.getValue(), 0, 1);
			Vec3 v = back.scale(1 / d).scale(Math.min(0.9, 0.18 + (d - leash) * 0.2) * grip), old = k.target.getDeltaMovement();
			// what it runs outwards with is taken away, the rest stays
			double out = Math.min(0, old.dot(back.scale(1 / d)));
			k.target.setDeltaMovement(old.subtract(back.scale(out / d * grip)).scale(0.6).add(v));
			k.target.hurtMarked = true;
			if (k.held % 8 == 0) sound(k.level, k.target.position(), AuraSounds.CHAIN_HIT, 0.8f, 0.9f);
		}
		return true;
	}

	// ---------------------------------------------------------------
	// Shard Volley, Recall and the lance
	// ---------------------------------------------------------------

	private static final int FLYING = 0, STUCK = 1, HOME = 2;

	/** One thrown shard (or a lance of {@code worth} shards, or a blade of the Ultimate). */
	private static final class Shard {
		final UUID owner;
		final ServerLevel level;
		final IronForm form;
		final float damage;
		/** How often each shard in it was thrown, this throw included (a blade: none). */
		List<Integer> thrown = List.of();
		int worth;
		final boolean pierce, blade;
		final Set<Entity> hit = new HashSet<>();
		final float echo = WaveEcho.share();
		Vec3 pos, vel;
		int phase, t;
		double flown, range;
		/** {@code seek}: whom it steers towards while it flies. */
		LivingEntity in, seek;
		Vec3 inOffset;

		Shard(UUID owner, ServerLevel level, IronForm form, Vec3 pos, Vec3 vel, float damage, int worth, boolean pierce, boolean blade, double range) {
			this.owner = owner;
			this.level = level;
			this.form = form;
			this.pos = pos;
			this.vel = vel;
			this.damage = damage;
			this.worth = worth;
			this.pierce = pierce;
			this.blade = blade;
			this.range = range;
		}
	}

	private static final List<Shard> SHARDS = new ArrayList<>();

	private static Shard launch(ServerPlayer p, Vec3 from, Vec3 dir, double speed, float damage, int worth, boolean pierce, boolean blade, double range, float scale) {
		ServerLevel level = p.serverLevel();
		IronForm f = form(level, p, IronForm.SHARD, from);
		f.setDir(dir);
		f.setScale(scale);
		level.addFreshEntity(f);
		Shard s = new Shard(p.getUUID(), level, f, from, dir.scale(speed), damage, worth, pierce, blade, range);
		SHARDS.add(s);
		return s;
	}

	/** Shards of this player stuck somewhere (or in the air), the lance counted as what it is made of. */
	public static int out(ServerPlayer p) {
		int n = 0;
		for (Shard s : SHARDS) if (!s.blade && s.owner.equals(p.getUUID())) n += s.worth;
		return n;
	}

	/** The nearest one in sight that is really against them: monsters, players, and whatever is after them (no cows). */
	private static LivingEntity nearestFoe(ServerPlayer p, double range) {
		LivingEntity best = null;
		for (LivingEntity e : p.serverLevel().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(range),
				e -> (e instanceof Enemy || e instanceof ServerPlayer || e instanceof Mob m && m.getTarget() == p) && Handhelds.enemy(p, e))) {
			double d = e.distanceToSqr(p);
			if (d <= range * range && (best == null || d < best.distanceToSqr(p)) && p.hasLineOfSight(e)) best = e;
		}
		return best;
	}

	/** Shard Burst: every shard flies its own way, evenly round the player; the ring is turned so that one points at the nearest enemy, and that one steers. */
	private static void burst(ServerPlayer p, List<Integer> used, double speed) {
		ServerLevel level = p.serverLevel();
		LivingEntity foe = nearestFoe(p, AuraConfig.EARTH_IRON_BURST_RANGE);
		Vec3 mid = p.position().add(0, p.getBbHeight() * 0.6, 0), to = foe == null ? p.getLookAngle() : AuraFx.chest(foe).subtract(mid);
		// nobody near, or straight above: the first one goes where the body faces
		double first = to.horizontalDistanceSqr() < 0.01 || foe == null ? Math.toRadians(p.getYRot() + 90) : Math.atan2(to.z, to.x);
		int n = used.size();
		for (int i = 0; i < n; i++) {
			double a = first + Mth.TWO_PI * i / n;
			Vec3 dir = new Vec3(Math.cos(a), 0, Math.sin(a)), from = mid.add(dir.scale(0.6));
			if (i == 0 && foe != null) dir = AuraFx.chest(foe).subtract(from).normalize();
			Shard s = launch(p, from, dir, speed, AuraConfig.EARTH_IRON_BURST_DAMAGE, 1, false, false, AuraConfig.EARTH_IRON_BURST_RANGE, 1.15f);
			if (i == 0) s.seek = foe;
			int t = used.get(i);
			s.form.setEndA(wear(t - unit()), Vec3.ZERO);
			s.thrown = List.of(t);
			crumbs(level, from, IRON, 5, 0.1);
		}
		Earth.dust(level, p.position().add(0, 0.05, 0), Earth.rock(level.getBlockState(p.getOnPos())), 16, 0.9);
		sound(level, mid, AuraSounds.TRIDENT_RIPTIDE_3, 0.7f, 1.3f);
		sound(level, mid, AuraSounds.CHAIN_BREAK, 1.0f, 0.8f);
		sound(level, mid, AuraSounds.TRIDENT_THROW, 1.0f, 0.8f);
	}

	/** DEV ONLY: the headings of this player's shards in the air, in degrees. */
	public static List<Integer> devHeadings(ServerPlayer p) {
		List<Integer> out = new ArrayList<>();
		for (Shard s : SHARDS) if (!s.blade && s.phase == FLYING && s.owner.equals(p.getUUID())) out.add(Math.floorMod((int) Math.round(Math.toDegrees(Math.atan2(s.vel.z, s.vel.x))), 360));
		return out;
	}

	/** Shard Volley: one shard, again a moment later; CHARGED = Iron Lance (all of them as one, the full cooldown), or Shard Burst when looking down. */
	static boolean volley(ServerPlayer p, long now, CastMode mode) {
		if (!AuraAbilities.checkCooldown(p, Ability.SHARD_VOLLEY, AuraConfig.EARTH_IRON_VOLLEY_COOLDOWN_TICKS, now) || !needs(p, 1)) return false;
		Metal m = metal(p);
		boolean lance = mode == CastMode.CHARGED, burst = lance && p.getXRot() >= AuraConfig.EARTH_IRON_BURST_PITCH;
		int n = lance ? m.free() : 1;
		List<Integer> used = m.take(n);
		int look0 = wear(used.get(used.size() - 1));
		used.replaceAll(t -> t + unit());
		ServerLevel level = p.serverLevel();
		Vec3 look = p.getLookAngle(), eye = p.getEyePosition();
		double speed = Math.max(0.3, AuraConfig.EARTH_IRON_VOLLEY_SPEED);
		if (burst) {
			burst(p, used, speed);
		} else if (lance) {
			Vec3 from = eye.add(look.scale(0.9)).subtract(0, 0.25, 0);
			float damage = AuraConfig.EARTH_IRON_LANCE_DAMAGE + AuraConfig.EARTH_IRON_LANCE_DAMAGE_PER_SHARD * n;
			Shard s = launch(p, from, crosshair(p, AuraConfig.EARTH_IRON_VOLLEY_RANGE).subtract(from).normalize(), speed * 1.3, damage, n, true, false, AuraConfig.EARTH_IRON_VOLLEY_RANGE * 1.4, 1.6f + 0.2f * n);
			s.thrown = used;
			s.form.setEndA(look0, Vec3.ZERO);
			crumbs(level, from, IRON, 20, 0.3);
			crumbs(level, from, SOIL, 14, 0.3);
			sound(level, from, AuraSounds.TRIDENT_RIPTIDE_3, 0.9f, 0.8f);
			sound(level, from, AuraSounds.ANVIL_LAND, 0.4f, 1.2f);
		} else {
			throwOne(p, used, look0);
		}
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_EARTH, burst ? 7 : lance ? 4 : 6);
		if (lance) Casts.used(p, Ability.SHARD_VOLLEY, now, mode);
		else AuraAbilities.startCooldown(p, Ability.SHARD_VOLLEY, Math.max(1, AuraConfig.EARTH_IRON_SHOT_COOLDOWN_TICKS), now);
		return true;
	}

	/** One shard out of the throwing hand, {@code look0} worn to look at; {@code used} already counts this throw. */
	private static void throwOne(ServerPlayer p, List<Integer> used, int look0) {
		ServerLevel level = p.serverLevel();
		Vec3 look = p.getLookAngle(), eye = p.getEyePosition(), side = new Vec3(-look.z, 0, look.x);
		side = side.lengthSqr() < 1.0e-6 ? Vec3.ZERO : side.normalize().scale(p.getMainArm() == HumanoidArm.RIGHT ? 0.35 : -0.35);
		Vec3 from = eye.add(look.scale(0.7)).add(side).subtract(0, 0.2, 0);
		Shard s = launch(p, from, crosshair(p, AuraConfig.EARTH_IRON_VOLLEY_RANGE).subtract(from).normalize(), Math.max(0.3, AuraConfig.EARTH_IRON_VOLLEY_SPEED),
				AuraConfig.EARTH_IRON_VOLLEY_DAMAGE, 1, false, false, AuraConfig.EARTH_IRON_VOLLEY_RANGE, 1f);
		s.thrown = used;
		s.form.setEndA(look0, Vec3.ZERO);
		float pitch = 1.15f + p.getRandom().nextFloat() * 0.15f;
		sound(level, eye, AuraSounds.TRIDENT_THROW, 0.8f, pitch);
		sound(level, eye, AuraSounds.CHAIN_BREAK, 0.6f, pitch + 0.2f);
	}

	// ---------------------------------------------------------------
	// A shard in the hand (sneak + scroll)
	// ---------------------------------------------------------------

	/** The shard in the hand: its hotbar slot, how worn it is, and where the item that was in that slot waits (-1: it was empty). */
	private static final class Hand {
		final int slot, aside;
		final ItemStack kept;
		int worn;

		Hand(int slot, int worn, int aside, ItemStack kept) {
			this.slot = slot;
			this.worn = worn;
			this.aside = aside;
			this.kept = kept;
		}
	}

	private static boolean isShard(ItemStack stack) {
		return stack.is(AuraPoints.IRON_SHARD.get());
	}

	/** This stack is the shard the player really holds (every other one is a leftover, item/IronShardItem removes it). */
	public static boolean holds(ServerPlayer p, ItemStack stack) {
		Metal m = METAL.get(p.getUUID());
		return m != null && m.hand != null && p.getInventory().selected == m.hand.slot && p.getMainHandItem() == stack;
	}

	private static boolean helpless(ServerPlayer p) {
		return !p.isAlive() || p.isSpectator() || Stun.isStunned(p) || IceSpike.isFrozen(p);
	}

	/** Takes shard {@code index} of the row into the hand. What was there waits in a free slot; with no free slot nothing happens. */
	public static void takeInHand(ServerPlayer p, int index) {
		Metal m = METAL.get(p.getUUID());
		if (AuraConfig.EARTH_IRON_SHARD_MELEE_HITS <= 0 || m == null || helpless(p) || index < 0 || index >= m.free()) return;
		Inventory inv = p.getInventory();
		if (m.hand == null && !p.getMainHandItem().isEmpty() && inv.getFreeSlot() < 0) return;
		Integer worn = m.thrown.get(index);
		// one is in the hand already: it goes back first
		if (m.hand != null) putBack(p, m);
		ItemStack had = p.getMainHandItem();
		int aside = -1;
		if (!had.isEmpty()) {
			// rather not in the hotbar: scrolling to it would put the shard away again
			for (int i = Inventory.getSelectionSize(); i < inv.items.size() && aside < 0; i++) if (inv.items.get(i).isEmpty()) aside = i;
			if (aside < 0) aside = inv.getFreeSlot();
			if (aside < 0) return;
			inv.setItem(aside, had);
		}
		m.thrown.remove(worn);
		m.hand = new Hand(inv.selected, worn, aside, had);
		inv.setItem(inv.selected, IronShardItem.of(worn, Math.max(0, AuraConfig.EARTH_IRON_SHARD_THROWS) * unit()));
		sound(p.serverLevel(), p.position(), AuraSounds.ARMOR_EQUIP_IRON, 0.7f, 1.4f);
	}

	/** The shard leaves the hand; the item it pushed aside comes back, unless somebody touched it meanwhile. */
	private static void emptyHand(ServerPlayer p, Hand h) {
		Inventory inv = p.getInventory();
		if (isShard(inv.getItem(h.slot))) inv.setItem(h.slot, ItemStack.EMPTY);
		if (h.aside < 0 || h.aside == inv.selected || h.kept.isEmpty() || inv.getItem(h.aside) != h.kept || !inv.getItem(h.slot).isEmpty()) return;
		inv.setItem(h.aside, ItemStack.EMPTY);
		inv.setItem(h.slot, h.kept);
	}

	/** Back into the orbit, as worn as it is now. */
	private static void putBack(ServerPlayer p, Metal m) {
		Hand h = m.hand;
		m.hand = null;
		// wherever it was moved to: the cursor, a chest, another slot
		if (isShard(p.containerMenu.getCarried())) p.containerMenu.setCarried(ItemStack.EMPTY);
		for (var slot : p.containerMenu.slots) if (isShard(slot.getItem())) slot.set(ItemStack.EMPTY);
		Inventory inv = p.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) if (isShard(inv.getItem(i))) inv.setItem(i, ItemStack.EMPTY);
		emptyHand(p, h);
		m.add(h.worn);
		sound(p.serverLevel(), p.position(), AuraSounds.CHAIN_PLACE, 0.4f, 1.4f);
	}

	private static void tickHand(ServerPlayer p, Metal m) {
		Hand h = m.hand;
		if (spent(h.worn)) {
			m.hand = null;
			emptyHand(p, h);
			shatter(p.serverLevel(), p.getEyePosition().add(p.getLookAngle().scale(0.7)).subtract(0, 0.3, 0), 1);
		} else if (p.getInventory().selected != h.slot || !isShard(p.getMainHandItem())) {
			putBack(p, m);
		}
	}

	/** A hit with the shard in the hand wears it. It breaks in {@link #tickHand}, not in the middle of the attack. */
	public static void heldHit(ServerPlayer p, ItemStack stack, LivingEntity target) {
		if (!holds(p, stack)) return;
		Vec3 c = AuraFx.chest(target);
		crumbs(p.serverLevel(), c, IRON, 5, 0.15);
		sound(p.serverLevel(), c, AuraSounds.CHAIN_HIT, 0.7f, 1.3f);
		if (AuraConfig.EARTH_IRON_SHARD_THROWS <= 0) return;
		stack.setDamageValue(++metal(p).hand.worn);
	}

	/** Right-click with a shard in the hand: it flies like one of Shard Volley's. */
	public static boolean throwHeld(ServerPlayer p) {
		Metal m = METAL.get(p.getUUID());
		if (m == null || m.hand == null || helpless(p) || !holds(p, p.getMainHandItem()) || spent(m.hand.worn)) return false;
		Hand h = m.hand;
		m.hand = null;
		emptyHand(p, h);
		throwOne(p, List.of(h.worn + unit()), wear(h.worn));
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_EARTH, 6);
		return true;
	}

	/** Recall: every shard that is out flies home and cuts what is in its way. Works during a cooldown, and starts the full one. */
	static boolean recall(ServerPlayer p, long now) {
		int n = 0;
		for (Shard s : SHARDS) {
			if (s.blade || s.phase == HOME || !s.owner.equals(p.getUUID())) continue;
			s.phase = HOME;
			s.t = 0;
			s.hit.clear();
			s.form.setState(IronForm.ENDING);
			crumbs(s.level, s.pos, s.in != null ? IRON : s.level.getBlockState(BlockPos.containing(s.pos.add(s.form.dir().scale(0.3)))), 6, 0.1);
			sound(s.level, s.pos, AuraSounds.CHAIN_BREAK, 0.6f, 1.1f + n * 0.06f);
			n++;
		}
		if (n == 0) {
			say(p, "No shards out to call back.");
			return false;
		}
		sound(p.serverLevel(), p.position(), AuraSounds.TRIDENT_RETURN, 1.2f, 0.9f);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_EARTH, 5);
		// a longer cooldown already running (the lance's) is kept
		int left = AuraAbilities.cooldownLeft(p, Ability.SHARD_VOLLEY, now);
		Casts.used(p, Ability.SHARD_VOLLEY, now, CastMode.SNEAK);
		AuraAbilities.atLeastCooldown(p, Ability.SHARD_VOLLEY, left, now);
		return true;
	}

	private static boolean tickShard(MinecraftServer server, Shard s) {
		ServerPlayer p = Handhelds.player(server, s.owner);
		if (p == null || p.serverLevel() != s.level) {
			drop(s.form);
			return false;
		}
		s.form.keepAlive();
		s.t++;
		if (s.phase == STUCK) {
			if (s.in != null) {
				if (!s.in.isAlive() || s.in.level() != s.level) {
					// its target is gone: it drops where that stood
					s.in = null;
					s.form.setDir(new Vec3(0, -1, 0));
					BlockPos g = Earth.ground(s.level, s.pos, 6);
					if (g != null) s.pos = new Vec3(s.pos.x, g.getY() + 1, s.pos.z);
				} else {
					s.pos = s.in.position().add(s.inOffset);
				}
				s.form.setPos(s.pos.x, s.pos.y, s.pos.z);
			}
			if (s.t <= (s.blade ? 25 : AuraConfig.EARTH_IRON_STUCK_TICKS)) return true;
			crumbs(s.level, s.pos, IRON, 5, 0.1);
			drop(s.form);
			return false;
		}
		if (s.phase == HOME) {
			Vec3 to = AuraFx.chest(p).subtract(s.pos);
			double d = to.length(), step = Math.min(d, 0.5 + s.t * 0.16);
			Vec3 dir = to.scale(1 / Math.max(0.01, d)), next = s.pos.add(dir.scale(step));
			sweep(p, s, next, AuraConfig.EARTH_IRON_RECALL_DAMAGE * s.worth, true);
			s.pos = next;
			s.form.setDir(dir);
			s.form.setPos(next.x, next.y, next.z);
			if (d - step > 0.6 && s.t < 100) return true;
			Metal m = metal(p);
			int broken = 0;
			for (int t : s.thrown) {
				// called back in the middle of its last throw
				if (spent(t)) broken++;
				else m.add(t);
			}
			if (broken > 0) shatter(s.level, s.pos, broken);
			sound(s.level, p.position(), AuraSounds.ARMOR_EQUIP_IRON, 0.6f, 1.3f);
			drop(s.form);
			return false;
		}
		if (s.seek != null) {
			if (!s.seek.isAlive() || s.seek.level() != s.level || s.flown > s.range) {
				s.seek = null;
			} else {
				Vec3 to = AuraFx.chest(s.seek).subtract(s.pos);
				if (to.lengthSqr() > 0.01) s.vel = to.normalize().scale(s.vel.length());
				s.form.setDir(s.vel.normalize());
			}
		}
		Vec3 next = s.pos.add(s.vel);
		BlockHitResult wall = s.level.clip(new ClipContext(s.pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		boolean blocked = wall.getType() == HitResult.Type.BLOCK;
		if (blocked) next = wall.getLocation();
		LivingEntity hit = sweep(p, s, next, s.damage, s.pierce);
		if (hit != null && !s.pierce) {
			// it stays in whoever it hit
			Vec3 c = AuraFx.chest(hit);
			s.pos = c.subtract(s.vel.normalize().scale(hit.getBbWidth() * 0.35)).add(0, (s.pos.y - c.y) * 0.3, 0);
			s.in = hit;
			s.inOffset = s.pos.subtract(hit.position());
			return stick(s);
		}
		s.flown += s.pos.distanceTo(next);
		s.pos = next;
		if (blocked) {
			crumbs(s.level, next, s.level.getBlockState(wall.getBlockPos()), s.worth > 1 ? 24 : 8, 0.12);
			sound(s.level, next, AuraSounds.CHAIN_HIT, s.worth > 1 ? 1.4f : 0.7f, s.worth > 1 ? 0.6f : 1.1f);
			if (s.worth > 1) sound(s.level, next, AuraSounds.ANVIL_LAND, 0.4f, 0.9f);
			return stick(s);
		}
		s.form.setPos(next.x, next.y, next.z);
		if (s.flown > s.range) {
			// out of reach: it falls and sticks in the ground below, if there is one
			s.vel = new Vec3(s.vel.x * 0.4, -1.2, s.vel.z * 0.4);
			s.form.setDir(s.vel.normalize());
			if (s.flown > s.range + 40) {
				drop(s.form);
				return false;
			}
		}
		return true;
	}

	/** It bites into what it hit; the shards in it that had their last throw shatter. False when nothing is left of it. */
	private static boolean stick(Shard s) {
		if (!s.blade) {
			List<Integer> left = new ArrayList<>(s.thrown);
			left.removeIf(Ironbound::spent);
			int broken = s.thrown.size() - left.size();
			if (broken > 0) shatter(s.level, s.pos, broken);
			if (left.isEmpty()) {
				drop(s.form);
				return false;
			}
			if (broken > 0 && s.pierce) s.form.setScale(1.6f + 0.2f * left.size());
			s.thrown = left;
			s.worth = left.size();
			s.form.setEndA(wear(left.get(left.size() - 1)), Vec3.ZERO);
		}
		s.phase = STUCK;
		s.t = 0;
		s.form.setPos(s.pos.x, s.pos.y, s.pos.z);
		s.form.setState(IronForm.SECOND);
		return true;
	}

	/** Hits what {@code s} flies through on its way to {@code to}: everything once ({@code all}), else only the first. Returns the last one hit. */
	private static LivingEntity sweep(ServerPlayer p, Shard s, Vec3 to, float damage, boolean all) {
		double fat = s.worth > 1 ? 0.55 : 0.3;
		LivingEntity last = null;
		double nearest = Double.MAX_VALUE;
		List<LivingEntity> found = s.level.getEntitiesOfClass(LivingEntity.class, new AABB(s.pos, to).inflate(fat + 0.2),
				e -> !s.hit.contains(e) && Handhelds.enemy(p, e) && (e.getBoundingBox().inflate(fat).contains(s.pos) || e.getBoundingBox().inflate(fat).clip(s.pos, to).isPresent()));
		for (LivingEntity e : found) {
			double d = e.distanceToSqr(s.pos);
			if (all) {
				strike(p, s, e, damage);
				last = e;
			} else if (d < nearest) {
				nearest = d;
				last = e;
			}
		}
		if (!all && last != null) strike(p, s, last, damage);
		return last;
	}

	private static void strike(ServerPlayer p, Shard s, LivingEntity e, float damage) {
		s.hit.add(e);
		cut(p, e, s.pos, damage * s.echo);
		Vec3 c = AuraFx.chest(e);
		crumbs(s.level, c, IRON, s.worth > 1 ? 18 : 6, 0.2);
		AuraFx.particles(s.level, ParticleTypes.CRIT, c.x, c.y, c.z, 4, 0.2, 0.3, 0.2, 0.1);
		sound(s.level, c, AuraSounds.CHAIN_HIT, 0.8f, 1.4f);
	}

	// ---------------------------------------------------------------
	// Iron Grip, the crush and the dome
	// ---------------------------------------------------------------

	private static final class Grip {
		final UUID owner;
		final ServerLevel level;
		final IronForm form;
		final LivingEntity target;
		final Vec3 at;
		final boolean crush;
		final int hold;
		int t, ending;

		Grip(UUID owner, ServerLevel level, IronForm form, LivingEntity target, Vec3 at, boolean crush, int hold) {
			this.owner = owner;
			this.level = level;
			this.form = form;
			this.target = target;
			this.at = at;
			this.crush = crush;
			this.hold = hold;
		}
	}

	private static final List<Grip> GRIPS = new ArrayList<>();
	private static final int CRUSH_AT = 14;

	/** Iron Grip; CHARGED = Iron Maiden (the plates crush what they hold). */
	static boolean grip(ServerPlayer p, long now, CastMode mode) {
		if (!AuraAbilities.checkCooldown(p, Ability.IRON_GRIP, AuraConfig.EARTH_IRON_GRIP_COOLDOWN_TICKS, now) || !needs(p, AuraConfig.EARTH_IRON_GRIP_SHARDS)) return false;
		LivingEntity target = aimed(p, AuraConfig.EARTH_IRON_GRIP_RANGE);
		if (target == null) {
			say(p, "No enemy in your sights (" + Math.round(AuraConfig.EARTH_IRON_GRIP_RANGE) + " blocks).");
			return false;
		}
		ServerLevel level = p.serverLevel();
		BlockPos g = Earth.ground(level, target.position(), 4);
		if (g == null) {
			say(p, "They are too far off the ground.");
			return false;
		}
		boolean crush = mode == CastMode.CHARGED;
		metal(p).take(AuraConfig.EARTH_IRON_GRIP_SHARDS);
		Vec3 at = new Vec3(target.getX(), g.getY() + 1, target.getZ());
		IronForm f = form(level, p, IronForm.GRIP, at);
		f.setCount(6);
		f.setScale(Math.max(0.75f, target.getBbWidth() * 0.5f + 0.5f));
		level.addFreshEntity(f);
		int hold = target instanceof ServerPlayer ? AuraConfig.EARTH_IRON_GRIP_PLAYER_TICKS : AuraConfig.EARTH_IRON_GRIP_TICKS;
		if (crush) hold = Math.max(hold, CRUSH_AT + 4);
		GRIPS.add(new Grip(p.getUUID(), level, f, target, at, crush, hold));
		target.stopRiding();
		Reactions.root(target, now + hold);
		if (target.getY() > at.y + 0.3) {
			target.setDeltaMovement(0, -0.8, 0);
			target.hurtMarked = true;
		}
		cut(p, target, at, AuraConfig.EARTH_IRON_GRIP_DAMAGE);
		Earth.dust(level, at, Earth.rock(level.getBlockState(g)), 26, 0.7);
		sound(level, at, AuraSounds.ANVIL_LAND, 0.6f, 0.7f);
		sound(level, at, AuraSounds.ROOTED_DIRT_BREAK, 1.2f, 0.6f);
		sound(level, at, AuraSounds.IRON_DOOR_OPEN, 1.0f, 0.6f);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_EARTH, 0);
		Casts.used(p, Ability.IRON_GRIP, now, mode);
		return true;
	}

	private static boolean tickGrip(MinecraftServer server, Grip g) {
		ServerPlayer p = Handhelds.player(server, g.owner);
		if (p == null || p.serverLevel() != g.level || g.ending > 9) {
			drop(g.form);
			return false;
		}
		g.form.keepAlive();
		g.t++;
		if (g.ending > 0) {
			g.ending++;
			return true;
		}
		boolean there = g.target.isAlive() && g.target.level() == g.level && g.target.position().distanceTo(g.at) < 3;
		if (g.crush && g.t == CRUSH_AT) {
			g.form.setState(IronForm.SECOND);
			if (there) {
				cut(p, g.target, g.at, AuraConfig.EARTH_IRON_CRUSH_DAMAGE);
				crumbs(g.level, AuraFx.chest(g.target), IRON, 26, 0.35);
			}
			sound(g.level, g.at, AuraSounds.ANVIL_LAND, 0.9f, 0.5f);
			sound(g.level, g.at, AuraSounds.IRON_GOLEM_DAMAGE, 1.2f, 0.6f);
		}
		if (g.t > g.hold || !there) {
			g.ending = 1;
			g.form.setState(IronForm.ENDING);
			sound(g.level, g.at, AuraSounds.GRAVEL_BREAK, 0.9f, 0.6f);
		}
		return true;
	}

	private static final class Dome {
		final ServerLevel level;
		final IronForm form;
		int t, ending;

		Dome(ServerLevel level, IronForm form) {
			this.level = level;
			this.form = form;
		}
	}

	private static final Map<UUID, Dome> DOMES = new HashMap<>();

	/** Iron Dome (sneak): shards circle you and stop every projectile coming in. */
	static boolean dome(ServerPlayer p, long now) {
		if (!AuraAbilities.checkCooldown(p, Ability.IRON_GRIP, AuraConfig.EARTH_IRON_GRIP_COOLDOWN_TICKS, now) || DOMES.containsKey(p.getUUID())
				|| !needs(p, AuraConfig.EARTH_IRON_GRIP_SHARDS)) return false;
		metal(p).take(AuraConfig.EARTH_IRON_GRIP_SHARDS);
		ServerLevel level = p.serverLevel();
		IronForm f = form(level, p, IronForm.DOME, p.position());
		f.setScale((float) AuraConfig.EARTH_IRON_DOME_RADIUS);
		level.addFreshEntity(f);
		DOMES.put(p.getUUID(), new Dome(level, f));
		AuraFx.ring(level, p.getX(), p.getY() + 0.1, p.getZ(), 1.2, new BlockParticleOption(ParticleTypes.DUST_PILLAR, SOIL), 18);
		sound(level, p.position(), AuraSounds.IRON_DOOR_OPEN, 1.2f, 0.5f);
		sound(level, p.position(), AuraSounds.ARMOR_EQUIP_NETHERITE, 1.2f, 0.7f);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_EARTH, 0);
		Casts.used(p, Ability.IRON_GRIP, now, AuraConfig.EARTH_IRON_DOME_COOLDOWN_FACTOR);
		return true;
	}

	private static boolean tickDome(MinecraftServer server, UUID owner, Dome d) {
		ServerPlayer p = Handhelds.player(server, owner);
		if (p == null || p.serverLevel() != d.level || d.ending > 10) {
			drop(d.form);
			return false;
		}
		d.form.keepAlive();
		d.form.setPos(p.getX(), p.getY(), p.getZ());
		if (d.ending > 0) {
			d.ending++;
			return true;
		}
		if (++d.t > AuraConfig.EARTH_IRON_DOME_TICKS || !p.isAlive()) {
			d.ending = 1;
			d.form.setState(IronForm.ENDING);
			sound(d.level, p.position(), AuraSounds.CHAIN_BREAK, 1.2f, 0.6f);
			return true;
		}
		double r = AuraConfig.EARTH_IRON_DOME_RADIUS;
		Vec3 c = p.position().add(0, 0.8, 0);
		for (Projectile pr : d.level.getEntitiesOfClass(Projectile.class, new AABB(c, c).inflate(r + 3))) {
			Entity from = pr.getOwner();
			if (pr.isRemoved() || pr.onGround() || from == p || from != null && !Handhelds.enemy(p, from)) continue;
			// where it will be by the next tick: a fast arrow must not slip through between two ticks
			Vec3 at = pr.position(), next = at.add(pr.getDeltaMovement());
			if (Math.min(at.distanceTo(c), next.distanceTo(c)) > r && !new AABB(c, c).inflate(r * 0.7).clip(at, next).isPresent()) continue;
			crumbs(d.level, at, IRON, 12, 0.15);
			AuraFx.particles(d.level, ParticleTypes.CRIT, at.x, at.y, at.z, 8, 0.15, 0.15, 0.15, 0.2);
			sound(d.level, at, AuraSounds.ANVIL_LAND, 0.4f, 1.8f);
			pr.discard();
		}
		if (d.t % 12 == 0) sound(d.level, p.position(), AuraSounds.CHAIN_PLACE, 0.5f, 0.7f);
		return true;
	}

	// ---------------------------------------------------------------
	// Thousand Blades (the Ultimate)
	// ---------------------------------------------------------------

	private static final class Blades {
		final ServerLevel level;
		final IronForm form;
		int t, left, lastSwing = -100, rain = -1;

		Blades(ServerLevel level, IronForm form, int left) {
			this.level = level;
			this.form = form;
			this.left = left;
		}
	}

	private static final Map<UUID, Blades> BLADES = new HashMap<>();

	/** Whether Thousand Blades is running; how many are left (dev tests). */
	public static int bladesLeft(ServerPlayer p) {
		Blades b = BLADES.get(p.getUUID());
		return b == null ? 0 : b.left;
	}

	static boolean thousandBlades(ServerPlayer p, long now) {
		if (BLADES.containsKey(p.getUUID())) return false;
		ServerLevel level = p.serverLevel();
		int n = Mth.clamp(AuraConfig.EARTH_IRON_BLADES_COUNT, 3, 24);
		IronForm f = form(level, p, IronForm.BLADES, p.position());
		f.setCount(n);
		level.addFreshEntity(f);
		BLADES.put(p.getUUID(), new Blades(level, f, n));
		Vec3 back = p.position().subtract(new Vec3(p.getLookAngle().x, 0, p.getLookAngle().z).normalize().scale(1.2));
		Earth.dust(level, back, SOIL, 40, 1.4);
		sound(level, p.position(), AuraSounds.MACE_SMASH_GROUND_HEAVY, 1.4f, 0.6f);
		sound(level, p.position(), AuraSounds.ANVIL_LAND, 0.6f, 0.5f);
		sound(level, p.position(), AuraSounds.TRIDENT_THUNDER, 0.7f, 1.3f);
		ImpactFeel.frame(p, AuraFx.chest(p).add(0, 1, 0), 6, 0xC9D2DC, 120);
		AuraFx.title(p, Component.literal("Thousand Blades").withStyle(ChatFormatting.GRAY, ChatFormatting.BOLD), Component.literal("Swing to throw them").withStyle(ChatFormatting.WHITE));
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_ULTIMATE, Ultimates.variant(Ability.THOUSAND_BLADES));
		AuraAbilities.markUsed(p, Ability.THOUSAND_BLADES, now);
		return true;
	}

	private static boolean tickBlades(MinecraftServer server, UUID owner, Blades b) {
		ServerPlayer p = Handhelds.player(server, owner);
		if (p == null || p.serverLevel() != b.level || !p.isAlive() || b.left <= 0) {
			drop(b.form);
			return false;
		}
		b.form.keepAlive();
		b.form.setPos(p.getX(), p.getY(), p.getZ());
		b.t++;
		if (b.rain >= 0) {
			rain(p, b);
			return b.left > 0 || b.rain < 40;
		}
		if (b.t > AuraConfig.EARTH_IRON_BLADES_TICKS) {
			b.rain = 0;
			sound(b.level, p.position(), AuraSounds.TRIDENT_RIPTIDE_3, 1.4f, 0.7f);
			return true;
		}
		// a swing just started (its counter is at the very beginning)
		if (b.t > 12 && p.swinging && p.swingTime <= 0 && b.t - b.lastSwing >= AuraConfig.EARTH_IRON_BLADES_SWING_TICKS) {
			b.lastSwing = b.t;
			swing(p, b);
		}
		return true;
	}

	/** DEV ONLY and the swing itself: some blades fly from behind you to where you look. */
	private static void swing(ServerPlayer p, Blades b) {
		Vec3 aim = crosshair(p, 36);
		int n = Math.min(b.left, Math.max(1, AuraConfig.EARTH_IRON_BLADES_PER_SWING));
		for (int i = 0; i < n; i++) {
			Vec3 from = IronForm.bladeSlot(p.position(), p.getYRot(), --b.left);
			Vec3 to = aim.add((p.getRandom().nextDouble() - 0.5) * 0.8, (p.getRandom().nextDouble() - 0.5) * 0.8, (p.getRandom().nextDouble() - 0.5) * 0.8);
			launch(p, from, to.subtract(from).normalize(), 2.4, AuraConfig.EARTH_IRON_BLADES_DAMAGE, 1, false, true, 40, 1.3f);
		}
		b.form.setCount(b.left);
		sound(b.level, p.position(), AuraSounds.TRIDENT_THROW, 0.9f, 1.3f);
		sound(b.level, p.position(), AuraSounds.CHAIN_BREAK, 0.7f, 1.6f);
	}

	/** The end: whatever is left comes down on the enemies near where you look, two a tick. */
	private static void rain(ServerPlayer p, Blades b) {
		if (b.rain++ % 2 != 0) return;
		Vec3 aim = crosshair(p, AuraConfig.EARTH_IRON_BLADES_RAIN_RANGE);
		List<LivingEntity> near = Handhelds.enemies(p, b.level, aim, AuraConfig.EARTH_IRON_BLADES_RAIN_RADIUS);
		for (int i = 0; i < 3 && b.left > 0; i++) {
			b.left--;
			var random = p.getRandom();
			Vec3 to = near.isEmpty() ? aim.add((random.nextDouble() - 0.5) * 6, 0, (random.nextDouble() - 0.5) * 6)
					: near.get(random.nextInt(near.size())).position().add((random.nextDouble() - 0.5) * 0.6, 0, (random.nextDouble() - 0.5) * 0.6);
			Vec3 top = to.add((random.nextDouble() - 0.5) * 3, 9, (random.nextDouble() - 0.5) * 3);
			// under a roof they come from just below it
			BlockHitResult roof = b.level.clip(new ClipContext(to.add(0, 1.2, 0), top, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
			Vec3 from = roof.getType() == HitResult.Type.BLOCK ? roof.getLocation().add(to.subtract(top).normalize().scale(0.4)) : top;
			launch(p, from, to.subtract(from).normalize(), 1.6, AuraConfig.EARTH_IRON_BLADES_DAMAGE, 1, false, true, 24, 1.3f);
		}
		b.form.setCount(b.left);
		if (b.rain % 4 == 1) sound(b.level, aim, AuraSounds.TRIDENT_THROW, 1.0f, 0.8f);
	}

	// ---------------------------------------------------------------
	// Living Metal and Magnetism
	// ---------------------------------------------------------------

	private static boolean oreNear(ServerLevel level, BlockPos at) {
		for (BlockPos pos : BlockPos.betweenClosed(at.offset(-4, -4, -4), at.offset(4, 2, 4))) {
			BlockState s = level.getBlockState(pos);
			if (s.is(net.minecraft.tags.BlockTags.IRON_ORES) || s.is(net.minecraft.tags.BlockTags.GOLD_ORES) || s.is(net.minecraft.tags.BlockTags.COPPER_ORES)
					|| s.is(Blocks.RAW_IRON_BLOCK) || s.is(Blocks.IRON_BLOCK) || s.is(Blocks.ANCIENT_DEBRIS) || s.is(Blocks.NETHERITE_BLOCK)) return true;
		}
		return false;
	}

	/** Every server tick for every player: the refill, the shards' armor, the orbit (and all of it gone with the branch). */
	public static void tickPassives(ServerPlayer p, AuraPlayerData data, long now) {
		boolean on = AuraAbilities.hasAbility(data, Ability.LIVING_METAL) && p.isAlive() && !p.isSpectator();
		Metal m = METAL.get(p.getUUID());
		if (!on) {
			if (m == null) return;
			forget(p);
			return;
		}
		if (m == null) m = metal(p);
		if (m.hand != null) tickHand(p, m);
		if (m.shards() + out(p) + (m.hand == null ? 0 : 1) < max()) {
			if (p.onGround()) {
				BlockPos under = p.getOnPos();
				int need = Earth.natural(p.level().getBlockState(under)) ? AuraConfig.EARTH_IRON_REFILL_TICKS : AuraConfig.EARTH_IRON_REFILL_OTHER_TICKS;
				// ores only matter when a shard is about to be due
				if (m.refill >= need * AuraConfig.EARTH_IRON_REFILL_ORE_FACTOR && m.refill < need && m.refill % 5 == 0 && oreNear(p.serverLevel(), under)) m.refill = need;
				if (++m.refill >= need) {
					m.refill = 0;
					m.add(0);
					Vec3 at = p.position();
					Earth.dust(p.serverLevel(), at.add(0, 0.05, 0), Earth.rock(p.level().getBlockState(under)), 5, 0.35);
					sound(p.serverLevel(), at, AuraSounds.CHAIN_PLACE, 0.35f, 1.1f + m.shards() * 0.08f);
				}
			}
		} else {
			m.refill = 0;
		}
		armor(p, m.shards() * AuraConfig.EARTH_IRON_SHARD_ARMOR);
		if (m.orbit == null || m.orbit.isRemoved() || m.orbit.level() != p.level()) {
			drop(m.orbit);
			m.orbit = form(p.serverLevel(), p, IronForm.ORBIT, p.position());
			m.orbit.setScale(max());
			m.orbit.setCount(m.free());
			p.serverLevel().addFreshEntity(m.orbit);
		}
		m.orbit.keepAlive();
		m.orbit.setPos(p.getX(), p.getY(), p.getZ());
		// a new entity id after a respawn or a dimension change
		if (m.orbit.ownerId() != p.getId()) m.orbit.setOwnerId(p.getId());
		if (m.orbit.count() != m.free()) m.orbit.setCount(m.free());
		// their wear, 2 bits each
		int worn = 0;
		for (int i = 0; i < m.free(); i++) worn |= wear(m.thrown.get(i)) << (2 * i);
		if (m.orbit.endA() != worn) m.orbit.setEndA(worn, Vec3.ZERO);
	}

	private static void armor(ServerPlayer p, double amount) {
		AttributeInstance inst = p.getAttribute((Holder<Attribute>) Attributes.ARMOR);
		if (inst == null) return;
		AttributeModifier old = inst.getModifier(ARMOR);
		if (amount <= 0) {
			if (old != null) inst.removeModifier(ARMOR);
		} else if (old == null || old.amount() != amount) {
			inst.addOrUpdateTransientModifier(new AttributeModifier(ARMOR, amount, AttributeModifier.Operation.ADD_VALUE));
		}
	}

	/** Pieces of metal on them (iron, gold, chain, netherite); an iron golem is all metal. */
	public static int metalWorn(LivingEntity e) {
		if (e instanceof IronGolem) return 4;
		int n = 0;
		for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
			if (e.getItemBySlot(slot).getItem() instanceof ArmorItem a && (a.getMaterial().is(ArmorMaterials.IRON) || a.getMaterial().is(ArmorMaterials.GOLD)
					|| a.getMaterial().is(ArmorMaterials.CHAIN) || a.getMaterial().is(ArmorMaterials.NETHERITE))) n++;
		}
		return n;
	}

	/** Magnetism: an ability hit on someone in metal (the damage event). */
	public static float magnetism(AuraPlayerData data, LivingEntity victim, float amount) {
		if (AuraConfig.EARTH_IRON_MAGNETISM_PER_PIECE <= 0 || !AuraAbilities.hasAbility(data, Ability.MAGNETISM)) return amount;
		int n = metalWorn(victim);
		if (n == 0) return amount;
		Vec3 c = AuraFx.chest(victim);
		if (victim.level() instanceof ServerLevel level) AuraFx.particles(level, ParticleTypes.ELECTRIC_SPARK, c.x, c.y, c.z, 2 + n, 0.25, 0.4, 0.25, 0.1);
		return (float) (amount * (1 + AuraConfig.EARTH_IRON_MAGNETISM_PER_PIECE * n));
	}

	// ---------------------------------------------------------------
	// Lifecycle
	// ---------------------------------------------------------------

	private static boolean safe(String what, java.util.function.BooleanSupplier tick, IronForm form) {
		try {
			return tick.getAsBoolean();
		} catch (Exception ex) {
			AuraPoints.LOGGER.error("{} failed", what, ex);
			drop(form);
			return false;
		}
	}

	public static void tickAll(MinecraftServer server) {
		if (!OFF.isEmpty()) OFF.values().removeIf(o -> server.getTickCount() > o.until);
		if (!CLIMBS.isEmpty()) CLIMBS.entrySet().removeIf(e -> !tickClimb(server, e.getKey(), e.getValue()));
		if (!CABLES.isEmpty()) CABLES.values().removeIf(c -> !safe("Metal Cable", () -> tickCable(server, c), c.form));
		if (!LOCKS.isEmpty()) LOCKS.values().removeIf(k -> !safe("Metal Cable's chain", () -> tickLock(server, k), k.form));
		if (!GRIPS.isEmpty()) GRIPS.removeIf(g -> !safe("Iron Grip", () -> tickGrip(server, g), g.form));
		if (!DOMES.isEmpty()) DOMES.entrySet().removeIf(d -> !safe("Iron Dome", () -> tickDome(server, d.getKey(), d.getValue()), d.getValue().form));
		// the blades launch shards: before those are walked through
		if (!BLADES.isEmpty()) BLADES.entrySet().removeIf(b -> !safe("Thousand Blades", () -> tickBlades(server, b.getKey(), b.getValue()), b.getValue().form));
		if (!SHARDS.isEmpty()) {
			// a hit can kill, and a death can end more of them: walk a copy
			for (Shard s : new ArrayList<>(SHARDS)) if (!safe("Shard Volley", () -> tickShard(server, s), s.form)) SHARDS.remove(s);
		}
	}

	/** Stunned or frozen: the cable and a chain still in the hand are let go. */
	static void breakHolds(ServerPlayer p) {
		CLIMBS.remove(p.getUUID());
		OFF.remove(p.getUUID());
		Cable c = CABLES.get(p.getUUID());
		if (c != null) endCable(p, c);
		Lock k = LOCKS.get(p.getUUID());
		if (k != null && !k.done()) letGo(p, k);
	}

	/** The branch was left, the player died or logged out: all their metal is gone. */
	public static void forget(ServerPlayer p) {
		UUID id = p.getUUID();
		Metal m = METAL.remove(id);
		if (m != null) drop(m.orbit);
		if (m != null && m.hand != null) emptyHand(p, m.hand);
		CLIMBS.remove(id);
		OFF.remove(id);
		Cable c = CABLES.remove(id);
		if (c != null) drop(c.form);
		Lock k = LOCKS.remove(id);
		if (k != null) drop(k.form);
		Dome d = DOMES.remove(id);
		if (d != null) drop(d.form);
		Blades b = BLADES.remove(id);
		if (b != null) drop(b.form);
		GRIPS.removeIf(g -> {
			if (!g.owner.equals(id)) return false;
			drop(g.form);
			return true;
		});
		SHARDS.removeIf(s -> {
			if (!s.owner.equals(id)) return false;
			drop(s.form);
			return true;
		});
		armor(p, 0);
	}

	public static void clearAll() {
		METAL.clear();
		CABLES.clear();
		CLIMBS.clear();
		OFF.clear();
		LOCKS.clear();
		SHARDS.clear();
		GRIPS.clear();
		DOMES.clear();
		BLADES.clear();
	}
}
