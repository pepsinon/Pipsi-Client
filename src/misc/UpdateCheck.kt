package com.engineerclient.misc

import com.adm.clickgui.settings.impl.ActionSetting
import com.adm.clickgui.settings.impl.StringSetting
import com.adm.features.impl.render.ClickGUIModule
import com.engineerclient.EngineerClient
import com.google.gson.JsonParser
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback
import net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal
import net.fabricmc.loader.api.FabricLoader
import net.fabricmc.loader.api.metadata.ModOrigin
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.time.Duration

/**
 * The update checker. It reads the newest GitHub release ("Update Repo", owner/repo, under the
 * Click GUI's settings) every 15 minutes and on launch, and compares the released version with this
 * build's own version. A newer release goes up as an alert with its link.
 *
 * The release workflow writes a small `version.json` asset into every release, so the checker does
 * not have to guess from the tag: `{"version":"2026.12.6+abc1234", ...}`. Releases that predate that
 * asset fall back to the tag (`v2026.12.6+abc1234`).
 *
 * `/pepsi update` checks again and shows the link. `/pepsi update install` downloads the release's
 * jar asset and swaps it in when the game closes, checked against the asset's SHA-256 when GitHub
 * provides one. An empty repo turns the checker off.
 */
object UpdateCheck {
    const val DEFAULT_REPO = "Stonbeq/Pipsi-Client"

    private val updateRepo = StringSetting(
        "Update Repo", DEFAULT_REPO, 96,
        "GitHub owner/repo the Pepsi releases live in; empty turns the update checker off.",
        placeholder = "owner/repo",
    )
    private val checkNow = ActionSetting(
        "Check for updates",
        "Checks GitHub now and prints the newest Pepsi release in chat.",
    ) { sendLink() }

    class Update(
        val version: String,
        val page: String,
        val jarUrl: String,
        val sha256: String,
        val notes: String = "",
    )

