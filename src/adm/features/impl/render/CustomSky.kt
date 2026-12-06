package com.adm.features.impl.render

import com.adm.AdmMod.mc
import com.adm.clickgui.settings.impl.BooleanSetting
import com.adm.clickgui.settings.impl.ColorSetting
import com.adm.features.Category
import com.adm.features.Module
import com.adm.utils.Color
import org.joml.Vector3f
import org.joml.Vector3fc

/**
 * Colors the sky, so a custom sky needs no resource pack.
 *
 * The sky disc's color is replaced after the game works out its vanilla value: the day color
 * is used near noon, the night color at night, and the two are blended in between. The
 * sunrise and sunset band keeps its vanilla look unless it is hidden.
 */
object CustomSky : Module(
    name = "Custom Sky",
    category = Category.RENDER,
    description = "Colors the sky, so a custom sky needs no resource pack.",
    key = null,
) {
    private val dayColor by ColorSetting("Day Sky", Color(90, 160, 255), true, desc = "The sky color during the day.")
    private val nightColor by ColorSetting("Night Sky", Color(4, 8, 24), true, desc = "The sky color at night.")
    private val noSunset by BooleanSetting("Hide Sunset Glow", false, desc = "No pink sunrise and sunset band at the horizon.")

    private val day = Vector3f()
    private val night = Vector3f()

    /** The sky color to draw the sky disc with, or [fallback] untouched. */
    @JvmStatic
    fun skyColor(fallback: Vector3fc): Vector3fc {
        if (!enabled) return fallback
        val level = mc.level ?: return fallback
        val t = (((level.defaultClockTime % 24000L) + 24000L) % 24000L).toFloat() / 24000f
        val amount = (1f - kotlin.math.abs(t - 0.25f) * 8f).coerceIn(0f, 1f)
        if (amount >= 1f) return fromColor(dayColor.rgba, day)
        if (amount <= 0f) return fromColor(nightColor.rgba, night)
        day.set(dayColor.red / 255f, dayColor.green / 255f, dayColor.blue / 255f)
        night.set(nightColor.red / 255f, nightColor.green / 255f, nightColor.blue / 255f)
        return night.lerp(day, amount)
    }

    @JvmStatic
    fun hidesSunset(): Boolean = enabled && noSunset

    private fun fromColor(rgba: Int, into: Vector3f): Vector3f {
        into.set((rgba shr 16 and 0xFF) / 255f, (rgba shr 8 and 0xFF) / 255f, (rgba and 0xFF) / 255f)
        return into
    }
}
