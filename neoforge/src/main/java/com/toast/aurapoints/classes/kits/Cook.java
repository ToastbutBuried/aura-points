package com.toast.aurapoints.classes.kits;

import com.toast.aurapoints.classes.core.Aura;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.classes.core.MovesApi;
import com.toast.aurapoints.classes.core.Net;
import com.toast.aurapoints.classes.core.Store;
import com.toast.aurapoints.classes.moves.Move;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Cooks dishes from real food and tosses them to friends. The pots: {@link CookPots}, what goes in: {@link CookFood}. */
final class Cook extends ClassKit {
	static final List<PlayerClass.Feat> FEATS = List.of(
			new PlayerClass.Feat("feed", "Feed a friend", 5, "Prank Dish"),
			new PlayerClass.Feat("dishes", "Cook different dishes", 5, "Feast"));

	private record Flight(CookFood.Dish dish, LivingEntity to, long at) {
	}

	@Nullable
	private CookPots.Pot pot;
	private final List<Flight> flying = new ArrayList<>();
	private final Map<Integer, Long> bonked = new HashMap<>();
	/** Whom this cook fed when: the same friend over and over is one feat. */
	private final Map<java.util.UUID, Long> fed = new HashMap<>();
	private long ready;
	private final CookPan pan = new CookPan(this);

	CookPan pan() {
		return pan;
	}

	private void fed(Player who) {
		Long last = fed.get(who.getUUID());
		if (last != null && now() - last < 1200) return;
		fed.put(who.getUUID(), now());
		feat("feed", 1);
	}

	@Nullable
	CookPots.Pot pot() {
		return pot;
	}

	@Override
	public List<String> moves() {
		return List.of(
				"Right click a campfire, food in hand|Into the pot, up to 3. Raw food: sneak|1",
				"Right click the fire, empty hand|Done. A short wait does it too|1",
				"Empty hand + right click a friend|Toss them a dish|1",
				"Sneak + right click the air|Eat a dish yourself|1",
				"Three kinds in the pot|A fourth piece fits, if it is the missing kind|1",
				"Left click with an empty bowl|Bonk|1",
				"Right click with an empty bowl|Pan up: arrows from the front fall down|1",
				"Cook, then hit with the bowl|The pan is hot: it burns for a while|1",
				"Left click a staggered enemy, empty bowl|Finisher: a huge bonk|1",
				"Rotten food|A dish for your enemies|2",
				"Friends put food in too|A feast for everybody around|3");
	}

	@Override
	protected void start() {
		sendMine();
	}

	@Override
	protected void stop() {
		if (pot != null) {
			CookPots.Pot x = pot;
			pot = null;
			CookPots.giveBack(x);
		}
		// what is still in the air was not eaten
		for (Flight f : flying) keep(f.dish);
		flying.clear();
		pan.stop();
	}

	@Override
	protected void tick() {
		if (pot != null) tickPot();
		pan.tick();
		for (Flight f : new ArrayList<>(flying)) {
			if (now() < f.at) continue;
			flying.remove(f);
			arrive(f);
		}
		if (now() % 20 == 0) {
			credit();
			bonked.values().removeIf(t -> t <= now());
		}
	}

	@Override
	protected float resource() {
		ItemStack hand = player.getMainHandItem();
		int n = dishes().size();
		// with a tool or a block in the hand nobody thinks of soup
		if (n == 0 || !hand.isEmpty() && !hand.is(Items.BOWL) && hand.getFoodProperties(player) == null) return -1;
		return Math.min(1, n / (float) most());
	}

	@Override
	protected void input(String action, CompoundTag t) {
		switch (action) {
			case "add" -> CookPots.put(player, BlockPos.of(t.getLong("pos")));
			case "done" -> {
				if (pot != null && pot.doneAt < 0 && pot.pos.equals(BlockPos.of(t.getLong("pos"))) && player.canInteractWithBlock(pot.pos, 1)) {
					pot.doneAt = now() + stir();
					MovesApi.impl.showMove(player, Move.STIR, null);
					CookPots.send(pot, true);
				}
			}
			case "toss" -> {
				if (player.level().getEntity(t.getInt("id")) instanceof LivingEntity e) toss(e);
			}
			case "eat" -> eat();
			case "bonk" -> {
				if (tryFinish(MovesApi.impl.aimed(player))) return;
				if (player.level().getEntity(t.getInt("id")) instanceof LivingEntity e) bonk(e);
			}
			case "pan" -> {
				if (now() >= ready - 2) pan.up();
			}
			default -> {
			}
		}
	}

