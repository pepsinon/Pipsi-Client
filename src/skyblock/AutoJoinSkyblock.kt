package com.engineerclient.skyblock

import com.adm.clickgui.settings.impl.NumberSetting
import com.adm.features.Module
import com.adm.utils.sendCommand
import com.engineerclient.EngineerClient.mc
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents
import net.fabricmc.fabric.api.client.screen.v1.Screens
import net.minecraft.client.gui.components.Button
import net.minecraft.client.gui.screens.ConnectScreen
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.client.multiplayer.ServerData
import net.minecraft.client.multiplayer.ServerList
import net.minecraft.client.multiplayer.resolver.ServerAddress
import net.minecraft.network.Connection
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.contents.TranslatableContents

/**
 * Sends /play skyblock when you join Hypixel, once per server join.
 * Waits about 0.3 seconds (6 ticks) after joining before sending the command.
 */
object AutoJoinSkyblock : Module(
    name = "Auto Join Skyblock",
    description = "Sends /play skyblock when you join Hypixel.",
    key = null,
    toggled = true,
) {
    private val joinDelay by NumberSetting("Join Delay", 0.3, 0.0..5.0, 0.05, desc = "How long after joining Hypixel to send /play skyblock.", unit = "s")

    // Auto join state, per connection.
    private var pendingJoin = false
    /** The connection Auto Join Skyblock last started on: a JOIN on it again is a server switch. */
    private var lastConnection: Connection? = null
    private var ticksUntilJoin = -1

    init {
        ClientPlayConnectionEvents.JOIN.register { handler, _, client ->
            val ip = client.currentServer?.ip?.lowercase().orEmpty()
            // Any new connection drops what the last one left pending: a countdown cut short by a
            // disconnect must not carry on into the next world, Hypixel or not.
            pendingJoin = false
            ticksUntilJoin = -1
            if (!enabled || !ip.contains("hypixel")) return@register
            val connection = handler.connection
            if (connection === lastConnection) {
                // Same connection (server switch/transfer): don't re-trigger
                return@register
            }
            lastConnection = connection
            pendingJoin = true
            ticksUntilJoin = (joinDelay * 20).toInt()
        }

        // Use raw client ticks so the countdown runs even before the world loads.
        ClientTickEvents.END_CLIENT_TICK.register { client ->
            if (!pendingJoin || ticksUntilJoin < 0) return@register
            if (!enabled) { pendingJoin = false; ticksUntilJoin = -1; return@register }
            if (client.player == null || ticksUntilJoin-- > 0) return@register
            pendingJoin = false
            sendCommand("play skyblock")
        }

        // Main menu button: Join Hypixel takes the Realms button's spot.
        ScreenEvents.AFTER_INIT.register { _, screen, _, _ ->
            if (screen !is TitleScreen) return@register
            val widgets = Screens.getWidgets(screen)
            fun key(b: Button) = (b.message.contents as? TranslatableContents)?.key
            val realms = widgets.filterIsInstance<Button>().firstOrNull { key(it) == "menu.online" } ?: return@register
            widgets.remove(realms)
            widgets.add(Button.builder(Component.literal("Join Hypixel")) { joinHypixel(screen) }
                .bounds(realms.x, realms.y, realms.width, realms.height)
                .build())
        }
    }

    /** Connects to mc.hypixel.net from the title screen (main-menu button and P3 Sim's Join Hypixel button). */
    fun joinHypixel(screen: TitleScreen) {
        val list = ServerList(mc).apply { load() }
        val data = list.get("mc.hypixel.net") ?: ServerData("mc.hypixel.net", "mc.hypixel.net", ServerData.Type.OTHER)
        ConnectScreen.startConnecting(screen, mc, ServerAddress.parseString("mc.hypixel.net:25565"), data, true, null)
    }
}
