package com.example.phobiachallenge.client;

import com.example.phobiachallenge.PhobiaNet;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

/** Окно с фобиями другого игрока; при наведении показывается описание. */
public class InspectScreen extends Screen {
    private static final int W = 300, H = 220;
    private final PhobiaNet.Inspect data;

    public InspectScreen(PhobiaNet.Inspect data) {
        super(Text.literal("Фобии игрока"));
        this.data = data;
    }

    @Override
    public boolean shouldPause() { return false; }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        int x = (width - W) / 2, y = (height - H) / 2;
        ctx.fill(x, y, x + W, y + H, 0xF0161821);
        ctx.fill(x, y, x + W, y + 22, 0xFF8B1E2D);
        ctx.drawCenteredTextWithShadow(textRenderer, "Фобии: " + data.player() + " (" + data.phobias().size() + ")", x + W / 2, y + 7, 0xFFFFFFFF);
        if (data.phobias().isEmpty()) {
            ctx.drawCenteredTextWithShadow(textRenderer, "Фобий пока нет", x + W / 2, y + 60, 0xFF9AA0B4);
            return;
        }

        String hovered = null;
        int shown = Math.min(data.phobias().size(), 32);
        for (int i = 0; i < shown; i++) {
            String[] part = data.phobias().get(i).split("\t", 3);
            int cx = x + 10 + (i / 16) * 145, cy = y + 30 + (i % 16) * 11;
            boolean over = mouseX >= cx && mouseX < cx + 140 && mouseY >= cy && mouseY < cy + 11;
            ctx.drawTextWithShadow(textRenderer, part[0], cx, cy, over ? 0xFFFFD166 : 0xFFFFFFFF);
            if (over) hovered = part[1] + ". " + part[2];
        }
        if (data.phobias().size() > shown) {
            ctx.drawTextWithShadow(textRenderer, "и ещё " + (data.phobias().size() - shown), x + 10, y + 208, 0xFF9AA0B4);
        }
        if (hovered != null) {
            ctx.drawOrderedTooltip(textRenderer, textRenderer.wrapLines(Text.literal(hovered), 200), mouseX, mouseY);
        }
    }
}
