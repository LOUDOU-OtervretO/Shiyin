# 阿布音乐库 · Abu Music

> 原名「拾音 · BiliAudio」—— 从 B 站视频里，把声音留下来。

一个不跳转任何外部 App 的 Android 音频工具：在应用内搜索 B 站视频 → 像音乐软件一样逐行展示封面与标题 → 点开即听 → 需要时把音频存成 **M4A / MP3 320K / FLAC / WAV**。

- 语言：Java + Android Views（不依赖 Kotlin / Compose）
- 播放器：AndroidX Media3 ExoPlayer
- 转码：内置 FFmpegKit（`ffmpeg-kit-audio`，含 libmp3lame / FLAC / PCM 编码器），全程在 App 内完成
- 版本：1.0.7（versionCode 8），minSdk 26 / targetSdk 35
- 开源作者：LOUDOU-OtervretO
- 许可：MIT（第三方组件见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)）

> 仓库地址沿用 `LOUDOU-OtervretO/Shiyin`，包名仍为 `com.shiyin.audio`；应用显示名自 1.0.4 起为「阿布音乐库」。

---

## 功能

| 模块 | 说明 |
| --- | --- |
| 搜索 | 调用 B 站公开 Web 搜索接口，只保留疑似歌曲（过滤实况 / 解说 / 教学 / 合集等），歌曲不足时自动联想「主题曲 / 歌曲」补搜，翻页去重，自动记录本地搜索历史 |
| 列表 | 封面 + 标题 + 作者 + 时长 + 播放量，正在播放的曲目高亮并显示均衡器动效，多 P / 合集显示分页标记 |
| 播放 | 直接取 DASH 音频流（AAC / FLAC），192K / 132K / 64K 自适应最高可用；支持顺序播放 / 单曲循环 |
| 播放页 | 封面 / 唱片两种样式（黑胶唱片随播放旋转、暂停即停），横竖屏自适应，可选自动 / 默认横屏 / 默认竖屏 |
| 下载 | ① M4A 直取（无损重封装，带标准时长与标签）② MP3 320K ③ FLAC ④ WAV (PCM 16bit)（后三者由 FFmpeg 转码） |
| 本地库 | 下载完成的曲目可离线播放、分享、删除；文件同步到系统音乐库 `Music/AbuMusic` |
| 设置 | 主题（跟随系统 / 浅色 / 深色）、显示语言（简体中文 / 繁體中文 / English）、后台播放开关、播放器界面（方向 / 样式 / 模式）、文件保存位置、更新日志、检测更新、开源作者入口 |
| 更新 | 通过 GitHub Releases 检查新版本，一键跳到下载页 |

**音源策略**：优先直接提取 B 站独立音频流；若该视频没有独立音轨，才回退为下载视频流并用内置 FFmpeg 提取音频——不会跳转格式工厂之类的外部转换工具。

## 界面

1.0.1 起整套界面改为参考 iOS 设计语言的**液态玻璃（Liquid Glass）**：半透明磨砂面板、1dp 高光描边、顶部反光渐变，底层是随主题变化的三色极光背景。浅色 / 深色两套配色由 `values/` 与 `values-night/` 提供，运行时可切换。

1.0.4 起底部导航固定为「宽 260dp、居中悬浮」的胶囊，单格按钮固定 1.5 : 1 宽高比，平板上不再随屏幕宽度拉伸；播放页横屏采用左右分栏（左唱片 / 封面，右信息与控件）。应用图标为白底五线谱徽章 Q 版角色图标。

1.0.6 起底部导航改为**纯 Canvas 绘制的液态玻璃胶囊**：取消实时着色器与背景采样，胶囊底色为 10% 透视的乳白玻璃（顶部柔和高光、纤细亮边、轻阴影），外观参考 iOS 26 / 酷安；选中滑块待机只保留纤细边框，长按或滑动时弹性放大并略微溢出导航栏，松手回弹吸附（1.0.7 收窄放大范围并降低回弹，`SCALE_GROW 0.18`、放大峰值上限 `1.10`）。播放页返回键固定在左上角，横屏下载 / 分享按钮收为下一首右侧的圆形渐变按钮。

## 构建

```bash
# 需要 JDK 17、Android SDK（platform 35 / build-tools 35.0.0）
# 工程路径包含中文时，gradle.properties 里的 android.overridePathCheck=true 必须保留
./gradlew :app:assembleDebug
```

首次克隆后：

1. 复制 `local.properties.example` 为 `local.properties`，把 `sdk.dir` 指向本机 SDK；
2. 想打正式包，再把签名信息填进同一个文件（见下），否则 `assembleRelease` 产出的是未签名包；
3. 用 Android Studio 打开工程，或命令行执行上面的 Gradle 命令。

### 签名（不要提交到仓库）

`app/build.gradle` 只从 `local.properties` 读取签名信息：

```properties
sdk.dir=/path/to/Android/Sdk
shiyin.storeFile=keystore/shiyin-release.jks
shiyin.storePassword=******
shiyin.keyAlias=shiyin
shiyin.keyPassword=******
```

`keystore/`、`local.properties`、`*.jks` 都在 `.gitignore` 里。缺任意一项时，release 构建会自动跳过签名而不是报错，方便别人 clone 后直接编译。

## 目录结构

```
app/src/main/java/com/shiyin/audio/
├── MainActivity.java          搜索 / 下载 / 设置三个页面的宿主
├── PlayerActivity.java        播放页（封面虚化背景 + 液态玻璃控件 + 黑胶唱片动画）
├── net/BiliApi.java           B 站公开接口封装（搜索 / 详情 / playurl）
├── net/UpdateChecker.java     GitHub Releases 更新检查
├── player/PlaybackController  ExoPlayer 播放队列与状态（含顺序 / 单曲循环）
├── download/DownloadService   前台服务：拉流、转码、写入媒体库
├── data/                      Track / DownloadItem / DownloadStore / Changelog
├── ui/                        Adapter、LiquidNavView、VinylDiscView、弹窗
└── util/                      Formats / Settings / L10n / ShareUtils
app/src/main/assets/i18n/      运行时语言词典（en.tsv / zh_tw.tsv）
```

## 免责声明

- 本项目**与哔哩哔哩（bilibili）官方无任何关联**，未获得其授权或背书。
- 只解析 B 站**公开接口**返回的播放地址，不登录、不破解、不绕过任何付费或加密机制；不内置任何会员内容。
- 请**仅用于个人学习与有权保存的内容备份**：自己上传的作品、CC / 可转载授权的内容、已获授权的内容、公共领域内容。
- 请勿将下载内容二次上传、分发、售卖或用于任何商业用途。因使用不当产生的版权纠纷由使用者自行承担。
- 本项目不提供、也不承诺任何“无损下载会员歌曲”“批量扒全站”之类的能力。

## 许可

代码以 [MIT](LICENSE) 协议开源。第三方组件许可见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。