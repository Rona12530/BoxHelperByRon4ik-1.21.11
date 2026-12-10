package dev.minetimer;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Уся логіка: читання таймера, прив'язка до зони, сповіщення, навчання КД.
 * Усе працює в потоці клієнта. Поки мод неактивний (одиночна гра), кожен виклик одразу виходить.
 */
public final class Tracker {
    public static Config cfg;
    public static boolean active;
    public static int online;
    /** Тільки ввімкнені зони, для яких уже зчитано таймер. Список замінюється цілком, раз на секунду. */
    public static List<Row> rows = new ArrayList<>();
    public static int rowsVersion;
    /** Готові шахти, до яких малюються стрілки (до 4 найближчих). Оновлюється раз на 0,5 с. */
    public static ArrowTarget[] arrows = new ArrowTarget[0];

    private static Pattern pattern;
    private static int tickCounter;
    private static long lastRebuildSec = -1;
    private static boolean dirty;
    private static long lastApplyMs;
    private static int lastApplySec = -1;

    private Tracker() {
    }

    public static final class Row {
        public Zone zone;
        public String name;
        public String time;
        public String est;
        public int color;
        public boolean soon;
        public boolean ready;
        /** Скільки лишилось від повного КД (0..1), або -1, якщо КД ще невідомий. */
        public float frac = -1f;
    }

    public static final class ArrowTarget {
        public Zone zone;
        public double x, z, dist;
        public String label;
        public int labelW = -1;
    }

    public static void init() {
        cfg = Config.load();
        // Один прохід регулярки, без створення нижнього регістру рядка на кожне повідомлення.
        pattern = Pattern.compile(Pattern.quote(cfg.timerKeyword) + "\\D{0,40}(\\d{1,3}):(\\d{2})",
                Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    }

    public static void onJoin(MinecraftClient client) {
        if (cfg == null) return;
        active = !cfg.onlyMultiplayer || client.getCurrentServerEntry() != null;
        online = 0;
        resetTimers();
    }

    public static void onLeave() {
        active = false;
        online = 0;
        resetTimers();
    }

    public static void resetTimers() {
        if (cfg == null) return;
        for (Zone z : cfg.zones) z.resetState();
        rows = new ArrayList<>();
        arrows = new ArrowTarget[0];
        rowsVersion++;
        lastApplySec = -1;
        dirty = true;
    }

    /** Викликається міксином при кожному тексті над хотбаром. */
    public static void onOverlay(Text message) {
        if (!active || message == null) return;
        Matcher m = pattern.matcher(message.getString());
        if (!m.find()) return;
        int sec = Integer.parseInt(m.group(1)) * 60 + Integer.parseInt(m.group(2));

        // Той самий таймер, що сервер шле багато разів поспіль, обробляємо не частіше за раз на 300 мс.
        long now = System.currentTimeMillis();
        if (sec == lastApplySec && now - lastApplyMs < 300) return;
        lastApplySec = sec;
        lastApplyMs = now;

        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null) return;
        Zone z = resolve(mc);
        if (z == null || !z.enabled) return;
        apply(z, sec, now);
    }

    /** До якої зони належить таймер: спершу блок під прицілом, потім найближча зона. */
    private static Zone resolve(MinecraftClient mc) {
        if (mc.crosshairTarget instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
            Vec3d c = Vec3d.ofCenter(hit.getBlockPos());
            Zone found = null;
            int n = 0;
            for (Zone z : cfg.zones) {
                if (z.box().expand(1.5).contains(c)) {
                    found = z;
                    n++;
                }
            }
            if (n == 1) return found;
        }
        Vec3d p = mc.player.getEyePos();
        Zone best = null;
        double d1 = Double.MAX_VALUE, d2 = Double.MAX_VALUE;
        for (Zone z : cfg.zones) {
            double d = distSq(z.box(), p);
            if (d < d1) {
                d2 = d1;
                d1 = d;
                best = z;
            } else if (d < d2) {
                d2 = d;
            }
        }
        if (best == null || d1 > cfg.radius * cfg.radius) return null;
        if (d2 != Double.MAX_VALUE && Math.sqrt(d2) - Math.sqrt(d1) < cfg.ambiguityMargin) return null;
        return best;
    }

