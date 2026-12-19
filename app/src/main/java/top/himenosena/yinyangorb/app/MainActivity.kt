package top.himenosena.yinyangorb.app

import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.provider.Settings
import androidx.core.view.WindowCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import top.himenosena.yinyangorb.core.settings.EdgeSide
import top.himenosena.yinyangorb.core.settings.OcrLanguage
import top.himenosena.yinyangorb.core.settings.OrbHeightSlot
import top.himenosena.yinyangorb.core.settings.SettingsSnapshot
import top.himenosena.yinyangorb.platform.syscap.AccessibilityAuthStatus
import top.himenosena.yinyangorb.platform.syscap.PermissionInspector
import top.himenosena.yinyangorb.ui.AuthState
import top.himenosena.yinyangorb.ui.HomeScreen
import top.himenosena.yinyangorb.ui.HomeUiState
import top.himenosena.yinyangorb.ui.SettingsScreen
import top.himenosena.yinyangorb.ui.theme.YinYangOrbTheme

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val darkTheme = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !darkTheme
            isAppearanceLightNavigationBars = !darkTheme
        }
        val container = (application as YinYangOrbApp).container
        setContent {
            val snapshot by container.settingsRepository.snapshots.collectAsStateWithLifecycle(
                initialValue = SettingsSnapshot.DEFAULT
            )
            val serviceConnected by container.serviceConnected.collectAsStateWithLifecycle()
            var homeState by remember { mutableStateOf(readHomeState()) }
            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner, serviceConnected) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        homeState = readHomeState()
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                homeState = readHomeState()
                onDispose {
                    lifecycleOwner.lifecycle.removeObserver(observer)
                }
            }

            YinYangOrbTheme {
                val navController = rememberNavController()
                NavHost(
                    navController = navController,
                    startDestination = "home",
                    modifier = Modifier
                        .fillMaxSize()
                        .safeDrawingPadding()
                ) {
                    composable("home") {
                        HomeScreen(
                            state = homeState,
                            onRequestAccessibility = { openAccessibilityEntry(homeState.accessibility) },
                            onRequestOverlay = { openOverlaySettings() },
                            onOpenSettings = { navController.navigate("settings") }
                        )
                    }
                    composable("settings") {
                        val saveFolderPicker = rememberLauncherForActivityResult(
                            ActivityResultContracts.OpenDocumentTree()
                        ) { uri ->
                            if (uri != null) {
                                try {
                                    val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or
                                        Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                                    contentResolver.takePersistableUriPermission(uri, flags)
                                } catch (_: Throwable) {
                                    // 某些提供方不支持持久化授权时仍尝试保存 URI
                                }
                                val displayName = queryTreeDisplayName(uri)
                                    ?: uri.lastPathSegment
                                    ?: "自定义文件夹"
                                lifecycleScope.launch {
                                    container.settingsRepository.update {
                                        it.copy(saveLocation = displayName, saveFolderUri = uri.toString())
                                    }
                                }
                            }
                        }
                        SettingsScreen(
                            snapshot = snapshot,
                            onSizeChange = { value ->
                                lifecycleScope.launch {
                                    container.settingsRepository.update { it.copy(sizePercent = value) }
                                }
                            },
                            onRatioChange = { value ->
                                lifecycleScope.launch {
                                    container.settingsRepository.update { it.copy(ratioPercent = value) }
                                }
                            },
                            onAlphaChange = { value ->
                                lifecycleScope.launch {
                                    container.settingsRepository.update { it.copy(alphaPercent = value) }
                                }
                            },
                            onSideChange = { value: EdgeSide ->
                                lifecycleScope.launch {
                                    container.settingsRepository.update { it.copy(side = value) }
                                }
                            },
                            onHeightChange = { value: OrbHeightSlot ->
                                lifecycleScope.launch {
                                    container.settingsRepository.update { it.copy(height = value) }
                                }
                            },
                            onSaveLocationClick = {
                                try {
                                    saveFolderPicker.launch(null)
                                } catch (_: Throwable) {
                                    // 无可用系统文件夹选择器时忽略
                                }
                            },
                            onOcrLanguageChange = { value: OcrLanguage ->
                                lifecycleScope.launch {
                                    container.settingsRepository.update { it.copy(ocrLanguage = value) }
                                }
                            },
                            onBack = { navController.popBackStack() }
                        )
                    }
                }
            }
        }
    }

    private fun queryTreeDisplayName(uri: Uri): String? {
        return try {
            val docUri = DocumentsContract.buildDocumentUriUsingTree(
                uri,
                DocumentsContract.getTreeDocumentId(uri)
            )
            contentResolver.query(
                docUri,
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun readHomeState(): HomeUiState {
        val accessibility = when (PermissionInspector.accessibilityStatus(this)) {
            AccessibilityAuthStatus.ENABLED -> AuthState.GRANTED
            AccessibilityAuthStatus.DISABLED -> AuthState.NOT_GRANTED
            AccessibilityAuthStatus.RESTRICTED -> AuthState.RESTRICTED
        }
        return HomeUiState(
            accessibility = accessibility,
            overlayGranted = PermissionInspector.isOverlayGranted(this)
        )
    }

    private fun openAccessibilityEntry(status: AuthState) {
        if (status == AuthState.RESTRICTED) {
            openAppDetailsSettings()
            return
        }
        try {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        } catch (_: Throwable) {
            openAppDetailsSettings()
        }
    }

    private fun openOverlaySettings() {
        try {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
        } catch (_: Throwable) {
            openAppDetailsSettings()
        }
    }

    private fun openAppDetailsSettings() {
        try {
            val intent = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
        } catch (_: Throwable) {
            try {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            } catch (_: Throwable) {
                // 无可用设置页时静默
            }
        }
    }
}
