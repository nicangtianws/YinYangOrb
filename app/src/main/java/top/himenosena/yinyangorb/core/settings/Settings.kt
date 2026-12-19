package top.himenosena.yinyangorb.core.settings

import top.himenosena.yinyangorb.core.common.Thresholds

/** 贴边侧。 */
enum class EdgeSide { LEFT, RIGHT }

/** 纵向高度档。 */
enum class OrbHeightSlot { TOP, MIDDLE, BOTTOM }

/** OCR 语言三档。 */
enum class OcrLanguage { AUTO, CHINESE, JAPANESE }

/** 设置默认值与固定常量。 */
object SettingsDefaults {
    const val SIZE_PERCENT: Int = 100
    const val RATIO_PERCENT: Int = 100
    const val ALPHA_PERCENT: Int = 100
    val SIDE: EdgeSide = EdgeSide.RIGHT
    val HEIGHT: OrbHeightSlot = OrbHeightSlot.MIDDLE
    val OCR_LANGUAGE: OcrLanguage = OcrLanguage.AUTO
    const val SAVE_LOCATION: String = "Pictures/YinYangOrb"
}

/**
 * 档位收敛与边界钳制（唯一实现）。
 *
 * 取舍：就近收敛，等距时向上（例如 70% 距 60/80 等距 → 80%；65% → 60%）。
 * 先钳制到合法区间，再按步进对齐，保证任意输入都有确定结果。
 */
object SettingsSanitizer {
    fun sizePercent(raw: Int): Int = snap(raw, Thresholds.MIN_SIZE_PERCENT, Thresholds.MAX_SIZE_PERCENT, Thresholds.SIZE_STEP_PERCENT)

    fun ratioPercent(raw: Int): Int = snap(raw, Thresholds.MIN_RATIO_PERCENT, Thresholds.MAX_RATIO_PERCENT, Thresholds.RATIO_STEP_PERCENT)

    fun alphaPercent(raw: Int): Int = snap(raw, Thresholds.MIN_ALPHA_PERCENT, Thresholds.MAX_ALPHA_PERCENT, Thresholds.ALPHA_STEP_PERCENT)

    private fun snap(raw: Int, min: Int, max: Int, step: Int): Int {
        val clamped = raw.coerceIn(min, max)
        val steps = ((clamped - min) + step / 2) / step
        return (min + steps * step).coerceIn(min, max)
    }
}

/** 不可变设置快照：其他模块只读。 */
data class SettingsSnapshot(
    val sizePercent: Int = SettingsDefaults.SIZE_PERCENT,
    val ratioPercent: Int = SettingsDefaults.RATIO_PERCENT,
    val side: EdgeSide = SettingsDefaults.SIDE,
    val height: OrbHeightSlot = SettingsDefaults.HEIGHT,
    val ocrLanguage: OcrLanguage = SettingsDefaults.OCR_LANGUAGE,
    val saveLocation: String = SettingsDefaults.SAVE_LOCATION,
    val alphaPercent: Int = SettingsDefaults.ALPHA_PERCENT,
    val saveFolderUri: String? = null
) {
    val diameterDp: Float get() = Thresholds.BASE_ORB_DP * sizePercent / 100f
    val visibleWidthDp: Float get() = diameterDp * ratioPercent / 100f
    val alpha: Float get() = alphaPercent / 100f
    val isHalfHidden: Boolean get() = ratioPercent < SettingsDefaults.RATIO_PERCENT

    companion object {
        val DEFAULT = SettingsSnapshot()
    }
}

