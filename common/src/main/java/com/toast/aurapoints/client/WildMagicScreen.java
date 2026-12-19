package com.toast.aurapoints.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.math.Axis;
import com.toast.aurapoints.ability.AuraSounds;
import com.toast.aurapoints.config.AuraClientConfig;
import com.toast.aurapoints.item.Icons;
import com.toast.aurapoints.network.TrialHud;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/**
 * CLIENT ONLY. The window over {@link WildMagicSpinner} (5.88.0): while it spins it only catches the skip key (the
 * spinner itself is a HUD layer, so it goes on when this is closed); then the whole set with a stamped verdict and
 * Ready / Reroll. Never opens over another window, and closes by itself.
 */
public final class WildMagicScreen extends Screen {

	private static final int PW = 196, ROW = 15;
	/** Clicks and keys meant for something else (a skip, the fight) don't answer the question. */
	private static final long GUARD = 450;
	private boolean stamped;
	private long clickedAt;

	private WildMagicScreen() {
		super(Component.literal("Wild Magic"));
	}

	static void open(Minecraft mc) {
		if (mc.screen == null || mc.screen instanceof BlessingPicker.Window) mc.setScreen(new WildMagicScreen());
		else if (mc.screen instanceof WildMagicScreen s) s.stamped = false;
	}

