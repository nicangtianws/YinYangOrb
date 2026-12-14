# 阴阳玉 自适应图标（adaptive icon）资源

由 `doc/img/yinyangorb.png`（500×500 RGBA）生成，MD3 风格的深色底 + 原图球体。

## 目录

```
res/
├── mipmap-anydpi-v26/
│   ├── ic_launcher.xml          # adaptive-icon：background + foreground + monochrome
│   └── ic_launcher_round.xml
├── values/
│   └── ic_launcher_background.xml   # 背景色 #1C1B1F
├── drawable-mdpi ~ xxxhdpi/
│   ├── ic_launcher_foreground.png   # 108dp 画布，内容直径 55%（≈59.4dp），落在 66dp 安全圆内
│   └── ic_launcher_monochrome.png   # Android 13+ 主题图标：球体轮廓并挖掉阴阳两点
└── mipmap-mdpi ~ xxxhdpi/
    ├── ic_launcher.png          # Android 7.x 旧版方形图标（背景 + 球 70%）
    └── ic_launcher_round.png    # 圆形，带 1px 抗锯齿边缘
```

## 用法

1. 把 `res/` 下所有目录合并拷贝进 `app/src/main/res/`（覆盖同名文件即可）；
2. `AndroidManifest.xml` 的 `<application>` 保持引用：

```xml
android:icon="@mipmap/ic_launcher"
android:roundIcon="@mipmap/ic_launcher_round"
```

3. 背景色要改直接改 `values/ic_launcher_background.xml`，不用重新出图。

## 参数

| 项 | 值 |
| --- | --- |
| 前景画布 | 108dp（mdpi 108px … xxxhdpi 432px） |
| 前景内容直径 | 55% × 108dp ≈ 59.4dp，占可见 72dp 视口的 82% |
| 背景色 | `#1C1B1F`（MD3 neutral，暖调近黑） |
| 单色层 | 球体 alpha 轮廓，内部两个圆点按红色连通域自动挖空 |
| 旧版图标内容 | 70% × 图标边长，方形无圆角、圆形版走 alpha 遮罩 |

## 重新生成

```bash
cd work && python3 gen_icon.py
```

只依赖标准库（zlib/struct/math），不需要 Pillow。替换 `work/img/yinyangorb.png` 后重跑即可，
素材会按 alpha 包围盒自动居中裁切。

## 预览

- `preview_adaptive.png`：模拟启动器圆形遮罩后的实际观感
- `preview_mono.png`：Android 13+ 主题图标（单色，系统会上色）
- `preview_square.png` / `preview_round.png`：旧版图标
