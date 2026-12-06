package com.engineerclient.skyblock

import com.adm.AdmMod.mc
import com.adm.events.LevelEvent
import com.adm.events.SetSlotEvent
import com.adm.events.ScreenEvent
import com.adm.events.core.on
import com.adm.features.Module
import com.engineerclient.EngineerClient
import com.engineerclient.mixin.HoveredSlotAccessor
import com.engineerclient.terminals.ContainerContentsEvent
import com.adm.clickgui.settings.impl.BooleanSetting
import com.adm.utils.loreString
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.world.inventory.AbstractContainerMenu
import net.minecraft.world.item.ItemStack

/**
 * The experimentation table solvers, over the round windows themselves. Each minigame's chest
 * is named after it, so detection follows the title:
 *
 *  - Chronomatron (music): colored glasses appear one by one; green is the first one still
 *    standing, yellow the next; advancing follows the glasses you clear.
 *  - Ultrasequencer (sequence): green on the lowest number still standing, yellow on the next.
 *  - Superpair (pairs): everything you opened before stays highlighted on its slot; once both
 *    halves of a pair stand revealed, both go green.
 *
 * A dump of every grid state also goes to the session log (EXPTABLE lines).
 */
object ExperimentSolver : Module(
    name = "Experiment Solver",
    description = "The experimentation table's solvers: memory, sequence and pairs.",
    key = null,
    toggled = true,
) {
    enum class Game { CHRONO, ULTRA, PAIRS }

    private val chrono by BooleanSetting("Chronomatron (Music)", true, desc = "Green: the glass to click now. Yellow: the one after it.")
    private val ultra by BooleanSetting("Ultrasequencer (Sequence)", true, desc = "Green: the number to click now. Yellow: the one after it.")
    private val pairs by BooleanSetting("Superpair (Pairs)", true, desc = "Highlights every slot you have opened before; green once both of a pair are known.")

    private val GREEN = 0xE03FBF5B.toInt()
    private val YELLOW = 0xE0F2C94C.toInt()

    /** The minigame grid: the middle three rows, seven columns each. */
    private val GRID: List<Int> = buildList {
        for (row in 1..3) for (col in 1..7) add(row * 9 + col)
    }

    private var game: Game? = null
    private var lastTitle = ""

    // Chronomatron: standing clocks (slots) in the order they appeared, and which is next.
    private val chronoOrder = mutableListOf<Int>()
    private var chronoIndex = 0
    private var clocksChangedAt = 0L

    // Ultrasequencer: number -> slot, of the numbers currently visible.
    private var numbers: Map<Int, Int> = emptyMap()

    // Superpair: item name -> every slot it has been revealed on.
    private val pairMemory = LinkedHashMap<String, MutableSet<Int>>()

    init {
        on<ContainerContentsEvent> { onMenu(menu) }
        on<SetSlotEvent> { onMenu(menu) }
        on<LevelEvent.Load> { resetAll() }

        ScreenEvents.BEFORE_INIT.register { _, screen, _, _ ->
            ScreenEvents.afterForeground(screen).register { s, g, _, _, _ -> drawScreen(s, g) }
        }

        on<ScreenEvent.MouseClick> {
            val m = screen as? AbstractContainerScreen<*> ?: return@on
            val hovered = (m as HoveredSlotAccessor).ecHoveredSlot() ?: return@on
            if (game != Game.CHRONO || hovered.index < 0) return@on
            if (chronoIndex in chronoOrder.indices && chronoOrder[chronoIndex] == hovered.index) chronoIndex++
        }
    }

    private fun title(): String = mc.gui.screen()?.title?.string ?: ""

    private fun gameOf(title: String): Game? = when {
        title.startsWith("Chronomatron", ignoreCase = true) -> Game.CHRONO
        title.startsWith("Ultrasequencer", ignoreCase = true) -> Game.ULTRA
        title.startsWith("Superpairs", ignoreCase = true) -> Game.PAIRS
        else -> null
    }

    /** A title change resets everything: a new window (or a new round) starts clean. */
    private fun onTitle(t: String) {
        if (t == lastTitle) return
        lastTitle = t
        chronoOrder.clear()
        chronoIndex = 0
        clocksChangedAt = 0L
        numbers = emptyMap()
        pairMemory.clear()
    }

    private fun onMenu(m: AbstractContainerMenu) {
        val t = title()
        onTitle(t)
        game = gameOf(t) ?: return
        readGrid(m)
        scan(m)
    }

    private fun readGrid(m: AbstractContainerMenu) {
        val numbers = HashMap<Int, Int>()
        val standingSlots = ArrayList<Int>()
        val names = HashMap<String, Int>()
        for (i in GRID) {
            val stack = m.slots.getOrNull(i)?.item ?: continue
            if (stack.isEmpty) continue
            val id = idOf(stack)
            val name = stack.hoverName.string
            name.toIntOrNull()?.let { numbers[it] = i }
            if (game === Game.CHRONO && id.contains("stained_glass") && !id.contains("pane")) standingSlots.add(i)
            // Real revealed pair items: colored blocks with a name; panes, timers and heads are furniture.
            val isPairItem = name.isNotBlank() && (id.contains("glass") || id.contains("terracotta") || id.contains("wool") || id.contains("concrete")) && !id.contains("pane")
            if (game === Game.PAIRS && isPairItem) {
                names[name] = (names[name] ?: 0) + 1
                pairMemory.getOrPut(name) { mutableSetOf() }.add(i)
            }
        }
        this.numbers = numbers

        if (game === Game.CHRONO) {
            // The order the glasses are still standing in, keeping the order they first appeared in.
            val seen = linkedSetOf<Int>()
            for (i in chronoOrder) if (i in standingSlots) seen.add(i)
            for (i in standingSlots) seen.add(i)
            val grew = seen.size > chronoOrder.size && chronoIndex == chronoOrder.size
            chronoOrder.clear()
            chronoOrder.addAll(seen)
            if (grew) chronoIndex = 0
            // A clicked (cleared) head moves the pointer on by itself.
            while (chronoIndex < chronoOrder.size && m.slots[chronoOrder[chronoIndex]].item.isEmpty) chronoIndex++
        }
    }

    private fun resetAll() {
        game = null
        lastTitle = ""
        chronoOrder.clear()
        chronoIndex = 0
        numbers = emptyMap()
        pairMemory.clear()
        dumpedFor = null
    }

    /** The on-top draw; runs on the render thread and re-reads the grid so highlights stay fresh. */
    private fun drawScreen(screen: Screen, g: GuiGraphicsExtractor) {
        if (!enabled) return
        val m = (screen as? AbstractContainerScreen<*>)?.menu ?: return
        onMenu(m)
        draw(g, m)
    }

    private fun draw(g: GuiGraphicsExtractor, m: AbstractContainerMenu) {
        when (game) {
            Game.ULTRA -> if (ultra) {
                val ordered = numbers.keys.sorted()
                at(g, m, numbers[ordered.getOrNull(0)] ?: -1, GREEN)
                at(g, m, numbers[ordered.getOrNull(1)] ?: -1, YELLOW)
            }
            Game.CHRONO -> if (chrono && System.currentTimeMillis() - clocksChangedAt > 700) {
                at(g, m, chronoOrder.getOrNull(chronoIndex) ?: -1, GREEN)
                at(g, m, chronoOrder.getOrNull(chronoIndex + 1) ?: -1, YELLOW)
            }
            Game.PAIRS -> if (pairs) {
                for ((name, slots) in pairMemory) {
                    val shown = slots.count { s ->
                        m.slots.getOrNull(s)?.item?.let { !it.isEmpty && it.hoverName.string == name } == true
                    }
                    val color = if (shown >= 2) GREEN else YELLOW
                    for (i in slots) {
                        val stack = m.slots.getOrNull(i)?.item ?: continue
                        if (!stack.isEmpty && stack.hoverName.string == name) at(g, m, i, color)
                    }
                }
            }
            null -> {}
        }
    }

    /** A thin outline around a slot; -1 skips. */
    private fun at(g: GuiGraphicsExtractor, m: AbstractContainerMenu, index: Int, color: Int) {
        if (index < 0 || index !in m.slots.indices) return
        val slot = m.slots[index]
        if (slot.item.isEmpty) return
        val x = slot.x
        val y = slot.y
        g.fill(x - 1, y - 1, x + 17, y, color)
        g.fill(x - 1, y + 16, x + 17, y + 17, color)
        g.fill(x - 1, y, x, y + 16, color)
        g.fill(x + 16, y, x + 17, y + 16, color)
    }

    // ----------------------------------------------------------------------------------------
    // Data capture: one full slot dump in the session log per grid state, so the exact
    // Hypixel formats (names, lore, counts) are on record while you play.
    // ----------------------------------------------------------------------------------------

    @Volatile private var dumpedFor: String? = null

    private fun scan(m: AbstractContainerMenu) {
        val id = dumpedStamp(m)
        if (dumpedFor == id) return
        dumpedFor = id
        dump(m)
    }

    private fun dump(m: AbstractContainerMenu) {
        runCatching {
            EngineerClient.logger.info("EXPTABLE dump start; screen=${title()}")
            for (i in m.slots.indices) {
                val stack = m.slots[i].item
                val id = idOf(stack)
                val name = stack.hoverName.string
                val counts = if (stack.count <= 1) "" else " x${stack.count}"
                val inGrid = i in GRID
                if (stack.isEmpty && !inGrid) continue
                EngineerClient.logger.info("EXPTABLE slot=$i id=$id$counts name=$name")
                if (inGrid) for (line in stack.loreString) EngineerClient.logger.info("EXPTABLE   | $line")
            }
            EngineerClient.logger.info("EXPTABLE dump end")
        }
    }

    private fun idOf(stack: ItemStack): String = BuiltInRegistries.ITEM.getKey(stack.item).toString()

    private fun dumpedStamp(m: AbstractContainerMenu): String {
        val sb = StringBuilder(80)
        sb.append(title())
        sb.append(':')
        for (i in GRID) {
            val stack = m.slots.getOrNull(i)?.item ?: continue
            if (stack.isEmpty) { sb.append('~'); continue }
            sb.append(idOf(stack)).append(stack.count).append(',')
            sb.append(stack.hoverName.string).append(';')
        }
        return sb.toString()
    }
}
