package com.motoplay.app

import android.app.Application
import com.motoplay.app.data.Store
import com.motoplay.app.ride.RideService
import com.motoplay.app.util.Speaker
import org.osmdroid.config.Configuration
import java.io.File

class MotoPlayApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        com.motoplay.app.ui.theme.MotoFonts.load(this)
        RideService.createChannels(this)
        Speaker.init(this)
        Configuration.getInstance().apply {
            userAgentValue = "MotoPlay/1.0"
            osmdroidBasePath = File(cacheDir, "osm")
            osmdroidTileCache = File(cacheDir, "osm/tiles")
            tileFileSystemCacheMaxBytes = 300L * 1024 * 1024
        }
    }
}