    /** This build's version, as fabric.mod.json reports it (the workflow sets "2026.12.6+abc1234"). */
    private val mine by lazy {
        FabricLoader.getInstance().getModContainer("engineerclient")
            .map { it.metadata.version.friendlyString }.orElse("")
    }
    private val seenFile by lazy { FabricLoader.getInstance().configDir.resolve("engineerclient").resolve("update-seen.txt") }
    private val http by lazy {
        HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(10)).build()
    }

    @Volatile private var found: Update? = null
    @Volatile private var alerted: String? = null

    fun install() {
        ClickGUIModule.registerSetting(updateRepo)
        ClickGUIModule.registerSetting(checkNow)
        ClientCommandRegistrationCallback.EVENT.register { dispatcher, _ ->
            for (name in EngineerClient.COMMANDS) dispatcher.register(
                literal(name).then(
                    literal("update").executes { sendLink(); 1 }
                        .then(literal("install").executes { download(); 1 }),
                ),
            )
        }
        EngineerClient.HELP += "§f /pepsi update§7 — checks for and links the newest Pepsi release"
        EngineerClient.HELP += "§f /pepsi update install§7 — downloads it and swaps it in when the game closes"
        Thread.ofVirtual().name("pepsi-update").start {
            while (true) {
                fetchLatest()?.let { u -> if (isUpdate(mine, u.version)) announce(u) }
                Thread.sleep(15 * 60_000L)
            }
        }
    }

    private fun repo(): String {
        val raw = updateRepo.value.trim()
            .removePrefix("https://github.com/")
            .removePrefix("http://github.com/")
            .trimEnd('/')
            .removeSuffix(".git")
        return raw.takeIf { it.split('/').size == 2 && it.none(Char::isWhitespace) } ?: ""
    }

    /** The newest release, read fresh from GitHub. Null when the checker is off or the request fails. */
    private fun fetchLatest(): Update? {
        val repo = repo()
        if (repo.isEmpty()) return null
        return runCatching {
            val req = HttpRequest.newBuilder(URI.create("https://api.github.com/repos/$repo/releases/latest"))
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "PepsiClient")
                .timeout(Duration.ofSeconds(15)).GET().build()
            val res = http.send(req, HttpResponse.BodyHandlers.ofString())
            if (res.statusCode() != 200) return null

            val o = JsonParser.parseString(res.body()).asJsonObject
            val page = o.get("html_url")?.asString ?: return null
            val tag = o.get("tag_name")?.asString ?: return null
            val notes = shortNotes(o.get("body")?.asString ?: "")
            var version = normalize(tag)
            var jarUrl = ""
            var sha = ""
            var versionUrl = ""
            o.getAsJsonArray("assets")?.forEach { a ->
                val asset = a.asJsonObject
                val name = asset.get("name")?.asString ?: ""
                val url = asset.get("browser_download_url")?.asString ?: ""
                when {
                    name.equals("version.json", ignoreCase = true) -> versionUrl = url
                    name.endsWith(".jar", ignoreCase = true) && jarUrl.isEmpty() -> {
                        jarUrl = url
                        val digest = asset.get("digest")?.asString ?: ""
                        if (digest.startsWith("sha256:")) sha = digest.removePrefix("sha256:")
                    }
                }
            }
            if (versionUrl.isNotEmpty()) {
                readVersionJson(versionUrl)?.let { version = it }
            }
            Update(version, page, jarUrl, sha, notes).also { found = it }
        }.getOrNull()
    }

    private fun readVersionJson(url: String): String? = runCatching {
        val req = HttpRequest.newBuilder(URI.create(url))
            .header("User-Agent", "PepsiClient")
            .timeout(Duration.ofSeconds(15)).GET().build()
        val res = http.send(req, HttpResponse.BodyHandlers.ofString())
        if (res.statusCode() != 200) return null
        parseVersionJson(res.body())
    }.getOrNull()

    /** Tell the player once per released version; a newer release alerts again. */
    private fun announce(u: Update) {
        if (u.version == seen()) return
        if (alerted == u.version) return
        alerted = u.version
        markSeen(u.version)
        EngineerClient.mc.execute { EngineerClient.safely("update alert") { tell(u) } }
    }

    private fun tell(u: Update) {
        EngineerClient.msg(
            Component.literal("§e Pepsi ${u.version} is out §7(you have $mine) ").append(link(u)),
        )
    }

    private fun link(u: Update): Component = Component.literal("§b§n[Open]").withStyle { s ->
        val hover = if (u.notes.isEmpty()) u.page else "§7${u.notes}\n§8${u.page}"
        s.withClickEvent(ClickEvent.OpenUrl(URI.create(u.page)))
            .withHoverEvent(HoverEvent.ShowText(Component.literal(hover)))
    }

    /** /pepsi update: check right now and report the newest release. */
    private fun sendLink() {
        val repoName = repo()
        if (repoName.isEmpty()) {
            return EngineerClient.msg("§7The update checker is off; set \"Update Repo\" in the Click GUI settings.")
        }
        EngineerClient.msg("§7Checking $repoName for a new Pepsi release...")
        Thread.ofVirtual().name("pepsi-update-check").start {
            val u = fetchLatest()
            EngineerClient.mc.execute {
                if (u == null) {
                    EngineerClient.msg("§7No release found yet; check \"Update Repo\" or try again in a moment.")
                } else {
                    report(u)
                }
            }
        }
    }

    private fun report(u: Update) {
        val state = when {
            mine.isEmpty() -> "§7(this build has no version)"
            isUpdate(mine, u.version) -> "§e(${u.version} is out, you have $mine)"
            else -> "§a(you have the newest, $mine)"
        }
        EngineerClient.msg(Component.literal("§7Pepsi ${u.version}: ").append(link(u)).append(Component.literal(" $state")))
        if (u.notes.isNotEmpty()) EngineerClient.msg("§8${u.notes}")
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
            u == null -> return EngineerClient.msg("§7No release found yet; run /pepsi update first.")
            !isUpdate(mine, u.version) -> return EngineerClient.msg("§aYou have the newest, $mine.")
            u.jarUrl.isEmpty() -> return EngineerClient.msg("§cThe release has no jar asset; download it by hand from the release page.")
            staged != null -> return EngineerClient.msg("§a${u.version} is ready and goes in when the game closes.")
        }
        val jar = current
        EngineerClient.msg("§7Downloading Pepsi ${u.version}...")
        Thread.ofVirtual().name("pepsi-update-download").start {
            val result = runCatching {
                val res = http.send(
                    HttpRequest.newBuilder(URI.create(u.jarUrl)).timeout(Duration.ofMinutes(2)).GET().build(),
                    HttpResponse.BodyHandlers.ofByteArray(),
                )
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
    private fun markSeen(v: String) {
        runCatching { Files.createDirectories(seenFile.parent); Files.writeString(seenFile, v) }
    }

    // ---- Version reading (pure, so it tests without the game) -----------------------------------

    /** "v2026.12.6+abc1234" -> "2026.12.6+abc1234"; trims and strips a leading v/V. */
    internal fun normalize(version: String): String =
        version.trim().removePrefix("v").removePrefix("V")

    internal fun parseVersionJson(body: String): String? = runCatching {
        JsonParser.parseString(body).asJsonObject.get("version")?.asString?.trim()?.takeIf { it.isNotEmpty() }
    }.getOrNull()

    /** One short, chat-sized line from a release's markdown notes. */
    internal fun shortNotes(body: String, max: Int = 160): String {
        if (body.isBlank()) return ""
        val link = Regex("\\[([^\\]]+)]\\([^)]*\\)")
        val cleaned = body.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { line -> link.replace(line) { it.groupValues[1] } }
            .map { it.replace(Regex("[#*_`>]+"), "").trim() }
            .filter { it.isNotEmpty() && !it.startsWith("---") }
            .joinToString(" · ")
        return if (cleaned.length <= max) cleaned else cleaned.take(max - 1).trimEnd() + "…"
    }

    /**
     * Compares two Pepsi versions numerically. Negative means [b] is newer.
     * The numeric core ("2026.12.6") decides first; when it is the same, a different build suffix
     * ("+abc1234") counts as a newer release, because [b] is the latest release on GitHub.
     */
    internal fun compare(a: String, b: String): Int {
        val na = normalize(a)
        val nb = normalize(b)
        if (na == nb) return 0
        val ba = na.substringBefore('+').substringBefore('-')
        val bb = nb.substringBefore('+').substringBefore('-')
        val pa = ba.split('.', '_', '-')
        val pb = bb.split('.', '_', '-')
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val x = pa.getOrNull(i)?.takeWhile(Char::isDigit)?.toIntOrNull() ?: 0
            val y = pb.getOrNull(i)?.takeWhile(Char::isDigit)?.toIntOrNull() ?: 0
            if (x != y) return x.compareTo(y)
        }
        val metaA = na.substringAfter('+', "")
        val metaB = nb.substringAfter('+', "")
        return when {
            !na.contains('+') && !nb.contains('+') -> 0
            metaA == metaB -> 0
            else -> -1
        }
    }

    internal fun isUpdate(mine: String, latest: String): Boolean =
        mine.isNotBlank() && latest.isNotBlank() && compare(mine, latest) < 0
}
