package com.toast.aurapoints.ability;

import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.ability.FateCards.Card;
import com.toast.aurapoints.ability.FateStates.S;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.data.AuraState;
import com.toast.aurapoints.network.FxPacket;
import com.toast.aurapoints.network.NetworkHandler;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * The second lot of Fate's cards: what they do the moment they hit. The lasting part is in {@link FateStates}, creatures are in
 * {@link FateGuests}. Like in {@link FateCards}, every thrown card has to work on its own dealer (Table Slam, a Raise gone wrong).
 */
public final class FateMore {

	private FateMore() {
	}

	private static int time(LivingEntity v, int mob, int player, double power) {
		return (int) ((v instanceof Player ? player : mob) * power);
	}

	private static void sound(LivingEntity at, net.minecraft.sounds.SoundEvent s, float volume, float pitch) {
		Fate.sound((ServerLevel) at.level(), at.position(), s, volume, pitch);
	}

	static void thrown(ServerPlayer p, LivingEntity v, Card card, double power) {
		int mob = AuraConfig.FATE_CARD_STATE_TICKS, player = AuraConfig.FATE_CARD_STATE_PLAYER_TICKS;
		int hold = time(v, AuraConfig.FATE_CARD_HOLD_TICKS, AuraConfig.FATE_CARD_HOLD_PLAYER_TICKS, power), t = time(v, mob, player, power);
		switch (card) {
			case COW_WEATHER -> FateGuests.cows(p, v, power, false);
			case LOOT_DROP -> FateCards.drop(p, v, "minecraft:chest", 12, 28, at -> {
				Fate.sound(p.serverLevel(), at, AuraSounds.CHEST_OPEN.value(), 1.0f, 1.0f);
				Fate.sound(p.serverLevel(), at, AuraSounds.TNT_PRIMED.value(), 1.2f, 1.0f);
				AuraFx.later(p.getServer(), 26, () -> {
					if (!p.isRemoved()) FateCards.boom(p, at.add(0, 0.5, 0), AuraConfig.FATE_CARD_TNT_DAMAGE * power, AuraConfig.FATE_CARD_TNT_RADIUS, v == p);
				});
			});
			case FISH_FORECAST -> FateStates.begin(p, v, S.PUFFER, 70, false, power);
			case FAN_CLUB -> FateGuests.fans(p, v, power, false);
			case CREEPER_HUG -> FateGuests.creeper(p, v, power, false);
			case GOAT -> FateGuests.goat(p, v, power);
			case BEES -> FateGuests.bees(p, v, power, false);
			case LAWYER -> FateGuests.lawyer(p, v, power, false);
			case TWIN -> FateGuests.twin(p, v, power, false);

			case POCKET_SIZE -> {
				sound(v, AuraSounds.PUFFER_FISH_BLOW_OUT.value(), 1.0f, 1.5f);
				FateStates.begin(p, v, S.POCKET, t, false, power);
			}
			case BIG_BONED -> {
				sound(v, AuraSounds.PUFFER_FISH_BLOW_UP.value(), 1.0f, 0.6f);
				FateStates.begin(p, v, S.BIG, t, false, power);
			}
			case RUBBER -> {
				sound(v, AuraSounds.SLIME_SQUISH.value(), 1.2f, 1.0f);
				FateStates.begin(p, v, S.RUBBER, t, false, power);
			}
			case BUTTERFINGERS -> {
				int ticks = time(v, AuraConfig.FATE_CARD_BUTTER_TICKS, AuraConfig.FATE_CARD_BUTTER_PLAYER_TICKS, power);
				FateStates.begin(p, v, S.BUTTER, ticks, false, power);
				if (v instanceof ServerPlayer q) {
					if (!q.getMainHandItem().isEmpty()) q.getCooldowns().addCooldown(q.getMainHandItem().getItem(), ticks);
					Fate.say(q, "It slips out of your hand.", card.rgb);
				}
				sound(v, AuraSounds.SLIME_ATTACK.value(), 1.0f, 1.6f);
				sound(v, AuraSounds.PLAYER_ATTACK_SWEEP.value(), 0.8f, 1.4f);
			}
			case STATUE -> {
				FateStates.begin(p, v, S.STATUE, hold, false, power);
				sound(v, AuraSounds.STONE_PLACE.value(), 1.3f, 0.6f);
			}
			case MIRROR_WORLD -> {
				FateStates.begin(p, v, S.MIRROR, t, false, power);
				if (v instanceof ServerPlayer q) Fate.say(q, "Left is right. Forward is back.", card.rgb);
				sound(v, AuraSounds.ILLUSIONER_MIRROR_MOVE.value(), 1.0f, 0.8f);
			}
			case HICCUPS -> FateStates.begin(p, v, S.HICCUPS, t, false, power);
			case TREADMILL -> {
				FateStates.begin(p, v, S.TREADMILL, t, false, power);
				sound(v, AuraSounds.FATE_TREADMILL.value(), 1.0f, 1.0f);
			}
			case ELEVATOR_MUSIC -> FateStates.begin(p, v, S.FLOAT, time(v, 70, 60, power), false, power);

			case YESTERDAY -> {
				Past then = before(v);
				if (then == null || FateCards.boss(v)) FateCards.hurt(p, v, AuraConfig.FATE_CARD_BOSS_DAMAGE * power);
				else {
					travel(v, then.at);
					FateCards.hurt(p, v, AuraConfig.FATE_CARD_MOVE_DAMAGE * power);
				}
			}
			case DOOR -> {
				if (FateCards.boss(v) || Rooted.isRooted(v)) {
					FateCards.hurt(p, v, AuraConfig.FATE_CARD_BOSS_DAMAGE * power);
					break;
				}
				Vec3 out = near(v, 7, 11);
				door(p, v.position(), v.getYRot(), 14);
				AuraFx.later(p.getServer(), 7, () -> {
					if (!v.isAlive() || v.level() != p.level()) return;
					double up = Mth.clamp(FateCards.room(p.serverLevel(), v, out, 4 + v.getBbHeight()) - v.getBbHeight() - 0.2, 0, 4);
					door(p, out.add(0, up, 0), v.getYRot(), 14);
					FateStates.go(v, out.add(0, up, 0));
					FateCards.fallFrom(p, v, power * 0.75);
				});
			}
			case TRADING_PLACES -> {
				if (v == p) play(p, card, power);
				else if (FateCards.boss(v) || Rooted.isRooted(v)) FateCards.hurt(p, v, AuraConfig.FATE_CARD_BOSS_DAMAGE * power);
				else {
					swap(p, v);
					FateCards.hurt(p, v, AuraConfig.FATE_CARD_MOVE_DAMAGE * power);
				}
			}
			case SHORT_TRIP -> {
				sound(v, AuraSounds.CHORUS_FRUIT_TELEPORT.value(), 1.0f, 0.8f);
				AuraFx.particles((ServerLevel) v.level(), ParticleTypes.POOF, v.getX(), v.getY() + 1, v.getZ(), 20, 0.3, 0.6, 0.3, 0.03);
				if (v instanceof ServerPlayer q) q.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, hold + 10, 0, true, false, false));
				FateStates.begin(p, v, S.GONE, time(v, 100, 50, power), false, power);
			}
			case LAG -> FateStates.begin(p, v, S.LAG, t, false, power);
			case HANDCUFFS -> {
				LivingEntity other = nearest(p, v, 12, e -> e != v && e != p && (Handhelds.enemy(p, e) || e instanceof Player));
				if (other == null || FateCards.boss(v)) {
					FateCards.hurt(p, v, AuraConfig.FATE_CARD_BOSS_DAMAGE * power);
					break;
				}
				FateStates.begin(p, v, S.CUFFED, time(v, 160, 120, power), false, power, other);
				sound(v, AuraSounds.FATE_CUFFS.value(), 1.2f, 1.0f);
			}

