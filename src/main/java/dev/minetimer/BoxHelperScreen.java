package dev.minetimer;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

import java.util.List;
import java.util.function.Supplier;

/**
 * Велике меню: усі шахти й локації картками, КД, онлайн, налаштування HUD, стрілок і кольорів.
 * Складається лише зі стандартних кнопок, тому однаково працює на 1.21.4 і 1.21.11.
 * Мале HUD переміщується не тут, а перетягуванням мишкою, поки відкритий чат.
 */
public class BoxHelperScreen extends Screen {
    private static final int ROW_H = 22;
    private static final int GAP = 2;

    private int cols, gridX, gridY, colW;

    public BoxHelperScreen() {
        super(Text.literal("BoxHelper"));
    }

    @Override
    protected void init() {
        Config cfg = Tracker.cfg;
        List<Zone> zones = cfg.zones;

        cols = Math.max(2, Math.min(4, (width - 30) / 104));
        colW = Math.min(120, (width - 30) / cols);
        int total = cols * colW + (cols - 1) * GAP;
        gridX = (width - total) / 2;
        gridY = 38;

        for (int i = 0; i < zones.size(); i++) {
            final Zone z = zones.get(i);
            int cx = gridX + (i % cols) * (colW + GAP);
            int cy = gridY + (i / cols) * (ROW_H + GAP);
            addDrawableChild(ButtonWidget.builder(Text.empty(), b -> Tracker.toggle(z))
                    .dimensions(cx, cy, colW, ROW_H).build());
        }

        int rows = (zones.size() + cols - 1) / cols;
        int y1 = gridY + rows * (ROW_H + GAP) + 6;
        int y2 = y1 + 22;
        int y3 = y2 + 22;
        int bw = (total - 3 * GAP) / 4;

        // Рядок 1: що показувати.
        button(0, y1, bw, () -> Text.literal("Показ HUD: " + (cfg.hudVisible ? "ВКЛ" : "ВИКЛ")),
                () -> cfg.hudVisible = !cfg.hudVisible);
        button(1, y1, bw, () -> Text.literal("Режим: " + (cfg.hudMode == 0 ? "усі" : "близькі")),
                () -> cfg.hudMode = 1 - cfg.hudMode);
        button(2, y1, bw, () -> Text.literal("Стрілки: " + (cfg.arrows ? "ВКЛ" : "ВИКЛ")),
                () -> cfg.arrows = !cfg.arrows);
        button(3, y1, bw, () -> Text.literal("Позиція: скинути"), () -> {
            cfg.hudFx = 0.01;
            cfg.hudFy = 0.02;
        });

        // Рядок 2: кольори й скидання таймерів.
        button(0, y2, bw, () -> Text.literal("Стрілка: " + Config.colorName(cfg.arrowColor)), () -> {
            cfg.arrowColor = Config.nextColor(cfg.arrowColor);
            cfg.refreshColors();
        });
        button(1, y2, bw, () -> Text.literal("HUD: " + Config.colorName(cfg.hudColor)), () -> {
            cfg.hudColor = Config.nextColor(cfg.hudColor);
            cfg.refreshColors();
        });
        button(2, y2, bw, () -> Text.literal("Меню: " + Config.colorName(cfg.menuColor)), () -> {
            cfg.menuColor = Config.nextColor(cfg.menuColor);
            cfg.refreshColors();
        });
        addDrawableChild(ButtonWidget.builder(Text.literal("Скинути таймери"), b -> Tracker.resetTimers())
                .dimensions(gridX + 3 * (bw + GAP), y2, bw, 20).build());

        addDrawableChild(ButtonWidget.builder(Text.literal("Закрити"), b -> close())
                .dimensions(gridX, y3, total, 20).build());
    }

    /** Кнопка з підписом, що оновлюється після кліку; кожен клік зберігає конфіг. */
    private void button(int index, int y, int w, Supplier<Text> label, Runnable action) {
        addDrawableChild(ButtonWidget.builder(label.get(), b -> {
            action.run();
            Tracker.cfg.save();
            b.setMessage(label.get());
        }).dimensions(gridX + index * (w + GAP), y, w, 20).build());
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        Config cfg = Tracker.cfg;
        int accent = cfg.menuArgb;

        String title = "BoxHelper";
        int tw = textRenderer.getWidth(title);
        ctx.drawText(textRenderer, title, (width - tw) / 2, 8, accent, true);
        String info = "онлайн: " + Tracker.online + "   ·   клік по картці вмикає або вимикає зону";
        ctx.drawText(textRenderer, info, (width - textRenderer.getWidth(info)) / 2, 20, 0xFF9AA3AE, true);
        ctx.fill(width / 2 - 70, 31, width / 2 + 70, 32, accent);

        long now = System.currentTimeMillis();
        List<Zone> zones = cfg.zones;
        for (int i = 0; i < zones.size(); i++) {
            Zone z = zones.get(i);
            int cx = gridX + (i % cols) * (colW + GAP);
            int cy = gridY + (i / cols) * (ROW_H + GAP);
            int stateColor = Tracker.stateColor(z, now);

            ctx.fill(cx, cy + 1, cx + 3, cy + ROW_H - 1, z.enabled ? stateColor : 0xFF444444);
            ctx.drawText(textRenderer, z.name, cx + 7, cy + 3, z.enabled ? 0xFFFFFFFF : 0xFF777777, true);
            String st = Tracker.stateText(z, now);
            ctx.drawText(textRenderer, st, cx + colW - 5 - textRenderer.getWidth(st), cy + 3, stateColor, true);
            if (z.enabled) {
                ctx.drawText(textRenderer, Tracker.estText(z), cx + 7, cy + 12, 0xFF8A94A0, true);
                float f = Tracker.fraction(z, now);
                if (f > 0f) {
                    int bw = (int) ((colW - 8) * f);
                    if (bw > 0) ctx.fill(cx + 4, cy + ROW_H - 2, cx + 4 + bw, cy + ROW_H - 1, Hud.alpha(stateColor, 0xCC));
                }
            }
        }
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
