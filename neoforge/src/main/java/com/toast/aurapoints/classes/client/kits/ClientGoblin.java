package com.toast.aurapoints.classes.client.kits;

import com.toast.aurapoints.classes.kits.GoblinTrinket;
import com.toast.aurapoints.classes.client.moves.MovesHud;
import com.toast.aurapoints.classes.client.moves.RunnerBody;
import com.toast.aurapoints.classes.core.Net;
import com.toast.aurapoints.classes.moves.Move;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.InputEvent;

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

	static final Map<UUID, Pocket> POCKETS = new HashMap<>();
	static final List<Stash> STASHES = new ArrayList<>();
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

	/** Only behind somebody with something in the pocket; everywhere else the click stays the guard's. */
	@Override
	void click(LocalPlayer p, InputEvent.InteractionKeyMappingTriggered event) {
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
		Pocket me = POCKETS.get(p.getUUID());
		if (mark(p) != null && (me == null || me.of == null)) return Component.literal("Hold ").append(MovesHud.key(MovesHud.name(Minecraft.getInstance().options.keyUse))).append("  pick the pocket");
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