	private void play(Vec3 at, SoundEvent s, float volume, float pitch) {
		player.serverLevel().playSound(null, at.x, at.y, at.z, s, SoundSource.PLAYERS, volume, pitch * (0.96f + player.getRandom().nextFloat() * 0.08f));
	}

	private void say(String s) {
		tell(player, s);
	}

	/** A cook has a line of their own under the crosshair (the action bar would lie right on it), others the action bar. */
	static void tell(ServerPlayer p, String s) {
		if (Classes.kit(p, Cook.class) == null) {
			p.displayClientMessage(Component.literal(s), true);
			return;
		}
		CompoundTag t = new CompoundTag();
		t.putString("s", s);
		Net.send(p, "cooksay", t);
	}

	// ---- the pot

	int most() {
		return Math.max(1, AuraConfig.COOK_DISHES);
	}

	int stir() {
		return Math.max(1, AuraConfig.COOK_STIR_TICKS);
	}

	/** More fit in while friends stand around (level 3). */
	int pieces(CookPots.Pot x) {
		return Math.max(1, level() >= 3 && !x.prank() && !guests(x).isEmpty() ? Math.max(AuraConfig.COOK_PIECES, AuraConfig.COOK_FEAST_PIECES) : AuraConfig.COOK_PIECES);
	}

	/** Full, but the one missing kind would still fit in. */
	boolean waits(CookPots.Pot x) {
		return x.pieces.size() == pieces(x) && x.missing() >= 0;
	}

	boolean room(CookPots.Pot x, int kind) {
		return x.pieces.size() < pieces(x) || waits(x) && kind == x.missing();
	}

	private List<ServerPlayer> guests(CookPots.Pot x) {
		double r = Math.max(1, AuraConfig.COOK_FEAST_RANGE);
		return x.level.getPlayers(o -> o != player && o.isAlive() && !o.isSpectator() && o.position().distanceToSqr(x.top()) <= r * r && Aura.friendly(player, o));
	}

	void begin(CookPots.Pot x) {
		pot = x;
	}

	private void tickPot() {
		CookPots.Pot x = pot;
		String why = !CookPots.burns(x.level, x.pos) ? "The fire is out" : player.level() != x.level || player.position().distanceToSqr(x.top()) > Mth.square(Math.max(4, AuraConfig.COOK_LEAVE_RANGE)) ? "You left the pot" : null;
		if (why != null || x.pieces.isEmpty()) {
			pot = null;
			CookPots.giveBack(x);
			if (why != null) {
				say(why + ". The food is back in your pockets");
				play(x.top(), SoundEvents.FIRE_EXTINGUISH, 0.4f, 1.4f);
			}
			return;
		}
		boolean feast = level() >= 3 && !x.prank() && !guests(x).isEmpty();
		if (x.doneAt < 0 && now() - x.last >= Math.max(1, feast ? AuraConfig.COOK_FEAST_PAUSE_TICKS : waits(x) ? AuraConfig.COOK_SPECIAL_PAUSE_TICKS : AuraConfig.COOK_PAUSE_TICKS)) {
			x.doneAt = now() + stir();
			CookPots.send(x, true);
		}
		if (now() % 6 == 0) {
			Vec3 at = x.top();
			Aura.particles(x.level, x.prank() ? ParticleTypes.ITEM_SLIME : ParticleTypes.SPLASH, at.x, at.y, at.z, 2, 0.12, 0.02, 0.12, 0.02);
			Aura.particles(x.level, ParticleTypes.POOF, at.x, at.y + 0.1, at.z, 1, 0.08, 0.05, 0.08, 0.01);
		}
		if (now() % 20 == 0) CookPots.send(x, true);
		if (x.doneAt >= 0 && now() >= x.doneAt) finish(x);
	}

