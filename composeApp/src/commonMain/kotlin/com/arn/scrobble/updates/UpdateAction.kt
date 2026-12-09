package com.arn.scrobble.updates

data class UpdateAction(
    val urlOrFilePath: String,
    val version: String,
    val changelog: String,
    val action: () -> Unit,
)