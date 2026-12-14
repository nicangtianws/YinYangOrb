package top.himenosena.yinyangorb.app

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import top.himenosena.yinyangorb.platform.storage.DataStoreSettingsRepository
import top.himenosena.yinyangorb.platform.storage.PlatformStoragePort

/** 应用级单例容器（单进程）：设置仓库、存储端口与服务连接状态。 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    val settingsRepository = DataStoreSettingsRepository(appContext)
    val storagePort = PlatformStoragePort(appContext)
    val serviceConnected = MutableStateFlow(false)
}
