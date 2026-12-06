package com.engineerclient.mixin;

import com.adm.features.impl.render.BossBarHider;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.BossHealthOverlay;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Boss Bar Hider: the overlay's whole draw is skipped when the bars are hidden, and the one text
 * call in it is skipped when only the names are. The text is drawn after each bar by
 * {@code extractRenderState}, so hiding the bar alone would leave the name floating at the top.
 */
@Mixin(BossHealthOverlay.class)
public class BossBarHiderMixin {

    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void ec$hideBossBars(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        if (BossBarHider.INSTANCE.hidesBars()) ci.cancel();
    }

    @Redirect(
        method = "extractRenderState",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;text(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;III)V"
        )
    )
    private void ec$hideBossBarText(GuiGraphicsExtractor graphics, Font font, Component text, int x, int y, int color) {
        if (!BossBarHider.INSTANCE.hidesText()) graphics.text(font, text, x, y, color);
    }
}
