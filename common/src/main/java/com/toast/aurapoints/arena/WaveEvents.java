package com.toast.aurapoints.arena;

import com.mojang.math.Transformation;
import com.toast.aurapoints.AuraCurrency;
import com.toast.aurapoints.ability.AuraFx;
import com.toast.aurapoints.ability.AuraSounds;
import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.ability.Props;
import com.toast.aurapoints.ability.Reactions;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.mixin.MobAccessor;
import com.toast.aurapoints.network.FxPacket;
import com.toast.aurapoints.network.NetworkHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Special waves and small events of Wave Survival (5.88.0).
 * One special wave between every two champions (from WAVES_SPECIAL_FROM on), announced in the break before it; on other
 * normal waves sometimes one small event in the ring. Both come from the run's seed and the wave alone, so a bought
 * retry gets the same ones. Nothing here places a block.
 */
final class WaveEvents implements WaveModule {

	enum Special {
		THUNDERSTORM("Thunderstorm", 0x7FB8FF, "Everyone is Wet. Lightning strikes the marked spots, mobs too.", "Leave the blue circles"),
		BOUNTY("Bounty", 0xFFC83D, "A golden runner shows up. Catch it in time for extra Aura.", "Catch the golden runner"),
		HOT_FLOOR("Hot Floor", 0xFF7A2A, "Parts of the floor glow, then burn. Mobs burn as well.", "Leave the glowing floor"),
		BLACKOUT("Blackout", 0xFF4A4A, "The light goes out. Fewer mobs, and only their eyes show.", "Watch for the eyes"),
		ELEMENTAL_TIDE("Elemental Tide", 0x9AF0D8, "All touched mobs share one element, so one reaction works on every one of them.", "One element for all of them");

		final String title, rule, tip;
		final int rgb;

		Special(String title, int rgb, String rule, String tip) {
			this.title = title;
			this.rgb = rgb;
			this.rule = rule;
			this.tip = tip;
		}

		boolean on() {
			return switch (this) {
				case THUNDERSTORM -> AuraConfig.WAVES_THUNDERSTORM_ENABLED;
				case BOUNTY -> AuraConfig.WAVES_BOUNTY_ENABLED;
				case HOT_FLOOR -> AuraConfig.WAVES_HOT_FLOOR_ENABLED;
				case BLACKOUT -> AuraConfig.WAVES_BLACKOUT_ENABLED;
				case ELEMENTAL_TIDE -> AuraConfig.WAVES_TIDE_ENABLED;
			};
		}
	}

	enum Event {
		SUPPLY_DROP("Supply Drop", 0x6FE07A, "A crate lands. Stand next to it for a moment: full health and ready cooldowns for everyone.", "Stand next to the crate"),
		CURSED_CHEST("Cursed Chest", 0xB45CFF, "Sneak next to it to open it. Three elites come out; beat them for one more card at the next blessing.", "Sneak next to it to open it"),
		AURA_WELL("Aura Well", 0x5CE1FF, "Fight from inside the light: you deal more damage there.", "Fight from inside it");

		final String title, rule, tip;
		final int rgb;

		Event(String title, int rgb, String rule, String tip) {
			this.title = title;
			this.rgb = rgb;
			this.rule = rule;
			this.tip = tip;
		}

		boolean on() {
			return switch (this) {
				case SUPPLY_DROP -> AuraConfig.WAVES_SUPPLY_ENABLED;
				case CURSED_CHEST -> AuraConfig.WAVES_CHEST_ENABLED && AuraConfig.WAVES_BLESSINGS_ENABLED;
				case AURA_WELL -> AuraConfig.WAVES_WELL_ENABLED;
			};
		}
	}

	static final Waves.Kind BOUNTY_KIND = new Waves.Kind("bounty", EntityType.ZOMBIE, 0, 0);
	private static final ResourceLocation ELITE_ID = ResourceLocation.fromNamespaceAndPath("aurapoints", "wave_elite");
	private static final ResourceLocation BOUNTY_ID = ResourceLocation.fromNamespaceAndPath("aurapoints", "wave_bounty");
	private static final String BOUNTY_TEAM = "aurapoints_bounty";
	/** An event begins this long after its wave. */
	private static final int EVENT_AT = 80;
	private static final int CRATE_FALL = 34, CHEST_OPEN = 20;

	/** A spot on the floor: lightning about to strike, or hot floor. */
	static final class Spot {
		final Vec3 at;
		final double r;
		int t;
		final List<Display.BlockDisplay> disc = new ArrayList<>();

		Spot(Vec3 at, double r) {
			this.at = at;
			this.r = r;
		}
	}

	static final class State {
		Special special;
		Event event;
		/** Ticks of this wave fought so far (a pause doesn't count). */
		int t;
		/** The wave whose special was announced already. */
		int announced = -1;
		final Set<Event> seen = EnumSet.noneOf(Event.class);
		final List<Spot> spots = new ArrayList<>();
		// the Bounty
		Mob bounty;
		int bountyLeft;
		ServerBossEvent bar;
		// Blackout: who was told that it's dark
		final Set<UUID> dark = new HashSet<>();
		// the event's place, its display, how long it still stands, how far someone is with it
		Vec3 at;
		Display.BlockDisplay prop;
		int left, hold;
		final Set<Mob> elites = new HashSet<>();
		// for the dev test
		int strikes, strikeHits, burns, caught, escaped, supplies, chests, bonus;
		float lastWell;
	}

	static State state(Waves.Run run) {
		return run.state(State.class, State::new);
	}

	// ---------------------------------------------------------------
	// Which wave gets what
	// ---------------------------------------------------------------

	/** Dev tests: every normal wave gets this one. */
	static Special devSpecial;
	static Event devEvent;

	private static Random random(Waves.Run run, long salt) {
		return new Random(run.seed * 0x9E3779B97F4A7C15L ^ salt * 0xC2B2AE3D27D4EB4FL);
	}

