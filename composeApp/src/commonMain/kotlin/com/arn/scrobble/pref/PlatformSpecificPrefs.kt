package com.arn.scrobble.pref

expect object PlatformSpecificPrefs {
    fun prefNotifications(filteredItem: FilteredItem)

    fun prefPersistentNotification(filteredItem: FilteredItem, notiPersistent: Boolean)

    fun onPrefScrobblerToggled(scrobblerEnabled: Boolean)

    fun prefQuickSettings(filteredItem: FilteredItem, scrobblerEnabled: Boolean)

    fun prefChartsWidget(filteredItem: FilteredItem)

    fun prefAutostart(filteredItem: FilteredItem)
    fun prefAddToAppLauncher(filteredItem: FilteredItem)
    fun prefDeezerApi(filteredItem: FilteredItem, enabled: Boolean)
    fun prefDesktopTouch(filteredItem: FilteredItem, enabled: Boolean)
}