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
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

import javax.annotation.Nullable;

/** CLIENT ONLY. The own hunter: sharpening and the Big Swing on the right click, what the crosshair is on, and the signs for it. */
@EventBusSubscriber(modid = ClassesAddon.ID, value = Dist.CLIENT)
final class ClientHunter extends ClientKit {
	/** The wind-up shows and counts from here: a tap is no swing. */
	private static final int TAP = 3;
	private static final int GOLD = 0xFFC83D;

	private static int swingTicks = 18, flashTicks = 6, maxTicks = 60, studyTicks = 30;
	private static int eyeing = -1, eyed;
	private static float zoom, zoomO, dull = 0.3f, dullBite = 0.34f, arrowBite = 0.5f;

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

	@Override
	void clear() {
		charging = whetting = false;
		eyeing = -1;
		held = 0;
		ready = 0;
	}

	@Override
	void click(LocalPlayer p, InputEvent.InteractionKeyMappingTriggered event) {
		if (event.isAttack()) {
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
					mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.AMETHYST_BLOCK_CHIME, 1.9f, 1));
					mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BELL.value(), 1.8f, 0.4f));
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
		if (eyeing >= 0) eyed++;
		zoomO = zoom;
		zoom += ((eyeing >= 0 ? Math.min(1, eyed / (float) studyTicks) : 0) - zoom) * 0.35f;
	}

	/** -1 = not winding up, 0..1 on the way to the flash, 1 = in it, 2 = too late. */
	private float charge(float partial) {
		if (!charging || held < TAP) return -1;
		float t = held - TAP + partial;
		return t < swingTicks ? t / swingTicks : t <= swingTicks + flashTicks ? 1 : 2;
	}

	private static final String[] SAYS = {"Head: dazes", "Arms: weaker hits", "Legs: trips"};

	@Nullable
	@Override
	Component hint(LocalPlayer p) {
		float c = charge(0);
		if (c >= 0) return c == 1 ? Component.literal("Let go!").withStyle(s -> s.withColor(GOLD)) : null;
		if (whetting) return null;
		int zone = ClientHunterMarks.aimed(p, 1);
		if (zone >= 0) {
			ClientHunterMarks.Mark m = ClientHunterMarks.of(p.getId());
			boolean bow = HunterGear.bow(p.getMainHandItem()), blunt = !bow && ClientClasses.bar >= 0 && ClientClasses.bar < dull;
			int more = m == null ? 1 : Math.max(1, Mth.ceil((0.999f - m.bitten[zone]) / (bow ? arrowBite : blunt ? dullBite : 1)));
			return Component.literal(SAYS[zone] + (more > 1 ? ", " + more + " hits" : ""));
		}
		if (HunterGear.blade(p.getMainHandItem()) && ClientClasses.bar >= 0 && ClientClasses.bar < dull) {
			if (HunterGear.acts(p, p.getOffhandItem())) return Component.literal("Blunt. Free your off hand to sharpen");
			return Component.literal("Blunt.  ").append(MovesHud.key(Component.literal("Sneak"))).append(" + hold ").append(MovesHud.key(MovesHud.name(Minecraft.getInstance().options.keyUse))).append("  sharpen");
		}
		return null;
	}

	@Override
	void hud(GuiGraphics g, LocalPlayer p, float partial) {
		float cx = g.guiWidth() / 2f, cy = g.guiHeight() / 2f;
		if (eyeing >= 0) {
			// four corners close in on what is being read
			float u = Mth.clamp((eyed + partial) / studyTicks, 0, 1), r = Mth.lerp(ClientHunterLook.ease(u), 19, 7);
			int rgb = 0xFF000000 | (u > 0.92f ? 0xFFFFFF : GOLD);
			for (int sx = -1; sx <= 1; sx += 2) for (int sy = -1; sy <= 1; sy += 2) {
				bit(g, cx + sx * r, cy + sy * r, -sx * 4, 1, rgb);
				bit(g, cx + sx * r, cy + sy * r, 1, -sy * 4, rgb);
			}
		}
		float c = charge(partial);
		if (c >= 0) {
			// two marks run at the crosshair; when they meet it, let go
			float r = c >= 1 ? 6 : Mth.lerp(c, 26, 6);
			int rgb = c == 1 ? (clock % 2 == 0 ? 0xFFFFFFFF : 0xFF000000 | GOLD) : c > 1 ? 0xFF8A8F98 : 0xFF000000 | GOLD;
			for (int s = -1; s <= 1; s += 2) for (int i = 0; i < 4; i++) bit(g, cx + s * (r + i), cy - i - 0.5f, 1, 2 * i + 1, rgb);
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
