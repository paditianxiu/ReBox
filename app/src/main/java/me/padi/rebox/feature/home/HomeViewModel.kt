package me.padi.rebox.feature.home

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class HomeViewModel : ViewModel() {
    private val _selectedTab = MutableStateFlow(HomeTab.FEATURES)
    val selectedTab: StateFlow<HomeTab> = _selectedTab.asStateFlow()

    fun selectTab(tab: HomeTab) {
        _selectedTab.value = tab
    }
}

enum class HomeTab {
    FEATURES,
    ABOUT
}
