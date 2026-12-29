package com.toast.aurapoints.ability;

import com.toast.aurapoints.arena.ArenaNpc;
import com.toast.aurapoints.arena.TrainingDummy;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.data.AuraState;
import com.toast.aurapoints.entity.MinionGoals;
import com.toast.aurapoints.entity.SpiritBody;
import com.toast.aurapoints.mixin.MobAccessor;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.SwellGoal;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Spirit's Last Kill: whoever a player killed last stands up again as a ghost on their side (ability/Spirit runs it). A real mob of the same kind
 * with goals of ours: it goes for whom it is shown, hits for a share, leaves nothing behind and dies no death anybody could be paid for; it
 * only fades. Tagged, so one that a crash left in a saved chunk doesn't come back ({@link #isLeftover}).
 */
final class SpiritKill {

	private static final String TAG = "aurapoints_spirit_ghost";
	/** What a mob keeps of its looks. */
	private static final String[] LOOKS = {"Size", "Color", "Variant", "variant", "IsBaby", "Age", "VillagerData", "Type", "powered", "Sheared"};

	/** Whom somebody killed last. */
	private record Fallen(EntityType<?> type, CompoundTag looks, Map<EquipmentSlot, ItemStack> gear, float health, boolean boss, Component name, ResolvableProfile player) {
	}

	private static final Map<UUID, Fallen> LAST = new HashMap<>();
	private static final Map<UUID, SpiritKill> GHOSTS = new HashMap<>();
	private static int nextId;

	final ServerPlayer owner;
	final Mob mob;
	final int id = ++nextId;
	/** Times the damage of its kind. */
	float power;
	LivingEntity prey;
	private final EntityType<?> type;
	private final boolean attacks;
	private final long since, until;
	private long nextHit;
	private boolean gone;

	private SpiritKill(ServerPlayer owner, Mob mob, EntityType<?> type, boolean attacks, float power, long since, int ticks) {
		this.owner = owner;
		this.mob = mob;
		this.type = type;
		this.attacks = attacks;
		this.power = power;
		this.since = since;
		this.until = since + ticks;
	}

	static SpiritKill of(Entity e) {
		return e == null || GHOSTS.isEmpty() ? null : GHOSTS.get(e.getUUID());
	}

	static boolean is(Entity e) {
		return of(e) != null;
	}

	static boolean isLeftover(Entity e) {
		return e.getTags().contains(TAG) && !GHOSTS.containsKey(e.getUUID());
	}

	/** Somebody died for real: their killer remembers them. */
	static void remember(ServerPlayer killer, LivingEntity dead) {
		if (killer == dead || killer.getServer() == null || AuraState.get(killer.getServer()).getOrCreate(killer.getUUID()).aura != AuraType.SPIRIT) return;
		if (is(dead) || dead instanceof ArmorStand || dead instanceof ArenaNpc || dead instanceof TrainingDummy || dead instanceof SpiritBody || Summoner.isMinion(dead)
				|| !(dead instanceof Mob || dead instanceof Player)) return;
		Map<EquipmentSlot, ItemStack> gear = new EnumMap<>(EquipmentSlot.class);
		for (EquipmentSlot s : EquipmentSlot.values()) if (s != EquipmentSlot.BODY && !dead.getItemBySlot(s).isEmpty()) gear.put(s, dead.getItemBySlot(s).copyWithCount(1));
		CompoundTag looks = new CompoundTag();
		if (dead instanceof Mob) {
			CompoundTag all = dead.saveWithoutId(new CompoundTag());
			for (String key : LOOKS) if (all.contains(key)) looks.put(key, all.get(key).copy());
		}
		LAST.put(killer.getUUID(), new Fallen(dead.getType(), looks, gear, dead.getMaxHealth(), TimeScale.isBoss(dead), dead instanceof Player ? dead.getDisplayName() : dead.getCustomName(),
				dead instanceof Player pl ? new ResolvableProfile(pl.getGameProfile()) : null));
	}

