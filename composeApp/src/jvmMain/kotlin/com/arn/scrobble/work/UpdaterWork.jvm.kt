package com.arn.scrobble.work

import co.touchlab.kermit.Logger
import com.arn.scrobble.api.github.GithubReleases
import com.arn.scrobble.updates.AutoUpdater
import com.arn.scrobble.updates.UpdateAction
import com.arn.scrobble.utils.DesktopStuff
import com.arn.scrobble.utils.PlatformStuff
import java.io.File
import kotlin.system.exitProcess
import kotlin.time.Duration.Companion.hours

actual object UpdaterWork : CommonWorkImpl(UpdaterWorker.NAME) {

    actual fun schedule(force: Boolean) {
        if (PlatformStuff.noUpdateCheck) return

        if (force)
            DesktopWorkManager.cancelWork(uniqueName)

        DesktopWorkManager.scheduleWork(
            uniqueName,
            if (force)
                0
            else
                12.hours.inWholeMilliseconds,
            { UpdaterWorker(it) },
        )
    }

    actual suspend fun doAfterUpdateCheck(releases: GithubReleases): UpdateAction? {
        val updateFile = AutoUpdater.update(releases) ?: return null

        val path = updateFile.absolutePath

        return UpdateAction(
            urlOrFilePath = path,
            version = releases.tag_name.let {
                val verCode = it.toInt()
                "${verCode / 100}.${verCode % 100}"
            },
            changelog = releases.body,
            action = {
                try {
                    if (DesktopStuff.IS_WINDOWS) {
                        ProcessBuilder(path)
                            .start()
                    } else if (DesktopStuff.IS_LINUX) {
                        val relauncher = File(DesktopStuff.execDirPath, "relaunch.sh").absolutePath
                        ProcessBuilder(relauncher, path)
                            .inheritIO()
                            .start()
                    }
                } catch (e: Exception) {
                    Logger.e(e) { "Failed to relaunch after update" }
                }

                exitProcess(0)
            }
        )
    }
}