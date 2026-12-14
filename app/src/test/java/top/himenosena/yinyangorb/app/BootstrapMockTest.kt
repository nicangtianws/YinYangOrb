package top.himenosena.yinyangorb.app

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Test
import top.himenosena.yinyangorb.core.session.OrbSession
import top.himenosena.yinyangorb.core.settings.SettingsSnapshot
import top.himenosena.yinyangorb.platform.port.BallLayout
import top.himenosena.yinyangorb.platform.port.CapturePort
import top.himenosena.yinyangorb.platform.port.OrbVisualState
import top.himenosena.yinyangorb.platform.port.StoragePort
import top.himenosena.yinyangorb.platform.port.SystemCapabilities
import top.himenosena.yinyangorb.platform.port.WindowPort

/** 测试基座冒烟：确认 JUnit4 + MockK 可执行，并验证会话对端口的最小契约。 */
class BootstrapMockTest {
    @Test
    fun sessionStartShowsBallThroughMockedPorts() {
        val capture = mockk<CapturePort>(relaxed = true)
        every { capture.capabilities() } returns SystemCapabilities(
            sdkInt = 36,
            hasAccessibilityScreenshot = true,
            screenWidthDp = 411f,
            screenHeightDp = 891f,
            statusBarInsetDp = 24f,
            gestureBottomInsetDp = 16f,
            ownPackageName = "top.himenosena.yinyangorb"
        )
        val window = mockk<WindowPort>(relaxed = true)
        val storage = mockk<StoragePort>(relaxed = true)
        val session = OrbSession(SettingsSnapshot.DEFAULT, capture, window, storage)
        session.start()
        verify(exactly = 1) {
            window.showBall(any<BallLayout>(), any<OrbVisualState>())
        }
    }
}