	private void finish(CookPots.Pot x) {
		pot = null;
		int[] n = new int[5];
		int nutrition = 0;
		float saturation = 0;
		boolean shared = false;
		for (CookPots.Piece p : x.pieces) {
			n[p.kind()]++;
			shared |= !p.owner().equals(player.getUUID());
			var f = p.stack().getFoodProperties(player);
			if (f == null || p.kind() == CookFood.PRANK) continue;
			nutrition += f.nutrition();
			saturation += f.saturation();
		}
		CookPots.take(x);
		CookFood.Dish d = new CookFood.Dish(n, nutrition, saturation);
		Vec3 at = x.top();
		discover(d);
		pan.heat();
		if (d.special()) {
			play(at, SoundEvents.NOTE_BLOCK_CHIME.value(), 0.8f, 1.2f);
			Aura.particles(x.level, ParticleTypes.WAX_ON, at.x, at.y + 0.3, at.z, 14, 0.3, 0.25, 0.3, 0.5);
		}
		play(at, SoundEvents.BREWING_STAND_BREW, 0.7f, 1.4f);
		play(at, SoundEvents.NOTE_BLOCK_BELL.value(), 0.6f, 1.5f);
		ItemStack icon = new ItemStack(CookFood.icon(d.mask()));
		Aura.particles(x.level, new ItemParticleOption(ParticleTypes.ITEM, icon), at.x, at.y + 0.2, at.z, 14, 0.15, 0.1, 0.15, 0.12);
		if (!shared) {
			keep(d);
			Aura.particles(x.level, d.prank() ? ParticleTypes.ITEM_SLIME : ParticleTypes.HAPPY_VILLAGER, at.x, at.y + 0.3, at.z, 8, 0.3, 0.2, 0.3, 0);
			say(d.label() + " is ready");
			return;
		}
		// everybody gets a plate of the same
		List<ServerPlayer> all = new ArrayList<>(guests(x));
		if (player.position().distanceToSqr(at) <= Mth.square(AuraConfig.COOK_FEAST_RANGE + 2)) all.add(player);
		for (ServerPlayer o : all) {
			fly(at, o, d, 8);
			boolean good = useful(d, o);
			serve(d, o, Math.max(1, AuraConfig.COOK_FEAST_FACTOR));
			tell(o, "Feast: " + d.label());
			if (o != player && good) fed(o);
		}
		play(at, SoundEvents.FIREWORK_ROCKET_TWINKLE, 0.6f, 1.2f);
		Aura.particles(x.level, ParticleTypes.HAPPY_VILLAGER, at.x, at.y + 0.5, at.z, 30, 2, 0.6, 2, 0);
	}

	// ---- dishes: in the player's own tag, so they are there again tomorrow

	private CompoundTag mine() {
		CompoundTag all = Store.of(player), t = all.getCompound("cook");
		all.put("cook", t);
		return t;
	}

	List<CookFood.Dish> dishes() {
		List<CookFood.Dish> l = new ArrayList<>();
		for (Tag x : mine().getList("dishes", Tag.TAG_COMPOUND)) l.add(CookFood.Dish.load((CompoundTag) x));
		return l;
	}

	private void keep(CookFood.Dish d) {
		ListTag l = mine().getList("dishes", Tag.TAG_COMPOUND);
		l.add(d.save());
		mine().put("dishes", l);
		sendMine();
	}

	/** The oldest one of its kind. */
	private int first(boolean prank) {
		List<CookFood.Dish> l = dishes();
		for (int i = 0; i < l.size(); i++) if (l.get(i).prank() == prank) return i;
		return -1;
	}

	private CookFood.Dish out(int i) {
		ListTag l = mine().getList("dishes", Tag.TAG_COMPOUND);
		CookFood.Dish d = CookFood.Dish.load((CompoundTag) l.remove(i));
		mine().put("dishes", l);
		sendMine();
		return d;
	}

	/** What the own client says in its hint line. */
	private void sendMine() {
		CompoundTag t = new CompoundTag();
		int good = first(false), prank = first(true);
		t.putString("g", good < 0 ? "" : dishes().get(good).label());
		t.putString("p", prank < 0 ? "" : dishes().get(prank).label());
		t.putInt("n", dishes().size());
		t.putInt("up", CookPan.upTicks());
		t.putInt("rest", CookPan.restTicks());
		if (!player.hasDisconnected()) Net.send(player, "cookme", t);
	}

