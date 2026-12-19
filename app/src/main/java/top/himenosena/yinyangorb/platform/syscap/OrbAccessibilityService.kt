package top.himenosena.yinyangorb.platform.syscap

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.os.SystemClock
import android.telephony.TelephonyManager
import android.view.accessibility.AccessibilityEvent
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import top.himenosena.yinyangorb.app.YinYangOrbApp
import top.himenosena.yinyangorb.core.common.RectD
import top.himenosena.yinyangorb.core.session.OrbSession
import top.himenosena.yinyangorb.core.session.ResetSource
import top.himenosena.yinyangorb.core.settings.SettingsSnapshot
import top.himenosena.yinyangorb.platform.overlay.BallTouchHandler
import top.himenosena.yinyangorb.platform.overlay.OverlayManager
import top.himenosena.yinyangorb.platform.port.ResultAction
import top.himenosena.yinyangorb.platform.storage.PlatformStoragePort

/**
 * 常驻宿主（MD-6 / MD-7）：
 * 连接幂等建窗、前台窗口变化采集、配置变化/熄屏/来电复位、无上层显示权限时不显示任何窗口。
 */
class OrbAccessibilityService : AccessibilityService() {

    private var serviceScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var connected = false
    private var currentSettings: SettingsSnapshot? = null
    private var session: OrbSession? = null
    private var overlayManager: OverlayManager? = null
    private var capturePort: SystemCapabilityPort? = null
    private var storagePort: PlatformStoragePort? = null
    private var tickerJob: Job? = null
    private var permissionTickCounter = 0
    private var volumeTickCounter = 0
    private var lastVolumePanelBounds: RectD? = null
    private var screenReceiver: BroadcastReceiver? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        handleConnected()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val type = event.eventType
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val pkg = event.packageName?.toString() ?: ""
            if (pkg.isNotEmpty() && pkg != packageName) {
                overlayManager?.dispatchForegroundChanged(pkg)
            }
        }
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || type == AccessibilityEvent.TYPE_WINDOWS_CHANGED) {
            refreshVolumePanelBounds()
        }
    }

    override fun onInterrupt() {
        session?.onSystemEvent(ResetSource.ACTION_CANCEL)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val active = session
        if (active != null) {
            active.onSystemEvent(ResetSource.ROTATION)
            active.refreshSystemState()
        }
    }

    override fun onUnbind(intent: Intent?): Boolean {
        handleDisconnected()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        handleDisconnected()
        super.onDestroy()
    }

    private fun handleConnected() {
        if (connected) return
        connected = true
        serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val container = (application as YinYangOrbApp).container
        container.serviceConnected.value = true
        registerSystemReceivers()
        val repository = container.settingsRepository
        serviceScope.launch {
            launch {
                repository.snapshots.collect { snapshot ->
                    currentSettings = snapshot
                    val active = session
                    if (active != null) {
                        active.onSettingsChanged(snapshot)
                    } else {
                        tryStartOverlay(snapshot)
                    }
                }
            }
            tickerJob = launch {
                while (isActive) {
                    session?.onTick(SystemClock.uptimeMillis())
                    checkOverlayPermissionState()
                    refreshVolumePanelBoundsIfDue()
                    delay(TICK_INTERVAL_MS)
                }
            }
        }
    }

    private fun handleDisconnected() {
        if (!connected) return
        connected = false
        val container = (application as YinYangOrbApp).container
        container.serviceConnected.value = false
        unregisterSystemReceivers()
        serviceScope.cancel()
        tearDownOverlay(source = ResetSource.SERVICE_DISCONNECT, notifySession = true)
        tickerJob = null
        currentSettings = null
    }

    private fun tryStartOverlay(snapshot: SettingsSnapshot) {
        if (session != null) return
        if (!PermissionInspector.isOverlayGranted(this)) return
        val manager = OverlayManager(this)
        val capture = SystemCapabilityPort(this)
        val storage = PlatformStoragePort(this)
        val newSession = OrbSession(snapshot, capture, manager, storage)
        manager.setResultActionHandler { action: ResultAction ->
            serviceScope.launch { session?.onResultAction(action) }
        }
        manager.ballTouchHandler = object : BallTouchHandler {
            override fun onDown(xDp: Float, yDp: Float, timeMs: Long): Boolean =
                newSession.onPointerDown(xDp, yDp, timeMs)

            override fun onMove(xDp: Float, yDp: Float, timeMs: Long) {
                newSession.onPointerMove(xDp, yDp, timeMs)
            }

            override fun onUp(xDp: Float, yDp: Float, timeMs: Long) {
                serviceScope.launch { newSession.onPointerUp(xDp, yDp, timeMs) }
            }

            override fun onCancel() {
                newSession.onPointerCancel()
            }
        }
        manager.initialize()
        newSession.start()
        overlayManager = manager
        capturePort = capture
        storagePort = storage
        session = newSession
        lastVolumePanelBounds = null
        refreshVolumePanelBounds()
    }

    private fun refreshVolumePanelBoundsIfDue() {
        volumeTickCounter++
        if (volumeTickCounter % VOLUME_CHECK_INTERVAL_TICKS == 0) {
            refreshVolumePanelBounds()
        }
    }

    private fun refreshVolumePanelBounds() {
        val manager = overlayManager ?: return
        val density = resources.displayMetrics.density.coerceAtLeast(0.1f)
        val bounds = VolumePanelDetector.detectBoundsDp(this, density)
        if (bounds != lastVolumePanelBounds) {
            lastVolumePanelBounds = bounds
            manager.setVolumePanelBounds(bounds)
        }
    }

    private fun checkOverlayPermissionState() {
        permissionTickCounter++
        if (permissionTickCounter % PERMISSION_CHECK_INTERVAL_TICKS != 0) return
        val granted = PermissionInspector.isOverlayGranted(this)
        if (granted && session == null) {
            currentSettings?.let { tryStartOverlay(it) }
        } else if (!granted && session != null) {
            tearDownOverlay(source = ResetSource.SERVICE_DISCONNECT, notifySession = true)
        }
    }

    private fun tearDownOverlay(source: ResetSource, notifySession: Boolean) {
        val active = session
        if (active != null && notifySession) {
            runCatching { active.onSystemEvent(source) }
        }
        runCatching { capturePort?.close() }
        runCatching { overlayManager?.destroy() }
        session = null
        overlayManager = null
        capturePort = null
        storagePort = null
        lastVolumePanelBounds = null
    }

    private fun registerSystemReceivers() {
        if (screenReceiver != null) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_SCREEN_OFF -> session?.onSystemEvent(ResetSource.SCREEN_OFF)
                    ACTION_PHONE_STATE -> {
                        val state = intent.getStringExtra(EXTRA_STATE)
                        if (state == TelephonyManager.CALL_STATE_RINGING.toString()) {
                            session?.onSystemEvent(ResetSource.PHONE_CALL)
                        }
                    }
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(ACTION_PHONE_STATE)
        }
        try {
            ContextCompat.registerReceiver(this, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            screenReceiver = receiver
        } catch (_: Throwable) {
            screenReceiver = null
        }
    }

    private fun unregisterSystemReceivers() {
        val receiver = screenReceiver ?: return
        screenReceiver = null
        runCatching { unregisterReceiver(receiver) }
    }

    companion object {
        private const val TICK_INTERVAL_MS = 50L
        private const val PERMISSION_CHECK_INTERVAL_TICKS = 20
        private const val VOLUME_CHECK_INTERVAL_TICKS = 10
        private const val ACTION_PHONE_STATE = "android.intent.action.PHONE_STATE"
        private const val EXTRA_STATE = "state"
    }
}
