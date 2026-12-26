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
    private static final int W = 300;
    private int H = 260; // подстраивается под высоту экрана
    private static final int PANEL = 0xF0161821, HEADER = 0xFF8B1E2D, BUTTON = 0xFF2A2E3D,
            HOVER = 0xFF404660, ACTIVE = 0xFFC0394B, WHITE = 0xFFFFFFFF, GRAY = 0xFF9AA0B4, YELLOW = 0xFFFFD166;

    private record Btn(int x, int y, int w, int action) {
        boolean contains(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + 16; }
    }

    private final List<Btn> buttons = new ArrayList<>();

    private int scroll = 0;
    private int rows, listTop, barX, total;
    private boolean draggingBar = false;

    public PhobiaScreen() {
        super(Text.literal("Меню фобий"));
    }

    @Override
    public boolean shouldPause() { return false; }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        buttons.clear();
        H = Math.min(270, height - 4);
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
        button(ctx, mouseX, mouseY, x + 70, y + 48, 71, "Своя", PhobiaNet.SIDEBAR, s.hud() == 0);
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

        button(ctx, mouseX, mouseY, x + 10, y + 132, 138, "Цвета", -1, false);
        button(ctx, mouseX, mouseY, x + 152, y + 132, 138, "Настроить шкалу", -2, false);

        String timer = String.format("%02d:%02d", s.timerSec() / 60, s.timerSec() % 60);
        label(ctx, "Новая фобия через " + timer, x + 10, y + 156);
        label(ctx, "Ваши фобии (" + s.phobias().size() + "):", x + 10, y + 170);
        listTop = y + 182;
        rows = Math.max(3, (y + H - 14 - listTop) / 11);
        total = s.phobias().size();
        scroll = Math.max(0, Math.min(scroll, total - rows));
        String hovered = null;
        for (int i = 0; i < Math.min(rows, total - scroll); i++) {
            String[] part = s.phobias().get(scroll + i).split("\t", 4);
            int cy = listTop + i * 11;
            boolean over = mouseX >= x + 10 && mouseX < x + W - 24 && mouseY >= cy && mouseY < cy + 11;
            ctx.drawTextWithShadow(textRenderer, part[0], x + 10, cy, 0xFF000000 | HudSettings.nameColor);
            ctx.drawTextWithShadow(textRenderer, "(" + part[1] + ")", x + 16 + textRenderer.getWidth(part[0]), cy, 0xFF000000 | HudSettings.descColor);
            if (over) hovered = part[1] + ". " + part[2];
        }
        barX = x + W - 16;
        if (total > rows) {
            int trackH = rows * 11;
            int thumbH = Math.max(12, trackH * rows / total);
            int thumbY = listTop + (trackH - thumbH) * scroll / (total - rows);
            ctx.fill(barX, listTop, barX + 8, listTop + trackH, BUTTON);
            ctx.fill(barX, thumbY, barX + 8, thumbY + thumbH, ACTIVE);
        }
        if (!s.changedBy().isEmpty()) label(ctx, "Последнее изменение: " + s.changedBy(), x + 10, y + H - 11);
        if (hovered != null) {
            ctx.drawOrderedTooltip(textRenderer, textRenderer.wrapLines(Text.literal(hovered).styled(st -> st.withColor(HudSettings.descColor)), 200), mouseX, mouseY);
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
            if (total > rows && click.x() >= barX - 4 && click.x() < barX + 12
                    && click.y() >= listTop && click.y() < listTop + rows * 11) {
                draggingBar = true;
                scrollTo(click.y());
                return true;
            }
            for (Btn b : buttons) {
                if (b.contains(click.x(), click.y())) {
                    if (b.action() == -1) client.setScreen(new ColorScreen());
                    else if (b.action() == -2) client.setScreen(new HudEditScreen());
                    else ClientPlayNetworking.send(new PhobiaNet.Action(b.action()));
                    return true;
                }
            }
        }
        return super.mouseClicked(click, doubled);
    }

    private void scrollTo(double mouseY) {
        double part = Math.max(0, Math.min(1, (mouseY - listTop) / (rows * 11.0)));
        scroll = (int) Math.round(part * (total - rows));
    }

    @Override
    public boolean mouseDragged(Click click, double offsetX, double offsetY) {
        if (draggingBar) {
            scrollTo(click.y());
            return true;
        }
        return super.mouseDragged(click, offsetX, offsetY);
    }

    @Override
    public boolean mouseReleased(Click click) {
        draggingBar = false;
        return super.mouseReleased(click);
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
