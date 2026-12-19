package com.spamfilter.app.ui

import androidx.compose.runtime.Composable
import androidx.lifecycle.ViewModel
import com.spamfilter.app.data.RuleEntry
import com.spamfilter.app.data.RuleType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.properties.ReadWriteProperty

data class PendingConflict(
    val pattern: String,
    val label: String,
    val conflict: RuleEntry,
    val otherListTitle: String
)

data class ListUiState(
    val rules: List<RuleEntry> = emptyList(),
    val number: String = "",
    val label: String = "",
    val query: String = "",
    val ruleType: RuleType = RuleType.EXACT,
    val editingId: Long? = null,
    val example: String = "",
    val showImport: Boolean = false,
    val importText: String = "",
    val importing: Boolean = false,
    val pendingConflict: PendingConflict? = null,
    val lastDeleted: RuleEntry? = null
)

class ListViewModel : ViewModel() {
    private val _state = MutableStateFlow(ListUiState())
    val state: StateFlow<ListUiState> = _state.asStateFlow()

    fun update(transform: (ListUiState) -> ListUiState) {
        _state.update(transform)
    }

    @Composable
    fun <T> bind(
        selector: (ListUiState) -> T,
        setter: (ListUiState, T) -> ListUiState
    ): ReadWriteProperty<Any?, T> = bindState(state, { update(it) }, selector, setter)
}
