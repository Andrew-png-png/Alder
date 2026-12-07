package dev.alder

import android.content.SharedPreferences
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

/** The Continue Watching regression cases: a finished film must stay finished through stops, merges and restarts. */
class PlaybackProgressTest {
    private fun movie(id: String, offset: Long, duration: Long) =
        Library.newItem(id, "movie", id, null).apply {
            state.put("timeOffset", offset).put("duration", duration).put("lastWatched", "2026-12-07T10:00:00.000Z")
        }

    @Test
    fun movieWatchedToTheEndIsCompletedAndLeavesContinueWatching() {
        val duration = 6_180_000L // Home Alone
        val item = movie("tt-home-alone", 0, duration)

        var position = 0L
        while (position < duration) {
            val next = minOf(position + 10_000L, duration)
            Library.record(item, "tt-home-alone", next, duration, next - position)
            position = next
        }
        // End of media: the last checkpoint lands on the duration, then the completion is written.
        Library.record(item, "tt-home-alone", duration, duration, 0)
        Library.stopped(item, null)

        assertEquals(0L, item.state.optLong("timeOffset"))
        assertEquals(1, item.state.optInt("flaggedWatched"))
        assertTrue(item.state.optInt("timesWatched") >= 1)
        assertEquals(0L, Library.resumeAt(item, "tt-home-alone"))
        assertTrue(Library.continueWatching(listOf(item)).isEmpty())
    }

    @Test
    fun completionCheckpointPushesTheFinishedSnapshotAndLeavesTheLiveItemAlone() {
        val item = movie("tt", 95_000, 100_000)
        val pushed = mutableListOf<JSONObject>()

        val committed = commitStopCheckpoint(record = { item }, nextVideoId = null, push = { pushed += it })

        assertTrue(committed)
        assertEquals(1, pushed.size)
        assertEquals(0L, pushed.single().state.optLong("timeOffset"))
        assertEquals(1, pushed.single().state.optInt("flaggedWatched"))
        assertTrue(Library.continueWatching(pushed).isEmpty())
        // The in-memory item keeps its position: playback may still continue (the "Still watching?" panel).
        assertEquals(95_000L, item.state.optLong("timeOffset"))
    }

    @Test
    fun stoppingBeforeTheCreditsKeepsTheResumePoint() {
        val item = movie("tt", 25_000, 100_000)
        val pushed = mutableListOf<JSONObject>()

        commitStopCheckpoint(record = { item }, nextVideoId = null, push = { pushed += it })

        assertEquals(25_000L, pushed.single().state.optLong("timeOffset"))
        assertEquals(0, pushed.single().state.optInt("flaggedWatched"))
        assertEquals(25_000L, Library.resumeAt(pushed.single(), "tt"))
        assertTrue(Library.continueWatching(pushed).isNotEmpty())
    }

    @Test
    fun movieNeverAdvancesToAnExtraVideoMarkedAsNext() {
        val item = movie("tt", 95_000, 100_000).apply { state.put("video_id", "tt") }

        Library.stopped(item, "tt:bonus")

        assertEquals("tt", item.state.text("video_id"))
        assertEquals(0L, item.state.optLong("timeOffset"))
        assertFalse(Library.nextEpisodePending(item))
        assertTrue(Library.continueWatching(listOf(item)).isEmpty())
    }

    @Test
    fun seriesMovesToTheNextEpisodeWithThePendingMarker() {
        val item = Library.newItem("tt-show", "series", "Show", null).apply {
            state.put("video_id", "tt-show:1:1").put("timeOffset", 95_000).put("duration", 100_000)
                .put("timeWatched", 95_000).put("overallTimeWatched", 0)
                .put("flaggedWatched", 1).put("timesWatched", 1)
            put("_mtime", "2026-12-07T10:00:00.000Z")
        }

        Library.stopped(item, "tt-show:1:2")

        assertEquals("tt-show:1:2", item.state.text("video_id"))
        assertEquals(1L, item.state.optLong("timeOffset"))
        assertEquals(0L, item.state.optLong("timeWatched"))
        assertEquals(0, item.state.optInt("flaggedWatched"))
        assertEquals(95_000L, item.state.optLong("overallTimeWatched"))
        assertTrue(Library.nextEpisodePending(item))
        assertTrue(Library.continueWatching(listOf(item)).isNotEmpty())
    }

