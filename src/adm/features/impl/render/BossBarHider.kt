package com.adm.features.impl.render

import com.adm.clickgui.settings.impl.BooleanSetting
import com.adm.features.Module
import com.adm.utils.skyblock.dungeon.DungeonUtils

/**
 * Hides the vanilla boss bar: the bars, their names, or both. "Only In Dungeons" leaves the bar
 * alone everywhere else, so a Kuudra or fishing bar is still there while F7's is not. The drawing
 * is stopped in [com.engineerclient.mixin.BossBarHiderMixin]; this only decides what it stops.
 */
object BossBarHider : Module(
    name = "Boss Bar Hider",
    description = "Hides the boss bar, its text, or both. Can be limited to dungeons.",
    key = null,
) {
    private val hideBars by BooleanSetting("Hide Bars", true, desc = "Hide the bars themselves.")
    private val removeText by BooleanSetting("Remove Text", false, desc = "Keep the bars but hide their names.")
    private val onlyDungeons by BooleanSetting("Only In Dungeons", true, desc = "Apply only in dungeons; elsewhere the boss bar stays as it is.")

    private fun active(): Boolean = enabled && (!onlyDungeons || DungeonUtils.inDungeons)

    /** Hide the whole thing: the mixin cancels the overlay's draw. */
    fun hidesBars(): Boolean = active() && hideBars

    /** Keep the bar, drop its name: the mixin skips the text draw. */
    fun hidesText(): Boolean = active() && removeText
}
