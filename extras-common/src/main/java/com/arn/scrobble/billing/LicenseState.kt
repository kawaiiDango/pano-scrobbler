package com.arn.scrobble.billing

enum class LicenseState {
    UNKNOWN,
    NO_LICENSE,
    VALID,
}

sealed interface LicenseError {
    data object Pending : LicenseError
    data object Rejected : LicenseError
    data class MaxDevicesReached(val n: Int) : LicenseError
    data class CodeInputRequired(val code: String, val url: String) : LicenseError
    data object NotASponsor : LicenseError
    data object RateLimited : LicenseError
    data object NetworkError : LicenseError
}