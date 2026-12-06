package com.engineerclient.misc

import com.engineerclient.party.PartyChat
import com.mojang.blaze3d.platform.InputConstants
import com.adm.clickgui.settings.RenderableSetting.Companion.withDependency
import com.adm.clickgui.settings.impl.BooleanSetting
import com.adm.clickgui.settings.impl.NumberSetting
import com.adm.events.MessageEvent
import com.adm.events.core.on
import com.adm.features.Category
import com.adm.features.Module
import com.adm.utils.skyblock.LocationUtils

/**
 * Grab bag of small independent toggles that don't warrant their own module.
 * Each setting is self-contained; add more here rather than spinning up a
 * new module for a one-off QoL toggle. While it is on, the i4 Complete title ([I4Complete]) is too.
 */
object RandomStuff : Module(
    name = "Random Stuff",
    category = Category.custom("Pepsi", 860, 10),
    description = "A collection of small unrelated QoL toggles.",
    key = null,
) {
    private val autoSprint by BooleanSetting("Auto Sprint", false, desc = "Always sprints.")
    fun sprints() = enabled && autoSprint
    private val noCursorReset by BooleanSetting("No Cursor Reset", false, desc = "Keeps the cursor where it was when a menu opens.").hide()
    private val unhookTimeout by NumberSetting("Unhook Timeout", 150, 0..1000, 10, desc = "How long after a menu opens the cursor is kept.", unit = "ms").withDependency { noCursorReset }.hide()
    private var cursorClock = 0L
    private var hadScreen = false

    @JvmStatic
    fun shouldHookMouse(): Boolean = enabled && noCursorReset && System.currentTimeMillis() - cursorClock < unhookTimeout
    private val signEnterConfirms by BooleanSetting("Enter Confirms Sign", true, desc = "On a sign edit screen, Enter finishes it; Shift+Enter starts a new line.").hide()

    private val blessOnLeave by BooleanSetting("Bless On Party Leave", true, desc = "Sends \"bless\" in party chat whenever someone leaves the party.").hide()

    private val partyLeaveRegex = Regex("^(?:\\[[^]]*?] ?)?\\w{1,16} has left the party\\.$")
    private const val BLESS_COOLDOWN_MS = 10_000L
    private var lastBless = 0L

    /**
     * Whether text drawn at pose scale [scale] should be sampled smoothly (ClickGuiTextMixin): only in
     * ADM's menu, and only where a font pixel doesn't land on a whole number of screen pixels.
     */
    fun inClickGui(): Boolean = mc.gui.screen() === com.engineerclient.gui.AdmClickGui

    fun smoothsGuiText(scale: Float): Boolean {
        val px = scale * mc.window.guiScale
        return kotlin.math.abs(px - kotlin.math.round(px)) > 0.01f
    }

    /**
     * Whether [key] should finish the open sign edit screen. Read by SignEnterMixin.
     *
     * Skyblock only, and that is the whole safety story: every sign edit screen you meet there is
     * a search box (Bazaar, Auction House, anything that asks for text), never a sign you are
     * writing four lines on. Off the island the vanilla behaviour is left alone, and even with
     * this on the arrow keys still move between lines.
     */
    fun signEnterFinishes(key: Int): Boolean =
        enabled && signEnterConfirms && LocationUtils.isInSkyblock &&
            (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER)

    init {
        on<com.adm.events.TickEvent.End> {
            val open = mc.gui.screen() != null
            if (open || hadScreen) cursorClock = System.currentTimeMillis()
            hadScreen = open
        }
        on<MessageEvent.Chat> {
            // At most once per [BLESS_COOLDOWN_MS]: a party filling and emptying (or someone joining and
            // leaving over and over) would otherwise have the server mute you for spam.
            if (blessOnLeave && partyLeaveRegex.matches(message) && System.currentTimeMillis() - lastBless >= BLESS_COOLDOWN_MS) {
                lastBless = System.currentTimeMillis(); PartyChat.say("bless")
            }
        }
    }
}