    @Test
    fun unknownDurationNeitherCompletesNorHidesTheResumePoint() {
        val item = Library.newItem("tt", "movie", "Film", null).apply {
            state.put("timeOffset", 60_000).put("duration", 0)
        }

        Library.record(item, "tt", 61_000, 0, 1_000)

        assertEquals(0, item.state.optInt("flaggedWatched"))
        assertEquals(0L, item.state.optLong("duration"))
        assertEquals(61_000L, item.state.optLong("timeOffset"))
        assertTrue(Library.continueWatching(listOf(item)).isNotEmpty())

        Library.stopped(item, null)
        assertEquals(61_000L, item.state.optLong("timeOffset")) // no duration means no credits to pass
    }

    @Test
    fun theFinalCompletionIsWhatGetsUploaded() {
        val completion = movie("tt", 0, 6_180_000).apply {
            state.put("flaggedWatched", 1).put("timesWatched", 1)
            put("_mtime", "2026-12-07T10:30:00.000Z")
        }
        val remote = movie("tt", 1_545_000, 6_180_000).apply { put("_mtime", "2026-12-07T10:00:00.000Z") }

        val uploaded = syncChange(completion, remote, null)

        assertEquals(0L, uploaded!!.state.optLong("timeOffset"))
        assertEquals(1, uploaded.state.optInt("flaggedWatched"))
    }

    @Test
    fun aStalePendingCheckpointIsNotUploadedOverANewerSaveInFlight() {
        val stale = movie("tt", 1_545_000, 6_180_000).apply { put("_mtime", "2026-12-07T10:00:00.000Z") }
        val remote = movie("tt", 0, 6_180_000).apply { put("_mtime", "2026-12-07T09:30:00.000Z") }
        val newerSave = movie("tt", 0, 6_180_000).apply { put("_mtime", "2026-12-07T10:30:00.000Z") }

        assertNull(syncChange(stale, remote, newerSave))
    }

    @Test
    fun olderCheckpointCannotBeatACompletedOne() {
        val completed = movie("tt", 0, 100_000).apply {
            state.put("flaggedWatched", 1).put("timesWatched", 1)
            put("_mtime", "2026-12-07T10:00:00.000Z")
        }
        val stale = movie("tt", 25_000, 100_000).apply { put("_mtime", "2026-12-07T09:59:00.000Z") }

        assertFalse(newerProgress(stale, completed))
        assertTrue(newerProgress(completed, stale))
        // Equal timestamps keep the local checkpoint, so a completion never loses a tie to a stale copy.
        stale.put("_mtime", "2026-12-07T10:00:00.000Z")
        assertTrue(newerProgress(completed, stale))
    }

    @Test
    fun offlineCompletionMergesOverStaleRemoteProgress() {
        val remote = movie("tt", 1_545_000, 6_180_000).apply { put("_mtime", "2026-12-07T09:00:00.000Z") }
        val completedOffline = movie("tt", 0, 6_180_000).apply {
            put("_mtime", "2026-12-07T10:00:00.000Z")
            put("alderProvisional", true)
            state.put("flaggedWatched", 1).put("timesWatched", 1).put("timeWatched", 6_180_000)
        }

        val merged = applyProgress(completedOffline, remote)

        assertFalse(merged.has("alderProvisional"))
        assertEquals(0L, merged.state.optLong("timeOffset"))
        assertEquals(1, merged.state.optInt("flaggedWatched"))
        assertTrue(merged.state.optInt("timesWatched") >= 1)
        assertEquals(6_180_000L, merged.state.optLong("duration"))
        assertTrue(Library.continueWatching(listOf(merged)).isEmpty())
    }

    @Test
    fun aSaveMadeDuringSyncSurvivesTheOlderBatchCompleting() {
        ProgressSaves.init(InMemoryPrefs())
        try {
            val older = movie("tt", 30_000, 100_000).apply { put("_mtime", "2026-12-07T10:00:00.000Z") }
            ProgressSaves.keep("auth", older, provisional = false)
            val sent = ProgressSaves.pending("auth")

            val newer = movie("tt", 60_000, 100_000).apply { put("_mtime", "2026-12-07T10:05:00.000Z") }
            ProgressSaves.keep("auth", newer, provisional = false)
            ProgressSaves.complete(sent)

            val pending = ProgressSaves.pending("auth")
            assertEquals(1, pending.size)
            assertEquals(60_000L, JSONObject(pending.values.single()).state.optLong("timeOffset"))
        } finally {
            ProgressSaves.init(null as SharedPreferences?)
        }
    }

