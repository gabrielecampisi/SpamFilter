package com.spamfilter.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.flow.StateFlow
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/**
 * Crea una proprietà locale letta e scritta sullo StateFlow del ViewModel.
 * Serve a mantenere lo stato dei form nel ViewModel senza duplicarlo nella schermata.
 */
@Composable
fun <S, T> bindState(
    flow: StateFlow<S>,
    update: ((S) -> S) -> Unit,
    selector: (S) -> T,
    setter: (S, T) -> S
): ReadWriteProperty<Any?, T> {
    val snapshot = flow.collectAsState()
    return object : ReadWriteProperty<Any?, T> {
        override fun getValue(thisRef: Any?, property: KProperty<*>): T =
            selector(snapshot.value)

        override fun setValue(thisRef: Any?, property: KProperty<*>, value: T) {
            update { setter(it, value) }
        }
    }
}
