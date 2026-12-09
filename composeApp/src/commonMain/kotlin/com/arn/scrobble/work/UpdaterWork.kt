package com.arn.scrobble.work

import com.arn.scrobble.api.github.GithubReleases
import com.arn.scrobble.updates.UpdateAction

expect object UpdaterWork : CommonWork {
    fun schedule(force: Boolean)
    suspend fun doAfterUpdateCheck(releases: GithubReleases): UpdateAction?
}