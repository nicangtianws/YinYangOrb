package top.himenosena.yinyangorb.core.session

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import top.himenosena.yinyangorb.core.capture.CaptureLayout
import top.himenosena.yinyangorb.core.capture.CaptureNode
import top.himenosena.yinyangorb.core.common.RectD
import top.himenosena.yinyangorb.core.orb.NavigationIntent
import top.himenosena.yinyangorb.core.orb.ReboundTrigger
import top.himenosena.yinyangorb.core.settings.EdgeSide
import top.himenosena.yinyangorb.core.settings.OcrLanguage
import top.himenosena.yinyangorb.core.settings.SettingsSnapshot
import top.himenosena.yinyangorb.core.shot.OcrRecognizer
import top.himenosena.yinyangorb.core.shot.ScreenshotPath
import top.himenosena.yinyangorb.platform.port.PanelHint
import top.himenosena.yinyangorb.platform.port.ResultAction
import top.himenosena.yinyangorb.platform.port.SaveResult
import top.himenosena.yinyangorb.platform.port.ScreenshotResult
import top.himenosena.yinyangorb.platform.port.SystemCapabilities
import top.himenosena.yinyangorb.platform.port.ToastKey
import top.himenosena.yinyangorb.core.orb.OrbRebound

class CoreSessionTest {
    private val ownPkg = "top.himenosena.yinyangorb"
    private val centerX = 975f
    private val centerY = 1000f

    private inner class Env(settings: SettingsSnapshot = SettingsSnapshot.DEFAULT, sdk: Int = 36) {
        val capture = FakeCapturePort(
            SystemCapabilities(
                sdkInt = sdk,
                hasAccessibilityScreenshot = true,
                screenWidthDp = 1000f,
                screenHeightDp = 2000f,
                statusBarInsetDp = 24f,
                gestureBottomInsetDp = 24f,
                ownPackageName = ownPkg
            )
        )
        val window = FakeWindowPort()
        val storage = FakeStoragePort()
        val session = OrbSession(settings, capture, window, storage)

        init {
            session.start()
        }

        fun node(text: String = "Hello", l: Float = 800f, t: Float = 800f, r: Float = 950f, b: Float = 950f) =
            CaptureNode(
                id = 1,
                text = text,
                bounds = RectD(l, t, r, b),
                packageName = "com.example.target",
                depth = 1,
                indexInParent = 0,
                layout = CaptureLayout.FLOW
            )

        fun pressAtCenter(time: Long = 0L, x: Float = centerX, y: Float = centerY) {
            assertTrue(session.onPointerDown(x, y, time))
        }

        fun enterAim(pointerX: Float = 900f, pointerY: Float = 900f, downTime: Long = 0L, moveTime: Long = 600L) {
            pressAtCenter(downTime)
            session.onPointerMove(pointerX, pointerY, moveTime)
            assertEquals(SessionState.AIM_CAPTURE, session.state)
        }

        fun enterSelecting(startX: Float = 900f, startY: Float = 900f) {
            enterAim(startX, startY)
            session.onTick(600L + 1999L)
            assertEquals(SessionState.AIM_CAPTURE, session.state)
            session.onTick(600L + 2000L)
            assertEquals(SessionState.SELECTING, session.state)
        }

        suspend fun finishSelection(endX: Float = 700f, endY: Float = 1100f) {
            enterSelecting()
            session.onPointerMove(endX, endY, 3800L)
            session.onPointerUp(endX, endY, 3900L)
        }

        fun resultViaAim() {
            capture.nodes = listOf(node())
            enterAim()
            session.onTick(1600L)
            runBlocking { session.onPointerUp(900f, 900f, 1700L) }
            assertEquals(SessionState.RESULT_PANEL, session.state)
        }
    }

    // ----------------------------------------------------------------- T1

    @Test
    fun t1_fakesCanDriveFullChainFromIdleToResultPanel() {
        val env = Env()
        env.capture.nodes = listOf(env.node("Hello"))
        env.pressAtCenter()
        assertEquals(SessionState.PRESSED, env.session.state)
        env.session.onPointerMove(900f, 900f, 600L)
        assertEquals(SessionState.AIM_CAPTURE, env.session.state)
        assertTrue(env.window.aimVisible)
        // 停留满 1s 后松手才取词；抬起时补判停留
        runBlocking { env.session.onPointerUp(900f, 900f, 1600L) }
        assertEquals(SessionState.RESULT_PANEL, env.session.state)
        assertTrue(env.window.resultVisible)
        assertEquals("Hello", env.window.lastResult?.text)
        // 首次进入瞄准读取一次 + 抬起时最终定位再读取一次
        assertEquals(2, env.capture.readCount)
    }

    // ----------------------------------------------------------------- T2