	/** This wave's special, or null: one wave between every two champions; each type comes up once before one repeats. */
	static Special specialOf(Waves.Run run, int wave) {
		if (devSpecial != null || devEvent != null) return Waves.isBossWave(wave) ? null : devSpecial;
		int every = AuraConfig.WAVES_BOSS_EVERY;
		if (!AuraConfig.WAVES_SPECIAL_ENABLED || every < 2 || wave < 1) return null;
		int block = (wave - 1) / every, first = block * every + 1;
		if (first < AuraConfig.WAVES_SPECIAL_FROM) return null;
		if (wave != first + random(run, 1000L + block).nextInt(every - 1)) return null;
		List<Special> on = new ArrayList<>();
		for (Special s : Special.values()) if (s.on()) on.add(s);
		if (on.isEmpty()) return null;
		int nth = block - (Math.max(1, AuraConfig.WAVES_SPECIAL_FROM) - 1 + every - 1) / every; // 0 = the run's first special
		Collections.shuffle(on, random(run, 5000L + nth / on.size()));
		return on.get(nth % on.size());
	}

	static Event eventOf(Waves.Run run, int wave) {
		if (devSpecial != null || devEvent != null) return Waves.isBossWave(wave) ? null : devEvent;
		if (!AuraConfig.WAVES_EVENTS_ENABLED || wave < AuraConfig.WAVES_EVENTS_FROM || Waves.isBossWave(wave) || specialOf(run, wave) != null) return null;
		Random r = random(run, 9000L + wave);
		if (r.nextDouble() >= AuraConfig.WAVES_EVENTS_CHANCE) return null;
		List<Event> on = new ArrayList<>();
		for (Event e : Event.values()) if (e.on()) on.add(e);
		return on.isEmpty() ? null : on.get(r.nextInt(on.size()));
	}

	/** Elemental Tide: an aura whose hits leave a mark, so there is something to react with. */
	static AuraType tideOf(Waves.Run run, int wave) {
		List<AuraType> all = new ArrayList<>();
		for (AuraType a : AuraType.values()) if (Reactions.markLeftBy(a) != null) all.add(a);
		return all.get(random(run, 7000L + wave).nextInt(all.size()));
	}

	/** For the plan table of the dev test. */
	static String plan(Waves.Run run, int wave) {
		Special s = specialOf(run, wave);
		Event e = eventOf(run, wave);
		return s != null ? ", SPECIAL " + s : e != null ? ", event " + e : "";
	}

	@Override
	public void onRoll(Waves.Run run, int players, Random random) {
		Special s = specialOf(run, run.wave);
		if (s == Special.BLACKOUT) {
			int keep = Math.max(1, (int) Math.ceil(run.queue.size() * (1 - Mth.clamp(AuraConfig.WAVES_BLACKOUT_FEWER, 0, 0.9))));
			while (run.queue.size() > keep) {
				run.queue.remove(run.queue.size() - 1);
				run.queueAura.remove(run.queueAura.size() - 1);
			}
		} else if (s == Special.ELEMENTAL_TIDE) {
			AuraType tide = tideOf(run, run.wave);
			Random r = random(run, 7500L + run.wave);
			for (int i = 0; i < run.queueAura.size(); i++) {
				if (run.queueAura.get(i) != null || r.nextDouble() < AuraConfig.WAVES_TIDE_SHARE) run.queueAura.set(i, tide);
			}
		}
	}

	// ---------------------------------------------------------------
	// Announced
	// ---------------------------------------------------------------

	private static MutableComponent colored(String text, int rgb) {
		return Component.literal(text).withStyle(x -> x.withColor(rgb).withBold(true));
	}

	@Override
	public void onBreakTick(ServerLevel arena, Waves.Run run, List<ServerPlayer> players, int ticksLeft) {
		State s = state(run);
		int next = run.wave + 1;
		// late in the break: "Wave cleared" and the cards come first, also when the picks take longer than the break
		if (s.announced == next || ticksLeft > 90 || WaveModules.any(x -> x.holdsTwistVote(run))) return;
		s.announced = next;
		Special sp = specialOf(run, next);
		if (sp == null) return;
		for (ServerPlayer p : players) {
			p.sendSystemMessage(colored("⚠ Next wave: " + sp.title + ". ", sp.rgb).append(Component.literal(sp.rule).withStyle(x -> x.withColor(ChatFormatting.GRAY).withBold(false))));
			ArenaFx.title(p, colored(sp.title, sp.rgb), Component.literal("Next wave").withStyle(ChatFormatting.GRAY));
			AuraFx.sound(arena, p, AuraSounds.BELL_RESONATE.value(), 0.7f, 1.2f);
		}
	}

	@Override
	public void onWaveStart(ServerLevel arena, Waves.Run run, List<ServerPlayer> players) {
		State s = state(run);
		s.t = 0;
		s.special = specialOf(run, run.wave);
		s.event = eventOf(run, run.wave);
		if (s.special == null) return;
		Special sp = s.special;
		AuraType tide = sp == Special.ELEMENTAL_TIDE ? tideOf(run, run.wave) : null;
		int rgb = tide == null ? sp.rgb : tide.rgb;
		for (ServerPlayer p : players) {
			ArenaFx.title(p, colored(tide == null ? sp.title : tide.displayName + " Tide", rgb), Component.literal("Wave " + run.wave + " · " + sp.tip).withStyle(ChatFormatting.GRAY));
			if (tide != null) p.sendSystemMessage(colored("≈ " + tide.displayName + " Tide: ", rgb).append(Component.literal("every touched mob has " + tide.displayName + " this wave.").withStyle(x -> x.withColor(ChatFormatting.GRAY).withBold(false))));
		}
		ArenaFx.shockwave(arena, rgb);
		Vec3 mid = new Vec3(0.5, Arena.RING_FLOOR + 3, Arena.RING_Z + 0.5);
		switch (sp) {
			case THUNDERSTORM -> ArenaFx.sound(arena, mid, AuraSounds.LIGHTNING_BOLT_THUNDER.value(), 2f, 0.8f);
			case BOUNTY -> ArenaFx.sound(arena, mid, AuraSounds.AMETHYST_BLOCK_CHIME.value(), 2f, 1.4f);
			case HOT_FLOOR -> ArenaFx.sound(arena, mid, AuraSounds.FIRECHARGE_USE.value(), 2f, 0.6f);
			case BLACKOUT -> ArenaFx.sound(arena, mid, AuraSounds.BEACON_DEACTIVATE.value(), 2f, 0.5f);
			case ELEMENTAL_TIDE -> ArenaFx.sound(arena, mid, AuraSounds.CONDUIT_AMBIENT_SHORT.value(), 2f, 0.8f);
		}
	}

