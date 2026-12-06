package com.adm.features.impl.skyblock

import com.mojang.blaze3d.platform.InputConstants
import com.adm.clickgui.settings.RenderableSetting.Companion.withDependency
import com.adm.clickgui.settings.impl.KeybindSetting
import com.adm.clickgui.settings.impl.StringSetting
import com.adm.features.Module
import com.adm.utils.sendCommand
import com.adm.utils.skyblock.LocationUtils

object CommandKeybinds : Module(
    name = "Command Keybinds",
    description = "Keybinds for common skyblock commands, plus your own commands on any key or mouse button.",
    key = null
) {
    private fun bind(name: String, desc: String, command: String) =
        KeybindSetting(name, InputConstants.UNKNOWN, desc = desc).onPress {
            if (enabled && LocationUtils.isInSkyblock) sendCommand(command)
        }

    private val pets by bind("Pets", "Opens the pets menu.", "pets")
    private val storage by bind("Storage", "Opens the storage menu.", "storage")
    private val armorSets by bind("Armor Wardrobe", "Opens the armor wardrobe menu.", "armor")
    private val equipmentSets by bind("Equip Wardrobe", "Opens the equipment wardrobe menu.", "equipment")
    private val loadouts by bind("Loadouts", "Opens the loadouts menu.", "loadout")
    private val stats by bind("Stats", "Opens the stats menu.", "stats")
    private val dhub by bind("Dungeon Hub", "Warps to the dungeon hub.", "warp dungeon_hub")
    private val potion by bind("Potion Bag", "Open the potion bag.", "potionbag")

    // Your own binds: set the key with the row's button (right-click it, then click any mouse
    // button or press a key), and type the command to run. The leading slash is optional.
    private val custom0cmd by StringSetting("Custom 1 Command", "", 128, desc = "The command Custom 1 runs, with or without the leading slash.", placeholder = "/stats")
    private val custom0 by KeybindSetting("Custom 1", InputConstants.UNKNOWN, desc = "The key or mouse button for Custom 1 Command.").onPress {
        if (enabled && LocationUtils.isInSkyblock && custom0cmd.isNotBlank()) sendCommand(custom0cmd.trim().removePrefix("/"))
    }
    private val custom1cmd by StringSetting("Custom 2 Command", "", 128, desc = "The command Custom 2 runs, with or without the leading slash.", placeholder = "/hub")
    private val custom1 by KeybindSetting("Custom 2", InputConstants.UNKNOWN, desc = "The key or mouse button for Custom 2 Command.").onPress {
        if (enabled && LocationUtils.isInSkyblock && custom1cmd.isNotBlank()) sendCommand(custom1cmd.trim().removePrefix("/"))
    }
    private val custom2cmd by StringSetting("Custom 3 Command", "", 128, desc = "The command Custom 3 runs, with or without the leading slash.", placeholder = "/joininstance catacombs_floor_4")
    private val custom2 by KeybindSetting("Custom 3", InputConstants.UNKNOWN, desc = "The key or mouse button for Custom 3 Command.").onPress {
        if (enabled && LocationUtils.isInSkyblock && custom2cmd.isNotBlank()) sendCommand(custom2cmd.trim().removePrefix("/"))
    }
    private val custom3cmd by StringSetting("Custom 4 Command", "", 128, desc = "The command Custom 4 runs, with or without the leading slash.", placeholder = "/warp dungeon_hub")
    private val custom3 by KeybindSetting("Custom 4", InputConstants.UNKNOWN, desc = "The key or mouse button for Custom 4 Command.").onPress {
        if (enabled && LocationUtils.isInSkyblock && custom3cmd.isNotBlank()) sendCommand(custom3cmd.trim().removePrefix("/"))
    }
}
