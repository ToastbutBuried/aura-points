package com.toast.aurapoints.classes.kits;

import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.classes.core.Aura;
import com.toast.aurapoints.classes.core.Net;
import com.toast.aurapoints.config.AuraConfig;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.CrossbowAttackMob;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TieredItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingConversionEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Weapons out of mobs' hands for a moment, and back. The stack is always in exactly one place: the hand, or the mob's own saved
 * data while it is away. So it goes wherever the mob goes (an unloaded chunk, a crash, another dimension) and whoever loads the
 * mob again finds it armed. It is back before the mob dies or turns into something else, so its drops are what they always were.
 */
@EventBusSubscriber(modid = ClassesAddon.ID)
public final class GoblinDisarm {
	private GoblinDisarm() {
	}

	private static final String TAG = "aurapoints_goblin_weapon";

	/** {@code stack}: the very same one, not a copy out of the saved data. */
	private record Away(Mob mob, ItemStack stack, UUID goblin, int by, long until) {
	}

	private static final Map<UUID, Away> AWAY = new HashMap<>();
	/** Mob -> tick from which it can lose its weapon again (to anybody). */
	private static final Map<UUID, Long> AGAIN = new LinkedHashMap<>() {
		@Override
		protected boolean removeEldestEntry(Map.Entry<UUID, Long> e) {
			return size() > 500;
		}
	};

	// ---- what counts as a weapon (the client asks as well)

