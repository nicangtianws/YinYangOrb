# 00 bootstrap — 工程骨架任务清单

依据：详细设计 §1（分层与硬规则）、§3.3（依赖检查）；需求 §2（环境与约束）
前置：无
完成判定：本文件全部勾选 + `./gradlew assembleDebug` 与 `testDebugUnitTest` 均通过

> 说明：本文件不属于九个业务模块，只承载「没有模块归属」的工程级任务。若不需要，可整份删除，其余模块文件不受影响。
> 约定：每个任务 = 一次 git 提交；勾选前必须先跑通该任务的「验证」项。

## T1 工程与包结构

- [x] 建单 app 模块工程：Kotlin + Compose；minSdk 24、targetSdk 36、JDK 21
- [x] 建包目录：`core.orb` / `core.capture` / `core.shot` / `core.settings` / `core.session` / `platform.overlay` / `platform.syscap` / `platform.storage` / `platform.port` / `ui` / `app`
- [x] 配置 ABI 过滤：arm64-v8a、x86_64，两套产物命名可区分
- [x] 验证：`./gradlew assembleDebug` 产出两个 apk，`unzip -l` 可见对应 lib 目录

## T2 静态检查（R1/R2/R3）

- [x] 加 Gradle 任务：扫描 `core/**` 出现 `import android` 或 `import androidx` 即失败
- [x] 加 Gradle 任务：扫描 `platform/**` 出现业务常量 12 / 500 / 3000 / 5 / 100 即失败
- [x] 加 Gradle 任务：扫描 `ui/**` 出现 `platform.` import 即失败
- [x] 验证：故意在 `core` 里加一行 `import android.graphics.Rect`，`./gradlew check` 必须红

## T3 依赖注入与主题

- [x] 接入 Hilt：`@HiltAndroidApp` 应用类、`@AndroidEntryPoint` 入口 Activity
- [x] 定义 `Theme.YinYangOrb`（MD3），支持深浅色
- [x] 验证：空壳主页能启动、切系统深色后背景跟随

## T4 测试基座

- [x] 接入 JUnit4 + MockK（`test`）、Robolectric（按需）、Compose UI Test
- [x] 建一个能跑通的空测试，确认 `testDebugUnitTest` 可执行
- [x] 验证：`./gradlew testDebugUnitTest` 绿；再故意让断言失败一次，确认会红

## T5 图元落地

- [x] 把 `doc/icon/res` 合并进 `app/src/main/res`（mipmap-anydpi-v26、drawable-*、mipmap-*、values）
- [x] Manifest 引用 `@mipmap/ic_launcher` 与 `@mipmap/ic_launcher_round`
- [x] 把 `doc/img` 的素材放进 `res/drawable-nodpi`（立绘与图标）
- [x] 验证：安装后启动器显示阴阳玉图标；圆形遮罩下不被裁切