/** 可编辑来源：写入脏值也只会产出合法快照。 */
class MutableSettingsDraft(
    sizePercent: Int = SettingsDefaults.SIZE_PERCENT,
    ratioPercent: Int = SettingsDefaults.RATIO_PERCENT,
    side: EdgeSide = SettingsDefaults.SIDE,
    height: OrbHeightSlot = SettingsDefaults.HEIGHT,
    ocrLanguage: OcrLanguage = SettingsDefaults.OCR_LANGUAGE,
    alphaPercent: Int = SettingsDefaults.ALPHA_PERCENT,
    saveLocation: String = SettingsDefaults.SAVE_LOCATION,
    saveFolderUri: String? = null
) {
    var sizePercent: Int = sizePercent
    var ratioPercent: Int = ratioPercent
    var side: EdgeSide = side
    var height: OrbHeightSlot = height
    var ocrLanguage: OcrLanguage = ocrLanguage
    var alphaPercent: Int = alphaPercent
    var saveLocation: String = saveLocation
    var saveFolderUri: String? = saveFolderUri

    fun snapshot(): SettingsSnapshot = SettingsSnapshot(
        sizePercent = SettingsSanitizer.sizePercent(sizePercent),
        ratioPercent = SettingsSanitizer.ratioPercent(ratioPercent),
        side = side,
        height = height,
        ocrLanguage = ocrLanguage,
        saveLocation = saveLocation,
        alphaPercent = SettingsSanitizer.alphaPercent(alphaPercent),
        saveFolderUri = saveFolderUri
    )
}

/** 持久化契约：字段、缺省回落、脏值回落、写入时机。 */
interface SettingsPersistence {
    /** 读取并解码；任何缺字段/脏值都回落默认，不抛异常。 */
    suspend fun load(): SettingsSnapshot

    /** 设置变更时立即整包写入。 */
    suspend fun save(snapshot: SettingsSnapshot)
}

/** 持久化 key 与编解码（唯一实现）。 */
object SettingsCodec {
    const val KEY_SIZE_PERCENT = "orb_size_percent"
    const val KEY_RATIO_PERCENT = "orb_ratio_percent"
    const val KEY_ALPHA_PERCENT = "orb_alpha_percent"
    const val KEY_SIDE = "orb_side"
    const val KEY_HEIGHT = "orb_height"
    const val KEY_OCR_LANGUAGE = "ocr_language"
    const val KEY_SAVE_LOCATION = "save_location"
    const val KEY_SAVE_FOLDER_URI = "save_folder_uri"

    val persistedKeys: List<String> = listOf(
        KEY_SIZE_PERCENT,
        KEY_RATIO_PERCENT,
        KEY_ALPHA_PERCENT,
        KEY_SIDE,
        KEY_HEIGHT,
        KEY_OCR_LANGUAGE,
        KEY_SAVE_LOCATION,
        KEY_SAVE_FOLDER_URI
    )

    fun encode(snapshot: SettingsSnapshot): Map<String, String> {
        val result = linkedMapOf(
            KEY_SIZE_PERCENT to SettingsSanitizer.sizePercent(snapshot.sizePercent).toString(),
            KEY_RATIO_PERCENT to SettingsSanitizer.ratioPercent(snapshot.ratioPercent).toString(),
            KEY_ALPHA_PERCENT to SettingsSanitizer.alphaPercent(snapshot.alphaPercent).toString(),
            KEY_SIDE to snapshot.side.name,
            KEY_HEIGHT to snapshot.height.name,
            KEY_OCR_LANGUAGE to snapshot.ocrLanguage.name
        )
        val folderUri = snapshot.saveFolderUri?.trim()
        if (!folderUri.isNullOrEmpty()) {
            result[KEY_SAVE_FOLDER_URI] = folderUri
            result[KEY_SAVE_LOCATION] = snapshot.saveLocation
        }
        return result
    }