    @Test
    fun t2_legalTransitionsCoverAllSevenStatesAndIllegalAreIgnored() {
        val env = Env()
        val seen = mutableListOf<SessionState>()
        env.session.stateListener = { seen += it }
        seen += env.session.state

        env.pressAtCenter(0L)
        seen += env.session.state

        env.session.onPointerMove(900f, 900f, 100L)
        seen += env.session.state
        runBlocking { env.session.onPointerUp(900f, 900f, 200L) }
        seen += env.session.state

        env.capture.nodes = listOf(env.node())
        env.pressAtCenter(1000L)
        env.session.onPointerMove(900f, 900f, 1600L)
        seen += env.session.state
        env.session.onTick(2600L)
        runBlocking { env.session.onPointerUp(900f, 900f, 2700L) }
        seen += env.session.state
        runBlocking { env.session.onResultAction(ResultAction.Close) }
        seen += env.session.state

        env.capture.nodes = listOf(env.node())
        env.pressAtCenter(3000L)
        env.session.onPointerMove(900f, 900f, 3600L)
        seen += env.session.state
        env.session.onTick(3600L + 2000L)
        seen += env.session.state
        env.session.onPointerCancel()
        seen += env.session.state
        assertTrue("expected all 7 states, seen=$seen", seen.containsAll(listOf(
            SessionState.IDLE, SessionState.PRESSED, SessionState.QUICK_GESTURE,
            SessionState.AIM_CAPTURE, SessionState.SELECTING, SessionState.RESULT_PANEL, SessionState.RESETTING
        )))

        // 非法事件：待机下 move/up/resultAction 不改变状态
        val env2 = Env()
        env2.session.onPointerMove(100f, 100f, 10L)
        runBlocking { env2.session.onPointerUp(100f, 100f, 20L) }
        runBlocking { env2.session.onResultAction(ResultAction.Close) }
        env2.session.onTick(99999L)
        assertEquals(SessionState.IDLE, env2.session.state)

        // 进行中再次按下被拒绝，不产生并行会话
        env.capture.nodes = listOf(env.node())
        env.enterAim()
        assertFalse(env.session.onPointerDown(900f, 900f, 700L))
        assertEquals(SessionState.AIM_CAPTURE, env.session.state)
    }

    // ----------------------------------------------------------------- T3

    @Test
    fun t3_quickGestureFiveDirectionsCallNavigationOnceAndCancelDoesNot() {
        val env = Env()
        // 上 >100 → OPEN_APP
        env.pressAtCenter(0L)
        env.session.onPointerMove(centerX, centerY - 150f, 100L)
        assertEquals(SessionState.QUICK_GESTURE, env.session.state)
        runBlocking { env.session.onPointerUp(centerX, centerY - 150f, 150L) }
        assertEquals(SessionState.IDLE, env.session.state)
        assertEquals(listOf(NavigationIntent.OPEN_APP), env.capture.navCalls)
        assertEquals(OrbRebound.paramsFor(ReboundTrigger.GESTURE_END), env.window.lastReboundParams)
        assertEquals(1, env.capture.releaseCalls.size)

        // 下 >100 → RECENTS
        env.capture.navCalls.clear()
        env.pressAtCenter(1000L)
        env.session.onPointerMove(centerX, centerY + 150f, 1100L)
        runBlocking { env.session.onPointerUp(centerX, centerY + 150f, 1150L) }
        assertEquals(listOf(NavigationIntent.RECENTS), env.capture.navCalls)

        // 左 <100 → BACK（贴边右侧，向内）
        env.capture.navCalls.clear()
        env.pressAtCenter(2000L)
        env.session.onPointerMove(centerX - 80f, centerY, 2100L)
        runBlocking { env.session.onPointerUp(centerX - 80f, centerY, 2150L) }
        assertEquals(listOf(NavigationIntent.BACK), env.capture.navCalls)

        // 左 ≥100 → HOME
        env.capture.navCalls.clear()
        env.pressAtCenter(3000L)
        env.session.onPointerMove(centerX - 101f, centerY, 3100L)
        runBlocking { env.session.onPointerUp(centerX - 101f, centerY, 3150L) }
        assertEquals(listOf(NavigationIntent.HOME), env.capture.navCalls)

        // 右（向外）→ 无动作，不调用执行端口
        env.capture.navCalls.clear()
        env.pressAtCenter(4000L)
        env.session.onPointerMove(centerX + 150f, centerY, 4100L)
        runBlocking { env.session.onPointerUp(centerX + 150f, centerY, 4150L) }
        assertTrue(env.capture.navCalls.isEmpty())

        // 贴边左侧：右滑 80 → BACK
        val leftEnv = Env(SettingsSnapshot(side = EdgeSide.LEFT))
        val lx = 25f
        assertTrue(leftEnv.session.onPointerDown(lx, centerY, 0L))
        leftEnv.session.onPointerMove(lx + 80f, centerY, 100L)
        runBlocking { leftEnv.session.onPointerUp(lx + 80f, centerY, 150L) }
        assertEquals(listOf(NavigationIntent.BACK), leftEnv.capture.navCalls)

        // ACTION_CANCEL → 复位，不执行导航，不截图/OCR
        val cancelEnv = Env()
        cancelEnv.pressAtCenter(0L)
        cancelEnv.session.onPointerMove(centerX, centerY - 150f, 100L)
        cancelEnv.session.onPointerCancel()
        assertEquals(SessionState.IDLE, cancelEnv.session.state)
        assertTrue(cancelEnv.capture.navCalls.isEmpty())
        assertTrue(cancelEnv.capture.capturedPaths.isEmpty())
        assertTrue(cancelEnv.capture.ocrCalls.isEmpty())
        assertEquals(1, cancelEnv.capture.releaseCalls.size)
    }

    // ----------------------------------------------------------------- T4

