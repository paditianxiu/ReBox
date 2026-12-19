package me.padi.rebox.navigation

import androidx.navigation3.runtime.NavKey

sealed interface ReBoxRoute : NavKey {
    data object Home : ReBoxRoute
    data object HexEditor : ReBoxRoute
    data object SoInspector : ReBoxRoute
}
