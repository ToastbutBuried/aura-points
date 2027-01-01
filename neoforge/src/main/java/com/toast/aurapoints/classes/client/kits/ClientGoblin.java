package com.toast.aurapoints.classes.client.kits;

import com.toast.aurapoints.classes.kits.GoblinDisarm;
import com.toast.aurapoints.classes.kits.GoblinTrinket;
import com.toast.aurapoints.classes.client.moves.MovesHud;
import com.toast.aurapoints.classes.client.moves.RunnerBody;
import com.toast.aurapoints.classes.core.Net;
import com.toast.aurapoints.classes.moves.Move;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.common.Tags;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * CLIENT ONLY. The hand of a Loot Goblin, and (for everybody, class or not) what the server says about all pockets and stashes;
 * {@link GoblinDraw} makes the pictures.
 */
final class ClientGoblin extends ClientKit {
	/** One player's pockets: their own trinket, and one they stole ({@code of} = its owner; null = out of a mob's pocket). */
	record Pocket(@Nullable GoblinTrinket own, @Nullable GoblinTrinket has, @Nullable UUID of, String name) {
	}

	record Stash(Vec3 at, boolean mine, boolean yours, String name, int[] in) {
	}

	/** A weapon out of a mob's hand: a picture in the goblin's, from tick to tick of {@link #clock}. */
	record Held(ItemStack item, int mob, int since, int until) {
	}

	/** A thrown trinket: where it is in each tick, then it lies there. */
	static final class Toss {
		int by, age, stay;
		GoblinTrinket what;
		Vec3[] way;
	}

	static final Map<UUID, Pocket> POCKETS = new HashMap<>();
	static final List<Stash> STASHES = new ArrayList<>();
	static final Map<Integer, Held> HELD = new HashMap<>();
	static final List<Toss> TOSSES = new ArrayList<>();
	/** Goes on whatever the own class is ({@link GoblinDraw}): the server's rests do too. */
	static int clock;
	private static int disarmReady, tossReady, pressReady;
	/** Mob -> until when its weapon stays with it. */
	private static final Map<Integer, Integer> TIGHT = new HashMap<>();
	/** Somebody hostile near enough for a throw to make sense. */
	private static boolean foes;
	private static final Set<Integer> EMPTY = new HashSet<>();
	/** Whose pocket the hand is in, -1 = none; the key has to go up before the next try. */
	private static int picking = -1;
	private static boolean spent;

	static {
		Net.onClient("gob", t -> {
			POCKETS.clear();
			STASHES.clear();
			for (Tag x : t.getList("rows", Tag.TAG_COMPOUND)) {
				CompoundTag r = (CompoundTag) x;
				POCKETS.put(r.getUUID("u"), new Pocket(GoblinTrinket.of(r.getInt("own")), GoblinTrinket.of(r.getInt("has")), r.hasUUID("of") ? r.getUUID("of") : null, r.getString("name")));
			}
			for (Tag x : t.getList("stashes", Tag.TAG_COMPOUND)) {
				CompoundTag s = (CompoundTag) x;
				STASHES.add(new Stash(new Vec3(s.getDouble("x"), s.getDouble("y"), s.getDouble("z")), s.getBoolean("mine"), s.getBoolean("yours"), s.getString("name"), s.getIntArray("in")));
			}
		});
		Net.onClient("gobme", t -> {
			if (t.getBoolean("nothing")) EMPTY.add(t.getInt("id"));
			if (picking < 0) return;
			picking = -1;
			spent = true;
			RunnerBody.own(RunnerBody.NONE, 0);
		});
		Net.onClient("gobarm", t -> {
			int by = t.getInt("by"), id = t.getInt("id");
			if (t.getBoolean("over")) {
				Held h = HELD.get(by);
				if (h != null && h.mob == id) HELD.remove(by);
				return;
			}
			ResourceLocation item = ResourceLocation.tryParse(t.getString("i"));
			if (item != null) HELD.put(by, new Held(new ItemStack(BuiltInRegistries.ITEM.get(item)), id, clock, clock + t.getInt("t")));
			TIGHT.put(id, clock + t.getInt("again"));
			if (own(by)) disarmReady = clock + t.getInt("rest");
		});
		Net.onClient("gobtoss", t -> {
			int by = t.getInt("by");
			if (t.getBoolean("over")) {
				TOSSES.removeIf(x -> x.by == by);
				return;
			}
			int[] w = t.getIntArray("w");
			Toss x = new Toss();
			x.by = by;
			x.what = GoblinTrinket.of(t.getInt("k"));
			if (x.what == null || w.length < 3) return;
			x.stay = t.getInt("t");
			x.way = new Vec3[w.length / 3];
			for (int i = 0; i < x.way.length; i++) x.way[i] = new Vec3(t.getDouble("x") + w[i * 3] / 256.0, t.getDouble("y") + w[i * 3 + 1] / 256.0, t.getDouble("z") + w[i * 3 + 2] / 256.0);
			TOSSES.add(x);
			if (own(by)) tossReady = clock + t.getInt("rest");
		});
		Net.onClient("gobno", t -> {
			if (t.contains("toss")) tossReady = clock + t.getInt("toss");
			else if (t.getInt("rest") > 0) disarmReady = clock + t.getInt("rest");
			else TIGHT.put(t.getInt("id"), clock + 200);
		});
	}

