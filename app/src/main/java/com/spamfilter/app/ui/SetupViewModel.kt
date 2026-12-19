package com.spamfilter.app.ui

import android.Manifest
import android.app.Application
import android.app.role.RoleManager
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import androidx.compose.runtime.Composable
import androidx.lifecycle.AndroidViewModel
import com.spamfilter.app.R
import com.spamfilter.app.data.Prefs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.properties.ReadWriteProperty

data class SetupUiState(
    val step: Int = 0,
    val notifGranted: Boolean = false,
    val contactsGranted: Boolean = false,
    val roleHeld: Boolean = false,
    val batteryOk: Boolean = false,
    val busy: Boolean = false,
    val dbMessage: String = "",
    val dbOk: Boolean? = null,
    val online: Boolean = false,
    val quietto: String = "",
    val phoneblock: String = ""
)

class SetupViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = Prefs(app)
    private val roleManager = app.getSystemService(RoleManager::class.java)
    private val powerManager = app.getSystemService(PowerManager::class.java)

    private val _state = MutableStateFlow(
        SetupUiState(
            dbMessage = if (prefs.dbCount > 0) {
                app.getString(R.string.wiz_db_present, formatCount(prefs.dbCount))
            } else "",
            online = prefs.onlineLookup,
            quietto = prefs.quiettoKey,
            phoneblock = prefs.phoneblockToken
        )
    )
    val state: StateFlow<SetupUiState> = _state.asStateFlow()

    fun update(transform: (SetupUiState) -> SetupUiState) {
        _state.update(transform)
    }

    fun refresh() {
        val ctx = getApplication<Application>()
        val notif = Build.VERSION.SDK_INT < 33 ||
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        val contacts = ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED
        val role = roleManager.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)
        val battery = powerManager.isIgnoringBatteryOptimizations(ctx.packageName)
        update {
            it.copy(
                notifGranted = notif,
                contactsGranted = contacts,
                roleHeld = role,
                batteryOk = battery
            )
        }
    }

    @Composable
    fun <T> bind(
        selector: (SetupUiState) -> T,
        setter: (SetupUiState, T) -> SetupUiState
    ): ReadWriteProperty<Any?, T> = bindState(state, { update(it) }, selector, setter)
}
