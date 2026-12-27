package com.arn.scrobble.api

import com.arn.scrobble.api.lastfm.User
import com.arn.scrobble.pref.PanoSecret
import com.arn.scrobble.utils.Stuff
import kotlinx.serialization.Serializable

@Serializable
data class UserCached(
    val name: String,
    val url: String,
    val realname: String,
    val country: String,
    val registeredTime: Long,
    val largeImage: String = "",
    val order: Int? = null,  // pinned order
) {

    var lastUpdated = System.currentTimeMillis()
    val isSelf get() = Scrobblables.currentAccount.value?.user?.let { it.name == name && it.url == url } == true

    inline fun <reified T> key() =
        T::class.qualifiedName + "|" + "$name|" + Scrobblables.currentAccount.value?.type

    override fun toString() =
        "UserCached(hashcode=${hashCode()}, order=$order, lastUpdated=$lastUpdated)"

    companion object {
        fun User.toUserCached(order: Int? = null) = UserCached(
            name = name,
            url = url,
            realname = realname ?: "",
            country = country ?: "None", // gnufm
            registeredTime = registered ?: Stuff.TIME_2002, // gnufm
            largeImage = image?.medium ?: "",
            order = order,
        )
    }
}

@Serializable
data class UserAccountSerializable(
    val type: AccountType,
    val user: UserCached,
    val authKey: PanoSecret,
    val apiRoot: String? = null,
    val tlsTrustAll: Boolean = false,
    val canScrobble: Boolean = true,
)

@Serializable
data class UserAccountTemp(
    val type: AccountType,
    val authKey: String,
    val apiRoot: String? = null,
    val tlsTrustAll: Boolean = false,
)