package com.motoplay.app

import android.app.Application
import com.motoplay.app.data.Store
import com.motoplay.app.ride.RideService
import com.motoplay.app.util.Speaker
import org.osmdroid.config.Configuration
import java.io.File

class MotoPlayApp : Application() {
    companion object { lateinit var instance: MotoPlayApp }
    override fun onCreate() {
        super.onCreate()
        instance = this
        Store.init(this)
        com.motoplay.app.ui.theme.MotoFonts.load(this)
        RideService.createChannels(this)
        Speaker.init(this)
        com.motoplay.app.ride.Telemetry.start()
        com.motoplay.app.net.GroupRide.resume()
        com.motoplay.app.work.DailyWorker.schedule(this)
        Configuration.getInstance().apply {
            userAgentValue = "MotoPlay/5.0 (Android; MGLabs by Mahsun)"
            osmdroidBasePath = File(cacheDir, "osm")
            osmdroidTileCache = File(cacheDir, "osm/tiles")
            tileFileSystemCacheMaxBytes = 300L * 1024 * 1024
        }
    }
}
