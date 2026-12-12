package com.arn.scrobble.media

import com.arn.scrobble.utils.DesktopStuff
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MediaListenerTest {

    // cancelled up front so the listener's coroutines never run and the test stays synchronous
    private val scope = CoroutineScope(Job().apply { cancel() })
    private lateinit var listener: TestListener

    private class TestListener(scope: CoroutineScope) : MediaListener(scope, ScrobbleQueue(scope)) {
        override val notifyTimelineUpdates = false
        override fun isMediaPlaying() = true
        override fun mute(hash: Int) {}
        override fun unmute(clearMutedHash: Boolean) {}
        override fun shouldScrobble(rawAppId: String) = true

        fun newTracker(key: String): Tracker {
            val tracker = Tracker(key, createTrackInfo("test", key))
            sessionTrackers[key] = tracker
            return tracker
        }

        inner class Tracker(
            key: MediaTrackerKey,
            trackInfo: PlayingTrackInfo,
        ) : SessionTracker(key, trackInfo) {
            var scrobbleAttempts = 0

            override fun love() {}
            override fun unlove() {}
            override fun skip() {}
            override fun onBeforeScrobble() {
                scrobbleAttempts++
            }
        }
    }

    @BeforeTest
    fun setUp() {
        DesktopStuff.parseCmdlineArgs(emptyArray())
        listener = TestListener(scope)
    }

    private fun metadata(duration: Long) = MetadataInfo(
        title = "Title",
        artist = "Artist",
        album = "Album",
        albumArtist = "",
        trackNumber = 1,
        duration = duration,
        userRating = null,
        artUrl = null,
        normalizedUrlHost = null,
    )

    @Test
    fun invalidDurationAlternatingWithValidOneDoesNotRescrobble() {
        val tracker = listener.newTracker("key1")

        tracker.metadataChanged(metadata(240_000), ignoreScrobble = false)
        tracker.playbackStateChanged(
				PlaybackInfo(CommonPlaybackState.Playing, position = 0, canSkip = false),
				ignoreScrobble = false,
			)

        val attemptsBefore = tracker.scrobbleAttempts
        Thread.sleep(5) // so a later playStartTime can't collide with this one
        val playStartTime = tracker.trackInfo.playStartTime
        assertTrue(playStartTime > 0)

        // some players report an invalid duration every other update
        tracker.metadataChanged(metadata(-1), ignoreScrobble = false)
        tracker.metadataChanged(metadata(240_000), ignoreScrobble = false)

        assertEquals(attemptsBefore, tracker.scrobbleAttempts)
        assertEquals(playStartTime, tracker.trackInfo.playStartTime)
    }
}
