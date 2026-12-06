package com.adm.features.impl.dungeon

import com.mojang.blaze3d.platform.InputConstants
import com.adm.clickgui.settings.impl.KeybindSetting
import com.adm.clickgui.settings.impl.KeybindSetting.Companion.isDown
import com.adm.events.InputEvent
import com.adm.events.TickEvent
import com.adm.events.core.on
import com.adm.features.Module
import com.adm.utils.skyblock.dungeon.DungeonUtils.inDungeons
import com.engineerclient.p3sim.P3Sim

/**
 * Rebinds the dungeon class abilities. Hypixel casts them from the drop key: plain Q is the ultimate
 * (Archer: Rapid Fire) and Ctrl+Q the regular ability (Archer: Explosive Shot). A bound key sends the
 * same drop the game does, so the server casts instead of dropping, and only in a dungeon or the P3
 * Sim: everywhere else the key keeps its vanilla meaning and can never throw an item away.
 *
 * The keys are read on the client tick as well as from [InputEvent]: the event only fires for keys
 * that vanilla already maps (Q does, an arbitrary letter may not), so the tick is what makes a
 * custom key work. The event still cancels vanilla's own drop, so a press casts once, not twice.
 * Ctrl+Q is left to vanilla unless the ability is bound to another key: that is the regular ability.
 */
object ClassAbilities : Module(
    name = "Class Abilities",
    description = "Rebind the dungeon class abilities: Q (ultimate) and Ctrl+Q (regular).",
    key = null,
    toggled = true,
) {
    private val abilityKey by KeybindSetting("Ability Key", InputConstants.UNKNOWN, "Your regular class ability. Ctrl+Q in Hypixel; left unbound it keeps working.")
    private val ultimateKey by KeybindSetting("Ultimate Key", InputConstants.KEY_Q, "Your class ultimate. Q in Hypixel.")

    // Whether each key was down last tick, so holding one casts once.
    private var abilityWasDown = false
    private var ultimateWasDown = false

    init {
        // Q is a vanilla mapping. Cancel its click so vanilla doesn't also drop; the tick below
        // sends exactly one drop for the press.
        on<InputEvent> {
            if (!active()) return@on
            val ctrl = mc.hasControlDown()
            val manages = when {
                key == abilityKey && abilityKey != InputConstants.UNKNOWN -> true
                key == ultimateKey && ultimateKey != InputConstants.UNKNOWN && !ctrl -> true
                else -> false
            }
            if (manages) cancel()
        }

        // Also covers keys vanilla has no mapping for, which [InputEvent] never sees.
        on<TickEvent.End> {
            if (!active()) {
                abilityWasDown = false
                ultimateWasDown = false
                return@on
            }
            val player = mc.player ?: return@on
            val abilityDown = abilityKey != InputConstants.UNKNOWN && abilityKey.isDown()
            val ultimateDown = ultimateKey != InputConstants.UNKNOWN && ultimateKey.isDown()
            // Ability first: if both are put on one key, the ability is the one used in a fight.
            if (abilityDown && !abilityWasDown) {
                press(player, fullStack = true)
            } else if (ultimateDown && !ultimateWasDown && !abilityDown && !mc.hasControlDown()) {
                // Ctrl+Q is the regular ability, handled by vanilla when the ability is unbound.
                press(player, fullStack = false)
            }
            abilityWasDown = abilityDown
            ultimateWasDown = ultimateDown
        }
    }

    /** The keys only do anything in a dungeon (or the sim), with the game focused and no screen open. */
    private fun active(): Boolean = mc.gui.screen() == null && mc.player != null && (inDungeons || P3Sim.inSim)

    /** false = ultimate (plain drop), true = regular ability (full-stack drop), as Hypixel reads them. */
    private fun press(player: net.minecraft.client.player.LocalPlayer, fullStack: Boolean) {
        mc.gameMode?.dropItem(player, fullStack)
    }
}
