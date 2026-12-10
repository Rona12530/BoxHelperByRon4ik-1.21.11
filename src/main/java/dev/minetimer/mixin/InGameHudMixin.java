package dev.minetimer.mixin;

import dev.minetimer.Tracker;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Перехоплює текст над хотбаром (action bar), куди сервер пише "До появления: мм:сс". */
@Mixin(InGameHud.class)
public class InGameHudMixin {
    @Inject(method = "setOverlayMessage", at = @At("HEAD"))
    private void minetimer$onOverlay(Text message, boolean tinted, CallbackInfo ci) {
        Tracker.onOverlay(message);
    }
}