	// ---------------------------------------------------------------
	// Every tick
	// ---------------------------------------------------------------

	@Override
	public void onWaveTick(ServerLevel arena, Waves.Run run, List<ServerPlayer> fighters, List<ServerPlayer> everyone) {
		State s = state(run);
		s.t++;
		if (s.special != null) switch (s.special) {
			case THUNDERSTORM -> storm(arena, s, fighters);
			case BOUNTY -> bounty(arena, run, s, fighters, everyone);
			case HOT_FLOOR -> floor(arena, s, fighters);
			case BLACKOUT -> dark(s, everyone);
			case ELEMENTAL_TIDE -> {
			}
		}
		if (s.event == null) return;
		if (s.t == EVENT_AT) begin(arena, s, fighters, everyone);
		if (s.at != null) switch (s.event) {
			case SUPPLY_DROP -> supply(arena, s, fighters);
			case CURSED_CHEST -> chest(arena, run, s, fighters, everyone);
			case AURA_WELL -> well(arena, s);
		}
	}

	/** A free spot of radius {@code r} on the ring floor: no cover, trench or step in it. */
	static Vec3 free(ServerLevel arena, double r) {
		var rnd = arena.getRandom();
		Vec3 at = null;
		for (int i = 0; i < 24; i++) {
			double a = rnd.nextDouble() * Math.PI * 2, d = 3 + Math.sqrt(rnd.nextDouble()) * (Arena.RING_R - 7 - r);
			at = WaveMobs.onFloor(new Vec3(0.5 + Math.cos(a) * d, 0, Arena.RING_Z + 0.5 + Math.sin(a) * d));
			if (isFree(arena, at, r)) return at;
		}
		return at;
	}

	static boolean isFree(ServerLevel arena, Vec3 at, double r) {
		for (int i = 0; i <= 8; i++) {
			double a = i * Math.PI / 4, k = i == 8 ? 0 : r;
			BlockPos p = BlockPos.containing(at.x + Math.cos(a) * k, at.y + 0.1, at.z + Math.sin(a) * k);
			if (!arena.getBlockState(p).isAir() || !arena.getBlockState(p.below()).isCollisionShapeFullBlock(arena, p.below())) return false;
		}
		return true;
	}

	/** Near a random fighter when that is a good place, so the danger goes where the fight is. */
	private static Vec3 nearFight(ServerLevel arena, List<ServerPlayer> fighters, double r) {
		if (!fighters.isEmpty()) {
			Vec3 at = WaveMobs.onFloor(fighters.get(arena.getRandom().nextInt(fighters.size())).position());
			if (isFree(arena, at, r)) return at;
		}
		return free(arena, r);
	}

	/** Everyone standing and every wave mob with their feet in this spot. */
	private static List<LivingEntity> inside(ServerLevel arena, Vec3 at, double r, double height, List<ServerPlayer> fighters) {
		List<LivingEntity> out = new ArrayList<>();
		for (ServerPlayer p : fighters) if (in(p, at, r, height)) out.add(p);
		for (Mob m : arena.getEntitiesOfClass(Mob.class, AABB.ofSize(at, r * 2 + 2, height * 2 + 2, r * 2 + 2), m -> m.isAlive() && Waves.isWaveMob(m))) if (in(m, at, r, height)) out.add(m);
		return out;
	}

	private static boolean in(LivingEntity e, Vec3 at, double r, double height) {
		double dx = e.getX() - at.x, dz = e.getZ() - at.z;
		return dx * dx + dz * dz <= r * r && Math.abs(e.getY() - at.y) < height;
	}

	// ---- Thunderstorm

	/** WaveModules.gives: the storm keeps everyone in the ring Wet. */
	static boolean wet(Waves.Run run) {
		return run != null && state(run).special == Special.THUNDERSTORM;
	}

