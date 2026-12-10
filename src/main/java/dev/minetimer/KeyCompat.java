package dev.minetimer;

import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;
import net.minecraft.util.Identifier;

/** Minecraft 1.21.11: категорія клавіші це окремий об'єкт KeyBinding.Category. */
public final class KeyCompat {
    private static final KeyBinding.Category CATEGORY =
            KeyBinding.Category.create(Identifier.of("minetimer", "main"));

    private KeyCompat() {
    }

    public static KeyBinding create(String translationKey, int keyCode) {
        return KeyBindingHelper.registerKeyBinding(new KeyBinding(
                translationKey, InputUtil.Type.KEYSYM, keyCode, CATEGORY));
    }

    /** Чи затиснута ліва кнопка миші (для перетягування HUD у чаті). */
    public static boolean leftMouseDown(MinecraftClient mc) {
        return GLFW.glfwGetMouseButton(mc.getWindow().getHandle(), GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
    }
}
