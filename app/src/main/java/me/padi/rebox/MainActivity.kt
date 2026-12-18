package me.padi.rebox

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import me.padi.rebox.navigation.ReBoxNavigation
import me.padi.rebox.ui.theme.ReBoxTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ReBoxTheme {
                ReBoxNavigation()
            }
        }
    }
}
