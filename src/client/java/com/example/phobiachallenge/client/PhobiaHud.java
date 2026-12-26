package com.example.phobiachallenge.client;

import com.example.phobiachallenge.PhobiaNet;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;

import java.util.ArrayList;
import java.util.List;

/** Своя шкала фобий: двигается и меняет размер. */
final class PhobiaHud {
    /** Где шкала нарисована на экране. */
    record Box(int x, int y, int w, int h) {
        boolean contains(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }

    static Box draw(DrawContext ctx, boolean sample) {
        TextRenderer font = MinecraftClient.getInstance().textRenderer;
        PhobiaNet.State s = PhobiaClient.state;
        List<String[]> rows = new ArrayList<>();
        if (s != null) {
            for (String entry : s.phobias()) rows.add(entry.split("\t", 4));
        }
        if (rows.isEmpty() && sample) rows.add(new String[]{"Акрофобия", "Высота >85", "", "45"});

        String header = s == null ? "Фобии" : String.format("Новая: %02d:%02d (%dс)", s.timerSec() / 60, s.timerSec() % 60, s.panicSec());
        int textWidth = font.getWidth(header);
        for (String[] r : rows) {
            textWidth = Math.max(textWidth, font.getWidth(r[0] + " (" + r[1] + "): " + r[3] + "%"));
        }
        int w = textWidth + 8, h = (rows.size() + 1) * 10 + 6;

        int screenW = ctx.getScaledWindowWidth(), screenH = ctx.getScaledWindowHeight();
        // если список не помещается, уменьшаем, чтобы всё было видно
        float scale = Math.min(HudSettings.scale, Math.min(screenW / (float) w, screenH / (float) h));
        int realW = (int) (w * scale), realH = (int) (h * scale);
        int x = (int) (HudSettings.posX * Math.max(0, screenW - realW));
        int y = (int) (HudSettings.posY * Math.max(0, screenH - realH));

        ctx.getMatrices().pushMatrix();
        ctx.getMatrices().translate((float) x, (float) y);
        ctx.getMatrices().scale(scale, scale);
        ctx.fill(0, 0, w, h, HudSettings.background << 24);
        ctx.drawTextWithShadow(font, header, 4, 4, 0xFFFF6B6B);
        int line = 14;
        for (String[] r : rows) {
            int pct = Integer.parseInt(r[3]);
            String name = r[0] + " ", hint = "(" + r[1] + "): ";
            ctx.drawTextWithShadow(font, name, 4, line, 0xFF000000 | HudSettings.nameColor);
            ctx.drawTextWithShadow(font, hint, 4 + font.getWidth(name), line, 0xFF000000 | HudSettings.descColor);
            ctx.drawTextWithShadow(font, pct + "%", 4 + font.getWidth(name + hint), line,
                    pct > 60 ? 0xFFFF2222 : pct > 0 ? 0xFFFF8844 : 0xFF55FF55);
            line += 10;
        }
        ctx.getMatrices().popMatrix();
        return new Box(x, y, realW, realH);
    }
}
