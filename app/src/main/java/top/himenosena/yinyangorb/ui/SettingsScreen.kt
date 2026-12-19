package top.himenosena.yinyangorb.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import top.himenosena.yinyangorb.R
import top.himenosena.yinyangorb.core.common.Thresholds
import top.himenosena.yinyangorb.core.settings.EdgeSide
import top.himenosena.yinyangorb.core.settings.OcrLanguage
import top.himenosena.yinyangorb.core.settings.OrbHeightSlot
import top.himenosena.yinyangorb.core.settings.SettingsDefaults
import top.himenosena.yinyangorb.core.settings.SettingsSnapshot
import top.himenosena.yinyangorb.core.settings.SettingsSanitizer

private val SIZE_OPTIONS: List<Int> =
    (Thresholds.MIN_SIZE_PERCENT..Thresholds.MAX_SIZE_PERCENT step Thresholds.SIZE_STEP_PERCENT).toList()
private val RATIO_OPTIONS: List<Int> =
    (Thresholds.MIN_RATIO_PERCENT..Thresholds.MAX_RATIO_PERCENT step Thresholds.RATIO_STEP_PERCENT).toList()
private val ALPHA_OPTIONS: List<Int> =
    (Thresholds.MIN_ALPHA_PERCENT..Thresholds.MAX_ALPHA_PERCENT step Thresholds.ALPHA_STEP_PERCENT).toList()

/** 设置页：阴阳玉尺寸/比例/透明度/位置/高度 + 截图保存位置（点击选择）+ OCR 语言。 */
@Composable
fun SettingsScreen(
    snapshot: SettingsSnapshot,
    onSizeChange: (Int) -> Unit,
    onRatioChange: (Int) -> Unit,
    onAlphaChange: (Int) -> Unit,
    onSideChange: (EdgeSide) -> Unit,
    onHeightChange: (OrbHeightSlot) -> Unit,
    onSaveLocationClick: () -> Unit,
    onOcrLanguageChange: (OcrLanguage) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("settings_back")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.settings_back)
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.settings_title),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SectionTitle(stringResource(R.string.settings_group_orb))

                val sizeValue = SettingsSanitizer.sizePercent(snapshot.sizePercent)
                val sizeIndex = SIZE_OPTIONS.indexOf(sizeValue)
                    .takeIf { it >= 0 } ?: SIZE_OPTIONS.indexOf(SettingsDefaults.SIZE_PERCENT)
                StepSlider(
                    label = stringResource(R.string.settings_size),
                    valueText = stringResource(R.string.settings_size_value, sizeValue),
                    index = sizeIndex,
                    values = SIZE_OPTIONS,
                    onChange = onSizeChange,
                    tag = "size_slider"
                )

                val ratioValue = SettingsSanitizer.ratioPercent(snapshot.ratioPercent)
                val ratioIndex = RATIO_OPTIONS.indexOf(ratioValue)
                    .takeIf { it >= 0 } ?: RATIO_OPTIONS.indexOf(SettingsDefaults.RATIO_PERCENT)
                StepSlider(
                    label = stringResource(R.string.settings_ratio),
                    valueText = stringResource(R.string.settings_ratio_value, ratioValue),
                    index = ratioIndex,
                    values = RATIO_OPTIONS,
                    onChange = onRatioChange,
                    tag = "ratio_slider"
                )

                val alphaValue = SettingsSanitizer.alphaPercent(snapshot.alphaPercent)
                val alphaIndex = ALPHA_OPTIONS.indexOf(alphaValue)
                    .takeIf { it >= 0 } ?: ALPHA_OPTIONS.indexOf(SettingsDefaults.ALPHA_PERCENT)
                StepSlider(
                    label = stringResource(R.string.settings_alpha),
                    valueText = stringResource(R.string.settings_alpha_value, alphaValue),
                    index = alphaIndex,
                    values = ALPHA_OPTIONS,
                    onChange = onAlphaChange,
                    tag = "alpha_slider"
                )

                DropdownField(
                    label = stringResource(R.string.settings_position),
                    selected = snapshot.side,
                    options = listOf(
                        EdgeSide.LEFT to stringResource(R.string.settings_edge_left),
                        EdgeSide.RIGHT to stringResource(R.string.settings_edge_right)
                    ),
                    onSelect = onSideChange,
                    tag = "side_dropdown"
                )

                DropdownField(
                    label = stringResource(R.string.settings_height),
                    selected = snapshot.height,
                    options = listOf(
                        OrbHeightSlot.TOP to stringResource(R.string.settings_height_top),
                        OrbHeightSlot.MIDDLE to stringResource(R.string.settings_height_middle),
                        OrbHeightSlot.BOTTOM to stringResource(R.string.settings_height_bottom)
                    ),
                    onSelect = onHeightChange,
                    tag = "height_dropdown"
                )

                Spacer(modifier = Modifier.height(6.dp))
                HorizontalDivider()
                Spacer(modifier = Modifier.height(6.dp))
                SectionTitle(stringResource(R.string.settings_group_capture))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onSaveLocationClick)
                        .testTag("save_location")
                        .padding(vertical = 4.dp)
                ) {
                    Text(
                        text = stringResource(R.string.settings_save_location),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = snapshot.saveLocation,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))
                HorizontalDivider()
                Spacer(modifier = Modifier.height(6.dp))
                SectionTitle(stringResource(R.string.settings_group_ocr))

                DropdownField(
                    label = stringResource(R.string.settings_ocr_language),
                    selected = snapshot.ocrLanguage,
                    options = listOf(
                        OcrLanguage.AUTO to stringResource(R.string.settings_ocr_auto),
                        OcrLanguage.CHINESE to stringResource(R.string.settings_ocr_chinese),
                        OcrLanguage.JAPANESE to stringResource(R.string.settings_ocr_japanese)
                    ),
                    onSelect = onOcrLanguageChange,
                    tag = "ocr_dropdown"
                )
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(vertical = 8.dp)
    )
}

@Composable
private fun StepSlider(
    label: String,
    valueText: String,
    index: Int,
    values: List<Int>,
    onChange: (Int) -> Unit,
    tag: String
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.testTag("${tag}_value")
            )
        }
        Slider(
            value = index.toFloat(),
            onValueChange = { raw ->
                val newIndex = raw.roundToInt().coerceIn(0, values.lastIndex)
                onChange(values[newIndex])
            },
            valueRange = 0f..values.lastIndex.toFloat(),
            steps = (values.lastIndex - 1).coerceAtLeast(0),
            modifier = Modifier
                .fillMaxWidth()
                .testTag(tag)
        )
    }
}

@Composable
private fun <T> DropdownField(
    label: String,
    selected: T,
    options: List<Pair<T, String>>,
    onSelect: (T) -> Unit,
    tag: String
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedText = options.firstOrNull { it.first == selected }?.second ?: ""
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(bottom = 4.dp)
        )
        Box(modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = { expanded = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(tag)
            ) {
                Text(
                    text = selectedText,
                    modifier = Modifier.weight(1f),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Icon(
                    imageVector = Icons.Default.ArrowDropDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false }
            ) {
                options.forEachIndexed { idx, (value, text) ->
                    DropdownMenuItem(
                        text = { Text(text) },
                        onClick = {
                            expanded = false
                            onSelect(value)
                        },
                        modifier = Modifier.testTag("${tag}_option_$idx")
                    )
                }
            }
        }
    }
}
