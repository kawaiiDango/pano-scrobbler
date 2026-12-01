package com.arn.scrobble.billing

data class PurchaseMethod(
    val displayName: String,
    val displayDesc: String,
    val link: String?,
    val mailNotice: Boolean = false,
)
