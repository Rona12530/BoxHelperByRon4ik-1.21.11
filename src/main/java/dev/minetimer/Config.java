package dev.minetimer;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/** Конфіг: config/minetimer.json. Пишеться на диск тільки при змінах. */
public class Config {
    private static final int CURRENT_VERSION = 4;
    /** 0 = старий файл без версії. */
    public int version;

    /** Позиція малого HUD як частка вільного місця на екрані (0 = лівий/верхній край, 1 = правий/нижній). Міняється перетягуванням у чаті. */
    public double hudFx = 0.01;
    public double hudFy = 0.02;
    public boolean hudVisible = true;
    /** 0 = усі шахти, 1 = тільки готові й ті, що скоро оновляться. */
    public int hudMode = 0;
    /** true = мод працює тільки на мультиплеєрних серверах (на одиночній грі взагалі спить). */
    public boolean onlyMultiplayer = true;
    /** Стрілки до готових шахт. */
    public boolean arrows = true;
    /** Кольори (RRGGBB). Можна вписати будь-який свій колір прямо в файл. */
    public String arrowColor = "FF3B30";
    public String hudColor = "3FA9F5";
    public String menuColor = "B06CFF";

    public transient int arrowArgb, hudArgb, menuArgb;

    public static final String[] PALETTE_HEX = {
            "FF3B30", "FF9500", "FFD60A", "34C759", "40E0D0", "3FA9F5", "0A84FF", "B06CFF", "FF6EB4", "FFFFFF"};
    public static final String[] PALETTE_NAME = {
            "Червоний", "Оранжевий", "Жовтий", "Зелений", "Бірюзовий", "Блакитний", "Синій", "Фіолетовий", "Рожевий", "Білий"};

    public void refreshColors() {
        arrowArgb = parseColor(arrowColor, 0xFFFF3B30);
        hudArgb = parseColor(hudColor, 0xFF3FA9F5);
        menuArgb = parseColor(menuColor, 0xFFB06CFF);
    }

    private static int parseColor(String hex, int fallback) {
        try {
            String h = hex.startsWith("#") ? hex.substring(1) : hex;
            return 0xFF000000 | (Integer.parseInt(h, 16) & 0xFFFFFF);
        } catch (Exception e) {
            return fallback;
        }
    }

    public static String nextColor(String current) {
        for (int i = 0; i < PALETTE_HEX.length; i++) {
            if (PALETTE_HEX[i].equalsIgnoreCase(current)) return PALETTE_HEX[(i + 1) % PALETTE_HEX.length];
        }
        return PALETTE_HEX[0];
    }

    public static String colorName(String current) {
        for (int i = 0; i < PALETTE_HEX.length; i++) {
            if (PALETTE_HEX[i].equalsIgnoreCase(current)) return PALETTE_NAME[i];
        }
        return "Свій";
    }

    /** За скільки секунд до оновлення попередити. */
    public int preWarnSeconds = 30;
    /** Макс. відстань (блоків) від гравця до зони, щоб таймер зарахувався їй. */
    public double radius = 20;
    /** Якщо дві зони майже однаково близько, таймер ігнорується (щоб не плутати). */
    public double ambiguityMargin = 3;
    public double volume = 0.8;
    /** Ключове слово в тексті action bar. */
    public String timerKeyword = "появлени";
    /** Після оновлення сама запускати наступний відлік, якщо КД відомий. */
    public boolean autoRepeat = false;
    /** Скільки секунд після оновлення новий таймер вважається "повним КД" для навчання. */
    public int learnWindowSeconds = 12;
    /** Відносна зміна КД на 1 гравця (з прикладу: вугільна 100с@124 -> 87с@143). */
    public double relPerPlayer = -0.0068;

    public List<Zone> zones = new ArrayList<>();

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static Path path() {
        return FabricLoader.getInstance().getConfigDir().resolve("minetimer.json");
    }

