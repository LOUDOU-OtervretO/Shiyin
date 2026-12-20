# 阿布音乐库 v1.0.7 · 歌曲筛选 + 联想搜索

> 直接下 `AbuMusic-1.0.7.apk`（arm64-v8a / x86_64，Android 8.0+），可直接覆盖 1.0.6 安装。

## 歌曲筛选

- 在 `BiliApi` 搜索结果解析后新增 `MusicFilter` 规则，结合 B 站分区（`typename`）、标题、标签、时长判断是否为歌曲
- 强音乐分区（音乐综合 / 翻唱 / 演奏 / 电台 / MV / VOCALOID 等）优先保留；`MAD·AMV`、动画综合等中性分区需有足够音乐标记（如 `Hi-Res`、`无损`、`OST`、`完整版`、`主题曲`）
- 硬过滤教学 / 简谱 / 谱子 / 攻略 / 实况 / 解说 / 排行榜 / 混剪 / 歌单 / 合集 / 整小时视频，以及短于 15 秒或长于 15 分钟的视频
- 实测「进击的巨人 主题曲」前 30 条中保留 19 首，其中包括 `【4K·HiRes】Call of Silence (原版. 进击的巨人OST)`；简谱教学、OP&ED 合集、神剪辑等被过滤

## 联想搜索

- 第 1 页筛出的歌曲少于 7 首且关键词本身没有「主题曲 / 歌曲 / OST / 音乐」等后缀时，串行补搜：
  1. `关键词 + " 主题曲"`
  2. 若仍不足 12 首，再补搜 `关键词 + " 歌曲"`
- 按 BV 号去重合并；补搜间隔 350ms，最多 2 次；扩展请求失败或 412 限流时静默保留主结果
- 副标题显示「已筛出 N 首歌曲 · 已联想「主题曲 / 歌曲」」；后续翻页只请求原关键词并继续去重
- 对「进击的巨人」：主结果筛出少量歌曲后触发「进击的巨人 主题曲」，匹配到《Call of Silence》，再补搜「进击的巨人 歌曲」补充其余主题曲

## 底部导航反馈

- 朋友反馈滑块放大范围过大、回弹过强：`SCALE_GROW 0.42 → 0.18`，`SCALE_DAMPING 15.5 → 21`，`SCALE_STIFFNESS 300 → 320`，slider 放大峰值 clamp `1.25 → 1.10`，位置回弹阻尼 `30 → 34`
- 稳定放大从约 1.42 倍降到约 1.18 倍，溢出导航栏由约 8–10dp 收窄到约 4dp

## 抖音来源评估（本版未接入）

- `https://www.douyin.com/search/...` 返回 JS 混淆页；Web 搜索 API 未登录返回 `status_code 2483, "请先登录，再继续搜索吧"`
- 官方开放平台音乐榜接口 `https://open.douyin.com/data/extern/billboard/music/hot/` 需要 `data.external.billboard_music` 权限与 access_token，无凭据时返回 `access_token无效`
- 为避免内置不可用 / 不稳定的爬取逻辑，1.0.7 不提供抖音搜索入口；后续若取得开放平台资质，可接入官方热歌榜作为「抖音热歌」来源

## 验证

- `MusicFilter` 已在桌面 JVM 上用真实 B 站返回样本测试：`进击的巨人` 主搜索 30 条筛出 3 首并触发联想；`进击的巨人 主题曲` 30 条筛出 19 首、`进击的巨人 歌曲` 30 条筛出 12 首，合并后《Call of Silence》位于第 5 条
- 本地 `gradle :app:assembleRelease --no-daemon` 构建成功，使用原发布密钥 `keystore/shiyin-release.jks` 正式签名；`apksigner verify --print-certs` 校验签名证书 SHA-256 与 1.0.6 一致（`bb306abcb9db4ce0af3ff20caaf088d41ee244a39ad8df102a81df9e1fa30abe`），可直接覆盖升级
- 包信息：`com.shiyin.audio`，versionName `1.0.7`，versionCode `8`，54,905,788 字节
- SHA-256：`4BEF916CBFF3C30616FF1A35D88C574F541D4DB1E1F9448A9A37346C9E2A9710`
