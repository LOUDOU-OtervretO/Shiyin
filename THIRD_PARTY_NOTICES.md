# 第三方组件与许可声明

本项目（拾音 / BiliAudio）以 MIT 协议开源，同时依赖下列第三方组件。
各组件的著作权归其作者所有，使用需遵守各自的许可条款。

## 运行时依赖

| 组件 | 版本 | 许可 | 说明 |
| --- | --- | --- | --- |
| AndroidX AppCompat | 1.7.0 | Apache-2.0 | 兼容层与 Activity 基础 |
| AndroidX Core | 1.15.0 | Apache-2.0 | 基础工具类 |
| AndroidX RecyclerView | 1.3.2 | Apache-2.0 | 列表 |
| AndroidX ConstraintLayout | 2.2.0 | Apache-2.0 | 布局 |
| AndroidX DocumentFile | 1.0.1 | Apache-2.0 | 自定义保存目录（SAF） |
| Material Components for Android | 1.12.0 | Apache-2.0 | Material3 主题与控件 |
| AndroidX Media3（ExoPlayer / Common / DataSource） | 1.5.1 | Apache-2.0 | 音频播放 |
| OkHttp | 4.12.0 | Apache-2.0 | HTTP 客户端 |
| Glide | 4.16.0 | BSD-3-Clause + Apache-2.0 + MIT（混合） | 图片加载 |
| FFmpegKit（`dev.ffmpegkit-maintained:ffmpeg-kit-audio`） | 8.1.9 | **LGPL-3.0** | 音频转码，内含 FFmpeg 与 libmp3lame / FLAC |

## 关于 FFmpegKit（LGPL-3.0）的合规说明

`ffmpeg-kit-audio` 以 LGPL-3.0 发布，本项目按 LGPL 的要求做了以下处理：

1. 该库以**独立的动态库（.so）**形式打包，未与项目自有代码静态链接或修改；
2. 使用者可以自行替换 `app/build.gradle` 中该依赖的版本，或用自行编译的同名库替换 APK 内的 `.so` 文件，以行使 LGPL 赋予的“替换库”权利；
3. FFmpeg / FFmpegKit 的完整源码可从下列地址获取，与二进制对应的版本为 8.1.9：
   - FFmpegKit（社区维护分支）：<https://github.com/arthenica/ffmpeg-kit> 及其活跃 fork <https://github.com/ffmpegkit-maintained>
   - FFmpeg：<https://ffmpeg.org/download.html>
4. LGPL-3.0 全文：<https://www.gnu.org/licenses/lgpl-3.0.txt>
5. 本项目**未修改** FFmpeg / FFmpegKit 源码；仅通过其公开 Java API 调用命令行式转码。

如果重新分发本项目的 APK，请一并保留本文件与 LGPL 全文，并提供上述源码获取方式。

## 液态玻璃折射参考实现

- 底部导航的液态玻璃折射着色器（AGSL 圆角矩形透镜折射、七波段色散透镜折射、法线方向高光）与按压/拖动弹簧动效参数（`LiquidBottomTabs`、`DampedDragAnimation`）参考并移植自开源项目 [AndroidLiquidGlass](https://github.com/Kyant0/AndroidLiquidGlass)（Copyright Kyant0，Apache License 2.0，<https://www.apache.org/licenses/LICENSE-2.0>）并做本地 Java 适配；许可全文见 Apache-2.0 官方链接。

## 字体与图标

- 界面图标为项目内自绘的 Vector Drawable 与位图启动图标，无第三方图标库依赖。
- 界面中文使用系统默认字体（思源黑体 / Noto Sans CJK，随 Android 系统分发）。

## 数据来源

本应用通过 B 站公开 Web 接口获取搜索结果与播放地址，不包含、也不分发任何音视频内容。
所有音视频内容的权利归原权利人所有。