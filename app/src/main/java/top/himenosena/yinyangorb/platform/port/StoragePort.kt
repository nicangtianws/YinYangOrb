package top.himenosena.yinyangorb.platform.port

/** 保存结果分类。 */
sealed interface SaveResult {
    data object Success : SaveResult
    data object NoPermission : SaveResult
    data object NoSpace : SaveResult
    data object GalleryUnavailable : SaveResult
}

/** 存储端口：私有缓存缓存、相册保存与授权清理。 */
interface StoragePort {
    /** 先缓存到应用私有目录，返回缓存 key；失败返回 null。 */
    suspend fun cacheScreenshot(image: ImageData): String?

    /** 设置自定义保存目录（SAF tree URI）；null 表示默认 Pictures/YinYangOrb。 */
    fun setSaveFolder(uri: String?)

    /** 写入当前保存目录（默认 Pictures/YinYangOrb；自定义目录经 SAF 写入）。 */
    suspend fun saveScreenshot(image: ImageData, cacheKey: String?): SaveResult

    fun deleteCached(cacheKey: String?)

    fun clearUnsavedCache()

    fun hasStoragePermission(): Boolean
}
