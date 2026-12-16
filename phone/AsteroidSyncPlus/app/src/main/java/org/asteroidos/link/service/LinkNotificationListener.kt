package org.asteroidos.link.service

import android.app.KeyguardManager
import android.app.Notification
import android.content.Context
import android.os.PowerManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import org.asteroidos.link.AsteroidLinkApp
import org.asteroidos.link.ble.LinkForegroundService
import org.asteroidos.link.data.NotificationHistoryItem

class LinkNotificationListener : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val pkg = sbn.packageName ?: return
        if (pkg == packageName) return
        if (sbn.isOngoing) return

        val prefs = AsteroidLinkApp.instance.prefs
        val state = prefs.state.value
        if (state.watchMac.isBlank()) return
        if (state.muteAllNotifications) return
        if (!prefs.isPackageAllowed(pkg)) return

        // Respect "Mute when phone unlocked"
        if (state.muteWhenPhoneUnlocked && isPhoneUnlockedAndInteractive()) {
            return
        }

        val notif = sbn.notification ?: return
        if ((notif.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

        val extras = notif.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString()?.trim().orEmpty()
        if (title.isEmpty() && text.isEmpty()) return

        val appName = runCatching {
            val info = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(info).toString()
        }.getOrDefault(pkg.substringAfterLast('.'))

        val vib = prefs.getVibrationForApp(pkg)
        val isPrivate = prefs.isPackagePrivate(pkg)
        val watchSummary = if (isPrivate) "New notification" else title.ifEmpty { appName }
        val watchBody = if (isPrivate) "Open phone to view" else text

        prefs.addHistory(
            NotificationHistoryItem(
                timestamp = System.currentTimeMillis(),
                packageName = pkg,
                appName = appName,
                summary = watchSummary,
                body = watchBody
            )
        )

        LinkForegroundService.sendNotification(
            context = this,
            id = sbn.id,
            packageName = pkg,
            appName = appName,
            summary = watchSummary,
            body = watchBody,
            vibration = vib
        )
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn == null || sbn.packageName == packageName) return
        if (AsteroidLinkApp.instance.prefs.state.value.watchMac.isBlank()) return
        LinkForegroundService.removeNotification(this, sbn.id)
    }

    private fun isPhoneUnlockedAndInteractive(): Boolean {
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val screenOn = pm?.isInteractive == true
        val locked = km?.isKeyguardLocked == true
        return screenOn && !locked
    }
}
