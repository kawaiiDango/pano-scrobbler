package com.arn.scrobble.work

import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.arn.scrobble.api.github.GithubReleases
import com.arn.scrobble.updates.UpdateAction
import com.arn.scrobble.utils.AndroidStuff
import com.arn.scrobble.utils.PlatformStuff
import com.arn.scrobble.utils.VariantStuff
import java.util.concurrent.TimeUnit

actual object UpdaterWork : CommonWorkImpl(UpdaterWorker.NAME) {
    actual fun schedule(force: Boolean) {
        if (!VariantStuff.isNonPlay) return

        val workManager = WorkManager.getInstance(AndroidStuff.applicationContext)

        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val inputData = workDataOf(
            PlatformWorker.WORK_NAME_KEY to name
        )

        val work = OneTimeWorkRequestBuilder<PlatformWorker>()
            .setConstraints(constraints)
            .setInputData(inputData)
            .addTag(name)
            .apply {
                if (force) {
//                    setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                } else {
                    setInitialDelay(
                        1,
                        TimeUnit.DAYS
                    )
                }
            }
            .build()

        workManager.enqueueUniqueWork(
            name,
            ExistingWorkPolicy.REPLACE,
            work
        )
    }

    actual suspend fun doAfterUpdateCheck(releases: GithubReleases): UpdateAction? {
        val downloadUrl = releases.getDownloadUrl("android")
        if (downloadUrl.isEmpty()) {
            return null
        }

        val url = releases.html_url

        return UpdateAction(
            urlOrFilePath = url,
            version = releases.tag_name.let {
                val verCode = it.toInt()
                "${verCode / 100}.${verCode % 100}"
            },
            changelog = releases.body,
            action = {
                PlatformStuff.openInBrowser(url)
            }
        )
    }
}