    @Test
    fun t4_aimPathNormalEmptyAndProtected() {
        val env = Env()
        env.capture.nodes = listOf(env.node("Hello"))
        env.enterAim()
        env.session.onTick(1100L)
        runBlocking { env.session.onPointerUp(900f, 900f, 1200L) }
        assertEquals(SessionState.RESULT_PANEL, env.session.state)
        assertEquals("Hello", env.session.currentResult?.text)
        assertNull(env.session.currentResult?.hint)

        // 未找到取词目标（空区域）：不弹出取词框，直接回弹待机
        val emptyEnv = Env()
        emptyEnv.enterAim()
        emptyEnv.session.onTick(1100L)
        runBlocking { emptyEnv.session.onPointerUp(900f, 900f, 1200L) }
        assertEquals(SessionState.IDLE, emptyEnv.session.state)
        assertNull(emptyEnv.session.currentResult)
        assertFalse(emptyEnv.window.resultVisible)
        assertEquals(1, emptyEnv.capture.releaseCalls.size)
        assertEquals(OrbRebound.paramsFor(ReboundTrigger.CAPTURE_END), emptyEnv.window.lastReboundParams)
        assertTrue(emptyEnv.capture.navCalls.isEmpty())

        // 受保护页面同样无目标：不弹出取词框，不崩溃
        val protectedEnv = Env()
        protectedEnv.capture.protectedPage = true
        protectedEnv.capture.nodes = listOf(protectedEnv.node("不可读"))
        protectedEnv.enterAim()
        protectedEnv.session.onTick(1100L)
        runBlocking { protectedEnv.session.onPointerUp(900f, 900f, 1200L) }
        assertEquals(SessionState.IDLE, protectedEnv.session.state)
        assertNull(protectedEnv.session.currentResult)
        assertFalse(protectedEnv.window.resultVisible)
        assertTrue(protectedEnv.window.toasts.isEmpty())
        assertEquals(1, protectedEnv.capture.releaseCalls.size)

        // 每次进瞄准读取一次 + 停留判定前读取一次
        assertEquals(2, protectedEnv.capture.readCount)
    }

    @Test
    fun t4_aimThrottlesNodeReadsTo150msButCrosshairMovesEveryFrame() {
        val env = Env(sdk = 36)
        env.capture.nodes = listOf(env.node())
        env.pressAtCenter(0L)
        env.session.onPointerMove(900f, 900f, 600L)
        assertEquals(1, env.capture.readCount)
        env.session.onPointerMove(890f, 890f, 700L) // 100ms 内，不重读
        assertEquals(1, env.capture.readCount)
        env.session.onPointerMove(870f, 870f, 760L) // 160ms ≥150ms，重读
        assertEquals(2, env.capture.readCount)
        assertEquals(3, env.window.aimCalls)
        assertNotNull(env.window.lastAim)
        assertEquals(env.window.lastAim!!.crosshairXDp, 870f - 45f, 0.001f)
        assertEquals(env.window.lastAim!!.crosshairYDp, 870f - 45f, 0.001f)
    }

    @Test
    fun t4_aimDwellTurnsTargetOrangeAt500msAndScreenshotAt2sDoesNotConflict() = runBlocking {
        // 停留不足 500ms：红框；满 500ms：橙框（targetConfirmed=true）；松手取词
        val env = Env()
        env.capture.nodes = listOf(env.node("Hello"))
        env.pressAtCenter(0L)
        env.session.onPointerMove(900f, 900f, 600L)
        assertEquals(SessionState.AIM_CAPTURE, env.session.state)
        assertFalse(env.window.lastAim!!.targetConfirmed)
        assertNotNull(env.window.lastAim!!.targetRect)
        env.session.onTick(1099L)
        assertFalse(env.window.lastAim!!.targetConfirmed)
        env.session.onTick(1100L)
        assertTrue(env.window.lastAim!!.targetConfirmed)
        assertNotNull(env.window.lastAim!!.targetRect)
        env.session.onPointerUp(900f, 900f, 1150L)
        assertEquals(SessionState.RESULT_PANEL, env.session.state)
        assertEquals("Hello", env.session.currentResult?.text)

        // 500ms 橙框后继续停住到 2s：进入截图框选，取词与截图不冲突
        val sel = Env()
        sel.capture.nodes = listOf(sel.node("Hello"))
        sel.pressAtCenter(0L)
        sel.session.onPointerMove(900f, 900f, 600L)
        sel.session.onTick(1100L)
        assertTrue(sel.window.lastAim!!.targetConfirmed)
        sel.session.onTick(2600L)
        assertEquals(SessionState.SELECTING, sel.session.state)
        assertNotNull(sel.window.lastAim)
        assertNull(sel.window.lastAim!!.targetRect)
        assertFalse(sel.window.lastAim!!.targetConfirmed)

        // 不足 500ms 松手：不取词、不弹取词框，回弹待机并释放资源
        val early = Env()
        early.capture.nodes = listOf(early.node("Hello"))
        early.pressAtCenter(0L)
        early.session.onPointerMove(900f, 900f, 600L)
        early.session.onPointerUp(900f, 900f, 1099L)
        assertEquals(SessionState.IDLE, early.session.state)
        assertFalse(early.window.resultVisible)
        assertFalse(early.window.aimVisible)
        assertEquals(OrbRebound.paramsFor(ReboundTrigger.CAPTURE_END), early.window.lastReboundParams)
        assertEquals(1, early.capture.releaseCalls.size)

        // 达标后移动：橙色确认重置，需在新位置重新停留满 500ms
        val reset = Env()
        reset.capture.nodes = listOf(reset.node("Hello"))
        reset.pressAtCenter(0L)
        reset.session.onPointerMove(900f, 900f, 600L)
        reset.session.onTick(1100L)
        assertTrue(reset.window.lastAim!!.targetConfirmed)
        reset.session.onPointerMove(880f, 880f, 1200L)
        assertFalse(reset.window.lastAim!!.targetConfirmed)
        reset.session.onTick(1699L)
        assertEquals(SessionState.AIM_CAPTURE, reset.session.state)
        assertFalse(reset.window.lastAim!!.targetConfirmed)
        reset.session.onTick(1700L)
        assertEquals(SessionState.AIM_CAPTURE, reset.session.state)
        assertTrue(reset.window.lastAim!!.targetConfirmed)

        // 无目标（空区域）停留满 500ms 也不确认、松手不弹框
        val noTarget = Env()
        noTarget.pressAtCenter(0L)
        noTarget.session.onPointerMove(900f, 900f, 600L)
        noTarget.session.onTick(1100L)
        assertEquals(SessionState.AIM_CAPTURE, noTarget.session.state)
        assertFalse(noTarget.window.lastAim!!.targetConfirmed)
        noTarget.session.onPointerUp(900f, 900f, 1200L)
        assertEquals(SessionState.IDLE, noTarget.session.state)
        assertFalse(noTarget.window.resultVisible)
    }

