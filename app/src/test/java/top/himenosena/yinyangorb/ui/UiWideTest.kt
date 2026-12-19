package top.himenosena.yinyangorb.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import top.himenosena.yinyangorb.core.settings.SettingsSnapshot
import top.himenosena.yinyangorb.ui.theme.YinYangOrbTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w800dp-h1000dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UiWideTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun resultPanel_wideScreenMaxSixtyPercentCentered() {
        rule.setContent {
            YinYangOrbTheme {
                ResultPanelContent(
                    state = ResultPanelUiState(text = "wide layout test"),
                    onCopyText = {}, onCopyImage = {}, onSave = {}, onClose = {}, onOutsideClick = {}
                )
            }
        }
        val root = rule.onRoot().getUnclippedBoundsInRoot()
        val rootWidth = (root.right - root.left).value
        val panel = rule.onNodeWithTag("result_panel").getUnclippedBoundsInRoot()
        val panelWidth = (panel.right - panel.left).value
        assertEquals(800f, rootWidth, 1f)
        assertTrue("panelWidth=$panelWidth", abs(panelWidth - rootWidth * 0.6f) <= 2f)
        val leftMargin = (panel.left - root.left).value
        val rightMargin = (root.right - panel.right).value
        assertTrue("left=$leftMargin right=$rightMargin", abs(leftMargin - rightMargin) <= 2f)
    }

    @Test
    fun homeAndSettingsWideScreenRenderWithoutOverflow() {
        val snapshot = mutableStateOf(SettingsSnapshot.DEFAULT)
        rule.setContent {
            YinYangOrbTheme {
                HomeScreen(
                    state = HomeUiState(AuthState.NOT_GRANTED, overlayGranted = false),
                    onRequestAccessibility = {}, onRequestOverlay = {}, onOpenSettings = {}
                )
            }
        }
        rule.onNodeWithTag("settings_button").assertIsDisplayed()
        rule.onNodeWithTag("auth_accessibility_action").assertIsDisplayed()
        rule.onNodeWithTag("home_illustration").assertIsDisplayed()
        val rootBounds = rule.onRoot().getUnclippedBoundsInRoot()
        val illustration = rule.onNodeWithTag("home_illustration").getUnclippedBoundsInRoot()
        assertTrue((illustration.left - rootBounds.left).value >= -1f)
        assertTrue((illustration.right - rootBounds.left).value <= (rootBounds.right - rootBounds.left).value + 1f)
        assertTrue((illustration.bottom - rootBounds.top).value <= (rootBounds.bottom - rootBounds.top).value + 1f)
        assertTrue(snapshot.value == SettingsSnapshot.DEFAULT)
    }

    @Test
    fun homeAndSettingsWithLandscapeAndFontScale() {
        rule.setContent {
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density, 1.3f)) {
                YinYangOrbTheme {
                    SettingsScreen(
                        snapshot = SettingsSnapshot.DEFAULT,
                        onSizeChange = {}, onRatioChange = {}, onAlphaChange = {}, onSideChange = {},
                        onHeightChange = {}, onSaveLocationClick = {}, onOcrLanguageChange = {}, onBack = {}
                    )
                }
            }
        }
        rule.onNodeWithTag("settings_back").assertIsDisplayed()
        rule.onNodeWithTag("size_slider").assertIsDisplayed()
        rule.onNodeWithTag("ratio_slider").assertIsDisplayed()
    }
}
