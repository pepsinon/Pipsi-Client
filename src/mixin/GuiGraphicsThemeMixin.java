package com.engineerclient.mixin;

import com.adm.features.impl.render.Crosshair;
import com.adm.features.impl.render.HudTheme;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Applies the HUD theme to hotbar sprites. Every uncoloured sprite blit funnels through this
 * overload, so the hotbar and its selection can be tinted (or the background hidden) without
 * touching the methods that draw them.
 */
@Mixin(GuiGraphicsExtractor.class)
public class GuiGraphicsThemeMixin {

    @Inject(method = "blitSprite(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIII)V", at = @At("HEAD"), cancellable = true)
    private void ec$themeHotbar(RenderPipeline pipeline, Identifier id, int x, int y, int width, int height, CallbackInfo ci) {
        String path = id.getPath();
        if (path.equals("hud/crosshair")) {
            // Crosshair is fully drawn by HudCrosshairMixin -> Crosshair.draw();
            // Don't also blit the sprite here, or it draws twice.
            if (!Crosshair.skipsVanilla()) {
                ci.cancel();
            }
            return;
        }
        if (HudTheme.hidesHotbar(path)) {
            ci.cancel();
            return;
        }
        int tint = HudTheme.hotbarTint(path);
        if (tint != 0) {
            ((GuiGraphicsExtractor) (Object) this).blitSprite(pipeline, id, x, y, width, height, tint);
            ci.cancel();
        }
    }
}
