package com.arn.scrobble.work

import com.arn.scrobble.BuildKonfig
import com.arn.scrobble.api.github.Github
import com.arn.scrobble.api.github.GithubReleases
import com.arn.scrobble.utils.PanoNotifications
import com.arn.scrobble.utils.PlatformStuff
import com.arn.scrobble.utils.Stuff
import com.arn.scrobble.utils.VariantStuff
import com.arn.scrobble.utils.redactedMessage
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.getString
import pano_scrobbler.composeapp.generated.resources.Res
import pano_scrobbler.composeapp.generated.resources.done
import pano_scrobbler.composeapp.generated.resources.downloading
import pano_scrobbler.composeapp.generated.resources.loading
import pano_scrobbler.composeapp.generated.resources.no_updates
import pano_scrobbler.composeapp.generated.resources.update_available
import kotlin.time.Duration.Companion.seconds

class UpdaterWorker(
    override val setProgress: suspend (CommonWorkProgress) -> Unit
) : CommonWorker {
    override suspend fun doWork(): CommonWorkerResult {
        val url = if (VariantStuff.isNonPlay)
            "https://api.github.com/repos/kawaiiDango/pano-scrobbler/releases/latest"
        else
            null
        if (url == null) {
            return CommonWorkerResult.Failure("Update check disabled")
        }

        if (Stuff.globalUpdateAction.value != null) {
            setProgress(
                CommonWorkProgress(
                    getString(
                        Res.string.update_available,
                        Stuff.globalUpdateAction.value!!.version
                    ),
                    0.1f
                )
            )

            delay(1.seconds)

            return CommonWorkerResult.Failure("Update available, but not installed yet")
        }

        setProgress(
            CommonWorkProgress(
                getString(Res.string.loading),
                0.1f
            )
        )

        val latestRelease: Result<GithubReleases> = Github.getLatestRelease(url)

        latestRelease.onSuccess { release ->
            PlatformStuff.mainPrefs.updateData { it.copy(lastUpdateCheckTime = System.currentTimeMillis()) }

            if (release.versionCode > BuildKonfig.VER_CODE || MOCK) {
                val updatingMessage = if (PlatformStuff.isDesktop)
                    getString(Res.string.downloading)
                else
                    getString(Res.string.update_available, release.versionCode)

                setProgress(CommonWorkProgress(updatingMessage, 0.2f))

                val updateAction = UpdaterWork.doAfterUpdateCheck(release)

                if (updateAction != null) {
                    PanoNotifications.notifyUpdater(updateAction)
                    Stuff.globalUpdateAction.value = updateAction
                }

                setProgress(CommonWorkProgress(getString(Res.string.done), 1f))
            } else {
                setProgress(
                    CommonWorkProgress(
                        getString(Res.string.no_updates),
                        1f
                    )
                )
            }
        }.onFailure { e ->
            setProgress(CommonWorkProgress(e.redactedMessage, 1f))
        }

        delay(1.seconds)

        // do not schedule another update if already updated, but not restarted yet
        if (Stuff.globalUpdateAction.value == null && PlatformStuff.isDesktop)
            UpdaterWork.schedule(false)

        return if (latestRelease.isSuccess)
            CommonWorkerResult.Success
        else
            CommonWorkerResult.Failure(
                latestRelease.exceptionOrNull()?.redactedMessage ?: "Unknown error"
            )
    }

    companion object {
        const val NAME = "updater"
        private val MOCK = BuildKonfig.DEBUG && false
    }
}