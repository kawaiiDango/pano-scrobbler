# FAQ

### [android] The app skips scrobbles when it is in the background / The app says that it has been killed

Some manufacturers such as Xiaomi, Samsung, Huawei and others do not allow 3rd party apps to run in
the background by default.

**Workaround for Xiaomi devices:**

- Settings > Apps > Background Autostart
- App Info > Battery Saver > No restrictions
- Lock the app in the background by opening the app switcher and tapping the lock icon
- App Info > Force stop
- Start the app again

The location of these settings will depend on your MIUI / HyperOS version

**Workaround for Samsung devices:**

- Search for "Never sleeping apps" in the system settings
- Add the app to the list

Go to [dontkillmyapp.com](https://dontkillmyapp.com), click on your mobile manufacturer's name on
the site and follow all the steps in there.

It may be impossible to use this app on a stock ROM from certain manufacturers, due to the said
restrictions.

Most custom ROMs and Pixel stock ROMs do not have such restrictions, and the app should work out of
the box without changing any battery settings.

### [android] The app says that scrobbling is disabled

Check if Pano Scrobbler has the permission to read notifications from other apps. Go to Settings >
Apps > Special app access > Notification read, reply and control > Pano Scrobbler. The exact
location and name of the setting will depend on your Android version and manufacturer. Note that
this is different from the standard "notifications" permission, which has nothing to do with reading
notifications from other apps.

### All of my scrobbles from Spotify are duplicated

This happens if you have more than one scrobbler connected/running. Disable or uninstall other
scrobblers. Disconnect your Spotify account from the last.fm website,
at [last.fm/settings/applications](https://www.last.fm/settings/applications)

### How do I scrobble only the first artist instead of all the performers?

Go to Configure > Use the first artist only. Select the apps where you want this behavior.

### The app is scrobbling non music videos from YouTube

Unfortunately there is no way to detect whether a video is a music video, from just the video title
and the channel name, reported to the OS media controls. Use the dedicated YouTube Music app for
music instead. You may block certain channels from scrobbling or turn off YouTube scrobbling
entirely, from settings.

### I cannot edit scrobbles older than 14 days

It is not possible to edit scrobbles older than 14 days using this app, regardless of whether you
have a last.fm pro subscription, due to the method used for editing.

### Discord Rich Presence does not work

- Check your activity privacy settings (Discord settings > Activity Privacy). "Share my activity"
  should be enabled. Check if "Where I share activity" settings are correct.
- Make sure that you are not invisible on Discord.
- The native Discord desktop app, not the website version, must be running.
- Discord should be running as the same user as Pano Scrobbler (e.g. do not run them as admin)
- Do not add Pano Scrobbler as a game.

### Pictures of some artists are missing even though they have a picture on last.fm

Artist pictures are sourced from Spotify or Deezer, based on your choice, because the last.fm API
does not provide them. Due to the implementation, the artist's name must have an exact match.
Sometimes, language differences between the name on last.fm can cause this issue.

As a workaround, you can enable "Approximate search for artist images". Note that this might give
you wrong images for some artists. You can also choose your own mappings or files from gallery.

### Pictures of some tracks are missing in the charts screen

Tracks do not have images for themselves. They have album arts depending on the album or single they
are associated with. The last.fm API may not provide an album name for some tracks. In that case, no
image will be displayed.

### Certain tracks are being ignored

Last.FM has a filter, which filters out tracks/albums/artists with titles similar to
"Unknown", ".mp3", "Track_01" etc

### Scrobbles are going to a wrong artist or track with a similar spelling on last.fm

Turn off the legacy artist and track corrections on the Last.fm website:
[https://www.last.fm/settings/website](https://www.last.fm/settings/website)

### The scrobbler submits incomplete data / does not submit album artists

This can happen if your music player does not provide the complete metadata in its
`MediaSession` on Android, `SystemMediaTransportControls` on Windows or `MPRIS` on Linux.

Use a different music player, which does that.

### What is the maximum number of edits that can be saved?

There is no limit for regular edits and blocks. However, there is a limit for active or enabled
regex rules for performance reasons, because it has to try out every regex rule for every scrobble.

### How do I stream music on this app?

This is not a music streaming app. However, you can click the search and play button, to search and
play the selected song on your favourite music player.

### [android, tv] The search and play button always opens a particular music player

This can happen if you have set that particular music player as the default. To fix this, go to that
music player's app info and tap on "Clear defaults".

### [android] Where is the scrobble from mic feature?

In-app scrobble from mic has been removed, in favor of scrobbling from Shazam/AutoShazam, Audile,
Ambient Music Mod and Pixel's Now Playing (before the March 2026 Pixel Feature Drop). Scrobbling the
new Pixel Now Playing app is possible only with root and the Xposed module, Public Compute Services.

### [android] Where are the Tasker intents?

Tasker intents have been replaced with ContentProvider query URIs and an allowlist, which are more
secure.

### [android] I cannot grant access to read notifications on Android 13 or higher

For apps downloaded from outside app stores on Android 13+, this setting is restricted. Go to App
info > 3 dot menu > Allow restricted settings. Make sure you've viewed the "Restricted Setting"
prompt for this app at least once before going to App Info.

### [android, tv] I cannot find any system setting grant access to read notifications on my device [FAQ-nc]

Getting Notification access to work on TVs on Android 8.1 and below is not very straightforward due
to Android's limitations, as Google didn't provide a UI to do so.

This may also work on devices that do not have a UI to enable notification access, such as WSA or
old versions of Android Go.

- Open this page on a computer.
  URL: [kawaiidango.github.io/pano-scrobbler/faq](https://kawaiidango.github.io/pano-scrobbler/faq)
- Enable Developer Options, if you haven't (Settings > About > (Tap on Build Number 5 times))
- Enable ADB/USB debugging (Settings > Developer Options)
- On your PC, download ADB, if you haven't:
  [developer.android.com/studio/releases/platform-tools](https://developer.android.com/studio/releases/platform-tools)
- Connect your device to your computer via USB or connect to the same Wi-Fi network and use ADB over
  Wi-Fi
- Authorize the ADB connection on your device, if prompted
- Run the following command in your terminal:
- On Android 8.1 or higher:

```sh
adb shell cmd notification allow_listener com.arn.scrobble/com.arn.scrobble.media.NLService
```

- On Android 8.0 and lower:

```sh
adb shell 'settings put secure enabled_notification_listeners $(settings get secure enabled_notification_listeners):com.arn.scrobble/com.arn.scrobble.media.NLService'
```

- Do not add any additional spaces
- Disable USB debugging on your device when done

### [desktop] How do I launch the app as minimized to tray?

Use the `--minimized` or `-m` command line argument.

### [desktop] How do I store the app's data in a different location?

Use the `--data-dir` or `-d` command line argument, followed by the path to the directory.

### [desktop] How do I correctly scrobble media playing on a web browser?

The metadata reported to the OS media controls by web browsers depends on your browser and how the
website has implemented their `MediaSession`. If you are on Windows, you must use Chrome v150 or
higher, or other browsers based on Chromium v150+, as earlier versions do not report the album name
at all. The situation is better on Linux, but still depends on the website correctly reporting the
metadata. The same applies to browser-like apps (e.g. most Electron and WebView apps). For the best
experience, use WebScrobbler on web browsers, instead.

### [desktop] The app does not show notifications on Windows

To show notifications on Windows, the app's ID must be registered with the OS and linked to its
start menu shortcut. This is done by the installer in install mode. So, it won't work if you are
using it portable mode or have removed the start menu shortcut.

### The login WebView does not load [FAQ-wv]

Check if you have the required dependencies installed

- Arch:

```sh
sudo pacman -S webkitgtk-6.0
```

- Debian:

```sh
sudo apt install libwebkitgtk-6.0-4
```

- Fedora:

```sh
sudo dnf install webkitgtk6.0
```

- Windows: WebView2 provided by Microsoft Edge Chromium

- Android: Android System WebView

### How do I get a refund for a 'Support this app' payment made through Google Play? [FAQ-rp]

You can request a refund within a 48-hour window, from
the [Google Play website](https://support.google.com/googleplay/answer/15574897).

### [nonplay] How do I get a refund for a 'Support this app' payment made through GitHub Sponsors, Ko-Fi or BuyMeACoffee? [FAQ-rn]

For voluntary donations of arbitrary amounts made through GitHub Sponsors, Ko-Fi or BuyMeACoffee,
there are no refunds, as these are donations for supporting the development of this free and open
source project, and not purchases.