    fun decode(raw: Map<String, String?>): SettingsSnapshot {
        val size = raw[KEY_SIZE_PERCENT]?.trim()?.toIntOrNull()
            ?.let { SettingsSanitizer.sizePercent(it) } ?: SettingsDefaults.SIZE_PERCENT
        val ratio = raw[KEY_RATIO_PERCENT]?.trim()?.toIntOrNull()
            ?.let { SettingsSanitizer.ratioPercent(it) } ?: SettingsDefaults.RATIO_PERCENT
        val alpha = raw[KEY_ALPHA_PERCENT]?.trim()?.toIntOrNull()
            ?.let { SettingsSanitizer.alphaPercent(it) } ?: SettingsDefaults.ALPHA_PERCENT
        val side = parseEnum<EdgeSide>(raw[KEY_SIDE]) ?: SettingsDefaults.SIDE
        val height = parseEnum<OrbHeightSlot>(raw[KEY_HEIGHT]) ?: SettingsDefaults.HEIGHT
        val ocr = parseEnum<OcrLanguage>(raw[KEY_OCR_LANGUAGE]) ?: SettingsDefaults.OCR_LANGUAGE
        val folderUri = raw[KEY_SAVE_FOLDER_URI]?.trim()?.takeIf { it.isNotEmpty() }
        val saveLocation = if (folderUri != null) {
            raw[KEY_SAVE_LOCATION]?.trim()?.takeIf { it.isNotEmpty() } ?: SettingsDefaults.SAVE_LOCATION
        } else {
            SettingsDefaults.SAVE_LOCATION
        }
        return SettingsSnapshot(
            sizePercent = size,
            ratioPercent = ratio,
            side = side,
            height = height,
            ocrLanguage = ocr,
            saveLocation = saveLocation,
            alphaPercent = alpha,
            saveFolderUri = folderUri
        )
    }

    private inline fun <reified T : Enum<T>> parseEnum(value: String?): T? {
        if (value.isNullOrBlank()) return null
        val trimmed = value.trim()
        return enumValues<T>().firstOrNull { it.name.equals(trimmed, ignoreCase = true) }
    }
}

/** 内存 fake：供 core-settings 与 core-session 测试使用，不依赖 Android。 */
class InMemorySettingsPersistence(initial: Map<String, String?> = emptyMap()) : SettingsPersistence {
    private val raw: MutableMap<String, String?> = initial.toMutableMap()

    override suspend fun load(): SettingsSnapshot = SettingsCodec.decode(raw.toMap())

    override suspend fun save(snapshot: SettingsSnapshot) {
        raw.clear()
        raw.putAll(SettingsCodec.encode(snapshot))
    }

    fun rawValues(): Map<String, String?> = raw.toMap()
}

/**
 * 高度档与系统栏避让（纯计算，单位 dp）。
 *
 * 上 = 屏高 25%，中 = 屏高 50%，下 = 屏高 75%；
 * 结果再按系统栏避让钳制到
 * [statusBar inset + 球半径 + 12dp, 屏高 - (systemGestures inset + 球半径 + 16dp)]，
 * 避免极端小屏/大系统栏时球与系统栏重叠。
 */
object OrbVerticalPosition {
    fun centerYDp(
        slot: OrbHeightSlot,
        screenHeightDp: Float,
        radiusDp: Float,
        statusBarInsetDp: Float,
        gestureInsetDp: Float
    ): Float {
        val safeStatus = statusBarInsetDp.coerceAtLeast(0f)
        val safeGesture = gestureInsetDp.coerceAtLeast(0f)
        val minCenterY = safeStatus + radiusDp + Thresholds.TOP_HEIGHT_GAP_DP
        val maxCenterY = screenHeightDp - safeGesture - radiusDp - Thresholds.BOTTOM_HEIGHT_GAP_DP
        val raw = when (slot) {
            OrbHeightSlot.TOP -> screenHeightDp * 0.25f
            OrbHeightSlot.MIDDLE -> screenHeightDp * 0.5f
            OrbHeightSlot.BOTTOM -> screenHeightDp * 0.75f
        }
        return if (minCenterY <= maxCenterY) raw.coerceIn(minCenterY, maxCenterY) else screenHeightDp * 0.5f
    }
}
