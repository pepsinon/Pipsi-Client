package com.engineerclient.mixin;

import com.adm.features.impl.render.CustomSky;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SkyRenderer;
import org.joml.Vector3fc;
import org.joml.Vector4fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Feeds the Custom Sky colors to the sky disc, and drops the vanilla sunrise and sunset band
 * when the module hides it. The disc's color is decided inside {@link SkyRenderer#render}, so
 * overriding the argument there covers every dimension that draws one.
 */
@Mixin(SkyRenderer.class)
public class SkyColorMixin {

    @WrapOperation(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/SkyRenderer;renderSkyDisc(Lcom/mojang/renderpearl/api/commands/RenderPass;Lorg/joml/Vector3fc;)V"))
    private void ec$skyDisc(SkyRenderer self, RenderPass pass, Vector3fc color, Operation<Void> original) {
        original.call(self, pass, CustomSky.skyColor(color));
    }

    @WrapWithCondition(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/SkyRenderer;renderSunriseAndSunset(Lcom/mojang/renderpearl/api/commands/RenderPass;Lcom/mojang/blaze3d/vertex/PoseStack;FLorg/joml/Vector4fc;)V"))
    private boolean ec$sunsetGlow(SkyRenderer self, RenderPass pass, PoseStack stack, float angle, Vector4fc color) {
        return !CustomSky.hidesSunset();
    }
}
