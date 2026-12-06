package com.engineerclient.mixin;

import com.adm.features.impl.render.Crosshair;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The vanilla crosshair sprite is replaced by the Crosshair module's own shape: the extract
 * ends early and the shape is drawn in its place, in the same live pass.
 */
@Mixin(Hud.class)
public class HudCrosshairMixin {

    @Inject(method = "extractCrosshair", at = @At("HEAD"), cancellable = true)
    private void ec$crosshair(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker, CallbackInfo ci) {
        if (!Crosshair.skipsVanilla()) return;
        Crosshair.draw(graphics);
        ci.cancel();
    }
}
