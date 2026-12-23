package com.motoplay.app.widget

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.motoplay.app.MainActivity
import com.motoplay.app.ride.RideRepo

/** Bildirim panelindeki hızlı ayar düğmesi: sürüş kaydını başlatır / bitirir. */
class RecordTile : TileService() {
    override fun onStartListening() = refresh(RideRepo.state.value.recording)

    private fun refresh(rec: Boolean) {
        val t = qsTile ?: return
        t.state = if (rec) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        t.label = if (rec) "Kaydı bitir" else "Sürüş kaydı"
        t.updateTile()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        val s = RideRepo.state.value
        if (s.serviceRunning) {
            RideRepo.send(if (s.recording) RideRepo.Command.StopRecording else RideRepo.Command.StartRecording)
            refresh(!s.recording)
            return
        }
        // Servis kapalıysa konum için uygulamanın öne gelmesi gerekir
        val i = Intent(this, MainActivity::class.java).putExtra("open", "record").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(PendingIntent.getActivity(this, 44, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        else @Suppress("DEPRECATION") startActivityAndCollapse(i)
    }
}
