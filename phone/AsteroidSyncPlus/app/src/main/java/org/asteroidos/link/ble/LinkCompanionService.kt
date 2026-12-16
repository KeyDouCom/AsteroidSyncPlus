package org.asteroidos.link.ble

import android.companion.AssociationInfo
import android.companion.CompanionDeviceService
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi

class LinkCompanionService : CompanionDeviceService() {

    @Suppress("DEPRECATION")
    override fun onDeviceAppeared(address: String) {
        Log.d(TAG, "Companion device appeared: $address")
        LinkForegroundService.triggerReconnect(this, direct = true)
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    override fun onDeviceAppeared(associationInfo: AssociationInfo) {
        Log.d(TAG, "Companion association appeared: ${associationInfo.deviceMacAddress}")
        LinkForegroundService.triggerReconnect(this, direct = true)
    }

    @Suppress("DEPRECATION")
    override fun onDeviceDisappeared(address: String) {
        Log.d(TAG, "Companion device disappeared: $address")
    }

    companion object {
        private const val TAG = "LinkCompanionService"
    }
}
