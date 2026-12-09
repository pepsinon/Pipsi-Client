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
import net.minecraft.client.gui.GuiGraphicsExtractor

/**
 * Draws a customizable crosshair.
 *
 * "Cross" draws a plus-shaped crosshair with configurable size, thickness and color.
 * "Drawing" draws pixels from a custom grid you draw in the Click GUI menu.
 */
object Crosshair : Module(
    name = "Crosshair",
    category = Category.RENDER,
    description = "Draw a crosshair: a cross with size/thickness/color, or your own pixel grid drawn in the Click GUI.",
    key = null,
) {
    enum class Style(private val label: String) {
        CROSS("Cross"), DRAWING("Drawing");
        override fun toString() = label
    }

    private val style by SelectorSetting("Style", Style.CROSS, desc = "Cross draws a plus-shaped crosshair. Drawing draws your own pixel grid.")
    private val color by ColorSetting("Color", Color(70, 255, 120), true, desc = "The crosshair's color.")
    private val size by NumberSetting("Size", 9, 1..30, 1, desc = "Arm length of the cross.").withDependency { style == Style.CROSS }
    private val thickness by NumberSetting("Thickness", 1, 1..6, 1, desc = "Crosshair thickness in pixels.").withDependency { style == Style.CROSS }
    private val outline by BooleanSetting("Outline", true, desc = "A dark outline so the cross reads on any background.").withDependency { style == Style.CROSS }
    private val pixelSize by NumberSetting("Pixel Size", 2, 1..8, 1, desc = "Each drawn pixel's size on screen.").withDependency { style == Style.DRAWING }
    private val gridSize by NumberSetting("Grid Size", 11, 3..21, 2, desc = "The pixel grid size (odd numbers keep a centre pixel).").withDependency { style == Style.DRAWING }

    // Pixel grid as a string: rows separated by '/', '#' = filled, '.' = empty.
    private val pixelsSetting = StringSetting(
        "Pixels", "", 400,
        "Pixel grid for Drawing mode. Rows separated by '/', '#' = filled pixel.",
        placeholder = "..#../..#../#####/..#../..#/"
    )
    private val pixels by pixelsSetting

    private val applyGrid by ActionSetting("Apply Grid", desc = "Validates and applies the pixel grid string.") {
        parseGrid()
    }

    @Volatile private var grid: BooleanArray? = null
    @Volatile private var gridSizeVal = 0

    init {
        parseGrid()
    }

    private fun parseGrid() {
        val s = pixels.trim()
        if (s.isEmpty()) { grid = null; gridSizeVal = 0; return }
        val rows = s.split('/')
        val n = rows.size
        val actualSize = if (n % 2 == 0) n + 1 else n
        val g = BooleanArray(actualSize * actualSize)
        for (r in rows.indices) {
            if (r >= actualSize) break
            val row = rows[r]
            for (c in row.indices) {
                if (c >= actualSize) break
                g[r * actualSize + c] = row[c] == '#'
            }
        }
        grid = g
        gridSizeVal = actualSize
    }

    /** True when the vanilla crosshair sprite must not be drawn. */
    @JvmStatic
    fun skipsVanilla(): Boolean = !enabled

    /** The crosshair's tint colour (0 when disabled), so the mixin can blit it. */
    @JvmStatic
    fun tint(): Int = if (enabled) color.rgba else 0

    /** Draws the chosen crosshair in place of the vanilla one. */
    @JvmStatic
    fun draw(graphics: GuiGraphicsExtractor) {
        if (!enabled) return
        val cx = mc.window.guiScaledWidth / 2
        val cy = mc.window.guiScaledHeight / 2
        val c = color.rgba

        if (style == Style.CROSS) {
            val s = size
            val t = thickness
            val dark = 0xC8000000.toInt()
            if (outline) {
                graphics.fill(cx - s - 1, cy - t / 2 - 1, cx + s + 2, cy + t / 2 + 2, dark)
                graphics.fill(cx - t / 2 - 1, cy - s - 1, cx + t / 2 + 2, cy + s + 2, dark)
            }
            graphics.fill(cx - s, cy - t / 2, cx + s + 1, cy + t / 2 + 1, c)
            graphics.fill(cx - t / 2, cy - s, cx + t / 2 + 1, cy + s + 1, c)
        } else if (style == Style.DRAWING) {
            val g = grid ?: return
            val n = gridSizeVal
            if (n == 0) return
            val ps = pixelSize.toInt()
            val half = n / 2
            for (r in 0 until n) {
                for (c in 0 until n) {
                    if (g[r * n + c]) {
                        val ox = (c - half) * ps
                        val oy = (r - half) * ps
                        graphics.fill(cx + ox, cy + oy, cx + ox + ps, cy + oy + ps, c)
                    }
                }
            }
        }
    }
}