	private void discover(CookFood.Dish d) {
		CompoundTag t = mine(), book = t.getCompound("book");
		String key = String.valueOf(d.mask());
		if (!book.contains(key)) player.sendSystemMessage(Component.literal("New in your recipe book: " + d.label()).withStyle(s -> s.withColor(PlayerClass.COOK.color)));
		book.putBoolean(key, true);
		t.put("book", book);
		credit();
	}

	/** Dishes found before the feat was open count as well: there are only so many. */
	private void credit() {
		PlayerClass.Feat f = Classes.next(player, PlayerClass.COOK);
		if (f == null || !f.id().equals("dishes")) return;
		CompoundTag t = mine();
		int have = t.getCompound("book").size(), counted = t.getInt("counted");
		if (have <= counted) return;
		t.putInt("counted", have);
		feat("dishes", have - counted);
	}

	/** For the /class menu: a line per dish, the unknown ones as question marks. */
	static List<String> book(ServerPlayer p) {
		CompoundTag book = Store.of(p).getCompound("cook").getCompound("book");
		List<String> l = new ArrayList<>();
		for (int m : CookFood.book()) l.add(book.contains(String.valueOf(m)) ? CookFood.name(m) + "|" + CookFood.recipe(m) : "???|" + CookFood.hint(m));
		return l;
	}

	// ---- giving

	/** Would this effect be better than what they have? A longer or stronger one always stays. */
	static boolean better(LivingEntity e, Holder<MobEffect> what, int ticks, int amplifier) {
		if (ticks <= 0) return false;
		MobEffectInstance has = e.getEffect(what);
		return has == null || has.getAmplifier() == amplifier && !has.isInfiniteDuration() && has.getDuration() < ticks;
	}

	private record Dose(Holder<MobEffect> what, int ticks, int amplifier) {
	}

	private static List<Dose> doses(CookFood.Dish d, float factor, boolean boss) {
		List<Dose> l = new ArrayList<>();
		int[] seconds = {AuraConfig.COOK_MEAT_SECONDS, AuraConfig.COOK_FISH_SECONDS, AuraConfig.COOK_VEG_SECONDS, AuraConfig.COOK_SWEET_SECONDS};
		List<Holder<MobEffect>> what = List.of(MobEffects.DAMAGE_BOOST, MobEffects.MOVEMENT_SPEED, MobEffects.REGENERATION, MobEffects.JUMP);
		int max = Math.max(1, AuraConfig.COOK_MAX_SECONDS) * 20, longest = 0;
		if (d.special()) factor *= Math.max(1, AuraConfig.COOK_SPECIAL_FACTOR);
		for (int i = 0; i < 4; i++) if (d.n()[i] > 0 && seconds[i] > 0) l.add(new Dose(what.get(i), Math.min(max, Math.round(seconds[i] * 20 * d.n()[i] * factor)), 0));
		for (Dose x : l) longest = Math.max(longest, x.ticks);
		if (d.special() && AuraConfig.COOK_SPECIAL_HEARTS > 0 && longest > 0) l.add(new Dose(MobEffects.ABSORPTION, longest, Math.max(0, AuraConfig.COOK_SPECIAL_HEARTS / 2 - 1)));
		if (d.prank() && AuraConfig.COOK_PRANK_SECONDS > 0) {
			int t = Math.min(max, AuraConfig.COOK_PRANK_SECONDS * 20 * d.n()[CookFood.PRANK]) / (boss ? 2 : 1);
			l.add(new Dose(MobEffects.MOVEMENT_SLOWDOWN, t, boss ? 0 : 1));
			l.add(new Dose(MobEffects.WEAKNESS, t, 0));
		}
		return l;
	}

	private static boolean useful(CookFood.Dish d, LivingEntity e) {
		if (e instanceof ServerPlayer p && !d.prank() && p.getFoodData().needsFood()) return true;
		for (Dose x : doses(d, 1, Aura.boss(e))) if (better(e, x.what, x.ticks, x.amplifier)) return true;
		return false;
	}