    @Test
    fun t4_immediateDragUpgradesToAimAt500msAndShowsResult() {
        // 立即起拖 100ms → 快捷手势；拖动满 500ms → 升级瞄准，不再执行导航
        val env = Env()
        env.capture.nodes = listOf(env.node("Hello"))
        env.pressAtCenter(0L)
        env.session.onPointerMove(900f, 900f, 100L)
        assertEquals(SessionState.QUICK_GESTURE, env.session.state)
        env.session.onTick(499L)
        assertEquals(SessionState.QUICK_GESTURE, env.session.state)
        assertFalse(env.window.aimVisible)
        env.session.onTick(500L)
        assertEquals(SessionState.AIM_CAPTURE, env.session.state)
        assertTrue(env.window.aimVisible)
        env.session.onTick(1000L)
        runBlocking { env.session.onPointerUp(900f, 900f, 1100L) }
        assertEquals(SessionState.RESULT_PANEL, env.session.state)
        assertEquals("Hello", env.session.currentResult?.text)
        assertTrue(env.capture.navCalls.isEmpty())

        // 拖动过程中随手指移动触发升级
        val moveEnv = Env()
        moveEnv.capture.nodes = listOf(moveEnv.node("Move"))
        moveEnv.pressAtCenter(0L)
        moveEnv.session.onPointerMove(900f, 900f, 100L)
        assertEquals(SessionState.QUICK_GESTURE, moveEnv.session.state)
        moveEnv.session.onPointerMove(890f, 890f, 520L)
        assertEquals(SessionState.AIM_CAPTURE, moveEnv.session.state)
        moveEnv.session.onTick(1020L)
        runBlocking { moveEnv.session.onPointerUp(890f, 890f, 1120L) }
        assertEquals(SessionState.RESULT_PANEL, moveEnv.session.state)
        assertEquals("Move", moveEnv.session.currentResult?.text)

        // 无 tick/无新 move，抬起时已满 500ms：进入取词但未停留 500ms，不取词
        val upEnv = Env()
        upEnv.capture.nodes = listOf(upEnv.node("Up"))
        upEnv.pressAtCenter(0L)
        upEnv.session.onPointerMove(900f, 900f, 100L)
        assertEquals(SessionState.QUICK_GESTURE, upEnv.session.state)
        runBlocking { upEnv.session.onPointerUp(900f, 900f, 600L) }
        assertEquals(SessionState.IDLE, upEnv.session.state)
        assertFalse(upEnv.window.resultVisible)
        assertTrue(upEnv.capture.navCalls.isEmpty())

        // 500ms 内松手仍是快捷手势，不进入瞄准
        val quickEnv = Env()
        quickEnv.pressAtCenter(0L)
        quickEnv.session.onPointerMove(centerX, centerY - 150f, 100L)
        assertEquals(SessionState.QUICK_GESTURE, quickEnv.session.state)
        runBlocking { quickEnv.session.onPointerUp(centerX, centerY - 150f, 400L) }
        assertEquals(SessionState.IDLE, quickEnv.session.state)
        assertEquals(listOf(NavigationIntent.OPEN_APP), quickEnv.capture.navCalls)
        assertFalse(quickEnv.window.aimVisible)
    }

    // ----------------------------------------------------------------- T5

    @Test
    fun fr3_hotZoneAndScreenEdgeStartDragWork() = runBlocking {
        // 默认右贴边完整球：球心 (975,1000)，可见球 (950,975)-(1000,1025)，热区 (930,963)-(1000,1037)
        val env = Env()
        // 球体左侧边缘附近（距球心 23dp，超出旧 12dp 判定）可按下并拖动
        assertTrue(env.session.onPointerDown(952f, 1000f, 0L))
        env.session.onPointerMove(900f, 1000f, 100L) // 向内 52dp < 100dp → BACK
        assertEquals(SessionState.QUICK_GESTURE, env.session.state)
        env.session.onPointerUp(900f, 1000f, 150L)
        assertEquals(listOf(NavigationIntent.BACK), env.capture.navCalls)

        // 屏幕右边缘（球所在位置）起手向内滑动 → 判定拖动并替代系统返回
        env.capture.navCalls.clear()
        assertTrue(env.session.onPointerDown(1000f, 1000f, 1000L))
        env.session.onPointerMove(960f, 1000f, 1100L) // 向内 40dp < 100dp → BACK
        env.session.onPointerUp(960f, 1000f, 1150L)
        assertEquals(listOf(NavigationIntent.BACK), env.capture.navCalls)

        // 热区外按下不接管
        assertFalse(env.session.onPointerDown(929f, 1000f, 2000L))
        assertEquals(SessionState.IDLE, env.session.state)
        assertFalse(env.session.onPointerDown(975f, 962f, 2100L))

        // 左贴边屏幕边缘起手（向右为向内）
        val leftEnv = Env(SettingsSnapshot(side = EdgeSide.LEFT))
        assertTrue(leftEnv.session.onPointerDown(0f, 1000f, 0L))
        leftEnv.session.onPointerMove(40f, 1000f, 100L) // 向右 40dp < 100dp → BACK
        leftEnv.session.onPointerUp(40f, 1000f, 150L)
        assertEquals(listOf(NavigationIntent.BACK), leftEnv.capture.navCalls)
    }

