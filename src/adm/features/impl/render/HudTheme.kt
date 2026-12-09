package com.adm.features.impl.render

import com.adm.clickgui.settings.RenderableSetting.Companion.withDependency
import com.adm.clickgui.settings.impl.BooleanSetting
import com.adm.clickgui.settings.impl.ColorSetting
import com.adm.clickgui.settings.impl.SelectorSetting
import com.adm.features.Category
import com.adm.features.Module
import com.adm.utils.Color

/**
 * Themes the vanilla tab list, scoreboard sidebar and hotbar, with a separate look for each.
 *
 * Only the parts each panel actually draws are changed. The tab list background, player names,
 * scoreboard boxes and text, and the hotbar bar and selection highlight each take their own color,
 * so the scoreboard can stay dark while the hotbar is purple, for example. VANILLA leaves every
 * value untouched.
 */
object HudTheme : Module(
    name = "HUD Theme",
    category = Category.RENDER,
    description = "Colors the tab list, scoreboard and hotbar, with separate themes for each.",
    key = null,
) {
    enum class Theme {
        VANILLA,
        PEPSI,
        PURPLE,
        DARK,
        TRANSPARENT,
        CUSTOM,
    }

    private val theme by SelectorSetting(
        "Theme",
        Theme.VANILLA,
        desc = "Palette used for the tab list, scoreboard and hotbar.",
    )

    private val tabBack by ColorSetting(
        "Tab Background",
        Color(11, 26, 51, 0.8f),
        true,
        desc = "Background behind the tab list.",
    ).withDependency { theme == Theme.CUSTOM }

    private val tabText by ColorSetting(
        "Tab Text",
        Color(242, 247, 255, 1f),
        false,
        desc = "Color of tab list text that has no team color of its own.",
    ).withDependency { theme == Theme.CUSTOM }

    private val boardBody by ColorSetting(
        "Scoreboard Body",
        Color(11, 26, 51, 0.8f),
        true,
        desc = "Background behind the scoreboard lines.",
    ).withDependency { theme == Theme.CUSTOM }

    private val boardTitle by ColorSetting(
        "Scoreboard Title",
        Color(0, 75, 147, 0.9f),
        true,
        desc = "Background behind the scoreboard title.",
    ).withDependency { theme == Theme.CUSTOM }

    private val boardText by ColorSetting(
        "Scoreboard Text",
        Color(237, 243, 255, 1f),
        false,
        desc = "Color of scoreboard text that has no team color of its own.",
    ).withDependency { theme == Theme.CUSTOM }

    private val hotbarBack by ColorSetting(
        "Hotbar Background",
        Color(76, 141, 255, 1f),
        true,
        desc = "Tint multiplied into the hotbar background sprite. White keeps it vanilla.",
    ).withDependency { theme == Theme.CUSTOM }

    private val hotbarSelect by ColorSetting(
        "Hotbar Selection",
        Color(227, 41, 52, 1f),
        true,
        desc = "Tint multiplied into the selected hotbar slot.",
    ).withDependency { theme == Theme.CUSTOM }

    private val hideHotbar by BooleanSetting(
        "Hide Hotbar Background",
        false,
        desc = "Stops drawing the vanilla hotbar background; the selection stays visible.",
    )

    private const val VANILLA_TAB_BACK = 0x80000000.toInt()
    private const val WHITE = -1

    private const val PEPSI_TAB = 0xCC0B1A33.toInt()
    private const val PEPSI_TAB_TEXT = 0xFFF2F7FF.toInt()
    private const val PEPSI_BODY = 0xB30B1A33.toInt()
    private const val PEPSI_TITLE = 0xE6004B93.toInt()
    private const val PEPSI_TEXT = 0xFFEDF3FF.toInt()
    private const val PEPSI_HOTBAR = 0xFF4C8DFF.toInt()
    private const val PEPSI_SELECT = 0xFFE32934.toInt()

    private const val PURPLE_TAB = 0xCC1A0F2E.toInt()
    private const val PURPLE_TAB_TEXT = 0xFFE6D8FF.toInt()
    private const val PURPLE_BODY = 0xB31A0F2E.toInt()
    private const val PURPLE_TITLE = 0xE62E1A4A.toInt()
    private const val PURPLE_TEXT = 0xFFEBE1FF.toInt()
    private const val PURPLE_HOTBAR = 0xFFB07CFF.toInt()
    private const val PURPLE_SELECT = 0xFF9E5CFF.toInt()

    private const val DARK_TAB = 0xCC000000.toInt()
    private const val DARK_BODY = 0xCC000000.toInt()
    private const val DARK_TITLE = 0xE6141414.toInt()
    private const val DARK_TEXT = 0xFFF5F5F5.toInt()
    private const val DARK_HOTBAR = 0xFF5A5A5A.toInt()
    private const val DARK_SELECT = 0xFFFFFFFF.toInt()

    @JvmStatic
    fun tabBackground(vanilla: Int): Int {
        // Only the plain name-column background is themed; header/footer separators stay vanilla.
        if (vanilla != VANILLA_TAB_BACK) return vanilla
        if (!enabled || theme == Theme.VANILLA) return vanilla
        return when (theme) {
            Theme.PEPSI -> PEPSI_TAB
            Theme.PURPLE -> PURPLE_TAB
            Theme.DARK -> DARK_TAB
            Theme.TRANSPARENT -> 0
            Theme.CUSTOM -> tabBack.rgba
            Theme.VANILLA -> vanilla
        }
    }

    @JvmStatic
    fun tabText(vanilla: Int): Int {
        // Team-colored names keep their color; only plain white text is themed.
        if (!enabled || theme == Theme.VANILLA || vanilla != WHITE) return vanilla
        return when (theme) {
            Theme.PEPSI -> PEPSI_TAB_TEXT
            Theme.PURPLE -> PURPLE_TAB_TEXT
            Theme.DARK -> DARK_TEXT
            Theme.TRANSPARENT -> WHITE
            Theme.CUSTOM -> tabText.rgba
            Theme.VANILLA -> vanilla
        }
    }

    /** Runs after Visibility's scoreboard colors, so the theme wins while it is enabled. */
    @JvmStatic
    fun scoreboardBack(vanilla: Int, title: Boolean): Int {
        if (!enabled || theme == Theme.VANILLA) return vanilla
        return when (theme) {
            Theme.PEPSI -> if (title) PEPSI_TITLE else PEPSI_BODY
            Theme.PURPLE -> if (title) PURPLE_TITLE else PURPLE_BODY
            Theme.DARK -> if (title) DARK_TITLE else DARK_BODY
            Theme.TRANSPARENT -> 0
            Theme.CUSTOM -> if (title) boardTitle.rgba else boardBody.rgba
            Theme.VANILLA -> vanilla
        }
    }

    @JvmStatic
    fun scoreboardText(vanilla: Int): Int {
        if (!enabled || theme == Theme.VANILLA || vanilla != WHITE) return vanilla
        return when (theme) {
            Theme.PEPSI -> PEPSI_TEXT
            Theme.PURPLE -> PURPLE_TEXT
            Theme.DARK -> DARK_TEXT
            Theme.TRANSPARENT -> WHITE
            Theme.CUSTOM -> boardText.rgba
            Theme.VANILLA -> vanilla
        }
    }

    /** An ARGB tint to multiply into a HUD sprite, or 0 to leave it alone. */
    @JvmStatic
    fun hotbarTint(path: String): Int {
        if (!enabled) return 0
        return when (path) {
            "hud/hotbar",
            "hud/hotbar_offhand_left",
            "hud/hotbar_offhand_right",
            "hud/hotbar_attack_indicator_background" -> when (theme) {
                Theme.VANILLA, Theme.TRANSPARENT -> 0
                Theme.PEPSI -> PEPSI_HOTBAR
                Theme.PURPLE -> PURPLE_HOTBAR
                Theme.DARK -> DARK_HOTBAR
                Theme.CUSTOM -> hotbarBack.rgba
            }
            "hud/hotbar_selection",
            "hud/hotbar_attack_indicator_progress" -> when (theme) {
                Theme.VANILLA -> 0
                Theme.PEPSI -> PEPSI_SELECT
                Theme.PURPLE, Theme.TRANSPARENT -> PURPLE_SELECT
                Theme.DARK -> DARK_SELECT
                Theme.CUSTOM -> hotbarSelect.rgba
            }
            else -> 0
        }
    }

    @JvmStatic
    fun hidesHotbar(path: String): Boolean =
        enabled &&
            (hideHotbar || theme == Theme.TRANSPARENT) &&
            (path == "hud/hotbar" || path == "hud/hotbar_offhand_left" || path == "hud/hotbar_offhand_right")
}
