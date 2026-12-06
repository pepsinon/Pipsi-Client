package com.adm.features.impl.render

import com.adm.AdmMod.mc
import com.adm.clickgui.settings.impl.SelectorSetting
import com.adm.events.LevelEvent
import com.adm.events.TickEvent
import com.adm.events.core.on
import com.adm.features.Category
import com.adm.features.Module
import net.minecraft.server.packs.repository.PackRepository
import net.minecraft.server.packs.repository.PackSource
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Decides what happens when a server pushes a texture pack.
 *
 * "Apply, Keep Below Yours" (default) lets the pack download and load once, so servers that check
 * for it (Hypixel's "reconfiguring" join, forced-pack servers) see it arrive, and then moves it to
 * the very bottom of the pack selection, so everything the player selected overrides it and the
 * server pack only fills the gaps. "Accept, Don't Apply" answers with ACCEPTED and skips the
 * download; servers that wait for the pack to load will stay on their join screen. "Decline"
 * refuses every pushed pack.
 *
 * Disabled, the client behaves like it normally does.
 */
object ServerPacks : Module(
    name = "Server Packs",
    category = Category.RENDER,
    description = "Handles packs servers push; the pack never ends up applied.",
    key = null,
) {
    enum class Mode(private val label: String) {
        APPLY_BOTTOM("Apply, Keep Below Yours"),
        NEVER_APPLY("Accept, Don't Apply"),
        DECLINE("Decline");
        override fun toString() = label
    }

    private val mode by SelectorSetting(
        "Mode",
        Mode.APPLY_BOTTOM,
        desc = "Apply, Keep Below Yours: the pack loads so joins work, then it is moved to the very bottom of your pack list, so everything you selected overrides it (your pack wins, Hypixel's fills the gaps). Accept, Don't Apply: no download, but servers that wait for the pack hang. Decline: refuse, forced-pack servers can kick.",
    )

    @JvmStatic
    fun accepts(): Boolean = enabled && mode == Mode.NEVER_APPLY

    @JvmStatic
    fun declines(): Boolean = enabled && mode == Mode.DECLINE

    @JvmStatic
    fun handlesPacks(): Boolean = enabled && mode == Mode.APPLY_BOTTOM

    private val pushed: MutableSet<UUID> = ConcurrentHashMap.newKeySet()
    private val wiring: MutableMap<UUID, Int> = ConcurrentHashMap()
    private var tickCounter = 0

    init {
        // If the pack feedback future could not be wired at push time, try again now and then.
        on<TickEvent.End> {
            tickCounter++
            if (tickCounter % 40 != 0) return@on
            for (id in wiring.keys.toList()) {
                val attempt = wiring[id] ?: continue
                if (attempt <= 0 || attempt >= 45) continue
                wiring[id] = attempt + 1
                wire(id)
            }
        }

        on<LevelEvent.Load> {
            pushed.clear()
            wiring.clear()
        }
    }

    /** The push will run through vanilla; remember it and remove the pack once the server saw it applied. */
    @JvmStatic
    fun trackPush(id: UUID) {
        if (!handlesPacks()) return
        if (!pushed.add(id)) return
        wiring[id] = 0
        wire(id)
    }

    private fun wire(id: UUID) {
        val source = mc.downloadedPackSource
        val wired = runCatching {
            source.waitForPackFeedback(id).thenAccept { mc.execute { unload(id) } }
        }
        wiring[id] = if (wired.isSuccess) 0 else (wiring[id] ?: 0) + 1
    }

    private fun unload(id: UUID) {
        pushed.remove(id)
        wiring.remove(id)
        runCatching {
            val repo = mc.resourcePackRepository
            val ids = repo.selectedIds.toList()
            val (mine, server) = ids.partition { serverPack(repo, it) }
            val reordered = mine + server
            if (reordered != ids) {
                // The repository stores the selection bottom-first: the front of the list is the
                // very bottom of the pack screen, overridden by everything after it. Server packs
                // to the front land below every pack the player chose.
                repo.setSelected(reordered)
                mc.reloadResourcePacks()
            }
        }
    }

    private fun serverPack(repo: PackRepository, id: String): Boolean =
        runCatching { repo.getPack(id)?.packSource === PackSource.SERVER }.getOrDefault(false)
}
