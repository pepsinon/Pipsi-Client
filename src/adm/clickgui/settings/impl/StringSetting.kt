package com.adm.clickgui.settings.impl

import androidx.compose.runtime.Composable
import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonPrimitive
import com.adm.clickgui.settings.SettingState
import com.adm.clickgui.GuiTheme
import com.adm.clickgui.settings.RenderableSetting
import com.adm.clickgui.settings.Saving
import com.adm.clickgui.ui.Pill
import com.adm.clickgui.ui.SettingRow
import com.adm.clickgui.ui.TextBox
import com.adm.utils.ui.compose.Column
import com.adm.utils.ui.compose.offset
import com.adm.utils.ui.compose.size

class StringSetting(
    name: String,
    override val default: String = "",
    val length: Int = 32,
    desc: String,
    private val placeholder: String,
    private val keepColour: Boolean = false
) : RenderableSetting<String>(name, desc), Saving {

    private var text by SettingState(default)

    // The colour code on fields like the score alerts; if it is ever removed the default one goes back in.
    private val colourPrefix: String = default.takeIf {
        it.length >= 2 && (it[0] == '&' || it[0] == '\u00a7') && it[1].lowercaseChar() in "0123456789abcdef"
    }?.substring(0, 2) ?: "&c"

    private fun withColour(value: String): String {
        if (!keepColour) return value
        if (value.replace(Regex("[&\u00a7]."), "").isBlank()) return default
        val hasColour = value.length >= 2 && (value[0] == '&' || value[0] == '\u00a7') &&
            value[1].lowercaseChar() in "0123456789abcdef"
        return if (hasColour) value else colourPrefix + value
    }

    override var value: String
        get() = text
        set(value) {
            val next = withColour(value)
            if (next.length <= length) text = next
        }

    @Composable
    override fun Content() {
        Column {
            SettingRow(height = LABEL_HEIGHT) { Pill("Reset", onClick = { reset() }) }
            TextBox(value, { value = it }, placeholder, length, sanitize = { withColour(it) })
                .size(GuiTheme.INNER_WIDTH, BOX_HEIGHT).offset({ GuiTheme.PADDING })
        }
    }

    override fun write(gson: Gson): JsonElement = JsonPrimitive(value)

    override fun read(element: JsonElement, gson: Gson) {
        element.asString?.let { value = it }
    }

    private companion object {
        const val LABEL_HEIGHT = 14
        const val BOX_HEIGHT = 20
    }
}