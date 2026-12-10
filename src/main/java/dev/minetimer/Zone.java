package dev.minetimer;

import net.minecraft.util.math.Box;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Шахта або локація: прямокутна область + налаштування + стан таймера. */
public class Zone {
    public String id;
    public String name;
    public boolean location;
    public int x1, y1, z1, x2, y2, z2;
    public boolean enabled = true;
    /** Навчені КД: кожен запис {гравців, секунд}. */
    public List<int[]> samples = new ArrayList<>();
    /** Попередній КД: найбільший таймер, який бачили на початку циклу {гравців, секунд}. Нижня межа, не точне значення. */
    public int[] provisional;

    // Стан під час гри (в файл не пишеться).
    public transient boolean seen;
    public transient boolean preWarned;
    public transient boolean readyNotified;
    public transient long readyAtMs;
    public transient long lastReadyMs;
    public transient int cycleMax;
    /** Стрілка вимкнена, доки не зчитано новий таймер (гравець уже побував у зоні). */
    public transient boolean arrowOff;
    private transient double cenX, cenZ;
    private transient Box box;

    public Zone() {
    }

    public static Zone of(String id, String name, boolean location,
                          int x1, int y1, int z1, int x2, int y2, int z2) {
        Zone z = new Zone();
        z.id = id;
        z.name = name;
        z.location = location;
        z.x1 = x1; z.y1 = y1; z.z1 = z1;
        z.x2 = x2; z.y2 = y2; z.z2 = z2;
        return z;
    }

    public Box box() {
        if (box == null) {
            box = new Box(
                    Math.min(x1, x2), Math.min(y1, y2), Math.min(z1, z2),
                    Math.max(x1, x2) + 1, Math.max(y1, y2) + 1, Math.max(z1, z2) + 1);
            cenX = (box.minX + box.maxX) / 2.0;
            cenZ = (box.minZ + box.maxZ) / 2.0;
        }
        return box;
    }

    public double centerX() {
        box();
        return cenX;
    }

    public double centerZ() {
        box();
        return cenZ;
    }

    public void resetState() {
        seen = false;
        preWarned = false;
        readyNotified = false;
        readyAtMs = 0;
        lastReadyMs = 0;
        cycleMax = 0;
        arrowOff = false;
    }

    public void addSample(int players, int seconds) {
        if (samples == null) samples = new ArrayList<>();
        samples.removeIf(s -> Math.abs(s[0] - players) <= 2);
        samples.add(new int[]{players, seconds});
        provisional = null;
        while (samples.size() > 30) samples.remove(0);
    }

    /** Оцінка повного КД при заданому онлайні, або null, якщо даних ще немає. */
    public Integer estimate(int players, double relPerPlayer) {
        if (samples == null || samples.isEmpty()) {
            if (provisional == null) return null;
            double v = provisional[1] * (1 + relPerPlayer * (players - provisional[0]));
            v = Math.max(provisional[1] * 0.25, Math.min(provisional[1] * 2.0, v));
            return (int) Math.round(v);
        }
        int n = samples.size();
        double mean = 0;
        for (int[] s : samples) mean += s[1];
        mean /= n;

        Set<Integer> distinct = new HashSet<>();
        for (int[] s : samples) distinct.add(s[0]);

        double value;
        if (distinct.size() >= 2) {
            double mx = 0, my = 0;
            for (int[] s : samples) { mx += s[0]; my += s[1]; }
            mx /= n; my /= n;
            double sxx = 0, sxy = 0;
            for (int[] s : samples) {
                sxx += (s[0] - mx) * (s[0] - mx);
                sxy += (s[0] - mx) * (s[1] - my);
            }
            value = my + (sxy / sxx) * (players - mx);
        } else {
            int[] s = samples.get(n - 1);
            value = s[1] * (1 + relPerPlayer * (players - s[0]));
        }
        value = Math.max(mean * 0.25, Math.min(mean * 2.0, value));
        return (int) Math.round(value);
    }
}
