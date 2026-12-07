package com.engineerclient.misc

import com.adm.clickgui.settings.impl.ActionSetting
import com.adm.clickgui.settings.impl.StringSetting
import com.adm.features.Category
import com.adm.features.Module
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
import java.time.Instant

/**
 * Auto Update: one Click GUI module that checks pepsinon/Pipsi-Client's GitHub releases, tells you
 * when a newer build is out with a clickable [Download], downloads the jar to the mods folder as
 * `.tmp`, and swaps it in for the running jar when the game closes. On any failure the old jar is
 * left untouched and the failure is reported in chat.
 */
object AutoUpdate : Module(
    name = "Auto Update",
    category = Category.custom("Pepsi", 860, 10),
    description = "Checks Pepsi-Client's GitHub releases and downloads new versions.",
    key = null,
    toggled = true,
) {
    const val DEFAULT_REPO = "pepsinon/Pipsi-Client"

    private val updateRepo by StringSetting(
        "Update Repo", DEFAULT_REPO, 96,
        "GitHub owner/repo the Pepsi releases live in; empty turns the update checker off.",
        placeholder = "owner/repo",
    )
    private val checkNow by ActionSetting(
        "Check for updates",
        "Checks GitHub now and prints the newest Pepsi release in chat.",
    ) { sendLink() }

    class Update(
        val version: String,
        val page: String,
        val jarUrl: String,
        val sha256: String,
        val notes: String = "",
        val published: Instant? = null,
    )

    /** This build's version, as fabric.mod.json reports it (the workflow sets "2026.12.6+abc1234"). */
    private val mine by lazy {
        FabricLoader.getInstance().getModContainer("engineerclient")
            .map { it.metadata.version.friendlyString }.orElse("")
    }
    private val http by lazy {
        HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(10)).build()
    }

    @Volatile private var found: Update? = null
    @Volatile private var alerted: String? = null

    /** Quick re-checks near launch, so a release published while the game opens is caught at once. */
    private val quickChecks = longArrayOf(30_000L, 90_000L, 180_000L)
    private const val LOOP_MS = 15 * 60_000L
    private val checkLock = Any()
    @Volatile private var lastCheckAt = 0L

    /** The staged download waiting to be swapped in on exit: mods/<mod>.jar.tmp. */
    @Volatile private var staged: Path? = null

    init {
        EngineerClient.HELP += "§f /pepsi autoupdate§7 — checks for and links the newest Pepsi release"
        EngineerClient.HELP += "§f /pepsi autoupdate download§7 — downloads it and swaps it in when the game closes"
        ClientCommandRegistrationCallback.EVENT.register { dispatcher, _ ->
            for (name in EngineerClient.COMMANDS) dispatcher.register(
                literal(name).then(
                    literal("autoupdate").executes { sendLink(); 1 }
                        .then(literal("download").executes { download(); 1 }),
                ),
            )
        }
        // Periodic background checks (respects [enabled]); quick checks at launch.
        Thread.ofVirtual().name("pepsi-autoupdate").start {
            checkOnce()
            for (delay in quickChecks) {
                Thread.sleep(delay)
                if (!enabled) return@start
                checkOnce()
            }
            while (true) {
                Thread.sleep(LOOP_MS)
                if (!enabled) continue
                checkOnce()
            }
        }
    }

    /** Fetches and announces at most once per 20 seconds, so bursts of triggers do not hammer GitHub. */
    private fun checkOnce() {
        val now = System.currentTimeMillis()
        synchronized(checkLock) {
            if (now - lastCheckAt < 20_000L) return
            lastCheckAt = now
        }
        fetchLatest()?.let { u -> if (isUpdate(mine, u.version)) announce(u) }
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
            val published = o.get("published_at")?.asString
                ?.let { runCatching { Instant.parse(it) }.getOrNull() }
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
            Update(version, page, jarUrl, sha, notes, published).also { found = it }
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

    /** Tell the player once per released version with a clickable [Download]. */
    private fun announce(u: Update) {
        if (u.version == seen()) return
        if (alerted == u.version) return
        alerted = u.version
        markSeen(u.version)
        EngineerClient.mc.schedule { EngineerClient.safely("update alert") { tell(u) } }
    }

    private fun tell(u: Update) {
        val whenText = ago(u.published)
        val line = buildString {
            append("§eNew Pepsi update §f$u.version§e available")
            if (whenText.isNotEmpty()) append(" §7(released $whenText)")
        }
        EngineerClient.msg(Component.literal(line).append(downloadLink(u)))
    }

    /** Clickable [Download] that runs /pepsi autoupdate download. */
    private fun downloadLink(u: Update): Component = Component.literal(" §b§n[Download]").withStyle { s ->
        val hover = buildString {
            append("§7Version §f").append(u.version)
            if (u.notes.isNotEmpty()) append("\n§7").append(u.notes)
            append("\n§8").append(u.page)
        }
        s.withClickEvent(ClickEvent(ClickEvent.Action.RUN_COMMAND, "/pepsi autoupdate download"))
            .withHoverEvent(HoverEvent.ShowText(Component.literal(hover)))
    }

    /** /pepsi autoupdate: check right now and report the newest release. */
    private fun sendLink() {
        val repoName = repo()
        if (repoName.isEmpty()) {
            return EngineerClient.msg("§7The update checker is off; set \"Update Repo\" in the Click GUI settings.")
        }
        EngineerClient.msg("§7Checking $repoName for a new Pepsi release...")
        Thread.ofVirtual().name("pepsi-autoupdate-check").start {
            val u = fetchLatest()
            EngineerClient.mc.schedule {
                if (u == null) {
                    EngineerClient.msg("§7No release found yet; check \"Update Repo\" or try again in a moment.")
                } else {
                    report(u)
                }
            }
        }
    }

    private fun report(u: Update) {
        val whenText = ago(u.published)
        val state = when {
            mine.isEmpty() -> "§7(this build has no version)"
            isUpdate(mine, u.version) -> "§e(a newer build is available)"
            else -> "§a(you have the newest)"
        }
        val time = if (whenText.isEmpty()) "" else " §7($whenText)"
        EngineerClient.msg(
            Component.literal("§7Latest Pepsi release$time ").append(downloadLink(u))
                .append(Component.literal(" $state")),
        )
        if (u.notes.isNotEmpty()) EngineerClient.msg("§8${u.notes}")
    }

    /** /pepsi autoupdate download: the newest jar, checked against its SHA-256, written to the mods
     * folder as `.tmp`, swapped in for the running jar when the game closes. */
    private fun download() {
        val u = found
        val current = FabricLoader.getInstance().getModContainer("engineerclient").map { it.origin }.orElse(null)
            ?.takeIf { it.kind == ModOrigin.Kind.PATH }?.paths?.singleOrNull()?.takeIf { it.toString().endsWith(".jar") }
        when {
            repo().isEmpty() -> return EngineerClient.msg("§7The update checker is off; set \"Update Repo\" in the Click GUI settings.")
            current == null || mine.isEmpty() -> return EngineerClient.msg("§7A dev build updates itself.")
            u == null -> return EngineerClient.msg("§7No release found yet; run /pepsi autoupdate first.")
            !isUpdate(mine, u.version) -> return EngineerClient.msg("§aYou have the newest, $mine.")
            u.jarUrl.isEmpty() -> return EngineerClient.msg("§cThe release has no jar asset; download it by hand from the release page.")
            staged != null -> return EngineerClient.msg("§a${u.version} is ready and goes in when the game closes.")
        }
        val jar = current ?: return EngineerClient.msg("§7Could not find the running jar.")
        val tmp = jar.resolveSibling("${jar.fileName}.tmp")
        // Remove any stale tmp from a previous failed attempt.
        runCatching { Files.deleteIfExists(tmp) }
        EngineerClient.msg("§7Downloading Pepsi ${u.version}...")
        Thread.ofVirtual().name("pepsi-autoupdate-download").start {
            val result = runCatching {
                val res = http.send(
                    HttpRequest.newBuilder(URI.create(u.jarUrl)).timeout(Duration.ofMinutes(2)).GET().build(),
                    HttpResponse.BodyHandlers.ofByteArray(),
                )
                if (res.statusCode() != 200) throw RuntimeException("HTTP ${res.statusCode()}")
                val bytes = res.body()
                if (u.sha256.isNotEmpty()) {
                    val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
                    if (hash != u.sha256) throw RuntimeException("checksum does not match")
                }
                val dir = jar.parent ?: throw RuntimeException("jar has no parent directory")
                Files.createDirectories(dir)
                Files.write(tmp, bytes)
                tmp
            }
            EngineerClient.mc.execute {
                result.onSuccess { file ->
                    if (staged == null) {
                        Runtime.getRuntime().addShutdownHook(Thread({ swap(jar, file) }, "pepsi-autoupdate-swap"))
                    }
                    staged = file
                    EngineerClient.msg("§aPepsi ${u.version} downloaded; restart to apply.")
                }.onFailure { ex ->
                    // Clean up the partial tmp so a failed attempt doesn't leave junk.
                    runCatching { Files.deleteIfExists(tmp) }
                    EngineerClient.msg("§cUpdate failed: ${ex.message ?: ex}")
                }
            }
        }
    }

    /** On exit: replace the running jar with the downloaded `.tmp`. Keeps the old jar on any failure. */
    private fun swap(current: Path, tmp: Path) {
        try {
            Files.move(tmp, current, StandardCopyOption.REPLACE_EXISTING)
        } catch (ex: Exception) {
            // Windows keeps the running jar locked until the game has exited: a helper process waits
            // for that and moves it. Any failure leaves the old jar in place.
            if (!System.getProperty("os.name").startsWith("Windows")) {
                EngineerClient.logger.warn("[autoupdate] swap failed (non-windows): {}", ex.message)
                return
            }
            val pid = ProcessHandle.current().pid()
            fun q(p: Path) = "'" + p.toString().replace("'", "''") + "'"
            val script = "Wait-Process -Id $pid -ErrorAction SilentlyContinue; Start-Sleep -Milliseconds 500; Move-Item -Force -LiteralPath ${q(tmp)} -Destination ${q(current)}"
            runCatching {
                ProcessBuilder("powershell", "-NoProfile", "-WindowStyle", "Hidden", "-Command", script).start()
            }.onFailure { ex2 ->
                EngineerClient.logger.warn("[autoupdate] powershell swap failed: {}", ex2.message)
            }
        }
    }

    private fun seen(): String? = runCatching {
        val dir = FabricLoader.getInstance().configDir.resolve("engineerclient")
        Files.readString(dir.resolve("update-seen.txt")).trim()
    }.getOrNull()
    private fun markSeen(v: String) {
        runCatching {
            val dir = FabricLoader.getInstance().configDir.resolve("engineerclient")
            Files.createDirectories(dir)
            Files.writeString(dir.resolve("update-seen.txt"), v)
        }
    }

    // ---- Version reading (pure, so it tests without the game) -----------------------------------

    /** "v2026.12.6+abc1234" -> "2026.12.6+abc1234"; trims and strips a leading v/V. */
    internal fun normalize(version: String): String =
        version.trim().removePrefix("v").removePrefix("V")

    internal fun parseVersionJson(body: String): String? = runCatching {
        JsonParser.parseString(body).asJsonObject.get("version")?.asString?.trim()?.takeIf { it.isNotEmpty() }
    }.getOrNull()

    /** "5 minutes ago" / "2 hours ago" / "3 days ago"; empty when the release has no timestamp. */
    internal fun ago(published: Instant?, now: Instant = Instant.now()): String {
        if (published == null) return ""
        val s = Duration.between(published, now).seconds.coerceAtLeast(0)
        fun n(v: Long, unit: String) = "$v $unit" + if (v == 1L) "" else "s"
        return when {
            s < 60 -> "just now"
            s < 3_600 -> n(s / 60, "minute") + " ago"
            s < 86_400 -> n(s / 3_600, "hour") + " ago"
            s < 2_592_000 -> n(s / 86_400, "day") + " ago"
            s < 31_536_000 -> n(s / 2_592_000, "month") + " ago"
            else -> n(s / 31_536_000, "year") + " ago"
        }
    }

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
