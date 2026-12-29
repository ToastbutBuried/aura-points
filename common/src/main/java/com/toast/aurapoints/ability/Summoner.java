package com.toast.aurapoints.ability;

import com.toast.aurapoints.AuraPoints;
import com.toast.aurapoints.AuraTags;
import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.entity.MinionGoals;
import com.toast.aurapoints.mixin.MobAccessor;
import com.toast.aurapoints.network.BendingAnimPacket;
import com.toast.aurapoints.network.NetworkHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.SnowGolem;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

/**
 * The Mage's sixth branch, the Summoner (5.84.0): an army of the dead kept alive with mana.
 * <ul>
 * <li>Raise (key 3): tap = the picked small minion (zombie, skeleton, spider; sneak + Summon picks), hold = the Brute.</li>
 * <li>Soul Bolt (staff): a bolt whose kills rise as minions for a while (normal health, no upkeep); aimed at an own minion it
 * heals it (each quick repeat on the same minion heals less).</li>
 * <li>Pounce (key 1), Bone Ward (key 2), Soul Harvest (passive), Soul Ritual (Ultimate: the minions' souls raise a Giant).</li>
 * <li>Summon key: Defend / Follow (no Attack order since 5.84.4, Toast 2026-12-12: Pounce picks targets).</li>
 * </ul>
 * Minions are never saved: summoned ones are noSave types (entity/), raised ones are vanilla mobs tagged {@link #TAG} and
 * thrown away when they load from disk ({@link #isLeftover}). Upkeep never pauses regen ({@link Mage#upkeep}); at 0 mana
 * the whole army crumbles. Targets come only from here ({@link #wanted}) and pass {@link #mayHarm}.
 */
public final class Summoner {

	private Summoner() {
	}

	public static final String TAG = "aurapoints_minion";
	/** Blocks the owner moves in one tick that count as a teleport; how far an idle minion may be before it counts as lost; lost checks (half a second each) before it comes over. */
	static final double JUMP = 8, LOST = 12;
	static final int STUCK_CHECKS = 4;
	/** Soul fire teal and bone white. */
	public static final int SOUL = 0x4FE0D2, BONE = 0xE8E2CF, GRAVE = 0x2E6B5E;

	/** The army's orders (Summon key). */
	public enum Mode {
		DEFEND("Defend", "they guard you and fight what threatens you"),
		FOLLOW("Follow", "they stay close and only fight what comes right up to you, or what you Pounce");

		public final String label, hint;

		Mode(String label, String hint) {
			this.label = label;
			this.hint = hint;
		}
	}

	/** The small minions Raise can summon (sneak + Summon scrolls). Append only: the client gets names. Variations unlock later. */
	public enum Kind {
		ZOMBIE("Zombie"), SKELETON("Skeleton"), SPIDER("Spider");

		public final String label;

		Kind(String label) {
			this.label = label;
		}

		EntityType<? extends Mob> type() {
			return switch (this) {
				case ZOMBIE -> AuraPoints.SUMMON_ZOMBIE.get();
				case SKELETON -> AuraPoints.SUMMON_SKELETON.get();
				case SPIDER -> AuraPoints.SUMMON_SPIDER.get();
			};
		}

		boolean unlocked(ServerPlayer p) {
			return true;
		}
	}

	enum Role {
		SMALL, BIG, RAISED, GIANT;

		boolean summoned() {
			return this == SMALL || this == BIG;
		}
	}

	static final class Minion {
		final UUID owner;
		Mob mob;
		final Role role;
		final Kind kind;
		/** Tick it crumbles at (raised, Giant), -1 = never. */
		final long expires;
		long lastHeal = Long.MIN_VALUE / 2;
		int heals;
		/** Half-second checks in a row it was idle and far from its owner (stuck behind a gate, a wall, a pit): at STUCK_CHECKS it comes over. */
		int lost;

		Minion(UUID owner, Mob mob, Role role, Kind kind, long expires) {
			this.owner = owner;
			this.mob = mob;
			this.role = role;
			this.kind = kind;
			this.expires = expires;
		}
	}

	static final class Army {
		final UUID owner;
		final List<Minion> list = new ArrayList<>();
		/** Pounce: everyone on this until focusUntil. */
		LivingEntity focus;
		long focusUntil;
		/** Bone Ward ring until this tick. */
		long wardUntil;
		/** Defend: what the owner last hit, and when (server ticks). */
		LivingEntity ownerHit;
		long ownerHitAt;
		/** Defend: the nearest mob going for the owner (every 5 ticks). */
		LivingEntity threat;
		/** Follow: the nearest hostile mob (or one going for the owner) within FOLLOW_RANGE of the owner (every 5 ticks). */
		LivingEntity near;
		/** The owner's position last tick (null: not yet): a jump of more than JUMP blocks in one tick is a teleport, the army comes along. */
		Vec3 ownerWas;

		Army(UUID owner) {
			this.owner = owner;
		}

		int count(Role r) {
			int n = 0;
			for (Minion m : list) if (m.role == r) n++;
			return n;
		}

		/** Summoned and raised (the Giant stands apart). */
		int soldiers() {
			int n = 0;
			for (Minion m : list) if (m.role != Role.GIANT) n++;
			return n;
		}
	}

	private static final class Hold {
		int t;
		boolean charged;
	}

	private static final class Ritual {
		final UUID owner;
		final ServerLevel level;
		final Vec3 center;
		final double souls;
		/** Soul wisps: start, where they are now. */
		final List<Vec3[]> wisps = new ArrayList<>();
		int t;

		Ritual(UUID owner, ServerLevel level, Vec3 center, double souls) {
			this.owner = owner;
			this.level = level;
			this.center = center;
			this.souls = souls;
		}
	}

	private static final Map<UUID, Army> ARMIES = new HashMap<>();
	/** Every live minion by its entity UUID. */
	private static final Map<UUID, Minion> MINIONS = new HashMap<>();
	/** Per player for the server's run (not saved): the army's orders and the picked small minion. */
	private static final Map<UUID, Mode> MODES = new HashMap<>();
	private static final Map<UUID, Kind> KINDS = new HashMap<>();
	private static final Map<UUID, Hold> HOLDS = new HashMap<>();
	private static final Map<UUID, Ritual> RITUALS = new HashMap<>();
	/** Dev tests: fake players aren't in the player list. */
	public static final Map<UUID, ServerPlayer> TEST_PLAYERS = new HashMap<>();

	// ---------------------------------------------------------------
	// Who is whose
	// ---------------------------------------------------------------

	static boolean isSummoner(ServerPlayer p) {
		return p.getServer() != null && Branch.is(p, Branch.SUMMONER);
	}

	public static boolean isMinion(Entity e) {
		return e != null && !MINIONS.isEmpty() && MINIONS.containsKey(e.getUUID());
	}

	/** A minion tag on something no army holds: left over from a crash or a stop (raised mobs are vanilla, so they can be saved). */
	public static boolean isLeftover(Entity e) {
		return e.getTags().contains(TAG) && !MINIONS.containsKey(e.getUUID());
	}

	private static ServerPlayer player(MinecraftServer server, UUID id) {
		if (server == null || id == null) return null;
		ServerPlayer test = TEST_PLAYERS.get(id);
		return test != null ? test : server.getPlayerList().getPlayer(id);
	}

	/** The player a minion belongs to (null: no minion, or its owner is gone). */
	public static ServerPlayer ownerOf(Entity e) {
		if (e == null || MINIONS.isEmpty()) return null;
		Minion m = MINIONS.get(e.getUUID());
		return m == null ? null : player(e.getServer(), m.owner);
	}

	public static Mode mode(ServerPlayer p) {
		return MODES.getOrDefault(p.getUUID(), Mode.DEFEND);
	}

	public static Kind kind(ServerPlayer p) {
		return KINDS.getOrDefault(p.getUUID(), Kind.ZOMBIE);
	}

	/**
	 * Who the owner's minions may hurt or target: an enemy for abilities (Handhelds.enemy: party, arena teammates, own pets,
	 * creative players, other minions of friends), and never villagers, tamed animals, player-made golems, or players when
	 * PvP is off or teams forbid it.
	 */
	public static boolean mayHarm(ServerPlayer owner, Entity target) {
		if (!(target instanceof LivingEntity) || !Handhelds.enemy(owner, target)) return false;
		if (target instanceof AbstractVillager || target instanceof SnowGolem) return false;
		// the arena's NPCs on their pedestals and anything else that can't be hurt (Toast 2026-12-12: Pounce sent them at the Duels NPC)
		if (target instanceof com.toast.aurapoints.arena.ArenaNpc || target.isInvulnerable()) return false;
		if (target instanceof OwnableEntity pet && pet.getOwnerUUID() != null) return false;
		if (target instanceof IronGolem golem && golem.isPlayerCreated()) return false;
		if (target instanceof Player other) {
			if (owner.getServer() == null || !owner.getServer().isPvpAllowed() || !owner.canHarmPlayer(other)) return false;
			// the arena (Toast 2026-12-12): only someone the owner may hurt right now there (the opponent mid-round, the Spar Pit),
			// never the people watching from the stands, the lobby or between rounds
			if (other instanceof ServerPlayer sp && com.toast.aurapoints.arena.Arena.in(sp))
				return !com.toast.aurapoints.arena.Arena.blocksDamage(sp, owner.damageSources().playerAttack(owner));
			return !com.toast.aurapoints.arena.Arena.in(owner);
		}
		return true;
	}

