package com.engineerclient.misc

import com.adm.features.impl.render.ClickGUIModule
import com.engineerclient.EngineerClient
import com.google.gson.JsonParser
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback
import net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import net.fabricmc.loader.api.metadata.ModOrigin
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.time.Duration
import com.adm.clickgui.settings.impl.StringSetting

/**
 * The update checker. It reads the GitHub release you point it at ("Update Repo", owner/repo,
 * under the Click GUI's settings) every 15 minutes and on launch: a release whose tag is not
 * this build's version goes up as an alert with the release link.
 *
 * `/pepsi update` shows the link and whether you have the newest. `/pepsi update install`
 * downloads the release's jar asset and swaps it in when the game closes, checked against the
 * asset's SHA-256 when GitHub provides one. An empty repo turns the checker off.
 */
object UpdateCheck {
    private val updateRepo = StringSetting("Update Repo", "", 96, "GitHub owner/repo the Pepsi releases live in; empty turns the update checker off.", placeholder = "owner/repo")

    class Update(val version: String, val page: String, val jarUrl: String, val sha256: String)

    private val mine by lazy { FabricLoader.getInstance().getModContainer("engineerclient").map { it.metadata.version.friendlyString }.orElse("") }
    private val seenFile by lazy { FabricLoader.getInstance().configDir.resolve("engineerclient").resolve("update-seen.txt") }

    @Volatile private var found: Update? = null
    @Volatile private var toldThisLaunch = false
    @Volatile private var alerted: String? = null

    fun install() {
        ClickGUIModule.registerSetting(updateRepo)
        ClientCommandRegistrationCallback.EVENT.register { dispatcher, _ ->
            for (name in EngineerClient.COMMANDS) dispatcher.register(literal(name).then(literal("update").executes { sendLink(); 1 }
                .then(literal("install").executes { download(); 1 })))
        }
        EngineerClient.HELP += "§f /pepsi update§7 — the newest release's link"
        EngineerClient.HELP += "§f /pepsi update install§7 — downloads it and swaps it in when the game closes"
        Thread.ofVirtual().name("pepsi-update").start {
            val http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(Duration.ofSeconds(10)).build()
            while (true) {
                val repo = repo()
                if (repo.isNotEmpty()) runCatching {
                    val req = HttpRequest.newBuilder(URI.create("https://api.github.com/repos/$repo/releases/latest"))
                        .header("Accept", "application/vnd.github+json")
                        .timeout(Duration.ofSeconds(15)).GET().build()
                    val res = http.send(req, HttpResponse.BodyHandlers.ofString())
                    if (res.statusCode() == 200) readRelease(res.body())?.let { u ->
                        if (u.version != mine) {
                            val isNew = alerted != u.version
                            found = u
                            if (isNew && u.version != seen()) {
                                alerted = u.version
                                EngineerClient.mc.execute { EngineerClient.safely("update alert") { tell(u, "§e") } }
                            }
                        }
                    }
                }
                Thread.sleep(15 * 60_000L)
            }
        }
    }

    private fun repo(): String {
        val raw = updateRepo.value.trim().removePrefix("https://github.com/").trimEnd('/')
        return raw.takeIf { it.split('/').size == 2 && it.none { c -> c == ' ' } } ?: ""
    }

    /** GitHub's latest-release JSON: the tag, the page, and the first .jar asset with its digest. */
    private fun readRelease(body: String): Update? = runCatching {
        val o = JsonParser.parseString(body).asJsonObject
        val tag = o.get("tag_name")?.asString ?: return null
        val page = o.get("html_url")?.asString ?: return null
        var jarUrl = ""
        var sha = ""
        o.getAsJsonArray("assets")?.forEach { a ->
            val asset = a.asJsonObject
            val name = asset.get("name")?.asString ?: ""
            if (name.endsWith(".jar", ignoreCase = true)) {
                jarUrl = asset.get("browser_download_url")?.asString ?: ""
                val digest = asset.get("digest")?.asString ?: ""
                if (digest.startsWith("sha256:")) sha = digest.removePrefix("sha256:")
                return@forEach
            }
        }
        Update(tag.removePrefix("v"), page, jarUrl, sha)
    }.getOrNull()

    private fun tell(u: Update, colour: String) {
        val line = Component.literal("$colour Pepsi ${u.version} is out §7(you have $mine) ").append(link(u))
        EngineerClient.msg(line)
    }