	private static void storm(ServerLevel arena, State s, List<ServerPlayer> fighters) {
		int warn = Math.max(10, AuraConfig.WAVES_STORM_WARN_TICKS), every = Math.max(warn + 10, AuraConfig.WAVES_STORM_EVERY_TICKS);
		double r = AuraConfig.WAVES_STORM_RADIUS;
		if (s.t % 2 == 0) AuraFx.particles(arena, ParticleTypes.FALLING_WATER, 0.5, Arena.RING_FLOOR + 9, Arena.RING_Z + 0.5, 26, 11, 2, 11, 0);
		if (s.t % every == 0) {
			for (int i = 0; i < Math.max(1, AuraConfig.WAVES_STORM_SPOTS); i++) s.spots.add(new Spot(i == 0 ? nearFight(arena, fighters, 0.5) : free(arena, 0.5), r));
			for (Spot p : s.spots) ArenaFx.sound(arena, p.at, AuraSounds.AMETHYST_BLOCK_RESONATE.value(), 1f, 1.6f);
		}
		for (Iterator<Spot> it = s.spots.iterator(); it.hasNext(); ) {
			Spot p = it.next();
			p.t++;
			if (p.t < warn) {
				// the edge stays, a second ring closes in on the middle
				if (p.t % 3 == 1) {
					AuraFx.ring(arena, p.at.x, p.at.y + 0.1, p.at.z, r, AuraFx.dust(0x7FB8FF, 1.5f), 16);
					AuraFx.ring(arena, p.at.x, p.at.y + 0.15, p.at.z, Math.max(0.2, r * (1 - p.t / (double) warn)), ParticleTypes.ELECTRIC_SPARK, 8);
				}
				continue;
			}
			it.remove();
			s.strikes++;
			ArenaFx.lightning(arena, p.at);
			AuraFx.particles(arena, ParticleTypes.ELECTRIC_SPARK, p.at.x, p.at.y + 0.3, p.at.z, 30, r * 0.5, 0.3, r * 0.5, 0.4);
			for (LivingEntity e : inside(arena, p.at, r, 3, fighters)) {
				s.strikeHits++;
				e.hurt(arena.damageSources().lightningBolt(), (float) (e instanceof ServerPlayer ? AuraConfig.WAVES_STORM_DAMAGE : AuraConfig.WAVES_STORM_MOB_DAMAGE));
			}
		}
	}

	// ---- Bounty

	private static void bounty(ServerLevel arena, Waves.Run run, State s, List<ServerPlayer> fighters, List<ServerPlayer> everyone) {
		if (s.t == 40) {
			Mob m = Waves.spawn(arena, run, BOUNTY_KIND, null, free(arena, 1));
			if (m == null) return;
			run.counted.add(m);
			s.bounty = m;
			s.bountyLeft = Math.max(5, AuraConfig.WAVES_BOUNTY_SECONDS) * 20;
			runner(m, everyone.size());
			s.bar = new ServerBossEvent(colored("Bounty", Special.BOUNTY.rgb), BossEvent.BossBarColor.YELLOW, BossEvent.BossBarOverlay.PROGRESS);
			AuraFx.particles(arena, ParticleTypes.TOTEM_OF_UNDYING, m.getX(), m.getY() + 1, m.getZ(), 40, 0.4, 0.6, 0.4, 0.4);
			for (ServerPlayer p : everyone) AuraFx.sound(arena, p, AuraSounds.PLAYER_LEVELUP.value(), 0.7f, 1.8f);
		}
		Mob m = s.bounty;
		if (m == null || !m.isAlive() || m.isRemoved()) return;
		s.bountyLeft--;
		if (s.t % 5 == 0) {
			s.bar.setProgress(Mth.clamp(m.getHealth() / m.getMaxHealth(), 0f, 1f));
			s.bar.setName(colored("Bounty · " + (s.bountyLeft + 19) / 20 + "s", s.bountyLeft <= 200 ? 0xFF5A4A : Special.BOUNTY.rgb));
			for (ServerPlayer p : everyone) if (!s.bar.getPlayers().contains(p)) s.bar.addPlayer(p);
			AuraFx.particles(arena, ParticleTypes.WAX_ON, m.getX(), m.getY() + 1, m.getZ(), 2, 0.3, 0.5, 0.3, 0);
			flee(m, fighters);
		}
		if (s.bountyLeft <= 100 && s.bountyLeft % 20 == 0) for (ServerPlayer p : everyone) AuraFx.sound(arena, p, AuraSounds.NOTE_BLOCK_HAT.value(), 0.8f, 1.4f);
		if (s.bountyLeft > 0) return;
		s.escaped++;
		AuraFx.particles(arena, ParticleTypes.POOF, m.getX(), m.getY() + 1, m.getZ(), 30, 0.4, 0.6, 0.4, 0.1);
		AuraFx.sound(arena, m, AuraSounds.BEACON_DEACTIVATE.value(), 1f, 1.8f);
		dropBounty(run, s);
		for (ServerPlayer p : everyone) p.sendSystemMessage(Component.literal("The Bounty got away.").withStyle(ChatFormatting.GRAY));
	}