	/** MobMixin.setTarget: a minion never takes a target its owner may not harm (an ownerless one takes none). */
	public static boolean refusesTarget(Mob self, LivingEntity target) {
		if (!isMinion(self)) return false;
		ServerPlayer owner = ownerOf(self);
		return owner == null || !mayHarm(owner, target);
	}

	// ---------------------------------------------------------------
	// Movement helpers for entity/MinionGoals
	// ---------------------------------------------------------------

	private static Army armyOf(Mob mob) {
		Minion m = MINIONS.get(mob.getUUID());
		return m == null ? null : ARMIES.get(m.owner);
	}

	private static boolean warding(Army a, long now) {
		return a != null && now < a.wardUntil;
	}

	/** Free to walk back to the owner: nothing to fight, or a Bone Ward. */
	public static boolean mayWander(Mob mob) {
		Army a = armyOf(mob);
		if (a == null) return false;
		ServerPlayer o = ownerOf(mob);
		if (o == null) return false;
		return warding(a, now(o)) || mob.getTarget() == null;
	}

	/** Where it heads: its slot in a Bone Ward ring, else the owner. */
	public static Vec3 followSpot(Mob mob, ServerPlayer owner) {
		Army a = armyOf(mob);
		if (warding(a, now(owner))) {
			int n = Math.max(1, a.soldiers()), i = 0;
			for (Minion m : a.list) {
				if (m.mob == mob) break;
				if (m.role != Role.GIANT) i++;
			}
			double ang = Math.toRadians(owner.getYRot()) + Math.PI * 2 * i / n;
			double r = Math.max(1.0, AuraConfig.MAGE_SUMMON_WARD_RADIUS);
			return owner.position().add(-Math.sin(ang) * r, 0, Math.cos(ang) * r);
		}
		return owner.position();
	}

	public static double followStart(Mob mob) {
		Army a = armyOf(mob);
		ServerPlayer o = ownerOf(mob);
		if (o != null && warding(a, now(o))) return 0.8;
		return o != null && mode(o) == Mode.FOLLOW ? 3.5 : Math.min(5.0, Math.max(2.5, AuraConfig.MAGE_SUMMON_DEFEND_RANGE * 0.6));
	}

	public static double followStop(Mob mob) {
		Army a = armyOf(mob);
		ServerPlayer o = ownerOf(mob);
		return o != null && warding(a, now(o)) ? 0.5 : 2.5;
	}

	private static long now(ServerPlayer p) {
		return p.getServer() == null ? 0 : p.getServer().getTickCount();
	}

	// ---------------------------------------------------------------
	// The Summon key: tap = next order, sneak + tap = next small minion
	// ---------------------------------------------------------------

	/** True if the press was the Summoner's (the datapack score is set either way). */
	public static boolean summonKey(ServerPlayer p) {
		if (!isSummoner(p)) return false;
		if (p.isShiftKeyDown()) {
			nextKind(p);
		} else {
			nextMode(p);
		}
		p.playNotifySound(AuraSounds.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, 0.5f, 1.4f);
		return true;
	}

	/** Dev: sneak + Summon without sneaking (the picker shows). */
	public static void devScroll(ServerPlayer p) {
		if (isSummoner(p)) nextKind(p);
	}

	private static void nextKind(ServerPlayer p) {
		{
			Kind[] all = Kind.values();
			Kind k = kind(p);
			for (int i = 1; i <= all.length; i++) {
				Kind next = all[(k.ordinal() + i) % all.length];
				if (next.unlocked(p)) {
					k = next;
					break;
				}
			}
			KINDS.put(p.getUUID(), k);
			// the picker above the hotbar shows it (no action bar text over it)
			NetworkHandler.sendFx(p, com.toast.aurapoints.network.FxPacket.SUMMON, p.getId(), "scroll," + k.name());
			sync(p);
		}
	}

	private static void nextMode(ServerPlayer p) {
		{
			Mode m = Mode.values()[(mode(p).ordinal() + 1) % Mode.values().length];
			MODES.put(p.getUUID(), m);
			Army a = ARMIES.get(p.getUUID());
			// Follow: drop what they chase now; wanted() gives back only what is close to you or Pounced
			if (a != null && m == Mode.FOLLOW) for (Minion n : a.list) n.mob.setTarget(null);
			say(p, "Army: " + m.label + " - " + m.hint, ChatFormatting.DARK_AQUA);
			sync(p);
		}
	}

	// ---------------------------------------------------------------
	// Raise (key 3): tap = small, hold = the Brute
	// ---------------------------------------------------------------

	static boolean raisePress(ServerPlayer p, long now) {
		if (!isSummoner(p) || HOLDS.containsKey(p.getUUID()) || RITUALS.containsKey(p.getUUID())) return false;
		HOLDS.put(p.getUUID(), new Hold());
		NetworkHandler.sendBendAnim(p, BendingAnimPacket.WAND_POINT);
		return true;
	}

	public static void raiseRelease(ServerPlayer p, long now) {
		Hold h = HOLDS.remove(p.getUUID());
		if (h == null) return;
		NetworkHandler.sendBendAnim(p, BendingAnimPacket.NONE);
		summon(p, h.charged, now);
	}

	private static void tickHolds(MinecraftServer server, long now) {
		if (HOLDS.isEmpty()) return;
		for (var e : new ArrayList<>(HOLDS.entrySet())) {
			ServerPlayer p = player(server, e.getKey());
			Hold h = e.getValue();
			if (p == null || !p.isAlive() || !isSummoner(p)) {
				HOLDS.remove(e.getKey());
				continue;
			}
			h.t++;
			ServerLevel level = p.serverLevel();
			if (h.t >= Math.max(1, AuraConfig.MAGE_SUMMON_HOLD_TICKS)) {
				if (!h.charged) {
					h.charged = true;
					sound(level, p.position(), AuraSounds.EVOKER_PREPARE_SUMMON.value(), 0.8f, 0.8f);
				}
				// a grave opens in front of you
				Vec3 at = ahead(p, 2.2);
				AuraFx.ring(level, at.x, at.y + 0.05, at.z, 0.9, AuraFx.dust(SOUL, 0.8f), 14);
				if (h.t % 3 == 0) AuraFx.particles(level, new BlockParticleOption(ParticleTypes.BLOCK, Blocks.ROOTED_DIRT.defaultBlockState()), at.x, at.y + 0.1, at.z, 3, 0.4, 0.05, 0.4, 0.05);
			} else if (h.t % 3 == 0) {
				Vec3 tip = Mage.tipPointed(p);
				AuraFx.particles(level, AuraFx.dust(SOUL, 0.5f), tip.x, tip.y, tip.z, 1, 0.03, 0.03, 0.03, 0);
			}
			if (h.t >= AuraAbilities.holdLimit(p, Math.max(AuraConfig.MAGE_SUMMON_HOLD_TICKS + 1, AuraConfig.MAGE_SUMMON_MAX_HOLD_TICKS))) {
				HOLDS.remove(e.getKey());
				NetworkHandler.sendBendAnim(p, BendingAnimPacket.NONE);
				summon(p, true, now);
			}
		}
	}

	private static Army army(ServerPlayer p) {
		return ARMIES.computeIfAbsent(p.getUUID(), Army::new);
	}

