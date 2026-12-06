package com.adm.mixin.mixins;

import com.adm.features.impl.render.Fonts;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.font.GlyphProvider;
import net.minecraft.client.gui.font.FontManager;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import java.util.List;

/**
 * Adds the selected TrueType provider to the default font set before FontSet installs it.
 *
 * Adding it here instead of rebuilding a resource pack keeps the vanilla font intact: the custom
 * provider is first in the list, so it draws the glyphs it has and everything else falls back to
 * the providers the game would normally use.
 */
@Mixin(FontManager.class)
public class FontManagerMixin {

    @ModifyArg(
        method = "createFontSet",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/font/FontSet;reload(Ljava/util/List;Ljava/util/Set;)V"
        ),
        index = 0
    )
    private List<GlyphProvider.Conditional> ec$customFont(List<GlyphProvider.Conditional> providers, @Local(argsOnly = true) Identifier id) {
        return Fonts.augment(id, providers);
    }
}
