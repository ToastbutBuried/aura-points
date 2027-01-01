package com.toast.aurapoints.classes.kits;

import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.classes.core.Aura;
import com.toast.aurapoints.classes.core.MovesApi;
import com.toast.aurapoints.classes.core.Net;
import com.toast.aurapoints.classes.core.Store;
import com.toast.aurapoints.classes.moves.Move;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The pots over the campfires. A pot is only an idea: the block never changes, the food lies in here until the dish is done, and
 * every piece still belongs to whoever put it in. While it does, it is also written down in the owner's {@link Store} tag, so
 * even a crash gives it back.
 */
@EventBusSubscriber(modid = ClassesAddon.ID)
final class CookPots {
	private CookPots() {
	}

	record Piece(UUID owner, ItemStack stack, int kind) {
	}

	static final class Pot {
		final ServerLevel level;
		final BlockPos pos;
		final Cook cook;
		final List<Piece> pieces = new ArrayList<>();
		long last;
		/** When the last stir ends, -1 = still open. */
		long doneAt = -1;

		Pot(ServerLevel level, BlockPos pos, Cook cook) {
			this.level = level;
			this.pos = pos;
			this.cook = cook;
		}

		Vec3 top() {
			return Vec3.atBottomCenterOf(pos).add(0, 1.1, 0);
		}

		/** The one good kind that is not in yet, -1 = more than one, or none. */
		int missing() {
			int m = 0;
			for (Piece x : pieces) m |= 1 << x.kind;
			return CookFood.missing(m);
		}

		boolean prank() {
			return !pieces.isEmpty() && pieces.get(0).kind == CookFood.PRANK;
		}
	}

	static final List<Pot> ALL = new ArrayList<>();

	static {
		// from anybody with the mod: a friend at a feast needs no class for it
		Net.onServer("cookadd", (p, t) -> put(p, BlockPos.of(t.getLong("pos"))));
	}

	static boolean burns(Level level, BlockPos pos) {
		if (!level.isLoaded(pos)) return false;
		BlockState s = level.getBlockState(pos);
		return s.is(BlockTags.CAMPFIRES) && s.hasProperty(CampfireBlock.LIT) && s.getValue(CampfireBlock.LIT);
	}