	private void serve(CookFood.Dish d, LivingEntity e, float factor) {
		for (Dose x : doses(d, factor, Aura.boss(e))) if (better(e, x.what, x.ticks, x.amplifier)) e.addEffect(new MobEffectInstance(x.what, x.ticks, x.amplifier), player);
		if (e instanceof ServerPlayer p && !d.prank()) p.getFoodData().eat(new net.minecraft.world.food.FoodProperties(d.nutrition(), d.saturation(), true, 1.6f, java.util.Optional.empty(), List.of()));
		Vec3 at = e.getEyePosition().add(e.getLookAngle().scale(0.35)).add(0, -0.15, 0);
		play(at, d.prank() ? SoundEvents.SLIME_ATTACK : SoundEvents.GENERIC_EAT, 0.9f, 1);
		if (d.prank()) play(at, SoundEvents.PANDA_SNEEZE, 0.8f, 0.8f);
		else Aura.later(player.server, 8, () -> play(at, SoundEvents.PLAYER_BURP, 0.5f, 1.1f));
		ServerLevel l = (ServerLevel) e.level();
		Aura.particles(l, new ItemParticleOption(ParticleTypes.ITEM, new ItemStack(CookFood.icon(d.mask()))), at.x, at.y, at.z, 12, 0.1, 0.1, 0.1, 0.08);
		if (d.prank()) Aura.particles(l, ParticleTypes.ITEM_SLIME, at.x, at.y, at.z, 10, 0.2, 0.2, 0.2, 0.05);
		else Aura.particles(l, ParticleTypes.HEART, e.getX(), e.getY() + e.getBbHeight() + 0.3, e.getZ(), 2, 0.2, 0.1, 0.2, 0);
	}

	private boolean handsFree() {
		return player.getMainHandItem().isEmpty() && !HunterGear.acts(player, player.getOffhandItem()) && MovesApi.impl.able(player) && MovesApi.impl.carried(player) == null && now() >= ready - 2;
	}

	private void toss(LivingEntity e) {
		if (e == player || !e.isAlive() || !handsFree()) return;
		boolean friend = e instanceof ServerPlayer && Aura.friendly(player, e);
		if (e instanceof ServerPlayer o && o.isSpectator()) return;
		// a prank is for enemies only: monsters, and whoever hunts players
		if (!friend && !(Aura.enemy(player, e) && (e instanceof Player || e instanceof Enemy || e instanceof Mob m && m.getTarget() instanceof Player))) return;
		int i = first(!friend);
		if (i < 0) {
			if (friend) say(dishes().isEmpty() ? "No dish ready" : "That one is not for friends");
			return;
		}
		Vec3 eye = player.getEyePosition(), to = e.getBoundingBox().getCenter().subtract(eye);
		if (to.length() > AuraConfig.COOK_TOSS_RANGE + 1 || !player.hasLineOfSight(e)) return;
		// roughly where they look: their picture is a little older than ours
		if (to.length() > 2 && to.normalize().dot(player.getLookAngle()) < 0.85) return;
		if (!useful(dishes().get(i), e)) {
			say(e.getName().getString() + " has something better already");
			return;
		}
		CookFood.Dish d = out(i);
		ready = now() + Move.DISH_TOSS.cooldown;
		int ticks = Move.DISH_TOSS.contact + (int) Mth.clamp(to.length() / 0.9, 4, 22);
		flying.add(new Flight(d, e, now() + ticks));
		MovesApi.impl.showMove(player, Move.DISH_TOSS, e);
		player.swing(net.minecraft.world.InteractionHand.MAIN_HAND, false);
		play(eye, SoundEvents.SNOWBALL_THROW, 0.7f, 0.8f);
		play(eye, SoundEvents.DECORATED_POT_HIT, 0.5f, 1.5f);
		fly(null, e, d, ticks);
	}