			case REFUND -> {
				double back = v == p ? 4 : owed(p, v);
				FateCards.hurt(p, v, Mth.clamp(back, AuraConfig.FATE_CARD_REFUND_LEAST, AuraConfig.FATE_CARD_REFUND_MOST) * power);
				sound(v, AuraSounds.FATE_REGISTER.value(), 1.0f, 1.0f);
			}
			case GLASS_CANNON -> {
				FateStates.begin(p, v, S.GLASS, t, false, power);
				sound(v, AuraSounds.GLASS_PLACE.value(), 1.2f, 1.4f);
			}
			case BORROWED_TALENT -> {
				List<Ability> all = Elementalist.attacks();
				if (v.distanceToSqr(p) > 25) all.retainAll(FAR);
				Ability a = all.get(p.getRandom().nextInt(all.size()));
				Fate.say(p, a.displayName + "!", card.rgb);
				if (v != p && castAt(p, v, a)) orElse(p, v, power);
				else FateCards.hurt(p, v, AuraConfig.FATE_CARD_BOSS_DAMAGE * power);
			}
			case PRIVATE_MATTER -> {
				if (v == p) break;
				int ticks = (int) (AuraConfig.FATE_CARD_PRIVATE_TICKS * power);
				FateStates.begin(p, v, S.PRIVATE, ticks, false, power, p);
				FateStates.begin(p, p, S.PRIVATE, ticks, false, power, v);
				sound(v, AuraSounds.WOOL_PLACE.value(), 1.2f, 0.6f);
				Fate.say(p, "Just you and them now.", card.rgb);
				if (v instanceof ServerPlayer q) Fate.say(q, "Just you and " + p.getGameProfile().getName() + " now.", card.rgb);
			}
			case MIDAS -> {
				FateStates.begin(p, v, S.GOLDEN, t, false, power);
				sound(v, AuraSounds.FATE_MIDAS.value(), 1.2f, 1.0f);
			}
			case SPOTLIGHT -> {
				FateStates.begin(p, v, S.SPOTLIGHT, time(v, 200, 160, power), false, power);
				sound(v, AuraSounds.FATE_SPOTLIGHT.value(), 1.2f, 1.0f);
			}
			case FAKE_NEWS -> {
				news(p, v);
				FateStates.begin(p, v, S.FLOORED, hold, false, power);
			}
			case WEATHER_GIRL -> FateStates.begin(p, v, S.CLOUD, time(v, 160, 130, power), false, power);
			case REVERSE -> {
				Ability last = v == p ? null : FateStates.lastCast(v);
				if (last != null && BlackMage.stealable(last, null) && castAt(p, v, last)) {
					Fate.say(p, "Their own " + last.displayName + "!", card.rgb);
					orElse(p, v, power);
					break;
				}
				var own = v.getAttribute(Attributes.ATTACK_DAMAGE);
				FateCards.hurt(p, v, Mth.clamp(own == null ? 4 : own.getValue() * 1.2, 4, 12) * power);
				sound(v, AuraSounds.PLAYER_ATTACK_CRIT.value(), 1.0f, 0.8f);
			}
			case JOKER -> {
				Card a = any(p, null), b = any(p, a);
				if (AuraFx.ready(p, "fate_joker", 4)) sound(p, AuraSounds.FATE_JOKER.value(), 1.0f, 1.0f);
				Fate.say(p, a.title + " + " + b.title, card.rgb);
				FateCards.thrown(p, v, a, power);
				FateCards.thrown(p, v, b, power);
			}
			case ENCORE -> {
				Card a = again(p);
				if (AuraFx.ready(p, "fate_encore", 4)) sound(p, AuraSounds.FATE_ENCORE.value(), 1.0f, 1.0f);
				Fate.say(p, a.title + ", again!", card.rgb);
				FateCards.thrown(p, v, a, power * AuraConfig.FATE_CARD_ENCORE_POWER);
			}
			case BLANK -> {
				sound(v, AuraSounds.FATE_NOTHING.value(), 1.0f, 1.0f);
				Fate.say(p, "Nothing. Really nothing.", 0x9A94A8);
			}
			default -> {
			}
		}
	}

	static void play(ServerPlayer p, Card card, double power) {
		int t = (int) (AuraConfig.FATE_CARD_STATE_SELF_TICKS * power);
		ServerLevel level = p.serverLevel();
		switch (card) {
			case COW_WEATHER -> FateGuests.cows(p, p, power, true);
			case LOOT_DROP -> {
				Vec3 at = FateCards.ground(level, p, FateCards.clear(level, p, p.position().add(p.getViewVector(1).multiply(1, 0, 1).normalize().scale(1.8))));
				FateCards.dropAt(p, at, "minecraft:chest", 12, 24, down -> {
					Fate.sound(level, down, AuraSounds.CHEST_OPEN.value(), 1.0f, 1.0f);
					AuraFx.burst(level, down.x, down.y + 1, down.z, ParticleTypes.WAX_ON, 16, 0.3, 0.2);
					for (ItemStack s : loot(p)) net.minecraft.world.level.block.Block.popResource(level, net.minecraft.core.BlockPos.containing(down.x, down.y + 1, down.z), s);
				});
			}
			case FISH_FORECAST -> FateStates.begin(p, p, S.SALMON, 80, true, power);
			case FAN_CLUB -> FateGuests.fans(p, p, power, true);
			case CREEPER_HUG -> FateGuests.creeper(p, p, power, true);
			case GOAT -> {
				FateStates.begin(p, p, S.HORNS, t, true, power);
				sound(p, AuraSounds.GOAT_HORN_BREAK.value(), 1.2f, 1.0f);
				Fate.say(p, "Your next " + AuraConfig.FATE_CARD_GOAT_HITS + " hits ram.", card.rgb);
			}
			case BEES -> FateGuests.bees(p, p, power, true);
			case LAWYER -> FateGuests.lawyer(p, p, power, true);
			case TWIN -> FateGuests.twin(p, p, power, true);

			case POCKET_SIZE -> {
				sound(p, AuraSounds.PUFFER_FISH_BLOW_OUT.value(), 1.0f, 1.5f);
				FateStates.begin(p, p, S.POCKET, t, true, power);
			}
			case BIG_BONED -> {
				sound(p, AuraSounds.PUFFER_FISH_BLOW_UP.value(), 1.0f, 0.6f);
				FateStates.begin(p, p, S.BIG, t, true, power);
			}
			case RUBBER -> {
				sound(p, AuraSounds.SLIME_SQUISH.value(), 1.2f, 1.0f);
				FateStates.begin(p, p, S.RUBBER, t, true, power);
			}
			case BUTTERFINGERS -> {
				FateStates.begin(p, p, S.BUTTER, AuraConfig.FATE_CARD_BLADE_HITS * 9 + 14, true, power);
				BLADES.add(new Blade(p, power));
				sound(p, AuraSounds.TRIDENT_THROW.value(), 1.0f, 1.2f);
			}
			case STATUE -> {
				FateStates.begin(p, p, S.STATUE, (int) (AuraConfig.FATE_CARD_STATUE_SELF_TICKS * power), true, power);
				sound(p, AuraSounds.STONE_PLACE.value(), 1.3f, 0.6f);
			}
			case MIRROR_WORLD -> {
				FateStates.begin(p, p, S.MIRROR, t, true, power);
				sound(p, AuraSounds.ILLUSIONER_MIRROR_MOVE.value(), 1.0f, 1.2f);
			}
			case HICCUPS -> FateStates.begin(p, p, S.HICCUPS, t, true, power);
			case TREADMILL -> {
				FateStates.begin(p, p, S.TREADMILL, t, true, power);
				sound(p, AuraSounds.FATE_TREADMILL.value(), 1.0f, 1.0f);
			}
			case ELEVATOR_MUSIC -> {
				FateStates.begin(p, p, S.FLOAT, (int) (100 * power), true, power);
				Fate.say(p, "Sneak to get out.", card.rgb);
			}

			case YESTERDAY -> {
				Past then = before(p);
				if (then == null) break;
				travel(p, then.at);
				if (then.health > p.getHealth()) p.setHealth(Math.min(p.getMaxHealth(), then.health));
			}
			case DOOR -> {
				Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
				HitResult hit = level.clip(new ClipContext(eye, eye.add(look.scale(AuraConfig.FATE_CARD_DOOR_RANGE)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
				Vec3 to = fit(p, hit.getLocation().subtract(look.scale(0.45)));
				if (to == null) {
					Fate.say(p, "No room for a door there.", 0x9A94A8);
					break;
				}
				door(p, p.position(), p.getYRot(), 16);
				door(p, to, p.getYRot(), 20);
				AuraFx.later(p.getServer(), 6, () -> {
					if (p.isAlive() && p.level() == level) FateStates.go(p, to);
				});
			}
			case TRADING_PLACES -> {
				LivingEntity other = nearest(p, p, 20, e -> e != p && !FateCards.boss(e) && !Rooted.isRooted(e) && p.getRandom().nextInt(3) > 0);
				if (other == null) Fate.say(p, "Nobody to trade with.", 0x9A94A8);
				else swap(p, other);
			}
			case SHORT_TRIP -> {
				sound(p, AuraSounds.CHORUS_FRUIT_TELEPORT.value(), 1.0f, 0.8f);
				AuraFx.particles(level, ParticleTypes.POOF, p.getX(), p.getY() + 1, p.getZ(), 20, 0.3, 0.6, 0.3, 0.03);
				FateStates.begin(p, p, S.GONE, 60, true, power);
			}
			case LAG -> FateStates.begin(p, p, S.LAG, t, true, power);
			case HANDCUFFS -> {
				LivingEntity other = nearest(p, p, 16, e -> e instanceof Player && e != p && Light.friend(p, e));
				// no friend about: whoever is near pays half of it
				if (other == null) other = nearest(p, p, 16, e -> Handhelds.enemy(p, e) && !FateCards.isDelivered(e));
				if (other == null) {
					Fate.say(p, "Nobody to be tied to.", 0x9A94A8);
					break;
				}
				FateStates.begin(p, p, S.CUFFED, t, true, power, other);
				sound(p, AuraSounds.FATE_CUFFS.value(), 1.2f, 1.0f);
			}

			case REFUND -> {
				double all = 0;
				for (Hurt h : HURTS.getOrDefault(p.getUUID(), new ArrayDeque<>())) all += h.amount;
				p.heal((float) (Mth.clamp(all, AuraConfig.FATE_CARD_REFUND_LEAST, AuraConfig.FATE_CARD_REFUND_MOST) * power));
				HURTS.remove(p.getUUID());
				sound(p, AuraSounds.FATE_REGISTER.value(), 1.0f, 1.0f);
				AuraFx.particles(level, ParticleTypes.HEART, p.getX(), p.getY() + 1.6, p.getZ(), 6, 0.4, 0.3, 0.4, 0);
			}
			case GLASS_CANNON -> {
				FateStates.begin(p, p, S.GLASS, t, true, power);
				sound(p, AuraSounds.GLASS_PLACE.value(), 1.2f, 1.4f);
			}
			case BORROWED_TALENT -> {
				Ability a = talent(p);
				Fate.lend(p, a);
				sound(p, AuraSounds.ILLUSIONER_CAST_SPELL.value(), 0.8f, 1.4f);
			}
			case PRIVATE_MATTER -> {
				FateStates.begin(p, p, S.PRIVATE, (int) (80 * power), true, power);
				sound(p, AuraSounds.WOOL_PLACE.value(), 1.2f, 0.6f);
			}
			case MIDAS -> {
				FateStates.begin(p, p, S.MIDAS, t, true, power);
				sound(p, AuraSounds.FATE_MIDAS.value(), 1.0f, 1.0f);
			}
			case SPOTLIGHT -> {
				FateStates.begin(p, p, S.SPOTLIGHT, t, true, power);
				sound(p, AuraSounds.FATE_SPOTLIGHT.value(), 1.2f, 1.0f);
			}
			case FAKE_NEWS -> {
				news(p, p);
				FateStates.begin(p, p, S.UNSEEN, (int) (100 * power), true, power);
			}
			case WEATHER_GIRL -> FateStates.begin(p, p, S.SUN, t, true, power);
			case REVERSE -> {
				FateStates.begin(p, p, S.REVERSE, t + 60, true, power);
				sound(p, AuraSounds.ENDER_EYE_DEATH.value(), 1.0f, 1.4f);
			}
			case JOKER -> {
				Card a = any(p, null), b = any(p, a);
				if (AuraFx.ready(p, "fate_joker", 4)) sound(p, AuraSounds.FATE_JOKER.value(), 1.0f, 1.0f);
				Fate.say(p, a.title + " + " + b.title, card.rgb);
				FateCards.play(p, a, power);
				FateCards.play(p, b, power);
			}
			case ENCORE -> {
				Card a = again(p);
				if (AuraFx.ready(p, "fate_encore", 4)) sound(p, AuraSounds.FATE_ENCORE.value(), 1.0f, 1.0f);
				Fate.say(p, a.title + ", again!", card.rgb);
				FateCards.play(p, a, power * AuraConfig.FATE_CARD_ENCORE_POWER);
			}
			case BLANK -> {
				List<Card> all = new ArrayList<>(List.of(Card.values()));
				all.remove(Card.BLANK);
				Fate.choose(p, all);
			}
			default -> {
			}
		}
	}

	// ---------------------------------------------------------------
	// Helpers of the cards
	// ---------------------------------------------------------------

	private static Card any(ServerPlayer p, Card not) {
		while (true) {
			Card c = Card.values()[p.getRandom().nextInt(Card.values().length)];
			if (c != not && c != Card.JOKER && c != Card.ENCORE && c != Card.BLANK) return c;
		}
	}

	private static Card again(ServerPlayer p) {
		Card last = Fate.lastUsed(p);
		return last == null ? any(p, null) : last;
	}

	/** The Elementalist's pool: every one of them works as a single tap. */
	private static Ability talent(ServerPlayer p) {
		List<Ability> pool = Elementalist.pool();
		return pool.get(p.getRandom().nextInt(pool.size()));
	}

	static boolean cast(ServerPlayer p, Ability a) {
		long now = p.getServer().getTickCount();
		boolean fired = BlackMage.borrowedCast(p, a, now, CastMode.TAP);
		if (fired) BlackMage.borrowRelease(p, now);
		return fired;
	}

	/** Of the attacks a Borrowed Talent can be, the ones that reach further than a few blocks. */
	private static final java.util.Set<Ability> FAR = java.util.EnumSet.of(Ability.FIREBALL, Ability.ENTANGLEMENT, Ability.QUAKE);

	/** The borrowed cast can miss them; the card does not: two seconds later they take its own hit if nothing else got them. */
	private static void orElse(ServerPlayer p, LivingEntity v, double power) {
		float was = v.getHealth();
		AuraFx.later(p.getServer(), 40, () -> {
			if (p.isRemoved() || !v.isAlive() || v.level() != p.level() || v.getHealth() < was - 0.5f) return;
			FateCards.hurt(p, v, AuraConfig.FATE_CARD_BOSS_DAMAGE * power);
		});
	}

	/** The same, aimed at them wherever the dealer looks by now. */
	private static boolean castAt(ServerPlayer p, LivingEntity v, Ability a) {
		float yaw = p.getYRot(), pitch = p.getXRot(), head = p.yHeadRot;
		Vec3 way = AuraFx.chest(v).subtract(p.getEyePosition());
		p.setYRot((float) (Mth.atan2(way.z, way.x) * Mth.RAD_TO_DEG) - 90);
		p.setXRot((float) -(Mth.atan2(way.y, way.horizontalDistance()) * Mth.RAD_TO_DEG));
		p.yHeadRot = p.getYRot();
		try {
			return cast(p, a);
		} finally {
			p.setYRot(yaw);
			p.setXRot(pitch);
			p.yHeadRot = head;
		}
	}

	private static List<ItemStack> loot(ServerPlayer p) {
		var r = p.getRandom();
		List<ItemStack> all = new ArrayList<>(List.of(new ItemStack(Items.COOKED_BEEF, 2), new ItemStack(Items.BREAD, 3), new ItemStack(Items.ARROW, 6), new ItemStack(Items.GOLDEN_CARROT, 1),
				PotionContents.createItemStack(Items.POTION, Potions.HEALING), PotionContents.createItemStack(Items.POTION, Potions.SWIFTNESS), PotionContents.createItemStack(Items.SPLASH_POTION, Potions.REGENERATION)));
		List<ItemStack> out = new ArrayList<>();
		for (int i = 0; i < 2; i++) out.add(all.remove(r.nextInt(all.size())));
		return out;
	}

	private static LivingEntity nearest(ServerPlayer p, LivingEntity from, double r, java.util.function.Predicate<LivingEntity> which) {
		LivingEntity found = null;
		for (LivingEntity e : p.level().getEntitiesOfClass(LivingEntity.class, from.getBoundingBox().inflate(r), e -> e.isAlive() && !e.isSpectator() && !(e instanceof ArmorStand) && !FateCards.isDelivered(e) && which.test(e))) {
			if (found == null || e.distanceToSqr(from) < found.distanceToSqr(from)) found = e;
		}
		return found;
	}

	/** Both keep their look; whoever does not fit where the other stood stays a little higher. */
	private static void swap(ServerPlayer p, LivingEntity v) {
		Vec3 a = p.position(), b = v.position(), forV = fit(v, a), forP = fit(p, b);
		if (forV == null || forP == null) {
			Fate.say(p, "No room to trade.", 0x9A94A8);
			return;
		}
		for (Vec3 at : new Vec3[]{a, b}) AuraFx.particles(p.serverLevel(), ParticleTypes.REVERSE_PORTAL, at.x, at.y + 1, at.z, 24, 0.3, 0.6, 0.3, 0.05);
		FateStates.go(v, forV);
		FateStates.go(p, forP);
		Fate.sound(p.serverLevel(), a, AuraSounds.ENDERMAN_TELEPORT.value(), 1.0f, 1.2f);
		Fate.sound(p.serverLevel(), b, AuraSounds.ENDERMAN_TELEPORT.value(), 1.0f, 0.8f);
	}

	/** Where {@code e} fits at or a little above/below {@code at}, null = nowhere. */
	static Vec3 fit(LivingEntity e, Vec3 at) {
		for (double up : new double[]{0, 0.3, 0.6, 1, -0.5, -1, 1.5, 2, -1.7}) {
			Vec3 to = at.add(0, up, 0);
			if (e.level().noCollision(e, e.getBoundingBox().move(to.subtract(e.position())))) return to;
		}
		return null;
	}

	/** Somewhere on the ground between {@code from} and {@code to} blocks away that they can be sent to; where they are if there is none. */
	private static Vec3 near(LivingEntity v, double from, double to) {
		var r = v.getRandom();
		for (int i = 0; i < 16; i++) {
			double a = r.nextDouble() * Math.PI * 2, far = Mth.lerp(r.nextDouble(), from, to);
			Vec3 at = v.position().add(Math.cos(a) * far, 3, Math.sin(a) * far);
			if (!v.level().hasChunkAt(net.minecraft.core.BlockPos.containing(at))) continue;
			HitResult down = v.level().clip(new ClipContext(at, at.add(0, -9, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, v));
			if (down.getType() == HitResult.Type.MISS || !v.level().getFluidState(net.minecraft.core.BlockPos.containing(down.getLocation())).isEmpty()) continue;
			Vec3 fits = fit(v, down.getLocation());
			if (fits != null) return fits;
		}
		return v.position();
	}

	private static void door(ServerPlayer p, Vec3 at, float yaw, int ticks) {
		NetworkHandler.sendFxTracking(p, FxPacket.FATE, p.getId(), String.format(Locale.ROOT, "door,%.3f,%.3f,%.3f,%.2f,%d", at.x, at.y, at.z, yaw, ticks));
		Fate.sound(p.serverLevel(), at, AuraSounds.FATE_DOOR.value(), 1.2f, 1.0f);
	}

	private static void travel(LivingEntity v, Vec3 to) {
		Vec3 from = v.position();
		ServerLevel level = (ServerLevel) v.level();
		for (int i = 0; i <= 12; i++) {
			Vec3 at = from.lerp(to, i / 12.0);
			AuraFx.particles(level, AuraFx.dust(FateCards.Card.YESTERDAY.rgb, 1.0f), at.x, at.y + 1, at.z, 2, 0.15, 0.4, 0.15, 0);
		}
		Fate.sound(level, from, AuraSounds.ENDERMAN_TELEPORT.value(), 0.8f, 0.6f);
		FateStates.go(v, to);
		Fate.sound(level, to, AuraSounds.NOTE_BLOCK_CHIME.value(), 1.0f, 0.7f);
	}

	private static final String[] NEWS = {"%s was slain by a rubber duck", "%s tripped over a pebble and never got up", "%s argued with a goat. The goat won", "%s forgot how to breathe",
			"%s was squashed by their own ego", "%s read the terms and conditions", "%s tried to pet a creeper", "%s died of old age"};

	/** Only who is near hears it: chat for everyone would get old. */
	private static void news(ServerPlayer p, LivingEntity v) {
		String line = NEWS[p.getRandom().nextInt(NEWS.length)];
		int cut = line.indexOf("%s");
		sound(v, AuraSounds.FATE_NEWS.value(), 1.2f, 1.0f);
		Component text = Component.literal(line.substring(0, cut)).append(v.getDisplayName()).append(line.substring(cut + 2));
		for (Player q : p.level().players()) if (q.distanceToSqr(v) < 64 * 64) q.sendSystemMessage(text);
	}

	// ---------------------------------------------------------------
	// Butterfingers on yourself: the weapon fights alone
	// ---------------------------------------------------------------

	private static final class Blade {
		final ServerPlayer p;
		final double power;
		final float hit;
		Vec3 at;
		int t, left = AuraConfig.FATE_CARD_BLADE_HITS;
		LivingEntity last;

		Blade(ServerPlayer p, double power) {
			this.p = p;
			this.power = power;
			at = AuraFx.chest(p);
			hit = (float) Mth.clamp(p.getAttributeValue(Attributes.ATTACK_DAMAGE) * 0.4, 2, 4);
		}
	}

	private static final List<Blade> BLADES = new ArrayList<>();

	private static boolean tick(Blade b) {
		if (b.p.isRemoved() || !b.p.isAlive() || !FateStates.has(b.p, S.BUTTER)) return true;
		if (b.t++ % 9 != 0) return false;
		LivingEntity v = null;
		double best = Double.MAX_VALUE;
		if (b.left-- > 0) for (LivingEntity e : Handhelds.enemies(b.p, b.p.serverLevel(), AuraFx.chest(b.p), 11)) {
			// never the same one twice in a row while there is another
			double d = e.distanceToSqr(b.at) + (e == b.last ? 400 : 0);
			if (FateCards.isDelivered(e) || d >= best) continue;
			best = d;
			v = e;
		}
		if (v == null) {
			NetworkHandler.sendFxTracking(b.p, FxPacket.FATE, b.p.getId(), "blade,back");
			AuraFx.later(b.p.getServer(), 8, () -> {
				FateStates.end(b.p, S.BUTTER);
				sound(b.p, AuraSounds.TRIDENT_RETURN.value(), 0.8f, 1.3f);
			});
			return true;
		}
		b.at = AuraFx.chest(v);
		b.last = v;
		LivingEntity hit = v;
		NetworkHandler.sendFxTracking(b.p, FxPacket.FATE, b.p.getId(), String.format(Locale.ROOT, "blade,%.3f,%.3f,%.3f", b.at.x, b.at.y, b.at.z));
		AuraFx.later(b.p.getServer(), 6, () -> {
			if (!hit.isAlive() || b.p.isRemoved()) return;
			FateCards.sting(b.p, hit, b.hit * b.power);
			sound(hit, AuraSounds.PLAYER_ATTACK_SWEEP.value(), 0.9f, 1.3f);
			AuraFx.particles(b.p.serverLevel(), ParticleTypes.SWEEP_ATTACK, hit.getX(), hit.getY() + hit.getBbHeight() / 2, hit.getZ(), 1, 0, 0, 0, 0);
		});
		return false;
	}

	// ---------------------------------------------------------------
	// Yesterday and Refund: what was
	// ---------------------------------------------------------------

	private record Past(Vec3 at, float health, net.minecraft.world.level.Level level) {
	}

	private record Hurt(UUID by, float amount, int tick) {
	}

	/** Everyone near a Fate player, two spots a second, ten seconds back. */
	private static final Map<LivingEntity, ArrayDeque<Past>> PAST = new HashMap<>();
	private static final Map<UUID, ArrayDeque<Hurt>> HURTS = new HashMap<>();
	private static final int KEPT = 20;

	/** Where they were ten seconds ago (or as far back as anyone looked), if that is still a place to stand and not a world away. */
	private static Past before(LivingEntity v) {
		var way = PAST.get(v);
		if (way == null) return null;
		for (Past x : way) {
			if (x.level != v.level() || x.at.distanceToSqr(v.position()) > 40 * 40) continue;
			Vec3 to = fit(v, x.at);
			if (to != null) return new Past(to, x.health, x.level);
		}
		return null;
	}

	/** AuraPoints.onDamagePre: a hit that got through. */
	static void hurtBy(ServerPlayer p, float amount, DamageSource source) {
		if (amount <= 0 || AuraState.get(p.getServer()).getOrCreate(p.getUUID()).aura != AuraType.FATE) return;
		var all = HURTS.computeIfAbsent(p.getUUID(), k -> new ArrayDeque<>());
		all.addLast(new Hurt(source.getEntity() == null ? null : source.getEntity().getUUID(), Math.min(amount, p.getHealth()), p.getServer().getTickCount()));
		if (all.size() > 60) all.removeFirst();
	}

	private static double owed(ServerPlayer p, LivingEntity v) {
		double all = 0;
		for (Hurt h : HURTS.getOrDefault(p.getUUID(), new ArrayDeque<>())) if (v.getUUID().equals(h.by)) all += h.amount;
		return all;
	}

	static void tickAll(MinecraftServer server) {
		if (!BLADES.isEmpty()) for (Blade b : List.copyOf(BLADES)) if (tick(b)) BLADES.remove(b);
		int now = server.getTickCount();
		if (now % 10 != 0) return;
		if (!HURTS.isEmpty()) {
			for (Iterator<ArrayDeque<Hurt>> it = HURTS.values().iterator(); it.hasNext(); ) {
				var all = it.next();
				while (!all.isEmpty() && now - all.peekFirst().tick > 200) all.removeFirst();
				if (all.isEmpty()) it.remove();
			}
		}
		java.util.Set<LivingEntity> seen = new java.util.HashSet<>();
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			if (!p.isAlive() || AuraState.get(server).getOrCreate(p.getUUID()).aura != AuraType.FATE) continue;
			seen.addAll(p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(28), e -> e.isAlive() && !(e instanceof ArmorStand) && !FateCards.isDelivered(e)));
		}
		for (LivingEntity e : seen) note(e);
		if (!PAST.isEmpty()) PAST.keySet().removeIf(e -> !e.isAlive() || e.isRemoved() || !seen.contains(e) && now % 200 == 0);
	}

	private static void note(LivingEntity e) {
		var way = PAST.computeIfAbsent(e, k -> new ArrayDeque<>());
		way.addLast(new Past(e.position(), e.getHealth(), e.level()));
		if (way.size() > KEPT) way.removeFirst();
	}

	static void forget(ServerPlayer p) {
		BLADES.removeIf(b -> b.p == p);
		PAST.remove(p);
		HURTS.remove(p.getUUID());
	}

	static void clearAll() {
		BLADES.clear();
		PAST.clear();
		HURTS.clear();
	}

	/** DEV ONLY: what a thrown Borrowed Talent can be, and one of them cast. */
	public static List<Ability> devTalents() {
		return Elementalist.attacks();
	}

	public static boolean devCastAt(ServerPlayer p, LivingEntity v, Ability a) {
		return castAt(p, v, a);
	}

	/** DEV ONLY. */
	public static void devNote(LivingEntity e) {
		note(e);
	}
}
