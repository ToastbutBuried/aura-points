package com.toast.aurapoints.arena;

import com.toast.aurapoints.ability.AuraFx;
import com.toast.aurapoints.ability.AuraSounds;
import com.toast.aurapoints.config.AuraConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;

import java.util.ArrayList;
import java.util.List;

/**
 * The Reaper (wave 20): glides after you, slams, melts away and comes out of the ground behind someone. Its big move:
 * it points the scythe at one player and five seconds later it stands behind them and slashes. The others can break the
 * mark by hitting the Reaper hard enough (it staggers); alone you step out of the circle in time. Second round on: two
 * marks at once. The look is geo/Reaper's, which stays a puppet for datapacks.
 */
public final class ReaperBoss extends WaveBoss {

	enum Mode {ENTER, IDLE, SLAM, MARK, HUNT, VANISH, SLASH, STAGGER, HIT}

	Mode mode = Mode.ENTER;
	private int m;
	/** Who carries the mark, and for how many ticks already. */
	final List<ServerPlayer> marked = new ArrayList<>();
	int markTicks;
	/** Damage the others have done to it since, and what it takes to break the mark (0 = can't be broken: alone). */
	float broken, need;
	/** Where the next slash lands, and whether it is the mark's. */
	private Vec3 spot;
	private boolean deadly;
	private final List<ServerPlayer> next = new ArrayList<>();
	private int ambushes, count, flinch;
	/** For the dev test. */
	int marks, breaks, slashes;

	public ReaperBoss(EntityType<? extends ReaperBoss> type, Level level) {
		super(type, level, "wave_reaper");
	}

	private void go(Mode to, String clip) {
		mode = to;
		m = 0;
		play(clip);
	}

	private void idle(int rest) {
		go(Mode.IDLE, "idle");
		wait = rest;
	}

	@Override
	boolean busy() {
		return mode != Mode.IDLE && mode != Mode.STAGGER;
	}

	@Override
	boolean open() {
		return mode == Mode.STAGGER;
	}

	@Override
	boolean untouchable() {
		return mode == Mode.ENTER;
	}

	@Override
	void think() {
		m++;
		if (flinch > 0) flinch--;
		marked.removeIf(p -> !fighters.contains(p));
		switch (mode) {
			case ENTER -> {
				if (m == 1) play("entrance");
				stay();
				ServerPlayer p = nearest();
				if (p != null) face(p.position(), 6);
				if (t == 4) sound(AuraSounds.WARDEN_EMERGE.value(), 1.2f, 1.3f);
				if (strike(0)) {
					sound(AuraSounds.BELL_BLOCK.value(), 1.8f, 0.5f);
					sound(AuraSounds.WITHER_SPAWN.value(), 0.5f, 0.6f);
					shake(position(), 70);
					dust(position(), 0.8, 40);
				}
				if (done()) idle(25);
			}
			case IDLE -> idling();
			case SLAM -> {
				stay();
				Vec3 at = blade();
				if (t < 9) {
					ServerPlayer p = nearest();
					if (p != null) face(p.position(), 10);
				}
				if (t >= 0 && t < 17 && t % 2 == 0) mark(at, AuraConfig.WAVES_REAPER_SLAM_RADIUS, t / 17.0);
				if (strike(0)) {
					smite(at, AuraConfig.WAVES_REAPER_SLAM_RADIUS, -1, AuraConfig.WAVES_REAPER_SLAM_DAMAGE, 0.6, 0.4);
					dust(at, 0.9, 50);
					AuraFx.burst(arena(), at.x, at.y + 0.4, at.z, AuraFx.dust(tint(), 1.8f), 24, 0.8, 0);
					shake(at, 65);
					sound(AuraSounds.MACE_SMASH_GROUND.value(), 1.5f, 0.7f);
					sound(AuraSounds.TRIDENT_THROW.value(), 1.2f, 0.5f);
				}
				if (done()) idle(28);
			}
			case MARK -> {
				stay();
				ServerPlayer p = next.isEmpty() ? null : next.get(0);
				if (p != null) face(p.position(), 14);
				if (strike(0)) {
					for (ServerPlayer q : next) if (fighters.contains(q)) tell(q);
					next.clear();
				}
				if (!marked.isEmpty()) countdown(); // the five seconds start with the mark, not with its next move
				if (!done()) return;
				if (marked.isEmpty()) idle(20);
				else go(Mode.HUNT, "idle");
			}
			case HUNT -> hunting();
			case VANISH -> {
				stay();
				if (t % 2 == 0) AuraFx.burst(arena(), getX(), getY() + 1, getZ(), ParticleTypes.LARGE_SMOKE, 5, 0.4, 0.02);
				if (done()) appear();
			}
			case SLASH -> slashing();
			case STAGGER -> {
				stay();
				stars();
				if (done()) idle(20);
			}
			case HIT -> {
				stay();
				if (done()) idle(Math.max(8, wait));
			}
		}
	}