	private static void runner(Mob m, int players) {
		((MobAccessor) m).aurapoints$goals().removeAllGoals(g -> true);
		((MobAccessor) m).aurapoints$targets().removeAllGoals(g -> true);
		((MobAccessor) m).aurapoints$goals().addGoal(0, new FloatGoal(m));
		EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.MAINHAND};
		net.minecraft.world.item.Item[] gold = {Items.GOLDEN_HELMET, Items.GOLDEN_CHESTPLATE, Items.GOLDEN_LEGGINGS, Items.GOLDEN_BOOTS, Items.GOLD_INGOT};
		for (int i = 0; i < slots.length; i++) {
			ItemStack st = new ItemStack(gold[i]);
			if (st.isDamageableItem()) st.set(net.minecraft.core.component.DataComponents.UNBREAKABLE, new net.minecraft.world.item.component.Unbreakable(false));
			m.setItemSlot(slots[i], st);
			m.setDropChance(slots[i], 0f);
		}
		var hp = m.getAttribute(Attributes.MAX_HEALTH);
		if (hp != null) {
			double target = AuraConfig.WAVES_BOUNTY_HEALTH * (1 + Waves.scaling(Match.waveRun() == null ? 1 : Match.waveRun().wave)) * (1 + 0.5 * Math.max(0, players - 1));
			hp.addPermanentModifier(new AttributeModifier(BOUNTY_ID, target / hp.getValue() - 1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
			m.setHealth(m.getMaxHealth());
		}
		var speed = m.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) speed.addPermanentModifier(new AttributeModifier(BOUNTY_ID, Math.max(0, AuraConfig.WAVES_BOUNTY_SPEED), AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
		m.setCustomName(colored("Bounty", Special.BOUNTY.rgb));
		m.setGlowingTag(true);
		if (m.getServer() == null) return;
		// the outline takes its colour from the team
		var board = m.getServer().getScoreboard();
		var team = board.getPlayerTeam(BOUNTY_TEAM);
		if (team == null) team = board.addPlayerTeam(BOUNTY_TEAM);
		team.setColor(ChatFormatting.GOLD);
		board.addPlayerToTeam(m.getScoreboardName(), team);
	}

	/** Away from the closest player; with nobody near it strolls on, so it never just stands there. */
	private static void flee(Mob m, List<ServerPlayer> fighters) {
		ServerPlayer near = null;
		for (ServerPlayer p : fighters) if (near == null || p.distanceToSqr(m) < near.distanceToSqr(m)) near = p;
		if (near == null) return;
		boolean close = near.distanceToSqr(m) < 12 * 12;
		if (!close && !m.getNavigation().isDone()) return;
		Vec3 to = close ? WaveMobs.awayFrom(m.position(), near.position(), 8) : WaveMobs.onFloor(m.position().add((m.getRandom().nextDouble() - 0.5) * 12, 0, (m.getRandom().nextDouble() - 0.5) * 12));
		m.getNavigation().moveTo(to.x, to.y, to.z, close ? 1.25 : 0.8);
	}

	private static void dropBounty(Waves.Run run, State s) {
		if (s.bounty != null) {
			run.counted.remove(s.bounty);
			if (s.bounty.isAlive()) s.bounty.discard();
			if (s.bounty.getServer() != null) {
				var board = s.bounty.getServer().getScoreboard();
				var team = board.getPlayerTeam(BOUNTY_TEAM);
				if (team != null) board.removePlayerTeam(team);
			}
		}
		s.bounty = null;
		if (s.bar != null) s.bar.removeAllPlayers();
		s.bar = null;
	}

	/** {@code total} split evenly; the odd ones go to the first. */
	static int[] shares(int total, int players) {
		int[] out = new int[Math.max(0, players)];
		for (int i = 0; i < out.length; i++) out[i] = total / players + (i < total % players ? 1 : 0);
		return out;
	}

	private static void caught(ServerLevel arena, Waves.Run run, State s, Mob m, DamageSource source) {
		s.caught++;
		s.bounty = null;
		if (s.bar != null) s.bar.removeAllPlayers();
		s.bar = null;
		AuraFx.particles(arena, ParticleTypes.TOTEM_OF_UNDYING, m.getX(), m.getY() + 1, m.getZ(), 60, 0.5, 0.6, 0.5, 0.5);
		AuraFx.burst(arena, m.getX(), m.getY() + 1, m.getZ(), AuraFx.dust(Special.BOUNTY.rgb, 1.8f), 30, 0.6, 0.05);
		AuraFx.sound(arena, m, AuraSounds.PLAYER_LEVELUP.value(), 1f, 1.5f);
		List<ServerPlayer> party = Match.everyone(arena.getServer());
		// whoever caught it comes first, for the odd Aura
		if (source.getEntity() instanceof ServerPlayer k && party.remove(k)) party.add(0, k);
		int[] share = shares(run.admin ? 0 : Math.max(0, AuraConfig.WAVES_BOUNTY_AURA), party.size());
		for (int i = 0; i < share.length; i++) {
			ServerPlayer p = party.get(i);
			if (share[i] > 0) AuraCurrency.add(p, share[i]);
			run.earned.merge(p.getUUID(), share[i], Integer::sum);
			p.sendSystemMessage(colored("⛁ Bounty caught! ", Special.BOUNTY.rgb).append(Component.literal("+" + share[i] + " Aura").withStyle(x -> x.withColor(ChatFormatting.YELLOW).withBold(false))));
		}
	}

	// ---- Hot Floor

	private static final int FLOOR_GLOW = 40;

	private static void floor(ServerLevel arena, State s, List<ServerPlayer> fighters) {
		int burn = Math.max(20, AuraConfig.WAVES_FLOOR_BURN_TICKS), every = Math.max(60, AuraConfig.WAVES_FLOOR_EVERY_TICKS);
		double r = AuraConfig.WAVES_FLOOR_RADIUS;
		if (s.t % every == 30) {
			for (int i = 0; i < Math.max(1, AuraConfig.WAVES_FLOOR_ZONES); i++) {
				Spot p = new Spot(i == 0 ? nearFight(arena, fighters, r) : free(arena, r), r);
				s.spots.add(p);
				disc(arena, p, Blocks.MAGMA_BLOCK.defaultBlockState(), FLOOR_GLOW + burn + 10);
				ArenaFx.sound(arena, p.at, AuraSounds.FIRE_AMBIENT.value(), 1.2f, 0.7f);
			}
		}
		for (Iterator<Spot> it = s.spots.iterator(); it.hasNext(); ) {
			Spot p = it.next();
			p.t++;
			if (p.t == 2) grow(p, 1, FLOOR_GLOW - 4);
			if (p.t < FLOOR_GLOW) {
				if (p.t % 5 == 1) AuraFx.ring(arena, p.at.x, p.at.y + 0.12, p.at.z, p.r, AuraFx.dust(0xFF9A3A, 1.5f), 20);
				continue;
			}
			if (p.t == FLOOR_GLOW) {
				for (Display.BlockDisplay d : p.disc) Props.glow(d);
				AuraFx.particles(arena, ParticleTypes.LAVA, p.at.x, p.at.y + 0.2, p.at.z, 14, p.r * 0.5, 0.1, p.r * 0.5, 0);
				ArenaFx.sound(arena, p.at, AuraSounds.FIRECHARGE_USE.value(), 1.2f, 0.8f);
			}
			if (p.t % 3 == 0) AuraFx.particles(arena, ParticleTypes.FLAME, p.at.x, p.at.y + 0.2, p.at.z, 9, p.r * 0.45, 0.1, p.r * 0.45, 0.02);
			if (p.t % 10 == 0) {
				for (LivingEntity e : inside(arena, p.at, p.r, 1.2, fighters)) {
					s.burns++;
					e.setRemainingFireTicks(Math.max(e.getRemainingFireTicks(), 20)); // and so Burning, for reactions
					e.hurt(arena.damageSources().hotFloor(), (float) (e instanceof ServerPlayer ? AuraConfig.WAVES_FLOOR_DAMAGE : AuraConfig.WAVES_FLOOR_MOB_DAMAGE));
				}
			}
			if (p.t == FLOOR_GLOW + burn) grow(p, 0, 8);
			if (p.t >= FLOOR_GLOW + burn + 8) {
				it.remove();
				clearDisc(arena, p, ParticleTypes.SMOKE);
			}
		}
	}

	/** A flat octagon on the floor out of three thin boxes; it starts out tiny. */
	private static void disc(ServerLevel arena, Spot p, BlockState block, int life) {
		for (int i = 0; i < 3; i++) p.disc.add(Props.spawn(arena, p.at, block, slab(p.r, i, 0.02), life, 0));
	}

	private static Transformation slab(double r, int i, double k) {
		// a wide one each way and a square between them: the corners of an octagon
		float a = (float) (2 * r * 0.98 * k), b = (float) (2 * r * 0.42 * k), c = (float) (2 * r * 0.71 * k), w = i == 0 ? a : i == 1 ? b : c, d = i == 0 ? b : i == 1 ? a : c;
		float h = 0.04f + 0.004f * i; // never two tops at one height
		return new Transformation(new Vector3f(-w / 2, 0.005f, -d / 2), null, new Vector3f(w, h, d), null);
	}

	private static void grow(Spot p, double to, int ticks) {
		for (int i = 0; i < p.disc.size(); i++) Props.set(p.disc.get(i), slab(p.r, i, Math.max(0.02, to)), ticks);
	}

	private static void clearDisc(ServerLevel arena, Spot p, ParticleOptions puff) {
		for (Display.BlockDisplay d : p.disc) Props.remove(d);
		p.disc.clear();
		if (arena != null) AuraFx.particles(arena, puff, p.at.x, p.at.y + 0.2, p.at.z, 10, p.r * 0.4, 0.1, p.r * 0.4, 0.01);
	}

	// ---- Blackout

	/** The vanilla Darkness effect (shader packs know it); the client draws the mobs' eyes. */
	private static void dark(State s, List<ServerPlayer> everyone) {
		for (ServerPlayer p : everyone) {
			if (s.dark.add(p.getUUID())) eyes(p, true);
			else if (s.t % 20 != 0) continue;
			p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 70, 0, true, false, false));
		}
		if (s.t % 60 == 20) for (ServerPlayer p : everyone) AuraFx.sound(p.serverLevel(), p, AuraSounds.WARDEN_HEARTBEAT.value(), 0.5f, 0.8f);
	}

