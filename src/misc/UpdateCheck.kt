package com.engineerclient.misc

import com.google.gson.JsonParser
import java.time.Duration
import java.time.Instant

/**
 * Pure version helpers used by tests. The live update checker now lives in [AutoUpdate]; this is kept
 * only so the version-comparison tests keep a stable home.
 */
object UpdateCheck {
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