	/** Something to fight with. A witch's potion or a drowned's fishing rod is not. */
	public static boolean weapon(ItemStack s) {
		if (s.isEmpty()) return false;
		return s.getItem() instanceof ProjectileWeaponItem || s.getItem() instanceof TieredItem || s.getItem() instanceof TridentItem
				|| s.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY).modifiers().stream().anyMatch(m -> m.attribute().is(Attributes.ATTACK_DAMAGE));
	}

	/** One short word for it. */
	public static String word(ItemStack s) {
		return s.getItem() instanceof BowItem ? "bow" : s.getItem() instanceof CrossbowItem ? "crossbow" : s.getItem() instanceof SwordItem ? "sword" : s.getItem() instanceof AxeItem ? "axe" : s.getItem() instanceof TridentItem ? "trident" : "weapon";
	}

	// ---- taking it

	private static Method chance;

	/** How likely it drops this slot; vanilla marks what a mob picked up or was given with 2. Not readable = hands off. */
	private static float dropChance(Mob m, EquipmentSlot slot) {
		try {
			if (chance == null) {
				chance = Mob.class.getDeclaredMethod("getEquipmentDropChance", EquipmentSlot.class);
				chance.setAccessible(true);
			}
			return (float) chance.invoke(m, slot);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return 2;
		}
	}

	/** Null = its weapon can go, "" = it has none, else why not. Who may take it from whom is the kit's question. */
	@Nullable
	static String refusal(Mob m) {
		if (!weapon(m.getMainHandItem()) || AWAY.containsKey(m.getUUID())) return "";
		long wait = AGAIN.getOrDefault(m.getUUID(), 0L) - m.level().getServer().getTickCount();
		if (wait > 0) return "It holds on tight now. Try again in " + (wait / 20 + 1) + " s";
		return dropChance(m, EquipmentSlot.MAINHAND) >= 1 ? "It found that itself and does not let go" : null;
	}

	/** Only after {@link #refusal}. False = this stack cannot be written down safely, so it stays where it is. */
	static boolean take(ServerPlayer p, Mob m) {
		ItemStack s = m.getMainHandItem();
		CompoundTag t = new CompoundTag();
		try {
			Tag saved = s.save(m.registryAccess());
			if (!ItemStack.matches(s, ItemStack.parse(m.registryAccess(), saved).orElse(ItemStack.EMPTY))) return false;
			t.put("item", saved);
		} catch (RuntimeException e) {
			return false;
		}
		t.putFloat("chance", dropChance(m, EquipmentSlot.MAINHAND));
		// an empty hand picks things up, and then there would be two for one hand
		t.putBoolean("loot", m.canPickUpLoot());
		if (m.isUsingItem()) m.stopUsingItem();
		if (m instanceof CrossbowAttackMob c) c.setChargingCrossbow(false);
		int ticks = Math.max(1, AuraConfig.GOBLIN_DISARM_TICKS);
		long now = p.server.getTickCount();
		m.setCanPickUpLoot(false);
		m.getPersistentData().put(TAG, t);
		m.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
		AWAY.put(m.getUUID(), new Away(m, s, p.getUUID(), p.getId(), now + ticks));
		AGAIN.put(m.getUUID(), now + Math.max(ticks, AuraConfig.GOBLIN_DISARM_AGAIN_TICKS));
		CompoundTag show = new CompoundTag();
		show.putInt("by", p.getId());
		show.putInt("id", m.getId());
		show.putString("i", BuiltInRegistries.ITEM.getKey(s.getItem()).toString());
		show.putInt("t", ticks);
		show.putInt("again", Math.max(ticks, AuraConfig.GOBLIN_DISARM_AGAIN_TICKS));
		show.putInt("rest", AuraConfig.GOBLIN_DISARM_REST_TICKS);
		Net.sendTracking(p, "gobarm", show);
		return true;
	}

	// ---- giving it back

	/** Does nothing for a mob that has everything. {@code loading}: it is just being put into the world. */
	private static void back(Mob m, boolean loading) {
		Away a = AWAY.remove(m.getUUID());
		CompoundTag data = m.getPersistentData();
		if (!data.contains(TAG, Tag.TAG_COMPOUND)) return;
		CompoundTag t = data.getCompound(TAG);
		ItemStack s = a != null && a.mob == m ? a.stack : ItemStack.parse(m.registryAccess(), t.getCompound("item")).orElse(ItemStack.EMPTY);
		if (s.isEmpty()) {
			ClassesAddon.LOG.error("[classes] {} has a weapon in its data that cannot be read: it stays there", m);
			return;
		}
		data.remove(TAG);
		ItemStack other = m.getMainHandItem();
		float now = dropChance(m, EquipmentSlot.MAINHAND);
		m.setItemSlot(EquipmentSlot.MAINHAND, s);
		if (t.getBoolean("loot")) m.setCanPickUpLoot(true);
		if (!other.isEmpty()) {
			// somebody gave it something meanwhile: both stay
			m.setDropChance(EquipmentSlot.MAINHAND, Math.min(now, t.getFloat("chance")));
			if (m.getOffhandItem().isEmpty()) {
				m.setItemSlot(EquipmentSlot.OFFHAND, other);
				m.setDropChance(EquipmentSlot.OFFHAND, now);
			} else if (loading) Aura.later(m.level().getServer(), 1, () -> m.spawnAtLocation(other));
			else m.spawnAtLocation(other);
		}
		if (a == null || loading) return;
		m.level().playSound(null, m.getX(), m.getY() + 1, m.getZ(), SoundEvents.ARMOR_EQUIP_GENERIC.value(), SoundSource.HOSTILE, 0.8f, 1.2f);
		CompoundTag show = new CompoundTag();
		show.putInt("by", a.by);
		show.putInt("id", m.getId());
		show.putBoolean("over", true);
		Net.sendTracking(m, "gobarm", show);
	}

	/** Everything this goblin has: their class is over. */
	static void release(UUID goblin) {
		for (Away a : List.copyOf(AWAY.values())) if (a.goblin.equals(goblin)) back(a.mob, false);
	}

	static boolean disarmed(Mob m) {
		return AWAY.containsKey(m.getUUID());
	}

	static void forgetAgain() {
		AGAIN.clear();
	}

	@SubscribeEvent
	public static void onTick(ServerTickEvent.Post event) {
		if (AWAY.isEmpty()) return;
		long now = event.getServer().getTickCount();
		for (Away a : List.copyOf(AWAY.values())) if (now >= a.until) back(a.mob, false);
	}

	/** Before anybody looks at what it holds: the drops, an aura that raises it again. */
	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onDeath(LivingDeathEvent event) {
		if (event.getEntity() instanceof Mob m && AWAY.containsKey(m.getUUID())) back(m, false);
	}

	/** A zombie that drowns, a skeleton that freezes: the new one takes over what is in the hands, not the saved data. */
	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onConvert(LivingConversionEvent.Pre event) {
		if (event.getEntity() instanceof Mob m && AWAY.containsKey(m.getUUID())) back(m, false);
	}

	/** Loaded again after an unloaded chunk or a crash, or arrived from another dimension. Also while the classes are off. */
	@SubscribeEvent
	public static void onJoin(EntityJoinLevelEvent event) {
		if (!event.getLevel().isClientSide && event.getEntity() instanceof Mob m && m.getPersistentData().contains(TAG)) back(m, true);
	}

	/** Out of the world: what it has is in its saved data. */
	@SubscribeEvent
	public static void onLeave(EntityLeaveLevelEvent event) {
		if (event.getLevel().isClientSide) return;
		Entity e = event.getEntity();
		Away a = AWAY.get(e.getUUID());
		if (a != null && a.mob == e) AWAY.remove(e.getUUID());
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onStopping(ServerStoppingEvent event) {
		for (Away a : List.copyOf(AWAY.values())) back(a.mob, false);
	}

	@SubscribeEvent
	public static void onStopped(ServerStoppedEvent event) {
		AWAY.clear();
		AGAIN.clear();
	}
}