	private static void eyes(ServerPlayer p, boolean on) {
		NetworkHandler.sendFx(p, FxPacket.WAVE_EVENT, p.getId(), on ? "dark" : "light");
	}

	private static void light(State s, ServerPlayer p) {
		if (p == null || !s.dark.remove(p.getUUID())) return;
		p.removeEffect(MobEffects.DARKNESS);
		eyes(p, false);
	}

	// ---------------------------------------------------------------
	// Small events
	// ---------------------------------------------------------------

	private static void begin(ServerLevel arena, State s, List<ServerPlayer> fighters, List<ServerPlayer> everyone) {
		Event e = s.event;
		s.at = free(arena, e == Event.AURA_WELL ? AuraConfig.WAVES_WELL_RADIUS : 1.5);
		s.hold = 0;
		s.left = 20 * Math.max(5, switch (e) {
			case SUPPLY_DROP -> AuraConfig.WAVES_SUPPLY_SECONDS;
			case CURSED_CHEST -> AuraConfig.WAVES_CHEST_SECONDS;
			case AURA_WELL -> AuraConfig.WAVES_WELL_SECONDS;
		});
		boolean first = s.seen.add(e);
		for (ServerPlayer p : everyone) {
			if (first) p.sendSystemMessage(colored("✦ " + e.title + ": ", e.rgb).append(Component.literal(e.rule).withStyle(x -> x.withColor(ChatFormatting.GRAY).withBold(false))));
			ArenaFx.title(p, colored(e.title, e.rgb), Component.literal(e.tip).withStyle(ChatFormatting.GRAY));
		}
		switch (e) {
			case SUPPLY_DROP -> {
				s.prop = Props.spawn(arena, s.at.add(0, 16, 0), Blocks.BARREL.defaultBlockState(), crate(1.2f), -1, CRATE_FALL);
				ArenaFx.sound(arena, s.at, AuraSounds.PHANTOM_SWOOP.value(), 1.5f, 0.7f);
			}
			case CURSED_CHEST -> {
				s.prop = Props.spawn(arena, s.at, Blocks.ENDER_CHEST.defaultBlockState(), crate(1.2f), -1, 0);
				AuraFx.particles(arena, ParticleTypes.REVERSE_PORTAL, s.at.x, s.at.y + 0.6, s.at.z, 50, 0.4, 0.4, 0.4, 0.2);
				ArenaFx.sound(arena, s.at, AuraSounds.WARDEN_EMERGE.value(), 0.8f, 1.6f);
			}
			case AURA_WELL -> {
				AuraFx.ring(arena, s.at.x, s.at.y + 0.2, s.at.z, AuraConfig.WAVES_WELL_RADIUS, ParticleTypes.END_ROD, 28);
				ArenaFx.sound(arena, s.at, AuraSounds.BEACON_ACTIVATE.value(), 1.5f, 1.3f);
			}
		}
	}

	private static Transformation crate(float size) {
		return new Transformation(new Vector3f(-size / 2, 0, -size / 2), null, new Vector3f(size, size, size), null);
	}

