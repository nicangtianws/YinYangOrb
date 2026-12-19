package top.himenosena.yinyangorb.core.settings

import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import top.himenosena.yinyangorb.core.common.Thresholds

class CoreSettingsTest {

    @Test
    fun t1_defaultSnapshotMatchesSpecifiedDefaults() {
        val s = SettingsSnapshot.DEFAULT
        assertEquals(100, s.sizePercent)
        assertEquals(100, s.ratioPercent)
        assertEquals(100, s.alphaPercent)
        assertEquals(1f, s.alpha, 0.0001f)
        assertEquals(EdgeSide.RIGHT, s.side)
        assertEquals(OrbHeightSlot.MIDDLE, s.height)
        assertEquals(OcrLanguage.AUTO, s.ocrLanguage)
        assertEquals("Pictures/YinYangOrb", s.saveLocation)
        assertEquals(null, s.saveFolderUri)
        assertEquals(50f, s.diameterDp, 0.0001f)
        assertEquals(50f, s.visibleWidthDp, 0.0001f)
        assertFalse(s.isHalfHidden)
    }

    @Test
    fun t2_sizeSnapsNearestWithTieUp() {
        assertEquals(80, SettingsSanitizer.sizePercent(65))
        assertEquals(80, SettingsSanitizer.sizePercent(70))
        assertEquals(80, SettingsSanitizer.sizePercent(60))
        assertEquals(80, SettingsSanitizer.sizePercent(80))
        assertEquals(100, SettingsSanitizer.sizePercent(90))
        assertEquals(120, SettingsSanitizer.sizePercent(110))
        assertEquals(160, SettingsSanitizer.sizePercent(150))
        assertEquals(160, SettingsSanitizer.sizePercent(205))
        assertEquals(80, SettingsSanitizer.sizePercent(0))
        assertEquals(80, SettingsSanitizer.sizePercent(-10))
        assertEquals(160, SettingsSanitizer.sizePercent(1000))
    }

    @Test
    fun t2_ratioSnapsWithTieUpAndClamps() {
        assertEquals(40, SettingsSanitizer.ratioPercent(44))
        assertEquals(50, SettingsSanitizer.ratioPercent(45))
        assertEquals(50, SettingsSanitizer.ratioPercent(46))
        assertEquals(40, SettingsSanitizer.ratioPercent(0))
        assertEquals(40, SettingsSanitizer.ratioPercent(-10))
        assertEquals(100, SettingsSanitizer.ratioPercent(1000))
    }

    @Test
    fun t2_alphaSnapsWithTieUpAndClamps() {
        assertEquals(30, SettingsSanitizer.alphaPercent(34))
        assertEquals(40, SettingsSanitizer.alphaPercent(35))
        assertEquals(30, SettingsSanitizer.alphaPercent(0))
        assertEquals(100, SettingsSanitizer.alphaPercent(150))
        assertEquals(100, SettingsSanitizer.alphaPercent(100))
    }

    @Test
    fun t2_sixDirtyValuesAreDeterministic() {
        val dirty = listOf(0, -10, 65, 70, 205, 1000)
        val first = dirty.map { SettingsSanitizer.sizePercent(it) }
        val second = dirty.map { SettingsSanitizer.sizePercent(it) }
        assertEquals(listOf(80, 80, 80, 80, 160, 160), first)
        assertEquals(first, second)
    }

    @Test
    fun t3_snapshotIsImmutableAfterSourceChanges() {
        val draft = MutableSettingsDraft()
        val snapshot = draft.snapshot()
        draft.sizePercent = 160
        draft.ratioPercent = 50
        draft.alphaPercent = 40
        draft.side = EdgeSide.LEFT
        draft.height = OrbHeightSlot.BOTTOM
        draft.ocrLanguage = OcrLanguage.JAPANESE
        draft.saveLocation = "Shots"
        draft.saveFolderUri = "content://tree/example"
        assertEquals(100, snapshot.sizePercent)
        assertEquals(100, snapshot.ratioPercent)
        assertEquals(100, snapshot.alphaPercent)
        assertEquals(EdgeSide.RIGHT, snapshot.side)
        assertEquals(OrbHeightSlot.MIDDLE, snapshot.height)
        assertEquals(OcrLanguage.AUTO, snapshot.ocrLanguage)
        assertEquals("Pictures/YinYangOrb", snapshot.saveLocation)
        assertEquals(null, snapshot.saveFolderUri)
    }

