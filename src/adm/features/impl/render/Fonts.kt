package com.adm.features.impl.render

import com.adm.clickgui.settings.AlwaysActive
import com.adm.clickgui.settings.impl.ActionSetting
import com.adm.clickgui.settings.impl.NumberSetting
import com.adm.clickgui.settings.impl.StringSetting
import com.adm.events.LevelEvent
import com.adm.events.core.on
import com.adm.features.Category
import com.adm.features.Module
import com.mojang.blaze3d.font.GlyphProvider
import com.mojang.blaze3d.font.TrueTypeGlyphProvider
import com.mojang.blaze3d.platform.TextureUtil
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.font.FontOption
import net.minecraft.client.gui.font.providers.FreeTypeUtil
import net.minecraft.resources.Identifier
import org.lwjgl.system.MemoryStack
import org.lwjgl.util.freetype.FT_Face
import org.lwjgl.util.freetype.FreeType
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

/**
 * Replaces the game's default font with a TrueType font you supply.
 *
 * Drop a `.ttf` (or `.otf` that FreeType reports as TrueType) in
 * `config/engineerclient/fonts/`, type its name here and press Apply Font. The font is inserted
 * in front of the vanilla glyph providers, so characters it has are drawn with it and anything
 * it lacks (symbols, icons) still falls back to the normal font.
 */
@AlwaysActive
object Fonts : Module(
    name = "Fonts",
    category = Category.RENDER,
    description = "Draws text with a TrueType font from engineerclient/fonts.",
    key = null,
) {
    private val fileSetting = StringSetting(
        "Font File",
        "",
        256,
        desc = "TTF name inside config/engineerclient/fonts, or a full path to a font file.",
        placeholder = "font.ttf",
    )
    private val file by fileSetting

    private val choose by ActionSetting(
        "Choose Font...",
        desc = "Opens a menu where you can drag a TTF font in from your computer.",
    ) {
        mc.setScreenAndShow(
            FileDropScreen(
                titleText = "Font",
                folder = fontsDir(),
                extensions = listOf(".ttf", ".otf"),
                initial = file,
                hint = "A .ttf works best",
                previous = mc.gui.screen(),
                onPick = { name ->
                    fileSetting.value = name
                    reloadFont()
                },
            ),
        )
    }

    private val size by NumberSetting(
        "Size",
        11.0,
        6.0..24.0,
        0.5,
        desc = "Glyph height of the font, in the same units as the vanilla font.",
    )

    private val oversample by NumberSetting(
        "Oversample",
        2.0,
        1.0..4.0,
        0.5,
        desc = "Higher values make the font sharper at the cost of atlas space.",
    )

    private val apply by ActionSetting(
        "Apply Font",
        desc = "Reload the game's fonts so the chosen file is used.",
    ) { reloadFont() }

    /**
     * The provider from the last reload. FontManager only closes providers it loaded from
     * resources, so the one injected by [augment] has to be released here once a reload that
     * replaced it has finished.
     */
    @Volatile private var previous: GlyphProvider? = null

    init {
        on<LevelEvent.Load> { if (enabled) reloadFont() }
    }

    override fun onEnable() {
        super.onEnable()
        if (mc.level != null) reloadFont()
    }

    override fun onDisable() {
        super.onDisable()
        if (mc.level != null) reloadFont()
    }

    /**
     * Called by the FontManager mixin for every font set it builds. Only the default set is
     * changed; our provider goes first so it wins over the vanilla glyphs.
     */
    @JvmStatic
    fun augment(id: Identifier, providers: List<GlyphProvider.Conditional>): List<GlyphProvider.Conditional> {
        if (!enabled || id != Minecraft.DEFAULT_FONT) return providers
        val provider = loadProvider() ?: return providers
        previous = provider
        val combined = ArrayList<GlyphProvider.Conditional>(providers.size + 1)
        combined.add(GlyphProvider.Conditional(provider, FontOption.Filter.ALWAYS_PASS))
        combined.addAll(providers)
        return combined
    }

    private fun reloadFont() {
        val before = previous
        runCatching {
            Minecraft.getInstance().reloadResourcePacks().whenComplete { _, _ ->
                Minecraft.getInstance().execute {
                    if (previous !== before) {
                        // A new font was installed; drop the provider it replaced.
                        before?.close()
                    } else if (!enabled && previous != null) {
                        // The module was turned off, so the font set no longer uses it.
                        previous = null
                        before?.close()
                    }
                }
            }
        }
    }

    private fun loadProvider(): GlyphProvider? {
        val name = file.trim()
        if (name.isEmpty()) return null
        val path = resolvePath(name)
        if (!Files.isRegularFile(path)) return null
        return runCatching {
            val buffer = Files.newInputStream(path).use { TextureUtil.readResource(it) }
            synchronized(FreeTypeUtil.LIBRARY_LOCK) {
                val face: FT_Face
                val stack = MemoryStack.stackPush()
                try {
                    val pointer = stack.mallocPointer(1)
                    FreeTypeUtil.assertError(
                        FreeType.FT_New_Memory_Face(FreeTypeUtil.getLibrary(), buffer, 0L, pointer),
                        "Initializing font face",
                    )
                    face = FT_Face.create(pointer[0])
                } finally {
                    stack.close()
                }
                val format = FreeType.FT_Get_Font_Format(face)
                if (format != "TrueType") throw IOException("Font is $format, not TrueType")
                FreeTypeUtil.assertError(
                    FreeType.FT_Select_Charmap(face, FreeType.FT_ENCODING_UNICODE),
                    "Find unicode charmap",
                )
                TrueTypeGlyphProvider(
                    buffer,
                    face,
                    size.toFloat(),
                    oversample.toFloat(),
                    0f,
                    0f,
                    "",
                )
            }
        }.getOrElse { null }
    }

    private fun resolvePath(name: String): Path {
        val direct = runCatching { Path.of(name) }.getOrNull()
        if (direct != null && direct.isAbsolute) return direct
        val dir = fontsDir()
        runCatching {
            Files.createDirectories(dir)
            val readme = dir.resolve("README.txt")
            if (!Files.exists(readme)) {
                Files.writeString(
                    readme,
                    "Put a .ttf font here, or use the Fonts module's \"Choose Font...\" button to drag one in.\n",
                )
            }
        }
        val leaf = if (name.contains('.')) name else "$name.ttf"
        return dir.resolve(leaf)
    }

    private fun fontsDir() = FabricLoader.getInstance().configDir.resolve("engineerclient").resolve("fonts")
}
