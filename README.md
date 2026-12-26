# 阿布音乐库 · Abu Music

> 原名「拾音 · BiliAudio」—— 从 B 站视频里，把声音留下来。
> 最新正式版下载：[GitHub Releases](https://github.com/LOUDOU-OtervretO/Shiyin/releases/latest)（Android 8.0+，正式签名可直接覆盖安装旧正式版）

一个不跳转任何外部 App 的 Android 音频工具：在应用内搜索 B 站视频 → 像音乐软件一样逐行展示封面与标题 → 点开即听 → 需要时把音频存成 **M4A / MP3 320K / FLAC / WAV**。

- 语言：Java + Android Views（不依赖 Kotlin / Compose）
- 播放器：AndroidX Media3 ExoPlayer
- 转码：内置 FFmpegKit（`ffmpeg-kit-audio`，含 libmp3lame / FLAC / PCM 编码器），全程在 App 内完成
- 版本：1.1.1（versionCode 12），minSdk 26 / targetSdk 35
- 开源作者：LOUDOU-OtervretO
- 许可：MIT（第三方组件见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)）

> 仓库地址沿用 `LOUDOU-OtervretO/Shiyin`，包名仍为 `com.shiyin.audio`；应用显示名自 1.0.4 起为「阿布音乐库」。

---

## 功能

| 模块 | 说明 |
| --- | --- |
| 推荐 | 默认首页：每日好歌 Hero 卡（播放全部 / 换一批）+ B 站音乐区热榜 + 华语流行 / 动漫 OST / 纯音乐 / 粤语经典 / 英文流行 / 古风 / 说唱 / 摇滚频道；支持上滑加载更多，推荐列表使用更严格的歌曲过滤 |
| 单曲 | 搜索与发现：未搜索时展示热门单曲、热门词与本地搜索历史；调用 B 站公开 Web 搜索接口，只保留疑似歌曲（过滤实况 / 解说 / 教学 / 合集 / 预告 / 整活 / 器材演示等），歌曲不足时自动联想「主题曲 / 歌曲」补搜，翻页去重，自动记录本地搜索历史 |
| 合集 | 22 个精选合集：8 位知名歌手（周杰伦、林俊杰、陈奕迅、邓紫棋、薛之谦、五月天、周深、Taylor Swift）、10 类分类歌单、4 个 B 站连播合集（单个视频连播几十首歌）；点开合集即可连续播放并加载更多；搜索后将底部导航切到「合集」会显示该关键词的合集结果 |
| 搜索 | 推荐 / 单曲 / 合集三个页面右上角都有搜索图标，点击后搜索栏平滑展开；在推荐或合集搜索统一跳到单曲页展示歌曲结果，切到底部「合集」即可查看同一关键词的合集结果，无需重新搜索；搜索时底部导航保持固定显示 |
| 列表 | 封面 + 标题 + 作者 + 时长 + 播放量，正在播放的曲目高亮并显示均衡器动效，多 P / 合集显示分页标记 |
| 播放 | 直接取 DASH 音频流（AAC / FLAC），192K / 132K / 64K 自适应最高可用；支持顺序播放 / 单曲循环 |
| 播放页 | 封面 / 唱片两种样式（黑胶唱片随播放旋转、暂停即停），横竖屏自适应，可选自动 / 默认横屏 / 默认竖屏；新增「跳转B站」胶囊按钮，与播放模式切换键同尺寸，点击直接打开原 B 站视频 |
| 下载 | ① M4A 直取（无损重封装，带标准时长与标签）② MP3 320K ③ FLAC ④ WAV (PCM 16bit)（后三者由 FFmpeg 转码）；下载页顶部内置「粘贴 B 站链接下载」输入框，直接粘贴完整链接 / b23.tv 短链 / 分享文案 / BV 号 / av 号即可提取音频，无需打开二级弹窗 |
| 本地库 | 下载完成的曲目可离线播放、分享、删除；文件同步到系统音乐库 `Music/AbuMusic` |
| 设置 | 主题（跟随系统 / 浅色 / 深色）、显示语言（简体中文 / 繁體中文 / English）、后台播放开关、播放器界面（方向 / 样式 / 模式）、文件保存位置、更新日志、检测更新、开源作者入口 |
| 更新 | 通过 GitHub Releases 检查新版本，一键跳到下载页 |

**音源策略**：优先直接提取 B 站独立音频流；若该视频没有独立音轨，才回退为下载视频流并用内置 FFmpeg 提取音频——不会跳转格式工厂之类的外部转换工具。

## 界面

1.0.1 起整套界面改为参考 iOS 设计语言的**液态玻璃（Liquid Glass）**：半透明磨砂面板、1dp 高光描边、顶部反光渐变，底层是随主题变化的三色极光背景。浅色 / 深色两套配色由 `values/` 与 `values-night/` 提供，运行时可切换。

1.0.4 起底部导航固定为「宽 260dp、居中悬浮」的胶囊，单格按钮固定 1.5 : 1 宽高比，平板上不再随屏幕宽度拉伸；播放页横屏采用左右分栏（左唱片 / 封面，右信息与控件）。应用图标为白底五线谱徽章 Q 版角色图标。

1.0.6 起底部导航改为**纯 Canvas 绘制的液态玻璃胶囊**：取消实时着色器与背景采样，胶囊底色为 10% 透视的乳白玻璃（顶部柔和高光、纤细亮边、轻阴影），外观参考 iOS 26 液态玻璃风格；选中滑块待机只保留纤细边框，长按或滑动时弹性放大并略微溢出导航栏，松手回弹吸附（1.0.7 收窄放大范围并降低回弹，`SCALE_GROW 0.18`、放大峰值上限 `1.10`）。播放页返回键固定在左上角，横屏下载 / 分享按钮收为下一首右侧的圆形渐变按钮。

1.0.8 起底部导航为「推荐 / 单曲 / 合集 / 下载 / 设置」五项，默认进入推荐页；推荐、单曲、合集右上角各有一个可展开的搜索栏，搜索后可切到底部「单曲 / 合集」分别查看歌曲与合集结果，搜索时导航保持固定显示。调试版（`com.shiyin.audio.debug`）应用名为「阿布音乐库·测试」，与正式版可并存且不会同名。

1.0.9 在下载页顶部加入内联的 B 站链接输入卡片（输入框 + 粘贴 + 提取音频，进度与错误原地显示）；播放页新增「跳转B站」按钮；并细化了搜索栏、底部导航切页、合集详情、迷你播放器与播放页控件的过渡动画。

1.1.0 优化了底部导航液态玻璃的折射显示效果与深浅色观感，五个标签图标文字固定原位、中英文标签不溢出；放大了下载页「粘贴 B 站链接下载」的输入区域与按钮；液态玻璃底栏全面采用 GPU 渲染，静止时自动停帧。

1.1.1 修复推荐页分类标签点击后可能停在屏幕边缘被裁断的问题，选中标签原位平滑高亮并自动滚到完整可见位置；推荐、单曲、合集右上角的圆形搜索按钮改为在原位向左展开成圆矩形搜索框，不再向下推挤页面内容，标题柔和淡出、图标顺滑过渡，点右侧关闭键或返回键即可收回圆钮；搜索提交后自动收起键盘，底部切换「单曲 / 合集」沿用同一关键词无需重搜；底部导航切换页面与标签触控反馈动画同步细化。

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
├── MainActivity.java          推荐 / 单曲 / 合集 / 下载 / 设置五个页面的宿主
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