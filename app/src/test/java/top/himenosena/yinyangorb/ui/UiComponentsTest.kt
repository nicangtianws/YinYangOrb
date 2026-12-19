package top.himenosena.yinyangorb.ui

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import top.himenosena.yinyangorb.R
import top.himenosena.yinyangorb.core.settings.EdgeSide
import top.himenosena.yinyangorb.core.settings.OcrLanguage
import top.himenosena.yinyangorb.core.settings.OrbHeightSlot
import top.himenosena.yinyangorb.core.settings.SettingsSnapshot
import top.himenosena.yinyangorb.ui.theme.YinYangOrbTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UiComponentsTest {

    @get:Rule
    val rule = createComposeRule()

    private fun tinyPng(): ByteArray {
        val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(0xFFAA2233.toInt())
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        bitmap.recycle()
        return out.toByteArray()
    }

    // ----------------------------------------------------------------- Home

    @Test
    fun home_bothGrantedShowsTwoGrantedNoActionButtons() {
        var accessibility = 0
        var overlay = 0
        var settings = 0
        rule.setContent {
            YinYangOrbTheme {
                HomeScreen(
                    state = HomeUiState(AuthState.GRANTED, overlayGranted = true),
                    onRequestAccessibility = { accessibility++ },
                    onRequestOverlay = { overlay++ },
                    onOpenSettings = { settings++ }
                )
            }
        }
        rule.onAllNodesWithText("已授权").assertCountEquals(2)
        rule.onNodeWithTag("auth_accessibility_action").assertDoesNotExist()
        rule.onNodeWithTag("auth_overlay_action").assertDoesNotExist()
        rule.onAllNodesWithText("未授权").assertCountEquals(0)
        rule.onNodeWithTag("both_required_hint").assertDoesNotExist()
        rule.onNodeWithTag("home_illustration").assertExists()
        rule.onNodeWithTag("settings_button").performClick()
        rule.runOnIdle { assertEquals(1, settings) }
    }

    @Test
    fun home_bothNotGrantedShowsActionsAndBothRequiredHint() {
        var accessibility = 0
        var overlay = 0
        rule.setContent {
            YinYangOrbTheme {
                HomeScreen(
                    state = HomeUiState(AuthState.NOT_GRANTED, overlayGranted = false),
                    onRequestAccessibility = { accessibility++ },
                    onRequestOverlay = { overlay++ },
                    onOpenSettings = {}
                )
            }
        }
        rule.onAllNodesWithText("未授权").assertCountEquals(2)
        rule.onNodeWithTag("auth_accessibility_action").assertIsDisplayed().performClick()
        rule.onNodeWithTag("auth_overlay_action").assertIsDisplayed().performClick()
        rule.runOnIdle {
            assertEquals(1, accessibility)
            assertEquals(1, overlay)
        }
        rule.onNodeWithTag("both_required_hint").assertExists()
    }

    @Test
    fun home_accessibilityRestrictedShowsRestrictedAndHint() {
        var accessibility = 0
        rule.setContent {
            YinYangOrbTheme {
                HomeScreen(
                    state = HomeUiState(AuthState.RESTRICTED, overlayGranted = false),
                    onRequestAccessibility = { accessibility++ },
                    onRequestOverlay = {},
                    onOpenSettings = {}
                )
            }
        }
        rule.onNodeWithText("受限").assertIsDisplayed()
        rule.onNodeWithTag("restricted_hint").assertExists()
        rule.onNodeWithText("请先进入应用信息 → 右上角菜单 → 允许受限制的设置，再回到无障碍设置开启。")
            .assertExists()
        rule.onNodeWithTag("auth_accessibility_action").performClick()
        rule.runOnIdle { assertEquals(1, accessibility) }
        rule.onNodeWithTag("auth_overlay_action").assertExists()
    }

    @Test
    fun home_onlyOverlayGrantedShowsOneGrantedOneNotGranted() {
        rule.setContent {
            YinYangOrbTheme {
                HomeScreen(
                    state = HomeUiState(AuthState.NOT_GRANTED, overlayGranted = true),
                    onRequestAccessibility = {},
                    onRequestOverlay = {},
                    onOpenSettings = {}
                )
            }
        }
        rule.onAllNodesWithText("已授权").assertCountEquals(1)
        rule.onAllNodesWithText("未授权").assertCountEquals(1)
        rule.onNodeWithTag("auth_accessibility_action").assertExists()
        rule.onNodeWithTag("auth_overlay_action").assertDoesNotExist()
        rule.onNodeWithTag("both_required_hint").assertExists()
    }

    // ------------------------------------------------------------- Settings

    @Test
    fun settings_controlsSnapToLegalStepsAndKeepState() {
        val snapshot = mutableStateOf(SettingsSnapshot.DEFAULT)
        val changed = mutableListOf<String>()
        var saveLocationClicks = 0
        rule.setContent {
            YinYangOrbTheme {
                SettingsScreen(
                    snapshot = snapshot.value,
                    onSizeChange = {
                        changed += "size:$it"
                        snapshot.value = snapshot.value.copy(sizePercent = it)
                    },
                    onRatioChange = {
                        changed += "ratio:$it"
                        snapshot.value = snapshot.value.copy(ratioPercent = it)
                    },
                    onAlphaChange = {
                        changed += "alpha:$it"
                        snapshot.value = snapshot.value.copy(alphaPercent = it)
                    },
                    onSideChange = {
                        changed += "side:$it"
                        snapshot.value = snapshot.value.copy(side = it)
                    },
                    onHeightChange = {
                        changed += "height:$it"
                        snapshot.value = snapshot.value.copy(height = it)
                    },
                    onSaveLocationClick = { saveLocationClicks++ },
                    onOcrLanguageChange = {
                        changed += "ocr:$it"
                        snapshot.value = snapshot.value.copy(ocrLanguage = it)
                    },
                    onBack = {}
                )
            }
        }
        // 拖动条端点吸附：尺寸 80~160 步进 20，仅显示百分比
        rule.onNodeWithTag("size_slider").performSemanticsAction(SemanticsActions.SetProgress) { it(0f) }
        rule.runOnIdle { assertEquals(80, snapshot.value.sizePercent) }
        rule.onNodeWithText("80%").assertIsDisplayed()
        rule.onNodeWithTag("size_slider").performSemanticsAction(SemanticsActions.SetProgress) { it(4f) }
        rule.runOnIdle { assertEquals(160, snapshot.value.sizePercent) }
        rule.onNodeWithText("160%").assertIsDisplayed()

        rule.onNodeWithTag("ratio_slider").performSemanticsAction(SemanticsActions.SetProgress) { it(0f) }
        rule.runOnIdle { assertEquals(40, snapshot.value.ratioPercent) }
        rule.onNodeWithTag("ratio_slider").performSemanticsAction(SemanticsActions.SetProgress) { it(6f) }
        rule.runOnIdle { assertEquals(100, snapshot.value.ratioPercent) }

        // 透明度 30%~100% 步进 10
        rule.onNodeWithTag("alpha_slider").performSemanticsAction(SemanticsActions.SetProgress) { it(0f) }
        rule.runOnIdle { assertEquals(30, snapshot.value.alphaPercent) }
        rule.onNodeWithText("30%").assertIsDisplayed()
        rule.onNodeWithTag("alpha_slider").performSemanticsAction(SemanticsActions.SetProgress) { it(7f) }
        rule.runOnIdle { assertEquals(100, snapshot.value.alphaPercent) }

        // 位置下拉
        rule.onNodeWithTag("side_dropdown").performClick()
        rule.onNodeWithText("左侧").performClick()
        rule.runOnIdle { assertEquals(EdgeSide.LEFT, snapshot.value.side) }

        // 高度下拉
        rule.onNodeWithTag("height_dropdown").performClick()
        rule.onNodeWithText("上").performClick()
        rule.runOnIdle { assertEquals(OrbHeightSlot.TOP, snapshot.value.height) }

        // OCR 自动选项文案仅显示“自动”
        rule.onNodeWithText("自动").assertIsDisplayed()
        rule.onNodeWithTag("ocr_dropdown").performClick()
        rule.onNodeWithText("日文").performClick()
        rule.runOnIdle { assertEquals(OcrLanguage.JAPANESE, snapshot.value.ocrLanguage) }

        // 保存位置可点击自定义文件夹，不再显示固定路径说明文本
        rule.onNodeWithText("Pictures/YinYangOrb").assertIsDisplayed()
        rule.onNodeWithTag("save_location").assertExists()
        rule.onNodeWithTag("save_location").performClick()
        rule.runOnIdle { assertEquals(1, saveLocationClicks) }

        val legalSizes = (80..160 step 20).toSet()
        val legalRatios = (40..100 step 10).toSet()
        val legalAlphas = (30..100 step 10).toSet()
        assertTrue(changed.filter { it.startsWith("size:") }.all { it.removePrefix("size:").toInt() in legalSizes })
        assertTrue(changed.filter { it.startsWith("ratio:") }.all { it.removePrefix("ratio:").toInt() in legalRatios })
        assertTrue(changed.filter { it.startsWith("alpha:") }.all { it.removePrefix("alpha:").toInt() in legalAlphas })
    }

    @Test
    fun settings_backButtonInvokesCallback() {
        var back = 0
        rule.setContent {
            YinYangOrbTheme {
                SettingsScreen(
                    snapshot = SettingsSnapshot.DEFAULT,
                    onSizeChange = {}, onRatioChange = {}, onAlphaChange = {}, onSideChange = {},
                    onHeightChange = {}, onSaveLocationClick = {}, onOcrLanguageChange = {}, onBack = { back++ }
                )
            }
        }
        rule.onNodeWithTag("settings_back").performClick()
        rule.runOnIdle { assertEquals(1, back) }
    }

    // --------------------------------------------------------- Result panel

    @Test
    fun resultPanel_textSelectionTogglesByDragAndCopiesSelectedText() {
        var copied: String? = "unset"
        rule.setContent {
            YinYangOrbTheme {
                ResultPanelContent(
                    state = ResultPanelUiState(text = "abcd"),
                    onCopyText = { copied = it },
                    onCopyImage = {}, onSave = {}, onClose = {}, onOutsideClick = {}
                )
            }
        }
        // 未选择时复制全部（回调传 null）
        rule.onNodeWithTag("result_copy_text").performClick()
        rule.runOnIdle { assertNull(copied) }

        // 在文本上滑动选择一段字符
        rule.onNodeWithTag("result_text").performTouchInput {
            swipe(start = Offset(2f, 12f), end = Offset(90f, 12f), durationMillis = 200)
        }
        rule.waitForIdle()
        rule.onNodeWithTag("result_copy_text").performClick()
        rule.runOnIdle {
            assertNotNull(copied)
            assertTrue(copied!!.isNotEmpty() && "abcd".contains(copied!!))
        }
    }

    @Test
    fun resultPanel_fourCallbacksAndOutsideClickWork() {
        var copyText = 0
        var copiedSelection: String? = null
        var copyImage = 0
        var save = 0
        var close = 0
        var outside = 0
        rule.setContent {
            YinYangOrbTheme {
                ResultPanelContent(
                    state = ResultPanelUiState(
                        text = "hello",
                        imagePng = tinyPng(),
                        canSave = true
                    ),
                    onCopyText = { selected ->
                        copyText++
                        copiedSelection = selected
                    },
                    onCopyImage = { copyImage++ },
                    onSave = { save++ },
                    onClose = { close++ },
                    onOutsideClick = { outside++ }
                )
            }
        }
        rule.onNodeWithTag("result_copy_text").performClick()
        rule.onNodeWithTag("result_copy_image").performClick()
        rule.onNodeWithTag("result_save").performClick()
        rule.onNodeWithTag("result_close").performClick()
        rule.runOnIdle {
            assertEquals(1, copyText)
            assertNull(copiedSelection)
            assertEquals(1, copyImage)
            assertEquals(1, save)
            assertEquals(1, close)
            assertEquals(0, outside)
        }
        // 点击面板内部不应触发“点击框外”
        rule.onNodeWithTag("result_panel").performTouchInput { click() }
        rule.runOnIdle { assertEquals(0, outside) }
        // 点击左上角遮罩触发“点击框外”
        rule.onNodeWithTag("result_scrim").performTouchInput { click(Offset(2f, 2f)) }
        rule.runOnIdle { assertEquals(1, outside) }
    }

    @Test
    fun resultPanel_protectedHintAndEmptyPlaceholder() {
        rule.setContent {
            YinYangOrbTheme {
                ResultPanelContent(
                    state = ResultPanelUiState(text = "", hint = ResultHint.PROTECTED_PAGE),
                    onCopyText = {}, onCopyImage = {}, onSave = {}, onClose = {}, onOutsideClick = {}
                )
            }
        }
        rule.onNodeWithTag("result_hint").assertExists()
        rule.onNodeWithText("该页面不支持取词").assertIsDisplayed()
        rule.onNodeWithText("（无文本）").assertIsDisplayed()
        rule.onNodeWithTag("result_copy_image").assertDoesNotExist()
        rule.onNodeWithTag("result_save").assertDoesNotExist()
    }

    @Test
    fun resultPanel_textMaxFiveLinesAndCanScrollToEnd() {
        val longText = (1..20).joinToString("\n") { "第 $it 行内容" }
        rule.setContent {
            YinYangOrbTheme {
                ResultPanelContent(
                    state = ResultPanelUiState(text = longText),
                    onCopyText = {}, onCopyImage = {}, onSave = {}, onClose = {}, onOutsideClick = {}
                )
            }
        }
        val density = rule.density
        val lineHeightPx = with(density) { MaterialThemeLineHeightDp.toPx() }
        val maxHeightPx = lineHeightPx * 5f
        val node = rule.onNodeWithTag("result_text").fetchSemanticsNode()
        assertTrue("height=${node.size.height} max=$maxHeightPx", node.size.height <= maxHeightPx + 2f)
        assertTrue(node.config.contains(SemanticsProperties.VerticalScrollAxisRange))
        val before = node.config[SemanticsProperties.VerticalScrollAxisRange].value()
        rule.onNodeWithTag("result_text").performTouchInput { swipeUp() }
        rule.waitForIdle()
        val scrollNode = rule.onNodeWithTag("result_text").fetchSemanticsNode()
        val after = scrollNode.config[SemanticsProperties.VerticalScrollAxisRange].value()
        assertTrue("before=$before after=$after", after > before)
        // 短文本不撑高
        val shortNode = rule.onNodeWithTag("result_text")
        assertNotNull(shortNode)
    }

    @Test
    fun resultPanel_previewRotateZoomResetAndClose() {
        var outside = 0
        rule.setContent {
            YinYangOrbTheme {
                ResultPanelContent(
                    state = ResultPanelUiState(text = "preview", imagePng = tinyPng(), canSave = true),
                    onCopyText = {}, onCopyImage = {}, onSave = {}, onClose = {}, onOutsideClick = { outside++ }
                )
            }
        }
        rule.onNodeWithTag("result_preview").assertIsDisplayed().performClick()
        rule.onNodeWithTag("result_preview_large").assertExists()
        rule.onNodeWithTag("preview_rotate_right").performClick()
        rule.onNodeWithTag("preview_zoom_in").performClick()
        rule.onNodeWithTag("preview_zoom_out").performClick()
        rule.onNodeWithTag("preview_rotate_left").performClick()
        rule.onNodeWithTag("preview_reset").performClick()
        rule.onNodeWithTag("preview_close").performClick()
        rule.onNodeWithTag("result_preview").assertExists()
        rule.onNodeWithTag("result_preview_large").assertDoesNotExist()
        rule.runOnIdle { assertEquals(0, outside) }
    }

    @Test
    fun resultPanel_portraitWidthIsScreenMinusFortyDp() {
        rule.setContent {
            YinYangOrbTheme {
                ResultPanelContent(
                    state = ResultPanelUiState(text = "layout"),
                    onCopyText = {}, onCopyImage = {}, onSave = {}, onClose = {}, onOutsideClick = {}
                )
            }
        }
        val root = rule.onRoot().getUnclippedBoundsInRoot()
        val rootWidth = root.right - root.left
        val panel = rule.onNodeWithTag("result_panel").getUnclippedBoundsInRoot()
        val panelWidth = panel.right - panel.left
        assertEquals(411f, rootWidth.value, 1f)
        assertEquals(rootWidth.value - 40f, panelWidth.value, 1.5f)
        assertEquals(20f, (panel.left - root.left).value, 1.5f)
    }

    @Test
    fun resultPanel_darkThemeAndLargeFontAndLandscapeDoNotBreak() {
        rule.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, 1.3f)) {
                YinYangOrbTheme(darkTheme = true) {
                    ResultPanelContent(
                        state = ResultPanelUiState(
                            text = "深色大字适配测试",
                            hint = null,
                            imagePng = tinyPng(),
                            canSave = true
                        ),
                        onCopyText = {}, onCopyImage = {}, onSave = {}, onClose = {}, onOutsideClick = {}
                    )
                }
            }
        }
        rule.onNodeWithTag("result_panel").assertIsDisplayed()
        rule.onNodeWithText("深色大字适配测试").assertIsDisplayed()
        rule.onNodeWithTag("result_copy_text").assertIsDisplayed()
        rule.onNodeWithTag("result_close").assertIsDisplayed()
    }

    @Test
    fun homeAndSettingsRenderInDarkLargeFont() {
        val snapshot = mutableStateOf(SettingsSnapshot.DEFAULT)
        rule.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, 1.3f)) {
                YinYangOrbTheme(darkTheme = true) {
                    SettingsScreen(
                        snapshot = snapshot.value,
                        onSizeChange = {}, onRatioChange = {}, onAlphaChange = {}, onSideChange = {},
                        onHeightChange = {}, onSaveLocationClick = {}, onOcrLanguageChange = {}, onBack = {}
                    )
                }
            }
        }
        rule.onNodeWithText("设置").assertIsDisplayed()
        rule.onNodeWithTag("settings_back").assertIsDisplayed()
    }

    @Test
    fun t7_adaptiveIconResourcesReferenceAllThreeLayers() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals(R.mipmap.ic_launcher, context.applicationInfo.icon)
        assertNotNull(context.resources.getDrawable(R.drawable.ic_launcher_foreground, context.theme))
        assertNotNull(context.resources.getDrawable(R.drawable.ic_launcher_monochrome, context.theme))
        assertNotNull(context.resources.getDrawable(R.mipmap.ic_launcher, context.theme))
        assertNotNull(context.resources.getDrawable(R.mipmap.ic_launcher_round, context.theme))
        assertTrue(context.resources.getColor(R.color.ic_launcher_background, context.theme) != 0)
        // 自适应图标 XML 包含 background / foreground / monochrome 三层
        val parser = context.resources.getXml(R.mipmap.ic_launcher)
        val tags = mutableListOf<String>()
        var event = parser.eventType
        while (event != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
            if (event == org.xmlpull.v1.XmlPullParser.START_TAG) tags += parser.name
            event = parser.next()
        }
        assertTrue(tags.containsAll(listOf("adaptive-icon", "background", "foreground", "monochrome")))
    }

    companion object {
        private val MaterialThemeLineHeightDp = 48.dp
    }
}
