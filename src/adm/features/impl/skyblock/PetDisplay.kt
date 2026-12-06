package com.adm.features.impl.skyblock

import com.adm.clickgui.settings.impl.BooleanSetting
import com.adm.clickgui.settings.impl.SelectorSetting
import com.adm.clickgui.settings.impl.StringSetting
import com.adm.events.LevelEvent
import com.adm.events.SetSlotEvent
import com.adm.events.TickEvent
import com.adm.events.core.on
import com.adm.features.Module
import com.adm.features.ModuleManager
import com.adm.utils.customData
import com.adm.utils.loreString
import com.adm.utils.render.ItemStateRenderer.Companion.drawItemStack
import com.adm.utils.render.text
import com.adm.utils.skyblock.LocationUtils
import com.adm.utils.skyblock.dungeon.DungeonUtils
import com.google.gson.JsonParser
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback
import net.minecraft.core.component.DataComponents
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.component.CustomData
import java.util.IdentityHashMap

object PetDisplay : Module(
    name = "Pet Display",
    description = "Current pet HUD and candy used on pets.",
    key = null,
) {
    /** What the Current Pet HUD draws: the name, the pet's icon, or both. */
    enum class Mode(private val label: String) {
        TEXT_ICON("Text & Icon"), TEXT("Text"), ICON("Icon");
        override fun toString() = label
    }

    private val mode by SelectorSetting("Mode", Mode.TEXT_ICON, desc = "What the Current Pet HUD draws.")
    private val candyOverlay by BooleanSetting("Candy On Item", true, desc = "Shows candy used on pets in slots.")
    private val candyTooltip by BooleanSetting("Candy In Tooltip", true, desc = "Adds the candy used line to pet tooltips.")
    private val autopetLevel by BooleanSetting("Autopet Level", true, desc = "Shows the pet's level in the Autopet popup.")
    private val autopetDungeons by BooleanSetting("Autopet Only In Dungeons", false, desc = "Only shows the Autopet popup in dungeons.")
    private val autopetSound = com.engineerclient.dungeon.SoundOption(this, "block.note_block.pling", prefix = "Autopet ", start = false)
    private var savedPet by StringSetting("Last Pet", "", 128, "", "").hide()

    private val hud by HUD("Current Pet", "Shows your current pet.") { example ->
        val name = if (example) "§7[Lvl 100] §6Golden Dragon" else current ?: return@HUD 0 to 0
        val petMode = if (example) Mode.TEXT_ICON else mode
        val icon = if (example) null else petIcon(name)
        when {
            petMode == Mode.TEXT || icon == null -> {
                text(name, 1, 1)
                mc.font.width(name) + 2 to 1 + mc.font.lineHeight
            }
            petMode == Mode.ICON -> {
                drawItemStack(icon, 0, 0)
                18 to 18
            }
            else -> {
                drawItemStack(icon, 0, 0)
                text(name, 20, 5)
                20 + mc.font.width(name) to 18
            }
        }
    }.withStateHash {
        var h = current?.hashCode()?.toLong() ?: 0L
        h = com.engineerclient.hud.EngineerHudCache.mix(h, System.identityHashCode(petIconStack))
        h = com.engineerclient.hud.EngineerHudCache.mix(h, if (petIconWant != null) 1 else 0)
        h = com.engineerclient.hud.EngineerHudCache.mix(h, mode.ordinal)
        h
    }

    private val autopetHud by HUD("Autopet Popup", "The pet an Autopet rule just equipped, for a few seconds.", true, 400, 150, 2f) { example ->
        val name = if (example) (if (autopetLevel) "§7[Lvl 100] " else "") + "§6Golden Dragon"
            else autopetShown?.takeIf { System.currentTimeMillis() < autopetUntil } ?: return@HUD 0 to 0
        text(name, 1, 1)
        mc.font.width(name) + 2 to 1 + mc.font.lineHeight
    }.withStateHash {
        val shown = autopetShown
        if (shown != null && System.currentTimeMillis() < autopetUntil) shown.hashCode().toLong() else 0L
    }

    @Volatile private var autopetShown: String? = null
    @Volatile private var autopetUntil = 0L
    private const val AUTOPET_MS = 2500L

    private val candyLore = Regex("\\((\\d+)/10\\) Pet Candy Used")

    private val candyCache = HashMap<String, Int>()

    private class CandyMemo(val name: Component, val candy: Int)
    private val candyMemo = IdentityHashMap<CustomData, CandyMemo>()

    init {
        on<LevelEvent.Load> { candyCache.clear(); candyMemo.clear(); petIconStack = null; petIconWant = null }

        // The pets menu marks the active pet's item with "Click to despawn": remember it as the icon.
        on<SetSlotEvent> {
            if (slotIndex >= menu.slots.size - 36) return@on
            val title = mc.gui.screen()?.title?.string ?: return@on
            if (title.startsWith("Pets") && itemStack.loreString.any { "Click to despawn" in it }) petIconStack = itemStack
        }

        // Once a second, check the saved icon still matches the pet; otherwise look through the inventory.
        on<TickEvent.End> {
            if (++iconClock % 20 != 0 || !enabled || mode == Mode.TEXT) return@on
            val want = current?.stripColor() ?: return@on
            val stack = petIconStack
            if (stack != null && stack.hoverName.string.contains(want.substringAfter("] ", want), ignoreCase = true)) {
                petIconWant = want
                return@on
            }
            val player = mc.player
            if (player == null) {
                petIconStack = null
                petIconWant = null
                return@on
            }
            val found = player.inventory.nonEquipmentItems.firstOrNull {
                !it.isEmpty && it.customData.getString("petInfo").isPresent &&
                    it.hoverName.string.contains(want.substringAfter("] ", want), ignoreCase = true)
            }
            petIconStack = found
            petIconWant = if (found != null) want else null
        }

        ItemTooltipCallback.EVENT.register { stack, _, _, lines ->
            if (!enabled || !candyTooltip || !LocationUtils.isInSkyblock) return@register
            val candy = candyUsed(stack) ?: return@register
            if (lines.any { "Pet Candy Used" in it.string }) return@register
            // Hypixel's own line and place, which it leaves out on max level pets and pets without candy
            val at = lines.indexOfFirst { "MAX LEVEL" in it.string || "Progress to Level" in it.string }
            val line = Component.literal("§a($candy/10) Pet Candy Used")
            if (at < 0) lines.add(1.coerceAtMost(lines.size), line)
            else if (at > 0 && lines[at - 1].string.isBlank()) lines.addAll(at, listOf(line, Component.empty()))
            else lines.add(at, line)
        }
    }

    private var iconClock = 0
    @Volatile private var petIconStack: ItemStack? = null
    @Volatile private var petIconWant: String? = null

    private val CODES = Regex("§[0-9a-fk-or]")

    private fun String.stripColor() = replace(CODES, "")

    /** The cached pet item icon, valid while [name] is still the shown pet. */
    private fun petIcon(name: String): ItemStack? {
        val stack = petIconStack
        return if (stack != null && petIconWant == name.stripColor()) stack else null
    }

    /** The pet you have out, from last time until one is seen. */
    val current: String? get() = ActivePet.name ?: savedPet.takeIf { it.isNotEmpty() }

    fun remember(pet: String) {
        if (savedPet == pet) return
        savedPet = pet
        ModuleManager.saveModule(this)
    }

    fun autopet(name: String, levelled: String) {
        if (!enabled || autopetDungeons && !DungeonUtils.inDungeons) return
        autopetShown = if (autopetLevel) levelled else name
        autopetUntil = System.currentTimeMillis() + AUTOPET_MS
        if (autopetHud.enabled) autopetSound.play()
    }

    /** The slot count text for a pet: its candy used, or vanilla's when none. */
    @JvmStatic
    fun countText(stack: ItemStack, vanilla: String?): String? {
        if (vanilla != null || !enabled || !candyOverlay || !LocationUtils.isInSkyblock) return vanilla
        val candy = candyUsed(stack) ?: 0
        return if (candy > 0) "§c$candy" else vanilla
    }

    /** The candy used on a pet; null if it isn't one. */
    private fun candyUsed(stack: ItemStack): Int? {
        val data = stack.get(DataComponents.CUSTOM_DATA) ?: return null
        val name = stack.hoverName
        candyMemo[data]?.let { if (it.name === name) return it.candy }
        val candy = candyUsed(stack, name) ?: return null
        if (candyMemo.size >= 512) candyMemo.clear()
        candyMemo[data] = CandyMemo(name, candy)
        return candy
    }

    private fun candyUsed(stack: ItemStack, name: Component): Int? {
        val info = stack.customData.getString("petInfo").orElse(null) ?: return null
        val key = name.string + info
        candyCache[key]?.let { return it }
        val json = runCatching { JsonParser.parseString(info).asJsonObject }.getOrNull()
        val candy = json?.get("candyUsed")?.asInt
            ?: stack.loreString.firstNotNullOfOrNull { candyLore.find(it)?.groupValues?.get(1)?.toIntOrNull() } ?: 0
        if (candyCache.size >= 512) candyCache.clear()
        return candy.also { candyCache[key] = it }
    }
}
