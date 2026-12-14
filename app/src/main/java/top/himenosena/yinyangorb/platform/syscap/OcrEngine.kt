package top.himenosena.yinyangorb.platform.syscap

import android.graphics.BitmapFactory
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import top.himenosena.yinyangorb.core.shot.OcrRecognizer
import top.himenosena.yinyangorb.platform.port.ImageData

/** OCR 引擎抽象，便于替换与释放。 */
interface OcrEngine {
    suspend fun recognize(image: ImageData, recognizer: OcrRecognizer): String
    fun release()
}

/** ML Kit 捆绑版中/日识别器（离线、无首启下载）。 */
class MlKitOcrEngine : OcrEngine {
    private var chinese: TextRecognizer? = null
    private var japanese: TextRecognizer? = null

    private fun chineseClient(): TextRecognizer =
        chinese ?: TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build()).also { chinese = it }

    private fun japaneseClient(): TextRecognizer =
        japanese ?: TextRecognition.getClient(JapaneseTextRecognizerOptions.Builder().build()).also { japanese = it }

    override suspend fun recognize(image: ImageData, recognizer: OcrRecognizer): String {
        val bitmap = try {
            BitmapFactory.decodeByteArray(image.bytes, 0, image.bytes.size)
        } catch (_: Throwable) {
            null
        } ?: return ""
        val input = InputImage.fromBitmap(bitmap, 0)
        val client = if (recognizer == OcrRecognizer.CHINESE) chineseClient() else japaneseClient()
        return suspendCancellableCoroutine { continuation ->
            client.process(input)
                .addOnSuccessListener { result ->
                    runCatching { bitmap.recycle() }
                    if (continuation.isActive) continuation.resume(result.text)
                }
                .addOnFailureListener {
                    runCatching { bitmap.recycle() }
                    if (continuation.isActive) continuation.resume("")
                }
                .addOnCanceledListener {
                    runCatching { bitmap.recycle() }
                    if (continuation.isActive) continuation.resume("")
                }
        }
    }

    override fun release() {
        runCatching { chinese?.close() }
        runCatching { japanese?.close() }
        chinese = null
        japanese = null
    }
}
