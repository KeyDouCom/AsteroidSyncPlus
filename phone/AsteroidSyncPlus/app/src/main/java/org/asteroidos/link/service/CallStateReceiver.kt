package org.asteroidos.link.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telephony.TelephonyManager
import org.asteroidos.link.AsteroidLinkApp
import org.asteroidos.link.ble.LinkForegroundService

class CallStateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return
        val prefs = AsteroidLinkApp.instance.prefs.state.value
        if (!prefs.incomingCallAlerts || prefs.watchMac.isBlank()) return

        val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE) ?: return
        when (state) {
            TelephonyManager.EXTRA_STATE_RINGING -> {
                @Suppress("DEPRECATION")
                val number = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)
                val caller = if (!number.isNullOrBlank()) number else "Incoming call"
                LinkForegroundService.sendNotification(
                    context = context,
                    id = CALL_NOTIF_ID,
                    packageName = "android.phone.call",
                    appName = "Phone",
                    summary = "Incoming Call",
                    body = caller,
                    vibration = "ringtone"
                )
            }
            TelephonyManager.EXTRA_STATE_IDLE,
            TelephonyManager.EXTRA_STATE_OFFHOOK -> {
                LinkForegroundService.removeNotification(context, CALL_NOTIF_ID)
            }
        }
    }

    companion object {
        private const val CALL_NOTIF_ID = 990011
    }
}
