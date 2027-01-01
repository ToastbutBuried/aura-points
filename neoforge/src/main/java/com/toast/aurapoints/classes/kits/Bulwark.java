package com.toast.aurapoints.classes.kits;

import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.classes.core.Aura;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.classes.core.MovesApi;
import com.toast.aurapoints.classes.core.Net;
import com.toast.aurapoints.classes.moves.Move;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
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
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * A shield tank: hits blocked just in time are stored as Grudge, a bash spends it; cover and a springboard for friends; a thrown
 * shield. The flight is {@link BulwarkFlight}, everything that happens to friends {@link BulwarkFriends}. The item itself is
 * never touched: vanilla's own cooldown keeps it from being raised while it is "out".
 */
final class Bulwark extends ClassKit {
	static final List<PlayerClass.Feat> FEATS = List.of(
			new PlayerClass.Feat("block", "Raise your shield just in time", 10, "Shield Throw"),
			new PlayerClass.Feat("cover", "Take a hit meant for a friend, or bash with a full bar", 5, "Springboard"));

	private static final ResourceLocation HEAVY = ClassesAddon.id("grudge");
	/** A bar this full counts as full: it starts to fade while you look for your chance. */
	static final float FULL = 0.9f;

	private float grudge;
	private long gained = -1000;
	private int slowed;

	// the shield: up since, down since, and until when a block still counts as just in time
	private boolean up;
	private long lowered = -1000, justUntil = -1;
	private InteractionHand held = InteractionHand.OFF_HAND;

	private long bashAt = -1, bashReady;
	private int bashTarget = -1;
	private boolean bashWide;

	private long finishAt = -1;
	@Nullable
	private LivingEntity finishTarget;

	private long throwAt = -1, throwReady;
	@Nullable
	private InteractionHand throwHand;
	private int throwSlot;
	@Nullable
	private Item throwItem;
	@Nullable
	BulwarkFlight flight;

	@Nullable
	LivingEntity ward;
	private long wardUntil, coverReady, wardTold;
	/** Where the last leap goes, for the tests (a bot has no client to fly it). */
	@Nullable
	Vec3 leapTo;

	@Override
	public List<String> moves() {
		return List.of(
				"Right click|Block. Just in time stores the hit|1",
				"Left click, blocking|Bash with what you stored|1",
				"The same, bar full|Wide bash, up to five enemies|1",
				"Click a staggered enemy|Finisher: shield slam|1",
				"Sprint, blocking|Leap in front of a friend|1",
				"Sneak + left click, blocking|Throw the shield|2",
				"Shield up|Friends who jump beside you fly|3");
	}

	// ---- the shield

	static boolean shield(ItemStack s) {
		return !s.isEmpty() && s.canPerformAction(ItemAbilities.SHIELD_BLOCK);
	}

	/** The shield is up, from the first tick on (vanilla only blocks after five). */
	static boolean raised(ServerPlayer p) {
		return p.isUsingItem() && shield(p.getUseItem());
	}

	/** Packets, hits and our own tick come in any order: whoever asks first notices that the shield went up or down. */
	private void look() {
		boolean is = raised(player);
		if (is && !up) {
			// flickering it up and down is no timing: it has to have been down for a moment
			long since = now() - player.getTicksUsingItem();
			justUntil = since - lowered > 8 ? since + window() : -1;
		} else if (!is && up) {
			lowered = now();
		}
		up = is;
		if (is) held = player.getUsedItemHand();
	}

	private int window() {
		return Math.max(0, AuraConfig.BULWARK_JUST_TICKS) + Math.min(3, player.connection.latency() / 50);
	}

	private boolean inFront(@Nullable Vec3 from) {
		if (from == null) return false;
		Vec3 to = from.subtract(player.position()).multiply(1, 0, 1);
		return to.lengthSqr() < 1.0E-3 || to.normalize().dot(Vec3.directionFromRotation(0, player.getYHeadRot())) > 0.1;
	}

