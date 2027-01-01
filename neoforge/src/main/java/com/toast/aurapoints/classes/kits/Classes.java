package com.toast.aurapoints.classes.kits;

import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.classes.core.Aura;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.classes.core.MovesApi;
import com.toast.aurapoints.classes.core.Net;
import com.toast.aurapoints.classes.core.Store;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Who has which class, when it counts, levels and feats, and every way it can end. The kits ({@link ClassKit}) only hold
 * their own rules. Saved in the player's {@link Store} tag: "class" (name), "classes" (per class: "level", "have").
 */
@EventBusSubscriber(modid = ClassesAddon.ID)
public final class Classes {
	private Classes() {
	}

	private static final Map<UUID, ClassKit> KITS = new HashMap<>();
	private static final Map<UUID, String> SENT = new HashMap<>();
	private static final Map<UUID, Long> FOUGHT = new HashMap<>();

	static {
		Net.onServer("cls", (p, t) -> {
			String what = t.getString("a");
			if (what.equals("hello")) {
				SENT.remove(p.getUUID());
				for (ServerPlayer o : p.server.getPlayerList().getPlayers()) if (o != p) Net.send(p, "clsof", look(o));
				return;
			}
			ClassKit k = kit(p);
			if (k != null) k.input(what, t);
		});
		MovesApi.HOOKS.add(new MovesApi.Hooks() {
			@Override
			public void onHit(ServerPlayer p, LivingEntity e, MovesApi.Kind kind) {
				ClassKit k = kit(p);
				if (k != null) k.landed(e, kind);
			}

			@Override
			public boolean finisher(ServerPlayer p, LivingEntity e) {
				ClassKit k = kit(p);
				return k != null && k.tryFinish(e);
			}
		});
	}

	// ---- who has what

	/** The class this player picked, whether it counts right now or not. */
	@Nullable
	public static PlayerClass of(ServerPlayer p) {
		return PlayerClass.of(Store.of(p).getString("class"));
	}

	/** The running kit, null while the class does not count here. */
	@Nullable
	public static ClassKit kit(ServerPlayer p) {
		return KITS.get(p.getUUID());
	}

	/** The running kit if it is this class. */
	@Nullable
	public static <T extends ClassKit> T kit(ServerPlayer p, Class<T> type) {
		ClassKit k = kit(p);
		return type.isInstance(k) ? type.cast(k) : null;
	}

	/** Classes rest in the heist (its rules were tested without them), in the arena, in duels and in rifts. */
	private static boolean counts(ServerPlayer p) {
		return ClassesAddon.on() && p.isAlive() && !p.isSpectator() && Net.has(p) && of(p) != null
				&& !ClassesAddon.heist(p) && !Aura.busy(p);
	}

	/** Null = may change now, else why not. */
	@Nullable
	static String locked(ServerPlayer p) {
		if (!ClassesAddon.on()) return "Classes are switched off.";
		if (!Net.has(p)) return "You need Aura Points 6.5.0 or newer on your side for a class.";
		if (Aura.busy(p) || ClassesAddon.heist(p)) return "Not in here.";
		if (p.server.getTickCount() - FOUGHT.getOrDefault(p.getUUID(), -10000L) < AuraConfig.CLASSES_CALM_TICKS) return "Not in the middle of a fight.";
		return null;
	}

	static void pick(ServerPlayer p, @Nullable PlayerClass c) {
		end(p);
		Store.of(p).putString("class", c == null ? "" : c.name());
		p.sendSystemMessage(Component.literal(c == null ? "No class now." : "You are a " + c.label + " now.").withStyle(s -> s.withColor(c == null ? 0xA9B0BC : c.color)));
		p.playNotifySound(SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.8f, 1);
		tell(p);
	}

	// ---- levels

	private static CompoundTag progress(ServerPlayer p, PlayerClass c) {
		CompoundTag all = Store.of(p).getCompound("classes");
		Store.of(p).put("classes", all);
		CompoundTag t = all.getCompound(c.name());
		all.put(c.name(), t);
		return t;
	}

	public static int level(ServerPlayer p, PlayerClass c) {
		return Math.max(1, Math.min(c.feats.size() + 1, progress(p, c).getInt("level")));
	}

	public static int level(ServerPlayer p) {
		PlayerClass c = of(p);
		return c == null ? 0 : level(p, c);
	}

	/** The feat this class works on, null = all done. */
	@Nullable
	static PlayerClass.Feat next(ServerPlayer p, PlayerClass c) {
		int l = level(p, c);
		return l > c.feats.size() ? null : c.feats.get(l - 1);
	}

	static int have(ServerPlayer p, PlayerClass c) {
		return progress(p, c).getInt("have");
	}

