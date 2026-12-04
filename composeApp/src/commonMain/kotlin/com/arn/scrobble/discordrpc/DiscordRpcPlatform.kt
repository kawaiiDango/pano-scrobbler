package com.arn.scrobble.discordrpc

expect object DiscordRpcPlatform {
    fun findDiscordRpcPackages(): List<String>

    suspend fun update(activity: DiscordActivity): Boolean
}