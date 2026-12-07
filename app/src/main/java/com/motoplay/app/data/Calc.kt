package com.motoplay.app.data

import java.util.Calendar

object Calc {
    data class FuelStats(
        val avgL100: Float?,
        val costPerKm: Float?,
        val totalSpent: Float,
        val totalLiters: Float,
        val monthSpent: Float,
        val lastFill: FuelEntry?,
        val avgPricePerL: Float?,
    )

    fun fuel(entries: List<FuelEntry>): FuelStats {
        val sorted = entries.sortedBy { it.odoKm }
        val totalSpent = sorted.sumOf { it.price.toDouble() }.toFloat()
        val totalLiters = sorted.sumOf { it.liters.toDouble() }.toFloat()
        val fulls = sorted.indices.filter { sorted[it].full }
        var avg: Float? = null
        var cpk: Float? = null
        if (fulls.size >= 2) {
            val a = fulls.first(); val b = fulls.last()
            val dist = sorted[b].odoKm - sorted[a].odoKm
            if (dist > 0) {
                val liters = (a + 1..b).sumOf { sorted[it].liters.toDouble() }
                val money = (a + 1..b).sumOf { sorted[it].price.toDouble() }
                avg = (liters / dist * 100).toFloat()
                cpk = (money / dist).toFloat()
            }
        }
        val cal = Calendar.getInstance()
        val m = cal.get(Calendar.MONTH); val y = cal.get(Calendar.YEAR)
        val monthSpent = sorted.filter {
            val c = Calendar.getInstance().apply { timeInMillis = it.time }
            c.get(Calendar.MONTH) == m && c.get(Calendar.YEAR) == y
        }.sumOf { it.price.toDouble() }.toFloat()
        val ppl = if (totalLiters > 0) totalSpent / totalLiters else null
        return FuelStats(avg, cpk, totalSpent, totalLiters, monthSpent, entries.maxByOrNull { it.time }, ppl)
    }

    /** Tahmini kalan menzil (km). */
    fun rangeKm(tank: Float, stats: FuelStats, odoNow: Double): Float? {
        val avg = stats.avgL100 ?: return null
        val last = stats.lastFill ?: return null
        if (!last.full || avg <= 0f) return null
        val full = tank * 100f / avg
        return (full - (odoNow - last.odoKm).toFloat()).coerceAtLeast(0f)
    }

    data class MaintStatus(val item: MaintItem, val kmLeft: Double?, val daysLeft: Int?, val never: Boolean) {
        val due: Boolean get() = !never && ((kmLeft != null && kmLeft <= 0) || (daysLeft != null && daysLeft <= 0))
        val soon: Boolean get() = !never && !due && ((kmLeft != null && kmLeft < 300) || (daysLeft != null && daysLeft < 14))
        /** 0 = yeni yapıldı, 1 = vakti geldi */
        val progress: Float get() {
            if (never) return 0f
            val a = if (kmLeft != null && item.intervalKm > 0) 1f - (kmLeft / item.intervalKm).toFloat() else 0f
            val b = if (daysLeft != null && item.intervalDays > 0) 1f - daysLeft.toFloat() / item.intervalDays else 0f
            return maxOf(a, b).coerceIn(0f, 1f)
        }
    }

    fun maint(item: MaintItem, odoNow: Double, now: Long = System.currentTimeMillis()): MaintStatus {
        if (item.lastTime == 0L) return MaintStatus(item, null, null, true)
        val km = if (item.intervalKm > 0) item.intervalKm - (odoNow - item.lastKm) else null
        val days = if (item.intervalDays > 0) (item.intervalDays - (now - item.lastTime) / 86_400_000L).toInt() else null
        return MaintStatus(item, km, days, false)
    }

    data class Period(val km: Double, val rides: Int, val movingMs: Long, val maxSpeed: Float)

    fun period(trips: List<TripSummary>, days: Int): Period {
        val since = System.currentTimeMillis() - days * 86_400_000L
        val t = trips.filter { it.start >= since && !it.imported }
        return Period(t.sumOf { it.distanceM } / 1000.0, t.size, t.sumOf { it.movingMs }, t.maxOfOrNull { it.maxSpeed } ?: 0f)
    }
}
