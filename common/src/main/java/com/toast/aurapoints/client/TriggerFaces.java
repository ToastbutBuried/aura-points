package com.toast.aurapoints.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.toast.aurapoints.AuraPoints;
import com.toast.aurapoints.ability.AuraType;
import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.network.ClientAuraState;
import com.toast.aurapoints.shim.api.distmarker.Dist;
import com.toast.aurapoints.shim.bus.api.SubscribeEvent;
import com.toast.aurapoints.shim.fml.common.EventBusSubscriber;
import com.toast.aurapoints.shim.neoforge.client.event.ClientTickEvent;
import com.toast.aurapoints.shim.neoforge.client.event.RenderLivingEvent;
import dev.kosmx.playerAnim.api.firstPerson.FirstPersonMode;
import net.minecraft.ResourceLocationException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.scores.PlayerTeam;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * CLIENT ONLY. Trigger's New Face: somebody is drawn as the mob they took the look of, or with another player's skin, name and aura line
 * (mixin/AbstractClientPlayerMixin, PlayerRendererMixin). Only what is drawn in the world: chat, commands and the tab list keep the real name.
 * They turn thin like a card seen from its edge, and what turns back is the other one.
 */
@EventBusSubscriber(modid = "aurapoints", value = Dist.CLIENT)
public final class TriggerFaces {

	private TriggerFaces() {
	}

	/** The change takes this long; the look swaps at half of it. */
	private static final int CHANGE = 8;

	private static final class Face {
		String look;
		boolean mob;
		UUID who;
		String name;
		AuraType aura;
		int mastery;
		LivingEntity body;
	}

	private static final class Worn {
		/** null = their own. */
		Face now, before;
		int changed, until;

		Face shown() {
			return clock - changed < CHANGE / 2 ? before : now;
		}
	}

	private static final Map<Integer, Worn> WORN = new HashMap<>();
	/** Kinds that could not be drawn this way: never tried again. */
	private static final Set<ResourceLocation> BROKEN = new HashSet<>();
	private static int clock;

	/** face,LEFT,AGE,P,UUID,NAME,AURA or face,LEFT,AGE,M,TYPE,NBT (the rest of the text) or face,0. */
	static void onPacket(int id, String text) {
		String[] p = text.split(",", 6);
		try {
			Worn w = WORN.get(id);
			int left = Integer.parseInt(p[1]);
			if (left <= 0) {
				if (w != null && w.now != null) change(id, w, null, false);
				return;
			}
			String look = p[3] + "," + p[4] + "," + p[5];
			if (w != null && w.now != null && w.now.look.equals(look)) {
				w.until = clock + left + 40;
				return;
			}
			Face f = new Face();
			f.look = look;
			f.mob = p[3].equals("M");
			if (f.mob) {
				f.body = body(ResourceLocation.parse(p[4]), p[5]);
				// a mob this client cannot draw: they keep their own look here
				if (f.body == null) return;
			} else {
				f.who = UUID.fromString(p[4]);
				String[] rest = p[5].split(",", 2);
				f.name = rest[0];
				String aura = rest.length > 1 ? rest[1] : "";
				int star = aura.indexOf('*');
				f.aura = aura.isEmpty() ? null : AuraType.byId(star < 0 ? aura : aura.substring(0, star));
				f.mastery = star < 0 ? 0 : Integer.parseInt(aura.substring(star + 1));
			}
			if (w == null) WORN.put(id, w = new Worn());
			w.until = clock + left + 40;
			change(id, w, f, Integer.parseInt(p[2]) >= CHANGE);
		} catch (IllegalArgumentException | ArrayIndexOutOfBoundsException | ResourceLocationException ignored) {
			// not one of ours
		}
	}

	/** {@code atOnce}: they came into sight with it on. */
	private static void change(int id, Worn w, Face to, boolean atOnce) {
		w.before = w.shown();
		w.now = to;
		w.changed = atOnce ? clock - CHANGE : clock;
		if (atOnce) aura(id, to);
		else puff(id, 6);
	}

	/** The aura line, trail and shimmer go with the face. */
	private static void aura(int id, Face f) {
		if (f == null) ClientAuraState.clearFace(id);
		else ClientAuraState.setFace(id, f.aura, f.mastery);
	}

	private static void puff(int id, int n) {
		ClientLevel level = Minecraft.getInstance().level;
		Entity e = level == null ? null : level.getEntity(id);
		if (e == null) return;
		for (int i = 0; i < n * AuraClientConfig.effectKeep(); i++) level.addParticle(i % 3 == 0 ? ParticleTypes.SMALL_FLAME : ParticleTypes.POOF, e.getRandomX(0.6), e.getRandomY(), e.getRandomZ(0.6), 0, 0.03, 0);
	}