    @Test
    fun t5_selectionPathScreenshotOcrResultAndSmallSelectionNoOcr() = runBlocking {
        val env = Env()
        env.capture.defaultOcr = "  Line1 \n\n Line2 "
        env.finishSelection()
        assertEquals(SessionState.RESULT_PANEL, env.session.state)
        assertEquals(listOf(ScreenshotPath.ACCESSIBILITY), env.capture.capturedPaths)
        assertEquals(listOf(OcrRecognizer.CHINESE), env.capture.ocrCalls)
        assertEquals("Line1\nLine2", env.session.currentResult?.text)
        assertNotNull(env.session.currentResult?.image)
        assertTrue(env.session.currentResult?.canSave ?: false)
        assertEquals(1, env.storage.cachedImages.size)
        assertFalse(env.window.lastResult?.text?.contains("Line1") == false)
        assertTrue(env.window.resultVisible)
        assertEquals(1, env.capture.cropCalls.size)
        // 起点为进入框选时的定位点 (855,855)，终点为当前定位点 (700-45,1100-45)=(655,1055)
        assertEquals(655, env.capture.cropCalls.first().second.left)
        assertEquals(855, env.capture.cropCalls.first().second.top)

        // 自动模式命中假名：中文先判，再走日文
        val jp = Env()
        jp.capture.ocrResults.addAll(listOf("こんにちは", "こんにちは世界"))
        jp.finishSelection()
        assertEquals(listOf(OcrRecognizer.CHINESE, OcrRecognizer.JAPANESE), jp.capture.ocrCalls)
        assertEquals("こんにちは世界", jp.session.currentResult?.text)

        // 手动日文：只调用日文识别器
        val manual = Env(SettingsSnapshot(ocrLanguage = OcrLanguage.JAPANESE))
        manual.capture.defaultOcr = "テスト"
        manual.finishSelection()
        assertEquals(listOf(OcrRecognizer.JAPANESE), manual.capture.ocrCalls)

        // 框选 <10dp：不截图、不 OCR、不进结果框，回待机
        // 起点定位点 (855,855)；球心移到 (904,904) 时当前定位点 (859,859)，宽高 4dp < 10dp
        val small = Env()
        small.enterSelecting()
        small.session.onPointerUp(904f, 904f, 3900L)
        assertEquals(SessionState.IDLE, small.session.state)
        assertTrue(small.capture.capturedPaths.isEmpty())
        assertTrue(small.capture.ocrCalls.isEmpty())
        assertFalse(small.window.resultVisible)
        assertEquals(1, small.capture.releaseCalls.size)
        assertFalse(small.window.selectionVisible)
    }

    @Test
    fun t5_selectionStartsAtCrosshairPointNotBallCenter() {
        val env = Env()
        env.pressAtCenter(0L)
        env.session.onPointerMove(900f, 900f, 600L)
        assertEquals(SessionState.AIM_CAPTURE, env.session.state)
        // 2s 停住后进入框选；框选起点应为准星定位点（球心 (900,900) - (25+20) = (855,855)）
        env.session.onTick(2600L)
        assertEquals(SessionState.SELECTING, env.session.state)
        // 进入框选时保留定位准星显示（无目标红框），起点为当前定位点
        assertTrue(env.window.aimVisible)
        val entryAim = env.window.lastAim
        assertNotNull(entryAim)
        assertEquals(855f, entryAim!!.crosshairXDp, 0.001f)
        assertEquals(855f, entryAim.crosshairYDp, 0.001f)
        assertNull(entryAim.targetRect)
        val startRect = env.window.lastSelection?.rect
        assertNotNull(startRect)
        assertEquals(855f, startRect!!.left, 0.001f)
        assertEquals(855f, startRect.top, 0.001f)
        assertEquals(855f, startRect.right, 0.001f)
        assertEquals(855f, startRect.bottom, 0.001f)

        // 框选移动跟随定位准星移动：球心 (700,1100) → 当前定位点 (655,1055)
        env.session.onPointerMove(700f, 1100f, 3800L)
        assertTrue(env.window.aimVisible)
        assertEquals(655f, env.window.lastAim!!.crosshairXDp, 0.001f)
        assertEquals(1055f, env.window.lastAim!!.crosshairYDp, 0.001f)
        assertNull(env.window.lastAim!!.targetRect)
        val dragRect = env.window.lastSelection!!.rect
        assertEquals(655f, dragRect.left, 0.001f)
        assertEquals(855f, dragRect.top, 0.001f)
        assertEquals(855f, dragRect.right, 0.001f)
        assertEquals(1055f, dragRect.bottom, 0.001f)
    }

    // ----------------------------------------------------------------- T6

    @Test
    fun t6_fiveResetSourcesEachConsumeReleaseOnce() {
        for (source in ResetSource.entries) {
            val env = Env()
            env.capture.nodes = listOf(env.node())
            env.enterAim()
            env.session.onPointerMove(880f, 880f, 620L)
            if (source == ResetSource.ACTION_CANCEL) {
                env.session.onPointerCancel()
            } else {
                env.session.onSystemEvent(source)
            }
            assertEquals("source=$source", SessionState.IDLE, env.session.state)
            assertEquals("source=$source releaseCalls", 1, env.capture.releaseCalls.size)
            assertFalse(env.window.aimVisible)
            assertFalse(env.window.selectionVisible)
            assertFalse(env.window.resultVisible)
            if (source == ResetSource.SERVICE_DISCONNECT) {
                assertTrue(env.window.ballHidden)
            } else {
                assertEquals(OrbRebound.paramsFor(ReboundTrigger.CANCEL), env.window.lastReboundParams)
            }
            assertEquals(1, env.window.hideAimCalls)
        }
    }

