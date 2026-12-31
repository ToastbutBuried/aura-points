package com.toast.aurapoints.classes.kits;

import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.classes.core.Aura;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.classes.core.MovesApi;
import com.toast.aurapoints.classes.core.Net;
import com.toast.aurapoints.classes.moves.Move;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Locale;

/**
 * A sword and good timing: parries, ripostes, one clean cut. Cannot hold a block and soaks up nothing: a tap stops one hit or
 * leaves them open. Normal swings are vanilla's own, nothing here touches them.
 */
final class Duelist extends ClassKit {
	static final List<PlayerClass.Feat> FEATS = List.of(
			new PlayerClass.Feat("parry", "Parry a hit", 15, "Deflect"),
			new PlayerClass.Feat("streak", "Parry three hits in a row without being hit", 5, "Draw Cut"));
	private static final ResourceLocation OPEN = ClassesAddon.id("duelopen");
	/** A cut that has not landed by then went into the air. */
	private static final int PATIENCE = 6;

	private final DuelistTell tell = new DuelistTell();
	private float focus;
	/** Parries since they were last hit, and misses since the last parry. */
	private int streak, misses;
	private long tapped = -1000, until = -1, openUntil = -1, ready, lastParry = -1000, lastMiss = -1000;
	/** The blow that was just stopped: a slime presses on every tick, that is still the same one. */
	private int stoppedBy = -1;
	private long stoppedUntil = -1;
	private int attacker = -1;
	private long riposteUntil = -1;
	/** The last parry was a perfect one: its riposte needs no wind-up. */
	private boolean perfect;
	private long framed = -100000;
	/** The last attack, parry or change of weapon: Draw Cut counts from here. */
	private long acted;
	@Nullable
	private Item held;
	private int slot = -1;
	private boolean slowed;
	private String told = "";

	/** The cut on its way. */
	private Move cut = Move.NONE;
	private int cutAt = -1;
	private long cutFrom, cutUntil;

	@Override
	public List<String> moves() {
		return List.of(
				"Right click, just in time|Parry one hit. Too early = open|1",
				"Parry at the very last moment|Perfect: the riposte lands at once|1",
				"Click after a parry|Riposte|1",
				"Three parries in a row|Focus: the riposte staggers|1",
				"Parry an arrow|It flies back at the shooter|2",
				"Wait, then click an enemy|Draw Cut|3");
	}

	@Override
	protected void start() {
		acted = now();
	}

	@Override
	protected void stop() {
		slow(false);
		tell.clear();
		until = openUntil = riposteUntil = -1;
		perfect = false;
		cut = Move.NONE;
	}

	@Override
	protected float resource() {
		return Math.min(1, focus);
	}

	private boolean full() {
		return focus >= 0.99f;
	}

	private boolean armed() {
		return DuelistGear.sword(player.getMainHandItem());
	}

	private boolean able() {
		return armed() && MovesApi.impl.able(player) && MovesApi.impl.carried(player) == null && !player.isUsingItem();
	}

	/** What a packet needs is on the house, up to {@code most} ticks. */
	private int ping(int most) {
		return Mth.clamp(player.connection.latency() / 50, 0, Math.max(0, most));
	}

	/** Somebody who counts for feats: an enemy with a will of its own. */
	private boolean real(@Nullable Entity e) {
		return e instanceof Mob m && !m.isNoAi() && (m instanceof Enemy || m.getTarget() != null) && Aura.enemy(player, m);
	}

	private boolean inFront(@Nullable Vec3 from) {
		if (from == null) return false;
		Vec3 to = from.subtract(player.position()).multiply(1, 0, 1);
		return to.lengthSqr() < 1.0E-3 || to.normalize().dot(Vec3.directionFromRotation(0, player.getYRot())) > 0.2;
	}

	// ---- keys

	@Override
	protected void input(String action, CompoundTag data) {
		switch (action) {
			case "parry" -> tap();
			case "riposte" -> riposte(data.getInt("id"));
			case "draw" -> draw(data.getInt("id"));
			default -> {
			}
		}
	}