	/** The picture of a dish on its way, from the hand or from a place. */
	private void fly(@Nullable Vec3 from, LivingEntity to, CookFood.Dish d, int ticks) {
		CompoundTag t = new CompoundTag();
		t.putInt("by", player.getId());
		t.putInt("id", to.getId());
		t.putInt("t", ticks);
		Item icon = CookFood.icon(d.mask());
		t.putString("i", BuiltInRegistries.ITEM.getKey(icon).toString());
		if (from != null) {
			t.putDouble("x", from.x);
			t.putDouble("y", from.y);
			t.putDouble("z", from.z);
		}
		Net.sendTracking(player, "cookfly", t);
	}

	private void arrive(Flight f) {
		LivingEntity e = f.to;
		if (!e.isAlive() || e.isRemoved() || e.level() != player.level() || e.distanceToSqr(player) > Mth.square(AuraConfig.COOK_TOSS_RANGE * 2) || e instanceof ServerPlayer o && o.isSpectator()) {
			keep(f.dish);
			say("Nobody caught it. You have it back");
			return;
		}
		boolean friend = !f.dish.prank();
		serve(f.dish, e, 1);
		if (friend && e != player) {
			tell((ServerPlayer) e, player.getName().getString() + " fed you: " + f.dish.label());
			fed((Player) e);
		} else if (!friend && e instanceof Mob m && Aura.enemy(player, e) && m.getTarget() == null && !(Aura.boss(e))) m.setTarget(player);
	}

	private void eat() {
		if (!handsFree()) return;
		int i = first(false);
		if (i < 0) return;
		if (!useful(dishes().get(i), player)) {
			say("You have something better already");
			return;
		}
		ready = now() + 20;
		serve(out(i), player, 1);
	}

	// ---- bonk

	private void bonk(LivingEntity e) {
		if (!player.getMainHandItem().is(Items.BOWL) || !MovesApi.impl.able(player) || now() < ready - 2 || pan.finishing() || !player.canInteractWithEntity(e, 1) || !player.hasLineOfSight(e)) return;
		ready = now() + Move.BONK.cooldown;
		if (!Aura.enemy(player, e)) {
			// a friend, a shopkeeper: what the game does with a click
			player.attack(e);
			return;
		}
		pan.lower();
		MovesApi.impl.showMove(player, Move.BONK, e);
		if (!MovesApi.impl.hit(player, e, MovesApi.Kind.CLASS, AuraConfig.COOK_BONK_DAMAGE, AuraConfig.COOK_BONK_BALANCE)) return;
		player.resetAttackStrengthTicker();
		Vec3 top = new Vec3(e.getX(), e.getY() + e.getBbHeight(), e.getZ());
		play(top, SoundEvents.BAMBOO_WOOD_HIT, 1, 0.7f);
		play(top, SoundEvents.NOTE_BLOCK_XYLOPHONE.value(), 0.9f, 0.6f);
		pan.burn(e);
		if (!e.isAlive() || Aura.boss(e) || bonked.getOrDefault(e.getId(), 0L) > now()) return;
		bonked.put(e.getId(), now() + Math.max(20, AuraConfig.COOK_BONK_REST_TICKS));
		if (e instanceof Player) {
			if (better(e, MobEffects.CONFUSION, 80, 0)) e.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 80, 0), player);
		} else MovesApi.impl.stagger(e, AuraConfig.COOK_BONK_TICKS);
	}

	@Override
	protected boolean canFinish(LivingEntity e) {
		return pan.held() && !pan.finishing() && now() >= ready - 2;
	}

	@Override
	protected void finish(LivingEntity e) {
		ready = now() + Move.FINISH_PAN.cooldown;
		pan.finish(e);
	}

	/** The dev command also takes "add x y z": what is in the hand, into the pot there. */
	@Override
	protected void perform(String action) {
		String[] a = action.split(" ");
		if (a.length == 4) CookPots.put(player, new BlockPos(Integer.parseInt(a[1]), Integer.parseInt(a[2]), Integer.parseInt(a[3])));
		else super.perform(action);
	}

	@Override
	protected String state() {
		return String.format(Locale.ROOT, "dishes %s, pot %s, flying %d, book %d, %s", dishes().stream().map(CookFood.Dish::label).toList(), pot == null ? "-" : pot.pieces.size() + " at " + pot.pos.toShortString() + (pot.doneAt >= 0 ? " closing" : ""), flying.size(), mine().getCompound("book").size(), pan);
	}
}