	private static LivingEntity body(ResourceLocation type, String nbt) {
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null || BROKEN.contains(type)) return null;
		try {
			Entity e = BuiltInRegistries.ENTITY_TYPE.get(type).create(level);
			if (!(e instanceof LivingEntity body) || e instanceof Player) return null;
			body.load(TagParser.parseTag(nbt));
			return body;
		} catch (Exception e) {
			AuraPoints.LOGGER.warn("New Face: cannot look like {}", type, e);
			BROKEN.add(type);
			return null;
		}
	}

	@SubscribeEvent
	public static void onClientTick(ClientTickEvent.Post event) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.player == null) {
			WORN.keySet().forEach(ClientAuraState::clearFace);
			WORN.clear();
			return;
		}
		if (mc.isPaused()) return;
		clock++;
		for (var it = WORN.entrySet().iterator(); it.hasNext(); ) {
			var en = it.next();
			Worn w = en.getValue();
			int id = en.getKey();
			if (clock >= w.until && w.now != null) change(id, w, null, false);
			if (clock - w.changed == CHANGE / 2) {
				aura(id, w.now);
				puff(id, 14);
			}
			if (w.now == null && clock - w.changed > CHANGE) {
				ClientAuraState.clearFace(id);
				it.remove();
				continue;
			}
			Face f = w.shown();
			if (f == null || f.body == null || !(mc.level.getEntity(id) instanceof LivingEntity e)) continue;
			LivingEntity b = f.body;
			b.tickCount = e.tickCount;
			b.walkAnimation.update(e.walkAnimation.speed(), 1);
			b.swinging = e.swinging;
			b.oAttackAnim = e.oAttackAnim;
			b.attackAnim = e.attackAnim;
			b.setOnGround(e.onGround());
			b.setDeltaMovement(e.getDeltaMovement());
		}
	}

	private static Face of(Entity e) {
		Worn w = e == null || WORN.isEmpty() ? null : WORN.get(e.getId());
		return w == null ? null : w.shown();
	}

	/** Another player's skin (AbstractClientPlayer.getSkin), null = nothing changed. */
	public static PlayerSkin skin(AbstractClientPlayer p) {
		Face f = of(p);
		if (f == null || f.mob) return null;
		var connection = Minecraft.getInstance().getConnection();
		var info = connection == null ? null : connection.getPlayerInfo(f.who);
		return info == null ? DefaultPlayerSkin.get(f.who) : info.getSkin();
	}

	/** The name over their head (PlayerRenderer.renderNameTag). */
	public static Component name(AbstractClientPlayer p, Component real) {
		Face f = of(p);
		if (f == null || f.mob) return real;
		Player who = p.level().getPlayerByUUID(f.who);
		if (who != null) return who.getDisplayName();
		return PlayerTeam.formatNameForTeam(p.level().getScoreboard().getPlayersTeam(f.name), Component.literal(f.name));
	}

	/** How wide they are right now: thin in the middle of the change. */
	private static float width(Entity e, float partial) {
		Worn w = WORN.get(e.getId());
		float t = w == null ? CHANGE : clock - w.changed + partial;
		return t >= CHANGE || t < 0 ? 1 : Math.max(0.06f, Math.abs(Mth.cos(t / CHANGE * Mth.PI)));
	}

	/** PlayerRenderer.scale: their own body, or one with another skin, on its way through the change. */
	public static void squeeze(AbstractClientPlayer p, PoseStack pose, float partial) {
		if (WORN.isEmpty() || FirstPersonMode.isFirstPersonPass()) return;
		pose.scale(width(p, partial), 1, 1);
	}

	@SubscribeEvent
	public static void onRenderLiving(RenderLivingEvent.Pre<?, ?> event) {
		if (WORN.isEmpty() || !(event.getEntity() instanceof AbstractClientPlayer e) || FirstPersonMode.isFirstPersonPass() || e.isSpectator()) return;
		Face f = of(e);
		if (f == null || !f.mob || f.body.level() != e.level()) return;
		event.setCanceled(true);
		LivingEntity b = f.body;
		float partial = event.getPartialTick(), yaw = Mth.rotLerp(partial, e.yBodyRotO, e.yBodyRot), w = width(e, partial);
		b.setPos(e.position());
		b.xo = b.xOld = e.xo;
		b.yo = b.yOld = e.yo;
		b.zo = b.zOld = e.zo;
		b.yBodyRot = e.yBodyRot;
		b.yBodyRotO = e.yBodyRotO;
		b.yHeadRot = e.yHeadRot;
		b.yHeadRotO = e.yHeadRotO;
		b.setYRot(e.getYRot());
		b.yRotO = e.yRotO;
		b.setXRot(e.getXRot());
		b.xRotO = e.xRotO;
		b.hurtTime = e.hurtTime;
		b.hurtDuration = e.hurtDuration;
		b.deathTime = e.deathTime;
		b.setInvisible(e.isInvisible());
		PoseStack pose = event.getPoseStack();
		pose.pushPose();
		pose.mulPose(Axis.YP.rotationDegrees(-yaw));
		pose.scale(w, 1, 1);
		pose.mulPose(Axis.YP.rotationDegrees(yaw));
		try {
			Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(b).render(b, e.getViewYRot(partial), partial, pose, event.getMultiBufferSource(), event.getPackedLight());
		} catch (RuntimeException broken) {
			// a mob of another mod that needs more than its looks: from now on they are drawn as themselves
			AuraPoints.LOGGER.warn("New Face: cannot draw {}", b.getType(), broken);
			BROKEN.add(BuiltInRegistries.ENTITY_TYPE.getKey(b.getType()));
			WORN.remove(e.getId());
			ClientAuraState.clearFace(e.getId());
		}
		pose.popPose();
	}
}
