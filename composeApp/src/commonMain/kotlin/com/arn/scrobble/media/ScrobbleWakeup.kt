package com.arn.scrobble.media

/**
 * Pokes the scrobbler process awake at the time the pending scrobble is due, so that
 * the submission tick loop in ScrobbleQueue is not left waiting inside a frozen process
 * until the next unrelated event unfreezes it.
 *
 * The tick loop is still the source of truth for timing; this only guarantees
 * that the process gets scheduled to run around the due time.
 */
expect fun scheduleScrobbleWakeup(requestCode: Int, atElapsedRealtimeMs: Long)

expect fun cancelScrobbleWakeup(requestCode: Int)

// if the OS ends up delivering the wakeup late (deep doze), the scrobble is submitted
// at the next unfreeze, same as before this existed. nothing is lost, only late.