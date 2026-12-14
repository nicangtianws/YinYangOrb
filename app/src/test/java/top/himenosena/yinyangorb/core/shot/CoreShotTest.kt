package top.himenosena.yinyangorb.core.shot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import top.himenosena.yinyangorb.core.common.RectD
import top.himenosena.yinyangorb.core.settings.OcrLanguage

class CoreShotTest {

    @Test
    fun t1_screenshotPathByApiLevel() {
        assertEquals(ScreenshotPath.MEDIA_PROJECTION, ScreenshotPathDecider.decide(24, true))
        assertEquals(ScreenshotPath.MEDIA_PROJECTION, ScreenshotPathDecider.decide(29, true))
        assertEquals(ScreenshotPath.ACCESSIBILITY, ScreenshotPathDecider.decide(30, true))
        assertEquals(ScreenshotPath.ACCESSIBILITY, ScreenshotPathDecider.decide(34, true))
        // 边界 29 ↔ 30
        assertEquals(ScreenshotPath.MEDIA_PROJECTION, ScreenshotPathDecider.decide(29, false))
        assertEquals(ScreenshotPath.ACCESSIBILITY, ScreenshotPathDecider.decide(30, true))
        // 能力缺失回落 MediaProjection
        assertEquals(ScreenshotPath.MEDIA_PROJECTION, ScreenshotPathDecider.decide(34, false))
    }

    @Test
    fun t2_idleTrackerTimeAndDistanceBoundaries() {
        val t = ShotIdleTracker()
        t.start(100f, 100f, 0L)
        assertFalse(t.update(100f, 100f, 1999L))
        assertTrue(t.update(100f, 100f, 2000L))
        // triggered 后保持 true
        assertTrue(t.update(100f, 100f, 3000L))

        // 位移 9dp 不重置，持续到 2000ms 触发
        val m9 = ShotIdleTracker()
        m9.start(0f, 0f, 0L)
        assertFalse(m9.update(9f, 0f, 1999L))
        assertTrue(m9.update(9f, 0f, 2000L))

        // 位移 10dp / 11dp 重置计时
        for (move in listOf(10f, 11f)) {
            val tracker = ShotIdleTracker()
            tracker.start(0f, 0f, 0L)
            assertFalse(tracker.update(move, 0f, 2000L))
            assertFalse(tracker.update(move, 0f, 3999L))
            assertTrue(tracker.update(move, 0f, 4000L))
        }

        // 中途抖动一次后重新计时
        val jitter = ShotIdleTracker()
        jitter.start(0f, 0f, 0L)
        assertFalse(jitter.update(0f, 0f, 1500L))
        assertFalse(jitter.update(20f, 0f, 1600L))
        assertFalse(jitter.update(20f, 0f, 3599L))
        assertTrue(jitter.update(20f, 0f, 3600L))

        jitter.reset()
        assertFalse(jitter.update(20f, 0f, 3601L))
        assertFalse(jitter.update(20f, 0f, 5600L))
        assertTrue(jitter.update(20f, 0f, 5601L))
    }

    @Test
    fun t3_selectionValidityNineCombinations() {
        val sizes = listOf(9f, 10f, 11f)
        for (w in sizes) {
            for (h in sizes) {
                val expected = w >= 10f && h >= 10f
                assertEquals("w=$w h=$h", expected, ShotSelection.isValid(w, h))
            }
        }
        val rect = ShotSelection.normalized(300f, 400f, 100f, 150f)
        assertEquals(RectD(100f, 150f, 300f, 400f), rect)
    }

    @Test
    fun t4_cropConversionAndClamping() {
        val normal = ShotCrop.compute(RectD(100f, 200f, 500f, 800f), 1080f, 2400f, 1080, 2400)
        assertEquals(CropRect(100, 200, 500, 800), normal)
        assertEquals(400, normal.width)
        assertEquals(600, normal.height)

        val crossRight = ShotCrop.compute(RectD(900f, 100f, 1200f, 300f), 1080f, 2400f, 1080, 2400)
        assertEquals(CropRect(900, 100, 1080, 300), crossRight)

        val crossBottom = ShotCrop.compute(RectD(100f, 2300f, 500f, 2600f), 1080f, 2400f, 1080, 2400)
        assertEquals(CropRect(100, 2300, 500, 2400), crossBottom)

        // 屏幕 dp 与位图比例换算
        val scaled = ShotCrop.compute(RectD(50f, 100f, 250f, 400f), 540f, 1200f, 1080, 2400)
        assertEquals(CropRect(100, 200, 500, 800), scaled)

        val outside = ShotCrop.compute(RectD(1200f, 100f, 1300f, 200f), 1080f, 2400f, 1080, 2400)
        assertTrue(outside.isEmpty)
    }

