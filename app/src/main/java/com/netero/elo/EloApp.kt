package com.netero.elo

import android.app.Application
import com.netero.elo.ui.AppSettings
import com.netero.elo.util.Notifications
import org.osmdroid.config.Configuration
import java.io.File

class EloApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // OpenStreetMap: identifica o app e guarda os "pedaços" do mapa no cache do próprio app
        val osm = Configuration.getInstance()
        osm.setUserAgentValue(packageName)
        val base = File(cacheDir, "osmdroid")
        osm.setOsmdroidBasePath(base)
        osm.setOsmdroidTileCache(File(base, "tiles"))

        Notifications.createChannels(this)
        AppSettings.load(this)
    }
}
