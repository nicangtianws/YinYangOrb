package top.himenosena.yinyangorb.platform.storage

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import top.himenosena.yinyangorb.core.settings.EdgeSide
import top.himenosena.yinyangorb.core.settings.OcrLanguage
import top.himenosena.yinyangorb.core.settings.OrbHeightSlot
import top.himenosena.yinyangorb.core.settings.SettingsCodec
import top.himenosena.yinyangorb.core.settings.SettingsSnapshot
import top.himenosena.yinyangorb.platform.port.ImageData
import top.himenosena.yinyangorb.platform.port.SaveResult

class FakeGalleryWriter : GalleryWriter {
    var result: SaveResult = SaveResult.Success
    val calls = mutableListOf<Pair<String, ByteArray>>()
    override fun writePng(displayName: String, pngBytes: ByteArray): SaveResult {
        calls += displayName to pngBytes
        return result
    }
}

class FakeCustomFolderWriter : CustomFolderWriter {
    var result: SaveResult = SaveResult.Success
    val calls = mutableListOf<Triple<String, String, ByteArray>>()
    override fun writePng(treeUriString: String, displayName: String, pngBytes: ByteArray): SaveResult {
        calls += Triple(treeUriString, displayName, pngBytes)
        return result
    }
}

class FakeMediaProvider : ContentProvider() {
    companion object {
        var insertedValues: ContentValues? = null
        var updatedValues: ContentValues? = null
        var deleted = false
        var nullInsert = false
        var insertThrowable: Throwable? = null
        lateinit var outputFile: File
        fun reset(file: File) {
            insertedValues = null
            updatedValues = null
            deleted = false
            nullInsert = false
            insertThrowable = null
            outputFile = file
        }
    }

