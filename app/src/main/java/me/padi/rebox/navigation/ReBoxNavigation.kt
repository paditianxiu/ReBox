package me.padi.rebox.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import me.padi.rebox.feature.hex.HexEditorScreen
import me.padi.rebox.feature.home.HomeScreen

@Composable
fun ReBoxNavigation() {
    val backStack = remember { mutableStateListOf<ReBoxRoute>(ReBoxRoute.Home) }

    NavDisplay(
        backStack = backStack,
        onBack = {
            if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
        },
        entryProvider = entryProvider<ReBoxRoute> {
            entry<ReBoxRoute.Home> {
                HomeScreen(
                    onOpenHexEditor = {
                        if (backStack.lastOrNull() != ReBoxRoute.HexEditor) {
                            backStack.add(ReBoxRoute.HexEditor)
                        }
                    }
                )
            }
            entry<ReBoxRoute.HexEditor> {
                HexEditorScreen(
                    onBack = {
                        if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
                    }
                )
            }
        }
    )
}
