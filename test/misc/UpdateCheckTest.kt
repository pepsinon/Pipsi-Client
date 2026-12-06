package com.engineerclient.misc

import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** UpdateCheck's reading of release versions and when a build counts as out of date. */
class UpdateCheckTest {
    @Test fun versionsCompareAsNumbers() {
        assertTrue(UpdateCheck.compare("1.0.9", "1.0.13") < 0)
        assertTrue(UpdateCheck.compare("1.1", "1.0.13") > 0)
        assertEquals(0, UpdateCheck.compare("1.0", "1.0.0"))
    }

    @Test fun sameDayNewBuildIsAnUpdate() {
        assertTrue(UpdateCheck.isUpdate("2026.12.6+aaaaaaa", "2026.12.6+bbbbbbb"))
        assertFalse(UpdateCheck.isUpdate("2026.12.6+aaaaaaa", "2026.12.6+aaaaaaa"))
        // Latest is older than this build: never nag.
        assertFalse(UpdateCheck.isUpdate("2026.12.7+aaaaaaa", "2026.12.6+bbbbbbb"))
    }

    @Test fun tagsAndVersionJson() {
        assertEquals("2026.12.6+abc1234", UpdateCheck.normalize("v2026.12.6+abc1234"))
        assertEquals("1.2.3", UpdateCheck.parseVersionJson("""{"version":"1.2.3"}"""))
        assertNull(UpdateCheck.parseVersionJson("not json"))
        assertNull(UpdateCheck.parseVersionJson("""{"version":"  "}"""))
        // A release without version.json falls back to its tag.
        assertEquals("2026.12.6+abc1234", UpdateCheck.normalize("v2026.12.6+abc1234"))
    }

    @Test fun releaseNotesBecomeOneChatLine() {
        assertEquals(
            "What is new: Fixes · Download jar",
            UpdateCheck.shortNotes("**What is new:** Fixes\n\n[Download jar](https://example.com)"),
        )
    }

    @Test fun releaseAgeReadsLikeChat() {
        val now = Instant.parse("2026-12-06T16:00:00Z")
        assertEquals("just now", UpdateCheck.ago(Instant.parse("2026-12-06T15:59:40Z"), now))
        assertEquals("1 minute ago", UpdateCheck.ago(Instant.parse("2026-12-06T15:59:00Z"), now))
        assertEquals("5 minutes ago", UpdateCheck.ago(Instant.parse("2026-12-06T15:55:00Z"), now))
        assertEquals("2 hours ago", UpdateCheck.ago(Instant.parse("2026-12-06T14:00:00Z"), now))
        assertEquals("3 days ago", UpdateCheck.ago(Instant.parse("2026-12-03T16:00:00Z"), now))
        assertEquals("", UpdateCheck.ago(null, now))
    }
}
