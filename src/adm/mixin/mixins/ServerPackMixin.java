package com.adm.mixin.mixins;

import com.adm.features.impl.render.ServerPacks;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundResourcePackPushPacket;
import net.minecraft.network.protocol.common.ServerboundResourcePackPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Answers server-pushed resource packs without downloading or applying them.
 *
 * "Accept, Don't Apply" (the default) sends ACCEPTED so servers that force a pack don't kick
 * you for declining; "Decline" refuses. Either way the push never reaches the pack pipeline.
 */
@Mixin(ClientCommonPacketListenerImpl.class)
public abstract class ServerPackMixin {

    @Shadow
    public abstract void send(Packet<?> packet);

    @Inject(method = "handleResourcePackPush", at = @At("HEAD"), cancellable = true)
    private void ec$serverPack(ClientboundResourcePackPushPacket packet, CallbackInfo ci) {
        if (ServerPacks.handlesPacks()) {
            // Vanilla downloads and loads the pack so the server sees it, then the module moves
            // it to the bottom of the pack list, under everything the player selected.
            ServerPacks.trackPush(packet.id());
            return;
        }
        if (ServerPacks.accepts()) {
            send(new ServerboundResourcePackPacket(packet.id(), ServerboundResourcePackPacket.Action.ACCEPTED));
            ci.cancel();
        } else if (ServerPacks.declines()) {
            send(new ServerboundResourcePackPacket(packet.id(), ServerboundResourcePackPacket.Action.DECLINED));
            ci.cancel();
        }
    }
}
