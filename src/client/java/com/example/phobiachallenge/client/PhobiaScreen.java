package com.example.phobiachallenge.client;

import com.example.phobiachallenge.PhobiaNet;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;

/** Своё окно: тёмная панель и плоские кнопки, без стандартных кнопок Minecraft. */
public class PhobiaScreen extends Screen {
    private static final int W = 300, H = 240;
    private static final int PANEL = 0xF0161821, HEADER = 0xFF8B1E2D, BUTTON = 0xFF2A2E3D,
            HOVER = 0xFF404660, ACTIVE = 0xFFC0394B, WHITE = 0xFFFFFFFF, GRAY = 0xFF9AA0B4, YELLOW = 0xFFFFD166;

    private record Btn(int x, int y, int w, int action) {
        boolean contains(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + 16; }
    }

    private final List<Btn> buttons = new ArrayList<>();

    private int scroll = 0;

    public PhobiaScreen() {
        super(Text.literal("Меню фобий"));
    }

    @Override
    public boolean shouldPause() { return false; }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        buttons.clear();
        int x = (width - W) / 2, y = (height - H) / 2;
        ctx.fill(x, y, x + W, y + H, PANEL);
        ctx.fill(x, y, x + W, y + 22, HEADER);
        ctx.drawCenteredTextWithShadow(textRenderer, "☠ МЕНЮ ФОБИЙ ☠", x + W / 2, y + 7, WHITE);

        PhobiaNet.State s = PhobiaClient.state;
        if (s == null) {
            ctx.drawCenteredTextWithShadow(textRenderer, "Нет связи: мод должен стоять и на сервере", x + W / 2, y + 60, GRAY);
            return;
        }

        label(ctx, "Режим", x + 10, y + 32);
        button(ctx, mouseX, mouseY, x + 70, y + 28, 108, "Накопление", PhobiaNet.STACK, s.mode() == 0);
        button(ctx, mouseX, mouseY, x + 182, y + 28, 108, "Замена", PhobiaNet.REPLACE, s.mode() == 1);

        label(ctx, "Шкала", x + 10, y + 52);
        button(ctx, mouseX, mouseY, x + 70, y + 48, 71, "Справа", PhobiaNet.SIDEBAR, s.hud() == 0);
        button(ctx, mouseX, mouseY, x + 145, y + 48, 71, "Сверху", PhobiaNet.BOSSBAR, s.hud() == 1);
        button(ctx, mouseX, mouseY, x + 220, y + 48, 70, "Снизу", PhobiaNet.ACTIONBAR, s.hud() == 2);

        label(ctx, "Секунды", x + 10, y + 72);
        button(ctx, mouseX, mouseY, x + 70, y + 68, 40, "-10", PhobiaNet.MINUS10, false);
        button(ctx, mouseX, mouseY, x + 114, y + 68, 40, "-1", PhobiaNet.MINUS1, false);
        ctx.drawCenteredTextWithShadow(textRenderer, s.panicSec() + " с", x + 180, y + 72, YELLOW);
        button(ctx, mouseX, mouseY, x + 206, y + 68, 40, "+1", PhobiaNet.PLUS1, false);
        button(ctx, mouseX, mouseY, x + 250, y + 68, 40, "+10", PhobiaNet.PLUS10, false);

        label(ctx, "Интервал", x + 10, y + 92);
        button(ctx, mouseX, mouseY, x + 70, y + 88, 40, "-1м", PhobiaNet.INT_MINUS60, false);
        button(ctx, mouseX, mouseY, x + 114, y + 88, 40, "-30с", PhobiaNet.INT_MINUS30, false);
        ctx.drawCenteredTextWithShadow(textRenderer, String.format("%d:%02d", s.intervalSec() / 60, s.intervalSec() % 60), x + 180, y + 92, YELLOW);
        button(ctx, mouseX, mouseY, x + 206, y + 88, 40, "+30с", PhobiaNet.INT_PLUS30, false);
        button(ctx, mouseX, mouseY, x + 250, y + 88, 40, "+1м", PhobiaNet.INT_PLUS60, false);

        button(ctx, mouseX, mouseY, x + 10, y + 112, 138, "Выдать всем фобию", PhobiaNet.ADD, false);
        button(ctx, mouseX, mouseY, x + 152, y + 112, 138, "Удалить все фобии", PhobiaNet.CLEAR, false);

        String timer = String.format("%02d:%02d", s.timerSec() / 60, s.timerSec() % 60);
        label(ctx, "Новая фобия через " + timer, x + 10, y + 136);
        label(ctx, "Ваши фобии (" + s.phobias().size() + "):", x + 10, y + 150);
        int shown = Math.min(s.phobias().size(), 10);
        String hovered = null;
        scroll = Math.max(0, Math.min(scroll, s.phobias().size() - shown));
        for (int i = 0; i < shown; i++) {
            String[] part = s.phobias().get(scroll + i).split("\t", 3);
            int cx = x + 10 + (i / 5) * 145, cy = y + 163 + (i % 5) * 11;
            boolean over = mouseX >= cx && mouseX < cx + 140 && mouseY >= cy && mouseY < cy + 11;
            ctx.drawTextWithShadow(textRenderer, part[0], cx, cy, over ? YELLOW : WHITE);
            if (over) hovered = part[1] + ". " + part[2];
        }
        if (s.phobias().size() > shown) label(ctx, "Колесо мыши: ещё фобии", x + 10, y + 219);
        if (!s.changedBy().isEmpty()) label(ctx, "Последнее изменение: " + s.changedBy(), x + 10, y + 229);
        if (hovered != null) {
            ctx.drawOrderedTooltip(textRenderer, textRenderer.wrapLines(Text.literal(hovered), 200), mouseX, mouseY);
        }
    }

    private void label(DrawContext ctx, String text, int x, int y) {
        ctx.drawTextWithShadow(textRenderer, text, x, y, GRAY);
    }

    private void button(DrawContext ctx, int mx, int my, int x, int y, int w, String text, int action, boolean active) {
        Btn b = new Btn(x, y, w, action);
        buttons.add(b);
        ctx.fill(x, y, x + w, y + 16, active ? ACTIVE : b.contains(mx, my) ? HOVER : BUTTON);
        ctx.drawCenteredTextWithShadow(textRenderer, text, x + w / 2, y + 4, WHITE);
    }

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        if (click.button() == 0) {
            for (Btn b : buttons) {
                if (b.contains(click.x(), click.y())) {
                    ClientPlayNetworking.send(new PhobiaNet.Action(b.action()));
                    return true;
                }
            }
        }
        return super.mouseClicked(click, doubled);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        scroll = Math.max(0, scroll - (int) Math.signum(vertical) * 5);
        return true;
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        if (PhobiaClient.menuKey.matchesKey(input)) {
            close();
            return true;
        }
        return super.keyPressed(input);
    }
}