	private static boolean own(int id) {
		LocalPlayer p = Minecraft.getInstance().player;
		return p != null && p.getId() == id;
	}

	/** Another world: entity ids and all. */
	static void leave() {
		POCKETS.clear();
		STASHES.clear();
		HELD.clear();
		TOSSES.clear();
		TIGHT.clear();
		disarmReady = tossReady = pressReady = 0;
	}

	static void clockTick() {
		clock++;
		HELD.values().removeIf(h -> clock >= h.until);
		TOSSES.removeIf(x -> ++x.age >= x.way.length + x.stay);
		if (clock % 100 == 0) TIGHT.values().removeIf(u -> clock >= u);
	}

	@Override
	void clear() {
		if (picking >= 0) RunnerBody.own(RunnerBody.NONE, 0);
		picking = -1;
		spent = false;
		EMPTY.clear();
	}

	private static boolean behind(LocalPlayer p, Entity e) {
		Vec3 to = p.position().subtract(e.position()).multiply(1, 0, 1).normalize();
		return Vec3.directionFromRotation(0, e.getYHeadRot()).dot(to) < -0.1;
	}

	/** Somebody with something to steal, from behind, right in front of the own sneaking nose. */
	@Nullable
	private static LivingEntity mark(LocalPlayer p) {
		if (!p.isShiftKeyDown() || !p.getMainHandItem().isEmpty() || !RunnerBody.free() || !(Minecraft.getInstance().hitResult instanceof EntityHitResult hit) || !(hit.getEntity() instanceof LivingEntity e) || !e.isAlive() || !behind(p, e)) return null;
		if (e instanceof Player) {
			Pocket k = POCKETS.get(e.getUUID());
			return k != null && (k.own != null || k.has != null && k.of != null) ? e : null;
		}
		return e instanceof Enemy && !(e instanceof OwnableEntity o && o.getOwnerUUID() != null) && !EMPTY.contains(e.getId()) ? e : null;
	}

	private static boolean bare(LocalPlayer p) {
		return picking < 0 && p.getMainHandItem().isEmpty() && RunnerBody.free();
	}

	/** Whoever is under the crosshair, if a grab at the hand would leave with something. */
	@Nullable
	private static Mob armed(LocalPlayer p) {
		if (!bare(p) || clock < disarmReady || !(Minecraft.getInstance().hitResult instanceof EntityHitResult hit) || !(hit.getEntity() instanceof Mob m) || !(m instanceof Enemy) || !m.isAlive()) return null;
		if (m instanceof OwnableEntity o && o.getOwnerUUID() != null || m.getType().is(Tags.EntityTypes.BOSSES) || clock < TIGHT.getOrDefault(m.getId(), 0)) return null;
		return GoblinDisarm.weapon(m.getMainHandItem()) ? m : null;
	}

	private static boolean air() {
		HitResult h = Minecraft.getInstance().hitResult;
		return h == null || h.getType() == HitResult.Type.MISS;
	}

	@Nullable
	private static GoblinTrinket loot(LocalPlayer p) {
		Pocket me = POCKETS.get(p.getUUID());
		return me == null ? null : me.has;
	}

	/** Sneaking: a weapon out of a hand, or the trinket away. A slap, a finisher and the hands' takedown go first. */
	private static void left(LocalPlayer p, InputEvent.InteractionKeyMappingTriggered event) {
		if (!p.isShiftKeyDown() || !bare(p)) return;
		Mob m = ClientClasses.finish || MovesHud.takingDown() ? null : armed(p);
		boolean finish = ClientClasses.finish && air(), toss = !finish && !MovesHud.takingDown() && air() && clock >= tossReady && loot(p) != null;
		if (m == null && !finish && !toss) return;
		event.setCanceled(true);
		event.setSwingHand(false);
		if (clock < pressReady) return;
		if (finish) {
			// just out of vanilla's reach, or beside the crosshair
			pressReady = clock + Move.FINISH_SWIPE.cooldown;
			send("finish");
		} else if (m != null) {
			pressReady = clock + Move.DISARM.cooldown;
			CompoundTag t = new CompoundTag();
			t.putInt("id", m.getId());
			send("disarm", t);
			RunnerBody.play(Move.DISARM, m.getId());
		} else {
			pressReady = clock + Move.TRINKET_TOSS.cooldown;
			send("toss");
			RunnerBody.play(Move.TRINKET_TOSS, -1);
		}
	}