	private static boolean reaches(ServerPlayer p, BlockPos pos) {
		if (!p.canInteractWithBlock(pos, 1)) return false;
		var hit = p.level().clip(new ClipContext(p.getEyePosition(), Vec3.atBottomCenterOf(pos).add(0, 0.3, 0), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
		return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(pos);
	}

	private static void say(ServerPlayer p, String s) {
		Cook.tell(p, s);
	}

	/** One piece out of the main hand into the pot on this fire: the own one, else that of a friend who cooks a feast here. */
	static void put(ServerPlayer p, BlockPos pos) {
		if (!MovesApi.impl.able(p) || !burns(p.level(), pos) || !reaches(p, pos)) return;
		ItemStack hand = p.getMainHandItem();
		String no = CookFood.refuse(hand, p);
		if (no != null) {
			if (!no.isEmpty()) say(p, no);
			return;
		}
		Cook own = Classes.kit(p, Cook.class);
		Pot pot = own == null ? null : own.pot();
		if (pot != null && (!pot.pos.equals(pos) || pot.level != p.level())) {
			say(p, "Your pot is on another fire");
			return;
		}
		if (pot == null) pot = feast(p, pos);
		int kind = CookFood.kind(hand);
		if (kind == CookFood.PRANK && Classes.kit(p, Cook.class) != null && own.level() < 2) {
			say(p, "Rotten food: from level 2 on");
			return;
		}
		if (pot == null) {
			if (own == null) return;
			if (own.dishes().size() >= own.most()) {
				say(p, "You carry " + own.dishes().size() + " dishes already");
				return;
			}
			pot = new Pot(p.serverLevel(), pos.immutable(), own);
		} else if (pot.doneAt >= 0 || !pot.cook.room(pot, kind)) {
			say(p, pot.doneAt < 0 && pot.cook.waits(pot) ? "Only the missing kind still fits" : "The pot is full");
			return;
		} else if (pot.prank() != (kind == CookFood.PRANK)) {
			say(p, "That would spoil it");
			return;
		}
		ItemStack piece = hand.split(1);
		if (piece.isEmpty()) return;
		pot.pieces.add(new Piece(p.getUUID(), piece, kind));
		pot.last = p.server.getTickCount();
		if (!ALL.contains(pot)) {
			ALL.add(pot);
			own.begin(pot);
		}
		note(p.server, p.getUUID());
		if (pot.cook.waits(pot)) say(p, "Full. But one kind is still missing");
		else if (pot.pieces.size() >= pot.cook.pieces(pot)) pot.doneAt = pot.last + pot.cook.stir();
		MovesApi.impl.showMove(p, Move.STIR, null);
		Vec3 at = pot.top();
		pot.level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_SPLASH, SoundSource.PLAYERS, 0.3f, 1.5f + 0.1f * pot.pieces.size());
		pot.level.playSound(null, at.x, at.y, at.z, SoundEvents.CAMPFIRE_CRACKLE, SoundSource.PLAYERS, 1, 1.2f);
		Aura.particles(pot.level, new ItemParticleOption(ParticleTypes.ITEM, piece), at.x, at.y, at.z, 6, 0.08, 0.02, 0.08, 0.05);
		send(pot, true);
	}

	/** An open feast of a friend on this fire. */
	@Nullable
	private static Pot feast(ServerPlayer p, BlockPos pos) {
		for (Pot x : ALL) if (x.level == p.level() && x.pos.equals(pos) && x.doneAt < 0 && !x.prank() && x.cook.level() >= 3 && x.cook.player != p && Aura.friendly(x.cook.player, p)) return x;
		return null;
	}

	// ---- whose food it is

	/** The pot is no more: everything that is still food goes back. */
	static void giveBack(Pot pot) {
		List<Piece> all = new ArrayList<>(pot.pieces);
		pot.pieces.clear();
		close(pot);
		for (Piece x : all) {
			note(pot.level.getServer(), x.owner);
			hand(pot, x.owner, x.stack);
		}
	}

	/** Cooked: the food is used up, bowls and bottles are not. */
	static List<Piece> take(Pot pot) {
		List<Piece> all = new ArrayList<>(pot.pieces);
		pot.pieces.clear();
		close(pot);
		for (Piece x : all) {
			note(pot.level.getServer(), x.owner);
			ItemStack rest = CookFood.rest(x.stack, pot.cook.player);
			if (!rest.isEmpty()) hand(pot, x.owner, rest);
		}
		return all;
	}

	private static void close(Pot pot) {
		ALL.remove(pot);
		send(pot, false);
	}

	private static void hand(Pot pot, UUID owner, ItemStack s) {
		ServerPlayer p = pot.level.getServer().getPlayerList().getPlayer(owner);
		// a dead body's pockets are about to be emptied, or already were
		if (p != null && p.isAlive()) p.getInventory().placeItemBackInInventory(s);
		else {
			Vec3 at = pot.top();
			Containers.dropItemStack(pot.level, at.x, at.y, at.z, s);
		}
	}

	/** Writes down what of this player's lies in pots right now. */
	private static void note(MinecraftServer server, UUID owner) {
		ListTag l = new ListTag();
		for (Pot pot : ALL) for (Piece x : pot.pieces) if (x.owner.equals(owner)) l.add(x.stack.save(server.registryAccess()));
		CompoundTag t = Store.of(server, owner);
		if (l.isEmpty()) t.remove("cookback");
		else t.put("cookback", l);
	}

	@SubscribeEvent
	public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
		if (!ClassesAddon.on() || !(event.getEntity() instanceof ServerPlayer p)) return;
		CompoundTag t = Store.of(p);
		if (!t.contains("cookback")) return;
		// only a crash leaves this behind
		ListTag l = t.getList("cookback", Tag.TAG_COMPOUND);
		t.remove("cookback");
		for (Tag x : l) ItemStack.parse(p.registryAccess(), x).ifPresent(s -> p.getInventory().placeItemBackInInventory(s));
	}

	/** Before the classes end theirs and before the player is saved: a guest takes the own pieces along. */
	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
		if (!(event.getEntity() instanceof ServerPlayer p)) return;
		for (Pot pot : new ArrayList<>(ALL)) {
			if (pot.cook.player == p) continue;
			List<Piece> mine = pot.pieces.stream().filter(x -> x.owner.equals(p.getUUID())).toList();
			if (mine.isEmpty()) continue;
			pot.pieces.removeAll(mine);
			// not full any more
			pot.doneAt = -1;
			pot.last = p.server.getTickCount();
			note(p.server, p.getUUID());
			for (Piece x : mine) hand(pot, x.owner, x.stack);
			send(pot, true);
		}
	}

	@SubscribeEvent
	public static void onStopped(ServerStoppedEvent event) {
		ALL.clear();
	}

	// ---- the picture

	static void send(Pot pot, boolean on) {
		CompoundTag t = new CompoundTag();
		t.putInt("by", pot.cook.player.getId());
		t.putLong("pos", pot.pos.asLong());
		t.putBoolean("on", on);
		if (on) {
			ListTag l = new ListTag();
			for (Piece x : pot.pieces) l.add(StringTag.valueOf(BuiltInRegistries.ITEM.getKey(x.stack.getItem()).toString()));
			t.put("i", l);
			boolean waits = pot.cook.waits(pot);
			// the missing kind goes in on top: four of four, not four of three
			t.putInt("max", Math.max(pot.pieces.size(), pot.cook.pieces(pot) + (waits ? 1 : 0)));
			t.putInt("one", waits ? pot.missing() : -1);
			t.putBoolean("feast", pot.cook.level() >= 3 && !pot.prank() && pot.doneAt < 0);
			t.putBoolean("prank", pot.prank());
		}
		for (ServerPlayer o : pot.level.players()) if (o.distanceToSqr(pot.top()) < 64 * 64) Net.send(o, "cookpot", t);
		if (!on && pot.cook.player.level() != pot.level) Net.send(pot.cook.player, "cookpot", t);
	}
}
