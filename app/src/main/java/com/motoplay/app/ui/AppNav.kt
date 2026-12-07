package com.motoplay.app.ui

import androidx.compose.runtime.staticCompositionLocalOf
import com.motoplay.app.net.OsmApi

sealed interface Screen {
    data object Apps : Screen
    data object Navigation : Screen
    data class Nearby(val kind: OsmApi.PoiKind = OsmApi.PoiKind.FUEL) : Screen
    data object Music : Screen
    data object Trips : Screen
    data class TripDetail(val id: String) : Screen
    data object Fuel : Screen
    data object Maintenance : Screen
    data object Emergency : Screen
    data object Contacts : Screen
    data object Themes : Screen
    data object Layout : Screen
    data object Settings : Screen
    data object Bike : Screen
    data object Hud : Screen
    data object Permissions : Screen
    data object Performance : Screen
    data object About : Screen
    data object Quick : Screen
    data object Backup : Screen
    data object Drive : Screen
    data object Weather : Screen
    data object Notifications : Screen
    data object NotifApps : Screen
    data object BikeEdit : Screen
    data class ThemeEditor(val id: String?) : Screen
    data object Group : Screen
    data object Stats : Screen
    data object Expenses : Screen
    data object Docs : Screen
}

class AppActions(
    val open: (Screen) -> Unit,
    val back: () -> Unit,
    val voice: () -> Unit,
    val enterEdit: () -> Unit,
    val goPage: (Int) -> Unit,
)

val LocalActions = staticCompositionLocalOf { AppActions({}, {}, {}, {}, {}) }
