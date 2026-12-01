package com.arn.scrobble.media

// desktop doesn't have a process freezer, the submission loop just runs
actual fun scheduleScrobbleWakeup(requestCode: Int, atElapsedRealtimeMs: Long) {
}

actual fun cancelScrobbleWakeup(requestCode: Int) {
}
