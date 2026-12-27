package com.arn.scrobble.restore

import android.app.backup.BackupAgentHelper
import co.touchlab.kermit.Logger
import com.arn.scrobble.utils.AndroidStuff
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

/**
 * Signs the user back in while the new device is still being set up, before the app is ever
 * opened. App data is restored by Auto Backup as before. This class only adds the logins,
 * which Auto Backup can't carry because they are sealed with a key of the old device.
 *
 * Declared with fullBackupOnly, so Auto Backup keeps working from the backup rules and
 * the key-value callbacks are never used.
 */
class PanoBackupAgent : BackupAgentHelper() {

    override fun onRestoreFinished() {
        super.onRestoreFinished()

        // App.onCreate hasn't run here on Android 15 and lower
        AndroidStuff.ensureApplicationContext(applicationContext)

        try {
            // Android may kill this process right after the callback returns, so this has to
            // finish in here and not in a coroutine that outlives it.
            runBlocking(Dispatchers.IO) {
                withTimeoutOrNull(20.seconds) {
                    RestoreCredentialsManager.restoreIfNeeded()
                }
            }
        } catch (e: Exception) {
            Logger.w(e) { "Restoring logins in the backup agent failed" }
        }
    }
}