    @Test
    fun t6_twentySessionsReleaseTwentyTimesWithoutLeaks() = runBlocking {
        val env = Env()
        env.capture.nodes = listOf(env.node())
        repeat(20) { i ->
            env.capture.nodes = listOf(env.node())
            val base = i * 10000L
            env.pressAtCenter(base)
            env.session.onPointerMove(900f, 900f, base + 600L)
            assertEquals(SessionState.AIM_CAPTURE, env.session.state)
            env.session.onTick(base + 1600L)
            env.session.onPointerUp(900f, 900f, base + 1700L)
            assertEquals(SessionState.RESULT_PANEL, env.session.state)
            env.session.onResultAction(ResultAction.Close)
            assertEquals(SessionState.IDLE, env.session.state)
            assertNull(env.session.currentResult)
        }
        assertEquals(20, env.capture.releaseCalls.size)
        assertFalse(env.window.resultVisible)
        assertFalse(env.window.overlappingResultViolation)
    }

    // ----------------------------------------------------------------- T7

    @Test
    fun t7_projectionDeniedAndFailedReturnToIdleWithoutResidue() = runBlocking {
        val deniedEnv = Env(sdk = 29)
        deniedEnv.capture.screenshotResults += ScreenshotResult.Denied
        deniedEnv.finishSelection()
        assertEquals(SessionState.IDLE, deniedEnv.session.state)
        assertNull(deniedEnv.session.currentResult)
        assertFalse(deniedEnv.window.resultVisible)
        assertEquals(listOf(ScreenshotPath.MEDIA_PROJECTION), deniedEnv.capture.capturedPaths)
        assertTrue(deniedEnv.capture.ocrCalls.isEmpty())
        assertEquals(listOf(ToastKey.PROJECTION_DENIED), deniedEnv.window.toasts)
        assertEquals(1, deniedEnv.capture.releaseCalls.size)
        assertFalse(deniedEnv.window.aimVisible)
        assertFalse(deniedEnv.window.selectionVisible)

        val failedEnv = Env(sdk = 24)
        failedEnv.capture.screenshotResults += ScreenshotResult.Failed("boom")
        failedEnv.finishSelection()
        assertEquals(SessionState.IDLE, failedEnv.session.state)
        assertEquals(listOf(ScreenshotPath.MEDIA_PROJECTION), failedEnv.capture.capturedPaths)
        assertEquals(listOf(ToastKey.PROJECTION_FAILED), failedEnv.window.toasts)
    }

    @Test
    fun t7_saveFailuresClassificationsAndEmptyOcr() = runBlocking {
        // 保存空间不足：保留缓存与面板，可关闭
        val env = Env()
        env.capture.defaultOcr = "text"
        env.finishSelection()
        env.storage.saveResult = SaveResult.NoSpace
        env.session.onResultAction(ResultAction.Save)
        assertEquals(SessionState.RESULT_PANEL, env.session.state)
        assertTrue(env.window.resultVisible)
        assertNotNull(env.session.currentResult?.image)
        assertTrue(env.storage.deletedKeys.isEmpty())
        assertEquals(listOf(ToastKey.SAVE_FAILED), env.window.toasts)
        env.session.onResultAction(ResultAction.Close)
        assertEquals(SessionState.IDLE, env.session.state)
        assertTrue(env.storage.deletedKeys.contains("cache_key"))

        // 相册不可用：同样保留缓存
        val gallery = Env()
        gallery.finishSelection()
        gallery.storage.saveResult = SaveResult.GalleryUnavailable
        gallery.session.onResultAction(ResultAction.Save)
        assertEquals(SessionState.RESULT_PANEL, gallery.session.state)
        assertEquals(listOf(ToastKey.SAVE_FAILED), gallery.window.toasts)

        // API 24~28 无权限：退回待机、清缓存、提示需要存储权限
        val noPerm = Env(sdk = 28)
        noPerm.finishSelection()
        noPerm.storage.saveResult = SaveResult.NoPermission
        noPerm.session.onResultAction(ResultAction.Save)
        assertEquals(SessionState.IDLE, noPerm.session.state)
        assertFalse(noPerm.window.resultVisible)
        assertNull(noPerm.session.currentResult)
        assertEquals(listOf(ToastKey.NEED_STORAGE_PERMISSION), noPerm.window.toasts)
        assertTrue(noPerm.storage.deletedKeys.contains("cache_key"))
        assertEquals(1, noPerm.storage.clearUnsavedCalls)

        // OCR 为空：空内容展示，不弹错误
        val emptyOcr = Env()
        emptyOcr.capture.ocrResults.addAll(listOf("", ""))
        emptyOcr.finishSelection()
        assertEquals(SessionState.RESULT_PANEL, emptyOcr.session.state)
        assertEquals("", emptyOcr.session.currentResult?.text)
        assertNotNull(emptyOcr.session.currentResult?.image)
        assertTrue(emptyOcr.window.toasts.isEmpty())
    }

    // ----------------------------------------------------------------- T8