	static SpiritKill raise(ServerPlayer p, long now) {
		Fallen f = LAST.get(p.getUUID());
		if (f == null) {
			Spirit.no(p, "You haven't killed anybody yet.");
			return null;
		}
		ServerLevel level = p.serverLevel();
		// a player's ghost is a stand-in with their head and clothes
		Entity made = (f.player != null ? EntityType.ZOMBIE : f.type).create(level);
		if (!(made instanceof Mob mob)) {
			if (made != null) made.discard();
			Spirit.no(p, "That one doesn't come back.");
			return null;
		}
		boolean small = f.health <= AuraConfig.SPIRIT_LAST_SMALL_HEALTH, medium = f.health <= AuraConfig.SPIRIT_LAST_MEDIUM_HEALTH, big = f.boss || f.player != null || !medium;
		if (!f.looks.isEmpty()) mob.load(f.looks.copy());
		boolean attacks = !big && mob.getAttribute(Attributes.ATTACK_DAMAGE) != null;
		int ticks = Math.max(10, big ? AuraConfig.SPIRIT_LAST_BIG_TICKS : small ? AuraConfig.SPIRIT_LAST_SMALL_TICKS : AuraConfig.SPIRIT_LAST_MEDIUM_TICKS);
		double damage = big ? 0 : small ? AuraConfig.SPIRIT_LAST_SMALL_DAMAGE : AuraConfig.SPIRIT_LAST_MEDIUM_DAMAGE;
		Vec3 ahead = p.position().add(Vec3.directionFromRotation(0, p.getYRot()).scale(1.6 + mob.getBbWidth() / 2));
		double y = RootCanvas.surfaceY(level, ahead, 1, 4);
		Vec3 at = Double.isNaN(y) || !level.noCollision(mob, mob.getDimensions(mob.getPose()).makeBoundingBox(ahead.x, y, ahead.z).deflate(0.01)) ? p.position() : new Vec3(ahead.x, y, ahead.z);
		mob.moveTo(at.x, at.y, at.z, p.getYRot(), 0);
		mob.setYBodyRot(p.getYRot());
		mob.setYHeadRot(p.getYRot());
		for (EquipmentSlot s : EquipmentSlot.values()) {
			if (s != EquipmentSlot.BODY) mob.setItemSlot(s, f.gear.getOrDefault(s, ItemStack.EMPTY).copy());
			mob.setDropChance(s, 0);
		}
		if (f.player != null) {
			ItemStack head = new ItemStack(Items.PLAYER_HEAD);
			head.set(DataComponents.PROFILE, f.player);
			mob.setItemSlot(EquipmentSlot.HEAD, head);
		}
		if (f.name != null) mob.setCustomName(f.name);
		base(mob, Attributes.MAX_HEALTH, Math.max(1, f.health));
		base(mob, Attributes.SPAWN_REINFORCEMENTS_CHANCE, 0);
		mob.setHealth(mob.getMaxHealth());
		mob.setCanPickUpLoot(false);
		mob.setPersistenceRequired();
		mob.skipDropExperience();
		mob.addTag(TAG);
		var goals = ((MobAccessor) mob).aurapoints$goals();
		var targets = ((MobAccessor) mob).aurapoints$targets();
		if (!attacks) {
			// it only stands there; that is enough
			mob.setNoAi(true);
		} else if (mob instanceof PathfinderMob) {
			mob.getBrain().removeAllBehaviors();
			MinionGoals.install(mob, goals, targets, false);
			if (mob instanceof Creeper c) goals.addGoal(1, new SwellGoal(c));
		} else {
			targets.removeAllGoals(g -> true);
		}
		SpiritKill k = new SpiritKill(p, mob, f.type, attacks, (float) Math.max(0, damage), now, ticks);
		GHOSTS.put(mob.getUUID(), k);
		if (!level.addFreshEntity(mob)) {
			GHOSTS.remove(mob.getUUID());
			return null;
		}
		k.show(now);
		Spirit.sound(level, null, at, AuraSounds.SPIRIT_LAST_RISE.value(), 1f, 1f);
		return k;
	}

	private static void base(Mob mob, net.minecraft.core.Holder<Attribute> kind, double value) {
		var a = mob.getAttribute(kind);
		if (a != null) a.setBaseValue(value);
	}

	private void show(long now) {
		Spirit.tell(owner, (ServerLevel) mob.level(), mob.position(), "kill," + id + "," + mob.getId() + "," + BuiltInRegistries.ENTITY_TYPE.getKey(type) + "," + Math.max(1, until - now) + "," + (until - since) + "," + (attacks ? 1 : 0));
	}

