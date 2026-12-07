package com.motoplay.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.motoplay.app.MainActivity
import com.motoplay.app.R
import com.motoplay.app.data.Calc
import com.motoplay.app.data.Store
import java.util.Calendar
import kotlin.math.roundToInt

/** Ana ekran widget'ı: kilometre, bugün/7 gün, yaklaşan bakım ve hızlı başlatma. */
class HomeWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        Store.init(ctx)
        ids.forEach { mgr.updateAppWidget(it, views(ctx)) }
    }

    companion object {
        fun updateAll(ctx: Context) = runCatching {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, HomeWidget::class.java))
            if (ids.isNotEmpty()) { val v = views(ctx); ids.forEach { mgr.updateAppWidget(it, v) } }
        }

        private fun open(ctx: Context, code: Int, screen: String?): PendingIntent {
            val i = Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            if (screen != null) i.putExtra("open", screen)
            return PendingIntent.getActivity(ctx, code, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }

        private fun views(ctx: Context): RemoteViews {
            val st = Store.settings.value
            val trips = Store.trips.value.filter { !it.id.startsWith("gpx") }
            val v = RemoteViews(ctx.packageName, R.layout.widget_home)
            val c = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0) }
            val today = trips.filter { it.start >= c.timeInMillis }.sumOf { it.distanceM } / 1000
            val week = trips.filter { it.start >= System.currentTimeMillis() - 7 * 86_400_000L }.sumOf { it.distanceM } / 1000
            val odo = Store.odometerKm()
            v.setTextViewText(R.id.w_bike, listOf(st.bikeName, st.bikeModel).filter { it.isNotBlank() }.joinToString(" • "))
            v.setTextViewText(R.id.w_odo, "%,d km".format(odo.roundToInt()).replace(',', '.'))
            v.setTextViewText(R.id.w_today, if (today < 10) "%.1f".format(today) else today.roundToInt().toString())
            v.setTextViewText(R.id.w_week, week.roundToInt().toString())
            // en acil durum: belge > bakım > son sürüş
            val doc = st.docs.minByOrNull { it.expiry }?.let { d -> d to ((d.expiry - System.currentTimeMillis()) / 86_400_000L).toInt() }
            val maint = Store.maint.value.map { it to Calc.maint(it, odo) }.firstOrNull { it.second.due }
            val info = when {
                doc != null && doc.second <= 30 -> "${doc.first.name}: ${if (doc.second < 0) "süresi doldu" else "${doc.second} gün"}"
                maint != null -> "${maint.first.name} zamanı"
                trips.isNotEmpty() -> "Son sürüş %.0f km".format(trips.first().distanceM / 1000)
                else -> "Hazır"
            }
            v.setTextViewText(R.id.w_info, info)
            v.setOnClickPendingIntent(R.id.w_root, open(ctx, 30, null))
            v.setOnClickPendingIntent(R.id.w_go, open(ctx, 31, "record"))
            v.setOnClickPendingIntent(R.id.w_nav, open(ctx, 32, "nav"))
            return v
        }
    }
}