    @Test
    fun t8_fourClosePathsCloseOnceAndAllowImmediateNewSession() = runBlocking {
        // 1. 关闭按钮
        val closeBtn = Env()
        closeBtn.capture.defaultOcr = "abc"
        closeBtn.finishSelection()
        closeBtn.session.onResultAction(ResultAction.Close)
        assertEquals(SessionState.IDLE, closeBtn.session.state)
        assertEquals(1, closeBtn.capture.releaseCalls.size)
        assertTrue(closeBtn.storage.deletedKeys.contains("cache_key"))
        assertFalse(closeBtn.window.resultVisible)

        // 2. 点击框外
        val outside = Env()
        outside.capture.defaultOcr = "abc"
        outside.finishSelection()
        outside.session.onResultAction(ResultAction.OutsideClick)
        assertEquals(SessionState.IDLE, outside.session.state)
        assertEquals(1, outside.capture.releaseCalls.size)
        assertFalse(outside.window.resultVisible)

        // 2b. 窗口事件：球外触摸关闭取词框
        val outsideEvent = Env()
        outsideEvent.capture.defaultOcr = "abc"
        outsideEvent.finishSelection()
        outsideEvent.window.fireOutsideTouch()
        assertEquals(SessionState.IDLE, outsideEvent.session.state)
        assertEquals(1, outsideEvent.capture.releaseCalls.size)

        // 3. 前台应用切换
        val fg = Env()
        fg.capture.defaultOcr = "abc"
        fg.finishSelection()
        fg.window.fireForegroundChanged("com.other.app")
        assertEquals(SessionState.IDLE, fg.session.state)
        assertEquals(1, fg.capture.releaseCalls.size)
        assertFalse(fg.window.resultVisible)

        // 4. 再次拖动球
        val drag = Env()
        drag.capture.nodes = listOf(drag.node("first"))
        drag.resultViaAim()
        drag.capture.nodes = listOf(drag.node("second"))
        // 在取词框打开时按住球 → 先关闭旧框，再开始新会话
        assertTrue(drag.session.onPointerDown(centerX, centerY, 5000L))
        assertEquals(SessionState.PRESSED, drag.session.state)
        assertEquals(1, drag.capture.releaseCalls.size)
        assertFalse(drag.window.resultVisible)
        drag.session.onPointerMove(900f, 900f, 5600L)
        drag.session.onTick(6600L)
        drag.session.onPointerUp(900f, 900f, 6700L)
        assertEquals(SessionState.RESULT_PANEL, drag.session.state)
        assertEquals("second", drag.session.currentResult?.text)
        assertFalse(drag.window.overlappingResultViolation)
        assertEquals(2, drag.window.resultShowCalls)
    }

    @Test
    fun t8_savedResultCloseDoesNotDeleteCacheAgainAndCopyActionsWork() = runBlocking {
        val env = Env()
        env.capture.defaultOcr = "copy me"
        env.finishSelection()
        env.session.onResultAction(ResultAction.CopyText())
        assertEquals("copy me", env.capture.copyCalls.last().first)
        assertEquals(listOf(ToastKey.COPIED), env.window.toasts)

        env.session.onResultAction(ResultAction.CopyImage)
        assertNotNull(env.capture.copyCalls.last().second)
        assertEquals(2, env.window.toasts.size)

        env.session.onResultAction(ResultAction.Save)
        assertEquals(1, env.storage.savedCalls.size)
        assertEquals(listOf<ToastKey>(ToastKey.COPIED, ToastKey.COPIED, ToastKey.SAVED), env.window.toasts)
        assertTrue(env.session.currentResult?.saved ?: false)
        assertTrue(env.window.lastResult?.saved ?: false)
        val deletesAfterSave = env.storage.deletedKeys.size

        env.session.onResultAction(ResultAction.Close)
        assertEquals(SessionState.IDLE, env.session.state)
        assertEquals(deletesAfterSave, env.storage.deletedKeys.size)
        assertEquals(1, env.capture.releaseCalls.size)
    }

    // ------------------------------------------------- 需求 §6 异常矩阵

    @Test
    fun exceptionMatrixRowsCoveredBySession() = runBlocking {
        // 行 3：24~28 未授予存储权限（见上 T7 覆盖，此处做最小复核）
        val noPerm = Env(sdk = 28)
        noPerm.finishSelection()
        noPerm.storage.saveResult = SaveResult.NoPermission
        noPerm.session.onResultAction(ResultAction.Save)
        assertEquals(SessionState.IDLE, noPerm.session.state)

        // 行 4：24~29 拒绝投屏授权
        val denied = Env(sdk = 29)
        denied.capture.screenshotResults += ScreenshotResult.Denied
        denied.finishSelection()
        assertEquals(SessionState.IDLE, denied.session.state)
        assertEquals(listOf(ToastKey.PROJECTION_DENIED), denied.window.toasts)

        // 行 5：14+ 受保护页面：未找到目标，不弹出取词框、不崩溃
        val protectedEnv = Env(sdk = 34)
        protectedEnv.capture.protectedPage = true
        protectedEnv.enterAim()
        protectedEnv.session.onTick(1100L)
        protectedEnv.session.onPointerUp(900f, 900f, 1200L)
        assertEquals(SessionState.IDLE, protectedEnv.session.state)
        assertNull(protectedEnv.session.currentResult)
        assertFalse(protectedEnv.window.resultVisible)
        assertTrue(protectedEnv.window.toasts.isEmpty())

        // 行 6：取词为空 / OCR 为空：取词无目标不弹框；OCR 空结果仍显示空预览
        val emptyAim = Env()
        emptyAim.enterAim()
        emptyAim.session.onTick(1100L)
        emptyAim.session.onPointerUp(900f, 900f, 1200L)
        assertEquals(SessionState.IDLE, emptyAim.session.state)
        assertNull(emptyAim.session.currentResult)
        assertFalse(emptyAim.window.resultVisible)
        assertTrue(emptyAim.window.toasts.isEmpty())

        // 行 7：框选宽或高小于 10dp（起点定位点 (855,855)；球心移到 (903,904) → 当前定位点 (858,859)，3×4dp）
        val small = Env()
        small.enterSelecting()
        small.session.onPointerMove(903f, 904f, 3700L)
        small.session.onPointerUp(903f, 904f, 3800L)
        assertEquals(SessionState.IDLE, small.session.state)
        assertTrue(small.capture.capturedPaths.isEmpty())

        // 行 8：保存写入失败
        val saveFail = Env()
        saveFail.finishSelection()
        saveFail.storage.saveResult = SaveResult.GalleryUnavailable
        saveFail.session.onResultAction(ResultAction.Save)
        assertEquals(listOf(ToastKey.SAVE_FAILED), saveFail.window.toasts)
        assertEquals(SessionState.RESULT_PANEL, saveFail.session.state)

        // 行 9：熄屏/来电/旋转/服务断开
        for (source in listOf(ResetSource.SCREEN_OFF, ResetSource.PHONE_CALL, ResetSource.ROTATION, ResetSource.SERVICE_DISCONNECT)) {
            val env = Env()
            env.capture.defaultOcr = "x"
            env.finishSelection()
            env.session.onSystemEvent(source)
            assertEquals(SessionState.IDLE, env.session.state)
            assertFalse(env.window.resultVisible)
            assertEquals(1, env.capture.releaseCalls.size)
        }
    }

