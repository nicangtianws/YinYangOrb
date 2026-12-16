# 任务总进度

勾选粒度：本文件只到**模块**；模块内的子任务在各 `doc/tasks/<module>.md` 里勾选。
更新方式：某模块内全部任务勾完后，回来勾选对应模块，并在 `git` 提交信息里引用模块编号。

## 模块完成情况

- [x] 00 bootstrap — 工程骨架与构建（5 任务）｜无前置 → `00-bootstrap.md`
- [x] MD-4 core-settings — 设置模型（6 任务）｜前置：bootstrap → `core-settings.md`
- [x] MD-1 core-orb — 球交互与手势（8 任务；另有「触控热区」调整方案已写入文档，代码按要求暂未改）｜前置：core-settings → `core-orb.md`
- [x] MD-2 core-capture — 取词与文本规整（7 任务）｜前置：无 → `core-capture.md`
- [x] MD-3 core-shot — 截图与识别（6 任务）｜前置：core-settings → `core-shot.md`
- [x] MD-5 core-session — 会话编排（8 任务）｜前置：orb / capture / shot → `core-session.md`
- [x] MD-6 platform-overlay — 覆盖层与窗口（6 任务）｜前置：orb 几何、ui 渲染入口 → `platform-overlay.md`
- [ ] MD-7 platform-syscap — 系统能力适配（4/7 任务，PARTIAL）｜前置：session 端口定义 → `platform-syscap.md`
- [x] MD-8 platform-storage — 相册保存（6 任务）｜前置：core-settings 契约 → `platform-storage.md`
- [x] MD-9 ui — 界面（7 任务）｜前置：bootstrap 主题、settings 快照 → `ui.md`

任务总数：66
已完成：63（MD-7 余 T2 部分取样 / T4 MediaProjection / T7 投屏计时，因无 API 24~29 设备与受保护页面样例登记为 PARTIAL/BLOCKED）

## 里程碑

- [x] M1 骨架与球：bootstrap + core-settings + core-orb（T1~T7）+ overlay（T1~T4）+ ui（T1~T2）
- [x] M2 手势与冲突：core-orb（T5~T6）+ overlay（T4~T5）+ syscap（T6）
- [x] M3 取词：core-capture + core-session（T1~T4）+ syscap（T1~T2）+ ui（T4~T5）<!-- 受保护页面样例未实测，其余真机/模拟器通过 -->
- [ ] M4 截图与识别：core-shot + core-session（T5）+ syscap（T3~T4、T7）+ storage（T1~T4）<!-- API 30+ 截图/OCR/保存已实测；API 24~29 MediaProjection 分支无设备未覆盖 -->
- [ ] M5 设置与验收：ui（T3、T6~T7）+ storage（T5~T6）+ 全部 NFR 验收 <!-- 功能与设置持久化通过；NFR-1 仅单次 PSS 采样，NFR-2/3/5 未做全量量化验收 -->

## 推荐执行顺序

1. `00-bootstrap`（必须先做，否则其余模块无处落代码）
2. `core-settings`（所有核心模块的快照来源）
3. `core-orb` 与 `core-capture` 并行（互不依赖）
4. `core-shot`（只依赖 settings）
5. `core-session`（把前四个串起来，此时可用 fake 跑通完整链路）
6. `platform-overlay` + `ui`（主页与球先可视）
7. `platform-syscap` + `platform-storage`（接真实系统能力）
8. `ui` 剩余（取词框、设置页、适配）

## 进度统计

| 模块 | 任务数 | 已完成 | 状态 |
| --- | --- | --- | --- |
| 00 bootstrap | 5 | 5 | PASS |
| MD-4 core-settings | 6 | 6 | PASS |
| MD-1 core-orb | 8 | 8 | PASS |
| MD-2 core-capture | 7 | 7 | PASS |
| MD-3 core-shot | 6 | 6 | PASS |
| MD-5 core-session | 8 | 8 | PASS |
| MD-6 platform-overlay | 6 | 6 | PASS |
| MD-7 platform-syscap | 7 | 4 | PARTIAL（T2 部分取样、T4/T7 无 API 24~29 设备） |
| MD-8 platform-storage | 6 | 6 | PASS |
| MD-9 ui | 7 | 7 | PASS |
| 合计 | 66 | 63 | 10 模块中 9 PASS / 1 PARTIAL |

## 收口记录

- 全量命令：`./gradlew clean :app:assembleDebug :app:testDebugUnitTest :app:check` → BUILD SUCCESSFUL
- 单测：97 个用例全部通过（A 档 63、B 档 33、MockK 冒烟 1）
- 静态检查：`checkCoreNoAndroid` / `checkPlatformNoThresholds` / `checkUiNoPlatform` 全绿，并已做“故意写坏 → 变红 → 撤回”验证
- 设备验证：模拟器 API 36（1280×2856，x86_64）与真机 Pixel 9 Pro API 36（960×2142，arm64-v8a）均完成安装、主页、授权、悬浮球、取词、截图 OCR、保存、手势验证；详见 `doc/report/`