    override fun onCreate(): Boolean = true
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = "image/png"
    override fun insert(uri: Uri, values: ContentValues?): Uri? {
        insertThrowable?.let { throw it }
        if (nullInsert) return null
        insertedValues = values?.let { ContentValues(it) }
        return Uri.withAppendedPath(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "1")
    }
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
        deleted = true
        return 1
    }
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int {
        updatedValues = values?.let { ContentValues(it) }
        return 1
    }
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (!outputFile.exists()) outputFile.createNewFile()
        return ParcelFileDescriptor.open(
            outputFile,
            ParcelFileDescriptor.MODE_READ_WRITE or ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE
        )
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlatformStorageTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        File(context.cacheDir, "screenshots").deleteRecursively()
        File(context.cacheDir, "clipboard").deleteRecursively()
    }

    @After
    fun tearDown() {
        File(context.cacheDir, "screenshots").deleteRecursively()
    }

    private val sampleImage = ImageData(byteArrayOf(1, 2, 3, 4), 2, 2)

    @Test
    fun t5_saveFailureClassificationThreeCategories() {
        assertEquals(SaveResult.NoPermission, SaveFailureClassifier.classify(SecurityException("no")))
        assertEquals(SaveResult.NoSpace, SaveFailureClassifier.classify(IOException("ENOSPC (No space left on device)")))
        assertEquals(SaveResult.NoSpace, SaveFailureClassifier.classify(IOException("No space left on device")))
        assertEquals(SaveResult.NoSpace, SaveFailureClassifier.classify(IOException("disk full")))
        assertEquals(SaveResult.GalleryUnavailable, SaveFailureClassifier.classify(IOException("io failure")))
        assertEquals(SaveResult.GalleryUnavailable, SaveFailureClassifier.classify(IllegalStateException("bad")))
    }

    @Test
    fun t3_uniqueNamesWithinSameSecondAndFormat() {
        val generator = UniquePngNameGenerator { 1_700_000_000_000L }
        val names = (1..5).map { generator.next() }
        assertEquals(5, names.toSet().size)
        assertTrue(names[0].matches(Regex("yinyangorb_\\d{8}_\\d{6}\\.png")))
        assertTrue(names.all { it.startsWith("yinyangorb_") && it.endsWith(".png") })
        assertNotEquals(names[0], names[1])
    }

    @Test
    fun t1_api29AndAboveNeverQueriesOrRequestsStoragePermission() = runBlocking {
        val writer = FakeGalleryWriter()
        var queried = false
        var requested = false
        val port = PlatformStoragePort(
            context = context,
            writer = writer,
            nameGenerator = UniquePngNameGenerator { 1_700_000_000_000L },
            sdkIntProvider = { 29 },
            permissionChecker = { queried = true; true },
            permissionRequester = { _, _ -> requested = true; true }
        )
        assertTrue(port.hasStoragePermission())
        assertFalse(queried)
        val result = port.saveScreenshot(sampleImage, null)
        assertEquals(SaveResult.Success, result)
        assertFalse(queried)
        assertFalse(requested)
        assertEquals(1, writer.calls.size)
    }

    @Test
    fun t2_api24to28PermissionDeniedThenGranted() = runBlocking {
        val writer = FakeGalleryWriter()
        var requestCount = 0
        var granted = false
        val port = PlatformStoragePort(
            context = context,
            writer = writer,
            nameGenerator = UniquePngNameGenerator { 1_700_000_000_000L },
            sdkIntProvider = { 28 },
            permissionChecker = { granted },
            permissionRequester = { _, _ ->
                requestCount++
                granted
            }
        )
        assertEquals(SaveResult.NoPermission, port.saveScreenshot(sampleImage, null))
        assertTrue(writer.calls.isEmpty())
        assertEquals(1, requestCount)

        // 拒绝后再次保存会重新申请
        assertEquals(SaveResult.NoPermission, port.saveScreenshot(sampleImage, null))
        assertEquals(2, requestCount)

        // 授予后正常写入
        granted = true
        assertEquals(SaveResult.Success, port.saveScreenshot(sampleImage, null))
        assertEquals(1, writer.calls.size)
    }

    @Test
    fun customFolderWritesViaSafWithoutStoragePermission() = runBlocking {
        val gallery = FakeGalleryWriter()
        val custom = FakeCustomFolderWriter()
        var requested = 0
        val port = PlatformStoragePort(
            context = context,
            writer = gallery,
            nameGenerator = UniquePngNameGenerator { 1_700_000_000_000L },
            sdkIntProvider = { 28 },
            permissionChecker = { false },
            permissionRequester = { _, _ -> requested++; false },
            customWriter = custom
        )
        val treeUri = "content://com.android.externalstorage.documents/tree/primary%3APictures%2FMyShots"
        port.setSaveFolder(treeUri)
        assertTrue(port.hasStoragePermission())
        val cacheKey = port.cacheScreenshot(sampleImage)!!
        assertEquals(SaveResult.Success, port.saveScreenshot(sampleImage, cacheKey))
        assertEquals(0, requested)
        assertTrue(gallery.calls.isEmpty())
        assertEquals(1, custom.calls.size)
        assertEquals(treeUri, custom.calls.first().first)
        assertTrue(custom.calls.first().second.endsWith(".png"))
        assertTrue(custom.calls.first().third.contentEquals(sampleImage.bytes))
        assertFalse(File(cacheKey).exists())

        // 失败保留缓存
        val key2 = port.cacheScreenshot(sampleImage)!!
        custom.result = SaveResult.GalleryUnavailable
        assertEquals(SaveResult.GalleryUnavailable, port.saveScreenshot(sampleImage, key2))
        assertTrue(File(key2).exists())

        // 清空自定义目录后恢复默认相册写入
        port.setSaveFolder(null)
        custom.result = SaveResult.Success
        val key3 = port.cacheScreenshot(sampleImage)!!
        // 授予旧版存储权限走默认路径
        val defaultPort = PlatformStoragePort(
            context = context,
            writer = gallery,
            nameGenerator = UniquePngNameGenerator { 1_700_000_000_000L },
            sdkIntProvider = { 29 },
            customWriter = custom
        )
        defaultPort.setSaveFolder(null)
        assertEquals(SaveResult.Success, defaultPort.saveScreenshot(sampleImage, null))
        assertEquals(1, gallery.calls.size)
        assertEquals(2, custom.calls.size)
        port.deleteCached(key3)
    }

    @Test
    fun t2_hasStoragePermissionBranchBySdk() {        var checkerCalls = 0
        val port28 = PlatformStoragePort(
            context = context,
            writer = FakeGalleryWriter(),
            sdkIntProvider = { 28 },
            permissionChecker = { checkerCalls++; true }
        )
        assertTrue(port28.hasStoragePermission())
        assertEquals(1, checkerCalls)

        val port29 = PlatformStoragePort(
            context = context,
            writer = FakeGalleryWriter(),
            sdkIntProvider = { 29 },
            permissionChecker = { checkerCalls++; false }
        )
        assertTrue(port29.hasStoragePermission())
        assertEquals(1, checkerCalls)
    }

    @Test
    fun t4_cacheCleanupOnSuccessFailureAndClear() = runBlocking {
        val writer = FakeGalleryWriter()
        val port = PlatformStoragePort(
            context = context,
            writer = writer,
            nameGenerator = UniquePngNameGenerator { 1_700_000_000_000L },
            sdkIntProvider = { 36 }
        )
        // 成功保存 → 删除私有缓存
        val key1 = port.cacheScreenshot(sampleImage)
        assertTrue(key1 != null && File(key1).exists())
        assertEquals(SaveResult.Success, port.saveScreenshot(sampleImage, key1))
        assertFalse(File(key1!!).exists())

        // 保存失败 → 保留缓存
        val key2 = port.cacheScreenshot(sampleImage)!!
        writer.result = SaveResult.NoSpace
        assertEquals(SaveResult.NoSpace, port.saveScreenshot(sampleImage, key2))
        assertTrue(File(key2).exists())

        // 取词框关闭清理临时截图
        port.deleteCached(key2)
        assertFalse(File(key2).exists())

        val key3 = port.cacheScreenshot(sampleImage)!!
        val key4 = port.cacheScreenshot(sampleImage)!!
        assertTrue(File(key3).exists() && File(key4).exists())
        port.clearUnsavedCache()
        assertFalse(File(key3).exists())
        assertFalse(File(key4).exists())

        // 非缓存目录路径不会被删除
        val outside = File(tempFolder.root, "outside.png").apply { writeBytes(byteArrayOf(1)) }
        port.deleteCached(outside.absolutePath)
        assertTrue(outside.exists())
    }

    @Test
    fun t1_mediaStoreScopedWriteUsesFixedPathMimeAndPendingFlags() {
        val output = File(tempFolder.root, "out.png")
        FakeMediaProvider.reset(output)
        Robolectric.setupContentProvider(FakeMediaProvider::class.java, MediaStore.AUTHORITY)
        val writer = MediaStoreGalleryWriter(context)
        val bytes = byteArrayOf(9, 8, 7)
        val result = writer.writePng("yinyangorb_20261214_120000.png", bytes)
        assertEquals(SaveResult.Success, result)
        val inserted = FakeMediaProvider.insertedValues!!
        assertEquals("Pictures/YinYangOrb", inserted.getAsString(MediaStore.Images.Media.RELATIVE_PATH))
        assertEquals("image/png", inserted.getAsString(MediaStore.Images.Media.MIME_TYPE))
        assertEquals("yinyangorb_20261214_120000.png", inserted.getAsString(MediaStore.Images.Media.DISPLAY_NAME))
        assertEquals(1, inserted.getAsInteger(MediaStore.Images.Media.IS_PENDING))
        assertEquals(0, FakeMediaProvider.updatedValues!!.getAsInteger(MediaStore.Images.Media.IS_PENDING))
        assertTrue(output.readBytes().contentEquals(bytes))
    }

    @Test
    fun t5_mediaStoreFailuresClassifiedFromProviderExceptions() {
        val output = File(tempFolder.root, "out2.png")
        FakeMediaProvider.reset(output)
        Robolectric.setupContentProvider(FakeMediaProvider::class.java, MediaStore.AUTHORITY)
        val writer = MediaStoreGalleryWriter(context)

        FakeMediaProvider.nullInsert = true
        assertEquals(SaveResult.GalleryUnavailable, writer.writePng("a.png", byteArrayOf(1)))

        FakeMediaProvider.nullInsert = false
        FakeMediaProvider.insertThrowable = SecurityException("denied")
        assertEquals(SaveResult.NoPermission, writer.writePng("b.png", byteArrayOf(1)))

        FakeMediaProvider.insertThrowable = IOException("ENOSPC")
        assertEquals(SaveResult.NoSpace, writer.writePng("c.png", byteArrayOf(1)))
    }

    @Test
    fun t6_dataStoreRoundTripDirtyFallbackAndRestartPersistence() = runBlocking {
        val file = File(tempFolder.root, "settings.preferences_pb")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val dataStore = PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })
        val repo = DataStoreSettingsRepository(dataStore)

        assertEquals(SettingsSnapshot.DEFAULT, repo.load())

        repo.update { it.copy(sizePercent = 160, ratioPercent = 60, side = EdgeSide.LEFT, height = OrbHeightSlot.TOP, ocrLanguage = OcrLanguage.JAPANESE) }
        val loaded = repo.load()
        assertEquals(160, loaded.sizePercent)
        assertEquals(60, loaded.ratioPercent)
        assertEquals(EdgeSide.LEFT, loaded.side)
        assertEquals(OrbHeightSlot.TOP, loaded.height)
        assertEquals(OcrLanguage.JAPANESE, loaded.ocrLanguage)
        assertEquals("Pictures/YinYangOrb", loaded.saveLocation)

        // 写入脏值后读回默认/合法值，不抛异常
        dataStore.edit { prefs ->
            prefs[stringPreferencesKey(SettingsCodec.KEY_SIZE_PERCENT)] = "not-a-number"
            prefs[stringPreferencesKey(SettingsCodec.KEY_SIDE)] = "UNKNOWN"
            prefs[stringPreferencesKey(SettingsCodec.KEY_OCR_LANGUAGE)] = ""
            prefs.remove(stringPreferencesKey(SettingsCodec.KEY_RATIO_PERCENT))
        }
        val dirty = repo.load()
        assertEquals(100, dirty.sizePercent)
        assertEquals(100, dirty.ratioPercent)
        assertEquals(EdgeSide.RIGHT, dirty.side)
        assertEquals(OcrLanguage.AUTO, dirty.ocrLanguage)

        // 再次写入合法值，模拟杀进程重启后仍保留
        repo.save(SettingsSnapshot(140, 70, EdgeSide.LEFT, OrbHeightSlot.BOTTOM, OcrLanguage.CHINESE))
        scope.cancel()
        delay(200)
        val scope2 = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val dataStore2 = PreferenceDataStoreFactory.create(scope = scope2, produceFile = { file })
        val repo2 = DataStoreSettingsRepository(dataStore2)
        val restarted = repo2.load()
        assertEquals(140, restarted.sizePercent)
        assertEquals(70, restarted.ratioPercent)
        assertEquals(EdgeSide.LEFT, restarted.side)
        assertEquals(OrbHeightSlot.BOTTOM, restarted.height)
        assertEquals(OcrLanguage.CHINESE, restarted.ocrLanguage)
        scope2.cancel()
    }
}
