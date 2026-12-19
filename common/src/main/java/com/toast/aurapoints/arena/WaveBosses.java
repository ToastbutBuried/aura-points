package com.toast.aurapoints.arena;

import com.toast.aurapoints.AuraPoints;
import com.toast.aurapoints.ability.AuraFx;
import com.toast.aurapoints.ability.AuraSounds;
import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.config.AuraConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.EvokerFangs;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * The boss fights of Wave Survival (5.88.0): Ravager, Evoker, the two together, Reaper, then round again with an extra
 * attack each. A {@link Fight} is one boss wave; it also directs the pair: what they do together, never two big attacks
 * at once and at least {@link #GAP} ticks between their marks. A boss that is switched off leaves its wave to the plain
 * champion (Waves.spawnBoss).
 */
final class WaveBosses implements WaveModule {

	enum Who {RAVAGER, EVOKER, DUO, REAPER}

	static final int GAP = 30;

	/** What belongs to the run. */
	static final class State {
		Fight fight;
	}

	static Fight fight(Waves.Run run) {
		return run == null ? null : run.state(State.class, State::new).fight;
	}

	/** Whose wave this is, or null: the plain champion's. */
	static Who who(int wave) {
		if (!AuraConfig.WAVES_BOSS_FIGHTS_ENABLED || !Waves.isBossWave(wave)) return null;
		Who w = Who.values()[(wave / AuraConfig.WAVES_BOSS_EVERY - 1) % 4];
		return switch (w) {
			case RAVAGER -> AuraConfig.WAVES_BOSS_RAVAGER_ENABLED;
			case EVOKER -> AuraConfig.WAVES_BOSS_EVOKER_ENABLED;
			case DUO -> AuraConfig.WAVES_BOSS_DUO_ENABLED;
			case REAPER -> AuraConfig.WAVES_BOSS_REAPER_ENABLED;
		} ? w : null;
	}

	@Override
	public boolean spawnBoss(ServerLevel arena, Waves.Run run, int players) {
		Who who = who(run.wave);
		if (who == null) return false;
		AuraType[] auras = AuraType.values();
		AuraType aura = auras[new Random(run.seed + run.wave * 7L).nextInt(auras.length)];
		Fight f = new Fight(run, who);
		double hp = Waves.bossHealth(run.wave, players);
		Vec3 far = Waves.gate(0);
		switch (who) {
			case RAVAGER -> f.rav = f.add(arena, AuraPoints.WAVE_RAVAGER.get(), aura, far, hp, 1.35, "Ravager");
			case EVOKER -> f.evo = f.add(arena, AuraPoints.WAVE_EVOKER.get(), aura, far, hp, 1.35, "Evoker");
			case DUO -> {
				f.rav = f.add(arena, AuraPoints.WAVE_RAVAGER.get(), aura, far, hp * AuraConfig.WAVES_DUO_HEALTH, 1.35, "Ravager");
				f.evo = f.add(arena, AuraPoints.WAVE_EVOKER.get(), aura, Waves.gate(1), hp * AuraConfig.WAVES_DUO_HEALTH, 1.35, "Evoker");
			}
			case REAPER -> f.reaper = f.add(arena, AuraPoints.WAVE_REAPER.get(), aura, new Vec3(0.5, Arena.RING_FLOOR + 1, Arena.RING_Z + 0.5), hp, 1.2, "Reaper");
		}
		if (f.bosses.isEmpty()) return false;
		run.state(State.class, State::new).fight = f;
		run.boss = f.bosses.get(0);
		run.bar = f.bar(arena, run.boss, BossEvent.BossBarColor.RED);
		if (f.bosses.size() > 1) {
			Mob second = f.bosses.get(1);
			run.counted.add(second); // the wave waits for it too
			f.secondBar = f.bar(arena, second, BossEvent.BossBarColor.PURPLE);
		}
		return true;
	}

	@Override
	public void onWaveTick(ServerLevel arena, Waves.Run run, List<ServerPlayer> fighters, List<ServerPlayer> everyone) {
		Fight f = fight(run);
		if (f != null) f.tick(arena, fighters);
	}

	@Override
	public void onWaveCleared(ServerLevel arena, Waves.Run run, List<ServerPlayer> players) {
		drop(run);
	}

	@Override
	public void onWaveReset(ServerLevel arena, Waves.Run run) {
		drop(run);
	}

	@Override
	public void onEnd(MinecraftServer server, ServerLevel arena, Waves.Run run) {
		drop(run);
	}

	/** The bosses themselves are the wave's mobs (Waves.dropMobs), or still falling. */
	private static void drop(Waves.Run run) {
		State s = run.state(State.class, State::new);
		if (s.fight == null) return;
		if (s.fight.secondBar != null) s.fight.secondBar.removeAllPlayers();
		for (WaveBoss b : s.fight.bosses) if (b instanceof EvokerBoss e) for (EvokerBoss c : e.copies) if (!c.isRemoved()) c.discard();
		s.fight = null;
	}

	@Override
	public float onHurt(Waves.Run run, Mob victim, DamageSource source, float damage) {
		if (!(victim instanceof WaveBoss b)) return damage;
		Fight f = fight(run);
		if (b.open()) damage *= 1 + (float) Math.max(0, AuraConfig.WAVES_BOSS_OPEN_BONUS);
		if (f != null && f.ward && b == f.rav) {
			damage *= 1 - (float) Math.min(1, Math.max(0, AuraConfig.WAVES_WARD_REDUCTION));
			if (b.tickCount % 4 == 0) b.sound(AuraSounds.SHIELD_BLOCK.value(), 0.8f, 1.5f);
		}
		if (b instanceof ReaperBoss r && source.getEntity() instanceof ServerPlayer p) r.felt(p, damage);
		return damage;
	}

	/** Vanilla fangs always take 6: a boss's take what the wave makes of them. */
	@Override
	public float onTaken(ServerPlayer victim, Waves.Run run, DamageSource source, float damage) {
		if (source.getDirectEntity() instanceof EvokerFangs && source.getEntity() instanceof EvokerBoss e) {
			e.hits++;
			return e.dealt(AuraConfig.WAVES_EVOKER_FANG_DAMAGE);
		}
		return damage;
	}

	/** Under "Wave 5": who comes. */
	static String title(int wave) {
		Who w = who(wave);
		if (w == null) return "A champion comes!";
		return switch (w) {
			case RAVAGER -> "The Ravager comes!";
			case EVOKER -> "The Evoker comes!";
			case DUO -> "Ravager and Evoker!";
			case REAPER -> "The Reaper comes!";
		};
	}

	/** For the plan table of the dev test. */
	static String plan(int wave) {
		Who w = who(wave);
		return w == null ? "" : ", FIGHT " + w + (Fight.roundOf(wave) > 0 ? " +" : "");
	}

	// ---------------------------------------------------------------
	// One fight
	// ---------------------------------------------------------------

	/** What the pair does together, in turn. */
	enum Combo {LANE, WARD, RIDE, SNARE}

	static final class Fight {
		final Waves.Run run;
		final Who who;
		/** 0 = the first time round, more = an extra attack. */
		final int round;
		final List<WaveBoss> bosses = new ArrayList<>();
		RavagerBoss rav;
		EvokerBoss evo;
		ReaperBoss reaper;
		ServerBossEvent secondBar;
		/** Ticks fought, and when the last mark appeared. */
		int clock, lastMark = -1000;
		Combo combo;
		int comboTicks, comboWait = 120, nextCombo;
		boolean ward, laneCast;
		int wardTicks;
		Vec3 snare;
		/** For the dev test: smallest gap between two marks, combos finished, how the ward and the ride ended. */
		int closest = 1000, wardsBroken, rides, rideCharges, throwsOff, copiesPopped;
		private boolean told;

		Fight(Waves.Run run, Who who) {
			this.run = run;
			this.who = who;
			round = roundOf(run.wave);
			nextCombo = new Random(run.seed + run.wave).nextInt(4);
		}

		static int roundOf(int wave) {
			return (wave / Math.max(1, AuraConfig.WAVES_BOSS_EVERY) - 1) / 4;
		}

		@SuppressWarnings("unchecked")
		<B extends WaveBoss> B add(ServerLevel arena, net.minecraft.world.entity.EntityType<B> type, AuraType aura, Vec3 at, double health, double size, String title) {
			B b = (B) Waves.champion(arena, run, type, aura, at, health, size, Component.literal("★ " + aura.displayName + "-touched " + title + " ★").withStyle(aura.color, ChatFormatting.BOLD));
			if (b == null) return null;
			b.tint(aura.rgb);
			b.fight = this;
			b.turn(WaveBoss.yawTo(b.position(), new Vec3(0.5, 0, Arena.RING_Z + 0.5)), 360);
			b.play("entrance");
			bosses.add(b);
			return b;
		}

		/** One of the Evoker's copies: an extra of the wave, so nobody has to kill it. */
		EvokerBoss copyOf(EvokerBoss real, Vec3 at) {
			ServerLevel arena = real.arena();
			EvokerBoss c = AuraPoints.WAVE_EVOKER.get().create(arena);
			if (c == null) return null;
			c.fake = true;
			c.real = real;
			c.fight = this;
			c.fighters = real.fighters;
			c.tint(real.tint());
			c.setCustomName(real.getCustomName());
			c.addTag(Waves.TAG);
			var size = c.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.SCALE);
			if (size != null) size.setBaseValue(real.getScale());
			c.moveTo(at.x, at.y, at.z, real.getYRot(), 0);
			arena.addFreshEntity(c);
			run.extras.add(c);
			c.go(EvokerBoss.Mode.SPLIT, "split");
			c.t = real.t;
			c.poof();
			return c;
		}

		ServerBossEvent bar(ServerLevel arena, Mob b, BossEvent.BossBarColor color) {
			ServerBossEvent bar = new ServerBossEvent(b.getCustomName(), color, BossEvent.BossBarOverlay.NOTCHED_10);
			for (ServerPlayer p : arena.players()) bar.addPlayer(p);
			return bar;
		}

		boolean pair() {
			return rav != null && evo != null && rav.isAlive() && evo.isAlive();
		}

		/** A mark appears now. */
		void marked() {
			if (lastMark == clock) return;
			if (lastMark >= 0 && who == Who.DUO) closest = Math.min(closest, clock - lastMark);
			lastMark = clock;
		}

		/** Long enough since the last mark for the next one (the pair only). */
		boolean rested() {
			return who != Who.DUO || clock - lastMark >= GAP;
		}

		/** May it begin an attack? Then its mark counts from now. */
		boolean may(WaveBoss b) {
			if (!rested()) return false;
			if (combo != null && !(combo == Combo.WARD && ward && b == rav)) return false;
			if (pair() && combo == null && (b == rav ? evo.busy() : rav.busy())) return false;
			marked();
			return true;
		}

		void tick(ServerLevel arena, List<ServerPlayer> fighters) {
			clock++;
			for (WaveBoss b : bosses) b.fighters = fighters;
			if (evo != null) for (EvokerBoss c : evo.copies) c.fighters = fighters;
			if (secondBar != null) {
				Mob second = bosses.get(1);
				if (!second.isAlive() || second.isRemoved()) {
					secondBar.removeAllPlayers();
					secondBar = null;
				} else if (clock % 5 == 0) {
					secondBar.setProgress(Math.max(0f, Math.min(1f, second.getHealth() / second.getMaxHealth())));
					for (ServerPlayer p : arena.players()) if (!secondBar.getPlayers().contains(p)) secondBar.addPlayer(p);
				}
			}
			if (who != Who.DUO) return;
			if (!pair()) {
				if (combo != null) end();
				if (rav.isAlive() && !rav.alone) rav.alone();
				if (evo.isAlive() && !evo.alone) {
					evo.alone();
					if (evo.isPassenger()) evo.dismount();
				}
				return;
			}
			if (combo != null) combo(arena, fighters);
			else if (--comboWait <= 0 && clock - lastMark >= GAP && rav.mode == RavagerBoss.Mode.IDLE && evo.mode == EvokerBoss.Mode.IDLE && !fighters.isEmpty()) {
				begin(Combo.values()[nextCombo++ % 4]);
			}
		}

		void begin(Combo c) {
			combo = c;
			comboTicks = 0;
			marked();
			switch (c) {
				case LANE -> {
					laneCast = false;
					rav.aim(rav.anyone(), 0, false);
					rav.windup = 58;
				}
				case WARD -> evo.go(EvokerBoss.Mode.WARD, "ward");
				case RIDE -> {
					rideCharges = 0;
					rav.stay();
					rav.go(RavagerBoss.Mode.KNEEL, "kneel");
					evo.poof();
					evo.blink(rav.ground(rav.position().add(WaveBoss.side(rav.ahead()).scale(2.4))));
					evo.poof();
					evo.go(EvokerBoss.Mode.MOUNT, "mount");
				}
				case SNARE -> {
					snare = rav.ground(rav.position());
					rav.idle(200);
				}
			}
		}

		void end() {
			combo = null;
			ward = false;
			snare = null;
			comboWait = Math.max(40, AuraConfig.WAVES_DUO_COMBO_SECONDS * 20);
		}

		static final double SNARE_R = 8.5;
		static final int SNARE_ROAR = 32, SNARE_CAST = 56;

		private void combo(ServerLevel arena, List<ServerPlayer> fighters) {
			comboTicks++;
			switch (combo) {
				case LANE -> {
					// the beast has chosen its lane: fangs go up on both sides of it
					if (!laneCast && rav.mode == RavagerBoss.Mode.PAW && rav.settled() && clock - lastMark >= GAP) {
						laneCast = true;
						marked();
						List<EvokerBoss.Bite> b = new ArrayList<>();
						double off = rav.half() + 1.1;
						for (int i = -1; i <= 1; i += 2) for (double d = 2; d < rav.length - 2.5; d += 1.15) {
							EvokerBoss.bite(evo, b, rav.from.add(rav.dir.scale(d)).add(WaveBoss.side(rav.dir).scale(off * i)), (int) (d * 0.7));
						}
						evo.castAt(EvokerBoss.Mode.CAST, "cast", EvokerBoss.Shape.LANE, b);
					}
					if (rav.mode != RavagerBoss.Mode.PAW && rav.mode != RavagerBoss.Mode.CHARGE || comboTicks > 240) end();
				}
				case WARD -> {
					if (!ward) {
						if (evo.mode != EvokerBoss.Mode.WARD || comboTicks > 60) end();
						return;
					}
					wardTicks++;
					if (clock % 3 == 0) {
						double a = clock * 0.1;
						for (int i = 0; i < 10; i++) {
							double b = a + i * Math.PI / 5, h = 0.4 + (i % 5) * rav.getBbHeight() / 5;
							AuraFx.particles(arena, AuraFx.dust(0x9AD8FF, 1.6f), rav.getX() + Math.cos(b) * rav.getBbWidth() * 0.85, rav.getY() + h, rav.getZ() + Math.sin(b) * rav.getBbWidth() * 0.85, 1, 0, 0, 0, 0);
						}
						AuraFx.line(arena, evo.position().add(0, 1.7, 0), rav.position().add(0, 1.6, 0), AuraFx.dust(0x9AD8FF, 1.0f), 14);
						AuraFx.ring(arena, evo.getX(), evo.getY() + 0.15, evo.getZ(), 1.5, AuraFx.dust(0x9AD8FF, 1.3f), 14);
					}
					if (wardTicks > Math.max(3, AuraConfig.WAVES_WARD_SECONDS) * 20 && rav.mode == RavagerBoss.Mode.IDLE) {
						evo.idle(30);
						end();
					}
				}
				case RIDE -> {
					if (evo.mode == EvokerBoss.Mode.RIDE && rav.mode == RavagerBoss.Mode.KNEEL && rav.done() && clock - lastMark >= GAP) {
						rides++;
						rav.aim(rav.anyone(), 2, false);
						marked();
					}
					if (!evo.isPassenger() && evo.mode != EvokerBoss.Mode.MOUNT || comboTicks > 900) {
						evo.dismount();
						end();
					}
				}
				case SNARE -> {
					if (comboTicks == 1) snareSpots(arena);
					if (comboTicks < SNARE_CAST && comboTicks % 3 == 0) for (var b : snareBites) evo.dot(AuraFx.dust(WaveBoss.heat(comboTicks / 78.0), 1.5f), b.at().x, b.at().z, 0.12);
					if (comboTicks < SNARE_ROAR) evo.stay();
					if (comboTicks == SNARE_ROAR) {
						marked();
						rav.roarNow();
					}
					// a shove off the dais flies farther: stopped in time
					if (comboTicks > SNARE_ROAR && comboTicks < SNARE_CAST + 8) for (ServerPlayer p : List.copyOf(shoved)) {
						if (p.position().subtract(snare).horizontalDistance() < SNARE_R - 2) continue;
						shoved.remove(p);
						p.setDeltaMovement(0, Math.min(0, p.getDeltaMovement().y), 0);
						p.hurtMarked = true;
					}
					if (comboTicks == SNARE_CAST) evo.castAt(EvokerBoss.Mode.SNARE, "cast", EvokerBoss.Shape.SNARE, snareBites);
					if (comboTicks > SNARE_CAST + 40) end();
				}
			}
		}

		/** Pushed by this roar and still on their way. */
		private final List<ServerPlayer> shoved = new ArrayList<>();
		private final List<EvokerBoss.Bite> snareBites = new ArrayList<>();

		/** A broken circle of fangs round the Ravager: four ways out. */
		private void snareSpots(ServerLevel arena) {
			snareBites.clear();
			for (int i = 0; i < 52; i++) {
				double a = i * 2 * Math.PI / 52, gap = Math.toDegrees(a) % 90;
				if (gap > 27 && gap < 63) continue;
				EvokerBoss.bite(evo, snareBites, snare.add(Math.cos(a) * SNARE_R, 0, Math.sin(a) * SNARE_R), 0);
			}
			evo.sound(AuraSounds.EVOKER_PREPARE_ATTACK.value(), 1.6f, 0.6f);
		}

		/**
		 * The roar shoves everyone inside the circle toward the marks, and always lets go of them 1.5 blocks short: they
		 * have the 30 ticks until the fangs come to walk back in or out of a gap.
		 */
		void snarePush(RavagerBoss by) {
			if (combo != Combo.SNARE || snare == null) return;
			shoved.clear();
			for (ServerPlayer p : by.fighters) {
				Vec3 d = p.position().subtract(snare).multiply(1, 0, 1);
				double r = d.length();
				if (r > SNARE_R) continue;
				double want = Math.min(r + 4.5, SNARE_R - 1.8) - r;
				if (want <= 0) continue;
				// on the floor a shove carries 2.2 times its strength, in the air much farther
				by.push(p, d, want * (p.onGround() ? 0.42 : 0.13), 0);
				shoved.add(p);
			}
		}

		/** A charge (of a warded Ravager) that runs into the Evoker. */
		boolean ranIntoEvoker(RavagerBoss r) {
			if (!ward || evo == null || !evo.isAlive()) return false;
			if (evo.position().subtract(r.position()).horizontalDistance() > r.half() + 0.9) return false;
			wardsBroken++;
			evo.stun();
			evo.sound(AuraSounds.GLASS_BREAK.value(), 2f, 0.6f);
			AuraFx.burst(evo.arena(), evo.getX(), evo.getY() + 1.2, evo.getZ(), AuraFx.dust(0x9AD8FF, 2f), 50, 1.0, 0);
			AuraFx.burst(evo.arena(), evo.getX(), evo.getY() + 1.2, evo.getZ(), ParticleTypes.CRIT, 30, 0.8, 0.4);
			end();
			return true;
		}

		void wardUp() {
			ward = true;
			wardTicks = 0;
			rav.wait = 0;
			if (told) return;
			told = true;
			for (ServerPlayer p : rav.fighters) p.sendSystemMessage(Component.literal("The Evoker shields the Ravager! Lure its charge into the Evoker.").withStyle(ChatFormatting.AQUA));
		}

		/** A charge ended short of the wall. */
		void braked(RavagerBoss r) {
			if (!r.isVehicle() || evo == null) return;
			rideCharges++;
			if (r.more <= 0) {
				evo.dismount();
				return;
			}
			ServerPlayer p = r.nearest();
			if (p == null || clock - lastMark < GAP) return;
			marked();
			Vec3 d = p.position().subtract(r.position()).multiply(1, 0, 1);
			d = d.lengthSqr() < 0.01 ? r.ahead() : d.normalize();
			List<EvokerBoss.Bite> b = new ArrayList<>();
			for (int i = 0; i < 13; i++) EvokerBoss.bite(evo, b, r.position().add(d.scale(r.half() + 1 + i * 1.15)), i);
			evo.castAt(EvokerBoss.Mode.RIDE_CAST, "ride_cast", EvokerBoss.Shape.ROW, b);
		}

		/** Into a wall or pillar: whoever rides it flies off. */
		void crashed(RavagerBoss r) {
			if (!r.isVehicle() || evo == null) return;
			rideCharges++;
			throwsOff++;
			evo.thrown(r.dir);
		}
	}
}
