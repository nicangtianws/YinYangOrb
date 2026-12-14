# 手动测试清单（C 档 / 真机与模拟器）

记录时间：2026-12-14
设备：
- 模拟器：`emulator-5554`，Android 16（API 36），x86_64，1280×2856，density 3.0
- 真机：Pixel 9 Pro（`4A141FDAP0009G`），Android 16（API 36），arm64-v8a，960×2142，density 2.25

> 说明：两台设备均为 API 36，**没有 API 24~29 设备**，因此所有 MediaProjection（API 24~29）分支一律标“未覆盖”，不推断通过。

| 编号 | 测试项 | 结果 | 证据/操作摘要 |
| --- | --- | --- | --- |
| C1 | 无障碍服务连接、断开、重连 | 通过 | 模拟器 `settings put secure enabled_accessibility_services` 反复开关 10 次：关闭后自有 SYSTEM_ALERT_WINDOW 窗口数 0，开启后 800ms 内恢复 4 个（1 球层 + 3 隐藏层），无双球/残窗；真机开启后 `dumpsys accessibility` 可见 `Enabled services` |
| C2 | 球显示与设置即时生效 | 通过 | 模拟器设置页拖动尺寸 100%→200%，球窗口 Width 150px→300px（含透明内边距窗口 270→420px）；比例 100%→40% 后窗口 x 1100，球可见宽度 120px=40dp |
| C3 | 半隐藏点击呼出 / 失焦回落 | 通过 | 模拟器 40% 半隐藏点击后窗口 x 1100→920（完整球径），3s 无触摸自动回落；呼出后点击球外立即回落；重复失焦幂等（单测 + 设备） |
| C4 | 快捷手势五向 | 通过 | 模拟器/真机：上滑 >100dp 打开本应用（Pixel 实测 topResumedActivity 切到 `.app.MainActivity`）；向左内侧 ≥100dp 回桌面（Pixel/模拟器实测到 Launcher）；向左 <100dp 系统返回（模拟器设置页→主页）；下滑 >100dp 最近任务（模拟器截图 Recents）；向外扇区无操作（单测） |
| C5 | 右侧缘手势排除 | 通过 | 真机在设置页内、从右缘球中心左滑 ≥100dp：执行回桌面而非系统返回；`adb shell dumpsys window` 中 `mSystemGestureExclusion=SkRegion((802,987,960,1154)...)`，其中 `(802,987,960,1154)` 与球可见区域+死区+内延计算值一致 |
| C6 | 无障碍取词、准星与红框 | 通过 | 模拟器/真机立即拖动满 500ms 自动升级取词，瞄准层显示 10dp 准星（球心偏移 20dp）与红色目标框（截图证据）；松手取词框显示 `Clock`/`时钟`；目标为本应用包名节点时被剔除（单测 + 运行时） |
| C7 | 无障碍截图（API 30+）无弹窗 | 通过 | 模拟器连续 5 次“长按拖动→停住 2s→框选→松手”截图 OCR 流程全部完成、无系统弹窗、无崩溃、缓存清理为 0；真机 Pixel 框选 OCR 成功显示截图预览与识别文本；框选起点为进入时定位准星点，移动时准星随球移动并作为矩形当前角，宽或高小于 10dp 不截取（单测 + 模拟器/真机） |
| C8 | 取词框复制/关闭/框外关闭 | 通过 | 模拟器/真机取词框显示文本与“复制”；点击框外 scrim 关闭（模拟器最终 APK 截图验证）；关闭按钮/前台切换/再次拖动球由单测覆盖；真机结果框为 MD3 深色面板 |
| C9 | 截图保存（API 29+，零存储权限） | 通过 | 模拟器保存 `yinyangorb_20261214_151252.png`；真机保存 5 次连续得到 5 个不同文件：`..._233028.png`、`..._233029.png`、`..._233029_2.png`、`..._233030.png`、`..._233030_2.png`，均位于 `/sdcard/Pictures/YinYangOrb`，MediaStore `relative_path=Pictures/YinYangOrb/`；保存后私有 `cache/screenshots` 为空 |
| C10 | 权限状态、授权入口、受限设置 | 通过 | 模拟器关闭无障碍/上层显示后主页显示“未授权”，点击“去授权/去开启”分别跳到系统上层显示设置页与无障碍设置页（topResumedActivity 为 `com.android.settings/...`）；`adb install -i com.google.android.packageinstaller` 模拟未知来源安装后主页显示“受限”及“先在应用信息里允许受限制的设置”提示；真机与模拟器 adb shell 安装显示普通未授权（不误报受限） |
| C11 | 设置持久化 | 通过 | 模拟器改为 200% 后 `am force-stop` 杀进程重启，重新进入设置页仍显示 `200%（100 dp）` |
| C12 | 主页深浅色 / 图标 | 通过 | 模拟器浅色主页、真机深色主页与取词框均正常无残留浅色块；启动器圆形遮罩下阴阳玉图标完整显示（模拟器/真机截图）；方形/squircle 遮罩使用素材包预览图与资源校验（`UiComponentsTest.t7`） |
| C13 | 重置：旋转 / 熄屏 / 来电 / 服务断开 | 部分（单测覆盖） | 会话层五类复位源与释放清单由 `CoreSessionTest.t6` 覆盖；设备上实测服务断开/重连与切换前台复位；未逐项手测熄屏、来电、旋转组合 |
| C14 | MediaProjection（API 24~29）授权通过/拒绝、前台服务、计时重启 | **未覆盖（无 24~29 设备）** | 实现存在（`ProjectionRequestActivity`、`ProjectionService`、`ProjectionCoordinator`），拒绝降级由 `CoreSessionTest.t7` 用 fake 验证；真机/模拟器均为 API 36，无法验证 API 29 实机表现 |
| C15 | Android 14+ 受保护页面取词 | **未覆盖（无受保护页面样例）** | 代码对 `rootInActiveWindow == null` / 异常返回空列表并置 protectedPage，会话显示空文本 + “该页面不支持取词”（单测覆盖提示逻辑）；未在银行/密码页面实测 |
| C16 | API 24~28 存储权限申请/拒绝 | **未覆盖（无 24~28 设备）** | `PlatformStoragePort` 分支与“拒绝返回 NoPermission、再次保存重新申请、授权后写入”由 Robolectric 注入权限 checker/requester 验证；未在旧系统弹真实系统权限框 |
| C17 | 日文 OCR 真机样本 | **未覆盖（无日文页面样本）** | 识别器选择（自动按假名、手动指定）由 `CoreShotTest` 与 `CoreSessionTest` 覆盖；ML Kit 日文模型未在真机样本上实测 |
| C18 | 内存/流畅度/稳定性量化 | 部分 | 真机常驻单次采样 `dumpsys meminfo`：TOTAL PSS 167752KB（<250MB）；未执行 5 分钟×10 次均值、OCR 峰值<500MB/30s 回落、120Hz FPS/Jank、连续 100 次混合操作与 NFR-5 覆盖率报表（项目未配置 JaCoCo） |