	/** A column of light over it and the ring you have to stand in, filled as far as {@code done} (0-1). */
	private static void beacon(ServerLevel arena, State s, double r, double done) {
		if (s.t % 4 != 0) return;
		int rgb = s.event.rgb, n = 18, lit = (int) Math.round(n * Mth.clamp(done, 0, 1));
		for (int i = 0; i < n; i++) {
			double a = Math.PI * 2 * i / n - Math.PI / 2;
			AuraFx.particles(arena, AuraFx.dust(i < lit ? 0xFFFFFF : rgb, i < lit ? 1.7f : 1.1f), s.at.x + Math.cos(a) * r, s.at.y + 0.1, s.at.z + Math.sin(a) * r, 1, 0, 0, 0, 0);
		}
		for (int i = 0; i < 5; i++) AuraFx.particles(arena, AuraFx.dust(rgb, 1.5f), s.at.x, s.at.y + 2 + i * 1.3 + (s.t % 12) * 0.1, s.at.z, 1, 0.05, 0.1, 0.05, 0);
	}

	private static void supply(ServerLevel arena, State s, List<ServerPlayer> fighters) {
		int age = s.t - EVENT_AT;
		if (age == 2) Props.move(s.prop, s.at);
		if (age < CRATE_FALL) {
			if (age % 3 == 0) AuraFx.ring(arena, s.at.x, s.at.y + 0.1, s.at.z, 1.4, AuraFx.dust(s.event.rgb, 1.3f), 12);
			return;
		}
		if (age == CRATE_FALL) {
			AuraFx.particles(arena, ParticleTypes.CLOUD, s.at.x, s.at.y + 0.2, s.at.z, 24, 0.8, 0.1, 0.8, 0.12);
			ArenaFx.sound(arena, s.at, AuraSounds.ANVIL_LAND.value(), 0.7f, 0.8f);
		}
		boolean someone = false;
		for (ServerPlayer p : fighters) if (in(p, s.at, 2.6, 2)) someone = true;
		int need = Math.max(10, AuraConfig.WAVES_SUPPLY_HOLD_TICKS);
		s.hold = someone ? s.hold + 1 : Math.max(0, s.hold - 1);
		if (someone && s.hold % 10 == 0) ArenaFx.sound(arena, s.at, AuraSounds.NOTE_BLOCK_PLING.value(), 0.8f, 0.8f + s.hold / (float) need);
		beacon(arena, s, 2.6, s.hold / (double) need);
		if (s.hold >= need) {
			s.supplies++;
			AuraFx.particles(arena, ParticleTypes.HAPPY_VILLAGER, s.at.x, s.at.y + 1, s.at.z, 40, 1, 0.7, 1, 0);
			AuraFx.ring(arena, s.at.x, s.at.y + 0.3, s.at.z, 3, ParticleTypes.END_ROD, 20);
			ArenaFx.sound(arena, s.at, AuraSounds.PLAYER_LEVELUP.value(), 1.2f, 1.3f);
			for (ServerPlayer p : fighters) {
				p.setHealth(p.getMaxHealth());
				WaveRunRules.refill(p, false);
				AuraFx.helix(p, AuraFx.dust(s.event.rgb, 1.2f), 16, 0.8, 2.1);
			}
			endEvent(arena, s, false);
		} else if (--s.left <= 0) endEvent(arena, s, true);
	}

	private static void chest(ServerLevel arena, Waves.Run run, State s, List<ServerPlayer> fighters, List<ServerPlayer> everyone) {
		ServerPlayer by = null;
		for (ServerPlayer p : fighters) if (p.isShiftKeyDown() && in(p, s.at, 2.4, 2)) by = p;
		s.hold = by != null ? s.hold + 1 : 0;
		if (s.t % 4 == 0) AuraFx.particles(arena, ParticleTypes.SOUL_FIRE_FLAME, s.at.x, s.at.y + 0.7, s.at.z, 3, 0.5, 0.4, 0.5, 0.02);
		if (s.hold > 0 && s.hold % 5 == 0) ArenaFx.sound(arena, s.at, AuraSounds.WARDEN_TENDRIL_CLICKS.value(), 1f, 0.7f + 0.6f * s.hold / CHEST_OPEN);
		beacon(arena, s, 2.4, s.hold / (double) CHEST_OPEN);
		if (s.hold < CHEST_OPEN) {
			if (--s.left <= 0) endEvent(arena, s, true);
			return;
		}
		s.chests++;
		AuraFx.particles(arena, ParticleTypes.SOUL, s.at.x, s.at.y + 1, s.at.z, 30, 0.6, 0.6, 0.6, 0.12);
		ArenaFx.sound(arena, s.at, AuraSounds.WITHER_SPAWN.value(), 0.5f, 1.4f);
		String name = by.getGameProfile().getName();
		for (ServerPlayer p : everyone) p.sendSystemMessage(colored("✦ " + name + " opened the Cursed Chest. ", s.event.rgb).append(Component.literal("Beat the three elites!").withStyle(x -> x.withColor(ChatFormatting.GRAY).withBold(false))));
		for (int i = 0; i < 3; i++) {
			double a = i * Math.PI * 2 / 3;
			Mob m = elite(arena, run, WaveMobs.onFloor(s.at.add(Math.cos(a) * 2, 0, Math.sin(a) * 2)));
			if (m != null) s.elites.add(m);
		}
		endEvent(arena, s, false);
	}

