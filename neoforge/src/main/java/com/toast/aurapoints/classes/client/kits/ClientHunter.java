package com.toast.aurapoints.classes.client.kits;

import com.toast.aurapoints.classes.ClassesAddon;
import com.toast.aurapoints.classes.kits.HunterGear;
import com.toast.aurapoints.classes.kits.HunterSpots;
import com.toast.aurapoints.classes.client.moves.ClientMoves;
import com.toast.aurapoints.classes.client.moves.MovesHud;
import com.toast.aurapoints.classes.core.Net;
import com.toast.aurapoints.classes.moves.Move;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.event.entity.player.ArrowLooseEvent;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;

/** CLIENT ONLY. The own hunter: sharpening and the Big Swing on the right click, what the crosshair is on, and the signs for it. */
@EventBusSubscriber(modid = ClassesAddon.ID, value = Dist.CLIENT)
final class ClientHunter extends ClientKit {
	/** The wind-up shows and counts from here: a tap is no swing. */
	private static final int TAP = 3;
	private static final int GOLD = 0xFFC83D;

	private static int swingTicks = 18, flashTicks = 6, maxTicks = 60, studyTicks = 30;
	private static int eyeing = -1, eyed;
	private static float zoom, zoomO, dull = 0.3f, dullBite = 0.34f, arrowBite = 0.5f;
	private static int holdTicks = 20, bowRest = 60;
	private static float sight = 24;

	/** What the own hits have read of somebody. */
	private static final class Known {
		float share;
		int left, shown;
	}

	private static final Map<Integer, Known> KNOWN = new HashMap<>();
	/** Read not long ago: ticks until it may be read again. */
	private static final Map<Integer, Integer> RESTING = new HashMap<>();

	static {
		ClientHunterMarks.init();
		ClientHunterLook.init();
		Net.onClient("huncfg", t -> {
			swingTicks = Math.max(8, t.getInt("s"));
			flashTicks = Math.max(1, t.getInt("f"));
			maxTicks = Math.max(swingTicks, t.getInt("m"));
			dull = t.getFloat("bl");
			dullBite = Math.max(0.01f, t.getFloat("bb"));
			arrowBite = Math.max(0.01f, t.getFloat("ba"));
			holdTicks = Math.max(1, t.getInt("bh"));
			bowRest = Math.max(0, t.getInt("br"));
			sight = Math.max(1, t.getFloat("sr"));
		});
		Net.onClient("hunread", t -> {
			Known k = KNOWN.computeIfAbsent(t.getInt("id"), id -> new Known());
			k.share = t.getFloat("v");
			k.left = t.getInt("left");
			// the newest one is the one in the picture
			KNOWN.values().forEach(o -> o.shown = 0);
			k.shown = 30;
		});
		Net.onClient("hunbow", t -> {
			if (ClientClasses.kit() instanceof ClientHunter h) h.bowReady = h.clock + t.getInt("r");
		});
		Net.onClient("hunlook", t -> {
			eyeing = t.getInt("id");
			studyTicks = Math.max(1, t.getInt("t"));
			eyed = 0;
		});
	}

	/** The right button was up a moment ago: only a new press starts something, a held one belongs to what it began on. */
	private boolean fresh = true;
	/** This press was ours: nothing else gets it until the button is up. */
	private boolean ours;
	private boolean charging, whetting;
	private int held, slot, clock, ready;
	// the bow: rests until, since when the shot is ready (-1 = it is not)
	private int bowReady, bowSince = -1;
	/** Who is in the crosshair, how long the two lines about them were there. */
	private int foe = -1, last = -1, toldStudy, toldSwing;
	private boolean near;

	/** The server says somebody is studied now, or was and needs a rest. */
	static void studied(int id) {
		KNOWN.remove(id);
	}

	static void rests(int id, int ticks) {
		RESTING.put(id, ticks);
	}

	@Override
	void clear() {
		charging = whetting = false;
		eyeing = -1;
		held = 0;
		ready = 0;
		bowReady = 0;
		bowSince = foe = -1;
		KNOWN.clear();
		RESTING.clear();
	}