    @Test
    fun t5_recognizerSelectionAutoAndManual() {
        val samples = mapOf(
            "纯中文" to ("你好世界" to OcrRecognizer.CHINESE),
            "纯日文" to ("こんにちは世界" to OcrRecognizer.JAPANESE),
            "日中混排" to ("你好こんにちは" to OcrRecognizer.JAPANESE),
            "纯英文" to ("Hello World" to OcrRecognizer.CHINESE),
            "纯数字" to ("12345" to OcrRecognizer.CHINESE),
            "空串" to ("" to OcrRecognizer.CHINESE)
        )
        for ((label, pair) in samples) {
            val (text, expected) = pair
            assertEquals(label, expected, OcrRecognizerSelector.select(OcrLanguage.AUTO, text))
        }
        // 片假名范围 U+30A0~U+30FF 与平假名 U+3040 也判别为日文
        assertEquals(OcrRecognizer.JAPANESE, OcrRecognizerSelector.select(OcrLanguage.AUTO, "カタカナ"))
        assertEquals(OcrRecognizer.JAPANESE, OcrRecognizerSelector.select(OcrLanguage.AUTO, "\u3040"))
        assertEquals(OcrRecognizer.CHINESE, OcrRecognizerSelector.select(OcrLanguage.AUTO, "\u30FF".let { "汉" + it }.replace("\u30FF", "a")))
        assertTrue(OcrRecognizerSelector.containsKana("テスト"))
        assertFalse(OcrRecognizerSelector.containsKana("测试123"))

        // 手动模式跳过判别
        assertEquals(OcrRecognizer.CHINESE, OcrRecognizerSelector.select(OcrLanguage.CHINESE, "こんにちは"))
        assertEquals(OcrRecognizer.JAPANESE, OcrRecognizerSelector.select(OcrLanguage.JAPANESE, "纯中文"))
    }

    @Test
    fun t6_textNormalizationAndReleaseChecklistConsumedOnce() {
        assertEquals("", ShotText.normalize(""))
        assertEquals("", ShotText.normalize("  \n \n\t"))
        assertEquals("第一行\n第二行", ShotText.normalize("  第一行 \n\n   第二行  \n"))
        assertEquals("こんにちは\n你好", ShotText.normalizeLines(listOf(" こんにちは ", "", "你好")))
        assertTrue(ShotText.normalize("   ").isEmpty())

        val list = ReleaseChecklist()
        list.addAll(listOf(ReleaseItem.OCR_MODEL, ReleaseItem.BITMAP, ReleaseItem.VIRTUAL_DISPLAY))
        assertEquals(3, list.pendingCount)
        val consumed = list.consume()
        assertEquals(3, consumed.size)
        assertTrue(ReleaseItem.OCR_MODEL in consumed)
        assertTrue(ReleaseItem.BITMAP in consumed)
        assertTrue(ReleaseItem.VIRTUAL_DISPLAY in consumed)
        assertEquals(0, list.pendingCount)
        assertTrue(list.consume().isEmpty())
    }

    @Test
    fun fr7_acceptanceAllFiveCriteriaHaveCases() {
        // 1. 停住满 2s 必进入框选；未满 2s 不进入
        val tracker = ShotIdleTracker()
        tracker.start(0f, 0f, 0L)
        assertFalse(tracker.update(0f, 0f, 1999L))
        assertTrue(tracker.update(0f, 0f, 2000L))
        // 2. 框选宽或高小于 10dp 不截图
        assertFalse(ShotSelection.isValid(9.9f, 100f))
        assertFalse(ShotSelection.isValid(100f, 9.9f))
        assertTrue(ShotSelection.isValid(10f, 10f))
        // 3. 两条截图路径均可得到裁剪结果
        assertEquals(ScreenshotPath.MEDIA_PROJECTION, ScreenshotPathDecider.decide(29, true))
        assertEquals(ScreenshotPath.ACCESSIBILITY, ScreenshotPathDecider.decide(30, true))
        assertEquals(CropRect(10, 20, 110, 120), ShotCrop.compute(RectD(10f, 20f, 110f, 120f), 1080f, 2400f, 1080, 2400))
        // 4. 中日各识别器与自动不误判
        assertEquals(OcrRecognizer.JAPANESE, OcrRecognizerSelector.select(OcrLanguage.AUTO, "かな"))
        assertEquals(OcrRecognizer.CHINESE, OcrRecognizerSelector.select(OcrLanguage.AUTO, "中文页面"))
        // 5. 释放清单在会话结束时消费一次
        val checklist = ReleaseChecklist(listOf(ReleaseItem.BITMAP))
        assertEquals(1, checklist.consume().size)
        assertEquals(0, checklist.consume().size)
    }
}
