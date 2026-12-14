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

    /** 写入相册 Pictures/YinYangOrb（API 24~28 由实现方处理权限申请）。 */
    suspend fun saveScreenshot(image: ImageData, cacheKey: String?): SaveResult

    fun deleteCached(cacheKey: String?)

    fun clearUnsavedCache()

    fun hasStoragePermission(): Boolean
}
