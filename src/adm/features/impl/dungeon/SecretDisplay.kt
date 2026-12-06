package com.adm.features.impl.dungeon

import com.adm.clickgui.settings.impl.ColorSetting
import com.adm.features.Module
import com.adm.utils.Colors
import com.adm.utils.render.textDim
import com.adm.utils.skyblock.ActionBarListener
import com.adm.utils.skyblock.LocationUtils

/** The dungeon secret counter from the action bar, shown as "found/total". */
object SecretDisplay : Module(
    name = "Secret Display",
    description = "Displays the secret count from the action bar.",
) {
    private val color by ColorSetting("Color", Colors.WHITE, true, desc = "The color of the counter.")

    private val hud by HUD("Secret Display", "Displays the secret count from the action bar.", true, 10, 10) { example ->
        val found: Int
        val total: Int
        if (example) {
            found = 2
            total = 5
        } else if (LocationUtils.isInSkyblock && ActionBarListener.shown(ActionBarListener.Stat.SECRETS)) {
            found = ActionBarListener.secretsFound
            total = ActionBarListener.secretsTotal
        } else {
            return@HUD 0 to 0
        }
        if (total <= 0) return@HUD 0 to 0
        textDim("$found/$total", 0, 0, color)
    }.withStateHash {
        if (!LocationUtils.isInSkyblock || !ActionBarListener.shown(ActionBarListener.Stat.SECRETS)) 0L
        else {
            var h = com.engineerclient.hud.EngineerHudCache.mix(ActionBarListener.secretsFound.toLong(), ActionBarListener.secretsTotal)
            h = com.engineerclient.hud.EngineerHudCache.mix(h, color.rgba)
            h
        }
    }
}