	static void command(String command) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) mc.player.connection.sendCommand(command);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void tick() {
		if (!WildMagicSpinner.busy()) onClose();
	}

	@Override
	public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
		// the game stays visible, no blur
	}

	private int rows() {
		return WildMagicSpinner.ask == null ? 0 : WildMagicSpinner.ask.values.size();
	}

	private int panelHeight() {
		return 22 + rows() * ROW + 40;
	}

	private int left() {
		return (width - PW) / 2;
	}

	private int top() {
		return Math.max(6, (height - panelHeight()) / 2 - 12);
	}

	private int[] readyButton() {
		return new int[]{left() + 8, top() + 22 + rows() * ROW + 6, 70, 17};
	}

	private int[] rerollButton() {
		return new int[]{left() + 84, top() + 22 + rows() * ROW + 6, PW - 92, 17};
	}

	private static boolean in(int[] b, double x, double y) {
		return x >= b[0] && x < b[0] + b[2] && y >= b[1] && y < b[1] + b[3];
	}

	/** An answer is on its way (asked again after a second: the server may have refused). */
	private boolean waiting() {
		return System.currentTimeMillis() - clickedAt < 1000;
	}

	private void ready() {
		if (guarded()) return;
		clickedAt = System.currentTimeMillis();
		ClientSounds.ui(AuraSounds.UI_BUTTON_CLICK.value(), 0.7f, 1.3f);
		command("aura arena match blessing ready");
	}

	private void reroll() {
		if (guarded() || WildMagicSpinner.ask.price < 0) return;
		clickedAt = System.currentTimeMillis();
		ClientSounds.ui(AuraSounds.UI_BUTTON_CLICK.value(), 0.7f, 0.9f);
		command("aura arena match blessing reroll " + WildMagicSpinner.ask.set);
	}

	private boolean guarded() {
		return WildMagicSpinner.ask == null || System.currentTimeMillis() - WildMagicSpinner.ask.since < GUARD || waiting();
	}

	@Override
	public boolean keyPressed(int key, int scan, int mods) {
		if (WildMagicSpinner.spinning() && (key == InputConstants.KEY_SPACE || key == InputConstants.KEY_RETURN)) {
			WildMagicSpinner.skip();
			return true;
		}
		if (WildMagicSpinner.ask != null) {
			if (key == InputConstants.KEY_1 || key == InputConstants.KEY_RETURN) {
				ready();
				return true;
			}
			if (key == InputConstants.KEY_2 || key == InputConstants.KEY_R) {
				reroll();
				return true;
			}
		}
		// the chat key opens the chat, where the buttons are too
		if (minecraft != null && minecraft.options.keyChat.matches(key, scan)) {
			minecraft.setScreen(new net.minecraft.client.gui.screens.ChatScreen(""));
			return true;
		}
		return super.keyPressed(key, scan, mods);
	}

	@Override
	public boolean mouseClicked(double x, double y, int button) {
		if (WildMagicSpinner.spinning()) {
			WildMagicSpinner.skip();
			return true;
		}
		if (WildMagicSpinner.ask != null && button == 0) {
			if (in(readyButton(), x, y)) ready();
			else if (in(rerollButton(), x, y)) reroll();
			return true;
		}
		return super.mouseClicked(x, y, button);
	}

	/** The whole set in one word: the average of its values. */
	private static Object[] verdict(WildMagicSpinner.Ask a) {
		int sum = 0;
		for (var e : a.values) sum += e.value();
		int mean = a.values.isEmpty() ? 100 : sum / a.values.size();
		String word = mean <= 55 ? "JACKPOT" : mean <= 75 ? "LUCKY" : mean <= 100 ? "FAIR" : mean <= 120 ? "ROUGH" : "CURSED";
		return new Object[]{word, WildMagicSpinner.color(mean), mean};
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
		super.render(g, mouseX, mouseY, partialTick);
		if (WildMagicSpinner.spinning()) {
			TrialHud.text(g, font, "Space or click: skip", width / 2f, height - 74, 0.6f, 0xB0E6E2F2);
			return;
		}
		WildMagicSpinner.Ask a = WildMagicSpinner.ask;
		if (a == null) return;
		long now = System.currentTimeMillis(), age = now - a.since;
		boolean calm = AuraClientConfig.calm();
		float in = calm ? 1 : Mth.clamp(age / 220f, 0, 1), ease = 1 - (1 - in) * (1 - in);
		int x = left(), y = top(), h = panelHeight();
		g.pose().pushPose();
		g.pose().translate(0, (1 - ease) * 14, 350);
		g.fill(x + 1, y + 1, x + PW - 1, y + h - 1, 0xF20E0D16);
		TrialHud.outline(g, x, y, PW, h, 0xFF000000 | WildMagicSpinner.PURPLE);
		g.drawString(font, "Wild Magic", x + 9, y + 8, 0xFFE9D4FF, true);
		int row = y + 22;
		for (int i = 0; i < a.values.size(); i++, row += ROW) {
			var e = a.values.get(i);
			int rgb = WildMagicSpinner.color(e.value());
			// the rows come in one after another
			float show = calm ? 1 : Mth.clamp((age - 80 - i * 55) / 160f, 0, 1);
			if (show <= 0) continue;
			g.pose().pushPose();
			g.pose().translate(x + 15, row + 7, 0);
			g.pose().scale(0.75f, 0.75f, 1);
			var icon = Icons.ability(e.ability());
			if (!icon.isEmpty()) g.renderFakeItem(icon, -8, -8);
			g.pose().popPose();
			String name = e.ability().displayName;
			float fit = Math.min(0.8f, 78f / font.width(name));
			g.pose().pushPose();
			g.pose().translate(x + 26, row + 7 - 4 * fit, 0);
			g.pose().scale(fit, fit, 1);
			g.drawString(font, name, 0, 0, 0xFFE6E2F2, false);
			g.pose().popPose();
			// the bar starts at 100% in the middle: left = shorter, right = longer
			int mid = x + 130, len = Math.round((e.value() - 100) * (e.value() <= 100 ? 24 / 80f : 24 / 50f) * show);
			g.fill(mid - 24, row + 6, mid + 25, row + 8, 0xFF2A2838);
			g.fill(Math.min(mid, mid + len), row + 5, Math.max(mid, mid + len) + 1, row + 9, 0xFF000000 | rgb);
			g.fill(mid, row + 3, mid + 1, row + 11, 0xFF8C86A4);
			String v = e.value() + "%";
			g.drawString(font, v, x + PW - 9 - font.width(v), row + 3, 0xFF000000 | rgb, true);
		}
		boolean busy = waiting();
		button(g, readyButton(), "[1] Ready", 0x46E886, mouseX, mouseY, !busy);
		String again = a.price < 0 ? "No rerolls left" : a.price == 0 ? "[2] Reroll all - " + a.free + " free" : "[2] Reroll all - " + a.price + " Aura";
		button(g, rerollButton(), again, WildMagicSpinner.PURPLE, mouseX, mouseY, !busy && a.price >= 0);
		long left = Math.max(0, a.until - now);
		int bar = Math.round((PW - 16) * Mth.clamp(left / (float) Math.max(1, a.until - a.since), 0, 1));
		g.fill(x + 8, y + h - 6, x + PW - 8, y + h - 4, 0xFF2A2838);
		g.fill(x + 8, y + h - 6, x + 8 + bar, y + h - 4, 0xFF000000 | WildMagicSpinner.PURPLE);
		TrialHud.text(g, font, (a.all > 1 ? a.done + "/" + a.all + " ready - " : "") + (left + 999) / 1000 + "s", x + PW / 2f, y + h - 13, 0.5f, 0xFFB9B2CC);

		// the verdict, stamped on when the rows are in
		long stampAt = calm ? 0 : 260 + a.values.size() * 55L;
		if (age > stampAt) {
			Object[] verdict = verdict(a);
			if (!stamped) {
				stamped = true;
				ClientSounds.ui(AuraSounds.WILD_SLAM.value(), 0.8f, (int) verdict[2] <= 100 ? 1.1f : 0.75f);
				if (!calm) CameraFx.punch(0.25f, 0.005f);
			}
			float u = calm ? 1 : Mth.clamp((age - stampAt) / 110f, 0, 1), size = 1 + 1.6f * (1 - u) * (1 - u);
			String word = (String) verdict[0];
			int rgb = (int) verdict[1], w = font.width(word);
			g.pose().pushPose();
			g.pose().translate(x + PW - 32, y + 10, 160);
			g.pose().mulPose(Axis.ZP.rotationDegrees(-7));
			g.pose().scale(size, size, 1);
			g.fill(-w / 2 - 4, -7, w / 2 + 4, 7, HudColors.argb(u, 0x0E0D16));
			TrialHud.outline(g, -w / 2 - 5, -8, w + 10, 16, HudColors.argb(u, rgb));
			g.drawString(font, word, -w / 2, -4, HudColors.argb(Math.max(0.05f, u), rgb), false);
			g.pose().popPose();
		} else stamped = false;
		g.pose().popPose();
	}

	private void button(GuiGraphics g, int[] b, String text, int rgb, int mouseX, int mouseY, boolean on) {
		boolean over = on && in(b, mouseX, mouseY);
		int c = on ? rgb : 0x6A6478;
		g.fill(b[0] + 1, b[1] + 1, b[0] + b[2] - 1, b[1] + b[3] - 1, over ? 0xFF000000 | HudColors.mix(0x0E0D16, c, 0.4f) : 0xFF1B1928);
		TrialHud.outline(g, b[0], b[1], b[2], b[3], 0xFF000000 | (over ? HudColors.mix(c, 0xFFFFFF, 0.4f) : c));
		float fit = Math.min(0.8f, (b[2] - 8f) / font.width(text));
		TrialHud.text(g, font, text, b[0] + b[2] / 2f, b[1] + b[3] / 2f - 4 * fit, fit, 0xFF000000 | (on ? 0xF4F1FF : 0x9A94A8));
	}
}