	/** Where the scythe comes down: 37.5 px in front of it. */
	private Vec3 blade() {
		return position().add(ahead().scale(2.34 * getScale()));
	}

	private void idling() {
		ServerPlayer p = nearest();
		if (p == null) {
			stay();
			loop("idle");
			return;
		}
		double d = distanceTo(p), reach = 2.34 * getScale();
		if (d > reach) walk(p.position(), getHealth() < getMaxHealth() * 0.5f ? 1.15 : 0.95);
		else {
			getNavigation().stop();
			loop("idle");
			face(p.position(), 9);
		}
		mist();
		if (--wait > 0 || fight == null || !fight.may(this)) return;
		count++;
		if (count % 4 == 2) {
			next.clear();
			List<ServerPlayer> all = new ArrayList<>(fighters);
			java.util.Collections.shuffle(all, new java.util.Random(random.nextLong()));
			for (int i = 0; i < Math.min(all.size(), fight.round > 0 ? 2 : 1); i++) next.add(all.get(i));
			go(Mode.MARK, "mark");
			sound(AuraSounds.WITHER_SHOOT.value(), 0.8f, 0.5f);
			sound(AuraSounds.WARDEN_SONIC_CHARGE.value(), 1.2f, 0.7f);
			return;
		}
		if (d < reach + 1.5) {
			go(Mode.SLAM, "slam");
			return;
		}
		ambushes = getHealth() < getMaxHealth() * 0.5f ? 2 : 1;
		ambush(anyone(), false);
	}

	// ---------------------------------------------------------------
	// The mark
	// ---------------------------------------------------------------

	private void tell(ServerPlayer p) {
		marked.add(p);
		marks++;
		markTicks = 0;
		broken = 0;
		need = fighters.size() < 2 ? 0 : (float) (getMaxHealth() * AuraConfig.WAVES_REAPER_BREAK);
		ArenaFx.title(p, Component.literal("MARKED").withStyle(ChatFormatting.DARK_PURPLE, ChatFormatting.BOLD),
				Component.literal(fighters.size() < 2 ? "Step out of the circle in time" : "Friends can break it: hit the Reaper!").withStyle(ChatFormatting.GRAY));
		AuraFx.sound(arena(), p, AuraSounds.BELL_BLOCK.value(), 1.4f, 0.6f);
		AuraFx.line(arena(), AuraFx.chest(this).add(0, 0.5, 0), AuraFx.chest(p), AuraFx.dust(tint(), 1.4f), 30);
	}

	/** Ticks from the mark to the slash: vanishing, coming up and swinging are part of it. */
	private static int markTotal() {
		return Math.max(60, (int) (AuraConfig.WAVES_REAPER_MARK_SECONDS * 20));
	}

	/** The ring round whoever is marked closes, their heart beats faster. */
	private void countdown() {
		markTicks++;
		int total = markTotal();
		for (ServerPlayer q : marked) {
			if (markTicks % 2 == 0) {
				double f = markTicks / (double) total;
				AuraFx.ring(arena(), q.getX(), q.getY() + 0.12, q.getZ(), 1.2 + 1.8 * (1 - f), AuraFx.dust(f < 0.7 ? tint() : 0xFF2030, 1.4f), 18);
			}
			int beat = markTicks < total / 2 ? 20 : 10;
			if (markTicks % beat == 0) AuraFx.sound(arena(), q, AuraSounds.WARDEN_HEARTBEAT.value(), 1.6f, markTicks < total / 2 ? 0.9f : 1.2f);
		}
	}

	private void hunting() {
		if (marked.isEmpty()) {
			idle(20);
			return;
		}
		countdown();
		ServerPlayer p = marked.get(0);
		// keeps away from the others while it waits
		ServerPlayer n = nearest();
		if (n != null && distanceTo(n) < 6) walk(ground(WaveMobs.awayFrom(position(), n.position(), 5)), 0.8);
		else {
			getNavigation().stop();
			loop("idle");
			face(p.position(), 8);
		}
		mist();
		if (need > 0 && broken >= need) {
			shatter();
			return;
		}
		if (markTicks < markTotal() - 12 - 22 - 2 * BLEND) return;
		ambushes = marked.size();
		ServerPlayer first = marked.remove(0);
		ambush(first, true);
	}

	private void shatter() {
		breaks++;
		for (ServerPlayer p : marked) {
			AuraFx.sound(arena(), p, AuraSounds.AMETHYST_CLUSTER_BREAK.value(), 1.6f, 0.8f);
			ArenaFx.title(p, Component.empty(), Component.literal("The mark is broken!").withStyle(ChatFormatting.GREEN));
		}
		marked.clear();
		go(Mode.STAGGER, "stagger");
		sound(AuraSounds.GLASS_BREAK.value(), 1.8f, 0.5f);
		sound(AuraSounds.WITHER_SKELETON_HURT.value(), 1.6f, 0.5f);
		shake(position(), 60);
		AuraFx.burst(arena(), getX(), getY() + 1.8, getZ(), AuraFx.dust(tint(), 2f), 50, 0.9, 0);
	}

