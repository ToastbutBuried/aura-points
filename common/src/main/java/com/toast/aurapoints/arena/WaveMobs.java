package com.toast.aurapoints.arena;

import com.toast.aurapoints.ability.AuraFx;
import com.toast.aurapoints.ability.AuraSounds;
import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.ability.HitOrigin;
import com.toast.aurapoints.ability.IceSpike;
import com.toast.aurapoints.ability.Props;
import com.toast.aurapoints.ability.Rooted;
import com.toast.aurapoints.ability.TimeScale;
import com.toast.aurapoints.ability.TouchedMobs;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.mixin.BlockDisplayAccessor;
import com.toast.aurapoints.mixin.MobAccessor;
import com.mojang.math.Transformation;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.Illusioner;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.entity.monster.SpellcasterIllager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.component.Unbreakable;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The wave mobs with their own behaviour (5.88.0): vanilla mobs with gear, effects and goals, bought from the wave
 * budget like the others.
 *  - Shieldbearer: a wall of shields in front, turns slowly; launched or stunned it drops them for a moment.
 *  - Bomber: TNT on its head that goes off a second after it dies, for mobs as well.
 *  - Mender: heals the hurt mob nearest to it along a green beam and backs away from players; at most two at once and a few per
 *    wave, one per hurt mob, and any hit stops its healing for a moment (ticket #32).
 *  - Hunter: marks the player farthest away, then leaps at the marked spot; a miss stuns it.
 *  - Splitter: a big slime that breaks into small ones. Those go to run.counted: they must die too.
 * "From the front" comes from HitOrigin, so a blast behind a Shieldbearer is behind it wherever its caster stands.
 */
final class WaveMobs implements WaveModule {

	enum Role {
		SHIELDBEARER("Shieldbearer", 0x9FB6C8, EntityType.ZOMBIE, 4, 7, "Its shields stop hits from the front. Get behind it, launch it or stun it.", "Hit it from behind"),
		BOMBER("Bomber", 0xFF5A2A, EntityType.ZOMBIE, 3, 8, "It blows up a second after it dies, and mobs get hurt too. Let it fall among them.", "Step back when it falls"),
		MENDER("Mender", 0x4BE08A, EntityType.ILLUSIONER, 5, 9, "It heals the mob at the end of its green beam. Any hit stops it for a moment.", "Hit it: the beam stops"),
		HUNTER("Hunter", 0xE0263C, EntityType.WITHER_SKELETON, 5, 11, "It marks the player farthest away and leaps at the red circle. A miss stuns it.", "Leave the red circle"),
		SPLITTER("Splitter", 0x7BE04B, EntityType.SLIME, 5, 15, "It breaks into small ones when it dies. Area damage helps.", "It breaks apart");

		final String title;
		final int rgb;
		final String rule;
		final String tip;
		final Waves.Kind kind;

		Role(String title, int rgb, EntityType<? extends Mob> type, int cost, int fromWave, String rule, String tip) {
			this.title = title;
			this.rgb = rgb;
			this.rule = rule;
			this.tip = tip;
			this.kind = new Waves.Kind(name().toLowerCase(java.util.Locale.ROOT), type, cost, fromWave);
		}

		boolean on() {
			return switch (this) {
				case SHIELDBEARER -> AuraConfig.WAVES_SHIELDBEARER_ENABLED;
				case BOMBER -> AuraConfig.WAVES_BOMBER_ENABLED;
				case MENDER -> AuraConfig.WAVES_MENDER_ENABLED;
				case HUNTER -> AuraConfig.WAVES_HUNTER_ENABLED;
				case SPLITTER -> AuraConfig.WAVES_SPLITTER_ENABLED;
			};
		}
	}

	/** What a Splitter breaks into. Never in the pool. */
	static final Waves.Kind SPLITLING = new Waves.Kind("splitling", EntityType.SLIME, 0, 0);

	/** The front is this half angle either side of where the shields point. */
	private static final double FRONT_COS = Math.cos(Math.toRadians(80));

	/** What we know about one of our mobs. */
	static final class Info {
		final Role role;
		final Mob mob;
		int age;
		// Shieldbearer
		float yaw;
		double groundY;
		int down;
		long lastClang = -100;
		// Mender
		Mob patient;
		int mendWait;
		// Hunter
		Phase phase = Phase.IDLE;
		int t, wait = 60;
		ServerPlayer prey;
		Vec3 spot, from;

		Info(Role role, Mob mob) {
			this.role = role;
			this.mob = mob;
			this.yaw = mob.getYRot();
			this.groundY = mob.getY();
		}
	}

	enum Phase {IDLE, MARK, LEAP, STUNNED}

	/** A fallen Bomber's charge. */
	static final class Bomb {
		final Mob bomber;
		final ServerPlayer killer;
		final Display.BlockDisplay tnt;
		final float power;
		Vec3 at;
		int left;

		Bomb(Mob bomber, ServerPlayer killer, Display.BlockDisplay tnt, float power, int left) {
			this.bomber = bomber;
			this.killer = killer;
			this.tnt = tnt;
			this.power = power;
			this.at = bomber.position();
			this.left = left;
		}
	}

	static final class State {
		final Map<Mob, Info> mobs = new IdentityHashMap<>();
		final List<Bomb> bombs = new ArrayList<>();
		final Set<Role> seen = new HashSet<>();
		/** New types to explain, one at a time. */
		final List<Role> news = new ArrayList<>();
		int newsWait;
		/** Who is standing, as of the last tick. */
		List<ServerPlayer> fighters = List.of();
		// for the dev test
		int blocked, blasts, blastHits, healed, leaps, leapHits, misses, splits;
	}

	private static State state(Waves.Run run) {
		return run.state(State.class, State::new);
	}

	static Info info(Waves.Run run, LivingEntity mob) {
		return run == null ? null : state(run).mobs.get(mob);
	}

	@Override
	public List<Waves.Kind> kinds() {
		List<Waves.Kind> out = new ArrayList<>();
		for (Role r : Role.values()) if (r.on()) out.add(r.kind);
		return out;
	}

	// ---------------------------------------------------------------
	// Coming in
	// ---------------------------------------------------------------

	/** Which of the queue comes in next: the first that has no reason to wait (-1 = none). */
	static int nextInQueue(Waves.Run run) {
		int menders = 0;
		for (Info i : state(run).mobs.values()) if (i.role == Role.MENDER && i.mob.isAlive()) menders++;
		boolean empty = run.alive.isEmpty() && run.counted.isEmpty();
		for (int i = 0; i < run.queue.size(); i++) {
			Waves.Kind k = run.queue.get(i);
			if (k == Role.MENDER.kind && menders >= Math.max(1, AuraConfig.WAVES_MENDER_MAX)) continue;
			if (k == Role.SPLITTER.kind && !empty && Waves.room(run) < children()) continue;
			return i;
		}
		return -1;
	}

	/** How many Menders wave {@code wave} may bring in all: one, two from wave 15, three from wave 25. */
	static int menderCap(int wave) {
		int more = AuraConfig.WAVES_MENDER_WAVE_CAP_EVERY <= 0 ? 0 : Math.max(0, (wave - 5) / AuraConfig.WAVES_MENDER_WAVE_CAP_EVERY);
		return Mth.clamp(AuraConfig.WAVES_MENDER_WAVE_CAP + more, 0, Math.max(0, AuraConfig.WAVES_MENDER_WAVE_CAP_MAX));
	}

	/** Menders over the wave's cap become something else of the same price or less. */
	@Override
	public void onRoll(Waves.Run run, int players, java.util.Random random) {
		int left = menderCap(run.wave);
		List<Waves.Kind> others = null;
		for (int i = 0; i < run.queue.size(); i++) {
			if (run.queue.get(i) != Role.MENDER.kind || left-- > 0) continue;
			if (others == null) {
				others = new ArrayList<>();
				for (Waves.Kind k : Waves.KINDS) if (run.wave >= k.fromWave() && k.cost() > 1 && k.cost() <= Role.MENDER.kind.cost()) others.add(k);
				for (Role r : Role.values()) if (r != Role.MENDER && r.on() && run.wave >= r.kind.fromWave() && r.kind.cost() <= Role.MENDER.kind.cost()) others.add(r.kind);
			}
			run.queue.set(i, others.get(random.nextInt(others.size())));
		}
	}

	private static int children() {
		return Mth.clamp(AuraConfig.WAVES_SPLITTER_CHILDREN, 1, 8);
	}

	/** True for a living (or just dying) Splitter: its small ones are still to come. */
	static boolean splits(LivingEntity mob) {
		Info i = info(Match.waveRun(), mob);
		return i != null && i.role == Role.SPLITTER;
	}

	private static void reserve(Waves.Run run) {
		int n = 0;
		for (Info i : state(run).mobs.values()) if (i.role == Role.SPLITTER && i.mob.isAlive()) n++;
		run.reserved = n * (children() - 1);
	}

	@Override
	public void onSpawn(ServerLevel arena, Waves.Run run, Mob mob, Waves.Kind kind) {
		if (kind == SPLITLING) {
			splitling((Slime) mob);
			return;
		}
		Role role = null;
		for (Role r : Role.values()) if (r.kind == kind) role = r;
		if (role == null) return;
		State s = state(run);
		s.mobs.put(mob, new Info(role, mob));
		switch (role) {
			case SHIELDBEARER -> shieldbearer(mob);
			case BOMBER -> bomber(mob);
			case MENDER -> mender(run, mob);
			case HUNTER -> hunter(run, mob);
			case SPLITTER -> {
				Slime slime = (Slime) mob;
				slime.setSize(4, true);
				health(slime, AuraConfig.WAVES_SPLITTER_HEALTH);
				reserve(run);
			}
		}
		name(mob, role.title, role.rgb);
		entrance(arena, mob, role);
		if (s.seen.add(role)) s.news.add(role);
	}

	private static void name(Mob mob, String title, int rgb) {
		AuraType aura = TouchedMobs.auraOf(mob);
		mob.setCustomName(aura == null ? Component.literal(title).withStyle(s -> s.withColor(rgb))
				: Component.literal(aura.displayName + "-touched " + title).withStyle(aura.color));
	}

	/** Sets the health before every multiplier (scaling, modifier, twists, touch), full. */
	private static void health(Mob mob, double base) {
		var hp = mob.getAttribute(Attributes.MAX_HEALTH);
		if (hp != null) hp.setBaseValue(Math.max(1, base));
		mob.setHealth(mob.getMaxHealth());
	}

	/** How much harder this mob hits than a plain one: wave scaling, modifier and twists. */
	static float power(Mob mob) {
		var dmg = mob.getAttribute(Attributes.ATTACK_DAMAGE);
		if (dmg == null) return 1f;
		double sum = 1;
		for (var m : dmg.getModifiers()) if (m.operation() == net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_BASE) sum += m.amount();
		return (float) Math.max(0.1, sum);
	}

	private static void wear(Mob mob, EquipmentSlot slot, ItemStack stack) {
		if (stack.isDamageableItem()) stack.set(DataComponents.UNBREAKABLE, new Unbreakable(false));
		mob.setItemSlot(slot, stack);
		mob.setDropChance(slot, 0f);
	}

	private static void leather(Mob mob, EquipmentSlot slot, Item item, int rgb) {
		ItemStack s = new ItemStack(item);
		s.set(DataComponents.DYED_COLOR, new DyedItemColor(rgb, false));
		wear(mob, slot, s);
	}

	private static void bareHands(Mob mob) {
		mob.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
		mob.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
	}

	private static void entrance(ServerLevel arena, Mob mob, Role role) {
		double x = mob.getX(), y = mob.getY(), z = mob.getZ();
		DustParticleOptions dust = AuraFx.dust(role.rgb, 1.5f);
		AuraFx.ring(arena, x, y + 0.1, z, 1.2, dust, 14);
		AuraFx.burst(arena, x, y + 1, z, dust, 14, 0.45, 0.02);
		switch (role) {
			case SHIELDBEARER -> {
				AuraFx.sound(arena, mob, AuraSounds.SHIELD_BLOCK.value(), 1.0f, 0.6f);
				AuraFx.sound(arena, mob, AuraSounds.ARMOR_EQUIP_IRON.value(), 1.0f, 0.7f);
			}
			case BOMBER -> {
				AuraFx.sound(arena, mob, AuraSounds.FLINTANDSTEEL_USE.value(), 1.0f, 0.8f);
				AuraFx.particles(arena, ParticleTypes.LARGE_SMOKE, x, y + 2.2, z, 5, 0.15, 0.1, 0.15, 0.01);
			}
			case MENDER -> {
				AuraFx.sound(arena, mob, AuraSounds.ILLUSIONER_CAST_SPELL.value(), 0.8f, 1.4f);
				AuraFx.particles(arena, ParticleTypes.HAPPY_VILLAGER, x, y + 1, z, 10, 0.5, 0.6, 0.5, 0);
			}
			case HUNTER -> {
				AuraFx.sound(arena, mob, AuraSounds.WOLF_HOWL.value(), 0.9f, 0.65f);
				AuraFx.particles(arena, ParticleTypes.CRIMSON_SPORE, x, y + 1, z, 20, 0.4, 0.8, 0.4, 0);
			}
			case SPLITTER -> {
				AuraFx.sound(arena, mob, AuraSounds.PUFFER_FISH_BLOW_UP.value(), 1.0f, 0.5f);
				AuraFx.particles(arena, ParticleTypes.ITEM_SLIME, x, y + 1, z, 24, 0.9, 0.6, 0.9, 0.1);
			}
		}
	}

	// ---------------------------------------------------------------
	// Every tick
	// ---------------------------------------------------------------

	@Override
	public void onWaveTick(ServerLevel arena, Waves.Run run, List<ServerPlayer> fighters, List<ServerPlayer> everyone) {
		State s = state(run);
		s.fighters = fighters;
		tellNews(run, s, everyone);
		for (Iterator<Info> it = s.mobs.values().iterator(); it.hasNext(); ) {
			Info i = it.next();
			if (i.mob.isRemoved() || !i.mob.isAlive()) {
				it.remove();
				continue;
			}
			i.age++;
			switch (i.role) {
				case SHIELDBEARER -> tickShield(arena, i);
				case BOMBER -> {
					if (i.age % 4 == 0) {
						double top = i.mob.getY() + i.mob.getBbHeight() + 0.45;
						AuraFx.particles(arena, ParticleTypes.SMOKE, i.mob.getX(), top, i.mob.getZ(), 1, 0.04, 0.02, 0.04, 0.01);
						AuraFx.particles(arena, ParticleTypes.FLAME, i.mob.getX(), top, i.mob.getZ(), 1, 0.03, 0.02, 0.03, 0.005);
					}
				}
				default -> {
				}
			}
		}
		reserve(run);
		for (Iterator<Bomb> it = s.bombs.iterator(); it.hasNext(); ) if (tickBomb(arena, run, s, it.next(), fighters)) it.remove();
	}

	/** The first time a type shows up: what it is and what to do about it, one at a time and not over the wave's title. */
	private static void tellNews(Waves.Run run, State s, List<ServerPlayer> everyone) {
		if (s.newsWait > 0) s.newsWait--;
		if (s.news.isEmpty() || s.newsWait > 0 || everyone.isEmpty()) return;
		var server = everyone.get(0).getServer();
		if (server == null || server.getTickCount() - run.waveStarted < 70) return;
		Role r = s.news.remove(0);
		s.newsWait = 60;
		Component line = Component.literal("☠ " + r.title + ": ").withStyle(x -> x.withColor(r.rgb).withBold(true))
				.append(Component.literal(r.rule).withStyle(x -> x.withColor(ChatFormatting.GRAY).withBold(false)));
		for (ServerPlayer p : everyone) {
			p.sendSystemMessage(line);
			ArenaFx.title(p, Component.literal(r.title).withStyle(x -> x.withColor(r.rgb).withBold(true)), Component.literal(r.tip).withStyle(ChatFormatting.GRAY));
			AuraFx.sound(p.serverLevel(), p, AuraSounds.NOTE_BLOCK_PLING.value(), 0.5f, 0.7f);
		}
	}

	/** Held by something (frozen, rooted, time stopped): it can't keep its guard up. */
	private static boolean helpless(Mob m) {
		return IceSpike.isFrozen(m) || Rooted.isRooted(m) || TimeScale.stopped(m);
	}

	@Override
	public boolean blocksClear(Waves.Run run) {
		return !state(run).bombs.isEmpty();
	}

	// ---------------------------------------------------------------
	// Shieldbearer
	// ---------------------------------------------------------------

	private static void shieldbearer(Mob m) {
		health(m, AuraConfig.WAVES_SHIELD_HEALTH);
		wear(m, EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
		wear(m, EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
		wear(m, EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
		wear(m, EquipmentSlot.FEET, new ItemStack(Items.IRON_BOOTS));
		var size = m.getAttribute(Attributes.SCALE);
		if (size != null) size.setBaseValue(1.2);
		shields(m, true);
	}

	private static void shields(Mob m, boolean up) {
		wear(m, EquipmentSlot.MAINHAND, up ? new ItemStack(Items.SHIELD) : ItemStack.EMPTY);
		wear(m, EquipmentSlot.OFFHAND, up ? new ItemStack(Items.SHIELD) : ItemStack.EMPTY);
	}

	private static Vec3 facing(float yaw) {
		double a = Math.toRadians(yaw);
		return new Vec3(-Math.sin(a), 0, Math.cos(a));
	}

	private static void tickShield(ServerLevel arena, Info i) {
		Mob m = i.mob;
		if (m.onGround()) i.groundY = m.getY();
		boolean open = helpless(m) || m.getDeltaMovement().y > 0.45 || m.getY() > i.groundY + 1.35;
		if (open) {
			if (i.down == 0) {
				shields(m, false);
				Vec3 c = AuraFx.chest(m);
				AuraFx.sound(arena, m, AuraSounds.CHAIN_BREAK.value(), 1.0f, 0.6f);
				AuraFx.sound(arena, m, AuraSounds.WOOD_HIT.value(), 1.0f, 0.6f);
				AuraFx.particles(arena, new ItemParticleOption(ParticleTypes.ITEM, new ItemStack(Items.SHIELD)), c.x, c.y, c.z, 14, 0.3, 0.3, 0.3, 0.12);
			}
			i.down = Math.max(1, AuraConfig.WAVES_SHIELD_DOWN_TICKS);
		} else if (i.down > 0 && --i.down == 0) {
			shields(m, true);
			AuraFx.sound(arena, m, AuraSounds.SHIELD_BLOCK.value(), 0.8f, 0.7f);
			AuraFx.sound(arena, m, AuraSounds.ARMOR_EQUIP_IRON.value(), 0.9f, 1.1f);
		}
		// it turns at its own pace, whatever its AI wants
		float want = i.yaw;
		LivingEntity target = m.getTarget();
		if (target != null) want = (float) Math.toDegrees(Math.atan2(target.getZ() - m.getZ(), target.getX() - m.getX())) - 90f;
		if (!helpless(m)) i.yaw = Mth.approachDegrees(i.yaw, want, Math.max(0.1f, AuraConfig.WAVES_SHIELD_TURN / 20f));
		m.setYRot(i.yaw);
		m.setYBodyRot(i.yaw);
		m.setYHeadRot(i.yaw);
		if (i.age % 5 != 0) return;
		if (i.down > 0) {
			// open: little stars over the head
			double a = i.age * 0.35;
			for (int k = 0; k < 2; k++) {
				AuraFx.particles(arena, ParticleTypes.CRIT, m.getX() + Math.cos(a + k * Math.PI) * 0.45, m.getY() + m.getBbHeight() + 0.25, m.getZ() + Math.sin(a + k * Math.PI) * 0.45, 1, 0, 0, 0, 0);
			}
			return;
		}
		// the side it covers: a steel arc on the floor
		DustParticleOptions dust = AuraFx.dust(Role.SHIELDBEARER.rgb, 1.0f);
		for (int k = -3; k <= 3; k++) {
			Vec3 d = facing(i.yaw + k * 22f);
			AuraFx.particles(arena, dust, m.getX() + d.x * 1.15, m.getY() + 0.15, m.getZ() + d.z * 1.15, 1, 0, 0, 0, 0);
		}
	}

	/** Is this hit stopped by the shields? */
	static boolean blocks(Info i, DamageSource source) {
		if (i.down > 0 || helpless(i.mob)) return false;
		Vec3 from = HitOrigin.of(i.mob, source);
		if (from == null) return false;
		double dx = from.x - i.mob.getX(), dz = from.z - i.mob.getZ(), len = Math.sqrt(dx * dx + dz * dz);
		if (len < 0.35) return false; // right above, below or inside: there is no front
		Vec3 f = facing(i.yaw);
		return (dx * f.x + dz * f.z) / len > FRONT_COS;
	}

	@Override
	public float onHurt(Waves.Run run, Mob victim, DamageSource source, float damage) {
		Info i = info(run, victim);
		if (i != null && i.role == Role.MENDER) {
			if (i.mendWait <= 0 && i.patient != null && victim.level() instanceof ServerLevel arena) {
				Vec3 c = AuraFx.chest(victim);
				AuraFx.burst(arena, c.x, c.y + 0.4, c.z, AuraFx.dust(Role.MENDER.rgb, 1.2f), 10, 0.35, 0.02);
				AuraFx.sound(arena, victim, AuraSounds.AMETHYST_BLOCK_BREAK.value(), 0.9f, 0.8f);
			}
			i.mendWait = Math.max(0, AuraConfig.WAVES_MENDER_INTERRUPT_TICKS);
			return damage;
		}
		if (i == null || i.role != Role.SHIELDBEARER || !blocks(i, source)) return damage;
		state(run).blocked++;
		if (victim.level() instanceof ServerLevel arena && i.age - i.lastClang >= 4) {
			i.lastClang = i.age;
			Vec3 f = facing(i.yaw);
			double x = victim.getX() + f.x * 0.7, y = victim.getY() + victim.getBbHeight() * 0.6, z = victim.getZ() + f.z * 0.7;
			AuraFx.sound(arena, victim, AuraSounds.SHIELD_BLOCK.value(), 1.0f, 0.9f + arena.getRandom().nextFloat() * 0.2f);
			AuraFx.particles(arena, ParticleTypes.CRIT, x, y, z, 6, 0.25, 0.35, 0.25, 0.15);
			AuraFx.particles(arena, AuraFx.dust(0xE8F2FA, 1.2f), x, y, z, 5, 0.25, 0.35, 0.25, 0);
		}
		return damage * (float) Mth.clamp(1.0 - AuraConfig.WAVES_SHIELD_REDUCTION, 0.0, 1.0);
	}

	// ---------------------------------------------------------------
	// Bomber
	// ---------------------------------------------------------------

	private static void bomber(Mob m) {
		health(m, 18);
		wear(m, EquipmentSlot.HEAD, new ItemStack(Items.TNT));
		leather(m, EquipmentSlot.CHEST, Items.LEATHER_CHESTPLATE, 0xC8321E);
		leather(m, EquipmentSlot.LEGS, Items.LEATHER_LEGGINGS, 0x3A2A24);
		bareHands(m);
		var speed = m.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) speed.setBaseValue(speed.getBaseValue() * 1.15);
	}

	private static Transformation tntShape(float size) {
		return new Transformation(new Vector3f(-size / 2f, 0f, -size / 2f), null, new Vector3f(size, size, size), null);
	}

	private static void light(ServerLevel arena, State s, Mob mob, DamageSource source) {
		ServerPlayer killer = source.getEntity() instanceof ServerPlayer p ? p : mob.getKillCredit() instanceof ServerPlayer p ? p : null;
		mob.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
		int fuse = Math.max(1, AuraConfig.WAVES_BOMBER_FUSE_TICKS);
		Display.BlockDisplay tnt = Props.spawn(arena, mob.position().add(0, 0.05, 0), Blocks.TNT.defaultBlockState(), tntShape(0.7f), -1, 2);
		Props.glow(tnt);
		s.bombs.add(new Bomb(mob, killer, tnt, power(mob), fuse));
		AuraFx.sound(arena, mob, AuraSounds.FLINTANDSTEEL_USE.value(), 1.2f, 1.0f);
		AuraFx.sound(arena, mob, AuraSounds.FIRE_EXTINGUISH.value(), 0.9f, 1.5f);
	}

	private static boolean tickBomb(ServerLevel arena, Waves.Run run, State s, Bomb b, List<ServerPlayer> fighters) {
		// the body still flies: the charge with it
		if (!b.bomber.isRemoved()) b.at = b.bomber.position();
		Props.move(b.tnt, b.at.add(0, 0.05, 0));
		double r = Math.max(0.5, AuraConfig.WAVES_BOMBER_RADIUS);
		int left = --b.left;
		if (left > 0) {
			if (left % 3 == 0) {
				boolean white = left / 3 % 2 == 0;
				((BlockDisplayAccessor) b.tnt).aurapoints$setBlockState((white ? Blocks.WHITE_CONCRETE : Blocks.TNT).defaultBlockState());
				Props.set(b.tnt, tntShape(white ? 0.85f : 0.7f), 2);
				AuraFx.ring(arena, b.at.x, b.at.y + 0.12, b.at.z, r, AuraFx.dust(Role.BOMBER.rgb, 1.5f), (int) (r * 9));
				arena.playSound(null, b.at.x, b.at.y, b.at.z, AuraSounds.NOTE_BLOCK_HAT.value(), net.minecraft.sounds.SoundSource.HOSTILE, 1.2f, 0.9f + 0.9f * (1f - left / (float) Math.max(1, AuraConfig.WAVES_BOMBER_FUSE_TICKS)));
			}
			AuraFx.particles(arena, ParticleTypes.SMOKE, b.at.x, b.at.y + 0.9, b.at.z, 1, 0.05, 0.05, 0.05, 0.02);
			return false;
		}
		Props.remove(b.tnt);
		s.blasts++;
		Vec3 c = b.at.add(0, 0.5, 0);
		AuraFx.particles(arena, ParticleTypes.EXPLOSION_EMITTER, c.x, c.y, c.z, 1, 0, 0, 0, 0);
		AuraFx.particles(arena, ParticleTypes.FLAME, c.x, c.y, c.z, 26, r * 0.3, 0.4, r * 0.3, 0.1);
		AuraFx.ring(arena, c.x, c.y - 0.3, c.z, r, ParticleTypes.CLOUD, 20);
		arena.playSound(null, c.x, c.y, c.z, AuraSounds.GENERIC_EXPLODE.value(), net.minecraft.sounds.SoundSource.HOSTILE, 1.4f, 1.15f);
		arena.playSound(null, c.x, c.y, c.z, AuraSounds.FIREWORK_ROCKET_LARGE_BLAST.value(), net.minecraft.sounds.SoundSource.HOSTILE, 1.0f, 0.7f);
		DamageSource blast = arena.damageSources().explosion(b.bomber, b.bomber);
		for (ServerPlayer p : fighters) {
			double d = p.position().add(0, 0.5, 0).distanceTo(c);
			if (d > r) continue;
			s.blastHits++;
			p.hurt(blast, (float) (AuraConfig.WAVES_BOMBER_DAMAGE * b.power * (1 - 0.5 * d / r)));
			push(p, c, 0.7);
		}
		for (Mob m : arena.getEntitiesOfClass(Mob.class, new AABB(c, c).inflate(r), x -> x != b.bomber && x.isAlive() && Waves.isWaveMob(x))) {
			double d = m.position().add(0, 0.5, 0).distanceTo(c);
			if (d > r) continue;
			s.blastHits++;
			// whoever dropped the Bomber there gets the kills
			if (b.killer != null && !b.killer.isRemoved()) m.setLastHurtByPlayer(b.killer);
			m.invulnerableTime = 0;
			m.hurt(blast, (float) (AuraConfig.WAVES_BOMBER_MOB_DAMAGE * (1 - 0.5 * d / r)));
			push(m, c, 0.8);
		}
		return true;
	}

	private static void push(LivingEntity e, Vec3 from, double strength) {
		Vec3 d = e.position().subtract(from).multiply(1, 0, 1);
		d = d.lengthSqr() < 1.0e-4 ? Vec3.ZERO : d.normalize().scale(strength);
		e.setDeltaMovement(e.getDeltaMovement().add(d.x, 0.35, d.z));
		e.hurtMarked = true;
	}

	// ---------------------------------------------------------------
	// Mender
	// ---------------------------------------------------------------

	private static void mender(Waves.Run run, Mob m) {
		health(m, 24);
		bareHands(m);
		if (m instanceof Illusioner i) i.setCanJoinRaid(false);
		var dmg = m.getAttribute(Attributes.ATTACK_DAMAGE);
		if (dmg != null) dmg.setBaseValue(4);
		var range = m.getAttribute(Attributes.FOLLOW_RANGE);
		if (range != null) range.setBaseValue(48);
		// an illusioner runs at 0.5, twice as fast as a zombie
		var speed = m.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) speed.setBaseValue(Math.max(0.05, AuraConfig.WAVES_MENDER_SPEED));
		Info info = state(run).mobs.get(m);
		clearGoals(m);
		((MobAccessor) m).aurapoints$goals().addGoal(0, new FloatGoal(m));
		((MobAccessor) m).aurapoints$goals().addGoal(1, new MendGoal(run, info));
	}

	private static void clearGoals(Mob m) {
		((MobAccessor) m).aurapoints$goals().removeAllGoals(g -> true);
		((MobAccessor) m).aurapoints$targets().removeAllGoals(g -> true);
	}

	/** The wave mobs a Mender can look after: everything but Menders and the champion. */
	private static List<Mob> patients(Waves.Run run, Mob self) {
		List<Mob> out = new ArrayList<>();
		State s = state(run);
		for (Mob m : run.alive) if (m != self && m.isAlive() && !(s.mobs.get(m) instanceof Info i && i.role == Role.MENDER)) out.add(m);
		for (Mob m : run.counted) if (m.isAlive()) out.add(m);
		return out;
	}

	/** True if another living Mender already looks after {@code patient}: beams never stack on one mob. */
	private static boolean mendedByOther(Waves.Run run, Info self, Mob patient) {
		for (Info o : state(run).mobs.values()) if (o != self && o.role == Role.MENDER && o.patient == patient && o.mob.isAlive()) return true;
		return false;
	}

	private static final class MendGoal extends Goal {
		final Waves.Run run;
		final Info i;
		int t, swing;

		MendGoal(Waves.Run run, Info i) {
			this.run = run;
			this.i = i;
			setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
		}

		@Override
		public boolean canUse() {
			return true;
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void tick() {
			Mob m = i.mob;
			if (!(m.level() instanceof ServerLevel arena)) return;
			t++;
			if (swing > 0) swing--;
			if (i.mendWait > 0) i.mendWait--;
			List<Mob> all = t % 5 == 1 ? patients(run, m) : null;
			if (all != null) {
				// the hurt one nearest to it
				Mob best = null;
				double bd = 18 * 18;
				for (Mob o : all) {
					double d = o.distanceToSqr(m);
					if (o.getHealth() < o.getMaxHealth() - 0.01f && d < bd && !mendedByOther(run, i, o)) {
						bd = d;
						best = o;
					}
				}
				i.patient = best;
				if (all.isEmpty()) {
					alone(m);
				} else {
					move(m, all);
				}
			}
			LivingEntity foe = m.getTarget();
			Mob p = i.patient;
			boolean mending = i.mendWait <= 0 && p != null && p.isAlive() && !p.isRemoved() && p.getHealth() < p.getMaxHealth();
			// 1 = the vex spell's raised arms, 0 = none
			if (m instanceof SpellcasterIllager c) c.getEntityData().set(com.toast.aurapoints.mixin.SpellcasterIllagerAccessor.aurapoints$spell(), (byte) (mending ? 1 : 0));
			if (!mending) {
				if (foe != null) m.getLookControl().setLookAt(foe, 30, 30);
				return;
			}
			m.getLookControl().setLookAt(p, 30, 30);
			if (t % 3 == 0) {
				Vec3 from = m.getEyePosition().add(0, 0.5, 0), to = AuraFx.chest(p);
				int n = (int) Mth.clamp(from.distanceTo(to) * 2, 5, 24);
				AuraFx.line(arena, from, to, AuraFx.dust(Role.MENDER.rgb, 1.1f), n);
				// a brighter bead runs along it, toward the one it heals
				Vec3 bead = from.lerp(to, (t % 24) / 24.0);
				AuraFx.particles(arena, ParticleTypes.HAPPY_VILLAGER, bead.x, bead.y, bead.z, 1, 0, 0, 0, 0);
			}
			if (t % 10 == 0) {
				float before = p.getHealth();
				p.heal((float) (AuraConfig.WAVES_MENDER_HEAL * 0.5));
				state(run).healed += Math.round((p.getHealth() - before) * 10);
				AuraFx.ring(arena, p.getX(), p.getY() + 0.2, p.getZ(), p.getBbWidth() * 0.5 + 0.35, AuraFx.dust(Role.MENDER.rgb, 1.0f), 8);
			}
			if (t % 20 == 0) AuraFx.sound(arena, m, AuraSounds.AMETHYST_BLOCK_RESONATE.value(), 0.8f, 1.5f);
		}

		/** Close enough to heal, away from the players. */
		private void move(Mob m, List<Mob> all) {
			ServerPlayer near = null;
			double nd = Double.MAX_VALUE;
			for (ServerPlayer p : fighters(run)) {
				double d = p.distanceTo(m);
				if (d < nd) {
					nd = d;
					near = p;
				}
			}
			double keep = Math.max(1, AuraConfig.WAVES_MENDER_DISTANCE);
			if (near != null && nd < keep) {
				Vec3 to = awayFrom(m.position(), near.position(), 7);
				m.getNavigation().moveTo(to.x, to.y, to.z, 1.05);
				return;
			}
			Mob friend = i.patient != null ? i.patient : all.get(0);
			if (friend.distanceTo(m) > 8) m.getNavigation().moveTo(friend, 0.75);
			else if (m.getNavigation().isDone() || nd > keep + 3) m.getNavigation().stop();
		}

		/** Nobody left to heal: it comes for you. */
		private void alone(Mob m) {
			LivingEntity foe = m.getTarget();
			if (foe == null) return;
			m.getNavigation().moveTo(foe, 0.8);
			if (swing <= 0 && m.isWithinMeleeAttackRange(foe) && m.hasLineOfSight(foe)) {
				swing = 20;
				m.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
				m.doHurtTarget(foe);
			}
		}
	}

	/** A spot in the ring {@code step} blocks from {@code at}, leading away from {@code danger} (along the wall once it is there). */
	static Vec3 awayFrom(Vec3 at, Vec3 danger, double step) {
		double mx = 0.5, mz = Arena.RING_Z + 0.5, max = Arena.RING_R - 3.0;
		double away = Math.atan2(at.z - danger.z, at.x - danger.x);
		Vec3 best = at;
		double score = -Double.MAX_VALUE;
		for (int k = 0; k < 9; k++) {
			double a = away + (k % 2 == 0 ? 1 : -1) * ((k + 1) / 2) * Math.toRadians(30);
			double x = at.x + Math.cos(a) * step, z = at.z + Math.sin(a) * step;
			double r = Math.hypot(x - mx, z - mz);
			if (r > max) {
				x = mx + (x - mx) * max / r;
				z = mz + (z - mz) * max / r;
			}
			double s = Math.hypot(x - danger.x, z - danger.z) + 0.35 * Math.hypot(x - at.x, z - at.z);
			if (s > score) {
				score = s;
				best = new Vec3(x, RingLayout.current.standY(x, z - mz), z);
			}
		}
		return best;
	}

	// ---------------------------------------------------------------
	// Hunter
	// ---------------------------------------------------------------

	private static void hunter(Waves.Run run, Mob m) {
		health(m, 28);
		wear(m, EquipmentSlot.HEAD, new ItemStack(Items.DRAGON_HEAD));
		leather(m, EquipmentSlot.CHEST, Items.LEATHER_CHESTPLATE, 0x8E1020);
		bareHands(m);
		Info info = state(run).mobs.get(m);
		info.wait = 40 + m.getRandom().nextInt(40);
		((MobAccessor) m).aurapoints$goals().addGoal(0, new HuntGoal(run, info));
	}

	/** Landing this close to the spot's middle counts as a hit. */
	private static final double LEAP_RADIUS = 1.9;

	private static final class HuntGoal extends Goal {
		final Waves.Run run;
		final Info i;
		int leapTicks;
		double height;

		HuntGoal(Waves.Run run, Info i) {
			this.run = run;
			this.i = i;
			setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
		}

		@Override
		public boolean canUse() {
			if (i.phase != Phase.IDLE) return true; // picked up again after a freeze
			if (--i.wait > 0 || !i.mob.onGround()) return false;
			i.prey = farthest(run, i.mob);
			return i.prey != null;
		}

		/** canUse runs every other tick only. */
		@Override
		public boolean canContinueToUse() {
			return i.phase != Phase.IDLE;
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public boolean isInterruptable() {
			return false;
		}

		@Override
		public void start() {
			if (i.phase != Phase.IDLE) return;
			i.phase = Phase.MARK;
			i.t = 0;
			i.mob.getNavigation().stop();
			AuraFx.sound((ServerLevel) i.mob.level(), i.mob, AuraSounds.PHANTOM_SWOOP.value(), 1.2f, 0.6f);
		}

		@Override
		public void tick() {
			Mob m = i.mob;
			ServerLevel arena = (ServerLevel) m.level();
			m.getNavigation().stop();
			i.t++;
			switch (i.phase) {
				case MARK -> mark(arena, m);
				case LEAP -> leap(arena, m);
				case STUNNED -> {
					if (i.t % 5 == 0) {
						double a = i.t * 0.3;
						for (int k = 0; k < 3; k++) {
							double b = a + k * Math.PI * 2 / 3;
							AuraFx.particles(arena, AuraFx.dust(0xFFE45A, 1.1f), m.getX() + Math.cos(b) * 0.5, m.getY() + m.getBbHeight() + 0.35, m.getZ() + Math.sin(b) * 0.5, 1, 0, 0, 0, 0);
						}
					}
					if (i.t >= Math.max(1, AuraConfig.WAVES_HUNTER_STUN_TICKS)) done();
				}
				default -> done();
			}
		}

		private void done() {
			i.phase = Phase.IDLE;
			i.prey = null;
			i.spot = null;
			i.wait = (int) Math.max(5, AuraConfig.WAVES_HUNTER_COOLDOWN * 10); // canUse is asked every other tick
		}

		private void mark(ServerLevel arena, Mob m) {
			int total = Math.max(6, AuraConfig.WAVES_HUNTER_MARK_TICKS);
			boolean locked = i.t > total * 2 / 3;
			if (!locked && i.prey.isAlive() && state(run).fighters.contains(i.prey) || i.spot == null) i.spot = onFloor(i.prey.position());
			m.getLookControl().setLookAt(i.spot.x, i.spot.y + 1, i.spot.z, 60, 60);
			if (i.t % 2 == 1) {
				DustParticleOptions dust = AuraFx.dust(locked ? 0xFF2030 : Role.HUNTER.rgb, locked ? 1.7f : 1.2f);
				// the ring closes in on the spot until it holds still
				double r = locked ? LEAP_RADIUS : Mth.lerp(i.t / (total * 2 / 3.0), LEAP_RADIUS + 1.6, LEAP_RADIUS);
				AuraFx.ring(arena, i.spot.x, i.spot.y + 0.12, i.spot.z, r, dust, locked ? 22 : 16);
				if (i.t % 6 == 1) AuraFx.line(arena, AuraFx.chest(m).add(0, 0.6, 0), i.spot.add(0, 0.2, 0), AuraFx.dust(Role.HUNTER.rgb, 0.8f), 12);
			}
			if (i.t % (locked ? 2 : 5) == 1) arena.playSound(null, i.spot.x, i.spot.y, i.spot.z, AuraSounds.NOTE_BLOCK_BASS.value(), net.minecraft.sounds.SoundSource.HOSTILE, 1.0f, locked ? 1.6f : 0.9f);
			if (i.t < total) return;
			i.phase = Phase.LEAP;
			i.t = 0;
			i.from = m.position();
			double dist = i.from.distanceTo(i.spot);
			leapTicks = (int) Mth.clamp(7 + dist * 0.35, 8, 16);
			height = Mth.clamp(1.2 + dist * 0.14, 1.5, 4);
			state(run).leaps++;
			AuraFx.sound(arena, m, AuraSounds.RAVAGER_ATTACK.value(), 1.2f, 0.8f);
			AuraFx.sound(arena, m, AuraSounds.PLAYER_ATTACK_SWEEP.value(), 1.0f, 0.5f);
			AuraFx.burst(arena, m.getX(), m.getY() + 0.2, m.getZ(), ParticleTypes.CLOUD, 10, 0.3, 0.05);
		}

		private void leap(ServerLevel arena, Mob m) {
			if (leapTicks == 0) leapTicks = 10; // resumed after a freeze
			double f = Math.min(1.0, i.t / (double) leapTicks);
			Vec3 next = i.from.lerp(i.spot, f).add(0, 4 * height * f * (1 - f), 0);
			m.setDeltaMovement(next.subtract(m.position()));
			m.fallDistance = 0;
			m.hurtMarked = true;
			m.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, i.spot);
			AuraFx.particles(arena, AuraFx.dust(Role.HUNTER.rgb, 1.4f), m.getX(), m.getY() + 1, m.getZ(), 3, 0.2, 0.4, 0.2, 0);
			if (i.t <= leapTicks && !(i.t > 4 && m.onGround())) return;
			m.setDeltaMovement(0, Math.min(0, m.getDeltaMovement().y), 0);
			land(arena, m);
		}

		private void land(ServerLevel arena, Mob m) {
			State s = state(run);
			boolean hit = false;
			DamageSource source = arena.damageSources().mobAttack(m);
			for (ServerPlayer p : fighters(run)) {
				Vec3 d = p.position().subtract(m.position());
				if (d.horizontalDistance() > LEAP_RADIUS || Math.abs(d.y) > 1.6) continue;
				hit = true;
				p.hurt(source, (float) (AuraConfig.WAVES_HUNTER_DAMAGE * power(m)));
				push(p, m.position(), 0.6);
			}
			AuraFx.ring(arena, m.getX(), m.getY() + 0.12, m.getZ(), LEAP_RADIUS, ParticleTypes.CLOUD, 14);
			AuraFx.particles(arena, new BlockParticleOption(ParticleTypes.BLOCK, arena.getBlockState(m.blockPosition().below())), m.getX(), m.getY() + 0.1, m.getZ(), 20, 0.8, 0.1, 0.8, 0.1);
			AuraFx.sound(arena, m, AuraSounds.MACE_SMASH_GROUND.value(), 1.0f, hit ? 0.8f : 1.1f);
			leapTicks = 0;
			if (hit) {
				s.leapHits++;
				done();
				return;
			}
			s.misses++;
			i.phase = Phase.STUNNED;
			i.t = 0;
			AuraFx.sound(arena, m, AuraSounds.WITHER_SKELETON_HURT.value(), 1.0f, 0.6f);
			AuraFx.sound(arena, m, AuraSounds.BELL_BLOCK.value(), 0.6f, 1.7f);
		}
	}

	private static List<ServerPlayer> fighters(Waves.Run run) {
		List<ServerPlayer> out = new ArrayList<>();
		for (ServerPlayer p : state(run).fighters) if (p.isAlive() && !p.isSpectator()) out.add(p);
		return out;
	}

	private static ServerPlayer farthest(Waves.Run run, Mob m) {
		ServerPlayer best = null;
		double bd = -1;
		for (ServerPlayer p : fighters(run)) {
			double d = p.distanceToSqr(m);
			if (d > bd) {
				bd = d;
				best = p;
			}
		}
		return best;
	}

	/** {@code at} brought onto the ring floor and inside its wall. */
	static Vec3 onFloor(Vec3 at) {
		double mx = 0.5, mz = Arena.RING_Z + 0.5, max = Arena.RING_R - 1.5, r = Math.hypot(at.x - mx, at.z - mz);
		double x = at.x, z = at.z;
		if (r > max) {
			x = mx + (x - mx) * max / r;
			z = mz + (z - mz) * max / r;
		}
		return new Vec3(x, RingLayout.current.standY(x, z - mz), z);
	}

	// ---------------------------------------------------------------
	// Splitter
	// ---------------------------------------------------------------

	private static void splitling(Slime slime) {
		slime.setSize(2, true);
		health(slime, AuraConfig.WAVES_SPLITTER_HEALTH * 0.25);
		name(slime, "Splitling", Role.SPLITTER.rgb);
		slime.setDeltaMovement((slime.getRandom().nextDouble() - 0.5) * 0.6, 0.4, (slime.getRandom().nextDouble() - 0.5) * 0.6);
	}

	private static void split(ServerLevel arena, Waves.Run run, State s, Mob mob) {
		s.splits++;
		for (int n = 0; n < children(); n++) {
			Mob child = Waves.spawn(arena, run, SPLITLING, null, mob.position().add(0, 0.2, 0));
			if (child != null) run.counted.add(child);
		}
		AuraFx.particles(arena, ParticleTypes.ITEM_SLIME, mob.getX(), mob.getY() + 1, mob.getZ(), 40, 0.9, 0.7, 0.9, 0.2);
		AuraFx.ring(arena, mob.getX(), mob.getY() + 0.15, mob.getZ(), 2.0, AuraFx.dust(Role.SPLITTER.rgb, 1.6f), 18);
		AuraFx.sound(arena, mob, AuraSounds.PLAYER_SPLASH_HIGH_SPEED.value(), 0.8f, 0.8f);
		AuraFx.sound(arena, mob, AuraSounds.BREEZE_WIND_CHARGE_BURST.value(), 0.8f, 0.7f);
	}

	// ---------------------------------------------------------------
	// The end of one, and of all
	// ---------------------------------------------------------------

	@Override
	public void onMobDeath(ServerLevel arena, Waves.Run run, Mob mob, DamageSource source) {
		// a dead slime breaks up by itself otherwise, into ones nobody counts
		State s = state(run);
		Info i = s.mobs.remove(mob);
		if (mob instanceof Slime slime && slime.getSize() > 1) slime.setSize(1, false);
		if (i == null) return;
		switch (i.role) {
			case SHIELDBEARER -> {
				shields(mob, false);
				Vec3 c = AuraFx.chest(mob);
				AuraFx.particles(arena, new ItemParticleOption(ParticleTypes.ITEM, new ItemStack(Items.SHIELD)), c.x, c.y, c.z, 20, 0.35, 0.4, 0.35, 0.15);
				AuraFx.sound(arena, mob, AuraSounds.ANVIL_LAND.value(), 0.4f, 1.3f);
				AuraFx.sound(arena, mob, AuraSounds.CHAIN_BREAK.value(), 1.0f, 0.7f);
			}
			case BOMBER -> light(arena, s, mob, source);
			case MENDER -> {
				Vec3 c = AuraFx.chest(mob);
				AuraFx.burst(arena, c.x, c.y, c.z, AuraFx.dust(Role.MENDER.rgb, 1.5f), 24, 0.5, 0.05);
				AuraFx.sound(arena, mob, AuraSounds.BEACON_DEACTIVATE.value(), 1.0f, 1.6f);
				AuraFx.sound(arena, mob, AuraSounds.AMETHYST_CLUSTER_BREAK.value(), 1.0f, 0.8f);
			}
			case HUNTER -> {
				Vec3 c = AuraFx.chest(mob);
				AuraFx.burst(arena, c.x, c.y, c.z, AuraFx.dust(Role.HUNTER.rgb, 1.6f), 24, 0.4, 0.05);
				AuraFx.sound(arena, mob, AuraSounds.BONE_BLOCK_BREAK.value(), 1.0f, 0.6f);
			}
			case SPLITTER -> split(arena, run, s, mob);
		}
		reserve(run);
	}

	/** Drops what belongs to this wave. The types already explained stay explained. */
	private static void drop(Waves.Run run) {
		State s = state(run);
		for (Bomb b : s.bombs) {
			Props.remove(b.tnt);
			if (b.bomber.level() instanceof ServerLevel arena) AuraFx.particles(arena, ParticleTypes.LARGE_SMOKE, b.at.x, b.at.y + 0.4, b.at.z, 6, 0.2, 0.2, 0.2, 0.02);
		}
		s.bombs.clear();
		s.mobs.clear();
		s.news.clear();
		run.reserved = 0;
	}

	@Override
	public void onWaveCleared(ServerLevel arena, Waves.Run run, List<ServerPlayer> players) {
		drop(run);
	}

	@Override
	public void onWaveReset(ServerLevel arena, Waves.Run run) {
		for (Role r : state(run).news) state(run).seen.remove(r);
		drop(run);
		for (Mob m : run.counted) m.discard();
		run.counted.clear();
	}

	@Override
	public void onEnd(net.minecraft.server.MinecraftServer server, ServerLevel arena, Waves.Run run) {
		drop(run);
		HitOrigin.clear();
	}

	@Override
	public void clearAll() {
		HitOrigin.clear();
	}
}
