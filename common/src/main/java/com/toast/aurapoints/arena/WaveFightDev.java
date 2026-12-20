package com.toast.aurapoints.arena;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.toast.aurapoints.AuraPoints;
import com.toast.aurapoints.ability.AuraFx;
import com.toast.aurapoints.ability.AuraType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * DEV ONLY, for looking at the bosses: /auradev bossclips ravager|evoker|reaper [clip] plays its clips one after the
 * other in front of you (the clip's name over its head); /auradev wavefight WAVE [move] starts your own run at that
 * boss wave, alone with it and hard to kill, and repeats one move.
 */
public final class WaveFightDev {

	private WaveFightDev() {
	}

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("auradev").requires(s -> s.hasPermission(4))
				.then(Commands.literal("bossclips").then(Commands.argument("who", StringArgumentType.word())
						.executes(c -> clips(c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "who"), null))
						.then(Commands.argument("clip", StringArgumentType.word()).executes(c -> clips(c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "who"), StringArgumentType.getString(c, "clip"))))))
				.then(Commands.literal("wavefight").then(Commands.argument("wave", IntegerArgumentType.integer(1, 99))
						.executes(c -> fight(c.getSource().getPlayerOrException(), IntegerArgumentType.getInteger(c, "wave"), ""))
						.then(Commands.argument("move", StringArgumentType.word()).executes(c -> fight(c.getSource().getPlayerOrException(), IntegerArgumentType.getInteger(c, "wave"), StringArgumentType.getString(c, "move"))))))
				.then(Commands.literal("wavelook").then(Commands.argument("name", StringArgumentType.word()).then(Commands.argument("wave", IntegerArgumentType.integer(1, 99))
						.executes(c -> look(c.getSource().getPlayerOrException(), StringArgumentType.getString(c, "name"), IntegerArgumentType.getInteger(c, "wave")))))));
	}

	private static int clips(ServerPlayer p, String who, String only) {
		EntityType<? extends WaveBoss> type = who.equals("ravager") ? AuraPoints.WAVE_RAVAGER.get() : who.equals("evoker") ? AuraPoints.WAVE_EVOKER.get() : AuraPoints.WAVE_REAPER.get();
		WaveBoss b = type.create(p.serverLevel());
		if (b == null) return 0;
		Vec3 look = p.getLookAngle().multiply(1, 0, 1).normalize(), at = p.position().add(look.scale(who.equals("ravager") ? 5.5 : 4));
		b.moveTo(at.x, p.getY(), at.z);
		b.turn(WaveBoss.yawTo(at, p.position()) + 30, 360);
		b.tint(AuraType.FIRE.rgb);
		b.setCustomNameVisible(true);
		p.serverLevel().addFreshEntity(b);
		List<String> names = only != null ? List.of(only) : BossClips.of(b.model).stream().map(BossClips.Clip::name).toList();
		int t = 10;
		for (String n : names) {
			AuraFx.later(p.getServer(), t, () -> {
				b.setCustomName(net.minecraft.network.chat.Component.literal(n));
				b.play(n);
			});
			t += BossClips.of(b.model).stream().filter(c -> c.name().equals(n)).findFirst().orElseThrow().ticks() + 12;
		}
		AuraFx.later(p.getServer(), t + 20, b::discard);
		return 1;
	}

	/** Your own run at this wave with that special wave or event; RETRY = you go down there; NONE = a plain wave. */
	private static int look(ServerPlayer p, String name, int wave) {
		quick();
		Match.create(p, Match.Mode.WAVES);
		Match.start(p);
		began(p, name, wave, 0);
		return 1;
	}

	private static void began(ServerPlayer p, String name, int wave, int tries) {
		if (tries > 600) return;
		Waves.Run run = Match.devRun();
		if (run != null && Match.debugState().contains(" FIGHT ")) {
			if (run.wave != wave) WaveEventsDevTest.tryOut(name, wave);
			else if (name.equals("RETRY")) {
				com.toast.aurapoints.AuraCurrency.set(p, 900);
				AuraFx.later(p.getServer(), 60, () -> Arena.catchLethal(p, p.damageSources().generic(), 500f));
				return;
			} else {
				keep(p, 1200);
				return;
			}
		}
		AuraFx.later(p.getServer(), 1, () -> began(p, name, wave, tries + 1));
	}

	private static void keep(ServerPlayer p, int ticks) {
		if (ticks <= 0 || Match.devRun() == null) return;
		p.setHealth(p.getMaxHealth());
		p.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.DAMAGE_RESISTANCE, 40, 3, true, false));
		AuraFx.later(p.getServer(), 1, () -> keep(p, ticks - 1));
	}

	private static void quick() {
		com.toast.aurapoints.config.AuraConfig.WAVES_AURA_PICK_SECONDS = 0; // straight to the fight
		com.toast.aurapoints.config.AuraConfig.WAVES_BREAK_SECONDS = com.toast.aurapoints.config.AuraConfig.WAVES_BOSS_BREAK_SECONDS = com.toast.aurapoints.config.AuraConfig.DUEL_COUNTDOWN_SECONDS = 1;
		com.toast.aurapoints.config.AuraConfig.WAVES_TWIST_ENABLED = com.toast.aurapoints.config.AuraConfig.WAVES_BLESSINGS_ENABLED = false;
	}

	private static int fight(ServerPlayer p, int wave, String move) {
		quick();
		Match.create(p, Match.Mode.WAVES);
		Match.start(p);
		wait(p, wave, move, 0);
		return 1;
	}

	private static void wait(ServerPlayer p, int wave, String move, int tries) {
		if (tries > 1200) return;
		Waves.Run run = Match.devRun();
		if (run != null && Match.debugState().contains(" FIGHT ")) {
			if (run.wave != wave) {
				run.wave = wave - 1;
				Waves.devClear(run);
			} else if (WaveBosses.fight(run) != null) {
				repeat(p, move);
				return;
			}
		}
		AuraFx.later(p.getServer(), 1, () -> wait(p, wave, move, tries + 1));
	}

	private static void repeat(ServerPlayer p, String move) {
		Waves.Run run = Match.devRun();
		WaveBosses.Fight f = WaveBosses.fight(run);
		if (f == null) return;
		for (Mob m : List.copyOf(run.alive)) m.discard();
		run.queue.clear();
		run.queueAura.clear();
		p.setHealth(p.getMaxHealth());
		p.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.DAMAGE_RESISTANCE, 40, 3, true, false));
		// the camera: from 8 to 12 blocks away, always on the boss
		WaveBoss star = f.bosses.get(f.bosses.size() > 1 && f.clock / 200 % 2 == 1 && !f.bosses.get(1).isPassenger() ? 1 : 0);
		if (star.isAlive() || f.bosses.size() == 1) p.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, star.position().add(0, star.getBbHeight() * 0.5, 0));
		p.getFoodData().setFoodLevel(20);
		for (WaveBosses.Combo c : WaveBosses.Combo.values()) if (c.name().equalsIgnoreCase(move) && f.combo == null && f.comboWait > 30) {
			f.nextCombo = c.ordinal();
			f.comboWait = 30;
		}
		boolean free = f.clock > 70 && f.clock - f.lastMark > 30 && f.bosses.get(0).wait <= 10;
		if (free && f.rav != null && f.rav.mode == RavagerBoss.Mode.IDLE) switch (move) {
			case "charge" -> f.rav.aim(p, 0, false);
			case "double" -> f.rav.aim(p, 1, false);
			case "stomp" -> f.rav.go(RavagerBoss.Mode.STOMP, "stomp");
			case "gore" -> f.rav.go(RavagerBoss.Mode.GORE, "gore");
			default -> {
			}
		}
		if (free && f.evo != null && f.evo.mode == EvokerBoss.Mode.IDLE) switch (move) {
			case "row" -> f.evo.cast(EvokerBoss.Shape.ROW, p);
			case "cross" -> f.evo.cast(EvokerBoss.Shape.CROSS, p);
			case "split" -> {
				if (f.evo.splits == 0) f.evo.setHealth(f.evo.getMaxHealth() * 0.69f);
			}
			default -> {
			}
		}
		AuraFx.later(p.getServer(), 1, () -> repeat(p, move));
	}
}
