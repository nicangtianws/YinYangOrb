package top.himenosena.yinyangorb.platform.storage

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import top.himenosena.yinyangorb.platform.port.SaveResult

/** 保存失败分类（三分：无权限 / 空间不足 / 相册不可用）。 */
object SaveFailureClassifier {
    fun classify(throwable: Throwable): SaveResult {
        if (throwable is SecurityException) return SaveResult.NoPermission
        if (throwable is IOException) {
            val message = (throwable.message ?: "").lowercase(Locale.US)
            if (message.contains("enospc") ||
                message.contains("no space") ||
                message.contains("disk full") ||
                message.contains("insufficient storage") ||
                message.contains("errno 28")
            ) {
                return SaveResult.NoSpace
            }
            return SaveResult.GalleryUnavailable
        }
        return SaveResult.GalleryUnavailable
    }
}

/** 同一秒内多次生成也互不重名。 */
class UniquePngNameGenerator(
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    private val used = HashSet<String>()
    private val format = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)

    @Synchronized
    fun next(): String {
        val timestamp = format.format(Date(clock()))
        var candidate = "yinyangorb_$timestamp.png"
        var suffix = 2
        while (!used.add(candidate)) {
            candidate = "yinyangorb_${timestamp}_$suffix.png"
            suffix++
        }
        return candidate
    }
}

/** 相册写入抽象，便于测试注入异常分类。 */
interface GalleryWriter {
    fun writePng(displayName: String, pngBytes: ByteArray): SaveResult
}

/** 自定义文件夹写入抽象（SAF tree URI）。 */
interface CustomFolderWriter {
    fun writePng(treeUriString: String, displayName: String, pngBytes: ByteArray): SaveResult
}

/** 通过 SAF DocumentsContract 向用户所选目录写入 PNG。 */
class DocumentTreeFolderWriter(private val context: Context) : CustomFolderWriter {
    override fun writePng(treeUriString: String, displayName: String, pngBytes: ByteArray): SaveResult {
        return try {
            val treeUri = Uri.parse(treeUriString)
            val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
            val resolver = context.contentResolver
            val newUri = DocumentsContract.createDocument(resolver, parentUri, MediaStoreGalleryWriter.MIME_PNG, displayName)
                ?: return SaveResult.GalleryUnavailable
            try {
                val out = resolver.openOutputStream(newUri) ?: return SaveResult.GalleryUnavailable
                out.use { it.write(pngBytes) }
                SaveResult.Success
            } catch (throwable: Throwable) {
                runCatching { DocumentsContract.deleteDocument(resolver, newUri) }
                throw throwable
            }
        } catch (throwable: Throwable) {
            when (SaveFailureClassifier.classify(throwable)) {
                SaveResult.NoSpace -> SaveResult.NoSpace
                else -> SaveResult.GalleryUnavailable
            }
        }
    }
}

/** MediaStore 写入实现：API 29+ 走分区存储；24~28 写公共 Pictures 目录并插入相册。 */
class MediaStoreGalleryWriter(
    private val context: Context
) : GalleryWriter {

    override fun writePng(displayName: String, pngBytes: ByteArray): SaveResult {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                writeScoped(displayName, pngBytes)
            } else {
                writeLegacy(displayName, pngBytes)
            }
        } catch (throwable: Throwable) {
            SaveFailureClassifier.classify(throwable)
        }
    }

    private fun writeScoped(displayName: String, pngBytes: ByteArray): SaveResult {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, MIME_PNG)
            put(MediaStore.Images.Media.RELATIVE_PATH, RELATIVE_PATH)
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri: Uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: return SaveResult.GalleryUnavailable
        try {
            val stream = resolver.openOutputStream(uri) ?: return SaveResult.GalleryUnavailable
            stream.use { it.write(pngBytes) }
            val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
            return SaveResult.Success
        } catch (throwable: Throwable) {
            try {
                resolver.delete(uri, null, null)
            } catch (_: Throwable) {
                // 清理失败不覆盖原始分类
            }
            throw throwable
        }
    }

    private fun writeLegacy(displayName: String, pngBytes: ByteArray): SaveResult {
        val picturesDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
        val targetDir = File(picturesDir, "YinYangOrb")
        if (!targetDir.exists() && !targetDir.mkdirs()) {
            return SaveResult.GalleryUnavailable
        }
        val file = File(targetDir, displayName)
        file.outputStream().use { it.write(pngBytes) }
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, MIME_PNG)
            put(MediaStore.Images.Media.DATA, file.absolutePath)
            put(MediaStore.Images.Media.DATE_TAKEN, System.currentTimeMillis())
        }
        val uri = try {
            context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        } catch (_: Throwable) {
            null
        }
        if (uri == null) {
            MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), arrayOf(MIME_PNG), null)
        }
        return SaveResult.Success
    }

    companion object {
        const val RELATIVE_PATH = "Pictures/YinYangOrb"
        const val MIME_PNG = "image/png"
    }
}