	/** Summons the picked small minion or the Brute in front of the caster. */
	static boolean summon(ServerPlayer p, boolean big, long now) {
		if (!isSummoner(p)) return false;
		Army a = army(p);
		if (big && a.count(Role.BIG) >= Math.max(0, AuraConfig.MAGE_SUMMON_BIG_MAX)) {
			say(p, "Your Brute is already out.", ChatFormatting.GRAY);
			return false;
		}
		if (!big && a.count(Role.SMALL) >= Math.max(0, AuraConfig.MAGE_SUMMON_SMALL_MAX)) {
			say(p, "You can't hold more than " + AuraConfig.MAGE_SUMMON_SMALL_MAX + " small minions.", ChatFormatting.GRAY);
			return false;
		}
		if (a.soldiers() >= Math.max(1, AuraConfig.MAGE_SUMMON_TOTAL_MAX)) {
			say(p, "Your army is full (" + AuraConfig.MAGE_SUMMON_TOTAL_MAX + ").", ChatFormatting.GRAY);
			return false;
		}
		double cost = Mage.price(p, Ability.RAISE, big ? AuraConfig.MAGE_SUMMON_BIG_COST : AuraConfig.MAGE_SUMMON_SMALL_COST);
		// the price plus one: a raise that leaves you at 0 would make the whole army crumble
		if (!Mage.free(p) && Mage.mana(p) < cost + 1) {
			say(p, String.format("Not enough mana to hold them: %d / %d", (int) Math.floor(Mage.mana(p)), (int) Math.ceil(cost + 1)), ChatFormatting.BLUE);
			return false;
		}
		if (!Mage.spend(p, cost)) return false;
		ServerLevel level = p.serverLevel();
		Kind kind = kind(p);
		EntityType<? extends Mob> type = big ? AuraPoints.SUMMON_BRUTE.get() : kind.type();
		Mob mob = type.create(level);
		if (mob == null) return false;
		Vec3 at = spot(level, ahead(p, 2.2), type::getSpawnAABB, p.position());
		mob.moveTo(at.x, at.y, at.z, p.getYRot(), 0);
		mob.setYHeadRot(p.getYRot());
		equip(mob, big, kind);
		applyStats(mob, big ? Role.BIG : Role.SMALL, kind, 0);
		if (!join(p, a, mob, big ? Role.BIG : Role.SMALL, kind, -1)) return false;
		riseFx(level, at, big);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_MAGE, big ? 1 : 0);
		AuraAbilities.markUsed(p, Ability.RAISE, now);
		return true;
	}

	private static void equip(Mob mob, boolean big, Kind kind) {
		for (EquipmentSlot s : EquipmentSlot.values()) mob.setDropChance(s, 0f);
		if (big) {
			// no helmet: its bone mask is its face (summon_brute texture)
			mob.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
			mob.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
			mob.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.IRON_BOOTS));
			mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_AXE));
		} else if (kind == Kind.SKELETON) {
			mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
		}
	}

	/** The live config's numbers (the attribute defaults are read once at start). */
	private static void applyStats(Mob mob, Role role, Kind kind, double souls) {
		float health;
		double damage, speed, scale = 1.0;
		switch (role) {
			case BIG -> {
				health = AuraConfig.MAGE_SUMMON_BRUTE_HEALTH;
				damage = AuraConfig.MAGE_SUMMON_BRUTE_DAMAGE;
				speed = AuraConfig.MAGE_SUMMON_BRUTE_SPEED;
				scale = AuraConfig.MAGE_SUMMON_BRUTE_SCALE;
			}
			case GIANT -> {
				double f = 1.0 + Math.max(0, AuraConfig.MAGE_SUMMON_GIANT_SOUL_FACTOR) * souls;
				health = (float) Math.min(1024, AuraConfig.MAGE_SUMMON_GIANT_HEALTH * f);
				damage = AuraConfig.MAGE_SUMMON_GIANT_DAMAGE * f;
				speed = 0.27;
				scale = AuraConfig.MAGE_SUMMON_GIANT_SCALE;
			}
			default -> {
				switch (kind) {
					case SKELETON -> {
						health = AuraConfig.MAGE_SUMMON_SKELETON_HEALTH;
						damage = 2.0;
						speed = AuraConfig.MAGE_SUMMON_SKELETON_SPEED;
					}
					case SPIDER -> {
						health = AuraConfig.MAGE_SUMMON_SPIDER_HEALTH;
						damage = AuraConfig.MAGE_SUMMON_SPIDER_DAMAGE;
						speed = AuraConfig.MAGE_SUMMON_SPIDER_SPEED;
					}
					default -> {
						health = AuraConfig.MAGE_SUMMON_ZOMBIE_HEALTH;
						damage = AuraConfig.MAGE_SUMMON_ZOMBIE_DAMAGE;
						speed = AuraConfig.MAGE_SUMMON_ZOMBIE_SPEED;
					}
				}
			}
		}
		base(mob, Attributes.MAX_HEALTH, Math.max(1, health));
		base(mob, Attributes.ATTACK_DAMAGE, Math.max(0, damage));
		base(mob, Attributes.MOVEMENT_SPEED, Math.max(0.05, speed));
		base(mob, Attributes.SCALE, Math.max(0.1, scale));
		mob.setHealth(mob.getMaxHealth());
	}

	private static void base(Mob mob, net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> attr, double v) {
		AttributeInstance i = mob.getAttribute(attr);
		if (i != null) i.setBaseValue(v);
	}

	/** Puts the mob in the owner's army and into the world (the tag and the entry come first: the join check reads them). */
	private static boolean join(ServerPlayer p, Army a, Mob mob, Role role, Kind kind, long expires) {
		mob.addTag(TAG);
		mob.setPersistenceRequired();
		mob.setCanPickUpLoot(false);
		String what = role == Role.BIG ? "Brute" : role == Role.GIANT ? "Giant" : role == Role.RAISED ? mob.getType().getDescription().getString() : kind.label;
		mob.setCustomName(Component.literal(p.getGameProfile().getName() + "'s " + what).withStyle(ChatFormatting.GRAY));
		mob.setCustomNameVisible(false);
		Minion m = new Minion(p.getUUID(), mob, role, kind, expires);
		MINIONS.put(mob.getUUID(), m);
		a.list.add(m);
		if (!p.serverLevel().addFreshEntity(mob)) {
			MINIONS.remove(mob.getUUID());
			a.list.remove(m);
			return false;
		}
		return true;
	}

	// ---------------------------------------------------------------
	// Soul Bolt (staff): Mage.boltPress/tickBolt/fireBolt call in here
	// ---------------------------------------------------------------

	static void chargeFx(ServerLevel level, Vec3 tip, int t) {
		AuraFx.particles(level, ParticleTypes.SOUL_FIRE_FLAME, tip.x, tip.y, tip.z, 1, 0.06, 0.06, 0.06, 0.01);
		if (t % 2 == 0) AuraFx.particles(level, AuraFx.dust(SOUL, 0.6f), tip.x, tip.y, tip.z, 1, 0.05, 0.05, 0.05, 0);
		if (t % 6 == 0) AuraFx.particles(level, ParticleTypes.SOUL, tip.x, tip.y, tip.z, 1, 0.08, 0.08, 0.08, 0.01);
	}

	private static void soulArc(ServerLevel level, Vec3 from, Vec3 to, float scale) {
		AuraFx.line(level, from, to, AuraFx.dust(SOUL, scale * 1.2f), Math.max(4, (int) (from.distanceTo(to) * 3)));
		AuraFx.line(level, from, to, AuraFx.dust(BONE, scale * 0.6f), Math.max(2, (int) (from.distanceTo(to) * 1.2)));
		AuraFx.particles(level, ParticleTypes.SOUL_FIRE_FLAME, to.x, to.y, to.z, 6, 0.15, 0.15, 0.15, 0.03);
	}

	/** The Soul Bolt goes off: the Arcane Bolt's targeting and damage; each kill may rise. */
	static void fireBolt(ServerPlayer p, boolean charged, Vec3 tip, long now) {
		ServerLevel level = p.serverLevel();
		double range = Math.max(4, AuraConfig.MAGE_BOLT_RANGE);
		LivingEntity target = Mage.lockOn(p, range);
		float boost = AuraFx.boost;
		AuraFx.boost = Mastery.particleBoost(p);
		try {
			if (target == null) {
				Vec3 eye = p.getEyePosition();
				Vec3 to = level.clip(new ClipContext(eye, eye.add(p.getLookAngle().scale(range)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getLocation();
				soulArc(level, tip, to, charged ? 1.0f : 0.7f);
			} else if (!charged) {
				soulArc(level, tip, AuraFx.chest(target), 0.7f);
				boltHit(p, target, AuraConfig.MAGE_SUMMON_BOLT_DAMAGE, now);
			} else {
				List<LivingEntity> chain = new ArrayList<>();
				chain.add(target);
				LivingEntity from = target;
				double r = Math.max(0.5, AuraConfig.MAGE_BOLT_CHAIN_RADIUS);
				while (chain.size() <= Math.max(0, AuraConfig.MAGE_BOLT_CHAIN_TARGETS)) {
					LivingEntity next = null;
					double best = Double.MAX_VALUE;
					for (LivingEntity e : Handhelds.enemies(p, level, AuraFx.chest(from), r)) {
						if (chain.contains(e) || !mayHarm(p, e)) continue;
						double d = e.distanceToSqr(from);
						if (d < best) {
							best = d;
							next = e;
						}
					}
					if (next == null) break;
					chain.add(next);
					from = next;
				}
				Vec3 prev = tip;
				if (chain.size() == 1) {
					soulArc(level, prev, AuraFx.chest(target), 1.2f);
					boltHit(p, target, (float) (AuraConfig.MAGE_SUMMON_BOLT_CHARGED_DAMAGE * Math.max(1.0, AuraConfig.MAGE_BOLT_LONE_FACTOR)), now);
				} else {
					float each = AuraConfig.MAGE_SUMMON_BOLT_CHARGED_DAMAGE / chain.size();
					for (LivingEntity e : chain) {
						Vec3 c = AuraFx.chest(e);
						soulArc(level, prev, c, 1.0f);
						HitOrigin.mark(e, prev);
						boltHit(p, e, each, now);
						prev = c;
					}
				}
			}
		} finally {
			AuraFx.boost = boost;
		}
		sound(level, tip, AuraSounds.SUMMON_BOLT.value(), charged ? 1.3f : 0.9f, charged ? 0.85f : 1.0f);
		sound(level, tip, AuraSounds.BLAZE_SHOOT.value(), 0.25f, charged ? 0.6f : 0.9f);
		NetworkHandler.sendBendAnim(p, BendingAnimPacket.NONE);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_MAGE, charged ? 1 : 0);
		AuraAbilities.markUsed(p, Ability.SOUL_BOLT, now);
	}

	private static void boltHit(ServerPlayer p, LivingEntity target, float damage, long now) {
		Mage.hit(p, target, damage);
		if (!target.isAlive()) tryRaise(p, target, now);
	}

	/** A mob the Soul Bolt killed rises for its killer: same type and gear, its normal health, no drops, for RAISED_TICKS. */
	static boolean tryRaise(ServerPlayer p, LivingEntity dead, long now) {
		if (!(dead instanceof Mob corpse) || !isSummoner(p) || isMinion(dead)) return false;
		if (!dead.getType().is(AuraTags.RAISABLE) || dead.getType().is(AuraTags.BOSSES) || dead.getType().is(AuraTags.BOSS)) return false;
		// arena wave mobs rise too (Toast 2026-12-12): the risen one is a new mob without the wave tag, the wave counts the kill
		Army a = army(p);
		if (a.soldiers() >= Math.max(1, AuraConfig.MAGE_SUMMON_TOTAL_MAX)) {
			say(p, "Your army is full: the soul slips away.", ChatFormatting.GRAY);
			return false;
		}
		ServerLevel level = (ServerLevel) dead.level();
		Entity made = dead.getType().create(level);
		if (!(made instanceof Mob mob)) {
			if (made != null) made.discard();
			return false;
		}
		mob.moveTo(dead.getX(), dead.getY(), dead.getZ(), dead.getYRot(), 0);
		mob.setYHeadRot(dead.getYHeadRot());
		for (EquipmentSlot s : EquipmentSlot.values()) {
			mob.setItemSlot(s, corpse.getItemBySlot(s).copy());
			mob.setDropChance(s, 0f);
		}
		if (mob instanceof AbstractSkeleton && mob.getMainHandItem().isEmpty()) mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
		if (mob instanceof Zombie z && corpse instanceof Zombie cz) z.setBaby(cz.isBaby());
		base(mob, Attributes.SPAWN_REINFORCEMENTS_CHANCE, 0);
		mob.skipDropExperience();
		MinionGoals.install(mob, ((MobAccessor) mob).aurapoints$goals(), ((MobAccessor) mob).aurapoints$targets(), false);
		if (!join(p, a, mob, Role.RAISED, Kind.ZOMBIE, now + Math.max(20, AuraConfig.MAGE_SUMMON_RAISED_TICKS))) return false;
		Vec3 c = AuraFx.chest(mob);
		AuraFx.particles(level, ParticleTypes.SOUL, c.x, c.y, c.z, 14, 0.3, 0.5, 0.3, 0.03);
		AuraFx.ring(level, mob.getX(), mob.getY() + 0.05, mob.getZ(), 0.8, AuraFx.dust(SOUL, 0.9f), 14);
		sound(level, c, AuraSounds.SUMMON_RAISE.value(), 1.2f, 1.0f);
		sound(level, c, AuraSounds.EVOKER_CAST_SPELL.value(), 0.4f, 0.7f);
		return true;
	}

	/** The minion the staff points at (own only), within the bolt's range and in sight. */
	private static Minion aimedMinion(ServerPlayer p, double range) {
		ServerLevel level = p.serverLevel();
		Vec3 eye = p.getEyePosition();
		Vec3 end = eye.add(p.getLookAngle().scale(range));
		HitResult wall = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		var hit = ProjectileUtil.getEntityHitResult(level, p, eye, wall.getLocation(), new AABB(eye, wall.getLocation()).inflate(1.0), e -> {
			Minion m = MINIONS.get(e.getUUID());
			return m != null && m.owner.equals(p.getUUID()) && e.isAlive();
		}, 0.3f);
		return hit == null ? null : MINIONS.get(hit.getEntity().getUUID());
	}

	/** How much of a heal the {@code n}-th quick heal on the same minion gives (0 = the first). */
	public static double healFactor(int n) {
		return switch (n) {
			case 0 -> 1.0;
			case 1 -> AuraConfig.MAGE_SUMMON_HEAL_STEP_2;
			case 2 -> AuraConfig.MAGE_SUMMON_HEAL_STEP_3;
			case 3 -> AuraConfig.MAGE_SUMMON_HEAL_STEP_4;
			default -> AuraConfig.MAGE_SUMMON_HEAL_FLOOR;
		};
	}

	/** Staff right-click on an own minion: heal it (true = the click was used, no bolt). */
	static boolean healPress(ServerPlayer p, long now) {
		Minion m = aimedMinion(p, Math.max(4, AuraConfig.MAGE_BOLT_RANGE));
		if (m == null) return false;
		Mob mob = m.mob;
		if (mob.getHealth() >= mob.getMaxHealth() - 0.01f) {
			say(p, "It is already whole.", ChatFormatting.GRAY);
			return true;
		}
		if (!Mage.spend(p, Mage.price(p, Ability.SOUL_BOLT, AuraConfig.MAGE_SUMMON_HEAL_COST))) return true;
		if (now - m.lastHeal > Math.max(0, AuraConfig.MAGE_SUMMON_HEAL_RESET_TICKS)) m.heals = 0;
		double f = healFactor(m.heals);
		m.heals++;
		m.lastHeal = now;
		mob.heal((float) (AuraConfig.MAGE_SUMMON_HEAL_AMOUNT * f));
		ServerLevel level = p.serverLevel();
		Vec3 c = AuraFx.chest(mob);
		AuraFx.line(level, Mage.tipPointed(p), c, AuraFx.dust(0x7CF0B0, 0.8f), Math.max(4, (int) (p.distanceTo(mob) * 3)));
		AuraFx.particles(level, ParticleTypes.HAPPY_VILLAGER, c.x, c.y, c.z, 4 + (int) (6 * f), 0.3, 0.4, 0.3, 0);
		sound(level, c, AuraSounds.SUMMON_HEAL.value(), 1.0f, (float) (0.9 + 0.2 * f));
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_MAGE, 0);
		return true;
	}

	// ---------------------------------------------------------------
	// Pounce (key 1) and Bone Ward (key 2)
	// ---------------------------------------------------------------

	/** The living thing the crosshair is on that the owner's minions may attack (no cone: exactly what you look at). */
	private static LivingEntity looked(ServerPlayer p, double range) {
		ServerLevel level = p.serverLevel();
		Vec3 eye = p.getEyePosition();
		Vec3 end = eye.add(p.getLookAngle().scale(range));
		HitResult wall = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		var hit = ProjectileUtil.getEntityHitResult(level, p, eye, wall.getLocation(), new AABB(eye, wall.getLocation()).inflate(1.0),
				e -> mayHarm(p, e), 0.4f);
		return hit != null && hit.getEntity() instanceof LivingEntity l ? l : null;
	}

	static boolean pouncePress(ServerPlayer p, long now) {
		if (!isSummoner(p) || !Mage.castReady(p, now)) return false;
		Army a = ARMIES.get(p.getUUID());
		if (a == null || a.soldiers() == 0 && a.count(Role.GIANT) == 0) {
			say(p, "You have no minions to send.", ChatFormatting.GRAY);
			return false;
		}
		double range = Math.max(4, AuraConfig.MAGE_SUMMON_POUNCE_RANGE);
		LivingEntity t = looked(p, range);
		if (t == null) t = Mage.lockOn(p, range);
		if (t == null || !mayHarm(p, t)) {
			say(p, "Look at what they should pounce on.", ChatFormatting.GRAY);
			return false;
		}
		if (!Mage.spend(p, Mage.price(p, Ability.POUNCE, AuraConfig.MAGE_SUMMON_POUNCE_COST))) return false;
		Mage.casted(p, now);
		a.focus = t;
		a.focusUntil = now + Math.max(20, AuraConfig.MAGE_SUMMON_POUNCE_FOCUS_TICKS);
		a.wardUntil = 0;
		ServerLevel level = p.serverLevel();
		double reach = Math.max(4, AuraConfig.MAGE_SUMMON_TELEPORT_RANGE);
		for (Minion m : a.list) {
			Mob mob = m.mob;
			if (mob.level() != level || mob.distanceToSqr(t) > reach * reach) continue;
			mob.setTarget(t);
			Vec3 d = t.position().subtract(mob.position());
			Vec3 flat = new Vec3(d.x, 0, d.z);
			double len = flat.length();
			if (len > 1.0e-3 && mob.onGround()) {
				double speed = Math.min(1.3, 0.35 + len * 0.09) / (m.role == Role.GIANT ? 2 : m.role == Role.BIG ? 1.4 : 1);
				mob.setDeltaMovement(flat.scale(speed / len).add(0, 0.42, 0));
				mob.hurtMarked = true;
			}
			AuraFx.particles(level, ParticleTypes.SOUL, mob.getX(), mob.getY() + 0.3, mob.getZ(), 4, 0.25, 0.1, 0.25, 0.02);
		}
		Vec3 c = AuraFx.chest(t);
		AuraFx.ring(level, t.getX(), t.getY() + 0.05, t.getZ(), Math.max(0.8, t.getBbWidth()), AuraFx.dust(SOUL, 1.0f), 16);
		sound(level, c, AuraSounds.SUMMON_POUNCE.value(), 1.0f, 1.0f);
		sound(level, p.position(), AuraSounds.WOLF_HOWL.value(), 0.35f, 0.7f);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_MAGE, 1);
		AuraAbilities.markUsed(p, Ability.POUNCE, now);
		return true;
	}

	static boolean wardPress(ServerPlayer p, long now) {
		if (!isSummoner(p) || !Mage.castReady(p, now)) return false;
		Army a = ARMIES.get(p.getUUID());
		if (a == null || a.soldiers() == 0) {
			say(p, "You have no minions to call.", ChatFormatting.GRAY);
			return false;
		}
		if (!Mage.spend(p, Mage.price(p, Ability.BONE_WARD, AuraConfig.MAGE_SUMMON_WARD_COST))) return false;
		Mage.casted(p, now);
		a.wardUntil = now + Math.max(20, AuraConfig.MAGE_SUMMON_WARD_TICKS);
		a.focus = null;
		for (Minion m : a.list) {
			if (m.role == Role.GIANT) continue;
			m.mob.setTarget(null);
			if (m.mob.level() == p.level() && m.mob.distanceToSqr(p) > 16 * 16) teleportNear(m.mob, p);
		}
		ServerLevel level = p.serverLevel();
		AuraFx.ring(level, p.getX(), p.getY() + 0.1, p.getZ(), Math.max(1.0, AuraConfig.MAGE_SUMMON_WARD_RADIUS), AuraFx.dust(BONE, 1.2f), 28);
		sound(level, p.position(), AuraSounds.SUMMON_WARD.value(), 1.2f, 1.0f);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_MAGE, 0);
		AuraAbilities.markUsed(p, Ability.BONE_WARD, now);
		return true;
	}

	/** onDamagePre for players: a Bone Ward puts WARD_SHARE of the hit on the nearest warding minion. */
	public static float onOwnerDamage(ServerPlayer victim, float amount, DamageSource source) {
		if (ARMIES.isEmpty() || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return amount;
		Army a = ARMIES.get(victim.getUUID());
		if (a == null || !warding(a, now(victim))) return amount;
		Mob best = null;
		double bestD = Math.pow(Math.max(1.0, AuraConfig.MAGE_SUMMON_WARD_RADIUS) + 4, 2);
		for (Minion m : a.list) {
			if (m.role == Role.GIANT || !m.mob.isAlive() || m.mob.level() != victim.level()) continue;
			double d = m.mob.distanceToSqr(victim);
			if (d < bestD) {
				bestD = d;
				best = m.mob;
			}
		}
		if (best == null) return amount;
		float share = (float) (amount * Math.max(0, Math.min(1, AuraConfig.MAGE_SUMMON_WARD_SHARE)));
		if (share <= 0) return amount;
		best.hurt(victim.damageSources().magic(), share);
		AuraFx.line(victim.serverLevel(), AuraFx.chest(victim), AuraFx.chest(best), AuraFx.dust(BONE, 0.7f), 6);
		return amount - share;
	}

	// ---------------------------------------------------------------
	// Soul Ritual (Ultimate)
	// ---------------------------------------------------------------

	static boolean ritual(ServerPlayer p, long now) {
		if (!isSummoner(p) || RITUALS.containsKey(p.getUUID()) || HOLDS.containsKey(p.getUUID())) return false;
		Army a = ARMIES.get(p.getUUID());
		int n = a == null ? 0 : a.soldiers();
		int need = Math.max(1, AuraConfig.MAGE_SUMMON_RITUAL_MIN_MINIONS);
		if (n < need) {
			say(p, "The ritual needs at least " + need + " minions (you have " + n + ").", ChatFormatting.GRAY);
			return false;
		}
		if (!Mage.spend(p, Mage.price(p, Ability.SOUL_RITUAL, AuraConfig.MAGE_SUMMON_RITUAL_COST))) return false;
		ServerLevel level = p.serverLevel();
		Vec3 center = spot(level, ahead(p, 3.5), AuraPoints.SUMMON_GIANT.get()::getSpawnAABB, p.position());
		double souls = 0;
		List<Vec3[]> wisps = new ArrayList<>();
		List<Minion> taken = new ArrayList<>();
		for (Minion m : a.list) if (m.role != Role.GIANT) taken.add(m);
		for (Minion m : taken) {
			souls += m.role == Role.RAISED ? Math.max(0, AuraConfig.MAGE_SUMMON_RITUAL_RAISED_SOUL) : 1.0;
			Vec3 c = AuraFx.chest(m.mob);
			if (m.mob.level() == level) wisps.add(new Vec3[]{c, c});
			crumble(m, true);
		}
		Ritual ritual = new Ritual(p.getUUID(), level, center, souls);
		ritual.wisps.addAll(wisps);
		RITUALS.put(p.getUUID(), ritual);
		NetworkHandler.sendGesture(p, BendingAnimPacket.GESTURE_ULTIMATE, Ultimates.variant(Ability.SOUL_RITUAL));
		NetworkHandler.sendTitle(p, Component.empty(), Component.literal("☠ Soul Ritual ☠").withStyle(s -> s.withColor(SOUL).withBold(true)), 3, 30, 8);
		sound(level, p.position(), AuraSounds.SUMMON_RITUAL.value(), 2.0f, 1.0f);
		sound(level, p.position(), AuraSounds.AMBIENT_SOUL_SAND_VALLEY_ADDITIONS.value(), 1.0f, 0.8f);
		AuraFx.telegraph(p, SOUL, 2.6);
		AuraAbilities.markUsed(p, Ability.SOUL_RITUAL, now);
		AuraPoints.LOGGER.info("[ultimate] {} began a Soul Ritual ({} souls)", p.getGameProfile().getName(), souls);
		return true;
	}

	private static void tickRituals(MinecraftServer server) {
		if (RITUALS.isEmpty()) return;
		for (Ritual r : new ArrayList<>(RITUALS.values())) {
			ServerPlayer p = player(server, r.owner);
			if (p == null || !p.isAlive() || p.level() != r.level) {
				RITUALS.remove(r.owner);
				continue;
			}
			r.t++;
			int total = Math.max(20, AuraConfig.MAGE_SUMMON_RITUAL_TICKS);
			double share = Math.min(1.0, r.t / (double) total);
			ServerLevel level = r.level;
			// the souls fly to the caster in the first half
			Vec3 chest = AuraFx.chest(p);
			double fly = Math.min(1.0, r.t / (total * 0.5));
			for (Vec3[] w : r.wisps) {
				if (fly >= 1.0) continue;
				double e = fly * fly * (3 - 2 * fly);
				Vec3 at = w[0].lerp(chest, e).add(0, Math.sin(fly * Math.PI) * 1.5, 0);
				AuraFx.line(level, w[1], at, ParticleTypes.SOUL_FIRE_FLAME, 2);
				AuraFx.particles(level, AuraFx.dust(SOUL, 0.9f), at.x, at.y, at.z, 1, 0.05, 0.05, 0.05, 0);
				w[1] = at;
			}
			// runes in the air around the caster, a ring out of the first-person camera's way
			if (r.t % 2 == 0) {
				for (int k = 0; k < 5; k++) {
					double ang = r.t * 0.08 + k * Math.PI * 2 / 5;
					double x = p.getX() + Math.cos(ang) * 1.7, z = p.getZ() + Math.sin(ang) * 1.7, y = p.getY() + 2.3 + Math.sin(r.t * 0.2 + k) * 0.15;
					AuraFx.particles(level, AuraFx.dust(SOUL, 1.1f), x, y, z, 1, 0, 0, 0, 0);
					AuraFx.particles(level, ParticleTypes.ENCHANT, x, y + 0.2, z, 2, 0.1, 0.1, 0.1, 0.3);
				}
			}
			// the ground circle draws itself
			drawCircle(level, r.center, 2.6, share, r.t);
			if (r.t % 10 == 0) sound(level, r.center, AuraSounds.SCULK_CLICKING.value(), 1.0f, 0.5f + (float) share);
			if (r.t >= total) {
				RITUALS.remove(r.owner);
				giant(p, r);
			}
		}
	}

	private static void drawCircle(ServerLevel level, Vec3 c, double radius, double share, int t) {
		double y = c.y + 0.06;
		int points = (int) (radius * 16);
		int shown = (int) Math.ceil(points * share);
		for (int i = 0; i < shown; i++) {
			double a = Math.PI * 2 * i / points;
			AuraFx.particles(level, AuraFx.dust(SOUL, 0.9f), c.x + Math.cos(a) * radius, y, c.z + Math.sin(a) * radius, 1, 0, 0, 0, 0);
			if (i % 3 == 0) AuraFx.particles(level, AuraFx.dust(GRAVE, 0.8f), c.x + Math.cos(-a) * radius * 0.6, y, c.z + Math.sin(-a) * radius * 0.6, 1, 0, 0, 0, 0);
		}
		// a five-point star once the circle is half drawn
		if (share >= 0.5) {
			for (int k = 0; k < 5; k++) {
				double a0 = t * 0.02 + k * Math.PI * 2 / 5, a1 = a0 + Math.PI * 4 / 5;
				Vec3 from = new Vec3(c.x + Math.cos(a0) * radius, y, c.z + Math.sin(a0) * radius);
				Vec3 to = new Vec3(c.x + Math.cos(a1) * radius, y, c.z + Math.sin(a1) * radius);
				AuraFx.line(level, from, to, AuraFx.dust(BONE, 0.6f), 8);
			}
		}
		if (t % 5 == 0) AuraFx.particles(level, ParticleTypes.SOUL, c.x, y + 0.3, c.z, 3, radius * 0.4, 0.05, radius * 0.4, 0.02);
	}

	private static void giant(ServerPlayer p, Ritual r) {
		ServerLevel level = r.level;
		Mob mob = AuraPoints.SUMMON_GIANT.get().create(level);
		if (mob == null) return;
		mob.moveTo(r.center.x, r.center.y, r.center.z, p.getYRot(), 0);
		mob.setYHeadRot(p.getYRot());
		for (EquipmentSlot s : EquipmentSlot.values()) mob.setDropChance(s, 0f);
		mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.NETHERITE_AXE));
		applyStats(mob, Role.GIANT, Kind.ZOMBIE, r.souls);
		long life = Math.max(40, AuraConfig.MAGE_SUMMON_GIANT_TICKS) + Math.round(Math.max(0, AuraConfig.MAGE_SUMMON_GIANT_SOUL_TICKS) * r.souls);
		if (!join(p, army(p), mob, Role.GIANT, Kind.ZOMBIE, now(p) + life)) return;
		Vec3 c = r.center;
		AuraFx.particles(level, ParticleTypes.SOUL, c.x, c.y + 1, c.z, 60, 1.2, 1.5, 1.2, 0.06);
		AuraFx.particles(level, ParticleTypes.SCULK_SOUL, c.x, c.y + 0.5, c.z, 30, 1.5, 0.3, 1.5, 0.05);
		AuraFx.particles(level, new BlockParticleOption(ParticleTypes.BLOCK, Blocks.ROOTED_DIRT.defaultBlockState()), c.x, c.y + 0.2, c.z, 60, 1.4, 0.2, 1.4, 0.1);
		sound(level, c, AuraSounds.SUMMON_GIANT.value(), 2.0f, 1.0f);
		sound(level, c, AuraSounds.WARDEN_EMERGE.value(), 0.9f, 0.8f);
		ImpactFeel.frame(p, c.add(0, 2, 0), 8, SOUL, 120);
	}

	// ---------------------------------------------------------------
	// Damage and deaths (AuraPoints events)
	// ---------------------------------------------------------------

	/**
	 * onIncomingDamage: -1 = cancel (a minion hitting someone its owner may not harm; an owner or a friend hitting their own
	 * minion), else the amount (x MAGE_SUMMON_PVP_FACTOR when a minion hits a player). Also notes what an owner hits (Defend).
	 */
	public static float onIncoming(LivingEntity victim, DamageSource source, float amount) {
		if (ARMIES.isEmpty()) return amount;
		Entity attacker = source.getEntity();
		if (attacker instanceof ServerPlayer op && op != victim) {
			Army a = ARMIES.get(op.getUUID());
			if (a != null && !isMinion(victim)) {
				a.ownerHit = victim;
				a.ownerHitAt = now(op);
			}
		}
		if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return amount;
		if (attacker instanceof ServerPlayer hitter && isMinion(victim) && !Handhelds.enemy(hitter, victim)) return -1;
		Minion am = attacker == null ? null : MINIONS.get(attacker.getUUID());
		if (am != null) {
			ServerPlayer owner = player(attacker.getServer(), am.owner);
			if (owner == null || !mayHarm(owner, victim)) return -1;
			if (victim instanceof Player) return (float) (amount * Math.max(0, AuraConfig.MAGE_SUMMON_PVP_FACTOR));
		}
		return amount;
	}

	/** onLivingDeath: the owner's death crumbles the army; a minion's kill feeds Soul Harvest; a summoned minion's death costs mana. */
	public static void onDeath(LivingEntity dead, DamageSource source) {
		if (dead instanceof ServerPlayer p) {
			HOLDS.remove(p.getUUID());
			RITUALS.remove(p.getUUID());
			Army a = ARMIES.get(p.getUUID());
			if (a != null) crumbleAll(a, p, null);
			return;
		}
		if (MINIONS.isEmpty()) return;
		Entity killer = source.getEntity();
		Minion km = killer == null ? null : MINIONS.get(killer.getUUID());
		Minion m = MINIONS.remove(dead.getUUID());
		if (km != null && m == null) {
			ServerPlayer o = player(dead.getServer(), km.owner);
			if (o != null && AuraAbilities.hasAbility(Mage.data(o), Ability.SOUL_HARVEST) && AuraConfig.MAGE_SUMMON_HARVEST_MANA > 0) {
				Mage.addMana(o, AuraConfig.MAGE_SUMMON_HARVEST_MANA);
				if (dead.level() instanceof ServerLevel level && o.level() == level && o.distanceToSqr(dead) < 48 * 48) {
					AuraFx.line(level, AuraFx.chest(dead), AuraFx.chest(o), AuraFx.dust(SOUL, 0.6f), 10);
				}
			}
		}
		if (m == null) return;
		Army a = ARMIES.get(m.owner);
		if (a != null) a.list.remove(m);
		if (dead.level() instanceof ServerLevel level) {
			AuraFx.particles(level, ParticleTypes.SOUL, dead.getX(), dead.getY() + 0.5, dead.getZ(), 6, 0.3, 0.3, 0.3, 0.02);
		}
		ServerPlayer o = player(dead.getServer(), m.owner);
		if (o == null || !m.role.summoned()) return;
		double cost = m.role == Role.BIG ? AuraConfig.MAGE_SUMMON_DEATH_COST_BIG : AuraConfig.MAGE_SUMMON_DEATH_COST_SMALL;
		if (m.role == Role.BIG && killer instanceof ServerPlayer kp && kp != o) cost += AuraConfig.MAGE_SUMMON_BIG_PVP_DEATH_COST;
		if (Mage.upkeep(o, cost) <= 0 && a != null) crumbleAll(a, o, "Out of mana: your army crumbles.");
	}

	/** Dimension change of the owner: the army comes along (into the arena too, Toast 2026-12-12). */
	public static void onChangedDimension(ServerPlayer p) {
		Army a = ARMIES.get(p.getUUID());
		if (a == null) return;
		for (Minion m : new ArrayList<>(a.list)) if (m.mob.level() != p.level()) transfer(m, p);
	}

	private static void transfer(Minion m, ServerPlayer p) {
		Mob old = m.mob;
		Vec3 at = spot(p.serverLevel(), p.position(), (x, y, z) -> old.getDimensions(old.getPose()).makeBoundingBox(x, y, z), p.position());
		Entity moved = old.changeDimension(new DimensionTransition(p.serverLevel(), at, Vec3.ZERO, p.getYRot(), 0f, DimensionTransition.DO_NOTHING));
		if (moved instanceof Mob mob && mob.isAlive()) {
			m.mob = mob;
			MINIONS.put(mob.getUUID(), m);
			// a raised vanilla mob comes back with its own goals: make it a minion again
			if (m.role == Role.RAISED) MinionGoals.install(mob, ((MobAccessor) mob).aurapoints$goals(), ((MobAccessor) mob).aurapoints$targets(), false);
		} else {
			forget(m);
			if (moved != null) moved.discard();
		}
	}

	// ---------------------------------------------------------------
	// Ticks
	// ---------------------------------------------------------------

	public static void tickAll(MinecraftServer server) {
		long now = server.getTickCount();
		tickHolds(server, now);
		tickRituals(server);
		if (now % 10 == 3) for (ServerPlayer p : server.getPlayerList().getPlayers()) sync(p);
		if (ARMIES.isEmpty()) return;
		for (Army a : new ArrayList<>(ARMIES.values())) {
			ServerPlayer p = player(server, a.owner);
			if (p == null || !p.isAlive() || !isSummoner(p)) {
				crumbleAll(a, p, p == null || !p.isAlive() ? null : "Your army crumbles.");
				continue;
			}
			// gone without a death event (chunk unloaded, /kill of a discarded one, another mod)
			a.list.removeIf(m -> {
				if (m.mob.isRemoved()) {
					MINIONS.remove(m.mob.getUUID());
					return true;
				}
				return false;
			});
			for (Minion m : new ArrayList<>(a.list)) if (m.expires >= 0 && now >= m.expires) crumble(m, true);
			if (a.list.isEmpty()) {
				ARMIES.remove(a.owner);
				continue;
			}
			// upkeep, once a second (never pauses regen)
			if (now % 20 == 0) {
				double cost = a.count(Role.SMALL) * AuraConfig.MAGE_SUMMON_UPKEEP_SMALL + a.count(Role.BIG) * AuraConfig.MAGE_SUMMON_UPKEEP_BIG;
				if (Mage.upkeep(p, cost) <= 0) {
					crumbleAll(a, p, "Out of mana: your army crumbles.");
					continue;
				}
			}
			boolean retarget = now % 5 == 0;
			if (retarget) {
				if (a.focus != null && now < a.focusUntil && valid(p, a.focus, 0)) SpellMark.put(a.focus, SpellMark.Kind.HUNTED, 12);
				a.threat = threat(p);
				a.near = mode(p) == Mode.FOLLOW ? near(p) : null;
			}
			double far = Math.max(8, AuraConfig.MAGE_SUMMON_TELEPORT_RANGE);
			boolean ward = warding(a, now);
			// the owner was teleported (a match or Wave Survival start, /tp, a pearl): everyone comes along (Toast 2026-12-12:
			// minions left in the arena lobby stayed behind, or stood on the rim outside the closed gates)
			boolean jumped = a.ownerWas != null && a.ownerWas.distanceToSqr(p.position()) > JUMP * JUMP;
			a.ownerWas = p.position();
			boolean check = now % 10 == 7;
			for (Minion m : new ArrayList<>(a.list)) {
				Mob mob = m.mob;
				if (mob.level() != p.level()) {
					transfer(m, p);
					continue;
				}
				double d2 = mob.distanceToSqr(p);
				if (d2 > far * far || jumped && d2 > 6 * 6) {
					teleportNear(mob, p);
					m.lost = 0;
				} else if (check) {
					// idle and far for a while: it can't find a way (closed gates, a wall, a pit)
					m.lost = mob.getTarget() == null && d2 > LOST * LOST ? m.lost + 1 : 0;
					if (m.lost >= STUCK_CHECKS) {
						teleportNear(mob, p);
						m.lost = 0;
					}
				}
				if (retarget) {
					LivingEntity want = wanted(a, mob, p, now);
					if (want != mob.getTarget()) mob.setTarget(want);
				}
				if (ward && now % 4 == 0 && m.role != Role.GIANT) {
					AuraFx.particles(p.serverLevel(), AuraFx.dust(BONE, 0.7f), mob.getX(), mob.getY() + 0.2, mob.getZ(), 1, 0.2, 0.1, 0.2, 0);
				}
			}
		}
	}

	/** The nearest mob going for the owner, within the Defend range. */
	private static LivingEntity threat(ServerPlayer p) {
		double r = Math.max(2, AuraConfig.MAGE_SUMMON_DEFEND_RANGE);
		LivingEntity best = null;
		double bestD = Double.MAX_VALUE;
		for (Mob mob : p.serverLevel().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(r), e -> e.getTarget() == p && !isMinion(e))) {
			double d = mob.distanceToSqr(p);
			if (d < bestD && mayHarm(p, mob)) {
				bestD = d;
				best = mob;
			}
		}
		return best;
	}

	/** Follow: the nearest mob within FOLLOW_RANGE of the owner that is hostile or going for them (never a player). */
	private static LivingEntity near(ServerPlayer p) {
		double r = Math.max(1, AuraConfig.MAGE_SUMMON_FOLLOW_RANGE);
		LivingEntity best = null;
		double bestD = r * r;
		for (Mob mob : p.serverLevel().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(r),
				e -> !isMinion(e) && (e instanceof net.minecraft.world.entity.monster.Enemy || e.getTarget() == p))) {
			double d = mob.distanceToSqr(p);
			if (d <= bestD && mayHarm(p, mob)) {
				bestD = d;
				best = mob;
			}
		}
		return best;
	}

	private static boolean valid(ServerPlayer p, LivingEntity t, double maxFromOwner) {
		return t != null && t.isAlive() && !t.isRemoved() && t.level() == p.level() && (maxFromOwner <= 0 || t.distanceToSqr(p) <= maxFromOwner * maxFromOwner)
				&& mayHarm(p, t);
	}

	/** The target a minion should have now (null: none). */
	static LivingEntity wanted(Army a, Mob mob, ServerPlayer p, long now) {
		if (warding(a, now)) return null;
		double hunt = Math.max(4, AuraConfig.MAGE_SUMMON_ATTACK_RANGE) * 1.5;
		if (a.focus != null && now < a.focusUntil && valid(p, a.focus, hunt)) return a.focus;
		if (mode(p) == Mode.FOLLOW) {
			// only what is right at you: keep it while it stays a little past the range, then come back
			double close = Math.max(1, AuraConfig.MAGE_SUMMON_FOLLOW_RANGE);
			LivingEntity cur = mob.getTarget();
			if (cur != a.focus && valid(p, cur, close * 1.5)) return cur;
			return valid(p, a.near, close) ? a.near : null;
		}
		double guard = Math.max(2, AuraConfig.MAGE_SUMMON_DEFEND_RANGE) * 2;
		LivingEntity cur = mob.getTarget();
		if (valid(p, cur, guard)) return cur;
		LivingEntity hurtOwner = p.getLastHurtByMob();
		if (hurtOwner != null && p.tickCount - p.getLastHurtByMobTimestamp() < 100 && valid(p, hurtOwner, guard)) return hurtOwner;
		if (a.ownerHit != null && now - a.ownerHitAt < 100 && valid(p, a.ownerHit, guard)) return a.ownerHit;
		LivingEntity hurtMe = mob.getLastHurtByMob();
		if (hurtMe != null && mob.tickCount - mob.getLastHurtByMobTimestamp() < 100 && valid(p, hurtMe, guard)) return hurtMe;
		return valid(p, a.threat, guard) ? a.threat : null;
	}

	// ---------------------------------------------------------------
	// Crumbling and lifecycle
	// ---------------------------------------------------------------

	private static void forget(Minion m) {
		MINIONS.remove(m.mob.getUUID());
		Army a = ARMIES.get(m.owner);
		if (a != null) a.list.remove(m);
	}

	/** A minion falls apart (no death: no cost, no drops). */
	private static void crumble(Minion m, boolean fx) {
		forget(m);
		Mob mob = m.mob;
		if (fx && mob.level() instanceof ServerLevel level && mob.isAlive()) {
			Vec3 c = AuraFx.chest(mob);
			AuraFx.particles(level, new BlockParticleOption(ParticleTypes.BLOCK, Blocks.BONE_BLOCK.defaultBlockState()), c.x, c.y, c.z, 14, 0.3, 0.5, 0.3, 0.1);
			AuraFx.particles(level, ParticleTypes.SOUL, c.x, c.y, c.z, 4, 0.2, 0.3, 0.2, 0.02);
			sound(level, c, AuraSounds.SUMMON_CRUMBLE.value(), 0.9f, 1.0f);
		}
		mob.discard();
	}

	/**
	 * Sneak + right-click with an empty main hand on your own minion: it crumbles (no death cost, no drops, no refund).
	 * Toast 2026-12-12. Works on summoned, raised and the Giant; anyone else's minion is untouched. True = handled (cancel the click).
	 */
	public static boolean dismiss(ServerPlayer p, Entity target) {
		if (target == null || MINIONS.isEmpty() || !p.isShiftKeyDown() || !p.getMainHandItem().isEmpty()) return false;
		Minion m = MINIONS.get(target.getUUID());
		if (m == null || !m.owner.equals(p.getUUID())) return false;
		crumble(m, true);
		p.swing(net.minecraft.world.InteractionHand.MAIN_HAND, true);
		sync(p);
		return true;
	}

	private static void crumbleAll(Army a, ServerPlayer owner, String message) {
		for (Minion m : new ArrayList<>(a.list)) crumble(m, true);
		a.list.clear();
		ARMIES.remove(a.owner);
		if (message != null && owner != null) say(owner, message, ChatFormatting.DARK_AQUA);
	}

	/** Any Summoner hold running (no other spell starts meanwhile). */
	static boolean busy(ServerPlayer p) {
		return !HOLDS.isEmpty() && HOLDS.containsKey(p.getUUID()) || !RITUALS.isEmpty() && RITUALS.containsKey(p.getUUID());
	}

	/** Frozen, stunned, dead: the Raise hold drops (a ritual once begun goes on). */
	static void dropHeld(ServerPlayer p) {
		if (HOLDS.remove(p.getUUID()) != null) NetworkHandler.sendBendAnim(p, BendingAnimPacket.NONE);
	}

	/** Left the branch: the army and the ritual are gone. */
	static void endBranch(ServerPlayer p) {
		HOLDS.remove(p.getUUID());
		RITUALS.remove(p.getUUID());
		Army a = ARMIES.get(p.getUUID());
		if (a != null) crumbleAll(a, p, null);
	}

	public static void onLogout(ServerPlayer p) {
		endBranch(p);
		TEST_PLAYERS.remove(p.getUUID());
		SYNCED.remove(p.getUUID());
	}

	/** What each player's mode badge last showed ("off" or the state text): sent again only on a change. */
	private static final Map<UUID, String> SYNCED = new HashMap<>();

	/** Sends the badge's state to {@code p} if it changed (FxPacket.SUMMON). */
	static void sync(ServerPlayer p) {
		String text;
		if (isSummoner(p)) {
			Army a = ARMIES.get(p.getUUID());
			text = "state," + mode(p).name() + "," + kind(p).name() + "," + (a == null ? "0,0,0,0"
					: a.count(Role.SMALL) + "," + a.count(Role.BIG) + "," + a.count(Role.RAISED) + "," + a.count(Role.GIANT));
		} else {
			if (!SYNCED.containsKey(p.getUUID())) return;
			text = "off";
		}
		if (text.equals(SYNCED.get(p.getUUID()))) return;
		if (text.equals("off")) SYNCED.remove(p.getUUID());
		else SYNCED.put(p.getUUID(), text);
		if (!TEST_PLAYERS.containsKey(p.getUUID())) NetworkHandler.sendFx(p, com.toast.aurapoints.network.FxPacket.SUMMON, p.getId(), text);
	}

	/** Server stop: every minion goes (raised ones would be saved with the chunk otherwise). */
	public static void clearAll() {
		for (Minion m : new ArrayList<>(MINIONS.values())) m.mob.discard();
		MINIONS.clear();
		ARMIES.clear();
		HOLDS.clear();
		RITUALS.clear();
		TEST_PLAYERS.clear();
		SYNCED.clear();
	}

	// ---------------------------------------------------------------
	// Small helpers
	// ---------------------------------------------------------------

	private static void say(ServerPlayer p, String text, ChatFormatting color) {
		if (TEST_PLAYERS.containsKey(p.getUUID())) AuraPoints.LOGGER.info("[summontest] (told the caster) {}", text);
		p.displayClientMessage(Component.literal(text).withStyle(color), true);
	}

	private static void sound(ServerLevel level, Vec3 at, SoundEvent s, float volume, float pitch) {
		level.playSound(null, at.x, at.y, at.z, s, SoundSource.PLAYERS, volume, pitch);
	}

	/** A spot on the ground {@code d} blocks ahead of the player (flat). */
	private static Vec3 ahead(ServerPlayer p, double d) {
		double yaw = Math.toRadians(p.getYRot());
		return p.position().add(-Math.sin(yaw) * d, 0, Math.cos(yaw) * d);
	}

	interface Box {
		AABB at(double x, double y, double z);
	}

	/** The free standing spot nearest {@code want} (a little up or down, then around it), else {@code fallback}. */
	private static Vec3 spot(ServerLevel level, Vec3 want, Box box, Vec3 fallback) {
		int[] dys = {0, 1, -1, 2, -2, 3};
		for (int ring = 0; ring <= 3; ring++) {
			int steps = ring == 0 ? 1 : 8;
			for (int i = 0; i < steps; i++) {
				double a = Math.PI * 2 * i / steps;
				double x = Math.floor(want.x + Math.cos(a) * ring) + 0.5, z = Math.floor(want.z + Math.sin(a) * ring) + 0.5;
				for (int dy : dys) {
					BlockPos pos = BlockPos.containing(x, want.y + dy, z);
					if (!level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)) continue;
					if (level.noCollision(box.at(x, pos.getY(), z))) return new Vec3(x, pos.getY(), z);
				}
			}
		}
		return fallback;
	}

	private static void teleportNear(Mob mob, ServerPlayer p) {
		double yaw = Math.toRadians(p.getYRot() + 180);
		Vec3 behind = p.position().add(-Math.sin(yaw) * 2, 0, Math.cos(yaw) * 2);
		Vec3 at = spot(p.serverLevel(), behind, (x, y, z) -> mob.getDimensions(mob.getPose()).makeBoundingBox(x, y, z), p.position());
		mob.getNavigation().stop();
		mob.teleportTo(at.x, at.y, at.z);
		AuraFx.particles(p.serverLevel(), ParticleTypes.SOUL, at.x, at.y + 0.5, at.z, 8, 0.3, 0.5, 0.3, 0.02);
	}

	private static void riseFx(ServerLevel level, Vec3 at, boolean big) {
		float s = big ? 1.4f : 1.0f;
		AuraFx.particles(level, new BlockParticleOption(ParticleTypes.BLOCK, Blocks.ROOTED_DIRT.defaultBlockState()), at.x, at.y + 0.1, at.z, (int) (24 * s), 0.5 * s, 0.1, 0.5 * s, 0.1);
		AuraFx.particles(level, ParticleTypes.SOUL, at.x, at.y + 0.6, at.z, (int) (10 * s), 0.4 * s, 0.6, 0.4 * s, 0.03);
		AuraFx.ring(level, at.x, at.y + 0.05, at.z, s, AuraFx.dust(SOUL, s), 16);
		sound(level, at, AuraSounds.SUMMON_RAISE.value(), big ? 1.5f : 1.2f, big ? 0.8f : 1.0f);
		sound(level, at, AuraSounds.ROOTED_DIRT_BREAK.value(), 0.6f, big ? 0.6f : 0.9f);
		if (big) sound(level, at, AuraSounds.ARMOR_EQUIP_IRON.value(), 1.0f, 0.7f);
	}

	// ---------------------------------------------------------------
	// Dev test hooks
	// ---------------------------------------------------------------

	public static int devCount(ServerPlayer p, String role) {
		Army a = ARMIES.get(p.getUUID());
		if (a == null) return 0;
		return role == null ? a.list.size() : a.count(Role.valueOf(role));
	}

	public static List<Mob> devMinions(ServerPlayer p) {
		List<Mob> out = new ArrayList<>();
		Army a = ARMIES.get(p.getUUID());
		if (a != null) for (Minion m : a.list) out.add(m.mob);
		return out;
	}

	public static boolean devSummon(ServerPlayer p, boolean big, long now) {
		return summon(p, big, now);
	}

	public static boolean devRaise(ServerPlayer p, LivingEntity dead, long now) {
		return tryRaise(p, dead, now);
	}

	public static boolean devHeal(ServerPlayer p, Mob mob, long now) {
		Minion m = MINIONS.get(mob.getUUID());
		if (m == null) return false;
		if (now - m.lastHeal > Math.max(0, AuraConfig.MAGE_SUMMON_HEAL_RESET_TICKS)) m.heals = 0;
		double f = healFactor(m.heals);
		if (!Mage.spend(p, Mage.price(p, Ability.SOUL_BOLT, AuraConfig.MAGE_SUMMON_HEAL_COST))) return false;
		m.heals++;
		m.lastHeal = now;
		mob.heal((float) (AuraConfig.MAGE_SUMMON_HEAL_AMOUNT * f));
		return true;
	}

	public static void devSetMode(ServerPlayer p, Mode m) {
		MODES.put(p.getUUID(), m);
	}

	public static void devSetKind(ServerPlayer p, Kind k) {
		KINDS.put(p.getUUID(), k);
	}

	public static void devTick(MinecraftServer server) {
		tickAll(server);
	}

	public static boolean devWard(ServerPlayer p, long now) {
		return wardPress(p, now);
	}

	public static boolean devRitual(ServerPlayer p, long now) {
		return ritual(p, now);
	}

	public static boolean devRitualRunning(ServerPlayer p) {
		return RITUALS.containsKey(p.getUUID());
	}

	public static LivingEntity devWanted(ServerPlayer p, Mob mob) {
		Army a = ARMIES.get(p.getUUID());
		if (a == null) return null;
		a.near = mode(p) == Mode.FOLLOW ? near(p) : null;
		return wanted(a, mob, p, now(p));
	}
}
