package com.dynamicislandpro

import android.app.Notification
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Requires the user to explicitly grant Notification Access in Android settings.
 * Reads notifications from all apps except this app itself. Android apps can redact
 * notification content, so hidden text cannot be recovered.
 */
class IslandNotificationListener : NotificationListenerService() {
    private var activeController: MediaController? = null
    private val mediaCommandReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val controls = activeController?.transportControls ?: return
            when (intent?.getStringExtra("command")) {
                "play_pause" -> {
                    val state = activeController?.playbackState?.state
                    if (state == android.media.session.PlaybackState.STATE_PLAYING) controls.pause() else controls.play()
                }
                "next" -> controls.skipToNext()
                "previous" -> controls.skipToPrevious()
                "play" -> controls.play()
                "pause" -> controls.pause()
            }
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        val filter = IntentFilter(IslandOverlayService.ACTION_MEDIA_CONTROL)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(mediaCommandReceiver, filter, RECEIVER_NOT_EXPORTED)
        else @Suppress("DEPRECATION") registerReceiver(mediaCommandReceiver, filter)
        refreshMedia()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return
        val n = sbn.notification ?: return
        val extras = n.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val body = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_SUB_TEXT))?.toString()?.trim().orEmpty()
        val media = n.category == Notification.CATEGORY_TRANSPORT || extras.containsKey("android.mediaSession")
        if (media) {
            refreshMedia()
            return
        }
        val pkg = sbn.packageName.lowercase()
        val category = when {
            n.category == Notification.CATEGORY_NAVIGATION || pkg.contains("maps") || pkg.contains("waze") -> "Navigation"
            n.category == Notification.CATEGORY_ALARM || n.category == Notification.CATEGORY_EVENT || pkg.contains("clock") -> "Timer / alert"
            n.category == Notification.CATEGORY_CALL || n.category == Notification.CATEGORY_MISSED_CALL -> "Call"
            else -> "Notification"
        }
        val appLabel = try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(sbn.packageName, 0)).toString()
        } catch (_: Exception) { sbn.packageName }
        val cleanTitle = title.ifBlank { appLabel.ifBlank { category } }
        val preview = body.ifBlank { sbn.packageName }
        sendIslandEvent(cleanTitle.take(70), preview.take(100), category, sbn.key, false, n.contentIntent)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        refreshMedia()
        sendBroadcast(Intent(IslandOverlayService.ACTION_NOTIFICATION_REMOVED).setPackage(packageName).putExtra("key", sbn.key))
    }

    private fun refreshMedia() {
        try {
            val manager = getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
            val sessions = manager.getActiveSessions(ComponentName(this, IslandNotificationListener::class.java))
            val controller = sessions.firstOrNull { it.playbackState?.state == android.media.session.PlaybackState.STATE_PLAYING }
                ?: sessions.firstOrNull()
            activeController = controller
            if (controller == null) {
                sendBroadcast(Intent(IslandOverlayService.ACTION_MEDIA_STATE).setPackage(packageName).putExtra("active", false))
                return
            }
            val metadata = controller.metadata
            val title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: controller.packageName
            val artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: "Media playback"
            val playing = controller.playbackState?.state == android.media.session.PlaybackState.STATE_PLAYING
            sendBroadcast(Intent(IslandOverlayService.ACTION_MEDIA_STATE).setPackage(packageName)
                .putExtra("active", true).putExtra("title", title.take(60))
                .putExtra("subtitle", artist.take(80)).putExtra("playing", playing))
        } catch (_: SecurityException) {
            // Notification access may not have been granted yet.
        } catch (_: Exception) { }
    }

    private fun sendIslandEvent(
        title: String, subtitle: String, kind: String, key: String, sticky: Boolean,
        contentIntent: android.app.PendingIntent?
    ) {
        sendBroadcast(Intent(IslandOverlayService.ACTION_ISLAND_EVENT).setPackage(packageName)
            .putExtra("title", title).putExtra("subtitle", subtitle).putExtra("kind", kind)
            .putExtra("key", key).putExtra("sticky", sticky).putExtra("content_intent", contentIntent))
    }

    override fun onListenerDisconnected() {
        try { unregisterReceiver(mediaCommandReceiver) } catch (_: Exception) {}
        activeController = null
        super.onListenerDisconnected()
    }
}