	/** Would this hit be blocked just in time right now? */
	private boolean just(DamageSource source) {
		look();
		if (!up || now() > justUntil || source.is(DamageTypeTags.BYPASSES_SHIELD) || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return false;
		Entity direct = source.getDirectEntity();
		if (!(direct instanceof LivingEntity) && !(direct instanceof Projectile) || direct instanceof AbstractArrow a && a.getPierceLevel() > 0) return false;
		return inFront(source.getSourcePosition());
	}

	private boolean able() {
		return MovesApi.impl.able(player) && MovesApi.impl.carried(player) == null;
	}

	@Override
	protected void incoming(LivingIncomingDamageEvent event) {
		DamageSource source = event.getSource();
		if (!just(source)) return;
		event.setCanceled(true);
		// the next one may come straight away: a good guard flows on
		justUntil = now() + window();
		gain(AuraConfig.BULWARK_GRUDGE_JUST + Math.max(0, AuraConfig.BULWARK_GRUDGE_PER_DAMAGE) * Math.min(12, event.getAmount()));
		Entity by = source.getEntity();
		MovesApi.impl.showMove(player, Move.SHIELD_CATCH, by);
		Vec3 at = front();
		play(at, SoundEvents.SHIELD_BLOCK, 0.9f, 1.35f);
		play(at, SoundEvents.ANVIL_LAND, 0.22f, 1.9f);
		play(at, SoundEvents.AMETHYST_BLOCK_CHIME, 0.8f, 1.2f);
		ServerLevel level = player.serverLevel();
		Aura.particles(level, ParticleTypes.CRIT, at.x, at.y, at.z, 14, 0.1, 0.15, 0.1, 0.5);
		Aura.particles(level, ParticleTypes.ENCHANTED_HIT, at.x, at.y, at.z, 8, 0.1, 0.15, 0.1, 0.5);
		if (real(by)) feat("block", 1);
		if (source.getDirectEntity() instanceof LivingEntity l && l.distanceToSqr(player) < 36) {
			if (Aura.enemy(player, l)) {
				MovesApi.impl.addBalance(l, player, 0.3f);
				MovesApi.impl.shove(l, away(l).scale(0.38).add(0, 0.1, 0));
			}
			// an axe still beats a shield, however well timed: no damage, but the arm goes numb as in vanilla
			if (!source.is(DamageTypeTags.IS_PROJECTILE) && l.canDisableShield()) player.disableShield();
		}
		look();
	}

	/** Vanilla blocked something with the shield (from {@link BulwarkFriends}). */
	void blocked(boolean forFriend) {
		gain(forFriend ? AuraConfig.BULWARK_GRUDGE_COVER : AuraConfig.BULWARK_GRUDGE_BLOCK);
	}

	private void gain(float much) {
		grudge = Mth.clamp(grudge + Math.max(0, much), 0, 1);
		gained = now();
	}

	/** Grudge is heavy. */
	private void weigh() {
		int step = Math.round(grudge * 10);
		if (step == slowed) return;
		slowed = step;
		var speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed == null) return;
		if (step <= 0) speed.removeModifier(HEAVY);
		else speed.addOrUpdateTransientModifier(new AttributeModifier(HEAVY, -Mth.clamp(AuraConfig.BULWARK_GRUDGE_SLOW, 0, 0.9f) * step / 10, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
	}

	// ---- input

	@Override
	protected void input(String action, CompoundTag data) {
		switch (action) {
			// a staggered enemy first, whatever the client thought it was
			case "bash", "finish" -> {
				if (!tryFinish(MovesApi.impl.aimed(player))) bash(data.contains("id") ? data.getInt("id") : -1);
			}
			case "throw" -> {
				if (!toss()) Net.send(player, "bulno", new CompoundTag());
			}
			case "cover" -> cover(data.getInt("id"));
			default -> {
			}
		}
	}

	/** Dev: bash, finish, throw, cover[ name], grudge n. */
	@Override
	protected void perform(String action) {
		String[] a = action.split(" ");
		CompoundTag t = new CompoundTag();
		if (a[0].equals("grudge")) {
			grudge = 0;
			gain(a.length > 1 ? Float.parseFloat(a[1]) : 1);
			return;
		}
		if (a[0].equals("raise")) {
			player.startUsingItem(shield(player.getMainHandItem()) ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND);
			return;
		}
		if (a[0].equals("lower")) {
			player.stopUsingItem();
			return;
		}
		if (a.length > 1 && player.server.getPlayerList().getPlayerByName(a[1]) instanceof ServerPlayer o) t.putInt("id", o.getId());
		input(a[0], t);
	}

	/** Up, or let go so lately that the packets just crossed. */
	private boolean ready() {
		look();
		ItemStack s = player.getItemInHand(held);
		return (up || now() - lowered <= 3 && shield(s) && !player.getCooldowns().isOnCooldown(s.getItem())) && flight == null && throwAt < 0 && finishAt < 0 && able();
	}

	// ---- bash

	private void bash(int target) {
		if (!ready() || now() < bashReady - 2) return;
		bashWide = grudge >= FULL;
		Move move = bashWide ? Move.BASH_WIDE : Move.SHIELD_BASH;
		bashReady = now() + Math.max(move.cooldown, AuraConfig.BULWARK_BASH_REST_TICKS);
		bashAt = now() + move.contact;
		bashTarget = target;
		MovesApi.impl.showMove(player, move, null);
		player.swing(held, false);
		play(player.getEyePosition(), SoundEvents.PLAYER_ATTACK_SWEEP, bashWide ? 0.7f : 0.4f, bashWide ? 0.5f : 0.75f - 0.15f * grudge);
		if (bashWide) play(player.getEyePosition(), SoundEvents.ARMOR_EQUIP_NETHERITE.value(), 0.9f, 0.7f);
	}

	private void landBash() {
		if (!able() || flight != null) return;
		boolean wide = bashWide;
		Vec3 eye = player.getEyePosition(), look = player.getLookAngle();
		double reach = Math.max(1, wide ? AuraConfig.BULWARK_WIDE_REACH : AuraConfig.BULWARK_BASH_REACH), cos = Math.cos(Math.toRadians(Mth.clamp(wide ? AuraConfig.BULWARK_WIDE_DEGREES / 2 : AuraConfig.BULWARK_BASH_DEGREES, 5, 90)));
		List<LivingEntity> hit = new ArrayList<>();
		for (LivingEntity e : player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(reach + 1), e -> e != player && !(e instanceof ArmorStand))) {
			AABB box = e.getBoundingBox();
			if (box.distanceToSqr(eye) > reach * reach || !player.hasLineOfSight(e)) continue;
			Vec3 to = box.getCenter().subtract(eye), flat = to.multiply(1, 0, 1);
			boolean touching = flat.lengthSqr() < 0.6;
			if (!touching && flat.normalize().dot(look.multiply(1, 0, 1).normalize()) < cos) continue;
			// a friend standing in the way is not bashed, unless the click was for them
			if (e.getId() == bashTarget ? Aura.enemy(player, e) : foe(e)) hit.add(e);
		}
		if (hit.isEmpty()) return;
		// wide: the one in the middle takes it all, then the nearest ones, each a little less
		LivingEntity middle = wide ? middle(hit, eye, look) : null;
		if (wide) {
			hit.sort(Comparator.comparingDouble(e -> e == middle ? -1 : e.distanceToSqr(player)));
			hit = hit.subList(0, Math.min(hit.size(), Math.max(1, AuraConfig.BULWARK_WIDE_HITS)));
		}
		float power = grudge;
		boolean full = wide || power >= FULL, any = false, count = false;
		for (LivingEntity e : hit) {
			boolean real = real(e);
			float share = !wide || e == middle ? 1 : Mth.clamp(AuraConfig.BULWARK_WIDE_SIDE, 0, 1);
			if (!MovesApi.impl.hit(player, e, MovesApi.Kind.CLASS, share * (AuraConfig.BULWARK_BASH_DAMAGE + AuraConfig.BULWARK_BASH_DAMAGE_FULL * power), share * (AuraConfig.BULWARK_BASH_BALANCE + AuraConfig.BULWARK_BASH_BALANCE_FULL * power))) continue;
			any = true;
			count |= real;
			boolean boss = e.getType().is(Tags.EntityTypes.BOSSES);
			MovesApi.impl.shove(e, away(e).scale(share * (AuraConfig.BULWARK_BASH_PUSH + AuraConfig.BULWARK_BASH_PUSH_FULL * power) * (boss ? 0.3 : 1)).add(0, boss ? 0 : 0.14 + 0.2 * power, 0));
			if (power > 0.5f) MovesApi.impl.watch(e, player);
			if (full && e.isAlive() && !boss) {
				if (e.getTags().contains(MovesApi.TAG_UNBEATABLE)) MovesApi.impl.addBalance(e, player, 0.5f);
				else MovesApi.impl.stagger(e, Math.round(share * (e instanceof ServerPlayer ? AuraConfig.MOVES_STAGGER_PLAYER_TICKS : AuraConfig.MOVES_STAGGER_TICKS)));
			}
		}
		if (!any) return;
		grudge = 0;
		if (full && count) feat("cover", 1);
		Vec3 at = front().add(look.scale(0.7));
		play(at, SoundEvents.SHIELD_BLOCK, 0.7f, 0.95f - 0.3f * power);
		play(at, SoundEvents.PLAYER_ATTACK_KNOCKBACK, 0.5f, 0.9f - 0.2f * power);
		if (power > 0.4f) play(at, SoundEvents.MACE_SMASH_GROUND, 0.3f + 0.4f * power, 1.1f);
		Aura.particles(player.serverLevel(), ParticleTypes.CRIT, at.x, at.y, at.z, 6 + (int) (14 * power), 0.2, 0.2, 0.2, 0.3 + 0.3 * power);
		if (full) Aura.particles(player.serverLevel(), ParticleTypes.GUST, at.x, at.y, at.z, 1, 0, 0, 0, 0);
		if (wide) {
			play(at, SoundEvents.MACE_SMASH_GROUND_HEAVY, 0.5f, 0.85f);
			play(at, SoundEvents.ANVIL_LAND, 0.25f, 0.7f);
			// the arc it went, far enough out not to cover the own view
			for (int turn = -36; turn <= 36; turn += 36) {
				Vec3 c = player.position().add(Vec3.directionFromRotation(0, player.getYRot() + turn).scale(3)).add(0, 1, 0);
				Aura.particles(player.serverLevel(), ParticleTypes.SWEEP_ATTACK, c.x, c.y, c.z, 1, 0, 0, 0, 0);
			}
		}
		jolt(power, false);
	}

	/** Who the wide bash is for: the one that was clicked, else the one nearest to the crosshair. */
	private LivingEntity middle(List<LivingEntity> hit, Vec3 eye, Vec3 look) {
		return hit.stream().max(Comparator.comparingDouble(e -> e.getId() == bashTarget ? 2 : e.getBoundingBox().getCenter().subtract(eye).normalize().dot(look))).orElseThrow();
	}

	/** It hit something: the own view feels it. */
	private void jolt(float power, boolean down) {
		CompoundTag t = new CompoundTag();
		t.putFloat("p", power);
		t.putBoolean("down", down);
		Net.send(player, "bulbash", t);
	}

	// ---- finisher

	/** The hand with a shield that could be swung: not one in the air, nor one an axe just made useless. */
	@Nullable
	private InteractionHand armed() {
		if (flight != null || throwAt >= 0) return null;
		if (raised(player)) return player.getUsedItemHand();
		for (InteractionHand h : InteractionHand.values()) {
			ItemStack s = player.getItemInHand(h);
			if (shield(s) && !player.getCooldowns().isOnCooldown(s.getItem())) return h;
		}
		return null;
	}

	@Override
	protected boolean canFinish(LivingEntity e) {
		return finishAt < 0 && bashAt < 0 && armed() != null;
	}

	@Override
	protected void finish(LivingEntity e) {
		finishAt = now() + Move.FINISH_SHIELD.contact;
		finishTarget = e;
		bashReady = Math.max(bashReady, now() + Move.FINISH_SHIELD.cooldown);
		MovesApi.impl.showMove(player, Move.FINISH_SHIELD, e);
		player.swing(armed(), false);
		play(player.getEyePosition(), SoundEvents.PLAYER_ATTACK_SWEEP, 0.6f, 0.55f);
		play(player.getEyePosition(), SoundEvents.ARMOR_EQUIP_IRON.value(), 0.8f, 0.7f);
	}

	private void landFinish() {
		LivingEntity e = finishTarget;
		finishTarget = null;
		if (e == null || !able() || armed() == null || !finisherHit(e)) return;
		Vec3 at = e.position(), c = e.getBoundingBox().getCenter();
		MovesApi.impl.shove(e, away(e).scale(0.15));
		// whoever stands right beside it is pushed aside, no more
		double range = Mth.clamp(AuraConfig.BULWARK_FINISH_NUDGE_RANGE, 0, 6);
		for (LivingEntity o : player.level().getEntitiesOfClass(LivingEntity.class, e.getBoundingBox().inflate(range), o -> o != e && foe(o) && e.distanceToSqr(o) <= range * range && e.hasLineOfSight(o))) {
			Vec3 d = o.position().subtract(at).multiply(1, 0, 1);
			d = d.lengthSqr() < 1.0E-4 ? away(o) : d.normalize();
			boolean boss = Aura.boss(o);
			MovesApi.impl.shove(o, d.scale(AuraConfig.BULWARK_FINISH_NUDGE * (boss ? 0.3 : 1)).add(0, boss ? 0 : 0.08, 0));
		}
		play(c, SoundEvents.SHIELD_BLOCK, 0.9f, 0.55f);
		play(c, SoundEvents.MACE_SMASH_GROUND, 0.7f, 0.8f);
		play(c, SoundEvents.ANVIL_LAND, 0.25f, 0.8f);
		Aura.particles(player.serverLevel(), ParticleTypes.POOF, at.x, at.y + 0.1, at.z, 10, 0.35, 0.03, 0.35, 0.06);
		jolt(1, true);
	}

	// ---- throw

	private boolean toss() {
		if (level() < 2 || !ready() || now() < throwReady - 2 || bashAt >= 0) return false;
		throwHand = held;
		ItemStack s = player.getItemInHand(throwHand);
		if (!shield(s)) return false;
		throwItem = s.getItem();
		throwSlot = player.getInventory().selected;
		// what the client already shows needs a while to get here: the shield leaves the hand that much sooner
		throwAt = now() + Math.max(1, Move.SHIELD_THROW.contact - player.connection.latency() / 50);
		player.stopUsingItem();
		player.getCooldowns().addCooldown(throwItem, BulwarkFlight.LONGEST + 20);
		look();
		MovesApi.impl.showMove(player, Move.SHIELD_THROW, null);
		player.swing(throwHand, false);
		play(player.getEyePosition(), SoundEvents.PLAYER_ATTACK_SWEEP, 0.5f, 0.6f);
		return true;
	}

	/** Is the shield still where it was thrown from? If it is moved, swapped or dropped, the one in the air is gone. */
	boolean stillThere() {
		return throwHand != null && throwItem != null && player.getItemInHand(throwHand).is(throwItem) && (throwHand == InteractionHand.OFF_HAND || player.getInventory().selected == throwSlot);
	}

	private void release() {
		if (!able() || !stillThere()) {
			land(false);
			return;
		}
		play(player.getEyePosition(), SoundEvents.TRIDENT_THROW.value(), 0.6f, 0.8f);
		flight = new BulwarkFlight(this, player, throwHand);
	}

	/** The flight is over: caught, or gone because the item was moved. */
	void land(boolean caught) {
		flight = null;
		throwAt = -1;
		if (throwItem != null) {
			player.getCooldowns().removeCooldown(throwItem);
			if (!caught) player.getCooldowns().addCooldown(throwItem, 20);
		}
		throwItem = null;
		throwHand = null;
		throwReady = now() + Math.max(0, AuraConfig.BULWARK_THROW_REST_TICKS);
		if (caught) {
			MovesApi.impl.showMove(player, Move.SHIELD_CATCH, null);
			play(player.getEyePosition(), SoundEvents.ARMOR_EQUIP_IRON.value(), 0.9f, 0.9f);
			play(player.getEyePosition(), SoundEvents.SHIELD_BLOCK, 0.3f, 1.5f);
		}
		tellMe();
	}

	// ---- cover

	private boolean friend(LivingEntity e) {
		return e instanceof ServerPlayer && e != player && !((ServerPlayer) e).isSpectator() && Aura.friendly(player, e);
	}

	private void cover(int id) {
		if (!ready() || now() < coverReady - 2 || !(player.level().getEntity(id) instanceof LivingEntity f) || !f.isAlive() || !friend(f)) return;
		// a little more than the client allows itself: both have moved since
		double range = Math.max(1, AuraConfig.BULWARK_COVER_RANGE) + 1.5;
		Vec3 to = f.getBoundingBox().getCenter().subtract(player.getEyePosition());
		if (to.lengthSqr() > range * range || to.normalize().dot(player.getLookAngle()) < 0.75 && to.lengthSqr() > 4 || !player.hasLineOfSight(f)) return;
		LivingEntity threat = threat(f);
		Vec3 out = (threat != null ? threat.position().subtract(f.position()) : f.position().subtract(player.position())).multiply(1, 0, 1);
		out = out.lengthSqr() < 0.01 ? Vec3.directionFromRotation(0, player.getYRot()) : out.normalize();
		double room = threat == null ? 9 : Math.sqrt(threat.position().subtract(f.position()).horizontalDistanceSqr());
		Vec3 spot = spot(f, out, Mth.clamp(room - 1, 0.9, 1.5));
		if (spot == null) {
			player.displayClientMessage(net.minecraft.network.chat.Component.literal("No room in front of them"), true);
			return;
		}
		uncover();
		double way = spot.distanceTo(player.position());
		int ticks = 4 + (int) Math.ceil(way / 1.5);
		ward = f;
		leapTo = spot;
		wardUntil = now() + ticks + Math.max(1, AuraConfig.BULWARK_COVER_TICKS);
		coverReady = wardUntil + Math.max(0, AuraConfig.BULWARK_COVER_REST_TICKS);
		CompoundTag t = new CompoundTag();
		t.putDouble("x", spot.x);
		t.putDouble("y", spot.y);
		t.putDouble("z", spot.z);
		t.putInt("n", ticks);
		// they look where the danger is; without one they keep looking where they look
		if (threat != null) t.putFloat("yaw", (float) (Mth.atan2(-out.x, out.z) * Mth.RAD_TO_DEG));
		Net.send(player, "bulleap", t);
		tellMe();
		showCover(ticks + Math.max(1, AuraConfig.BULWARK_COVER_TICKS));
		MovesApi.impl.showMove(player, Move.COVER_LEAP, f);
		play(player.position(), SoundEvents.BREEZE_JUMP, 0.35f, 1.1f);
		play(player.position(), SoundEvents.ARMOR_EQUIP_IRON.value(), 0.8f, 0.8f);
		if (f instanceof ServerPlayer o) o.playNotifySound(SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.PLAYERS, 0.5f, 1.2f);
	}

	/** The shield everybody sees in front of the friend (0 = gone), and the line the friend reads, who needs neither the class nor the mod. */
	private void showCover(int ticks) {
		if (ward == null) return;
		CompoundTag t = new CompoundTag();
		t.putInt("by", player.getId());
		t.putInt("id", ward.getId());
		t.putInt("n", ticks);
		Net.sendTracking(player, "bulcov", t);
		wardTold = now();
		if (ticks > 0 && ward instanceof ServerPlayer o) BulwarkFriends.tell(o);
	}

	private void uncover() {
		if (ward == null) return;
		LivingEntity was = ward;
		showCover(0);
		ward = null;
		if (was instanceof ServerPlayer o) BulwarkFriends.tell(o);
	}

	/** Whom the friend has to fear: who just hit them, who is after them, else the nearest monster. */
	@Nullable
	private LivingEntity threat(LivingEntity f) {
		LivingEntity by = f.getLastHurtByMob();
		if (by != null && by != player && by.isAlive() && f.tickCount - f.getLastHurtByMobTimestamp() < 100 && by.distanceToSqr(f) < 20 * 20 && Aura.enemy(player, by)) return by;
		return f.level().getEntitiesOfClass(Mob.class, f.getBoundingBox().inflate(12, 5, 12), m -> m.isAlive() && (m.getTarget() == f || m instanceof Enemy) && Aura.enemy(player, m) && m.hasLineOfSight(f))
				.stream().min(Comparator.comparingDouble(m -> m.distanceToSqr(f) + (m.getTarget() == f ? 0 : 400))).orElse(null);
	}

	/** Room to stand in front of the friend, with a floor under it and a free way there. */
	@Nullable
	private Vec3 spot(LivingEntity f, Vec3 out, double far) {
		var size = player.getDimensions(net.minecraft.world.entity.Pose.STANDING);
		for (int turn : new int[]{0, 30, -30, 60, -60}) {
			Vec3 at = f.position().add(out.yRot(turn * Mth.DEG_TO_RAD).scale(far));
			for (double up : new double[]{0, 0.5, 1, -0.5, -1, -2}) {
				Vec3 s = at.add(0, up, 0);
				AABB box = size.makeBoundingBox(s);
				if (!player.level().noBlockCollision(player, box.deflate(0.01)) || player.level().noBlockCollision(player, box.deflate(0.01).move(0, -0.55, 0))) continue;
				Vec3 eye = s.add(0, 1.2, 0);
				if (player.level().clip(new ClipContext(player.getEyePosition(), eye, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)).getType() != HitResult.Type.MISS) continue;
				return s;
			}
		}
		return null;
	}

	/** May this hit on the friend go to the shield? Only from the side the Bulwark faces, only what a shield can block. */
	boolean covers(LivingEntity e, DamageSource source) {
		if (e != ward || now() > wardUntil || source.getEntity() == player || source.getEntity() == e || source.is(DamageTypeTags.BYPASSES_SHIELD) || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return false;
		if (!player.isAlive() || player.level() != e.level() || player.distanceToSqr(e) > 25) return false;
		return just(source) || player.isDamageSourceBlocked(source);
	}

	/** The hit goes on to us, by the normal way: shield wear, the axe, just in time, everything counts. */
	void take(LivingEntity friend, DamageSource source, float amount) {
		if (real(source.getEntity())) feat("cover", 1);
		Vec3 a = friend.getBoundingBox().getCenter(), b = front();
		for (int i = 0; i < 5; i++) {
			Vec3 c = a.lerp(b, i / 4.0);
			Aura.particles(player.serverLevel(), ParticleTypes.ENCHANTED_HIT, c.x, c.y, c.z, 1, 0.03, 0.03, 0.03, 0);
		}
		// it rings on the shield they see
		CompoundTag t = new CompoundTag();
		t.putInt("by", player.getId());
		Net.sendTracking(player, "bulclang", t);
		Vec3 c = a.add(Vec3.directionFromRotation(0, player.getYHeadRot()).scale(0.7));
		play(c, SoundEvents.SHIELD_BLOCK, 0.8f, 1.25f);
		play(c, SoundEvents.ANVIL_LAND, 0.2f, 1.7f);
		Aura.particles(player.serverLevel(), ParticleTypes.CRIT, c.x, c.y, c.z, 8, 0.15, 0.25, 0.15, 0.35);
		// the friend's hit already has the difficulty in it, ours would get it once more
		player.hurt(source, source.scalesWithDifficulty() && player.level().getDifficulty() == net.minecraft.world.Difficulty.HARD ? amount / 1.5f : amount);
	}

	// ---- springboard

	/** A friend jumped, or came down on us: up they go. */
	boolean spring(ServerPlayer o) {
		if (level() < 3 || o == player || !raised(player) || !player.onGround() || !able() || !MovesApi.impl.able(o) || !friend(o)) return false;
		if (o.isShiftKeyDown() || o.getAbilities().flying || o.isInWater() || !BulwarkFriends.mayFly(o)) return false;
		Vec3 d = o.position().subtract(player.position());
		if (d.horizontalDistanceSqr() > 1.8 * 1.8 || d.y < -1.1 || d.y > 2.2 || !player.hasLineOfSight(o)) return false;
		Vec3 ahead = Vec3.directionFromRotation(0, o.getYRot()).scale(AuraConfig.BULWARK_SPRING_AHEAD);
		// a plain motion packet: the friend's own client flies them, with or without the classes
		Vec3 v = new Vec3(ahead.x, Math.max(0.42, AuraConfig.BULWARK_SPRING_UP), ahead.z);
		o.setDeltaMovement(v);
		o.hasImpulse = true;
		o.connection.send(new ClientboundSetEntityMotionPacket(o.getId(), v));
		o.hurtMarked = false;
		o.resetFallDistance();
		BulwarkFriends.flung(o);
		Net.send(o, "bulup", new CompoundTag());
		MovesApi.impl.showMove(player, Move.SPRING, o);
		play(o.position(), SoundEvents.WIND_CHARGE_BURST.value(), 0.5f, 1.2f);
		play(o.position(), SoundEvents.SHIELD_BLOCK, 0.5f, 0.6f);
		Aura.particles(player.serverLevel(), ParticleTypes.GUST, o.getX(), o.getY() + 0.3, o.getZ(), 1, 0, 0, 0, 0);
		Aura.particles(player.serverLevel(), ParticleTypes.POOF, o.getX(), o.getY() + 0.1, o.getZ(), 8, 0.3, 0.05, 0.3, 0.06);
		return true;
	}

	// ---- who is who

	/** An enemy that may be hit without being aimed at: monsters, whoever is after us, a player only when they hit us first. */
	boolean foe(LivingEntity e) {
		if (e == player || e instanceof ArmorStand || !Aura.enemy(player, e)) return false;
		if (e instanceof ServerPlayer) return player.getLastHurtByMob() == e && player.tickCount - player.getLastHurtByMobTimestamp() < 200;
		return e instanceof Enemy || e instanceof Mob m && m.getTarget() != null && (m.getTarget() == player || Aura.friendly(player, m.getTarget()));
	}

	/** Counts for feats: a real monster, no player. */
	private boolean real(@Nullable Entity e) {
		return e instanceof Mob m && (m instanceof Enemy || m.getTarget() != null) && !m.isNoAi() && Aura.enemy(player, m);
	}

	private Vec3 away(LivingEntity e) {
		Vec3 d = e.position().subtract(player.position()).multiply(1, 0, 1);
		return d.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0, player.getYRot()) : d.normalize();
	}

	/** Where the raised shield is. */
	private Vec3 front() {
		return player.getEyePosition().add(player.getLookAngle().scale(0.8)).add(0, -0.3, 0);
	}

	void play(Vec3 at, SoundEvent s, float volume, float pitch) {
		player.level().playSound(null, at.x, at.y, at.z, s, SoundSource.PLAYERS, volume, pitch * (0.96f + player.getRandom().nextFloat() * 0.08f));
	}

	// ---- every tick, and the end

	/** The own client: rests in ticks, for the hint line. */
	private void tellMe() {
		CompoundTag t = new CompoundTag();
		t.putInt("throw", (int) Math.max(0, throwReady - now()));
		t.putInt("cover", (int) Math.max(0, coverReady - now()));
		t.putInt("ward", ward == null ? -1 : ward.getId());
		t.putFloat("range", AuraConfig.BULWARK_COVER_RANGE);
		t.putInt("bash", Math.max(Move.SHIELD_BASH.cooldown, AuraConfig.BULWARK_BASH_REST_TICKS));
		t.putFloat("reach", AuraConfig.BULWARK_BASH_REACH);
		t.putFloat("wide", AuraConfig.BULWARK_WIDE_REACH);
		t.putFloat("far", AuraConfig.BULWARK_THROW_RANGE);
		Net.send(player, "bulme", t);
	}

	@Override
	protected void start() {
		BulwarkFriends.ALL.add(this);
		tellMe();
	}

	@Override
	protected void stop() {
		uncover();
		BulwarkFriends.ALL.remove(this);
		if (flight != null) flight.over();
		if (throwItem != null) player.getCooldowns().removeCooldown(throwItem);
		flight = null;
		throwItem = null;
		throwAt = bashAt = finishAt = -1;
		finishTarget = null;
		grudge = 0;
		weigh();
	}

	@Override
	protected void tick() {
		look();
		long now = now();
		if (grudge > 0 && now - gained > AuraConfig.BULWARK_GRUDGE_KEEP_TICKS) grudge = Math.max(0, grudge - Math.max(0.001f, AuraConfig.BULWARK_GRUDGE_FADE) / 20);
		weigh();
		if (bashAt >= 0 && now >= bashAt) {
			bashAt = -1;
			landBash();
		}
		if (finishAt >= 0 && now >= finishAt) {
			finishAt = -1;
			landFinish();
		}
		if (flight != null) flight.tick();
		else if (throwAt >= 0 && now >= throwAt) {
			throwAt = -1;
			release();
		}
		// the shield went down for longer than a blink, or they walked off: no more cover
		if (ward != null && (now > wardUntil || !ward.isAlive() || ward.isRemoved() || ward.level() != player.level() || !up && now - lowered > 10)) {
			uncover();
			tellMe();
		} else if (ward instanceof ServerPlayer o && now - wardTold >= 40 && wardUntil - now > 10) {
			// a longer cover than the line stays by itself
			wardTold = now;
			BulwarkFriends.tell(o);
		}
		if (up && level() >= 3 && player.onGround()) {
			for (ServerPlayer o : List.copyOf(player.serverLevel().players())) {
				double dy = o.getY() - player.getY();
				if (o != player && !o.onGround() && dy > 0.9 && dy < 2.2 && o.fallDistance > 0.2f && o.position().subtract(player.position()).horizontalDistanceSqr() < 0.8 && spring(o)) break;
			}
		}
	}

	@Override
	protected float resource() {
		return grudge;
	}

	@Override
	protected String state() {
		return String.format(Locale.ROOT, "up %s, just %d, out %s, ward %s, slowed %d", raised(player), justUntil - now(), flight != null || throwAt >= 0, ward == null ? "none" : ward.getScoreboardName(), slowed);
	}
}
