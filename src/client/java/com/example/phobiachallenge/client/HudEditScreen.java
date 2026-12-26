package com.example.phobiachallenge.client;

import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

/** Пустой экран: тащи шкалу мышкой, за жёлтый уголок меняй размер. */
public class HudEditScreen extends Screen {
    private PhobiaHud.Box box;
    private boolean moving, resizing;
    private double grabX, grabY;
    private float startScale;
    private int startWidth, startX;

    public HudEditScreen() {
        super(Text.literal("Настройка шкалы"));
    }

    @Override
    public boolean shouldPause() { return false; }

    @Override
    public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
        // без затемнения и размытия, чтобы было видно игру
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        box = PhobiaHud.draw(ctx, true);
        ctx.fill(box.x() + box.w() - 8, box.y() + box.h() - 8, box.x() + box.w(), box.y() + box.h(), 0xFFFFD166);
        ctx.drawCenteredTextWithShadow(textRenderer, "Тащи шкалу. Жёлтый уголок меняет размер", width / 2, 8, 0xFFFFFFFF);
        button(ctx, width / 2 - 105, "Готово");
        button(ctx, width / 2 + 5, "Сбросить");
    }

    private void button(DrawContext ctx, int x, String text) {
        ctx.fill(x, 22, x + 100, 38, 0xFFC0394B);
        ctx.drawCenteredTextWithShadow(textRenderer, text, x + 50, 26, 0xFFFFFFFF);
    }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        double mx = click.x(), my = click.y();
        if (my >= 22 && my < 38) {
            if (mx >= width / 2 - 105 && mx < width / 2 - 5) {
                close();
                return true;
            }
            if (mx >= width / 2 + 5 && mx < width / 2 + 105) {
                HudSettings.posX = 1f;
                HudSettings.posY = 0.4f;
                HudSettings.scale = 1f;
                return true;
            }
        }
        if (box != null && box.contains(mx, my)) {
            resizing = mx >= box.x() + box.w() - 12 && my >= box.y() + box.h() - 12;
            moving = !resizing;
            grabX = mx - box.x();
            grabY = my - box.y();
            startWidth = box.w();
            startX = box.x();
            startScale = Math.min(HudSettings.scale, 4f);
            return true;
        }
        return super.mouseClicked(click, doubled);
    }

    @Override
    public boolean mouseDragged(Click click, double offsetX, double offsetY) {
        if (moving) {
            int freeW = width - box.w(), freeH = height - box.h();
            if (freeW > 0) HudSettings.posX = clamp((float) ((click.x() - grabX) / freeW), 0f, 1f);
            if (freeH > 0) HudSettings.posY = clamp((float) ((click.y() - grabY) / freeH), 0f, 1f);
            return true;
        }
        if (resizing) {
            HudSettings.scale = clamp((float) (startScale * (click.x() - startX) / Math.max(1, startWidth)), 0.4f, 4f);
            return true;
        }
        return super.mouseDragged(click, offsetX, offsetY);
    }

    @Override
    public boolean mouseReleased(Click click) {
        moving = resizing = false;
        return super.mouseReleased(click);
    }

    @Override
    public void close() {
        HudSettings.save();
        client.setScreen(new PhobiaScreen());
    }

    private static float clamp(float v, float min, float max) { return Math.max(min, Math.min(max, v)); }
}
