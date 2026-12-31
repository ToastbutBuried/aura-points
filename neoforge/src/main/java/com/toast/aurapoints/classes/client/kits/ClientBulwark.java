package com.toast.aurapoints.classes.client.kits;

import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.classes.client.moves.ClientMoves;
import com.toast.aurapoints.classes.core.Net;
import com.toast.aurapoints.classes.moves.Move;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.common.ItemAbilities;

import javax.annotation.Nullable;

/**
 * CLIENT ONLY. Bulwark's keys: left click and sprint while the shield is up. The game throws clicks away while an item is in
 * use, so they are read a moment before it does. The leap in front of a friend is flown here.
 */
@EventBusSubscriber(modid = ClassesAddon.ID, value = Dist.CLIENT)
final class ClientBulwark extends ClientKit {
	/** The one instance, for the packets and the tick before the game's own. */
	private static ClientBulwark it;

	private int clock, bashReady, throwReady, coverReady, buffered = -100, bashRest = 16, ward = -1;
	private float range = 8;
	/** The use key still held from before the throw: it must not suddenly use what is in the other hand. */
	private boolean swallow;
	@Nullable
	private Item thrown;
	@Nullable
	private Player looked;

	// the leap
	@Nullable
	private Vec3 from, to;
	private int leapFor, leapAt;
	private float yaw;
	private boolean turn;

	ClientBulwark() {
		it = this;
		Net.onClient("bulme", t -> {
			throwReady = clock + t.getInt("throw");
			coverReady = clock + t.getInt("cover");
			ward = t.getInt("ward");
			range = t.getFloat("range");
			bashRest = Math.max(1, t.getInt("bash"));
		});
		Net.onClient("bulno", t -> {
			// the server did not let us throw: the shield can be raised again
			LocalPlayer p = Minecraft.getInstance().player;
			if (p != null && thrown != null) p.getCooldowns().removeCooldown(thrown);
			thrown = null;
			swallow = false;
		});
		Net.onClient("bulleap", this::leap);
		Net.onClient("bulbash", t -> {
			float power = t.getFloat("p");
			ClientMoves.kick(-3 - 6 * power, 1 + 2 * power, 2 * power);
		});
		Net.onClient("bulup", t -> ClientMoves.kick(-9, 0, 2));
	}

	@Override
	void clear() {
		from = to = null;
		swallow = false;
		thrown = null;
		ward = -1;
		buffered = -100;
		throwReady = coverReady = bashReady = 0;
	}

	static boolean blocking(LocalPlayer p) {
		return p.isUsingItem() && p.getUseItem().canPerformAction(ItemAbilities.SHIELD_BLOCK);
	}

	// ---- keys

