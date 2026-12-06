package com.engineerclient.skyblock

import com.adm.clickgui.settings.impl.NumberSetting
import com.adm.events.core.onReceive
import com.adm.features.Module
import com.adm.utils.sendCommand
import com.adm.utils.skyblock.LocationUtils
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.minecraft.client.gui.screens.ConnectScreen
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.multiplayer.ServerData
import net.minecraft.client.multiplayer.resolver.ServerAddress
import net.minecraft.network.Connection
import net.minecraft.network.protocol.game.ClientboundRespawnPacket
import net.minecraft.network.protocol.game.ServerboundChatCommandPacket

/**
 * Sends /skyblock when you land on Hypixel, and again until the Skyblock scoreboard shows. A retry
 * sent while the transfer is under way gets "Please don't spam the command!", so they are far apart.
 *
 * Hypixel moves you to Skyblock through the configuration phase (its resource pack comes then),
 * which fires JOIN again on the same connection: that is the transfer, not a new connection, so it
 * only waits for it. A server switch after a /skyblock is the transfer too: lobby to Skyblock is the
 * same dimension, so no new world comes, but the respawn packet does.
 */
object AutoJoinSkyblock : Module(
    name = "Auto Join Skyblock",
    description = "Sends /skyblock when you join Hypixel and retries until you're on Skyblock.",
    key = null,
    toggled = true,
) {
    private val skyblockDelay by NumberSetting("Skyblock Join Delay", 0.2, 0.0..3.0, 0.05, desc = "How long after landing on Hypixel the first /skyblock goes out.", unit = "s")

    private const val HYPIXEL_ADDRESS = "hypixel.net"
    private const val RETRY_TICKS = 60      // after the first, every 3s until we are on Skyblock
    private const val TRANSFER_TICKS = 60   // a server switch mid-way means the transfer is happening: give it 3s
    private const val MAX_ATTEMPTS = 5

    // Auto join state, per connection.
    private var pendingSkyblockJoin = false
    /** The connection Auto Join Skyblock last started on: a JOIN on it again is a server switch. */
    private var skyblockConnection: Connection? = null
    private var ticksUntilSkyblock = -1
    private var attempts = 0

    /** The title screen's Join Hypixel button: connects to Hypixel (Auto Join Skyblock then takes it to Skyblock). */
    fun joinHypixel(screen: Screen) = connect(screen)

    private fun connect(screen: Screen) {
        ConnectScreen.startConnecting(
            screen,
            mc,
            ServerAddress.parseString(HYPIXEL_ADDRESS),
            ServerData("Hypixel", HYPIXEL_ADDRESS, ServerData.Type.OTHER),
            false,
            // null, not an empty TransferState: ConnectScreen$1.run() checks this for null to
            // decide whether to tell the server "this is a transfer" (initiateServerboundPlay-
            // Connection's transferConnection flag). A non-null value here - even an "empty"
            // one - declares an illegitimate transfer with nothing having actually transferred
            // us, which is exactly the "you cannot transfer to this server" rejection.
            null,
        )
    }

    init {
        ClientPlayConnectionEvents.JOIN.register { handler, _, client ->
            val ip = client.currentServer?.ip?.lowercase().orEmpty()
            val wasPending = pendingSkyblockJoin
            val countdown = ticksUntilSkyblock
            // Any new connection drops what the last one left pending: a countdown cut short by a
            // disconnect must not carry on into the next world, Hypixel or not.
            pendingSkyblockJoin = false
            ticksUntilSkyblock = -1
            if (!enabled || !ip.contains("hypixel")) return@register
            val connection = handler.connection
            if (connection === skyblockConnection) {
                if (wasPending) {
                    pendingSkyblockJoin = true
                    ticksUntilSkyblock = if (attempts > 0) TRANSFER_TICKS else countdown
                }
                return@register
            }
            skyblockConnection = connection
            pendingSkyblockJoin = true
            attempts = 0
            ticksUntilSkyblock = (skyblockDelay * 20).toInt()
            // No delay: now, not on the first tick, which waits behind the lobby's first frame. As a packet:
            // Fabric's client commands aren't set up yet this early and would swallow it.
            if (ticksUntilSkyblock == 0) {
                attempts = 1
                handler.send(ServerboundChatCommandPacket("skyblock"))
                ticksUntilSkyblock = RETRY_TICKS
            }
        }

        onReceive<ClientboundRespawnPacket> {
            if (!enabled || !pendingSkyblockJoin || attempts == 0) return@onReceive
            ticksUntilSkyblock = TRANSFER_TICKS
        }

        // The lobby can ignore a command sent before it is ready, so /skyblock goes out [skyblockDelay]
        // after landing and then every 3 seconds until ADM sees the Skyblock scoreboard. On raw client
        // ticks: ADM's TickEvent.End only fires with a world loaded. Raw ticks also run with the module
        // off, so turning it off mid-countdown ends the countdown here.
        ClientTickEvents.END_CLIENT_TICK.register { client ->
            if (!pendingSkyblockJoin || ticksUntilSkyblock < 0) return@register
            if (!enabled || LocationUtils.isInSkyblock || attempts >= MAX_ATTEMPTS) { pendingSkyblockJoin = false; ticksUntilSkyblock = -1; return@register }
            if (client.player == null || ticksUntilSkyblock-- > 0) return@register
            attempts++
            sendCommand("skyblock")
            ticksUntilSkyblock = RETRY_TICKS
        }
    }
}
