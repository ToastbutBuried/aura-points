package com.toast.aurapoints.ability;

import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.network.BendingAnimPacket;
import com.toast.aurapoints.network.FxPacket;
import com.toast.aurapoints.network.NetworkHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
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
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The Mage's Warden branch (5.79.0): the tank. A rune-chain whip in place of the staff (staff look 4), every spell paid
 * in mana like the rest of the Mage ({@link Mage} holds the pool and the shared bolt machinery).
 * <ul>
 * <li>Rune Whip (staff right-click, Mage's Bolt hold): tap = Shackle (lash, chain, leash, taunt); hold = Drag the target to you.</li>
 * <li>War Cry (key 1): tap = taunt mobs around; hold = keep roaring, friends near get Resistance.</li>
 * <li>Rune Wall / Slateskin (key 2): tap = a wall of rune plates where you aim; hold = stone skin, no damage at all,
 * slow, taunts, then a crack burst that grows with what it soaked.</li>
 * <li>Rune Boulder / Rune Slam (key 3): tap = a thrown boulder that staggers (and dazes players); hold = slam at your feet.</li>
 * <li>Aegis (Ultimate): hits on friends near you come to you (at a share), stored, released as a shockwave.</li>
 * <li>Stone Tithe (passive): blocked damage gives mana back.</li>
 * </ul>
 */
public final class Warden {

	private Warden() {
	}

	public static final int SLATE = 0x5E6670, RUNE = 0x5FD4C8, PALE_STONE = 0xB4BCC4, RUNE_DEEP = 0x2E8C84;

	private static final ResourceLocation SLATE_ID = ResourceLocation.fromNamespaceAndPath("aurapoints", "warden_slateskin");

	/** Dev test: fake players aren't in the player list, so lookups check here first (WardenDevTest). */
	public static final Map<UUID, ServerPlayer> TEST_PLAYERS = new HashMap<>();

	static ServerPlayer online(MinecraftServer server, UUID id) {
		ServerPlayer t = TEST_PLAYERS.isEmpty() ? null : TEST_PLAYERS.get(id);
		return t != null ? t : server.getPlayerList().getPlayer(id);
	}

	/** The level's players, plus the dev test's fake ones standing in it. */
	private static List<ServerPlayer> players(ServerLevel level) {
		if (TEST_PLAYERS.isEmpty()) return level.players();
		List<ServerPlayer> all = new ArrayList<>(level.players());
		for (ServerPlayer t : TEST_PLAYERS.values()) if (t.level() == level && !all.contains(t)) all.add(t);
		return all;
	}

	private static void sound(ServerLevel level, Vec3 at, Holder<SoundEvent> sound, float volume, float pitch) {
		level.playSound(null, at.x, at.y, at.z, sound, SoundSource.PLAYERS, volume, pitch);
	}

	private static boolean isWarden(ServerPlayer p) {
		// a Black Mage casting a stolen Warden spell counts as one while it runs (BlackMage.borrowedBranch)
		return p.getServer() != null && (Branch.is(p, Branch.WARDEN) || BlackMage.borrowedBranch(p) == Branch.WARDEN) && Mage.data(p).aura == AuraType.MAGE;
	}

	private static long now(MinecraftServer server) {
		return server == null ? 0 : server.getTickCount();
	}

	/** Enough mana for the cheaper of a key's two spells (paid on the release, or when the hold turns into its spell). */
	private static boolean canAfford(ServerPlayer p, double need) {
		if (Mage.free(p) || Mage.mana(p) + 1.0e-6 >= need) return true;
		p.displayClientMessage(Component.literal(String.format("Not enough mana: %d / %d", (int) Math.floor(Mage.mana(p)), (int) Math.ceil(need)))
				.withStyle(ChatFormatting.BLUE), true);
		return false;
	}

	/** The whip hand: a little in front of the shoulder of the arm holding the whip. */
	static Vec3 hand(ServerPlayer p) {
		boolean inMain = Mage.isWand(p.getMainHandItem());
		boolean rightHanded = p.getMainArm() == HumanoidArm.RIGHT;
		double side = (inMain ? rightHanded : !rightHanded) ? 1 : -1;
		double yaw = p.yBodyRot * Mth.DEG_TO_RAD;
		Vec3 forward = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
		Vec3 right = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw));
		return p.position().add(0, p.isShiftKeyDown() ? 0.95 : 1.15, 0).add(right.scale(0.38 * side)).add(forward.scale(0.35));
	}

	// ---------------------------------------------------------------
	// Taunts: a taunted mob goes for the Warden
	// ---------------------------------------------------------------

	private record Taunt(UUID owner, long until) {
	}

	private static final Map<Mob, Taunt> TAUNTS = new HashMap<>();

	static void taunt(LivingEntity e, ServerPlayer owner, int ticks, long now) {
		if (!(e instanceof Mob m) || ticks <= 0 || !m.isAlive()) return;
		Taunt was = TAUNTS.get(m);
		long until = now + ticks;
		if (was != null && was.owner().equals(owner.getUUID()) && was.until() > until) until = was.until();
		TAUNTS.put(m, new Taunt(owner.getUUID(), until));
		m.setTarget(owner);
	}

	/** Every mob enemy within {@code r} of {@code c} is taunted. Returns how many. */
	private static int tauntAround(ServerPlayer p, Vec3 c, double r, int ticks, long now) {
		int n = 0;
		for (LivingEntity e : Handhelds.enemies(p, p.serverLevel(), c, r)) {
			if (e instanceof Mob) {
				taunt(e, p, ticks, now);
				n++;
			}
		}
		return n;
	}

	/** Taunted by anyone. */
	public static boolean taunted(Mob m) {
		return TAUNTS.containsKey(m);
	}

	public static boolean taunted(Mob m, ServerPlayer by) {
		Taunt t = TAUNTS.get(m);
		return t != null && t.owner().equals(by.getUUID());
	}

	private static void tickTaunts(MinecraftServer server, long now) {
		if (TAUNTS.isEmpty() || now % 5 != 0) return;
		double range = Math.max(4, AuraConfig.MAGE_WARDEN_TAUNT_RANGE);
		for (Iterator<Map.Entry<Mob, Taunt>> it = TAUNTS.entrySet().iterator(); it.hasNext(); ) {
			var e = it.next();
			Mob m = e.getKey();
			Taunt t = e.getValue();
			ServerPlayer owner = online(server, t.owner());
			if (!m.isAlive() || m.isRemoved() || now >= t.until() || owner == null || !owner.isAlive() || owner.level() != m.level()
					|| owner.distanceToSqr(m) > range * range || owner.isCreative() || owner.isSpectator()) {
				it.remove();
				continue;
			}
			if (m.getTarget() != owner) m.setTarget(owner);
		}
	}

	// ---------------------------------------------------------------
	// Stone Tithe (passive): blocked damage gives mana back
	// ---------------------------------------------------------------

	/** player -> {the second it counts for, mana given in it}. */
	private static final Map<UUID, double[]> TITHE = new HashMap<>();

	static void tithe(ServerPlayer p, float blocked) {
		if (blocked <= 0 || p.getServer() == null || !AuraAbilities.hasAbility(Mage.data(p), Ability.STONE_TITHE)) return;
		long second = now(p.getServer()) / 20;
		double[] t = TITHE.computeIfAbsent(p.getUUID(), x -> new double[]{second, 0});
		if (t[0] != second) {
			t[0] = second;
			t[1] = 0;
		}
		double room = Math.max(0, AuraConfig.MAGE_WARDEN_TITHE_CAP_PER_SECOND) - t[1];
		double give = Math.min(room, blocked * Math.max(0, AuraConfig.MAGE_WARDEN_TITHE_MANA_PER_DAMAGE));
		if (give <= 0) return;
		t[1] += give;
		Mage.addMana(p, give);
	}

	// ---------------------------------------------------------------
	// Rune Whip (staff, Mage's Bolt): tap = Shackle, held = Drag
	// ---------------------------------------------------------------

	private static final int LASH_OUT = 3, LASH_BACK = 4;
	/** 5.79.0 (Toast's whip model): the lash is braided slate, thinning to a glowing rune cracker, on a curve. */
	private static final double LINK = 0.55;
	private static final BlockState LASH = Blocks.DEEPSLATE_TILES.defaultBlockState(), CRACKER = Blocks.PRISMARINE_BRICKS.defaultBlockState();
	private static final float LASH_W0 = 0.15f, LASH_W1 = 0.06f, CRACKER_S = 0.13f;

	private static final class Lash {
		final float echo = WaveEcho.share();
		final UUID owner;
		final ServerLevel level;
		final RootCanvas canvas;
		final List<Display.BlockDisplay> links = new ArrayList<>();
		Display.BlockDisplay tip;
		final LivingEntity target;
		final boolean drag;
		/** A Drag lash that hooked its target: it rolls them in by itself (until they are at your feet). */
		boolean reel;
		Vec3 end;
		int t;
		/** 0 = flying out, 1 = holding (a shackle), 2 = coming back. */
		int phase;
		int backT;
		long until;

		Lash(ServerPlayer owner, LivingEntity target, Vec3 end, boolean drag) {
			this.owner = owner.getUUID();
			this.level = owner.serverLevel();
			this.canvas = new RootCanvas(level, BlockPos.containing(owner.getEyePosition()));
			this.target = target;
			this.end = end;
			this.drag = drag;
		}

		/**
		 * The lash from {@code a} toward {@code b}, {@code frac} of the way: thick at the hand, thin at the cracker.
		 * {@code sag} = how far its middle hangs (blocks; 0 = taut), {@code lift} = how far a lash still in the air
		 * arcs up over the line (it straightens as it lands).
		 */
		void draw(Vec3 a, Vec3 b, double frac, double sag, double lift, int interp) {
			Vec3 d = b.subtract(a);
			double len = d.length() * Mth.clamp(frac, 0, 1);
			int n = len < 0.05 ? 0 : Math.max(2, (int) Math.ceil(len / LINK));
			Vec3 dir = len < 1.0e-4 ? new Vec3(0, 1, 0) : d.normalize();
			Vec3 side = dir.cross(new Vec3(0, 1, 0));
			side = side.lengthSqr() < 1.0e-4 ? new Vec3(1, 0, 0) : side.normalize();
			Vec3 up = side.cross(dir).normalize();
			while (links.size() < n) links.add(canvas.piece(LASH, a));
			if (tip == null) {
				tip = canvas.piece(CRACKER, a);
				Props.glow(tip);
			}
			Vec3 prev = a, last = dir;
			for (int i = 0; i < links.size(); i++) {
				Display.BlockDisplay l = links.get(i);
				RootCanvas.moveTo(l, a);
				if (i >= n) {
					RootCanvas.hide(l, a, interp);
					continue;
				}
				double s = (i + 1.0) / n;
				double bow = 4 * s * (1 - s);
				Vec3 next = a.add(dir.scale(len * s)).add(0, -sag * bow, 0).add(up.scale(lift * Math.sin(Math.PI * s)));
				float w = Mth.lerp((float) i / Math.max(1, n - 1), LASH_W0, LASH_W1);
				RootCanvas.stretch(l, prev, next, w, 1.2f, interp);
				last = next.subtract(prev);
				prev = next;
			}
			RootCanvas.moveTo(tip, a);
			if (n == 0) RootCanvas.hide(tip, a, interp);
			else RootCanvas.knot(tip, prev, last, CRACKER_S, interp);
		}
	}

	private static final List<Lash> LASHES = new ArrayList<>();
	/** How high a lash in the air arcs over its line (blocks), and the whip moves (BendingAnimPacket.GESTURE_MAGE variants). */
	private static final double LASH_LIFT = 0.7;
	public static final int GESTURE_CRACK = 6, GESTURE_DRAG = 7;

	/** True while one of {@code p}'s lashes is out (the whip in hand shows its lash-out model). */
	static boolean lashOut(ServerPlayer p) {
		if (LASHES.isEmpty()) return false;
		for (Lash l : LASHES) if (l.owner.equals(p.getUUID())) return true;
		return false;
	}

	/** A lash is gone: the coil comes back to the whip in hand. */
	private static void lashGone(MinecraftServer server, Lash l) {
		l.canvas.discardAll();
		ServerPlayer o = server == null ? null : online(server, l.owner);
		if (o != null && Mage.isWand(o.getMainHandItem()) || o != null && Mage.isWand(o.getOffhandItem())) Mage.refreshStaffs(o);
	}

	/** Charging Drag at the whip: the chain coils, rune motes round the hand. */
	static void chargeFx(ServerLevel level, Vec3 tip, int t) {
		double a = t * 0.6;
		AuraFx.particles(level, AuraFx.dust(RUNE, 0.6f), tip.x + Math.cos(a) * 0.25, tip.y + Math.sin(a * 0.5) * 0.1, tip.z + Math.sin(a) * 0.25, 1, 0, 0, 0, 0);
		if (t % 4 == 0) AuraFx.particles(level, AuraFx.dust(SLATE, 0.8f), tip.x, tip.y, tip.z, 2, 0.12, 0.12, 0.12, 0);
		if (t % 8 == 0) sound(level, tip, AuraSounds.ARMOR_EQUIP_CHAIN, 0.5f, 0.8f + t * 0.01f);
	}

	static void fireBolt(ServerPlayer p, boolean charged, Vec3 tip, long now) {
		ServerLevel level = p.serverLevel();
		// ticket #26: holding while someone is hooked rolled them in meanwhile; letting go throws no second lash
		if (charged && hooked(p) != null) {
			NetworkHandler.sendBendAnim(p, BendingAnimPacket.NONE);
			return;
		}
		double range = Math.max(3, AuraConfig.MAGE_WARDEN_WHIP_RANGE);
		LivingEntity target = Mage.lockOn(p, range);
		Vec3 end;
		if (target == null) {
			Vec3 eye = p.getEyePosition();
			end = level.clip(new ClipContext(eye, eye.add(p.getLookAngle().scale(range)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getLocation();
		} else {
			end = AuraFx.chest(target);
		}
		Lash l = new Lash(p, target, end, charged);
		LASHES.add(l);
		l.draw(hand(p), end, 1.0 / LASH_OUT, 0, LASH_LIFT, 1);
		Mage.refreshStaffs(p);
		sound(level, tip, AuraSounds.TRIDENT_THROW, 0.8f, charged ? 0.7f : 1.1f);
		sound(level, tip, AuraSounds.CHAIN_PLACE, 1.0f, 1.3f);
		NetworkHandler.sendBendAnim(p, BendingAnimPacket.NONE);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_MAGE, charged ? GESTURE_DRAG : GESTURE_CRACK);
		AuraAbilities.markUsed(p, Ability.RUNE_WHIP, now);
	}

	/** The lash reached its end: the crack, then the hit. */
	private static void land(ServerPlayer p, Lash l, long now) {
		ServerLevel level = l.level;
		Vec3 at = l.target != null ? AuraFx.chest(l.target) : l.end;
		sound(level, at, AuraSounds.CHAIN_HIT, 1.2f, l.drag ? 0.6f : 0.9f);
		AuraFx.particles(level, ParticleTypes.CRIT, at.x, at.y, at.z, 10, 0.2, 0.2, 0.2, 0.3);
		AuraFx.particles(level, AuraFx.dust(RUNE, 0.9f), at.x, at.y, at.z, 8, 0.25, 0.25, 0.25, 0);
		LivingEntity t = l.target;
		if (t == null || !t.isAlive() || !Handhelds.enemy(p, t)) {
			l.phase = 2;
			return;
		}
		boolean boss = TimeScale.isBoss(t);
		if (!l.drag) {
			Mage.hit(p, t, AuraConfig.MAGE_WARDEN_WHIP_DAMAGE);
			taunt(t, p, AuraConfig.MAGE_WARDEN_WHIP_TAUNT_TICKS, now);
			if (!t.isAlive()) {
				l.phase = 2;
				return;
			}
			// one hooked entity per Warden (ticket #26): a newer chain replaces the older one
			releaseOthers(p, l);
			l.phase = 1;
			l.until = now + Math.max(1, AuraConfig.MAGE_WARDEN_SHACKLE_TICKS);
			sound(level, at, AuraSounds.CHAIN_PLACE, 1.0f, 0.6f);
			return;
		}
		Mage.hit(p, t, AuraConfig.MAGE_WARDEN_DRAG_DAMAGE);
		taunt(t, p, AuraConfig.MAGE_WARDEN_WHIP_TAUNT_TICKS, now);
		if (!t.isAlive() || boss) {
			l.phase = 2;
			return;
		}
		// hooked: the chain stays and rolls the target in (ticket #26)
		releaseOthers(p, l);
		l.phase = 1;
		l.reel = true;
		l.until = now + Math.max(1, AuraConfig.MAGE_WARDEN_REEL_MAX_TICKS);
		sound(level, at, AuraSounds.CHAIN_PLACE, 1.0f, 0.6f);
	}

	/** A Warden holds one entity at a time: every other hooked lash of {@code p} lets go. */
	private static void releaseOthers(ServerPlayer p, Lash keep) {
		for (Lash o : LASHES) {
			if (o == keep || o.phase != 1 || !o.owner.equals(p.getUUID())) continue;
			o.phase = 2;
			if (o.target != null && o.target != keep.target) SpellMark.clear(o.target, SpellMark.Kind.SHACKLE);
		}
	}

	/** The entity {@code p} has hooked right now (a shackle or a Drag chain), or null. */
	private static LivingEntity hooked(ServerPlayer p) {
		for (Lash l : LASHES) if (l.phase == 1 && l.owner.equals(p.getUUID()) && l.target != null && l.target.isAlive()) return l.target;
		return null;
	}

	/** The staff key is held with a Rune Whip (Mage.tickBolt, every tick): a hooked target is rolled in meanwhile. */
	static void reelHeld(ServerPlayer p, long now) {
		if (hooked(p) != null) REELING.put(p.getUUID(), now);
	}

	private static final Map<UUID, Long> REELING = new HashMap<>();

	/** Rolls {@code t} toward the spot in front of {@code p}; returns true once it is there. */
	private static boolean reel(ServerPlayer p, LivingEntity t) {
		Vec3 look = p.getLookAngle();
		Vec3 flat = new Vec3(look.x, 0, look.z);
		flat = flat.lengthSqr() < 1.0e-4 ? Vec3.ZERO : flat.normalize();
		Vec3 d = p.position().add(flat.scale(1.6)).subtract(t.position());
		double h = Math.sqrt(d.x * d.x + d.z * d.z);
		if (h < 1.2) return true;
		double sp = Math.min(0.75, 0.3 + h * 0.06) * Math.max(0.1, AuraConfig.MAGE_WARDEN_DRAG_STRENGTH);
		double vy = t.onGround() ? 0.12 : Mth.clamp(d.y * 0.1, -0.1, 0.2);
		t.stopUsingItem();
		t.setDeltaMovement(d.x / h * sp, vy, d.z / h * sp);
		t.hurtMarked = true;
		t.fallDistance = 0;
		return false;
	}

	/** Returns false once the chain is gone. */
	private static boolean tickLash(MinecraftServer server, Lash l, long now) {
		ServerPlayer p = online(server, l.owner);
		if (p == null || !p.isAlive() || p.level() != l.level || !isWarden(p)) return false;
		l.t++;
		Vec3 from = hand(p);
		if (l.phase == 0) {
			if (l.target != null && l.target.isAlive()) l.end = AuraFx.chest(l.target);
			double f = (l.t + 1.0) / LASH_OUT;
			l.draw(from, l.end, f, 0, LASH_LIFT * (1 - f), 1);
			if (l.t + 1 >= LASH_OUT) WaveEcho.as(l.echo, () -> land(p, l, now));
			return true;
		}
		if (l.phase == 1) {
			LivingEntity t = l.target;
			double leash = Math.max(2, AuraConfig.MAGE_WARDEN_SHACKLE_LEASH);
			if (t == null || !t.isAlive() || t.isRemoved() || t.level() != l.level || now >= l.until || t.distanceToSqr(p) > leash * leash * 9) {
				l.phase = 2;
				if (t != null) SpellMark.clear(t, SpellMark.Kind.SHACKLE);
			} else {
				SpellMark.put(t, SpellMark.Kind.SHACKLE, (int) (l.until - now));
				l.end = AuraFx.chest(t);
				double d = Math.sqrt(t.distanceToSqr(p));
				Long held = REELING.get(l.owner);
				boolean reeling = !TimeScale.isBoss(t) && (l.reel || held != null && now - held <= 1);
				if (reeling) {
					if (reel(p, t) && l.reel) {
						// it is at your feet: a Drag chain lets go there
						l.phase = 2;
						SpellMark.clear(t, SpellMark.Kind.SHACKLE);
						return true;
					}
					if (l.t % 5 == 0) sound(l.level, l.end, AuraSounds.CHAIN_HIT, 0.5f, 0.7f);
				} else if (d > leash && !TimeScale.isBoss(t)) {
					Vec3 pull = p.position().subtract(t.position()).normalize().scale(Math.min(0.6, (d - leash) * 0.3 + 0.15));
					t.setDeltaMovement(t.getDeltaMovement().add(pull.x, Math.max(0, pull.y) * 0.5, pull.z));
					t.hurtMarked = true;
					if (l.t % 6 == 0) sound(l.level, l.end, AuraSounds.CHAIN_HIT, 0.6f, 1.4f);
				}
				// slack while the shackled one stays near, taut once the leash pulls
				double sag = d > leash ? 0.04 : Mth.clamp(0.12 + 0.05 * (leash - d), 0.12, 0.55);
				l.draw(from, l.end, 1, sag, 0, 1);
				if (l.t % 4 == 0) {
					Vec3 m = from.lerp(l.end, l.level.random.nextDouble());
					AuraFx.particles(l.level, AuraFx.dust(RUNE, 0.6f), m.x, m.y, m.z, 1, 0.05, 0.05, 0.05, 0);
				}
				return true;
			}
		}
		// coming back: a dragged target pulls the end along with it
		if (l.drag && l.target != null && l.target.isAlive()) l.end = AuraFx.chest(l.target);
		l.backT++;
		l.draw(from, l.end, 1 - (double) l.backT / LASH_BACK, l.drag ? 0 : 0.35, 0, 1);
		return l.backT < LASH_BACK;
	}

	/** Purify (Healer) breaks shackles on {@code e}. */
	public static boolean purify(LivingEntity e) {
		boolean any = false;
		for (Lash l : LASHES) {
			if (l.target == e && l.phase == 1) {
				l.phase = 2;
				SpellMark.clear(e, SpellMark.Kind.SHACKLE);
				any = true;
			}
		}
		return any;
	}

	public static boolean shackled(LivingEntity e) {
		for (Lash l : LASHES) if (l.target == e && l.phase == 1) return true;
		return false;
	}

	// ---------------------------------------------------------------
	// Key charges (tap or hold on the same key)
	// ---------------------------------------------------------------

	private static final class Charge {
		int t;
		/** War Cry: roaring. */
		boolean held;
		/** Barrier key: the running Slateskin (null = not yet / tap). */
		Slate slate;
		/** Barrier key: held into a lockout, nothing happens on release. */
		boolean dead;
	}

	private static final Map<UUID, Charge> CRY = new HashMap<>(), KEY2 = new HashMap<>(), KEY3 = new HashMap<>();

	// ---------------------------------------------------------------
	// War Cry (key 1)
	// ---------------------------------------------------------------

	static boolean cryPress(ServerPlayer p, long now) {
		if (CRY.containsKey(p.getUUID()) || Mage.busy(p) || !isWarden(p)) return false;
		if (!Mage.castReady(p, now) || !canAfford(p, Mage.price(p, Ability.WAR_CRY, AuraConfig.MAGE_WARDEN_CRY_COST))) return false;
		Mage.casted(p, now);
		CRY.put(p.getUUID(), new Charge());
		return true;
	}

	public static void cryRelease(ServerPlayer p, long now) {
		Charge c = CRY.remove(p.getUUID());
		if (c == null) return;
		if (c.held) {
			endRoar(p);
		} else if (Mage.spend(p, Mage.price(p, Ability.WAR_CRY, AuraConfig.MAGE_WARDEN_CRY_COST))) {
			roar(p, now, true);
			AuraAbilities.markUsed(p, Ability.WAR_CRY, now);
		}
	}

	private static void roar(ServerPlayer p, long now, boolean first) {
		ServerLevel level = p.serverLevel();
		double r = Math.max(1, AuraConfig.MAGE_WARDEN_CRY_RADIUS);
		int n = tauntAround(p, p.position(), r, AuraConfig.MAGE_WARDEN_CRY_TAUNT_TICKS, now);
		if (!first) return;
		Vec3 c = AuraFx.chest(p);
		sound(level, c, AuraSounds.RAVAGER_ROAR, 1.4f, 0.75f + level.random.nextFloat() * 0.1f);
		sound(level, c, AuraSounds.BELL_RESONATE, 0.6f, 0.6f);
		// rings racing out over the ground, a block apart, and runes rising where taunted mobs stand
		for (int i = 0; i < 4; i++) {
			double rr = 1.2 + i * (r - 1.2) / 3.0;
			AuraFx.later(p.getServer(), i * 2, () -> AuraFx.ring(level, p.getX(), p.getY() + 0.15, p.getZ(), rr, AuraFx.dust(RUNE, 1.1f), (int) (rr * 8) + 10));
		}
		for (LivingEntity e : Handhelds.enemies(p, level, p.position(), r)) {
			if (!(e instanceof Mob)) continue;
			Vec3 ec = AuraFx.chest(e);
			AuraFx.particles(level, ParticleTypes.ANGRY_VILLAGER, ec.x, ec.y + e.getBbHeight() * 0.5, ec.z, 1, 0.1, 0.1, 0.1, 0);
		}
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_MAGE, 2);
		com.toast.aurapoints.AuraPoints.LOGGER.debug("[warden] {} roared ({} taunted)", p.getGameProfile().getName(), n);
	}

	private static void endRoar(ServerPlayer p) {
		NetworkHandler.sendBendAnim(p, BendingAnimPacket.NONE);
		ServerLevel level = p.serverLevel();
		sound(level, p.position(), AuraSounds.BELL_RESONATE, 0.5f, 0.5f);
	}

	/** Returns false once the War Cry key is done (a roar running out of mana or time). */
	private static boolean tickCry(ServerPlayer p, Charge c, long now) {
		if (!p.isAlive() || !isWarden(p)) {
			if (c.held) endRoar(p);
			return false;
		}
		c.t++;
		int hold = Math.max(1, AuraConfig.MAGE_WARDEN_CRY_HOLD_TICKS);
		if (!c.held) {
			if (c.t < hold) return true;
			if (!Mage.spend(p, Mage.price(p, Ability.WAR_CRY, AuraConfig.MAGE_WARDEN_CRY_COST))) return false;
			c.held = true;
			roar(p, now, true);
			NetworkHandler.sendBendAnim(p, BendingAnimPacket.WAND_RAISE);
			AuraAbilities.markUsed(p, Ability.WAR_CRY, now);
			return true;
		}
		if (c.t - hold > AuraAbilities.holdLimit(p, Math.max(1, AuraConfig.MAGE_WARDEN_CRY_MAX_TICKS)) || !Mage.drain(p, Mage.price(p, Ability.WAR_CRY, AuraConfig.MAGE_WARDEN_CRY_DRAIN))) {
			endRoar(p);
			return false;
		}
		if (c.t % 10 == 0) {
			roar(p, now, false);
			ServerLevel level = p.serverLevel();
			double ar = Math.max(1, AuraConfig.MAGE_WARDEN_CRY_ALLY_RADIUS);
			int amp = Math.max(0, AuraConfig.MAGE_WARDEN_CRY_RESIST_LEVEL - 1);
			for (ServerPlayer mate : players(level)) {
				if (mate.distanceToSqr(p) > ar * ar || !Allies.friendly(p, mate)) continue;
				if (AuraConfig.MAGE_WARDEN_CRY_RESIST_LEVEL > 0) mate.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 30, amp, true, true, true), p);
				if (mate != p) {
					Vec3 mc = AuraFx.chest(mate);
					AuraFx.particles(level, AuraFx.dust(RUNE, 0.8f), mc.x, mc.y, mc.z, 4, 0.3, 0.4, 0.3, 0);
				}
			}
			AuraFx.ring(level, p.getX(), p.getY() + 0.15, p.getZ(), ar, AuraFx.dust(RUNE_DEEP, 0.9f), (int) (ar * 8) + 10);
			if (c.t % 20 == 0) sound(level, p.position(), AuraSounds.RAVAGER_ROAR, 0.7f, 0.65f);
		}
		return true;
	}

	// ---------------------------------------------------------------
	// Key 2: Rune Wall (tap) / Slateskin (hold)
	// ---------------------------------------------------------------

	private static final class Slate {
		int t;
		float soaked;
		RootCanvas canvas;
		final List<Display.BlockDisplay> plates = new ArrayList<>();
		long lastClink;
	}

	/** player -> the tick their next Slateskin may start. */
	private static final Map<UUID, Long> LOCKOUT = new HashMap<>();

	static boolean barrierPress(ServerPlayer p, long now) {
		if (KEY2.containsKey(p.getUUID()) || Mage.busy(p) || !isWarden(p)) return false;
		if (!Mage.castReady(p, now) || !canAfford(p, Mage.price(p, Ability.RUNE_WALL, Math.min(AuraConfig.MAGE_WARDEN_WALL_COST, AuraConfig.MAGE_WARDEN_SLATE_COST)))) return false;
		Mage.casted(p, now);
		KEY2.put(p.getUUID(), new Charge());
		return true;
	}

	public static void barrierRelease(ServerPlayer p, long now) {
		Charge c = KEY2.remove(p.getUUID());
		if (c == null) return;
		if (c.slate != null) {
			endSlate(p, c.slate, true, now);
		} else if (!c.dead && c.t < Math.max(1, AuraConfig.MAGE_WARDEN_BARRIER_HOLD_TICKS)) {
			wall(p, now);
		}
	}

	private static boolean tickKey2(ServerPlayer p, Charge c, long now) {
		if (!p.isAlive() || !isWarden(p)) {
			if (c.slate != null) endSlate(p, c.slate, p.isAlive(), now);
			return false;
		}
		c.t++;
		if (c.dead) return true;
		if (c.slate == null) {
			if (c.t < Math.max(1, AuraConfig.MAGE_WARDEN_BARRIER_HOLD_TICKS)) return true;
			Long until = LOCKOUT.get(p.getUUID());
			if (until != null && now < until) {
				p.displayClientMessage(Component.literal(String.format(java.util.Locale.ROOT, "Your skin is still cracked: %.1fs", (until - now) / 20f)).withStyle(ChatFormatting.GRAY), true);
				c.dead = true;
				return true;
			}
			if (!Mage.spend(p, Mage.price(p, Ability.RUNE_WALL, AuraConfig.MAGE_WARDEN_SLATE_COST))) {
				c.dead = true;
				return true;
			}
			c.slate = startSlate(p);
			AuraAbilities.markUsed(p, Ability.RUNE_WALL, now);
			return true;
		}
		Slate s = c.slate;
		s.t++;
		int max = Math.max(1, AuraConfig.MAGE_WARDEN_SLATE_MAX_TICKS);
		double f = Mth.clamp((double) s.t / max, 0, 1);
		double drain = Mth.lerp(f, AuraConfig.MAGE_WARDEN_SLATE_DRAIN_START, AuraConfig.MAGE_WARDEN_SLATE_DRAIN_END);
		if (s.t > max || !Mage.drain(p, Mage.price(p, Ability.RUNE_WALL, drain))) {
			endSlate(p, s, true, now);
			return false;
		}
		tickSlate(p, s, now);
		return true;
	}

	private static Slate startSlate(ServerPlayer p) {
		Slate s = new Slate();
		AttributeInstance speed = p.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) {
			speed.removeModifier(SLATE_ID);
			double slow = Mth.clamp(AuraConfig.MAGE_WARDEN_SLATE_SLOW, 0, 1);
			if (slow > 0) speed.addTransientModifier(new AttributeModifier(SLATE_ID, -slow, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
		p.setSprinting(false);
		ServerLevel level = p.serverLevel();
		s.canvas = new RootCanvas(level, BlockPos.containing(p.getEyePosition()));
		// plates of slate over the chest, back, sides and shins, rune plates among them
		for (int i = 0; i < 6; i++) {
			BlockState b = i == 0 || i == 3 ? Blocks.CHISELED_DEEPSLATE.defaultBlockState() : Blocks.DEEPSLATE_TILES.defaultBlockState();
			Display.BlockDisplay d = s.canvas.piece(b, p.position());
			s.plates.add(d);
		}
		placePlates(p, s, 0, 4);
		Vec3 c = AuraFx.chest(p);
		sound(level, c, AuraSounds.DEEPSLATE_STEP, 1.2f, 0.6f);
		sound(level, c, AuraSounds.STONE_PLACE, 1.0f, 0.5f);
		var slate = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.DEEPSLATE.defaultBlockState());
		AuraFx.ring(level, p.getX(), p.getY() + 0.3, p.getZ(), 1.1, slate, 16);
		sendSlate(p, true);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_MAGE, 3);
		return s;
	}

	/** Plates sit round the body (they turn with it); {@code spread} pushes them out (0 = on the skin). */
	private static void placePlates(ServerPlayer p, Slate s, double spread, int interp) {
		double yaw = p.yBodyRot * Mth.DEG_TO_RAD;
		Vec3 fwd = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
		Vec3 right = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw));
		Quaternionf turn = new Quaternionf().rotateY((float) -yaw);
		boolean low = p.isShiftKeyDown();
		double chest = low ? 0.95 : 1.15, shin = 0.4;
		Vec3 base = p.position();
		Object[][] spots = {
				{base.add(0, chest, 0).add(fwd.scale(0.2 + spread)), new Vector3f(0.55f, 0.7f, 0.1f), turn},
				{base.add(0, chest, 0).add(fwd.scale(-0.2 - spread)), new Vector3f(0.55f, 0.7f, 0.1f), turn},
				{base.add(0, chest + 0.05, 0).add(right.scale(0.36 + spread)), new Vector3f(0.1f, 0.5f, 0.32f), turn},
				{base.add(0, chest + 0.05, 0).add(right.scale(-0.36 - spread)), new Vector3f(0.1f, 0.5f, 0.32f), turn},
				{base.add(0, shin, 0).add(fwd.scale(0.16 + spread)).add(right.scale(0.12)), new Vector3f(0.22f, 0.45f, 0.08f), turn},
				{base.add(0, shin, 0).add(fwd.scale(0.16 + spread)).add(right.scale(-0.12)), new Vector3f(0.22f, 0.45f, 0.08f), turn},
		};
		for (int i = 0; i < s.plates.size() && i < spots.length; i++) {
			Display.BlockDisplay d = s.plates.get(i);
			RootCanvas.moveTo(d, base);
			RootCanvas.cube(d, (Vec3) spots[i][0], (Quaternionf) spots[i][2], (Vector3f) spots[i][1], interp);
		}
	}

	private static void tickSlate(ServerPlayer p, Slate s, long now) {
		if (p.isSprinting()) p.setSprinting(false);
		placePlates(p, s, 0, 1);
		ServerLevel level = p.serverLevel();
		if (s.t % 5 == 0) tauntAround(p, p.position(), Math.max(1, AuraConfig.MAGE_WARDEN_SLATE_TAUNT_RADIUS), 20, now);
		if (s.t % 4 == 0) {
			var slate = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.DEEPSLATE.defaultBlockState());
			AuraFx.particles(level, slate, p.getX(), p.getY() + 0.9, p.getZ(), 2, 0.25, 0.5, 0.25, 0);
			AuraFx.particles(level, AuraFx.dust(RUNE, 0.6f), p.getX(), p.getY() + 1.0, p.getZ(), 1, 0.3, 0.5, 0.3, 0);
		}
		if (s.t % 20 == 0) sound(level, p.position(), AuraSounds.DEEPSLATE_STEP, 0.6f, 0.5f);
	}

	/** Slateskin ends: the slate cracks off and flies out; the burst grows with what it soaked. */
	private static void endSlate(ServerPlayer p, Slate s, boolean burst, long now) {
		AttributeInstance speed = p.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) speed.removeModifier(SLATE_ID);
		sendSlate(p, false);
		MinecraftServer server = p.getServer();
		LOCKOUT.put(p.getUUID(), now + Math.max(0, AuraConfig.MAGE_WARDEN_SLATE_LOCKOUT_TICKS));
		if (s.canvas != null) {
			ServerLevel level = s.canvas.level;
			var rnd = level.random;
			if (burst && server != null) {
				Vec3 mid = AuraFx.chest(p);
				for (Display.BlockDisplay d : s.plates) {
					Vec3 out = new Vec3(rnd.nextGaussian(), 0.4 + rnd.nextDouble() * 0.6, rnd.nextGaussian()).normalize();
					Quaternionf tumble = new Quaternionf().rotateXYZ(rnd.nextFloat() * 4, rnd.nextFloat() * 4, rnd.nextFloat() * 4);
					RootCanvas.cube(d, mid.add(out.scale(2.5 + rnd.nextDouble() * 1.5)).add(0, -1.2, 0), tumble, new Vector3f(0.18f), 10);
				}
				RootCanvas canvas = s.canvas;
				AuraFx.later(server, 11, canvas::discardAll);
			} else {
				s.canvas.discardAll();
			}
		}
		if (!burst || !p.isAlive()) return;
		ServerLevel level = p.serverLevel();
		Vec3 c = AuraFx.chest(p);
		double r = Math.max(1, AuraConfig.MAGE_WARDEN_BURST_RADIUS);
		float soaked = Math.max(0, s.soaked);
		float dmg = (float) Math.min(AuraConfig.MAGE_WARDEN_BURST_DAMAGE_MAX, AuraConfig.MAGE_WARDEN_BURST_DAMAGE + soaked * AuraConfig.MAGE_WARDEN_BURST_SOAK_FACTOR);
		double kb = Math.min(AuraConfig.MAGE_WARDEN_BURST_KNOCKBACK_MAX, AuraConfig.MAGE_WARDEN_BURST_KNOCKBACK + soaked * AuraConfig.MAGE_WARDEN_BURST_KNOCKBACK_PER_SOAK);
		for (LivingEntity e : Handhelds.enemies(p, level, c, r)) {
			Mage.hit(p, e, dmg);
			push(p.position(), e, kb, 0.3);
		}
		var slate = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.DEEPSLATE_TILES.defaultBlockState());
		AuraFx.particles(level, slate, c.x, c.y, c.z, 60 + (int) Math.min(80, soaked * 3), 0.5, 0.7, 0.5, 0.35);
		AuraFx.ring(level, p.getX(), p.getY() + 0.2, p.getZ(), r, AuraFx.dust(RUNE, 1.2f), (int) (r * 10) + 10);
		sound(level, c, AuraSounds.DEEPSLATE_BREAK, 1.6f, 0.6f);
		sound(level, c, AuraSounds.MACE_SMASH_GROUND, 1.0f, 0.8f);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_MAGE, 1);
	}

	/** Pushed away from {@code from}: {@code strength} sideways, {@code up} up. */
	private static void push(Vec3 from, LivingEntity e, double strength, double up) {
		Vec3 d = e.position().subtract(from);
		Vec3 flat = new Vec3(d.x, 0, d.z);
		flat = flat.lengthSqr() < 1.0e-4 ? new Vec3(e.level().random.nextGaussian(), 0, e.level().random.nextGaussian()).normalize() : flat.normalize();
		e.push(flat.x * strength, up, flat.z * strength);
		e.hurtMarked = true;
	}

	/** Tells the Warden's client (stone screen edges, no sprint). */
	private static void sendSlate(ServerPlayer p, boolean on) {
		NetworkHandler.sendFx(p, FxPacket.WARDEN, p.getId(), on ? "slate,on" : "slate,off");
	}

	public static boolean slateskin(ServerPlayer p) {
		Charge c = KEY2.get(p.getUUID());
		return c != null && c.slate != null;
	}

	/**
	 * Any hit on anyone (AuraPoints.onIncomingDamage, before armor): a Warden in Slateskin takes none of it (the void and
	 * /kill excepted). Returns true if the hit is cancelled.
	 */
	public static boolean slateImmune(LivingEntity victim, DamageSource source, float amount) {
		if (KEY2.isEmpty() || !(victim instanceof ServerPlayer p)) return false;
		Charge c = KEY2.get(p.getUUID());
		if (c == null || c.slate == null || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return false;
		Slate s = c.slate;
		s.soaked += Math.max(0, amount);
		tithe(p, amount);
		long now = now(p.getServer());
		if (now - s.lastClink >= 4 && p.getServer() != null) {
			s.lastClink = now;
			ServerLevel level = p.serverLevel();
			Vec3 at = AuraFx.chest(p);
			sound(level, at, AuraSounds.STONE_HIT, 1.0f, 0.7f + level.random.nextFloat() * 0.2f);
			AuraFx.particles(level, ParticleTypes.CRIT, at.x, at.y, at.z, 6, 0.3, 0.4, 0.3, 0.2);
		}
		return true;
	}

	// ---- Rune Wall ----

	private static final int WALL_RISE = 5, WALL_SINK = 10;
	private static final double WALL_THICK = 0.5;

	private static final class Wall {
		final UUID owner;
		final ServerLevel level;
		final Vec3 base, fwd, right;
		final RootCanvas canvas;
		final List<Object[]> pieces = new ArrayList<>();
		final int width;
		double top;
		int age;

		Wall(UUID owner, ServerLevel level, Vec3 base, Vec3 fwd, int width) {
			this.owner = owner;
			this.level = level;
			this.base = base;
			this.fwd = fwd;
			this.right = new Vec3(-fwd.z, 0, fwd.x);
			this.width = width;
			this.canvas = new RootCanvas(level, BlockPos.containing(base).above(2));
		}

		Vec3 local(Vec3 p) {
			Vec3 d = p.subtract(base);
			return new Vec3(d.dot(right), d.y, d.dot(fwd));
		}

		boolean inside(AABB box, double margin) {
			Vec3 c = local(box.getCenter());
			double hx = (Math.abs(right.x) * box.getXsize() + Math.abs(right.z) * box.getZsize()) / 2;
			double hz = (Math.abs(fwd.x) * box.getXsize() + Math.abs(fwd.z) * box.getZsize()) / 2;
			return Math.abs(c.x) < width / 2.0 + hx + margin && Math.abs(c.z) < WALL_THICK / 2 + hz + margin
					&& box.maxY > base.y - 0.5 && box.minY < top + margin;
		}
	}

	private static final List<Wall> WALLS = new ArrayList<>();

	private static void wall(ServerPlayer p, long now) {
		if (!Mage.wandReady(p) || !Mage.spend(p, Mage.price(p, Ability.RUNE_WALL, AuraConfig.MAGE_WARDEN_WALL_COST))) return;
		ServerLevel level = p.serverLevel();
		Vec3 look = p.getLookAngle();
		Vec3 fwd = new Vec3(look.x, 0, look.z);
		fwd = fwd.lengthSqr() < 1.0e-4 ? new Vec3(0, 0, 1) : fwd.normalize();
		Vec3 eye = p.getEyePosition();
		double range = Math.max(2, AuraConfig.MAGE_WARDEN_WALL_RANGE);
		Vec3 aim = level.clip(new ClipContext(eye, eye.add(look.scale(range)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getLocation();
		double dist = Mth.clamp(new Vec3(aim.x - p.getX(), 0, aim.z - p.getZ()).length(), 2, range);
		Vec3 at = p.position().add(fwd.scale(dist));
		double y = RootCanvas.surfaceY(level, at, 3, 6);
		Vec3 base = Double.isNaN(y) ? at : new Vec3(at.x, y, at.z);
		Wall w = new Wall(p.getUUID(), level, base, fwd, Math.max(1, AuraConfig.MAGE_WARDEN_WALL_WIDTH));
		buildWall(w);
		WALLS.add(w);
		sound(level, base, AuraSounds.DEEPSLATE_BREAK, 1.6f, 0.5f);
		sound(level, base, AuraSounds.LODESTONE_COMPASS_LOCK, 1.2f, 0.6f);
		var dust = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.DEEPSLATE.defaultBlockState());
		AuraFx.particles(level, dust, base.x, base.y + 0.3, base.z, 50, w.width / 3.0, 0.2, 0.4, 0.2);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_MAGE, 0);
		AuraAbilities.markUsed(p, Ability.RUNE_WALL, now);
	}

	private static void buildWall(Wall w) {
		int h = Math.max(1, AuraConfig.MAGE_WARDEN_WALL_HEIGHT);
		float yaw = (float) Math.atan2(-w.fwd.x, w.fwd.z);
		Quaternionf turn = new Quaternionf().rotateY(-yaw);
		var rnd = w.level.random;
		w.top = w.base.y;
		for (int col = 0; col < w.width; col++) {
			double x = col - (w.width - 1) / 2.0;
			Vec3 foot = w.base.add(w.right.scale(x));
			double gy = RootCanvas.surfaceY(w.level, foot, 2, 4);
			double y0 = Double.isNaN(gy) ? w.base.y : gy;
			for (int row = 0; row < h; row++) {
				BlockState block = row == 0 ? Blocks.POLISHED_DEEPSLATE.defaultBlockState()
						: row == h - 1 ? Blocks.DEEPSLATE_TILES.defaultBlockState()
						: (col + row) % 2 == 0 ? Blocks.CHISELED_DEEPSLATE.defaultBlockState() : Blocks.DEEPSLATE_BRICKS.defaultBlockState();
				Vec3 c = new Vec3(foot.x, y0 + row + 0.5, foot.z);
				Quaternionf rot = new Quaternionf(turn).rotateZ((rnd.nextFloat() - 0.5f) * 0.05f);
				Vector3f size = new Vector3f(0.98f, 0.98f, (float) WALL_THICK);
				var d = w.canvas.piece(block, new Vec3(c.x, w.base.y - 1, c.z));
				w.pieces.add(new Object[]{d, c, size, rot});
				int delay = 1 + (int) Math.abs(x) + row;
				RootCanvas.cube(d, new Vec3(c.x, w.base.y - 0.6, c.z), rot, new Vector3f(size.x, 0.05f, size.z), 0);
				AuraFx.later(w.level.getServer(), delay, () -> {
					if (!d.isRemoved()) RootCanvas.cube(d, c, rot, size, WALL_RISE);
				});
				w.top = Math.max(w.top, y0 + row + 1);
			}
		}
	}

	/** Returns false once the wall has sunk away. */
	private static boolean tickWall(MinecraftServer server, Wall w) {
		ServerPlayer owner = online(server, w.owner);
		int age = w.age++;
		int life = Math.max(WALL_RISE + 2, AuraConfig.MAGE_WARDEN_WALL_TICKS);
		if (owner == null || age > life + WALL_SINK) return false;
		ServerLevel level = w.level;
		if (age < life) {
			double half = w.width / 2.0 + 2;
			Vec3 mid = w.base.add(0, (w.top - w.base.y) / 2, 0);
			AABB area = new AABB(mid, mid).inflate(half, (w.top - w.base.y) / 2 + 2, half);
			for (Projectile pr : level.getEntitiesOfClass(Projectile.class, area, pr -> w.inside(pr.getBoundingBox().expandTowards(pr.getDeltaMovement()), 0.1))) {
				Entity shooter = pr.getOwner();
				if (shooter == owner || shooter != null && !Handhelds.enemy(owner, shooter)) continue;
				var dust = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.DEEPSLATE.defaultBlockState());
				AuraFx.particles(level, dust, pr.getX(), pr.getY(), pr.getZ(), 10, 0.15, 0.15, 0.15, 0.1);
				level.playSound(null, pr.getX(), pr.getY(), pr.getZ(), AuraSounds.STONE_HIT.value(), SoundSource.PLAYERS, 1.0f, 1.2f);
				pr.discard();
				tithe(owner, AuraConfig.MAGE_WARDEN_TITHE_WALL_SHOT_VALUE);
			}
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, area, e -> Handhelds.enemy(owner, e) && w.inside(e.getBoundingBox(), 0.1))) {
				Vec3 l = w.local(e.position());
				double side = l.z >= 0 ? 1 : -1;
				double out = side * (WALL_THICK / 2 + e.getBbWidth() / 2 + 0.15) - l.z;
				Vec3 to = e.position().add(w.fwd.scale(out));
				if (e instanceof ServerPlayer sp) sp.connection.teleport(to.x, to.y, to.z, sp.getYRot(), sp.getXRot());
				else e.teleportTo(to.x, to.y, to.z);
				e.setDeltaMovement(w.fwd.scale(side * 0.25));
				e.hurtMarked = true;
			}
			if (age % 8 == 0) {
				AuraFx.particles(level, AuraFx.dust(RUNE, 0.8f), w.base.x, (w.base.y + w.top) / 2, w.base.z, 4,
						Math.abs(w.right.x) * w.width / 2.5 + 0.1, (w.top - w.base.y) / 3, Math.abs(w.right.z) * w.width / 2.5 + 0.1, 0);
			}
		}
		if (age == life) {
			// it sinks back into the ground
			for (Object[] pc : w.pieces) {
				Display.BlockDisplay d = (Display.BlockDisplay) pc[0];
				Vec3 c = (Vec3) pc[1];
				RootCanvas.cube(d, new Vec3(c.x, w.base.y - 0.6, c.z), (Quaternionf) pc[3], new Vector3f(((Vector3f) pc[2]).x, 0.05f, ((Vector3f) pc[2]).z), WALL_SINK);
			}
			Vec3 mid = w.base.add(0, 0.2, 0);
			var dust = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.DEEPSLATE.defaultBlockState());
			AuraFx.particles(level, dust, mid.x, mid.y, mid.z, 40, w.width / 3.0, 0.2, 0.4, 0.1);
			level.playSound(null, mid.x, mid.y, mid.z, AuraSounds.DEEPSLATE_STEP.value(), SoundSource.PLAYERS, 1.5f, 0.5f);
		}
		return true;
	}

	// ---------------------------------------------------------------
	// Key 3: Rune Boulder (tap) / Rune Slam (hold)
	// ---------------------------------------------------------------

	private static final class Rock {
		final UUID owner;
		final ServerLevel level;
		final RootCanvas canvas;
		final Display.BlockDisplay d;
		Vec3 pos, vel;
		double travelled;
		int t;

		Rock(ServerPlayer owner, Vec3 pos, Vec3 vel) {
			this.owner = owner.getUUID();
			this.level = owner.serverLevel();
			this.canvas = new RootCanvas(level, BlockPos.containing(pos));
			this.d = canvas.piece(Blocks.CHISELED_DEEPSLATE.defaultBlockState(), pos);
			this.pos = pos;
			this.vel = vel;
		}
	}

	private static final List<Rock> ROCKS = new ArrayList<>();
	private static final float ROCK_SIZE = 0.7f;

	static boolean orbPress(ServerPlayer p, long now) {
		if (KEY3.containsKey(p.getUUID()) || Mage.busy(p) || !isWarden(p)) return false;
		if (!Mage.castReady(p, now) || !Mage.wandReady(p)
				|| !canAfford(p, Mage.price(p, Ability.RUNE_BOULDER, Math.min(AuraConfig.MAGE_WARDEN_BOULDER_COST, AuraConfig.MAGE_WARDEN_SLAM_COST)))) return false;
		Mage.casted(p, now);
		KEY3.put(p.getUUID(), new Charge());
		NetworkHandler.sendBendAnim(p, BendingAnimPacket.WAND_POINT);
		return true;
	}

	public static void orbRelease(ServerPlayer p, long now) {
		Charge c = KEY3.remove(p.getUUID());
		if (c == null) return;
		NetworkHandler.sendBendAnim(p, BendingAnimPacket.NONE);
		if (c.t < Math.max(1, AuraConfig.MAGE_WARDEN_ORB_HOLD_TICKS)) boulder(p, now);
		else slam(p, now);
	}

	private static boolean tickKey3(ServerPlayer p, Charge c, long now) {
		if (!p.isAlive() || !isWarden(p) || !Mage.holdsStaff(p)) {
			NetworkHandler.sendBendAnim(p, BendingAnimPacket.NONE);
			return false;
		}
		c.t++;
		int hold = Math.max(1, AuraConfig.MAGE_WARDEN_ORB_HOLD_TICKS);
		ServerLevel level = p.serverLevel();
		if (c.t == hold) {
			NetworkHandler.sendBendAnim(p, BendingAnimPacket.WAND_RAISE);
			sound(level, p.position(), AuraSounds.GRINDSTONE_USE, 0.7f, 0.6f);
		}
		if (c.t >= hold && c.t % 3 == 0) {
			double grow = Math.min(1.0, (c.t - hold + 3) / 12.0);
			AuraFx.ring(level, p.getX(), p.getY() + 0.1, p.getZ(), Math.max(0.5, AuraConfig.MAGE_WARDEN_SLAM_RADIUS) * grow, AuraFx.dust(RUNE, 0.9f), 24);
		}
		// held long enough: it slams by itself
		if (c.t >= hold + 60) {
			NetworkHandler.sendBendAnim(p, BendingAnimPacket.NONE);
			slam(p, now);
			return false;
		}
		return true;
	}

	private static void boulder(ServerPlayer p, long now) {
		if (!Mage.spend(p, Mage.price(p, Ability.RUNE_BOULDER, AuraConfig.MAGE_WARDEN_BOULDER_COST))) return;
		Vec3 start = Mage.tipPointed(p);
		Vec3 vel = p.getLookAngle().scale(Math.max(0.3, AuraConfig.MAGE_WARDEN_BOULDER_SPEED));
		Rock r = new Rock(p, start, vel);
		RootCanvas.cube(r.d, start, new Quaternionf(), new Vector3f(ROCK_SIZE), 0);
		ROCKS.add(r);
		ServerLevel level = p.serverLevel();
		sound(level, start, AuraSounds.STONE_PLACE, 1.0f, 0.6f);
		sound(level, start, AuraSounds.TRIDENT_THROW, 0.6f, 0.5f);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_MAGE, 0);
		AuraAbilities.markUsed(p, Ability.RUNE_BOULDER, now);
	}

	/** Returns false once the boulder hit something or flew its range. */
	private static boolean tickRock(MinecraftServer server, Rock r, long now) {
		ServerPlayer p = online(server, r.owner);
		if (p == null || p.level() != r.level) return false;
		r.t++;
		Vec3 next = r.pos.add(r.vel);
		ServerLevel level = r.level;
		HitResult block = level.clip(new ClipContext(r.pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		Vec3 end = block.getType() == HitResult.Type.MISS ? next : block.getLocation();
		var hit = ProjectileUtil.getEntityHitResult(level, p, r.pos, end, new AABB(r.pos, end).inflate(1.0), e -> Handhelds.enemy(p, e), ROCK_SIZE / 2f);
		if (hit != null && hit.getEntity() instanceof LivingEntity t) {
			impact(p, r, hit.getLocation(), t, now);
			return false;
		}
		if (block.getType() != HitResult.Type.MISS) {
			impact(p, r, end, null, now);
			return false;
		}
		r.travelled += r.vel.length();
		r.pos = next;
		r.vel = r.vel.add(0, -0.025, 0);
		Quaternionf spin = new Quaternionf().rotateXYZ(r.t * 0.35f, r.t * 0.2f, 0);
		RootCanvas.moveTo(r.d, r.pos);
		RootCanvas.cube(r.d, r.pos, spin, new Vector3f(ROCK_SIZE), 1);
		if (r.t % 2 == 0) AuraFx.particles(level, AuraFx.dust(RUNE, 0.7f), r.pos.x, r.pos.y, r.pos.z, 1, 0.1, 0.1, 0.1, 0);
		if (r.travelled > Math.max(4, AuraConfig.MAGE_WARDEN_BOULDER_RANGE)) {
			impact(p, r, r.pos, null, now);
			return false;
		}
		return true;
	}

	private static void impact(ServerPlayer p, Rock r, Vec3 at, LivingEntity target, long now) {
		ServerLevel level = r.level;
		r.canvas.discardAll();
		var dust = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.CHISELED_DEEPSLATE.defaultBlockState());
		AuraFx.particles(level, dust, at.x, at.y, at.z, 30, 0.3, 0.3, 0.3, 0.2);
		AuraFx.particles(level, AuraFx.dust(RUNE, 1.0f), at.x, at.y, at.z, 8, 0.3, 0.3, 0.3, 0);
		sound(level, at, AuraSounds.STONE_BREAK, 1.3f, 0.6f);
		if (target == null) return;
		sound(level, at, AuraSounds.ANVIL_LAND, 0.5f, 1.4f);
		HitOrigin.flying(target, r.vel);
		Mage.hit(p, target, AuraConfig.MAGE_WARDEN_BOULDER_DAMAGE);
		if (target.isAlive()) stagger(p, target);
	}

	/**
	 * A blow to the head: STAGGER_TICKS of nothing (no attack, no bow, no held spell; mobs stop), then a short slow. A
	 * player's view swims for DAZE_TICKS (client/WardenFx).
	 */
	static void stagger(ServerPlayer by, LivingEntity t) {
		int st = Math.max(0, AuraConfig.MAGE_WARDEN_STAGGER_TICKS);
		int slow = Math.max(0, AuraConfig.MAGE_WARDEN_STAGGER_SLOW_TICKS);
		t.stopUsingItem();
		if (t instanceof ServerPlayer tp) {
			if (st > 0) Stun.stun(tp, st);
			NetworkHandler.sendFx(tp, FxPacket.WARDEN, by.getId(), "daze," + Math.max(0, AuraConfig.MAGE_WARDEN_DAZE_TICKS) + "," + st);
		} else if (st > 0 && !TimeScale.isBoss(t)) {
			TimeScale.slow(t, "stagger", 0, st, by, false);
		}
		if (slow > 0) TimeScale.slow(t, "stagger_slow", AuraConfig.MAGE_WARDEN_STAGGER_SLOW_SCALE, st + slow, by, false);
		SpellMark.put(t, SpellMark.Kind.STAGGER, st + slow);
		Vec3 c = AuraFx.chest(t);
		AuraFx.particles((ServerLevel) t.level(), ParticleTypes.CRIT, c.x, c.y + t.getBbHeight() * 0.4, c.z, 8, 0.2, 0.1, 0.2, 0.1);
	}

	private static void slam(ServerPlayer p, long now) {
		if (!Mage.spend(p, Mage.price(p, Ability.RUNE_BOULDER, AuraConfig.MAGE_WARDEN_SLAM_COST))) return;
		ServerLevel level = p.serverLevel();
		double r = Math.max(1, AuraConfig.MAGE_WARDEN_SLAM_RADIUS);
		for (LivingEntity e : Handhelds.enemies(p, level, p.position(), r)) {
			Mage.hit(p, e, AuraConfig.MAGE_WARDEN_SLAM_DAMAGE);
			if (!e.isAlive()) continue;
			push(p.position(), e, AuraConfig.MAGE_WARDEN_SLAM_KNOCKBACK, 0.35);
			if (AuraConfig.MAGE_WARDEN_SLAM_SLOW_TICKS > 0) {
				TimeScale.slow(e, "slam", AuraConfig.MAGE_WARDEN_SLAM_SCALE, AuraConfig.MAGE_WARDEN_SLAM_SLOW_TICKS, p, false);
				SpellMark.put(e, SpellMark.Kind.SLOW, AuraConfig.MAGE_WARDEN_SLAM_SLOW_TICKS);
			}
		}
		var dust = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.DEEPSLATE_TILES.defaultBlockState());
		for (int i = 0; i < 3; i++) {
			double rr = r * (i + 1) / 3.0;
			AuraFx.later(p.getServer(), i, () -> {
				AuraFx.ring(level, p.getX(), p.getY() + 0.1, p.getZ(), rr, dust, (int) (rr * 10) + 8);
				AuraFx.ring(level, p.getX(), p.getY() + 0.15, p.getZ(), rr, AuraFx.dust(RUNE, 1.1f), (int) (rr * 6) + 6);
			});
		}
		sound(level, p.position(), AuraSounds.MACE_SMASH_GROUND_HEAVY, 1.4f, 0.7f);
		sound(level, p.position(), AuraSounds.DEEPSLATE_BREAK, 1.2f, 0.5f);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_MAGE, 1);
		AuraAbilities.markUsed(p, Ability.RUNE_BOULDER, now);
	}

	// ---------------------------------------------------------------
	// Aegis (Ultimate)
	// ---------------------------------------------------------------

	private static final class Aegis {
		final UUID owner;
		final ServerLevel level;
		final int ticks;
		int t;
		float stored;

		Aegis(UUID owner, ServerLevel level, int ticks) {
			this.owner = owner;
			this.level = level;
			this.ticks = ticks;
		}
	}

	private static final Map<UUID, Aegis> AEGIS = new HashMap<>();
	/** True while a redirected hit lands on the Warden (it isn't redirected again). */
	private static boolean redirecting;

	static boolean aegis(ServerPlayer p, long now) {
		if (AEGIS.containsKey(p.getUUID())) {
			p.displayClientMessage(Component.literal("Your Aegis still stands.").withStyle(ChatFormatting.GRAY), true);
			return false;
		}
		if (Mage.busy(p) || !Mage.spend(p, Mage.price(p, Ability.AEGIS, AuraConfig.MAGE_WARDEN_AEGIS_COST))) return false;
		ServerLevel level = p.serverLevel();
		AEGIS.put(p.getUUID(), new Aegis(p.getUUID(), level, Math.max(20, AuraConfig.MAGE_WARDEN_AEGIS_TICKS)));
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_ULTIMATE, Ultimates.variant(Ability.AEGIS));
		NetworkHandler.sendTitle(p, Component.empty(), Component.literal("✦ Aegis ✦").withStyle(s -> s.withColor(RUNE).withBold(true)), 3, 26, 8);
		Vec3 c = p.position();
		double r = Math.max(1, AuraConfig.MAGE_WARDEN_AEGIS_RADIUS);
		AuraFx.ring(level, c.x, c.y + 0.1, c.z, r, AuraFx.dust(RUNE, 1.4f), (int) (r * 12));
		AuraFx.particles(level, ParticleTypes.FLASH, c.x, c.y + 1, c.z, 1, 0, 0, 0, 0);
		sound(level, c, AuraSounds.BELL_BLOCK, 2.0f, 0.5f);
		sound(level, c, AuraSounds.WARDEN_HEARTBEAT, 2.0f, 0.8f);
		com.toast.aurapoints.AuraPoints.LOGGER.info("[ultimate] {} used Aegis", p.getGameProfile().getName());
		AuraAbilities.markUsed(p, Ability.AEGIS, now);
		return true;
	}

	/**
	 * Damage on a player (after armor, from AuraPoints.onDamagePre): a friendly Warden's Aegis near them takes it.
	 * Returns what the victim still takes.
	 */
	public static float onDamage(ServerPlayer victim, float damage, DamageSource source) {
		if (damage <= 0 || redirecting || AEGIS.isEmpty() || victim.getServer() == null) return damage;
		if (source != null && source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return damage;
		double r = Math.max(1, AuraConfig.MAGE_WARDEN_AEGIS_RADIUS);
		for (Aegis a : AEGIS.values()) {
			if (a.owner.equals(victim.getUUID())) continue;
			ServerPlayer w = online(victim.getServer(), a.owner);
			if (w == null || !w.isAlive() || w.level() != victim.level() || w.distanceToSqr(victim) > r * r) continue;
			if (source != null && source.getEntity() == w || !Allies.friendly(w, victim)) continue;
			float take = (float) (damage * Mth.clamp(AuraConfig.MAGE_WARDEN_AEGIS_SHARE, 0, 10));
			a.stored += damage;
			tithe(w, damage);
			redirecting = true;
			try {
				if (take > 0) {
					int inv = w.invulnerableTime;
					w.invulnerableTime = 0;
					w.hurt(w.damageSources().magic(), take);
					w.invulnerableTime = Math.max(w.invulnerableTime, inv);
				}
			} finally {
				redirecting = false;
			}
			ServerLevel level = (ServerLevel) victim.level();
			AuraFx.line(level, AuraFx.chest(victim), AuraFx.chest(w), AuraFx.dust(RUNE, 0.8f), 8);
			Vec3 vc = AuraFx.chest(victim);
			AuraFx.particles(level, ParticleTypes.ENCHANTED_HIT, vc.x, vc.y, vc.z, 6, 0.3, 0.4, 0.3, 0.1);
			return 0;
		}
		return damage;
	}

	/** Returns false once the Aegis is over (it releases what it stored). */
	private static boolean tickAegis(MinecraftServer server, Aegis a) {
		ServerPlayer p = online(server, a.owner);
		if (p == null || !p.isAlive() || p.level() != a.level || !isWarden(p)) return false;
		a.t++;
		ServerLevel level = a.level;
		double r = Math.max(1, AuraConfig.MAGE_WARDEN_AEGIS_RADIUS);
		if (a.t % 10 == 0) {
			AuraFx.ring(level, p.getX(), p.getY() + 0.1, p.getZ(), r, AuraFx.dust(RUNE_DEEP, 0.9f), (int) (r * 8));
			for (ServerPlayer mate : players(level)) {
				if (mate == p || mate.distanceToSqr(p) > r * r || !Allies.friendly(p, mate)) continue;
				AuraFx.line(level, AuraFx.chest(p), AuraFx.chest(mate), AuraFx.dust(RUNE, 0.5f), 6);
			}
		}
		if (a.t % 20 == 0) sound(level, p.position(), AuraSounds.WARDEN_HEARTBEAT, 1.0f, 0.9f);
		if (a.t < a.ticks) return true;
		release(p, a);
		return false;
	}

	private static void release(ServerPlayer p, Aegis a) {
		ServerLevel level = a.level;
		double r = Math.max(1, AuraConfig.MAGE_WARDEN_AEGIS_RELEASE_RADIUS);
		float dmg = (float) Math.min(AuraConfig.MAGE_WARDEN_AEGIS_RELEASE_CAP, a.stored * Math.max(0, AuraConfig.MAGE_WARDEN_AEGIS_RELEASE_FACTOR));
		Vec3 c = AuraFx.chest(p);
		if (dmg > 0) {
			for (LivingEntity e : Handhelds.enemies(p, level, c, r)) {
				Mage.hit(p, e, dmg);
				if (e.isAlive()) push(p.position(), e, 0.8, 0.3);
			}
		}
		for (int i = 0; i < 3; i++) {
			double rr = r * (i + 1) / 3.0;
			AuraFx.later(p.getServer(), i * 2, () -> AuraFx.ring(level, p.getX(), p.getY() + 0.3, p.getZ(), rr, AuraFx.dust(RUNE, 1.4f), (int) (rr * 10) + 8));
		}
		AuraFx.particles(level, ParticleTypes.FLASH, c.x, c.y, c.z, 1, 0, 0, 0, 0);
		sound(level, c, AuraSounds.WARDEN_SONIC_BOOM, 1.2f, 1.2f);
		sound(level, c, AuraSounds.BELL_BLOCK, 1.5f, 0.7f);
		// nothing stored, nothing to see
		if (dmg > 0) ImpactFeel.frame(p, c, r, RUNE, 60);
	}

	// ---------------------------------------------------------------
	// Holds and lifecycle
	// ---------------------------------------------------------------

	/** A Warden hold running (a key held down, Slateskin on): no other spell starts meanwhile. */
	static boolean busy(ServerPlayer p) {
		UUID id = p.getUUID();
		return CRY.containsKey(id) || KEY2.containsKey(id) || KEY3.containsKey(id);
	}

	static byte heldPose(ServerPlayer p) {
		UUID id = p.getUUID();
		Charge c3 = KEY3.get(id);
		if (c3 != null) return c3.t >= Math.max(1, AuraConfig.MAGE_WARDEN_ORB_HOLD_TICKS) ? BendingAnimPacket.WAND_RAISE : BendingAnimPacket.WAND_POINT;
		Charge cry = CRY.get(id);
		if (cry != null && cry.held) return BendingAnimPacket.WAND_RAISE;
		return BendingAnimPacket.NONE;
	}

	/** Frozen, stunned, dead: a roar stops, Slateskin cracks (with its burst), a boulder charge fizzles. */
	static void dropHeld(ServerPlayer p) {
		UUID id = p.getUUID();
		Charge cry = CRY.remove(id);
		if (cry != null && cry.held) endRoar(p);
		Charge c2 = KEY2.remove(id);
		if (c2 != null && c2.slate != null) endSlate(p, c2.slate, p.isAlive(), now(p.getServer()));
		if (KEY3.remove(id) != null) NetworkHandler.sendBendAnim(p, BendingAnimPacket.NONE);
	}

	static void tickAll(MinecraftServer server) {
		long now = server.getTickCount();
		tickTaunts(server, now);
		if (!LASHES.isEmpty()) {
			for (Iterator<Lash> it = LASHES.iterator(); it.hasNext(); ) {
				Lash l = it.next();
				boolean alive;
				try {
					alive = tickLash(server, l, now);
				} catch (Exception ex) {
					com.toast.aurapoints.AuraPoints.LOGGER.error("Rune Whip failed", ex);
					alive = false;
				}
				if (!alive) {
					it.remove();
					lashGone(server, l);
				}
			}
		}
		tickCharges(server, CRY, now, 1);
		tickCharges(server, KEY2, now, 2);
		tickCharges(server, KEY3, now, 3);
		if (!ROCKS.isEmpty()) {
			for (Iterator<Rock> it = ROCKS.iterator(); it.hasNext(); ) {
				Rock r = it.next();
				boolean alive;
				try {
					alive = tickRock(server, r, now);
				} catch (Exception ex) {
					com.toast.aurapoints.AuraPoints.LOGGER.error("Rune Boulder failed", ex);
					alive = false;
				}
				if (!alive) {
					r.canvas.discardAll();
					it.remove();
				}
			}
		}
		if (!WALLS.isEmpty()) {
			for (Iterator<Wall> it = WALLS.iterator(); it.hasNext(); ) {
				Wall w = it.next();
				boolean alive;
				try {
					alive = tickWall(server, w);
				} catch (Exception ex) {
					com.toast.aurapoints.AuraPoints.LOGGER.error("Rune Wall failed", ex);
					alive = false;
				}
				if (!alive) {
					w.canvas.discardAll();
					it.remove();
				}
			}
		}
		if (!AEGIS.isEmpty()) AEGIS.values().removeIf(a -> !tickAegis(server, a));
		if (now % 200 == 0) {
			if (!LOCKOUT.isEmpty()) LOCKOUT.values().removeIf(t -> now > t);
			if (!TITHE.isEmpty()) TITHE.values().removeIf(t -> now / 20 - t[0] > 10);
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
				alive = switch (key) {
					case 1 -> tickCry(p, e.getValue(), now);
					case 2 -> tickKey2(p, e.getValue(), now);
					default -> tickKey3(p, e.getValue(), now);
				};
			} catch (Exception ex) {
				com.toast.aurapoints.AuraPoints.LOGGER.error("Warden key failed", ex);
				alive = false;
			}
			if (!alive) map.remove(e.getKey());
		}
	}

	/** Logged out: holds end quietly (no burst), their chains and boulders go. */
	static void onLogout(ServerPlayer p) {
		UUID id = p.getUUID();
		CRY.remove(id);
		KEY3.remove(id);
		Charge c2 = KEY2.remove(id);
		if (c2 != null && c2.slate != null) endSlate(p, c2.slate, false, now(p.getServer()));
		LASHES.removeIf(l -> {
			if (!l.owner.equals(id) && l.target != p) return false;
			l.canvas.discardAll();
			return true;
		});
		ROCKS.removeIf(r -> {
			if (!r.owner.equals(id)) return false;
			r.canvas.discardAll();
			return true;
		});
		TITHE.remove(id);
		AEGIS.remove(id);
	}

	static void onRespawn(ServerPlayer p) {
		onLogout(p);
		LOCKOUT.remove(p.getUUID());
	}

	/** The Warden branch was left: everything it had running ends now (walls, Aegis, chains). */
	static void endBranch(ServerPlayer p) {
		onLogout(p);
		UUID id = p.getUUID();
		WALLS.removeIf(w -> {
			if (!w.owner.equals(id)) return false;
			w.canvas.discardAll();
			return true;
		});
		TAUNTS.values().removeIf(t -> t.owner().equals(id));
		LOCKOUT.remove(id);
	}

	static void clearAll() {
		for (Lash l : LASHES) l.canvas.discardAll();
		LASHES.clear();
		for (Rock r : ROCKS) r.canvas.discardAll();
		ROCKS.clear();
		for (Wall w : WALLS) w.canvas.discardAll();
		WALLS.clear();
		for (Charge c : KEY2.values()) if (c.slate != null && c.slate.canvas != null) c.slate.canvas.discardAll();
		CRY.clear();
		KEY2.clear();
		KEY3.clear();
		TAUNTS.clear();
		TITHE.clear();
		LOCKOUT.clear();
		AEGIS.clear();
		redirecting = false;
	}

	// ---------------------------------------------------------------
	// Dev test hooks (WardenDevTest)
	// ---------------------------------------------------------------

	public static int devLashes() {
		return LASHES.size();
	}

	public static int devWalls() {
		return WALLS.size();
	}

	public static int devRocks() {
		return ROCKS.size();
	}

	public static boolean devAegis(ServerPlayer p) {
		return AEGIS.containsKey(p.getUUID());
	}

	public static float devStored(ServerPlayer p) {
		Aegis a = AEGIS.get(p.getUUID());
		return a == null ? 0 : a.stored;
	}

	public static float devSoaked(ServerPlayer p) {
		Charge c = KEY2.get(p.getUUID());
		return c == null || c.slate == null ? -1 : c.slate.soaked;
	}

	public static boolean devLockedOut(ServerPlayer p, long now) {
		Long t = LOCKOUT.get(p.getUUID());
		return t != null && now < t;
	}

	public static void devTickAll(MinecraftServer server) {
		tickAll(server);
	}

	/** Dev: taunts, chains, boulders, walls and Aegis one tick at a made-up {@code now} (fake players don't tick). */
	public static void devTickWorld(MinecraftServer server, long now) {
		if (!TAUNTS.isEmpty()) {
			long t = now - now % 5;
			tickTaunts(server, t);
		}
		List<Lash> gone = new ArrayList<>();
		LASHES.removeIf(l -> {
			if (tickLash(server, l, now)) return false;
			gone.add(l);
			return true;
		});
		for (Lash l : gone) lashGone(server, l);
		ROCKS.removeIf(r -> {
			if (tickRock(server, r, now)) return false;
			r.canvas.discardAll();
			return true;
		});
		WALLS.removeIf(w -> {
			if (tickWall(server, w)) return false;
			w.canvas.discardAll();
			return true;
		});
		AEGIS.values().removeIf(a -> !tickAegis(server, a));
	}

	public static Vec3 devWallBase() {
		return WALLS.isEmpty() ? null : WALLS.get(WALLS.size() - 1).base;
	}

	public static Vec3 devWallFwd() {
		return WALLS.isEmpty() ? null : WALLS.get(WALLS.size() - 1).fwd;
	}

	public static void devTaunt(LivingEntity e, ServerPlayer by, int ticks, long now) {
		taunt(e, by, ticks, now);
	}

	public static boolean devTaunted(LivingEntity e) {
		return e instanceof Mob m && TAUNTS.containsKey(m);
	}

	public static void devTithe(ServerPlayer p, float blocked) {
		tithe(p, blocked);
	}

	public static void devTickPlayer(ServerPlayer p, long now) {
		UUID id = p.getUUID();
		Charge c;
		if ((c = CRY.get(id)) != null && !tickCry(p, c, now)) CRY.remove(id);
		if ((c = KEY2.get(id)) != null && !tickKey2(p, c, now)) KEY2.remove(id);
		if ((c = KEY3.get(id)) != null && !tickKey3(p, c, now)) KEY3.remove(id);
	}

	public static boolean devCryPress(ServerPlayer p, long now) {
		return cryPress(p, now);
	}

	public static boolean devBarrierPress(ServerPlayer p, long now) {
		return barrierPress(p, now);
	}

	public static boolean devOrbPress(ServerPlayer p, long now) {
		return orbPress(p, now);
	}

	public static boolean devAegisPress(ServerPlayer p, long now) {
		return aegis(p, now);
	}

	public static void devWhip(ServerPlayer p, boolean charged, long now) {
		fireBolt(p, charged, hand(p), now);
	}

	public static void devStagger(ServerPlayer by, LivingEntity t) {
		stagger(by, t);
	}

	public static void devEndBranch(ServerPlayer p) {
		endBranch(p);
	}
}