	@SubscribeEvent
	public static void before(ClientTickEvent.Pre event) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer p = mc.player;
		if (p == null || mc.isPaused() || !(ClientClasses.kit() instanceof ClientBulwark b)) return;
		b.keys(mc, p);
		b.fly(p);
	}

	private void keys(Minecraft mc, LocalPlayer p) {
		// nobody else counts these: old presses must not come up later
		boolean sprint = false, click = false;
		while (mc.options.keySprint.consumeClick()) sprint = true;
		if (!blocking(p) || mc.screen != null || !ClientMoves.free()) return;
		while (mc.options.keyAttack.consumeClick()) click = true;
		if (click) buffered = clock;
		if (clock - buffered <= 5 && clock >= bashReady) {
			buffered = -100;
			if (p.isShiftKeyDown() && ClientClasses.level >= 2 && clock >= throwReady) toss(p);
			else bash(mc, p);
			return;
		}
		if (sprint && clock >= coverReady && to == null) {
			Player f = friend(p);
			if (f == null) return;
			CompoundTag t = new CompoundTag();
			t.putInt("id", f.getId());
			send("cover", t);
		}
	}

	private void bash(Minecraft mc, LocalPlayer p) {
		bashReady = clock + bashRest;
		CompoundTag t = new CompoundTag();
		if (mc.hitResult instanceof EntityHitResult eh) t.putInt("id", eh.getEntity().getId());
		send("bash", t);
		ClientMoves.show(Move.SHIELD_BASH, -1);
		// the weight goes with it: a short step, never over an edge
		if (!p.onGround() || p.input.forwardImpulse < 0) return;
		Vec3 d = Vec3.directionFromRotation(0, p.getYRot());
		if (p.level().noBlockCollision(p, p.getBoundingBox().move(d.scale(0.9)).move(0, -1.2, 0))) return;
		p.setDeltaMovement(p.getDeltaMovement().add(d.scale(0.3)));
	}

	private void toss(LocalPlayer p) {
		thrown = p.getUseItem().getItem();
		send("throw");
		ClientMoves.show(Move.SHIELD_THROW, -1);
		// the same the server does now; its word follows
		p.getCooldowns().addCooldown(thrown, 100);
		p.stopUsingItem();
		swallow = true;
		bashReady = clock + Move.SHIELD_THROW.cooldown;
		throwReady = clock + 100;
	}

	/** The friend nearest to the crosshair. */
	@Nullable
	private Player friend(LocalPlayer p) {
		Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
		Player best = null;
		double most = Math.cos(Math.toRadians(22));
		for (Player o : p.level().players()) {
			if (o == p || !o.isAlive() || o.isSpectator() || o.isInvisible()) continue;
			Vec3 to = o.getBoundingBox().getCenter().subtract(eye);
			if (to.lengthSqr() > range * range) continue;
			double dot = to.normalize().dot(look);
			if (dot > most && p.hasLineOfSight(o)) {
				most = dot;
				best = o;
			}
		}
		return best;
	}

	@Override
	void click(LocalPlayer p, InputEvent.InteractionKeyMappingTriggered event) {
		if (!swallow || !event.isUseItem()) return;
		event.setCanceled(true);
		event.setSwingHand(false);
	}

	@Override
	void tick(LocalPlayer p) {
		clock++;
		if (swallow && (!Minecraft.getInstance().options.keyUse.isDown() || thrown == null || clock > bashReady && !p.getCooldowns().isOnCooldown(thrown))) swallow = false;
		looked = blocking(p) && to == null && clock >= coverReady ? friend(p) : null;
	}

	// ---- the leap

	private void leap(CompoundTag t) {
		LocalPlayer p = Minecraft.getInstance().player;
		if (p == null || p.isPassenger()) return;
		from = p.position();
		to = new Vec3(t.getDouble("x"), t.getDouble("y"), t.getDouble("z"));
		leapFor = Mth.clamp(t.getInt("n"), 2, 20);
		leapAt = 0;
		turn = t.contains("yaw");
		yaw = t.getFloat("yaw");
	}

	private void fly(LocalPlayer p) {
		if (to == null) return;
		if (p.isPassenger() || !p.isAlive() || !ClientMoves.free() || leapAt >= leapFor || leapAt > 1 && p.horizontalCollision || p.position().distanceToSqr(to) > 400) {
			to = null;
			Vec3 v = p.getDeltaMovement();
			p.setDeltaMovement(v.x * 0.15, Math.min(v.y, 0), v.z * 0.15);
			return;
		}
		leapAt++;
		float u = (float) leapAt / leapFor, up = 4 * u * (1 - u);
		Vec3 want = from.lerp(to, u).add(0, up * Math.min(0.9, 0.3 + 0.08 * from.distanceTo(to)), 0);
		p.setDeltaMovement(want.subtract(p.position()));
		if (turn) {
			// round to where the danger is, over the whole way
			p.setYRot(p.getYRot() + Mth.wrapDegrees(yaw - p.getYRot()) / (leapFor - leapAt + 1));
			p.setXRot(p.getXRot() + (8 - p.getXRot()) / (leapFor - leapAt + 1));
		}
	}

	@Override
	void movement(LocalPlayer p, MovementInputUpdateEvent event) {
		if (to == null) return;
		var in = event.getInput();
		in.forwardImpulse = in.leftImpulse = 0;
		in.jumping = false;
	}

	// ---- on the screen

	@Override
	@Nullable
	Component hint(LocalPlayer p) {
		if (!blocking(p)) return null;
		if (ward >= 0) {
			Entity w = p.level().getEntity(ward);
			if (w != null) return Component.literal("Covering " + w.getName().getString());
		}
		if (looked != null) return Component.literal("Sprint: cover " + looked.getName().getString());
		if (ClientClasses.level >= 2 && p.isShiftKeyDown() && clock >= throwReady) return Component.literal("Click: throw the shield");
		if (ClientClasses.bar >= 0.9f) return Component.literal("Click: full bash");
		return null;
	}

	/** A full bar shines. */
	@Override
	void hud(GuiGraphics g, LocalPlayer p, float partial) {
		if (ClientClasses.bar < 0.9f) return;
		int x = g.guiWidth() / 2 - 20, y = g.guiHeight() / 2 + 38, a = 110 + (int) (100 * Mth.sin((clock + partial) * 0.35f));
		g.renderOutline(x - 1, y - 1, 42, 4, Mth.clamp(a, 0, 255) << 24 | 0xFFFFFF);
	}
}