    @Test
    fun t4_emptyStorageFallsBackToDefaults() = runBlocking {
        val store = InMemorySettingsPersistence()
        assertEquals(SettingsSnapshot.DEFAULT, store.load())
    }

    @Test
    fun t4_missingHalfFieldsFallBackToDefaults() = runBlocking {
        val store = InMemorySettingsPersistence(
            mapOf(
                SettingsCodec.KEY_SIZE_PERCENT to "160",
                SettingsCodec.KEY_SIDE to "LEFT"
            )
        )
        val loaded = store.load()
        assertEquals(160, loaded.sizePercent)
        assertEquals(EdgeSide.LEFT, loaded.side)
        assertEquals(100, loaded.ratioPercent)
        assertEquals(OrbHeightSlot.MIDDLE, loaded.height)
        assertEquals(OcrLanguage.AUTO, loaded.ocrLanguage)
        assertEquals("Pictures/YinYangOrb", loaded.saveLocation)
    }

    @Test
    fun t4_wrongTypeValuesFallBackToDefaultsWithoutException() = runBlocking {
        val store = InMemorySettingsPersistence(
            mapOf(
                SettingsCodec.KEY_SIZE_PERCENT to "abc",
                SettingsCodec.KEY_RATIO_PERCENT to "",
                SettingsCodec.KEY_SIDE to "SOMEWHERE",
                SettingsCodec.KEY_HEIGHT to "42",
                SettingsCodec.KEY_OCR_LANGUAGE to "null"
            )
        )
        assertEquals(SettingsSnapshot.DEFAULT, store.load())
    }

    @Test
    fun t4_saveThenLoadRoundTrip() = runBlocking {
        val store = InMemorySettingsPersistence()
        val target = SettingsSnapshot(
            sizePercent = 140,
            ratioPercent = 60,
            side = EdgeSide.LEFT,
            height = OrbHeightSlot.TOP,
            ocrLanguage = OcrLanguage.JAPANESE,
            alphaPercent = 60
        )
        store.save(target)
        val loaded = store.load()
        assertEquals(140, loaded.sizePercent)
        assertEquals(60, loaded.ratioPercent)
        assertEquals(EdgeSide.LEFT, loaded.side)
        assertEquals(OrbHeightSlot.TOP, loaded.height)
        assertEquals(OcrLanguage.JAPANESE, loaded.ocrLanguage)
        assertEquals(60, loaded.alphaPercent)
        assertEquals("Pictures/YinYangOrb", loaded.saveLocation)
        assertFalse(store.rawValues().containsKey(SettingsCodec.KEY_SAVE_LOCATION))
        assertFalse(store.rawValues().containsKey(SettingsCodec.KEY_SAVE_FOLDER_URI))

        // 自定义保存文件夹 URI 与显示名一起持久化
        val custom = SettingsSnapshot(
            saveLocation = "MyShots",
            alphaPercent = 30,
            saveFolderUri = "content://com.android.externalstorage.documents/tree/primary%3APictures%2FMyShots"
        )
        store.save(custom)
        val loadedCustom = store.load()
        assertEquals("MyShots", loadedCustom.saveLocation)
        assertEquals(custom.saveFolderUri, loadedCustom.saveFolderUri)
        assertEquals(30, loadedCustom.alphaPercent)
    }

    @Test
    fun t5_heightSlotsWithAndWithoutInsets() {
        val cases = listOf(0f, 24f)
        for (status in cases) {
            val gesture = status
            val height = 800f
            val radius = 25f
            val top = OrbVerticalPosition.centerYDp(OrbHeightSlot.TOP, height, radius, status, gesture)
            val middle = OrbVerticalPosition.centerYDp(OrbHeightSlot.MIDDLE, height, radius, status, gesture)
            val bottom = OrbVerticalPosition.centerYDp(OrbHeightSlot.BOTTOM, height, radius, status, gesture)
            for (y in listOf(top, middle, bottom)) {
                assertTrue("centerY in screen", y - radius >= status - 0.001f)
                assertTrue("centerY bottom", y + radius <= height - gesture + 0.001f)
            }
            assertEquals(height * 0.25f, top, 0.001f)
            assertEquals(height * 0.5f, middle, 0.001f)
            assertEquals(height * 0.75f, bottom, 0.001f)
            assertTrue(abs(top - middle) > 0f)
        }
    }

