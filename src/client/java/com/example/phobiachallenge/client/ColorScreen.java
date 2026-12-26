package com.example.phobiachallenge.client;

import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

/** Любой цвет названий и описаний через три ползунка, плюс темнота фона шкалы. */
public class ColorScreen extends Screen {
    private static final int W = 260, H = 200;
    private static final int[] PRESETS = {0xFFFFFF, 0x000000, 0xFF5555, 0xFF8800, 0xFFD166, 0x55FF55, 0x55FFFF, 0x3355FF, 0xFF55FF, 0x9AA0B4};
    private boolean editDesc = false;
    private int dragging = -1;

    public ColorScreen() {
        super(Text.literal("Цвета"));
    }

    @Override
    public boolean shouldPause() { return false; }

    private int color() { return editDesc ? HudSettings.descColor : HudSettings.nameColor; }

    private void setColor(int c) {
        if (editDesc) HudSettings.descColor = c; else HudSettings.nameColor = c;
    }

    private int left() { return (width - W) / 2; }

    private int top() { return (height - H) / 2; }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        int x = left(), y = top();
        ctx.fill(x, y, x + W, y + H, 0xF0161821);
        box(ctx, x + 10, y + 8, 116, "Цвет названий", !editDesc);
        box(ctx, x + 134, y + 8, 116, "Цвет описания", editDesc);

        int c = color();
        int[] values = {(c >> 16) & 255, (c >> 8) & 255, c & 255, HudSettings.background};
        String[] names = {"Красный", "Зелёный", "Синий", "Фон"};
        int[] bars = {0xFFFF5555, 0xFF55FF55, 0xFF5577FF, 0xFF9AA0B4};
        for (int i = 0; i < 4; i++) {
            int sy = y + 34 + i * 20;
            ctx.drawTextWithShadow(textRenderer, names[i], x + 10, sy + 2, 0xFFFFFFFF);
            ctx.fill(x + 70, sy + 4, x + 220, sy + 8, 0xFF404660);
            int knob = x + 70 + values[i] * 150 / 255;
            ctx.fill(knob - 3, sy, knob + 3, sy + 12, bars[i]);
            ctx.drawTextWithShadow(textRenderer, String.valueOf(values[i]), x + 228, sy + 2, 0xFFFFFFFF);
        }
        for (int i = 0; i < PRESETS.length; i++) {
            int px = x + 10 + i * 24;
            ctx.fill(px, y + 118, px + 20, y + 134, 0xFFFFFFFF);
            ctx.fill(px + 1, y + 119, px + 19, y + 133, 0xFF000000 | PRESETS[i]);
        }
        // пример на светлом фоне (как на снегу)
        ctx.fill(x + 10, y + 142, x + 250, y + 166, 0xFFE8EEF5);
        ctx.fill(x + 10, y + 142, x + 250, y + 166, HudSettings.background << 24);
        ctx.drawTextWithShadow(textRenderer, "Акрофобия", x + 18, y + 150, 0xFF000000 | HudSettings.nameColor);
        ctx.drawTextWithShadow(textRenderer, "(Высота >85)", x + 90, y + 150, 0xFF000000 | HudSettings.descColor);
        box(ctx, x + 70, y + 174, 120, "Готово", true);
    }

    private void box(DrawContext ctx, int x, int y, int w, String text, boolean active) {
        ctx.fill(x, y, x + w, y + 18, active ? 0xFFC0394B : 0xFF2A2E3D);
        ctx.drawCenteredTextWithShadow(textRenderer, text, x + w / 2, y + 5, 0xFFFFFFFF);
    }

    private void slide(int i, double mouseX) {
        int v = (int) Math.max(0, Math.min(255, (mouseX - left() - 70) * 255 / 150));
        if (i == 3) {
            HudSettings.background = v;
            return;
        }
        int shift = 16 - i * 8;
        setColor((color() & ~(255 << shift)) | (v << shift));
    }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        double mx = click.x() - left(), my = click.y() - top();
        if (my >= 8 && my < 26) {
            if (mx >= 10 && mx < 126) editDesc = false;
            if (mx >= 134 && mx < 250) editDesc = true;
            return true;
        }
        for (int i = 0; i < 4; i++) {
            if (mx >= 64 && mx < 226 && my >= 34 + i * 20 && my < 48 + i * 20) {
                dragging = i;
                slide(i, click.x());
                return true;
            }
        }
        if (my >= 118 && my < 134 && mx >= 10 && mx < 250) {
            setColor(PRESETS[(int) (mx - 10) / 24]);
            return true;
        }
        if (my >= 174 && my < 192 && mx >= 70 && mx < 190) {
            close();
            return true;
        }
        return super.mouseClicked(click, doubled);
    }

    @Override
    public boolean mouseDragged(Click click, double offsetX, double offsetY) {
        if (dragging >= 0) {
            slide(dragging, click.x());
            return true;
        }
        return super.mouseDragged(click, offsetX, offsetY);
    }

    @Override
    public boolean mouseReleased(Click click) {
        dragging = -1;
        return super.mouseReleased(click);
    }

    @Override
    public void close() {
        HudSettings.save();
        client.setScreen(new PhobiaScreen());
    }
}
