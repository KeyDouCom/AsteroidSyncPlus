package org.asteroidos.link

import android.app.Application
import org.asteroidos.link.data.LinkPreferences

class AsteroidLinkApp : Application() {
    lateinit var prefs: LinkPreferences
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        prefs = LinkPreferences(this)
    }

    companion object {
        lateinit var instance: AsteroidLinkApp
            private set
    }
}