    private static double distSq(Box b, Vec3d p) {
        double dx = Math.max(Math.max(b.minX - p.x, 0), p.x - b.maxX);
        double dy = Math.max(Math.max(b.minY - p.y, 0), p.y - b.maxY);
        double dz = Math.max(Math.max(b.minZ - p.z, 0), p.z - b.maxZ);
        return dx * dx + dy * dy + dz * dz;
    }

    private static void apply(Zone z, int sec, long now) {
        // Навчання: щойно шахта оновилась і одразу з'явився новий таймер = повний КД при поточному онлайні.
        if (z.lastReadyMs > 0) {
            long since = now - z.lastReadyMs;
            if (since <= cfg.learnWindowSeconds * 1000L) {
                Integer est = z.estimate(online, cfg.relPerPlayer);
                boolean plausible = est != null ? sec >= est * 0.5 : sec >= 20;
                int total = (int) Math.round(sec + since / 1000.0);
                if (online > 0 && plausible && total >= 20 && total <= 7200) {
                    z.addSample(online, total);
                    cfg.save();
                    z.lastReadyMs = 0;
                }
            } else {
                z.lastReadyMs = 0;
            }
        }

        // Одразу записуємо попередній КД: найбільший таймер на початку циклу = (мінімум) повний КД.
        long expectedMs = z.seen ? z.readyAtMs - now : -1;
        boolean newCycle = !z.seen || sec * 1000L > expectedMs + 3000;
        if (newCycle || sec > z.cycleMax) z.cycleMax = sec;
        if (online > 0 && z.cycleMax >= 15 && (z.samples == null || z.samples.isEmpty())) {
            if (z.provisional == null || z.provisional[0] != online || z.cycleMax > z.provisional[1]) {
                z.provisional = new int[]{online, z.cycleMax};
                cfg.save();
            }
        }

        // Таймер із сервера завжди головніший за власний відлік моду.
        z.seen = true;
        z.arrowOff = false;
        z.readyAtMs = now + sec * 1000L;
        z.readyNotified = false;
        z.preWarned = sec <= cfg.preWarnSeconds;
        dirty = true;
    }

    /** Викликається раз на 10 тіків (0,5 с). */
    public static void tick(MinecraftClient mc) {
        if (!active || cfg == null || mc.player == null || mc.world == null) return;
        if ((++tickCounter & 3) == 0) {
            ClientPlayNetworkHandler h = mc.getNetworkHandler();
            int n = h == null ? 0 : h.getPlayerList().size();
            if (n != online) {
                online = n;
                dirty = true;
            }
        }
        long now = System.currentTimeMillis();
        for (Zone z : cfg.zones) {
            if (!z.seen || !z.enabled) continue;
            long rem = z.readyAtMs - now;
            if (rem <= 0) {
                if (!z.readyNotified) {
                    z.readyNotified = true;
                    z.lastReadyMs = z.readyAtMs;
                    dirty = true;
                    notifyReady(mc, z);
                    Integer est = z.estimate(online, cfg.relPerPlayer);
                    if (cfg.autoRepeat && est != null) {
                        z.readyAtMs = now + est * 1000L;
                        z.readyNotified = false;
                        z.preWarned = false;
                    }
                }
            } else if (!z.preWarned && rem <= cfg.preWarnSeconds * 1000L) {
                z.preWarned = true;
                dirty = true;
                notifyPre(mc, z, (int) Math.ceil(rem / 1000.0));
            }
        }
        updateArrows(mc, now);
        long sec = now / 1000;
        if (dirty || sec != lastRebuildSec) {
            rebuildRows(now);
            lastRebuildSec = sec;
            dirty = false;
        }
    }

    private static void rebuildRows(long now) {
        List<Row> list = new ArrayList<>();
        for (Zone z : cfg.zones) {
            if (!z.seen || !z.enabled) continue;
            Row r = new Row();
            r.zone = z;
            r.name = z.name;
            r.time = stateText(z, now);
            r.color = stateColor(z, now);
            r.est = estShort(z);
            long rem = z.readyAtMs - now;
            r.soon = rem <= 60_000L;
            r.ready = rem <= 0;
            r.frac = fraction(z, now);
            list.add(r);
        }
        rows = list;
        rowsVersion++;
    }