	private void tap() {
		long now = now();
		// a tick of mercy: the client counts its own ticks
		if (!able() || now < openUntil - 1 || now < ready || until >= now) return;
		acted = tapped = now;
		until = now + Math.max(1, AuraConfig.DUELIST_PARRY_TICKS) + ping(AuraConfig.DUELIST_PARRY_PING);
		MovesApi.impl.showMove(player, Move.SWORD_READY, null);
		sound(SoundEvents.PLAYER_ATTACK_NODAMAGE, 0.35f, 1.7f);
	}

	private boolean window() {
		return until >= now() && able();
	}

	/** Nothing came. In front of nobody it was only a flourish. */
	private void miss() {
		until = -1;
		long now = now();
		if (!threatened()) return;
		misses = now - lastMiss > 100 ? 1 : misses + 1;
		lastMiss = now;
		openUntil = now + Math.max(0, AuraConfig.DUELIST_OPEN_TICKS) + (long) Math.max(0, AuraConfig.DUELIST_OPEN_MORE) * Math.min(3, misses - 1);
		slow(true);
		MovesApi.impl.showMove(player, Move.PARRY_MISS, null);
		sound(SoundEvents.PLAYER_ATTACK_WEAK, 0.5f, 0.7f);
	}

	private boolean threatened() {
		for (LivingEntity e : player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(24, 12, 24), e -> e != player && e.isAlive())) {
			if (e instanceof Mob m ? m.getTarget() == player || m instanceof Enemy && m.distanceToSqr(player) < 100 : e instanceof Player && Aura.enemy(player, e)) return true;
		}
		return false;
	}

	private void slow(boolean on) {
		if (slowed == on) return;
		slowed = on;
		var speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed == null) return;
		if (on) speed.addOrUpdateTransientModifier(new AttributeModifier(OPEN, -Mth.clamp(AuraConfig.DUELIST_OPEN_SLOW, 0, 0.9f), AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		else speed.removeModifier(OPEN);
	}

	// ---- hits

	/** Blades, fists, claws. No explosions, no magic, no thorns, no beams, no aura abilities; arrows have their own way. */
	private boolean blow(DamageSource s) {
		return s.getDirectEntity() instanceof LivingEntity by && by == s.getEntity() && by != player
				&& !s.is(DamageTypeTags.BYPASSES_SHIELD) && !s.is(DamageTypeTags.BYPASSES_INVULNERABILITY) && !s.is(DamageTypeTags.IS_EXPLOSION)
				&& !s.is(DamageTypeTags.IS_PROJECTILE) && !s.is(DamageTypeTags.IS_FIRE) && !s.is(DamageTypeTags.IS_LIGHTNING) && !s.is(DamageTypeTags.WITCH_RESISTANT_TO)
				&& !Aura.isAbilityHit(player);
	}

	@Override
	protected void incoming(LivingIncomingDamageEvent event) {
		DamageSource s = event.getSource();
		Entity by = s.getDirectEntity();
		if (by != null && blow(s)) {
			if (by.getId() == stoppedBy && now() <= stoppedUntil) {
				event.setCanceled(true);
				return;
			}
			if (window() && inFront(s.getSourcePosition())) {
				event.setCanceled(true);
				stoppedBy = by.getId();
				stoppedUntil = now() + 9;
				parried(by, false);
				return;
			}
		}
		if (now() < openUntil && s.getEntity() != null && s.getEntity() != player) event.setAmount(event.getAmount() * Math.max(1, AuraConfig.DUELIST_OPEN_DAMAGE));
	}

	boolean parriesArrow(AbstractArrow a) {
		Vec3 v = a.getDeltaMovement();
		return level() >= 2 && window() && inFront(player.position().subtract(v.multiply(1, 0, 1).normalize()));
	}

	/** One hit was stopped, just now. */
	void parried(@Nullable Entity by, boolean arrow) {
		long now = now();
		perfect = now - tapped <= Math.max(0, AuraConfig.DUELIST_PERFECT_TICKS);
		until = openUntil = -1;
		slow(false);
		ready = now + Move.SWORD_PARRY.cooldown;
		acted = lastParry = now;
		misses = 0;
		boolean enemy = by != null && Aura.enemy(player, by);
		if (enemy) {
			streak++;
			focus = Math.min(1, focus + Math.max(0, AuraConfig.DUELIST_FOCUS_PARRY));
			attacker = by.getId();
			riposteUntil = now + Math.max(1, AuraConfig.DUELIST_RIPOSTE_TICKS) + ping(6);
			if (!arrow && by instanceof LivingEntity l) {
				MovesApi.impl.addBalance(l, player, AuraConfig.DUELIST_PARRY_BALANCE);
				// thrown back, the blade was there; it pushes both. No hop: through the air they would fly out of reach of the riposte
				if (l.isAlive() && !l.getType().is(Tags.EntityTypes.BOSSES)) MovesApi.impl.shove(l, away(l).scale(Mth.clamp(perfect ? AuraConfig.DUELIST_THROW_BACK_PERFECT : AuraConfig.DUELIST_THROW_BACK, 0, 2)).add(0, 0.05, 0));
				slide(away(l).reverse());
			}
		}
		MovesApi.impl.showMove(player, Move.SWORD_PARRY, by);
		ServerLevel level = player.serverLevel();
		Vec3 at = player.getEyePosition().add(player.getLookAngle().scale(0.9)).add(0, -0.2, 0);
		// higher with every parry in a row, a bell when Focus is full
		float up = 1 + 0.12f * Math.min(3, streak - 1);
		boolean frame = !arrow && enemy && Aura.boss(by) && frame(at);
		clash(by, at, up, arrow, frame);
		sound(SoundEvents.AMETHYST_BLOCK_CHIME, 0.7f, 1.2f * up);
		if (full()) sound(SoundEvents.NOTE_BLOCK_BELL.value(), 0.5f, 1.5f);
		Aura.particles(level, ParticleTypes.CRIT, at.x, at.y, at.z, perfect ? 26 : 16, 0.04, 0.04, 0.04, perfect ? 0.8 : 0.6);
		Aura.particles(level, ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, perfect ? 24 : 14, 0.05, 0.05, 0.05, perfect ? 0.8 : 0.55);
		Aura.particles(level, ParticleTypes.END_ROD, at.x, at.y, at.z, full() ? 8 : 3, 0.02, 0.02, 0.02, 0.09);
		if (real(by)) {
			feat("parry", 1);
			if (streak % 3 == 0) feat("streak", 1);
		}
		tellClient();
	}

	/** The blades meet: the clang, the ring and, for the duelist, the picture that stands still (client/classes/ClientDuelistClash). */
	private void clash(@Nullable Entity by, Vec3 at, float up, boolean arrow, boolean frame) {
		CompoundTag t = new CompoundTag();
		t.putInt("p", player.getId());
		t.putDouble("x", at.x);
		t.putDouble("y", at.y);
		t.putDouble("z", at.z);
		t.putFloat("up", up);
		t.putBoolean("perfect", perfect);
		t.putBoolean("frame", frame);
		Net.sendTracking(player, "duelclash", t);
		// their body jerks back and the duelist's blade stays in the clash for a blink
		if (!arrow && by instanceof LivingEntity) {
			CompoundTag h = new CompoundTag();
			h.putInt("id", by.getId());
			h.putInt("by", player.getId());
			h.putInt("m", Move.SWORD_PARRY.ordinal());
			Net.sendTracking(player, "hit", h);
		}
		// whoever has no Aura Points 6.5 hears the game's own
		for (ServerPlayer o : player.serverLevel().players()) {
			if (Net.has(o) || o.distanceToSqr(at) > 24 * 24) continue;
			o.playNotifySound(SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.35f, Mth.clamp(1.6f * up, 0.5f, 2));
			o.playNotifySound(SoundEvents.SHIELD_BLOCK, SoundSource.PLAYERS, 0.6f, Mth.clamp(1.4f * up, 0.5f, 2));
		}
	}

	/** An impact frame, rarely: it has to stay something special. */
	private boolean frame(Vec3 at) {
		long now = now();
		if (now - framed < 20L * Math.max(1, AuraConfig.DUELIST_FRAME_REST) || !Aura.frame(player, at, 0)) return false;
		framed = now;
		return true;
	}

	/** Half a step back from the clash, never over an edge or into water. */
	private void slide(Vec3 dir) {
		float far = Mth.clamp(AuraConfig.DUELIST_SLIDE, 0, 1);
		if (far <= 0 || !player.onGround() || player.isPassenger() || player.isInWater() || !DuelistGear.clear(player, dir, far * 3.5)) return;
		MovesApi.impl.shove(player, dir.scale(far));
	}

	/** Really hurt by somebody (after armour, not in the moment nobody can be hurt). */
	private void struck() {
		focus = 0;
		streak = 0;
	}

	@Override
	protected void outgoing(LivingEntity target, LivingIncomingDamageEvent event) {
		acted = now();
	}

	// ---- cuts

	@Nullable
	private LivingEntity target(int id, double range) {
		if (!(player.level().getEntity(id) instanceof LivingEntity e) || !Aura.enemy(player, e)) return null;
		// the client was here a moment ago
		double most = Math.max(1, range) + 1;
		return e.getBoundingBox().distanceToSqr(player.getEyePosition()) <= most * most && player.hasLineOfSight(e) && inFront(e.position()) ? e : null;
	}

	private void riposte(int id) {
		if (cut != Move.NONE || now() > riposteUntil + 2 || riposteUntil < 0 || !able()) return;
		LivingEntity e = target(id, AuraConfig.DUELIST_RIPOSTE_RANGE);
		if (e == null) return;
		riposteUntil = -1;
		begin(Move.RIPOSTE, e);
	}

	private boolean drawn(int mercy) {
		return level() >= 3 && now() - acted >= Math.max(1, AuraConfig.DUELIST_DRAW_TICKS) - mercy && until < 0 && now() >= openUntil && cut == Move.NONE && able();
	}

	private void draw(int id) {
		if (!drawn(2)) return;
		LivingEntity e = target(id, AuraConfig.DUELIST_DRAW_RANGE);
		if (e == null || !DuelistGear.foe(player, e) || !DuelistGear.clear(player, e)) return;
		begin(Move.DRAW_CUT, e);
	}

	private void begin(Move m, LivingEntity e) {
		long now = now();
		until = -1;
		acted = now;
		cut = m;
		cutAt = e.getId();
		// right out of a perfect parry there is nothing left to wait for
		cutFrom = now + (m == Move.RIPOSTE && perfect ? 0 : m.contact);
		perfect = false;
		cutUntil = cutFrom + PATIENCE;
		ready = now + 4;
		// players without the classes see at least a swing
		player.swing(InteractionHand.MAIN_HAND, false);
		MovesApi.impl.showMove(player, m, e);
		sound(SoundEvents.PLAYER_ATTACK_SWEEP, 0.45f, m == Move.RIPOSTE ? 1.5f : 1.15f);
		if (m == Move.DRAW_CUT) sound(SoundEvents.TRIDENT_RETURN, 0.35f, 1.8f);
		tellClient();
	}

	/** The dash takes a few ticks: it lands as soon as they are in reach, once. */
	private void cutting() {
		long now = now();
		if (cut == Move.NONE || now < cutFrom) return;
		Move m = cut;
		if (!able() || now > cutUntil || !(player.level().getEntity(cutAt) instanceof LivingEntity e) || !Aura.enemy(player, e)) {
			cut = Move.NONE;
			return;
		}
		double reach = player.getAttributeValue(Attributes.ENTITY_INTERACTION_RANGE) + 0.4;
		if (e.getBoundingBox().distanceToSqr(player.getEyePosition()) > reach * reach || !player.hasLineOfSight(e)) return;
		cut = Move.NONE;
		acted = now;
		boolean draws = m == Move.DRAW_CUT, heavy = !draws && full(), stagger = heavy && !e.getType().is(Tags.EntityTypes.BOSSES);
		// it is an attack with this sword: whoever may forbid or count one hears of it
		if (!CommonHooks.onPlayerAttackTarget(player, e)) return;
		float base = (float) player.getAttributeValue(Attributes.ATTACK_DAMAGE);
		base = EnchantmentHelper.modifyDamage(player.serverLevel(), player.getMainHandItem(), e, player.damageSources().playerAttack(player), base);
		boolean hit = MovesApi.impl.hit(player, e, MovesApi.Kind.CLASS, base * Math.max(0, draws ? AuraConfig.DUELIST_DRAW_DAMAGE : AuraConfig.DUELIST_RIPOSTE_DAMAGE),
				draws ? AuraConfig.DUELIST_DRAW_BALANCE : AuraConfig.DUELIST_RIPOSTE_BALANCE);
		// no full swing right on top of it
		player.resetAttackStrengthTicker();
		acted = now;
		if (stagger) focus = 0;
		if (!hit) return;
		if (stagger) MovesApi.impl.addBalance(e, player, 100);
		if (e.isAlive() && !e.getType().is(Tags.EntityTypes.BOSSES)) MovesApi.impl.shove(e, away(e).scale(draws ? 0.3 : 0.24).add(0, 0.08, 0));
		Vec3 c = e.position().add(0, e.getBbHeight() * 0.6, 0).lerp(player.getEyePosition(), 0.25);
		Aura.particles(player.serverLevel(), ParticleTypes.CRIT, c.x, c.y, c.z, stagger ? 24 : 12, 0.1, 0.15, 0.1, 0.5);
		if (draws) Aura.particles(player.serverLevel(), ParticleTypes.SWEEP_ATTACK, c.x, c.y, c.z, 1, 0, 0, 0, 0);
		if (stagger) Aura.particles(player.serverLevel(), ParticleTypes.END_ROD, c.x, c.y, c.z, 12, 0.05, 0.05, 0.05, 0.15);
		sound(SoundEvents.PLAYER_ATTACK_CRIT, 0.7f, draws ? 1.25f : 1.0f);
		sound(SoundEvents.TRIDENT_HIT, 0.4f, draws ? 1.7f : 1.4f);
		if (heavy) frame(c);
		// both stop for a blink, like the fists do it
		CompoundTag t = new CompoundTag();
		t.putInt("id", e.getId());
		t.putInt("by", player.getId());
		t.putInt("m", m.ordinal());
		Net.sendTracking(e, "hit", t);
	}

	private Vec3 away(LivingEntity e) {
		Vec3 d = e.position().subtract(player.position()).multiply(1, 0, 1);
		return d.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0, player.getYRot()) : d.normalize();
	}

	private void sound(SoundEvent s, float volume, float pitch) {
		player.level().playSound(null, player.getX(), player.getY() + 1.2, player.getZ(), s, SoundSource.PLAYERS, volume, Mth.clamp(pitch * (0.97f + player.getRandom().nextFloat() * 0.06f), 0.5f, 2));
	}

	// ---- every tick

	@Override
	protected void tick() {
		long now = now();
		Item item = player.getMainHandItem().getItem();
		int at = player.getInventory().selected;
		if (item != held || at != slot) {
			// another weapon: nothing carries over
			held = item;
			slot = at;
			acted = now;
			// putting the sword away does not take a bad tap back
			if (until >= 0) miss();
			riposteUntil = -1;
			cut = Move.NONE;
		}
		if (until >= 0 && !able()) until = -1;
		if (until >= 0 && now > until) miss();
		if (now >= openUntil) slow(false);
		if (now > riposteUntil + 2) riposteUntil = -1;
		cutting();
		if (focus > 0 && now - lastParry > 20L * Math.max(1, AuraConfig.DUELIST_FOCUS_SECONDS)) focus = Math.max(0, focus - 0.01f);
		tell.tick(player, armed() && Net.has(player), level() >= 2);
		tellClient();
	}

	/** What the own client has to know. Only when it changes. */
	private void tellClient() {
		long now = now();
		int open = (int) Math.max(0, openUntil - now), rip = (int) Math.max(0, riposteUntil - now);
		boolean draw = drawn(0);
		String s = openUntil + "|" + riposteUntil + "|" + attacker + "|" + draw + "|" + full();
		if (s.equals(told)) return;
		told = s;
		CompoundTag t = new CompoundTag();
		t.putInt("open", open);
		t.putInt("rip", rip);
		t.putInt("by", attacker);
		t.putBoolean("draw", draw);
		t.putInt("win", Math.max(1, AuraConfig.DUELIST_PARRY_TICKS));
		t.putFloat("rr", Math.max(1, AuraConfig.DUELIST_RIPOSTE_RANGE));
		t.putFloat("dr", Math.max(1, AuraConfig.DUELIST_DRAW_RANGE));
		Net.send(player, "duelme", t);
	}

	// ---- tests

	/** parry; riposte / draw [entity id, else whoever is nearest in front]; focus 0..1. */
	@Override
	protected void perform(String action) {
		String[] a = action.split(" ");
		switch (a[0]) {
			case "riposte", "draw" -> {
				CompoundTag t = new CompoundTag();
				t.putInt("id", a.length > 1 ? Integer.parseInt(a[1]) : nearest());
				input(a[0], t);
			}
			case "focus" -> focus = Mth.clamp(Float.parseFloat(a[1]), 0, 1);
			default -> super.perform(action);
		}
	}

	private int nearest() {
		LivingEntity best = null;
		for (LivingEntity e : player.level().getEntitiesOfClass(LivingEntity.class, new AABB(player.blockPosition()).inflate(12), e -> e != player && e.isAlive() && inFront(e.position()))) {
			if (best == null || e.distanceToSqr(player) < best.distanceToSqr(player)) best = e;
		}
		return best == null ? -1 : best.getId();
	}

	@Override
	protected String state() {
		long now = now();
		return String.format(Locale.ROOT, "focus %.2f, perfect %s, streak %d, misses %d, window %d, open %d, riposte %d, calm %d, draw %s, cut %s, slowed %s", focus, perfect, streak, misses, Math.max(0, until - now), Math.max(0, openUntil - now),
				Math.max(0, riposteUntil - now), now - acted, drawn(0), cut, slowed);
	}

	// for the bot test
	boolean parrying() {
		return until >= now();
	}

	boolean open() {
		return now() < openUntil;
	}

	long openFor() {
		return Math.max(0, openUntil - now());
	}

	boolean mayRiposte() {
		return riposteUntil >= now();
	}

	boolean drawReady() {
		return drawn(0);
	}

	boolean perfect() {
		return perfect;
	}

	/** For the test: when the last impact frame was asked for. */
	long framedAt() {
		return framed;
	}

	void unframe() {
		framed = -100000;
	}

	int streak() {
		return streak;
	}

	@EventBusSubscriber(modid = ClassesAddon.ID)
	static final class Events {
		private Events() {
		}

		@SubscribeEvent
		public static void onHurt(LivingDamageEvent.Post event) {
			if (!(event.getEntity() instanceof ServerPlayer p) || event.getSource().getEntity() == null || event.getSource().getEntity() == p) return;
			if (event.getNewDamage() <= 0 && event.getReduction(DamageContainer.Reduction.ABSORPTION) <= 0) return;
			Duelist k = Classes.kit(p, Duelist.class);
			if (k != null) k.struck();
		}

		@SubscribeEvent
		public static void onAttack(AttackEntityEvent event) {
			if (event.getEntity() instanceof ServerPlayer p && Classes.kit(p, Duelist.class) instanceof Duelist k) k.acted = k.now();
		}
	}
}
