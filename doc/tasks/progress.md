# 任务总进度

勾选粒度：本文件只到**模块**；模块内的子任务在各 `doc/tasks/<module>.md` 里勾选。
更新方式：某模块内全部任务勾完后，回来勾选对应模块，并在 `git` 提交信息里引用模块编号。

## 模块完成情况

- [ ] 00 bootstrap — 工程骨架与构建（5 任务）｜无前置 → `00-bootstrap.md`
- [ ] MD-4 core-settings — 设置模型（6 任务）｜前置：bootstrap → `core-settings.md`
- [ ] MD-1 core-orb — 球交互与手势（8 任务）｜前置：core-settings → `core-orb.md`
- [ ] MD-2 core-capture — 取词与文本规整（7 任务）｜前置：无 → `core-capture.md`
- [ ] MD-3 core-shot — 截图与识别（6 任务）｜前置：core-settings → `core-shot.md`
- [ ] MD-5 core-session — 会话编排（8 任务）｜前置：orb / capture / shot → `core-session.md`
- [ ] MD-6 platform-overlay — 覆盖层与窗口（6 任务）｜前置：orb 几何、ui 渲染入口 → `platform-overlay.md`
- [ ] MD-7 platform-syscap — 系统能力适配（7 任务）｜前置：session 端口定义 → `platform-syscap.md`
- [ ] MD-8 platform-storage — 相册保存（6 任务）｜前置：core-settings 契约 → `platform-storage.md`
- [ ] MD-9 ui — 界面（7 任务）｜前置：bootstrap 主题、settings 快照 → `ui.md`

任务总数：66

## 里程碑

- [ ] M1 骨架与球：bootstrap + core-settings + core-orb（T1~T7）+ overlay（T1~T4）+ ui（T1~T2）
- [ ] M2 手势与冲突：core-orb（T5~T6）+ overlay（T4~T5）+ syscap（T6）
- [ ] M3 取词：core-capture + core-session（T1~T4）+ syscap（T1~T2）+ ui（T4~T5）
- [ ] M4 截图与识别：core-shot + core-session（T5）+ syscap（T3~T4、T7）+ storage（T1~T4）
- [ ] M5 设置与验收：ui（T3、T6~T7）+ storage（T5~T6）+ 全部 NFR 验收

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
| 00 bootstrap | 5 | 0 | 未开始 |
| MD-4 core-settings | 6 | 0 | 未开始 |
| MD-1 core-orb | 8 | 0 | 未开始 |
| MD-2 core-capture | 7 | 0 | 未开始 |
| MD-3 core-shot | 6 | 0 | 未开始 |
| MD-5 core-session | 8 | 0 | 未开始 |
| MD-6 platform-overlay | 6 | 0 | 未开始 |
| MD-7 platform-syscap | 7 | 0 | 未开始 |
| MD-8 platform-storage | 6 | 0 | 未开始 |
| MD-9 ui | 7 | 0 | 未开始 |
| 合计 | 66 | 0 | — |
