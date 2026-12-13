package com.toast.aurapoints.client;

import com.toast.aurapoints.ability.AimSpecs;
import com.toast.aurapoints.ability.AuraAbilities.Ability;
import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.ability.CastMode;
import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.config.AuraConfig;
import com.toast.aurapoints.network.ClientAuraState;
import com.toast.aurapoints.network.ClientKeyHandler;
import com.toast.aurapoints.network.PartyFrames;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.ClientTickEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.Particle;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * CLIENT ONLY. QoL release A (5.85.0), data from FxPacket.AIM ({@link AimSpecs}):
 * <ul>
 * <li>Coloured crosshair (option combat.aimHint): on any mob or player in range that the /crosshair filters allow
 * (5.85.1; 5.85.0 needed a ready lock-on ability). Tinted and restyled in {@code mixin/GuiCrosshairMixin}.</li>
 * <li>Charged cast preview (option combat.aimPreview): while a key is held for a charged cast, a ring of dust only you
 * see: round you (Shockwave, Quake...), where you aim (Meteor, Thicket), the cone (Nova) or under the enemy you'd lock
 * onto (grey at the end of the range when there is none). It brightens once the charge is full. Particles, not drawn
 * quads: they look right under shader packs.</li>
 * </ul>
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class AimAssist {

	private AimAssist() {
	}

	record Spec(double tap, int kind, double range, double radius, double angle) {
	}

	private static final Map<Ability, Spec> SPECS = new EnumMap<>(Ability.class);
	private static volatile boolean red = false;
	/** Hitbox margin of the lock-on trace (the casts use 0.6 to 1; a little less, so red never promises a miss). */
	private static final float MARGIN = 0.3f;
	private static final int GREY = 0x9A9A9A;
	private static final long[] DOWN_SINCE = new long[AuraType.KEY_SLOTS];

	/** FxPacket.AIM: "ABILITY,tap,kind,range,radius,angle;..." */
	public static synchronized void onPacket(String text) {
		SPECS.clear();
		if (text == null || text.isEmpty()) return;
		for (String entry : text.split(";")) {
			String[] f = entry.split(",");
			if (f.length < 6) continue;
			try {
				SPECS.put(Ability.valueOf(f[0]), new Spec(Double.parseDouble(f[1]), Integer.parseInt(f[2]),
						Double.parseDouble(f[3]), Double.parseDouble(f[4]), Double.parseDouble(f[5])));
			} catch (IllegalArgumentException ignored) {
				// an ability this client doesn't know: skip it
			}
		}
	}

	/** Whether the crosshair is red now (GuiCrosshairMixin). */
	public static boolean red() {
		return red;
	}

	private static synchronized Spec spec(Ability a) {
		return a == null ? null : SPECS.get(a);
	}

	/** Ready to cast now: owned, off cooldown, and (Mage) enough mana. */
	static boolean ready(Ability a, long now) {
		if (!ClientAuraState.isOwned(a)) return false;
		long[] cd = ClientAuraState.cooldown(a, null);
		if (cd != null && now < cd[1]) return false;
		int cost = ClientAuraState.manaCost(a);
		return cost <= 0 || ClientAuraState.manaInfinite || ClientAuraState.mana < 0 || ClientAuraState.mana >= cost;
	}

	/** Who counts as an enemy here: like the server's Handhelds.enemy, as far as a client can know (party from the party HUD). */
	static boolean enemy(Player me, Entity e) {
		if (!(e instanceof LivingEntity l) || e == me || !l.isAlive() || e.isSpectator() || e instanceof ArmorStand) return false;
		if (e instanceof Player p && (p.getAbilities().invulnerable || PartyFrames.isMate(p.getGameProfile().getName()))) return false;
		if (me.isAlliedTo(e)) return false;
		if (e instanceof OwnableEntity pet && me.getUUID().equals(pet.getOwnerUUID())) return false;
		return e.getRootVehicle() != me.getRootVehicle();
	}

	/** The enemy under the crosshair within {@code range} (blocks stop the trace), or null. */
	static EntityHitResult aimed(Minecraft mc, double range) {
		Player me = mc.player;
		Vec3 eye = me.getEyePosition(), end = eye.add(me.getViewVector(1f).scale(range));
		HitResult block = mc.level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, me));
		Vec3 to = block.getLocation();
		return ProjectileUtil.getEntityHitResult(mc.level, me, eye, to, new AABB(eye, to).inflate(1.0), e -> enemy(me, e), MARGIN);
	}

	@SubscribeEvent
	public static void onClientTick(ClientTickEvent.Post event) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null || ClientAuraState.aura == null || mc.isPaused()) {
			red = false;
			return;
		}
		long now = System.currentTimeMillis();
		List<Ability> keys = ClientAuraState.keySlots();
		red = AuraClientConfig.AIM_HINT.get() && mc.screen == null && redNow(mc);
		if (AuraClientConfig.AIM_PREVIEW.get()) preview(mc, keys, now);
	}

	/** 5.85.1 (Toast): coloured on ANY allowed mob or player in range, whatever your abilities do; filters in /crosshair. */
	private static boolean redNow(Minecraft mc) {
		Player me = mc.player;
		java.util.Set<String> ignored = AuraClientConfig.aimIgnoredMobs();
		boolean noPlayers = AuraClientConfig.AIM_IGNORE_PLAYERS.get(), noFriendly = AuraClientConfig.AIM_IGNORE_FRIENDLY.get();
		double range = AuraClientConfig.AIM_HINT_RANGE.get();
		Vec3 eye = me.getEyePosition(), end = eye.add(me.getViewVector(1f).scale(range));
		Vec3 to = mc.level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, me)).getLocation();
		// the nearest entity in the line decides: an ignored pig in front of a zombie keeps the crosshair plain
		EntityHitResult hit = ProjectileUtil.getEntityHitResult(mc.level, me, eye, to, new AABB(eye, to).inflate(1.0),
				e -> e instanceof LivingEntity l && l.isAlive() && e != me && !e.isSpectator() && !e.isInvisibleTo(me) && !(e instanceof ArmorStand), 0.1f);
		if (hit == null) return false;
		if (!(hit.getEntity() instanceof Player)) {
			lastLooked = hit.getEntity().getType();
			lastLookedAt = System.currentTimeMillis();
		}
		return counts(me, hit.getEntity(), ignored, noPlayers, noFriendly);
	}

	private static net.minecraft.world.entity.EntityType<?> lastLooked;
	private static long lastLookedAt;

	/** The mob type last under the crosshair in the past 3 s (the Filters screen's "add the one I looked at"), or null. */
	public static net.minecraft.world.entity.EntityType<?> lastLooked() {
		return System.currentTimeMillis() - lastLookedAt < 3000 ? lastLooked : null;
	}

	/** Whether this entity colours the crosshair under the filters. Own pets, party mates and teammates never do. */
	static boolean counts(Player me, Entity e, java.util.Set<String> ignored, boolean noPlayers, boolean noFriendly) {
		if (!enemy(me, e)) return false;
		if (e instanceof Player) return !noPlayers;
		if (noFriendly && !(e instanceof net.minecraft.world.entity.monster.Enemy)) return false;
		return !ignored.contains(net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString());
	}

	// ---------------------------------------------------------------
	// Charged cast preview
	// ---------------------------------------------------------------

	private static void preview(Minecraft mc, List<Ability> keys, long now) {
		if (mc.screen != null || mc.player.isShiftKeyDown() || !AuraConfig.CAST_VARIANTS_ENABLED) {
			java.util.Arrays.fill(DOWN_SINCE, 0);
			return;
		}
		int mastery = ClientAuraState.playerMastery(mc.player.getId());
		for (int i = 0; i < AuraType.KEY_SLOTS && i < ClientKeyHandler.KEYS.length; i++) {
			if (!ClientKeyHandler.KEYS[i].isDown()) {
				DOWN_SINCE[i] = 0;
				continue;
			}
			if (DOWN_SINCE[i] == 0) DOWN_SINCE[i] = now;
			Ability a = i < keys.size() ? keys.get(i) : null;
			Spec s = spec(a);
			// a tap stays a tap: like the charge ring, nothing until the press is clearly a hold (CleanExtras.charge)
			if (s == null || s.kind() == AimSpecs.NONE || now - DOWN_SINCE[i] < 120 || !ready(a, now)
					|| !CastMode.has(a, CastMode.CHARGED) || mastery < AuraConfig.CAST_CHARGED_MASTERY) continue;
			boolean full = now - DOWN_SINCE[i] >= AuraConfig.CAST_CHARGE_TICKS * 50L;
			draw(mc, s, ClientAuraState.aura.rgb, full);
			return; // one preview at a time
		}
	}

	private static void draw(Minecraft mc, Spec s, int rgb, boolean full) {
		Player me = mc.player;
		// bigger and lighter than the aura colour: plain aura dust vanished on grass and stone (playtest 2026-12-13)
		float size = full ? 1.6f : 1.2f;
		rgb = HudColors.mix(rgb, 0xFFFFFF, full ? 0.6f : 0.4f);
		switch (s.kind()) {
			case AimSpecs.SELF -> ring(mc, me.position(), s.radius(), rgb, size);
			case AimSpecs.POINT -> {
				Vec3 eye = me.getEyePosition(), end = eye.add(me.getViewVector(1f).scale(s.range()));
				HitResult hit = mc.level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, me));
				EntityHitResult e = aimed(mc, s.range());
				Vec3 at = e != null ? e.getEntity().position() : hit.getLocation();
				ring(mc, at, s.radius(), hit.getType() == HitResult.Type.MISS && e == null ? GREY : rgb, size);
			}
			case AimSpecs.TARGET -> {
				EntityHitResult e = aimed(mc, s.range());
				if (e != null) {
					ring(mc, e.getEntity().position(), Math.max(0.6, e.getEntity().getBbWidth() * 0.9), rgb, size);
				} else {
					// nobody in reach: a small grey ring where the reach ends
					Vec3 eye = me.getEyePosition(), end = eye.add(me.getViewVector(1f).scale(s.range()));
					ring(mc, mc.level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, me)).getLocation(), 0.5, GREY, 0.9f);
				}
			}
			case AimSpecs.CONE -> cone(mc, me, s.range(), s.angle(), rgb, size);
			default -> {
			}
		}
	}

	/** A dust ring of {@code r} round {@code c}, each point dropped onto the ground under it. */
	private static void ring(Minecraft mc, Vec3 c, double r, int rgb, float size) {
		int points = (int) Math.max(14, Math.min(120, Math.round(r * Math.PI * 2 * 2.6)));
		double spin = (System.currentTimeMillis() % 4000) / 4000.0 * Math.PI * 2 / points;
		for (int i = 0; i < points; i++) {
			double a = Math.PI * 2 * i / points + spin;
			dot(mc, c.x + Math.cos(a) * r, c.y, c.z + Math.sin(a) * r, rgb, size);
		}
	}

	/** The cone's two edges and the arc at its end, flat on the ground from your feet. */
	private static void cone(Minecraft mc, Player me, double range, double angle, int rgb, float size) {
		Vec3 feet = me.position();
		double yaw = Math.toRadians(me.getYRot() + 90), half = Math.toRadians(angle / 2);
		for (int side = -1; side <= 1; side += 2) {
			double a = yaw + side * half;
			for (double d = 1; d <= range; d += 0.6) dot(mc, feet.x + Math.cos(a) * d, feet.y, feet.z + Math.sin(a) * d, rgb, size);
		}
		int arc = (int) Math.max(6, Math.round(range * half * 2 * 2));
		for (int i = 0; i <= arc; i++) {
			double a = yaw - half + 2 * half * i / arc;
			dot(mc, feet.x + Math.cos(a) * range, feet.y, feet.z + Math.sin(a) * range, rgb, size);
		}
	}

	/** One short-lived dust mote on the ground at (x, ~y, z): only this client sees it. */
	private static void dot(Minecraft mc, double x, double y, double z, int rgb, float size) {
		Vec3 top = new Vec3(x, y + 1.6, z);
		HitResult down = mc.level.clip(new ClipContext(top, top.add(0, -4, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
		double gy = down.getType() == HitResult.Type.MISS ? y : down.getLocation().y;
		Vector3f color = new Vector3f(((rgb >> 16) & 255) / 255f, ((rgb >> 8) & 255) / 255f, (rgb & 255) / 255f);
		Particle p = mc.particleEngine.createParticle(new DustParticleOptions(color, size), x, gy + 0.08, z, 0, 0, 0);
		if (p != null) p.setLifetime(3);
	}
}
