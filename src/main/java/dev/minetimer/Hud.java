package dev.minetimer;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.MathHelper;

import java.util.ArrayList;
import java.util.List;

/**
 * Мале HUD зі стрілками. Коли відкритий чат, HUD можна схопити мишкою і перетягнути куди завгодно.
 * Розміри рахуються лише коли змінився список (раз на секунду), кожен кадр це кілька прямокутників
 * і рядків тексту. Порожнє HUD не малюється зовсім.
 */
public final class Hud {
    private static final int ROW = 12;
    private static final int HEADER = 13;
    private static final int BG = 0xD0101419;

    private static int builtVersion = -1;
    private static int builtMode = -1;
    private static List<Tracker.Row> view = new ArrayList<>();
    private static Text[] timeTexts = new Text[0];
    private static int[] timeW = new int[0];
    private static final Text TITLE = Text.literal("BoxHelper").formatted(Formatting.BOLD);
    private static String online = "";
    private static int onlineW, titleW, nameW, estW, maxTimeW, boxW, boxH;

    private static boolean wasDown, dragging;
    private static double dragDx, dragDy;

    private Hud() {
    }

    public static int alpha(int argb, int a) {
        return (a << 24) | (argb & 0xFFFFFF);
    }

    public static void render(DrawContext ctx, RenderTickCounter tickCounter) {
        if (!Tracker.active) return;
        Config cfg = Tracker.cfg;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (cfg == null || mc.player == null || mc.options.hudHidden) return;
        if (mc.currentScreen instanceof BoxHelperScreen) return;

        drawArrows(ctx, mc, cfg);
        if (cfg.hudVisible) drawPanel(ctx, mc, cfg);
    }

    // ---------------- Мала панель ----------------

    private static void drawPanel(DrawContext ctx, MinecraftClient mc, Config cfg) {
        if (Tracker.rowsVersion != builtVersion || cfg.hudMode != builtMode) rebuild(mc, cfg);
        if (view.isEmpty()) {
            wasDown = false;
            dragging = false;
            return;
        }

        int sw = mc.getWindow().getScaledWidth();
        int sh = mc.getWindow().getScaledHeight();
        int freeW = Math.max(1, sw - boxW);
        int freeH = Math.max(1, sh - boxH);
        int x = clamp((int) Math.round(cfg.hudFx * freeW), 0, freeW);
        int y = clamp((int) Math.round(cfg.hudFy * freeH), 0, freeH);

        // Перетягування: працює, поки відкритий чат.
        boolean chat = mc.currentScreen instanceof ChatScreen;
        boolean down = chat && KeyCompat.leftMouseDown(mc);
        boolean over = false;
        if (chat) {
            double mx = mc.mouse.getX() * sw / (double) mc.getWindow().getWidth();
            double my = mc.mouse.getY() * sh / (double) mc.getWindow().getHeight();
            over = mx >= x && mx < x + boxW && my >= y && my < y + boxH;
            if (down && !wasDown && over) {
                dragging = true;
                dragDx = mx - x;
                dragDy = my - y;
            }
            if (dragging && down) {
                x = clamp((int) (mx - dragDx), 0, freeW);
                y = clamp((int) (my - dragDy), 0, freeH);
                cfg.hudFx = x / (double) freeW;
                cfg.hudFy = y / (double) freeH;
            }
        }
        if (dragging && !down) {
            dragging = false;
            cfg.save();
        }
        wasDown = down;

        TextRenderer tr = mc.textRenderer;
        int accent = cfg.hudArgb;
        int border = dragging ? 0xFFFFFFFF : (over ? alpha(accent, 0xFF) : alpha(accent, 0xCC));
        long now = System.currentTimeMillis();

        // Тінь, фон із заокругленими кутами, рамка.
        ctx.fill(x + 1, y + 2, x + boxW + 1, y + boxH + 2, 0x44000000);
        ctx.fill(x + 1, y, x + boxW - 1, y + boxH, BG);
        ctx.fill(x, y + 1, x + boxW, y + boxH - 1, BG);
        ctx.fill(x + 1, y, x + boxW - 1, y + 1, border);
        ctx.fill(x + 1, y + boxH - 1, x + boxW - 1, y + boxH, border);
        ctx.fill(x, y + 1, x + 1, y + boxH - 1, border);
        ctx.fill(x + boxW - 1, y + 1, x + boxW, y + boxH - 1, border);

        // Заголовок із градієнтом.
        ctx.fillGradient(x + 1, y + 1, x + boxW - 1, y + 1 + HEADER, alpha(accent, 0xB0), alpha(accent, 0x20));
        ctx.fill(x + 1, y + 1 + HEADER, x + boxW - 1, y + 2 + HEADER, alpha(accent, 0x70));
        ctx.drawText(tr, TITLE, x + 6, y + 4, 0xFFFFFFFF, true);
        ctx.drawText(tr, online, x + boxW - 6 - onlineW, y + 4, 0xFFFFFFFF, true);

        int ry = y + 3 + HEADER;
        int estX = x + 12 + nameW + 6;
        double pulse = 0.5 + 0.5 * Math.sin(now / 280.0);
        for (int i = 0; i < view.size(); i++) {
            Tracker.Row r = view.get(i);
            if (r.ready) {
                ctx.fill(x + 2, ry - 1, x + boxW - 2, ry + ROW - 2, alpha(0x34C759, 0x22 + (int) (0x22 * pulse)));
            } else if ((i & 1) == 1) {
                ctx.fill(x + 2, ry - 1, x + boxW - 2, ry + ROW - 2, 0x10FFFFFF);
            }
            ctx.fill(x + 6, ry + 2, x + 9, ry + 5, r.color);
            ctx.drawText(tr, r.name, x + 12, ry, 0xFFFFFFFF, true);
            if (!r.est.isEmpty()) ctx.drawText(tr, r.est, estX, ry, 0xFF7C8591, true);
            ctx.drawText(tr, timeTexts[i], x + boxW - 6 - timeW[i], ry, r.color, true);
            if (r.frac >= 0f && !r.ready) {
                ctx.fill(x + 6, ry + ROW - 3, x + boxW - 6, ry + ROW - 2, 0x22FFFFFF);
                int bw = (int) ((boxW - 12) * r.frac);
                if (bw > 0) ctx.fill(x + 6, ry + ROW - 3, x + 6 + bw, ry + ROW - 2, alpha(r.color, 0xDD));
            }
            ry += ROW;
        }
    }

