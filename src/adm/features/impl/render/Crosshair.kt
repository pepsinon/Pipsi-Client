package com.adm.features.impl.render

import com.adm.AdmMod.mc
import com.adm.clickgui.settings.RenderableSetting.Companion.withDependency
import com.adm.clickgui.settings.impl.ActionSetting
import com.adm.clickgui.settings.impl.BooleanSetting
import com.adm.clickgui.settings.impl.ColorSetting
import com.adm.clickgui.settings.impl.NumberSetting
import com.adm.clickgui.settings.impl.SelectorSetting
import com.adm.clickgui.settings.impl.StringSetting
import com.adm.features.Category
import com.adm.features.Module
import com.adm.utils.Color
import com.mojang.blaze3d.platform.NativeImage
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.client.renderer.texture.DynamicTexture
import net.minecraft.resources.Identifier
import java.nio.file.Files
import java.util.function.Supplier

/**
 * Recolors the vanilla crosshair, replaces it with a simple shape, or draws a PNG of your own.
 *
 * "Recolor" keeps the vanilla sprite (and the attack indicator that draws with it) and only
 * changes its color. The shapes replace the whole crosshair sprite, so the attack indicator is
 * hidden while one of them is chosen. Drawing only fills rectangles and sprite blits, so it
 * works in the live crosshair pass without a custom pipeline. The image comes from
 * `config/engineerclient/crosshairs`, either typed in or dropped into the picker screen.
 */
object Crosshair : Module(
    name = "Crosshair",
    category = Category.RENDER,
    description = "Recolors the vanilla crosshair, replaces it with a shape, or draws your own PNG.",
    key = null,
) {
    enum class Style(private val label: String) {
        TINT("Recolor"), CROSS("Cross"), DOT("Dot"), BOTH("Cross & Dot"), IMAGE("Image");
        override fun toString() = label
    }

    private val style by SelectorSetting("Style", Style.TINT, desc = "Recolor keeps the vanilla crosshair, recolored. The other styles replace it; Image draws any PNG you drop in.")
    private val color by ColorSetting("Color", Color(70, 255, 120), true, desc = "The crosshair's color.")
    private val size by NumberSetting("Size", 9, 1..30, 1, desc = "Arm length of the crosshair, or the dot's size.").withDependency { style != Style.TINT }
    private val thickness by NumberSetting("Thickness", 1, 1..6, 1, desc = "Crosshair thickness in pixels.").withDependency { style == Style.CROSS || style == Style.BOTH }
    private val outline by BooleanSetting("Outline", true, desc = "A dark outline so the shape reads on any background.").withDependency { style != Style.TINT && style != Style.IMAGE }
    private val imageScale by NumberSetting("Image Scale", 2.0, 0.5..8.0, 0.5, desc = "Draws the image at this multiple of its pixel size.").withDependency { style == Style.IMAGE }
    private val imageSetting = StringSetting("Image File", "", 128, "PNG name inside config/engineerclient/crosshairs.", placeholder = "crosshair.png")
    private val imageFile by imageSetting

    private val designer by ActionSetting("Choose Image...", desc = "Opens the crosshair picker; drag any PNG in to use it.") {
        val folder = FabricLoader.getInstance().configDir.resolve(NAMESPACE).resolve("crosshairs")
        mc.setScreenAndShow(
            FileDropScreen(
                titleText = "Crosshair",
                folder = folder,
                extensions = listOf(".png"),
                initial = imageFile,
                hint = "A square PNG works best",
                previous = mc.gui.screen(),
                onPick = { name ->
                    imageSetting.value = name
                    loadedImage = null
                    textureSize = null
                },
            ),
        )
    }

    private const val NAMESPACE = "engineerclient"
    private val textureId: Identifier = Identifier.fromNamespaceAndPath(NAMESPACE, "crosshair/image")

    @Volatile private var textureSize: Pair<Int, Int>? = null
    @Volatile private var loadedImage: String? = null
    @Volatile private var registered = false

    /** Loads the image PNG once and keeps it; returns its pixel size. */
    private fun ensureImage(name: String): Pair<Int, Int>? {
        if (name == loadedImage) return textureSize
        loadedImage = name
        textureSize = null
        runCatching { if (registered) mc.textureManager.release(textureId) }
        registered = false
        val file = FabricLoader.getInstance().configDir.resolve(NAMESPACE).resolve("crosshairs")
            .resolve(if (name.endsWith(".png", ignoreCase = true)) name else "$name.png")
        val size = runCatching {
            Files.newInputStream(file).use { input ->
                val image = NativeImage.read(input)
                mc.textureManager.register(textureId, DynamicTexture(Supplier { "engineerclient custom crosshair" }, image))
                registered = true
                image.width to image.height
            }
        }.getOrElse { null }
        textureSize = size
        return size
    }

    /** The tint for the vanilla crosshair sprite, or 0 to leave it alone. */
    @JvmStatic
    fun tint(): Int = if (enabled && style == Style.TINT) color.rgba else 0

    /** True when the vanilla crosshair sprite must not be drawn. */
    @JvmStatic
    fun skipsVanilla(): Boolean = !enabled || style != Style.TINT

    /** Draws the chosen crosshair in place of the vanilla one. */
    @JvmStatic
    fun draw(graphics: GuiGraphicsExtractor) {
        if (!enabled) return
        val cx = mc.window.guiScaledWidth / 2
        val cy = mc.window.guiScaledHeight / 2
        val c = color.rgba

        if (style == Style.IMAGE) {
            val name = imageFile.trim()
            val texSize = if (name.isEmpty()) null else ensureImage(name)
            if (texSize != null) {
                val w = (texSize.first * imageScale).toInt().coerceAtLeast(1)
                val h = (texSize.second * imageScale).toInt().coerceAtLeast(1)
                graphics.blit(
                    RenderPipelines.GUI_TEXTURED, textureId,
                    cx - w / 2, cy - h / 2,
                    0f, 0f, w, h, texSize.first, texSize.second, c,
                )
                return
            }
            // No image yet: fall through to the shapes so a crosshair never disappears.
        }

        val s = size
        val t = thickness
        val dark = 0xC8000000.toInt()
        if (style == Style.CROSS || style == Style.BOTH) {
            if (outline) {
                graphics.fill(cx - s - 1, cy - t / 2 - 1, cx + s + 2, cy + t / 2 + 2, dark)
                graphics.fill(cx - t / 2 - 1, cy - s - 1, cx + t / 2 + 2, cy + s + 2, dark)
            }
            graphics.fill(cx - s, cy - t / 2, cx + s + 1, cy + t / 2 + 1, c)
            graphics.fill(cx - t / 2, cy - s, cx + t / 2 + 1, cy + s + 1, c)
        }
        if (style == Style.DOT || style == Style.BOTH) {
            val d = if (style == Style.DOT) s else t + 3
            if (outline) graphics.fill(cx - d / 2 - 1, cy - d / 2 - 1, cx + d / 2 + 2, cy + d / 2 + 2, dark)
            graphics.fill(cx - d / 2, cy - d / 2, cx + d / 2 + 1, cy + d / 2 + 1, c)
        }
    }
}