	/** Right: only behind somebody with something in the pocket; everywhere else the click stays the guard's. */
	@Override
	void click(LocalPlayer p, InputEvent.InteractionKeyMappingTriggered event) {
		if (event.isAttack()) {
			left(p, event);
			return;
		}
		if (!event.isUseItem() || event.getHand() != InteractionHand.MAIN_HAND) return;
		LivingEntity e = picking >= 0 ? null : mark(p);
		if (picking < 0 && e == null && !spent) return;
		event.setCanceled(true);
		event.setSwingHand(false);
		if (picking >= 0 || spent) return;
		picking = e.getId();
		CompoundTag t = new CompoundTag();
		t.putInt("id", picking);
		send("pick", t);
		RunnerBody.own(RunnerBody.PICK, 0);
		RunnerBody.play(Move.PICKPOCKET, picking);
	}

	@Override
	void tick(LocalPlayer p) {
		boolean down = Minecraft.getInstance().options.keyUse.isDown() && Minecraft.getInstance().screen == null;
		if (!down) spent = false;
		if (clock % 5 == 0) foes = loot(p) != null && !p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(12, 5, 12), m -> m instanceof Enemy && m.isAlive() && (p.isShiftKeyDown() || m.isAggressive()) && !m.getType().is(Tags.EntityTypes.BOSSES)).isEmpty();
		if (picking >= 0 && (!down || !p.isShiftKeyDown() || !p.getMainHandItem().isEmpty() || !RunnerBody.free())) {
			picking = -1;
			spent = down;
			RunnerBody.own(RunnerBody.NONE, 0);
			send("unpick");
		}
	}

	private static final String ARROWS = "\u2191\u2197\u2192\u2198\u2193\u2199\u2190\u2196";

	@Nullable
	@Override
	Component hint(LocalPlayer p) {
		if (picking >= 0) return null;
		var keys = Minecraft.getInstance().options;
		Component click = MovesHud.key(MovesHud.name(keys.keyAttack));
		// whoever has the own trinket, right in front
		if (Minecraft.getInstance().hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof Player v && POCKETS.get(v.getUUID()) instanceof Pocket k && k.has != null && p.getUUID().equals(k.of))
			return Component.empty().append(click).append("  slap your " + k.has.label + " loose");
		Pocket me = POCKETS.get(p.getUUID());
		Component sneak = p.isShiftKeyDown() ? click : Component.empty().append(MovesHud.key(Component.literal("Sneak"))).append(" + ").append(click);
		Mob m = MovesHud.takingDown() ? null : armed(p);
		LivingEntity mark = mark(p);
		// one thing at a time, but a player's trinket is worth dropping a mob's
		var pick = mark != null && (me == null || me.has == null || me.of == null && mark instanceof Player) ? Component.literal("Hold ").append(MovesHud.key(MovesHud.name(keys.keyUse))).append("  pick the pocket") : null;
		if (m != null) {
			var take = Component.empty().append(sneak).append("  take its " + GoblinDisarm.word(m.getMainHandItem()));
			return pick == null ? take : pick.append("   ").append(take);
		}
		if (pick != null) return pick;
		if (me != null && me.has != null && foes && air() && bare(p) && clock >= tossReady && !MovesHud.takingDown()) return Component.empty().append(sneak).append("  throw the " + me.has.label);
		if (me == null || me.has == null) return null;
		String what = me.has.label + (me.of == null ? "" : " of " + me.name);
		for (Stash s : STASHES) {
			if (!s.mine) continue;
			Vec3 to = s.at.subtract(p.position());
			float turn = Mth.wrapDegrees((float) (Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90 - p.getYRot());
			return Component.literal(what + ": to your stash  " + ARROWS.charAt(Math.floorMod(Math.round(turn / 45), 8)) + " " + (int) to.length() + " m").withStyle(x -> x.withColor(0xA6D65C));
		}
		return Component.literal(what + ": /class stash makes a stash").withStyle(x -> x.withColor(0xA6D65C));
	}
}