    /** Готові шахти (не локації), в зону яких гравець ще не заходив після останнього таймера. */
    private static void updateArrows(MinecraftClient mc, long now) {
        if (!cfg.arrows) {
            if (arrows.length != 0) arrows = new ArrowTarget[0];
            return;
        }
        double px = mc.player.getX(), py = mc.player.getY(), pz = mc.player.getZ();
        List<ArrowTarget> list = new ArrayList<>(4);
        for (Zone z : cfg.zones) {
            if (z.location || !z.enabled || !z.seen || z.arrowOff) continue;
            if (z.readyAtMs > now) continue;
            // Гравець зайшов у зону: стрілка зникає, поки не зчитається новий таймер.
            if (z.box().expand(1.0, 4.0, 1.0).contains(px, py, pz)) {
                z.arrowOff = true;
                continue;
            }
            ArrowTarget t = new ArrowTarget();
            t.zone = z;
            t.x = z.centerX();
            t.z = z.centerZ();
            double dx = t.x - px, dz = t.z - pz;
            t.dist = Math.sqrt(dx * dx + dz * dz);
            t.label = z.name + " · " + (int) t.dist + " м";
            list.add(t);
        }
        list.sort(Comparator.comparingDouble(a -> a.dist));
        int n = Math.min(4, list.size());
        arrows = list.subList(0, n).toArray(new ArrowTarget[0]);
    }

    /** Скільки лишилось від повного КД: 1 = щойно взяли, 0 = готово. -1 = КД невідомий. */
    public static float fraction(Zone z, long now) {
        if (!z.enabled || !z.seen) return -1f;
        Integer e = z.estimate(online, cfg.relPerPlayer);
        if (e == null || e <= 0) return -1f;
        long rem = z.readyAtMs - now;
        if (rem <= 0) return 0f;
        return Math.min(1f, rem / (e * 1000f));
    }

    // ---------- Тексти для HUD і меню ----------

    public static String stateText(Zone z, long now) {
        if (!z.enabled) return "вимк.";
        if (!z.seen) return "?";
        long rem = z.readyAtMs - now;
        return rem <= 0 ? "ГОТОВА" : fmt((int) Math.ceil(rem / 1000.0));
    }

    public static int stateColor(Zone z, long now) {
        if (!z.enabled) return 0xFF777777;
        if (!z.seen) return 0xFFAAAAAA;
        long rem = z.readyAtMs - now;
        if (rem <= 0) return 0xFF55FF55;
        return rem <= cfg.preWarnSeconds * 1000L ? 0xFFFFD555 : 0xFFFFFFFF;
    }

    /** Короткий КД для HUD, наприклад "~1:40" (точний) або ">1:35" (мінімум). */
    public static String estShort(Zone z) {
        Integer e = z.estimate(online, cfg.relPerPlayer);
        if (e == null) return "";
        boolean exact = z.samples != null && !z.samples.isEmpty();
        return (exact ? "~" : ">") + fmt(e);
    }

    public static String estText(Zone z) {
        String s = estShort(z);
        return s.isEmpty() ? "КД: невідомий" : "КД " + s;
    }

    public static String fmt(int sec) {
        return (sec / 60) + ":" + (sec % 60 < 10 ? "0" : "") + (sec % 60);
    }

    // ---------- Сповіщення ----------

    private static void notifyReady(MinecraftClient mc, Zone z) {
        beep(mc, 1.4f);
        mc.inGameHud.getChatHud().addMessage(
                Text.literal("[BoxHelper] " + z.name + " оновилась!").formatted(Formatting.GREEN));
    }

    private static void notifyPre(MinecraftClient mc, Zone z, int secLeft) {
        beep(mc, 0.8f);
        mc.inGameHud.getChatHud().addMessage(
                Text.literal("[BoxHelper] " + z.name + ": ще ~" + secLeft + " с").formatted(Formatting.YELLOW));
    }

    private static void beep(MinecraftClient mc, float pitch) {
        mc.getSoundManager().play(PositionedSoundInstance.master(
                SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, pitch, (float) cfg.volume));
    }

    public static void toggle(Zone z) {
        z.enabled = !z.enabled;
        z.resetState();
        cfg.save();
        dirty = true;
        rebuildRows(System.currentTimeMillis());
    }
}