    private fun link(u: Update): Component = Component.literal("§b§n[Open]").withStyle { s ->
        s.withClickEvent(ClickEvent.OpenUrl(URI.create(u.page))).withHoverEvent(HoverEvent.ShowText(Component.literal("§7${u.page}")))
    }

    /** /pepsi update: the newest release's link, and whether you have it. */
    private fun sendLink() {
        val u = found
        val repoName = repo()
        val state = when {
            repoName.isEmpty() -> "§7(off; set \"Update Repo\" in the Click GUI settings)"
            u == null -> "§7(no release found yet)"
            u.version == mine -> "§a(you have the newest, $mine)"
            else -> "§e(${u.version} is out, you have $mine)"
        }
        if (u != null) EngineerClient.msg(Component.literal("§7Pepsi jar: ").append(link(u)).append(Component.literal(" $state")))
        else EngineerClient.msg(Component.literal("§7Pepsi updates: $state"))
    }

    @Volatile private var staged: Path? = null

    /** /pepsi update install: the newest jar, checked against its SHA-256, put in place of this one on exit. */
    private fun download() {
        val u = found
        val current = FabricLoader.getInstance().getModContainer("engineerclient").map { it.origin }.orElse(null)
            ?.takeIf { it.kind == ModOrigin.Kind.PATH }?.paths?.singleOrNull()?.takeIf { it.toString().endsWith(".jar") }
        when {
            repo().isEmpty() -> return EngineerClient.msg("§7The update checker is off; set \"Update Repo\" in the Click GUI settings.")
            current == null || mine.isEmpty() -> return EngineerClient.msg("§7A dev build updates itself.")
            u == null -> return EngineerClient.msg("§7No release found yet; try again in a moment.")
            u.version == mine -> return EngineerClient.msg("§aYou have the newest, $mine.")
            u.jarUrl.isEmpty() -> return EngineerClient.msg("§cThe release has no jar asset; download it by hand from the release page.")
            staged != null -> return EngineerClient.msg("§a${u.version} is ready and goes in when the game closes.")
        }
        val jar = current
        EngineerClient.msg("§7Downloading Pepsi ${u.version}...")
        Thread.ofVirtual().name("pepsi-update-download").start {
            val result = runCatching {
                val http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(Duration.ofSeconds(10)).build()
                val res = http.send(HttpRequest.newBuilder(URI.create(u.jarUrl)).timeout(Duration.ofMinutes(2)).GET().build(), HttpResponse.BodyHandlers.ofByteArray())
                check(res.statusCode() == 200) { "HTTP ${res.statusCode()}" }
                val bytes = res.body()
                if (u.sha256.isNotEmpty()) {
                    val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
                    check(hash == u.sha256) { "checksum does not match" }
                }
                val dir = FabricLoader.getInstance().configDir.resolve("engineerclient")
                Files.createDirectories(dir)
                val file = dir.resolve("update.jar")
                Files.write(file, bytes)
                file
            }
            EngineerClient.mc.execute {
                result.onSuccess { file ->
                    if (staged == null) Runtime.getRuntime().addShutdownHook(Thread({ swap(jar) }, "pepsi-update-swap"))
                    staged = file
                    EngineerClient.msg("§aPepsi ${u.version} downloaded; it goes in when the game closes.")
                }.onFailure { EngineerClient.msg("§cUpdate failed: ${it.message}") }
            }
        }
    }

    private fun swap(current: Path) {
        val file = staged ?: return
        try {
            Files.move(file, current, StandardCopyOption.REPLACE_EXISTING)
        } catch (_: Exception) {
            // Windows keeps the running jar locked until the game has exited: a small process waits for that and moves it.
            if (!System.getProperty("os.name").startsWith("Windows")) return
            val pid = ProcessHandle.current().pid()
            fun q(p: Path) = "'" + p.toString().replace("'", "''") + "'"
            val script = "Wait-Process -Id $pid -ErrorAction SilentlyContinue; Start-Sleep -Milliseconds 500; Move-Item -Force -LiteralPath ${q(file)} -Destination ${q(current)}"
            runCatching { ProcessBuilder("powershell", "-NoProfile", "-WindowStyle", "Hidden", "-Command", script).start() }
        }
    }

    private fun seen(): String? = runCatching { Files.readString(seenFile).trim() }.getOrNull()
    private fun markSeen(v: String) { runCatching { Files.createDirectories(seenFile.parent); Files.writeString(seenFile, v) } }
}
