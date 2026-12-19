package com.spamfilter.app.ui

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.spamfilter.app.R
import com.spamfilter.app.data.Prefs

class MainActivity : ComponentActivity() {
    private val openSection = mutableStateOf(-1)

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleOpenSection(intent)
    }

    private fun handleOpenSection(intent: android.content.Intent?) {
        val sec = intent?.getIntExtra(EXTRA_OPEN_SECTION, -1) ?: -1
        if (sec >= 0) {
            openSection.value = sec
            intent?.removeExtra(EXTRA_OPEN_SECTION)
        }
    }

    companion object {
        const val EXTRA_OPEN_SECTION = "open_section"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        handleOpenSection(intent)
        setContent {
            val prefs = remember { Prefs(this) }
            var themeMode by remember { mutableStateOf(prefs.themeMode) }
            DisposableEffect(Unit) {
                val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                    if (key == "theme_mode") themeMode = prefs.themeMode
                }
                val sp = getSharedPreferences("settings", MODE_PRIVATE)
                sp.registerOnSharedPreferenceChangeListener(listener)
                onDispose { sp.unregisterOnSharedPreferenceChangeListener(listener) }
            }
            val dark = when (themeMode) {
                "light" -> false
                "dark", "amoled" -> true
                else -> androidx.compose.foundation.isSystemInDarkTheme()
            }
            SpamFilterTheme(darkTheme = dark, amoled = themeMode == "amoled") {
                MainScreen(openSection)
            }
        }
    }
}

private fun tabIcon(tab: MainTab): ImageVector = when (tab) {
    MainTab.HOME -> Icons.Filled.Home
    MainTab.ACTIVITY -> Icons.Filled.Call
    MainTab.LISTS -> Icons.Filled.Lock
    MainTab.STATS -> Icons.Filled.Star
    MainTab.SETTINGS -> Icons.Filled.Settings
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainScreen(openSection: androidx.compose.runtime.MutableState<Int>) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    val mainViewModel: MainViewModel = viewModel()
    val tab by mainViewModel.tab.collectAsState()
    val refresh by mainViewModel.refresh.collectAsState()
    val onChanged: () -> Unit = { mainViewModel.notifyChanged() }

    var showWizard by rememberSaveable { mutableStateOf(!prefs.wizardDone) }
    if (showWizard) {
        SetupWizard(onFinish = { showWizard = false })
        return
    }
    var settingsSection by rememberSaveable { mutableStateOf<Int?>(null) }
    var showStatus by rememberSaveable { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(openSection.value) {
        val sec = openSection.value
        if (sec >= 0) {
            mainViewModel.selectTab(MainTab.SETTINGS)
            settingsSection = sec
            openSection.value = -1
        }
    }

    Scaffold(
        modifier = Modifier.imePadding(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                modifier = Modifier.background(
                    Brush.horizontalGradient(
                        listOf(Color(0xFF12263C), BrandNavy, Color(0xFF1C4A4B))
                    )
                ),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            painter = painterResource(R.drawable.ic_shield),
                            contentDescription = null,
                            tint = BrandGreenLight,
                            modifier = Modifier.size(26.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            stringResource(tab.titleRes),
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    titleContentColor = Color.White
                )
            )
        },
        bottomBar = {
            Column {
                HorizontalDivider(
                    thickness = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
                )
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface,
                    tonalElevation = 0.dp
                ) {
                    for (item in MainTab.values()) {
                        NavigationBarItem(
                            selected = tab == item,
                            onClick = {
                                showStatus = false
                                if (item == MainTab.SETTINGS && tab != MainTab.SETTINGS) {
                                    settingsSection = null
                                }
                                mainViewModel.selectTab(item)
                            },
                            icon = { Icon(tabIcon(item), contentDescription = stringResource(item.labelRes)) },
                            label = {
                                Text(
                                    stringResource(item.labelRes),
                                    fontSize = 10.sp,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            },
                            colors = NavigationBarItemDefaults.colors(
                                indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        )
                    }
                }
            }
        }
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (tab) {
                MainTab.HOME -> {
                    if (showStatus) {
                        Column(Modifier.fillMaxSize()) {
                            OutlinedButton(
                                onClick = { showStatus = false },
                                modifier = Modifier
                                    .padding(horizontal = 16.dp, vertical = 8.dp)
                            ) { Text("← " + stringResource(R.string.home_title)) }
                            StatusScreen(refresh, onChanged)
                        }
                    } else {
                        HomeScreen(
                            refresh = refresh,
                            onOpenActivity = { mainViewModel.selectTab(MainTab.ACTIVITY) },
                            onOpenStatus = { showStatus = true },
                            onChanged = onChanged
                        )
                    }
                }
                MainTab.ACTIVITY -> CallsScreen(refresh, onChanged)
                MainTab.LISTS -> ListsScreen(refresh, onChanged)
                MainTab.STATS -> StatsScreen(refresh)
                MainTab.SETTINGS -> {
                    val section = settingsSection
                    if (section == null) {
                        SettingsHubScreen(onOpen = { settingsSection = it })
                    } else {
                        SettingsScreen(
                            refresh = refresh,
                            onChanged = onChanged,
                            onOpenWizard = {
                                prefs.wizardDone = false
                                showWizard = true
                            },
                            initialSection = section,
                            onBack = { settingsSection = null }
                        )
                    }
                }
            }
        }
    }
}