	/** False = it is over. */
	boolean tick(long now) {
		if (gone) return false;
		if (now >= until || !mob.isAlive() || mob.isRemoved() || mob.level() != owner.level()) {
			fade();
			return false;
		}
		if (now > since && (now - since) % 20 == 0) show(now);
		if (!attacks) {
			if (now % 3 == 0) scare();
			return true;
		}
		// it has to stand first
		if (now - since < 13) return true;
		if (prey != null && (!prey.isAlive() || prey.isRemoved() || prey.level() != mob.level() || prey.distanceToSqr(mob) > 24 * 24 || !mayHarm(prey))) prey = null;
		if (prey == null && now % 5 == 0) prey = foe();
		if (mob.getTarget() != prey) mob.setTarget(prey);
		if (mob.getBrain().checkMemory(MemoryModuleType.ATTACK_TARGET, MemoryStatus.REGISTERED)) {
			if (prey == null) mob.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
			else mob.getBrain().setMemory(MemoryModuleType.ATTACK_TARGET, prey);
		}
		if (prey == null && now % 20 == 0 && mob.distanceToSqr(owner) > 5 * 5) mob.getNavigation().moveTo(owner, 1.1);
		// slimes and what else only hurts players by touching them
		if (prey != null && !(mob instanceof PathfinderMob) && now >= nextHit && mob.getBoundingBox().inflate(0.4).intersects(prey.getBoundingBox())) {
			nextHit = now + 20;
			mob.doHurtTarget(prey);
		}
		return true;
	}

	/** Never the owner's party, whatever COMBO_PARTY_PROTECTION says: nobody aims this one. */
	boolean mayHarm(Entity e) {
		return Summoner.mayHarm(owner, e) && !(e instanceof ServerPlayer v && Allies.party(owner, v));
	}

	/** Monsters, whoever is after its owner, whoever they are fighting; never an uninvolved player. */
	private LivingEntity foe() {
		boolean fight = Allies.pvpFight(owner);
		return mob.level().getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(16, 8, 16), e -> {
			if (e == mob || is(e) || !mayHarm(e)) return false;
			if (e instanceof Enemy) return true;
			if (e instanceof Mob o) return o.getTarget() == owner || o.getTarget() instanceof Player f && Light.friend(owner, f);
			return fight || owner.getLastHurtByMob() == e && owner.tickCount - owner.getLastHurtByMobTimestamp() < 200 || owner.getLastHurtMob() == e && owner.tickCount - owner.getLastHurtMobTimestamp() < 200;
		}).stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(mob) * (mob.getSensing().hasLineOfSight(e) ? 1 : 4))).orElse(null);
	}

	/** Whatever is near goes for it instead of its owner and their friends. */
	private void scare() {
		double r = Math.max(1, AuraConfig.SPIRIT_LAST_SCARE_RADIUS);
		for (Mob m : mob.level().getEntitiesOfClass(Mob.class, mob.getBoundingBox().inflate(r), m -> m != mob && m instanceof Enemy && !is(m) && m.isAlive() && m.getTarget() != mob && !TimeScale.isBoss(m))) {
			if (Summoner.mayHarm(owner, m) && m.canAttack(mob)) m.setTarget(mob);
		}
	}

	/** Its time is up, or somebody was stronger. */
	void fade() {
		if (gone) return;
		gone = true;
		ServerLevel level = (ServerLevel) mob.level();
		Spirit.tell(owner, level, mob.position(), "killgone," + id);
		if (!mob.isRemoved()) Spirit.sound(level, null, mob.position(), AuraSounds.SPIRIT_LAST_FADE.value(), 0.9f, 1f);
		// first out of the list of ghosts only when it is out of the world: nothing it leaves may count
		mob.discard();
		GHOSTS.remove(mob.getUUID());
	}

	static void forget(UUID owner) {
		LAST.remove(owner);
	}

	static void clearAll() {
		for (SpiritKill k : new java.util.ArrayList<>(GHOSTS.values())) {
			k.gone = true;
			k.mob.discard();
		}
		GHOSTS.clear();
		LAST.clear();
	}
}