	/** Something that may be this player's current feat happened. Other ids are ignored, so call it freely. */
	static void feat(ServerPlayer p, String id, int amount) {
		PlayerClass c = of(p);
		PlayerClass.Feat f = c == null ? null : next(p, c);
		if (f == null || !f.id().equals(id) || amount <= 0) return;
		CompoundTag t = progress(p, c);
		int have = t.getInt("have") + amount;
		if (have < f.goal()) {
			t.putInt("have", have);
			return;
		}
		t.putInt("have", 0);
		t.putInt("level", level(p, c) + 1);
		p.sendSystemMessage(Component.literal(c.label + " level " + level(p, c) + ". ").withStyle(s -> s.withColor(c.color).withBold(true))
				.append(Component.literal("New: " + f.opens()).withStyle(s -> s.withColor(0xFFFFFF).withBold(false))));
		p.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.6f, 1.2f);
	}

	static void setLevel(ServerPlayer p, PlayerClass c, int level) {
		CompoundTag t = progress(p, c);
		t.putInt("level", level);
		t.putInt("have", 0);
	}

	// ---- telling the clients

	private static CompoundTag look(ServerPlayer p) {
		CompoundTag t = new CompoundTag();
		PlayerClass c = kit(p) == null ? null : of(p);
		t.putInt("id", p.getId());
		t.putInt("c", c == null ? -1 : c.ordinal());
		t.putInt("lv", c == null ? 0 : level(p, c));
		return t;
	}

	/** The own client: class, level, bar, feat. Only when something changed. */
	private static void tell(ServerPlayer p) {
		if (!Net.has(p)) return;
		ClassKit k = kit(p);
		PlayerClass c = k == null ? null : of(p);
		CompoundTag t = look(p);
		if (c != null) {
			t.putFloat("r", Math.round(k.resource() * 100) / 100f);
			LivingEntity e = MovesApi.impl.able(p) ? MovesApi.impl.aimed(p) : null;
			if (e != null && MovesApi.impl.staggered(e) && Aura.enemy(p, e) && !k.finished(e) && k.canFinish(e)) t.putBoolean("fin", true);
			PlayerClass.Feat f = next(p, c);
			if (f != null) {
				t.putString("feat", f.text());
				t.putInt("have", have(p, c));
				t.putInt("goal", f.goal());
			}
		}
		String s = t.toString();
		if (s.equals(SENT.put(p.getUUID(), s))) return;
		Net.send(p, "cls", t);
	}

	// ---- running

	private static void begin(ServerPlayer p) {
		PlayerClass c = of(p);
		if (c == null) return;
		ClassKit k = c.kit.get();
		k.player = p;
		KITS.put(p.getUUID(), k);
		k.start();
		Net.sendTracking(p, "clsof", look(p));
	}

	static void end(ServerPlayer p) {
		ClassKit k = KITS.remove(p.getUUID());
		if (k == null) return;
		try {
			k.stop();
		} catch (RuntimeException e) {
			ClassesAddon.LOG.error("[classes] the class of {} did not stop cleanly", p.getScoreboardName(), e);
		}
		if (!p.hasDisconnected()) Net.sendTracking(p, "clsof", look(p));
	}

	@SubscribeEvent
	public static void onTick(ServerTickEvent.Post event) {
		for (ServerPlayer p : List.copyOf(event.getServer().getPlayerList().getPlayers())) {
			ClassKit k = kit(p);
			boolean counts = counts(p);
			if (k != null && (!counts || k.player != p)) {
				end(p);
				k = null;
			}
			if (k == null && counts) {
				begin(p);
				k = kit(p);
			}
			if (k != null) k.tick();
			if (p.server.getTickCount() % 2 == 0) tell(p);
		}
	}

	/** A plain click on a staggered enemy. Before the kits' own listeners and vanilla's hit. */
	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onAttack(AttackEntityEvent event) {
		if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer p) || !(event.getTarget() instanceof LivingEntity e)) return;
		ClassKit k = kit(p);
		if (k != null && k.tryFinish(e)) event.setCanceled(true);
	}

	private static void fought(Entity e) {
		if (e instanceof ServerPlayer p) FOUGHT.put(p.getUUID(), (long) p.server.getTickCount());
	}

	@SubscribeEvent(priority = EventPriority.NORMAL)
	public static void onIncoming(LivingIncomingDamageEvent event) {
		LivingEntity e = event.getEntity();
		if (e.level().isClientSide || event.getAmount() <= 0) return;
		Entity by = event.getSource().getEntity();
		if (by != null && by != e) {
			fought(e);
			fought(by);
			ClassKit k = by instanceof ServerPlayer p ? kit(p) : null;
			if (k != null) k.outgoing(e, event);
		}
		if (e instanceof ServerPlayer p && !event.isCanceled() && kit(p) != null) kit(p).incoming(event);
	}

	@SubscribeEvent
	public static void onFall(LivingFallEvent event) {
		if (event.getEntity() instanceof ServerPlayer p && kit(p) != null) kit(p).fall(event);
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onDeath(LivingDeathEvent event) {
		if (event.getEntity().level().isClientSide) return;
		if (event.getSource().getEntity() instanceof ServerPlayer by && by != event.getEntity() && kit(by) != null) kit(by).killed(event.getEntity(), event);
		if (event.getEntity() instanceof ServerPlayer p) end(p);
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
		if (!(event.getEntity() instanceof ServerPlayer p)) return;
		end(p);
		SENT.remove(p.getUUID());
		FOUGHT.remove(p.getUUID());
	}

	@SubscribeEvent
	public static void onChanged(PlayerEvent.PlayerChangedDimensionEvent event) {
		if (event.getEntity() instanceof ServerPlayer p) {
			end(p);
			SENT.remove(p.getUUID());
		}
	}

	@SubscribeEvent
	public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
		if (event.getEntity() instanceof ServerPlayer p) SENT.remove(p.getUUID());
	}

	@SubscribeEvent
	public static void onTrack(PlayerEvent.StartTracking event) {
		if (event.getEntity() instanceof ServerPlayer p && event.getTarget() instanceof ServerPlayer o) Net.send(p, "clsof", look(o));
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onStopping(ServerStoppingEvent event) {
		for (ServerPlayer p : List.copyOf(event.getServer().getPlayerList().getPlayers())) end(p);
	}

	@SubscribeEvent
	public static void onStopped(ServerStoppedEvent event) {
		KITS.clear();
		SENT.clear();
		FOUGHT.clear();
	}
}
