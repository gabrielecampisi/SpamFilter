package com.spamfilter.app.ui

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import com.spamfilter.app.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class MainTab(
    @StringRes val labelRes: Int,
    @StringRes val titleRes: Int
) {
    HOME(R.string.nav_home, R.string.home_title),
    ACTIVITY(R.string.nav_activity, R.string.nav_activity),
    LISTS(R.string.nav_lists, R.string.nav_lists),
    STATS(R.string.nav_stats, R.string.stats_title),
    SETTINGS(R.string.nav_settings, R.string.settings_title)
}

/** Stato di navigazione e refresh condiviso dell'app. */
class MainViewModel : ViewModel() {
    private val _tab = MutableStateFlow(MainTab.HOME)
    val tab: StateFlow<MainTab> = _tab.asStateFlow()

    private val _refresh = MutableStateFlow(0)
    val refresh: StateFlow<Int> = _refresh.asStateFlow()

    fun selectTab(tab: MainTab) {
        _tab.value = tab
    }

    fun notifyChanged() {
        _refresh.value = _refresh.value + 1
    }
}