    @Test
    fun t5_heightSlotsClampedBySystemBarInsetsOnShortScreens() {
        val height = 240f
        val radius = 25f
        val status = 60f
        val gesture = 40f
        val minCenter = status + radius + Thresholds.TOP_HEIGHT_GAP_DP
        val maxCenter = height - gesture - radius - Thresholds.BOTTOM_HEIGHT_GAP_DP
        val top = OrbVerticalPosition.centerYDp(OrbHeightSlot.TOP, height, radius, status, gesture)
        val middle = OrbVerticalPosition.centerYDp(OrbHeightSlot.MIDDLE, height, radius, status, gesture)
        val bottom = OrbVerticalPosition.centerYDp(OrbHeightSlot.BOTTOM, height, radius, status, gesture)
        // 25% = 60 < minCenter，75% = 180 > maxCenter，按系统栏避让钳制
        assertEquals(minCenter, top, 0.001f)
        assertEquals(height * 0.5f, middle, 0.001f)
        assertEquals(maxCenter, bottom, 0.001f)
    }

    @Test
    fun t6_fr9_allItemsAppliedImmediatelyAndPersisted() = runBlocking {
        val store = InMemorySettingsPersistence()
        val draft = MutableSettingsDraft()
        val first = draft.snapshot()
        store.save(first)
        draft.sizePercent = 160
        draft.ratioPercent = 40
        draft.alphaPercent = 60
        draft.side = EdgeSide.LEFT
        draft.height = OrbHeightSlot.BOTTOM
        draft.ocrLanguage = OcrLanguage.JAPANESE
        draft.saveLocation = "Shots"
        draft.saveFolderUri = "content://tree/primary%3APictures%2FShots"
        store.save(draft.snapshot())
        val restored = store.load()
        assertEquals(160, restored.sizePercent)
        assertEquals(40, restored.ratioPercent)
        assertEquals(60, restored.alphaPercent)
        assertEquals(EdgeSide.LEFT, restored.side)
        assertEquals(OrbHeightSlot.BOTTOM, restored.height)
        assertEquals(OcrLanguage.JAPANESE, restored.ocrLanguage)
        assertEquals("Shots", restored.saveLocation)
        assertEquals(draft.saveFolderUri, restored.saveFolderUri)
    }

    @Test
    fun t6_fr9_sliderStepsMatchDisplayedValuesWithoutJumping() {
        val sizes = (Thresholds.MIN_SIZE_PERCENT..Thresholds.MAX_SIZE_PERCENT step Thresholds.SIZE_STEP_PERCENT).toList()
        assertEquals(listOf(80, 100, 120, 140, 160), sizes)
        for (v in sizes) assertEquals(v, SettingsSanitizer.sizePercent(v))
        val ratios = (Thresholds.MIN_RATIO_PERCENT..Thresholds.MAX_RATIO_PERCENT step Thresholds.RATIO_STEP_PERCENT).toList()
        assertEquals(listOf(40, 50, 60, 70, 80, 90, 100), ratios)
        for (v in ratios) assertEquals(v, SettingsSanitizer.ratioPercent(v))
        val alphas = (Thresholds.MIN_ALPHA_PERCENT..Thresholds.MAX_ALPHA_PERCENT step Thresholds.ALPHA_STEP_PERCENT).toList()
        assertEquals(listOf(30, 40, 50, 60, 70, 80, 90, 100), alphas)
        for (v in alphas) assertEquals(v, SettingsSanitizer.alphaPercent(v))
    }

    @Test
    fun t6_fr9_returningFromSettingsKeepsState() = runBlocking {
        val store = InMemorySettingsPersistence()
        val draft = MutableSettingsDraft(sizePercent = 140, ratioPercent = 70, side = EdgeSide.LEFT)
        val snap = draft.snapshot()
        store.save(snap)
        assertEquals(snap, store.load())
    }
}