    @Test
    fun finalCompletionCheckpointReplacesThePeriodicOne() {
        ProgressSaves.init(InMemoryPrefs())
        try {
            val periodic = movie("hh", 1_545_000, 6_180_000).apply { put("_mtime", "2026-12-07T10:00:00.000Z") }
            ProgressSaves.keep("auth", periodic, provisional = false)

            val finalCheckpoint = movie("hh", 0, 6_180_000).apply {
                state.put("flaggedWatched", 1).put("timesWatched", 1)
                put("_mtime", "2026-12-07T10:30:00.000Z")
            }
            ProgressSaves.keep("auth", finalCheckpoint, provisional = false)

            val pending = ProgressSaves.pending("auth")
            assertEquals(1, pending.size)
            assertEquals(0L, JSONObject(pending.values.single()).state.optLong("timeOffset"))
        } finally {
            ProgressSaves.init(null as SharedPreferences?)
        }
    }

    @Test
    fun aCompletionSharingATimestampWithStaleRemoteStillWins() {
        ProgressSaves.init(InMemoryPrefs())
        Stremio.clearSavingForTest()
        try {
            val remote = movie("tt", 25_000, 100_000).apply { put("_mtime", "2026-12-07T10:00:00.000Z") }
            val completed = movie("tt", 0, 100_000).apply {
                state.put("flaggedWatched", 1).put("timesWatched", 1)
                put("_mtime", "2026-12-07T10:00:00.000Z")
            }
            Stremio.recordSavingForTest("auth", completed, System.currentTimeMillis())

            val result = Stremio.newest("auth", emptyList(), listOf(remote)).single()

            assertEquals(0L, Library.resumeAt(result, "tt"))
            assertEquals(1, result.state.optInt("flaggedWatched"))
        } finally {
            Stremio.clearSavingForTest()
            ProgressSaves.init(null as SharedPreferences?)
        }
    }

    @Test
    fun seeksAreNotCountedAsWatchedTime() {
        assertEquals(10_000L, watchedDelta(20_000, 10_000, 10_000))
        assertEquals(20_000L, watchedDelta(20_000, 0, 10_000))
        assertEquals(0L, watchedDelta(0, 20_000, 10_000)) // backward jump
        assertEquals(0L, watchedDelta(31_000, 0, 10_000)) // forward seek
        assertEquals(0L, watchedDelta(10_000, 10_000, 10_000)) // paused tick
    }

    @Test
    fun theRealEndIsRecordedAtTheDuration() {
        assertEquals(6_180_000L, endPosition(6_170_000, 6_180_000))
        assertEquals(6_180_000L, endPosition(6_180_000, 6_180_000))
        assertEquals(5_000L, endPosition(5_000, 0))
    }

    @Test
    fun timestampsAreUtcAndTextOrderIsTimeOrder() {
        val parser = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
            .apply { timeZone = TimeZone.getTimeZone("UTC") }
        val first = Library.now()
        Thread.sleep(5)
        val second = Library.now()

        assertTrue(first, first.matches(Regex("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}\\.\\d{3}Z")))
        // Parsed as UTC it is now; a local wall-clock time mislabelled Z would be off by the zone's offset.
        assertTrue(abs(parser.parse(first)!!.time - System.currentTimeMillis()) < 2_000)
        assertTrue(second > first)
    }

    private class InMemoryPrefs : SharedPreferences {
        private val data = linkedMapOf<String, Any?>()

        override fun getAll(): MutableMap<String, *> = data.toMutableMap()
        override fun getString(key: String?, defValue: String?): String? = data[key] as? String ?: defValue
        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            (data[key] as? Set<String>)?.toMutableSet() ?: defValues
        override fun getInt(key: String?, defValue: Int): Int = data[key] as? Int ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = data[key] as? Long ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = data[key] as? Float ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = data[key] as? Boolean ?: defValue
        override fun contains(key: String?): Boolean = key in data
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}

        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val updates = linkedMapOf<String, Any?>()
            private var cleared = false

            override fun putString(key: String?, value: String?) = apply { if (key != null) updates[key] = value }
            override fun putStringSet(key: String?, values: MutableSet<String>?) = apply { if (key != null) updates[key] = values?.toSet() }
            override fun putInt(key: String?, value: Int) = apply { if (key != null) updates[key] = value }
            override fun putLong(key: String?, value: Long) = apply { if (key != null) updates[key] = value }
            override fun putFloat(key: String?, value: Float) = apply { if (key != null) updates[key] = value }
            override fun putBoolean(key: String?, value: Boolean) = apply { if (key != null) updates[key] = value }
            override fun remove(key: String?) = apply { if (key != null) updates[key] = null }
            override fun clear() = apply { cleared = true; updates.clear() }
            override fun commit(): Boolean { apply(); return true }
            override fun apply() {
                if (cleared) data.clear()
                updates.forEach { (k, v) -> if (v == null) data.remove(k) else data[k] = v }
            }
        }
    }
}