    private static void rebuild(MinecraftClient mc, Config cfg) {
        TextRenderer tr = mc.textRenderer;
        List<Tracker.Row> list = new ArrayList<>();
        for (Tracker.Row r : Tracker.rows) {
            if (cfg.hudMode == 0 || r.soon) list.add(r);
        }
        view = list;
        online = "онлайн " + Tracker.online;
        onlineW = tr.getWidth(online);
        titleW = tr.getWidth(TITLE);
        timeTexts = new Text[list.size()];
        timeW = new int[list.size()];
        nameW = 0;
        estW = 0;
        maxTimeW = 0;
        for (int i = 0; i < list.size(); i++) {
            Tracker.Row r = list.get(i);
            timeTexts[i] = Text.literal(r.time).formatted(Formatting.BOLD);
            timeW[i] = tr.getWidth(timeTexts[i]);
            nameW = Math.max(nameW, tr.getWidth(r.name));
            estW = Math.max(estW, tr.getWidth(r.est));
            maxTimeW = Math.max(maxTimeW, timeW[i]);
        }
        int rowsW = 6 + nameW + (estW > 0 ? 6 + estW : 0) + 10 + maxTimeW;
        int headW = titleW + 14 + onlineW;
        boxW = Math.max(rowsW, headW) + 12;
        boxH = 3 + HEADER + list.size() * ROW + 3;
        builtVersion = Tracker.rowsVersion;
        builtMode = cfg.hudMode;
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    // ---------------- Стрілки ----------------

    /**
     * Тонка лінія зі стрілкою від центру екрана в бік шахти (вгору = прямо перед тобою)
     * і підпис: яка шахта і скільки метрів. Малюється лише готовим шахтам.
     */
    private static void drawArrows(DrawContext ctx, MinecraftClient mc, Config cfg) {
        Tracker.ArrowTarget[] list = Tracker.arrows;
        if (list.length == 0) return;
        TextRenderer tr = mc.textRenderer;
        int sw = mc.getWindow().getScaledWidth();
        int sh = mc.getWindow().getScaledHeight();
        int ox = sw / 2, oy = sh / 2;
        float yaw = mc.player.getYaw();
        double px = mc.player.getX(), pz = mc.player.getZ();
        int color = cfg.arrowArgb;

        for (Tracker.ArrowTarget t : list) {
            double targetYaw = Math.toDegrees(Math.atan2(-(t.x - px), t.z - pz));
            double rel = Math.toRadians(MathHelper.wrapDegrees((float) (targetYaw - yaw)));
            double ux = Math.sin(rel), uy = -Math.cos(rel);
            double r0 = 30, r1 = 62;
            double tx = ox + ux * r1, ty = oy + uy * r1;

            // Спершу темний контур, потім кольорова лінія.
            for (int pass = 0; pass < 2; pass++) {
                int c = pass == 0 ? 0x88000000 : color;
                int e = pass == 0 ? 2 : 1;
                for (double r = r0; r <= r1; r += 3) {
                    int lx = (int) (ox + ux * r), ly = (int) (oy + uy * r);
                    ctx.fill(lx - e, ly - e, lx + e, ly + e, c);
                }
                for (int side = -1; side <= 1; side += 2) {
                    double cs = -0.866, sn = 0.5 * side;
                    double hx = ux * cs - uy * sn, hy = ux * sn + uy * cs;
                    for (int k = 1; k <= 3; k++) {
                        int ax = (int) (tx + hx * k * 3), ay = (int) (ty + hy * k * 3);
                        ctx.fill(ax - e, ay - e, ax + e, ay + e, c);
                    }
                }
            }

            if (t.labelW < 0) t.labelW = tr.getWidth(t.label);
            int lx = (int) tx - t.labelW / 2;
            lx = Math.max(3, Math.min(lx, sw - t.labelW - 3));
            int ly = (int) ty + (uy >= 0 ? 10 : -18);
            ctx.fill(lx - 3, ly - 2, lx + t.labelW + 3, ly + 10, 0xAA000000);
            ctx.fill(lx - 3, ly - 2, lx - 2, ly + 10, color);
            ctx.drawText(tr, t.label, lx, ly, 0xFFFFFFFF, true);
        }
    }
}
