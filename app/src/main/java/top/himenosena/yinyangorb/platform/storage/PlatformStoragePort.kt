package top.himenosena.yinyangorb.platform.storage

import android.Manifest
import android.content.Context
import android.os.Build
import androidx.core.content.ContextCompat
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.himenosena.yinyangorb.platform.port.ImageData
import top.himenosena.yinyangorb.platform.port.SaveResult
import top.himenosena.yinyangorb.platform.port.StoragePort

/** MD-8 存储端口实现：私有缓存 + MediaStore 写入 + API 24~28 权限时机。 */
class PlatformStoragePort(
    private val context: Context,
    private val writer: GalleryWriter = MediaStoreGalleryWriter(context.applicationContext),
    private val nameGenerator: UniquePngNameGenerator = UniquePngNameGenerator(),
    private val sdkIntProvider: () -> Int = { Build.VERSION.SDK_INT },
    private val permissionChecker: (Context) -> Boolean = { ctx ->
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
    },
    private val permissionRequester: suspend (Context, String) -> Boolean = { ctx, permission ->
        PendingPermissionRequest.request(ctx, permission)
    },
    private val customWriter: CustomFolderWriter = DocumentTreeFolderWriter(context.applicationContext)
) : StoragePort {

    private val cacheDir: File = File(context.applicationContext.cacheDir, "screenshots")
    @Volatile
    private var saveFolderUri: String? = null

    override fun setSaveFolder(uri: String?) {
        saveFolderUri = uri?.trim()?.takeIf { it.isNotEmpty() }
    }

    override suspend fun cacheScreenshot(image: ImageData): String? = withContext(Dispatchers.IO) {
        try {
            if (!cacheDir.exists()) cacheDir.mkdirs()
            val file = File(cacheDir, nameGenerator.next())
            file.writeBytes(image.bytes)
            file.absolutePath
        } catch (_: Throwable) {
            null
        }
    }

    override suspend fun saveScreenshot(image: ImageData, cacheKey: String?): SaveResult {
        val customUri = saveFolderUri
        if (customUri != null) {
            val result = withContext(Dispatchers.IO) {
                customWriter.writePng(customUri, nameGenerator.next(), image.bytes)
            }
            if (result == SaveResult.Success) {
                deleteCached(cacheKey)
            }
            return result
        }
        if (sdkIntProvider() < Build.VERSION_CODES.Q) {
            if (!permissionChecker(context)) {
                val granted = permissionRequester(context, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                if (!granted) return SaveResult.NoPermission
            }
        }
        val result = withContext(Dispatchers.IO) {
            writer.writePng(nameGenerator.next(), image.bytes)
        }
        if (result == SaveResult.Success) {
            deleteCached(cacheKey)
        }
        return result
    }

    override fun deleteCached(cacheKey: String?) {
        if (cacheKey.isNullOrBlank()) return
        try {
            val file = File(cacheKey)
            val canonical = file.canonicalFile
            val cacheCanonical = cacheDir.canonicalFile
            if (canonical.path.startsWith(cacheCanonical.path)) {
                if (canonical.exists()) canonical.delete()
            }
        } catch (_: Throwable) {
            // 清理失败不影响主流程
        }
    }

    override fun clearUnsavedCache() {
        try {
            if (cacheDir.exists()) {
                cacheDir.listFiles()?.forEach { it.delete() }
            }
        } catch (_: Throwable) {
            // 忽略
        }
    }

    override fun hasStoragePermission(): Boolean {
        if (saveFolderUri != null) return true
        if (sdkIntProvider() >= Build.VERSION_CODES.Q) return true
        return permissionChecker(context)
    }
}