	@Override
	void click(LocalPlayer p, InputEvent.InteractionKeyMappingTriggered event) {
		if (event.isAttack()) {
			float t = ClientMoves.time(p.getId(), Move.FINISH_CLEAVE, 1);
			boolean busy = t >= 0 && t < Move.FINISH_CLEAVE.cooldown;
			if (HunterGear.blade(p.getMainHandItem()) && (busy || ClientClasses.finish && ClientMoves.free())) {
				event.setCanceled(true);
				event.setSwingHand(false);
				if (busy) return;
				// the server ends these two by itself
				charging = whetting = false;
				send("finish");
				ClientMoves.show(Move.FINISH_CLEAVE, -1);
				p.resetAttackStrengthTicker();
				return;
			}
			if (charging) uncharge();
			if (whetting) unwhet();
			int zone = ClientHunterMarks.aimed(p, 1);
			if (zone >= 0 && HunterGear.blade(p.getMainHandItem())) aim(p, zone);
			return;
		}
		if (!event.isUseItem()) return;
		if (ours) {
			event.setCanceled(true);
			event.setSwingHand(false);
			return;
		}
		if (event.getHand() != InteractionHand.MAIN_HAND) return;
		boolean first = fresh;
		fresh = false;
		if (!first || !HunterGear.blade(p.getMainHandItem()) || !ClientMoves.free() || !QuietClick.nothing(p, Minecraft.getInstance().hitResult)) return;
		if (p.isShiftKeyDown()) {
			if (ClientClasses.bar < 0 || ClientClasses.bar > 0.995f) return;
			whetting = true;
			send("whet");
			ClientMoves.show(Move.WHET, -1);
		} else {
			if (ClientClasses.level < 2 || !HunterGear.axe(p.getMainHandItem()) || clock < ready) return;
			charging = true;
		}
		held = 0;
		slot = p.getInventory().selected;
		ours = true;
		event.setCanceled(true);
		event.setSwingHand(false);
	}

	private static void aim(LocalPlayer p, int zone) {
		ClientHunterMarks.Mark m = ClientHunterMarks.of(p.getId());
		if (m == null) return;
		CompoundTag t = new CompoundTag();
		t.putInt("id", m.id);
		t.putInt("z", zone);
		send("aim", t);
	}

	private void uncharge() {
		charging = false;
		if (held > TAP) {
			send("uncharge");
			ClientMoves.show(Move.NONE, -1);
		}
	}

	private void unwhet() {
		whetting = false;
		send("unwhet");
		ClientMoves.show(Move.NONE, -1);
	}

	@Override
	void tick(LocalPlayer p) {
		Minecraft mc = Minecraft.getInstance();
		clock++;
		boolean down = mc.options.keyUse.isDown() && mc.screen == null;
		if (charging) {
			boolean may = ClientMoves.free() && p.getInventory().selected == slot && HunterGear.axe(p.getMainHandItem()) && mc.screen == null;
			int t = held - TAP;
			if (!may || t > maxTicks) uncharge();
			else if (down) {
				held++;
				if (held == TAP) {
					send("charge");
					ClientMoves.show(Move.BIG_CHARGE, -1);
				} else if (held - TAP == swingTicks) {
					flash(mc);
				}
			} else if (t < 8) uncharge();
			else {
				charging = false;
				ready = clock + Move.BIG_SWING.cooldown;
				int zone = ClientHunterMarks.aimed(p, 1);
				if (zone >= 0) aim(p, zone);
				CompoundTag tag = new CompoundTag();
				tag.putInt("t", t);
				send("swing", tag);
				ClientMoves.show(Move.BIG_SWING, -1);
				p.resetAttackStrengthTicker();
			}
		}
		if (whetting) {
			held++;
			if (!down || !p.isShiftKeyDown() || p.getInventory().selected != slot || !ClientMoves.free()) unwhet();
			else if (held > 26) whetting = false;
		}
		if (!mc.options.keyUse.isDown()) {
			fresh = true;
			ours = false;
		}
		if (ClientMoves.time(p.getId(), Move.FINISH_CLEAVE, 1) == Move.FINISH_CLEAVE.contact) ClientMoves.kick(9, 0, 3);
		draw(mc);
		if (clock % 2 == 0) foe = foe(p);
		if (foe >= 0 && eyeing < 0) {
			if (canStudy(p)) toldStudy++;
			else if (near && maySwing(p)) toldSwing++;
		}
		KNOWN.entrySet().removeIf(e -> {
			if (e.getValue().shown > 0) e.getValue().shown--;
			return e.getKey() != eyeing && --e.getValue().left <= 0;
		});
		RESTING.replaceAll((id, left) -> left - 1);
		RESTING.values().removeIf(left -> left <= 0);
		if (eyeing >= 0) eyed++;
		zoomO = zoom;
		zoom += ((eyeing >= 0 ? Math.min(1, read(eyeing) + eyed / (float) studyTicks) : 0) - zoom) * 0.35f;
	}

	/** -1 = not winding up, 0..1 on the way to the flash, 1 = in it, 2 = too late. */
	private float charge(float partial) {
		if (!charging || held < TAP) return -1;
		float t = held - TAP + partial;
		return t < swingTicks ? t / swingTicks : t <= swingTicks + flashTicks ? 1 : 2;
	}

