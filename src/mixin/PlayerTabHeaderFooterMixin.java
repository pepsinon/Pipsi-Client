package com.engineerclient.mixin;

import com.engineerclient.render.Visibility;
import net.minecraft.network.chat.Component;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The tab list's server-set header and footer are dropped before they are stored, so the
 * sections vanish entirely (no space, no text) while their cleanup setting is on.
 */
@Mixin(PlayerTabOverlay.class)
public class PlayerTabHeaderFooterMixin {

    @Inject(method = "setHeader", at = @At("HEAD"), cancellable = true)
    private void ec$tabHeader(Component header, CallbackInfo ci) {
        if (!Visibility.drawsTabHeader()) ci.cancel();
    }

    @Inject(method = "setFooter", at = @At("HEAD"), cancellable = true)
    private void ec$tabFooter(Component footer, CallbackInfo ci) {
        if (!Visibility.drawsTabFooter()) ci.cancel();
    }
}