	/** From WaveBosses: damage it took. The marked one's own doesn't count. */
	void felt(ServerPlayer by, float damage) {
		if (mode == Mode.HUNT && !marked.contains(by)) broken += damage;
		if (mode == Mode.IDLE && flinch == 0 && damage > getMaxHealth() * 0.05f && wait > 6) {
			flinch = 100;
			int w = wait;
			go(Mode.HIT, "hit");
			wait = w;
		}
	}

	// ---------------------------------------------------------------
	// Out of the ground behind you
	// ---------------------------------------------------------------

	private ServerPlayer prey;

	private void ambush(ServerPlayer at, boolean deadly) {
		if (at == null) {
			idle(20);
			return;
		}
		prey = at;
		this.deadly = deadly;
		go(Mode.VANISH, "vanish");
		sound(AuraSounds.SOUL_ESCAPE.value(), 1.6f, 0.6f);
		sound(AuraSounds.ENDERMAN_TELEPORT.value(), 0.8f, 0.5f);
	}

	private void appear() {
		ServerPlayer p = prey != null && fighters.contains(prey) ? prey : anyone();
		if (p == null) {
			idle(20);
			return;
		}
		// where they stand now: from here on the spot stays
		spot = ground(p.position());
		Vec3 look = p.getLookAngle().multiply(1, 0, 1);
		look = look.lengthSqr() < 0.01 ? new Vec3(0, 0, 1) : look.normalize();
		Vec3 at = spot.subtract(look.scale(2.2));
		for (int k = 1; k < 8 && (pillar(at) || fromMiddle(at) > Arena.RING_R - 2); k++) at = spot.subtract(look.yRot(k * 0.785f).scale(2.2));
		blink(ground(at));
		turn(yawTo(position(), spot), 180);
		go(Mode.SLASH, "slash");
		sound(AuraSounds.WARDEN_EMERGE.value(), 0.8f, 1.7f);
		if (fight != null) fight.marked();
	}

	private void slashing() {
		stay();
		double r = AuraConfig.WAVES_REAPER_SLASH_RADIUS;
		if (t < 22 && m % 2 == 0) mark(spot, r, (t + 2) / 24.0);
		if (t < 12) AuraFx.burst(arena(), getX(), getY() + 0.2, getZ(), ParticleTypes.LARGE_SMOKE, 3, 0.5, 0.02);
		if (strike(0)) {
			slashes++;
			smite(spot, r, -1, deadly ? AuraConfig.WAVES_REAPER_MARK_DAMAGE : AuraConfig.WAVES_REAPER_SLASH_DAMAGE, 0.5, 0.35);
			sound(AuraSounds.PLAYER_ATTACK_SWEEP.value(), 1.8f, 0.4f);
			sound(AuraSounds.TRIDENT_THROW.value(), 1.5f, 0.4f);
			if (deadly) sound(AuraSounds.BELL_BLOCK.value(), 1.6f, 0.4f);
			shake(spot, deadly ? 90 : 55);
			for (int k = -5; k <= 5; k++) {
				double a = Math.toRadians(getYRot() + k * 14);
				AuraFx.particles(arena(), AuraFx.dust(tint(), 2.2f), getX() - Math.sin(a) * 2.8, getY() + 1.4, getZ() + Math.cos(a) * 2.8, 2, 0.1, 0.1, 0.1, 0);
			}
			AuraFx.particles(arena(), ParticleTypes.SWEEP_ATTACK, spot.x, spot.y + 1.2, spot.z, 4, 0.9, 0.2, 0.9, 0);
		}
		if (!done()) return;
		if (--ambushes > 0) {
			boolean again = deadly && !marked.isEmpty();
			ambush(again ? marked.remove(0) : anyone(), again);
		} else idle(34);
	}

	private void mist() {
		if (tickCount % 3 == 0) AuraFx.particles(arena(), ParticleTypes.SMOKE, getX(), getY() + 0.1, getZ(), 2, 0.4, 0.03, 0.4, 0.005);
	}

	@Override
	void deathCry() {
		marked.clear();
		sound(AuraSounds.WITHER_SPAWN.value(), 0.7f, 0.5f);
		sound(AuraSounds.BELL_RESONATE.value(), 1.6f, 0.4f);
		sound(AuraSounds.SOUL_ESCAPE.value(), 2f, 0.5f);
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.WITHER_SKELETON_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.WITHER_SKELETON_DEATH;
	}

	@Override
	public float getVoicePitch() {
		return 0.6f;
	}

	/** Its robe and crown move by themselves, whatever it does. */
	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		super.registerControllers(controllers);
		controllers.add(new AnimationController<>(this, "cloth", 0, state -> state.setAndContinue(RawAnimation.begin().thenLoop("animation.wave_reaper.cloth"))));
	}
}