    @Test
    fun settingsAlphaAndSaveFolderPropagateAndCopyUsesSelection() = runBlocking {
        val env = Env(
            SettingsSnapshot(
                alphaPercent = 40,
                saveLocation = "Shots",
                saveFolderUri = "content://com.android.externalstorage.documents/tree/primary%3APictures%2FShots"
            )
        )
        assertEquals(0.4f, env.window.ballAlphaValue, 0.001f)
        assertEquals(
            "content://com.android.externalstorage.documents/tree/primary%3APictures%2FShots",
            env.storage.saveFolderUri
        )
        env.session.onSettingsChanged(SettingsSnapshot(alphaPercent = 70, saveFolderUri = null))
        assertEquals(0.7f, env.window.ballAlphaValue, 0.001f)
        assertNull(env.storage.saveFolderUri)

        env.capture.defaultOcr = "abcdef"
        env.finishSelection()
        env.session.onResultAction(ResultAction.CopyText("bcd"))
        assertEquals("bcd", env.capture.copyCalls.last().first)
        env.session.onResultAction(ResultAction.CopyText(null))
        assertEquals("abcdef", env.capture.copyCalls.last().first)
        env.session.onResultAction(ResultAction.CopyText())
        assertEquals("abcdef", env.capture.copyCalls.last().first)
    }

    @Test
    fun tapPassesThroughWithoutExpandingAndLongPressStillNoAction() = runBlocking {
        // 半隐藏 40%：点击不展开，临时禁止球窗口触摸并转发点击到下层，之后恢复可触摸
        val env = Env(SettingsSnapshot(ratioPercent = 40, side = EdgeSide.RIGHT))
        val anchor = 1000f
        assertTrue(env.session.onPointerDown(anchor - 4f, centerY, 0L))
        // 按下不展开
        assertEquals(20f, env.window.ballLayout?.visibleWidthDp ?: 0f, 0.001f)
        var touchableDuringDispatch: Boolean? = null
        env.capture.onTapThrough = {
            touchableDuringDispatch = env.window.ballTouchableState
        }
        env.session.onPointerUp(anchor - 4f, centerY, 100L)
        assertEquals(SessionState.IDLE, env.session.state)
        assertFalse(env.session.isExpanded)
        assertEquals(20f, env.window.ballLayout?.visibleWidthDp ?: 0f, 0.001f)
        assertEquals(listOf(anchor - 4f to centerY), env.capture.tapThroughCalls)
        assertEquals(false, touchableDuringDispatch)
        assertTrue(env.window.ballTouchableState)
        assertEquals(listOf(false, true), env.window.ballTouchableHistory)
        assertEquals(1, env.capture.releaseCalls.size)

        // 点击后无呼出态：外部点击/前台切换/超时均不改变比例
        env.window.fireOutsideTouch()
        env.window.fireForegroundChanged("com.other")
        env.session.onTick(3000L)
        assertFalse(env.session.isExpanded)
        assertEquals(20f, env.window.ballLayout?.visibleWidthDp ?: 0f, 0.001f)

        // 完整球点击同样穿透且不产生其他动作
        val full = Env()
        assertTrue(full.session.onPointerDown(centerX, centerY, 0L))
        full.session.onPointerUp(centerX, centerY, 100L)
        assertEquals(SessionState.IDLE, full.session.state)
        assertEquals(listOf(centerX to centerY), full.capture.tapThroughCalls)
        assertFalse(full.session.isExpanded)
        assertTrue(full.window.ballTouchableState)

        // 注入失败也恢复可触摸，且不产生导航/面板
        val failed = Env()
        failed.capture.tapThroughResult = false
        assertTrue(failed.session.onPointerDown(centerX, centerY, 0L))
        failed.session.onPointerUp(centerX, centerY, 100L)
        assertEquals(SessionState.IDLE, failed.session.state)
        assertEquals(1, failed.capture.tapThroughCalls.size)
        assertTrue(failed.window.ballTouchableState)
        assertTrue(failed.window.resultVisible.not())

        // 长按仍仅触感反馈，不产生导航/点击穿透
        val longPress = Env()
        assertTrue(longPress.session.onPointerDown(centerX, centerY, 0L))
        longPress.session.onPointerUp(centerX, centerY, 500L)
        assertEquals(SessionState.IDLE, longPress.session.state)
        assertTrue(longPress.capture.navCalls.isEmpty())
        assertTrue(longPress.capture.tapThroughCalls.isEmpty())
        assertEquals(2, longPress.window.hapticCalls)
    }
}
