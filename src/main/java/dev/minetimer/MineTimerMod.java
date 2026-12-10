package dev.minetimer;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.option.KeyBinding;
import org.lwjgl.glfw.GLFW;

public class MineTimerMod implements ClientModInitializer {
    private static KeyBinding openMenu;
    private static KeyBinding toggleHud;
    private static int tick;

    @Override
    public void onInitializeClient() {
        Tracker.init();

        // Обидві клавіші можна змінити: Налаштування > Керування > Клавіші > BoxHelper.
        openMenu = KeyCompat.create("key.minetimer.open_menu", GLFW.GLFW_KEY_RIGHT_SHIFT);
        toggleHud = KeyCompat.create("key.minetimer.toggle_hud", GLFW.GLFW_KEY_UNKNOWN);

        // При вході на сервер і при виході все скидається.
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> Tracker.onJoin(client));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> Tracker.onLeave());

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (toggleHud.wasPressed()) {
                Tracker.cfg.hudVisible = !Tracker.cfg.hudVisible;
                Tracker.cfg.save();
            }
            while (openMenu.wasPressed()) {
                if (client.currentScreen == null) client.setScreen(new BoxHelperScreen());
            }
            if (++tick % 10 == 0) Tracker.tick(client);
        });

        HudRenderCallback.EVENT.register(Hud::render);
    }
}