	private static Mob elite(ServerLevel arena, Waves.Run run, Vec3 at) {
		// the strongest kinds this wave knows (the plain ones: no new mob's rule on top)
		List<Waves.Kind> best = new ArrayList<>();
		int cost = 0;
		for (Waves.Kind k : Waves.KINDS) if (k.fromWave() <= run.wave) cost = Math.max(cost, k.cost());
		for (Waves.Kind k : Waves.KINDS) if (k.fromWave() <= run.wave && k.cost() >= cost - 1) best.add(k);
		AuraType[] auras = AuraType.values();
		Mob m = Waves.spawn(arena, run, best.get(arena.getRandom().nextInt(best.size())), auras[arena.getRandom().nextInt(auras.length)], at);
		if (m == null) return null;
		run.counted.add(m);
		var hp = m.getAttribute(Attributes.MAX_HEALTH);
		if (hp != null) hp.addPermanentModifier(new AttributeModifier(ELITE_ID, Math.max(0, AuraConfig.WAVES_CHEST_ELITE_HEALTH), AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		m.setHealth(m.getMaxHealth());
		var size = m.getAttribute(Attributes.SCALE);
		if (size != null) size.addPermanentModifier(new AttributeModifier(ELITE_ID, 0.2, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
		m.setCustomName(colored("Cursed ", Event.CURSED_CHEST.rgb).append(m.getType().getDescription()));
		m.setGlowingTag(true);
		AuraFx.particles(arena, ParticleTypes.SOUL_FIRE_FLAME, m.getX(), m.getY() + 1, m.getZ(), 24, 0.4, 0.8, 0.4, 0.05);
		return m;
	}

	private static void well(ServerLevel arena, State s) {
		double r = AuraConfig.WAVES_WELL_RADIUS;
		if (s.t % 4 == 0) {
			AuraFx.ring(arena, s.at.x, s.at.y + 0.1, s.at.z, r, AuraFx.dust(s.event.rgb, 1.6f), 24);
			AuraFx.particles(arena, ParticleTypes.END_ROD, s.at.x, s.at.y + 0.2, s.at.z, 3, r * 0.45, 0.1, r * 0.45, 0.03);
		}
		if (s.left <= 60 && s.left % 20 == 0) ArenaFx.sound(arena, s.at, AuraSounds.AMETHYST_BLOCK_HIT.value(), 1f, 0.8f);
		if (--s.left <= 0) endEvent(arena, s, true);
	}

	/** The event's place goes; {@code faded} = with a puff, because nobody used it. */
	private static void endEvent(ServerLevel arena, State s, boolean faded) {
		if (s.prop != null) Props.remove(s.prop);
		s.prop = null;
		if (s.at != null && faded && arena != null) {
			AuraFx.particles(arena, ParticleTypes.POOF, s.at.x, s.at.y + 0.6, s.at.z, 16, 0.5, 0.4, 0.5, 0.05);
			ArenaFx.sound(arena, s.at, AuraSounds.BEACON_DEACTIVATE.value(), 0.8f, 1.5f);
		}
		s.at = null;
	}

	@Override
	public float onDealt(ServerPlayer attacker, Waves.Run run, LivingEntity victim, DamageSource source, float damage) {
		State s = state(run);
		if (s.event != Event.AURA_WELL || s.at == null || !in(attacker, s.at, AuraConfig.WAVES_WELL_RADIUS, 3)) return damage;
		if (victim.level() instanceof ServerLevel arena) AuraFx.particles(arena, AuraFx.dust(s.event.rgb, 1.2f), victim.getX(), victim.getY() + victim.getBbHeight() * 0.6, victim.getZ(), 4, 0.3, 0.3, 0.3, 0);
		return s.lastWell = (float) (damage * (1 + Math.max(0, AuraConfig.WAVES_WELL_DAMAGE)));
	}

	@Override
	public void onMobDeath(ServerLevel arena, Waves.Run run, Mob mob, DamageSource source) {
		State s = state(run);
		if (mob == s.bounty) caught(arena, run, s, mob, source);
		if (!s.elites.remove(mob) || !s.elites.isEmpty()) return;
		s.bonus++;
		WaveBlessings.bonusChoice(run);
		AuraFx.particles(arena, ParticleTypes.REVERSE_PORTAL, mob.getX(), mob.getY() + 1, mob.getZ(), 60, 0.5, 0.7, 0.5, 0.3);
		for (ServerPlayer p : Match.everyone(arena.getServer())) {
			p.sendSystemMessage(colored("✦ The curse is broken: ", Event.CURSED_CHEST.rgb).append(Component.literal("one more card at the next blessing.").withStyle(x -> x.withColor(ChatFormatting.GRAY).withBold(false))));
			AuraFx.sound(arena, p, AuraSounds.BEACON_POWER_SELECT.value(), 1f, 1.4f);
		}
	}

	// ---------------------------------------------------------------
	// The end
	// ---------------------------------------------------------------

	private static void drop(MinecraftServer server, ServerLevel arena, Waves.Run run) {
		State s = state(run);
		for (Spot p : s.spots) clearDisc(arena, p, ParticleTypes.SMOKE);
		s.spots.clear();
		endEvent(arena, s, true);
		dropBounty(run, s);
		s.elites.clear();
		if (server != null) for (UUID id : List.copyOf(s.dark)) light(s, Match.find(server, id));
		s.dark.clear();
		s.special = null;
		s.event = null;
	}

	@Override
	public void onWaveCleared(ServerLevel arena, Waves.Run run, List<ServerPlayer> players) {
		if (state(run).special != null) ArenaFx.shockwave(arena, state(run).special.rgb);
		drop(arena.getServer(), arena, run);
	}

	@Override
	public void onWaveReset(ServerLevel arena, Waves.Run run) {
		drop(arena == null ? null : arena.getServer(), arena, run);
		// explained once is explained: s.seen stays
	}

	@Override
	public void onLeave(ServerPlayer player, Waves.Run run) {
		State s = state(run);
		light(s, player);
		if (s.bar != null) s.bar.removePlayer(player);
	}

	@Override
	public void clearAll() {
		devSpecial = null;
		devEvent = null;
	}

	@Override
	public void onEnd(MinecraftServer server, ServerLevel arena, Waves.Run run) {
		drop(server, arena, run);
	}
}
