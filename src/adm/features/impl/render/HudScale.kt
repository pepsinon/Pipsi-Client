package com.adm.features.impl.render

import com.adm.clickgui.settings.impl.HudElement
import com.adm.clickgui.settings.impl.NumberSetting
import com.adm.features.Module

/**
 * One multiplier on top of every HUD's own scale, so the whole HUD can be made bigger or smaller
 * without touching each widget. Individual HUDs keep their saved scale and can still be adjusted
 * on their own in the HUD editor.
 */
object HudScale : Module(
    name = "HUD Scale",
    description = "Scales every HUD on screen, on top of each HUD's own scale.",
    key = null,
    toggled = true,
) {
    private val scale by NumberSetting(
        "Scale",
        1.0,
        0.5..2.0,
        0.05,
        desc = "Multiplier for all HUDs. 1 draws each HUD at the size it was set to.",
    )

    init {
        HudElement.globalScale = { if (enabled) scale.toFloat() else 1f }
    }
}