    public static Config load() {
        Path p = path();
        if (Files.exists(p)) {
            try {
                Config c = GSON.fromJson(Files.readString(p, StandardCharsets.UTF_8), Config.class);
                if (c != null && c.zones != null && !c.zones.isEmpty()) {
                    for (Zone z : c.zones) {
                        if (z.samples == null) z.samples = new ArrayList<>();
                    }
                    if (c.version < CURRENT_VERSION) {
                        migrate(c);
                        c.save();
                    }
                    c.refreshColors();
                    return c;
                }
            } catch (Exception e) {
                try {
                    Files.move(p, p.resolveSibling("minetimer.json.bad"), StandardCopyOption.REPLACE_EXISTING);
                } catch (IOException ignored) {
                }
            }
        }
        Config c = defaults();
        c.refreshColors();
        c.save();
        return c;
    }

    public void save() {
        try {
            Path p = path();
            Path tmp = p.resolveSibling("minetimer.json.tmp");
            Files.writeString(tmp, GSON.toJson(this), StandardCharsets.UTF_8);
            Files.move(tmp, p, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ignored) {
        }
    }

    /** Оновлює координати зон до нових, зберігаючи вимкнені/ввімкнені зони й навчені КД. */
    private static void migrate(Config c) {
        Config d = defaults();
        for (Zone nz : d.zones) {
            for (Zone oz : c.zones) {
                if (!nz.id.equals(oz.id)) continue;
                nz.enabled = oz.enabled;
                nz.samples = new ArrayList<>();
                if (oz.samples != null) {
                    for (int[] s : oz.samples) {
                        boolean oldIronGuess = nz.id.equals("iron") && s[0] == 124 && s[1] == 175;
                        if (!oldIronGuess) nz.samples.add(s);
                    }
                }
                nz.provisional = oz.provisional;
            }
        }
        c.zones = d.zones;
        c.hudFx = 0.01;
        c.hudFy = 0.02;
        c.version = CURRENT_VERSION;
    }

    private static Config defaults() {
        Config c = new Config();
        c.version = CURRENT_VERSION;
        List<Zone> z = c.zones;
        z.add(Zone.of("stone", "Кам'яна", false, 19, 95, -148, 1, 95, -166));
        Zone coal = Zone.of("coal", "Вугільна", false, 48, 93, -173, 66, 93, -191);
        coal.addSample(124, 100);
        coal.addSample(143, 87);
        z.add(coal);
        z.add(Zone.of("iron", "Залізна", false, 35, 94, -219, 53, 94, -237));
        z.add(Zone.of("gold", "Золота", false, -82, 94, -277, -68, 94, -291));
        z.add(Zone.of("redstone", "Редстоун", false, -18, 95, -304, -4, 95, -318));
        z.add(Zone.of("emerald", "Ізумрудна", false, -85, 95, -192, -71, 95, -206));
        z.add(Zone.of("lapis", "Лазурит", false, 75, 94, -281, 61, 94, -267));
        z.add(Zone.of("diamond", "Алмази", false, -41, 97, -252, -27, 97, -238));

        z.add(Zone.of("loc1", "Локація 1", true, -100, 155, -115, -105, 155, -120));
        z.add(Zone.of("loc2", "Локація 2", true, -176, 159, -198, -171, 159, -193));
        z.add(Zone.of("loc3", "Локація 3", true, -221, 166, -297, -226, 166, -302));
        z.add(Zone.of("loc4", "Локація 4", true, -128, 165, -337, -123, 165, -342));
        z.add(Zone.of("loc5", "Локація 5", true, -17, 150, -426, -22, 150, -431));
        z.add(Zone.of("loc6", "Локація 6", true, 35, 172, -438, 40, 172, -443));
        z.add(Zone.of("loc7", "Локація 7", true, 178, 158, -320, 173, 158, -325));
        z.add(Zone.of("loc8", "Локація 8", true, 168, 149, -243, 163, 149, -248));
        z.add(Zone.of("loc9", "Локація 9", true, 215, 175, -178, 210, 175, -183));
        z.add(Zone.of("loc10", "Локація 10", true, 139, 151, -37, 134, 151, -42));
        // Ти казав, що вмикатимеш локації 3-10, тому 1 і 2 за замовчуванням вимкнені.
        for (Zone zone : z) {
            if (zone.id.equals("loc1") || zone.id.equals("loc2")) zone.enabled = false;
        }
        return c;
    }
}