	private static float read(int id) {
		Known k = KNOWN.get(id);
		return k == null ? 0 : k.share;
	}

	// ---- the bow

	/** -1 = nothing to wait for, 0..1 = fully drawn and on the way, 1 = the shot is ready. */
	private float power(LocalPlayer p, float partial) {
		if (ClientClasses.level < 2 || !p.isUsingItem() || p.getUsedItemHand() != InteractionHand.MAIN_HAND || !HunterGear.longbow(p.getUseItem()) || !ClientMoves.free()) return -1;
		float t = Math.min(p.getTicksUsingItem() + partial - HunterGear.DRAWN, holdTicks - (bowReady - clock - partial));
		return t < 0 ? -1 : Math.min(1, t / holdTicks);
	}

	private void draw(Minecraft mc) {
		if (power(mc.player, 0) < 1) bowSince = -1;
		else if (bowSince < 0) {
			bowSince = clock;
			flash(mc);
		}
	}

	/** Now! The same two notes for the axe and the bow. */
	private static void flash(Minecraft mc) {
		mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.AMETHYST_BLOCK_CHIME, 1.9f, 1));
		mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BELL.value(), 1.8f, 0.4f));
	}

	/** The own string is let go: show it at once, the server's word comes later. */
	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onLoose(ArrowLooseEvent event) {
		if (!event.getLevel().isClientSide || !(event.getEntity() instanceof LocalPlayer p) || !(ClientClasses.kit() instanceof ClientHunter h) || h.power(p, 0) < 1) return;
		h.bowReady = h.clock + bowRest;
		ClientMoves.show(Move.BOW_POWER, -1);
	}

	// ---- what is possible

	/** The enemy in the crosshair, as far as one can study; -1 = none. The server has the last word about who is one. */
	private int foe(LocalPlayer p) {
		near = false;
		if (!HunterGear.any(p.getMainHandItem())) return -1;
		Vec3 eye = p.getEyePosition(), way = p.getLookAngle().scale(sight);
		EntityHitResult hit = ProjectileUtil.getEntityHitResult(p, eye, eye.add(way), p.getBoundingBox().expandTowards(way).inflate(1),
				e -> e instanceof LivingEntity && e.isAlive() && (e instanceof Enemy || e instanceof Mob m && m.isAggressive()) && !e.isInvisibleTo(p), sight * sight);
		if (hit == null || !p.hasLineOfSight(hit.getEntity())) return -1;
		int id = hit.getEntity().getId();
		if (id != last) toldStudy = toldSwing = 0;
		last = id;
		near = hit.getLocation().distanceTo(eye) < p.entityInteractionRange() + 0.8;
		return id;
	}

	/** Could a Big Swing begin right now? */
	private boolean maySwing(LocalPlayer p) {
		return ClientClasses.level >= 2 && clock >= ready && HunterGear.axe(p.getMainHandItem()) && !HunterGear.acts(p, p.getOffhandItem()) && !p.isShiftKeyDown() && ClientMoves.free();
	}

	private static Component hold(String what) {
		return Component.literal("Hold ").append(MovesHud.key(MovesHud.name(Minecraft.getInstance().options.keyUse))).append("  " + what);
	}

	private static final String[] SAYS = {"Head: dazes", "Arms: weaker hits", "Legs: trips"};

	@Nullable
	@Override
	Component hint(LocalPlayer p) {
		float c = charge(0);
		if (c >= 0) return c == 1 ? Component.literal("Let go: Big Swing").withStyle(s -> s.withColor(GOLD)) : null;
		float b = power(p, 0);
		if (b >= 0) return b >= 1 ? Component.literal("Let go: Power Shot").withStyle(s -> s.withColor(GOLD)) : Component.literal("Keep holding: Power Shot");
		if (whetting || eyeing >= 0 || ClientMoves.time(p.getId(), Move.FINISH_CLEAVE, 0) >= 0) return null;
		int zone = ClientHunterMarks.aimed(p, 1);
		if (zone >= 0) {
			ClientHunterMarks.Mark m = ClientHunterMarks.of(p.getId());
			boolean bow = HunterGear.bow(p.getMainHandItem()), blunt = !bow && ClientClasses.bar >= 0 && ClientClasses.bar < dull;
			int more = m == null ? 1 : Math.max(1, Mth.ceil((0.999f - m.bitten[zone]) / (bow ? arrowBite : blunt ? dullBite : 1)));
			if (blunt && more > 1 && maySwing(p)) return hold("Big Swing breaks it");
			String says = SAYS[zone] + (more > 1 ? ", " + more + (bow ? " arrows" : " hits") : "");
			return bow ? Component.literal(says) : MovesHud.key(MovesHud.name(Minecraft.getInstance().options.keyAttack)).append("  " + says);
		}
		if (HunterGear.blade(p.getMainHandItem()) && ClientClasses.bar >= 0 && ClientClasses.bar < dull) {
			if (HunterGear.acts(p, p.getOffhandItem())) return Component.literal("Blunt. Free your off hand to sharpen");
			return Component.literal("Blunt.  ").append(MovesHud.key(Component.literal("Sneak"))).append(" + hold ").append(MovesHud.key(MovesHud.name(Minecraft.getInstance().options.keyUse))).append("  sharpen");
		}
		if (foe < 0) return null;
		// a few seconds for each enemy: by then it is known
		if (canStudy(p)) return toldStudy > TOLD ? null : MovesHud.key(Component.literal("Sneak")).append(" + look  find weak spots");
		return near && maySwing(p) && toldSwing <= TOLD ? hold("Big Swing") : null;
	}

	private static final int TOLD = 70;

	private boolean canStudy(LocalPlayer p) {
		ClientHunterMarks.Mark m = ClientHunterMarks.of(p.getId());
		return (m == null || m.id != foe) && !RESTING.containsKey(foe) && p.level().getEntity(foe) instanceof LivingEntity e && !HunterSpots.of(e).isEmpty();
	}

	@Override
	void hud(GuiGraphics g, LocalPlayer p, float partial) {
		float cx = g.guiWidth() / 2f, cy = g.guiHeight() / 2f;
		if (eyeing >= 0) {
			corners(g, cx, cy, Mth.clamp(read(eyeing) + (eyed + partial) / studyTicks, 0, 1), 0);
		} else if (charge(partial) < 0 && power(p, partial) < 0) {
			// what the hits have read: right after one, and whenever that enemy is in the crosshair
			Known k = KNOWN.get(foe);
			if (k == null) for (Known o : KNOWN.values()) if (o.shown > 0) k = o;
			if (k != null) corners(g, cx, cy, k.share, Math.max(0, (k.shown - partial - 24) / 6));
		}
		float c = charge(partial);
		if (c < 0) {
			c = power(p, partial);
			// it stays ready: a short flash, then a steady light
			if (c >= 1 && clock - bowSince > 6) {
				for (int s = -1; s <= 1; s += 2) for (int i = 0; i < 4; i++) bit(g, cx + s * (6 + i), cy - i - 0.5f, 1, 2 * i + 1, 0xFF000000 | GOLD);
				return;
			}
		}
		if (c >= 0) {
			// two marks run at the crosshair; when they meet it, let go
			float r = c >= 1 ? 6 : Mth.lerp(c, 26, 6);
			int rgb = c == 1 ? (clock % 2 == 0 ? 0xFFFFFFFF : 0xFF000000 | GOLD) : c > 1 ? 0xFF8A8F98 : 0xFF000000 | GOLD;
			for (int s = -1; s <= 1; s += 2) for (int i = 0; i < 4; i++) bit(g, cx + s * (r + i), cy - i - 0.5f, 1, 2 * i + 1, rgb);
		}
	}

	/** The picture of a study: four corners close in on what is being read. {@code pop} = a hit just added to it, they jump. */
	private static void corners(GuiGraphics g, float cx, float cy, float u, float pop) {
		float r = Mth.lerp(ClientHunterLook.ease(u), 19, 7) + 3 * pop;
		int rgb = 0xFF000000 | (u > 0.92f || pop > 0 ? 0xFFFFFF : GOLD);
		for (int sx = -1; sx <= 1; sx += 2) for (int sy = -1; sy <= 1; sy += 2) {
			bit(g, cx + sx * r, cy + sy * r, -sx * 4, 1, rgb);
			bit(g, cx + sx * r, cy + sy * r, 1, -sy * 4, rgb);
		}
	}

	/** A little bar with a dark edge; a negative size goes the other way. */
	private static void bit(GuiGraphics g, float x, float y, int w, int h, int argb) {
		g.pose().pushPose();
		g.pose().translate(x, y, 0);
		int x0 = Math.min(0, w), x1 = Math.max(0, w), y0 = Math.min(0, h), y1 = Math.max(0, h);
		g.fill(x0 - 1, y0 - 1, x1 + 1, y1 + 1, 0x90000000);
		g.fill(x0, y0, x1, y1, argb);
		g.pose().popPose();
	}

	/** Reading somebody: the view goes a little nearer. */
	@SubscribeEvent
	public static void onFov(ViewportEvent.ComputeFov event) {
		float z = Mth.lerp((float) event.getPartialTick(), zoomO, zoom);
		if (z > 0.01f && event.usedConfiguredFov()) event.setFOV(event.getFOV() * (1 - 0.14f * z * Minecraft.getInstance().options.fovEffectScale().get().floatValue()));
	}
}
