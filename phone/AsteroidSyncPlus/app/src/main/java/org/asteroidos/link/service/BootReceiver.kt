package org.asteroidos.link.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import org.asteroidos.link.AsteroidLinkApp
import org.asteroidos.link.ble.LinkForegroundService

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            val prefs = AsteroidLinkApp.instance.prefs.state.value
            if (prefs.autoReconnectOnBoot && prefs.watchMac.isNotBlank()) {
                LinkForegroundService.triggerReconnect(context, direct = false)
            }
        }
    }
}
