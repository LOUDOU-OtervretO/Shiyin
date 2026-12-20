package com.shiyin.audio.data;

import com.shiyin.audio.util.L10n;

import java.util.ArrayList;
import java.util.List;

/** In-app release notes. Keep newest first. */
public final class Changelog {

    public static final class Entry {
        public final String version;
        public final String date;
        public final String[] items;

        Entry(String version, String date, String[] items) {
            this.version = version;
            this.date = date;
            this.items = items;
        }
    }

    private static final List<Entry> ENTRIES = new ArrayList<>();

    static {
        ENTRIES.add(new Entry("1.0.7", "2026-12-20", new String[]{
                "新增：歌曲筛选 —— B 站搜索结果只保留疑似歌曲，自动过滤实况、攻略、解说、教学、简谱、混剪、排行榜与超长合集等非音乐视频",
                "新增：联想搜索 —— 筛出的歌曲偏少时，自动追加「关键词 + 主题曲」「关键词 + 歌曲」补搜并按 BV 号去重合并；搜索「进击的巨人」也能找到《Call of Silence》",
                "优化：搜索副标题显示已筛出的歌曲数量与自动联想词，加载更多时自动去重，无结果时提示已过滤非音乐视频",
                "优化：底部导航滑块长按 / 拖动时的放大范围收窄（稳定约 1.18 倍），回弹更克制，不再明显溢出导航栏",
                "说明：抖音搜索需要登录与请求签名，官方热歌榜接口需要开放平台权限，本版暂未接入抖音来源"
        }));
        ENTRIES.add(new Entry("1.0.6", "2026-12-19", new String[]{
                "优化：底部导航改为纯 Canvas 绘制的液态玻璃胶囊，去掉实时着色器与背景采样，胶囊底色为 10% 透视的乳白玻璃，不再出现错乱重影与折射",
                "优化：移除液体融合，长按或滑动时选中滑块都会弹性放大并溢出导航栏一圈，松手回弹吸附后恢复纤细边框待机",
                "优化：底部导航外观参考 iOS 26 / 酷安设计 —— 柔和顶部高光、纤细亮边、轻阴影与干净图标排版，深浅主题自适应"
        }));
        ENTRIES.add(new Entry("1.0.5", "2026-12-19", new String[]{
                "优化：底部导航改用实时着色器 Liquid Glass 玻璃，SDF 距离场与平滑并集实时计算轮廓、法线与高光",
                "新增：长按导航滑块以触摸点为中心弹性放大，拖动时跟随手指并在靠近胶囊边缘时与导航液体融合，松手回弹吸附后光场缓慢退场",
                "新增：玻璃根据法线实时折射背景并产生轻微红蓝色散，随设备姿态变化的虚拟光源驱动镜面高光；待机仅保留纤细浅边框",
                "修复：移除设置页底部导航上方的大块淡黑色渐隐遮罩，页面内容直接透过玻璃显示",
                "优化：播放页返回键移至屏幕左上角，适配横竖屏、挖孔与系统栏",
                "优化：横屏播放页的下载 / 分享按钮移至下一首右侧并改为圆形渐变按钮，竖屏保持底部大按钮"
        }));
        ENTRIES.add(new Entry("1.0.4", "2026-12-19", new String[]{
                "新增：软件更名为「阿布音乐库」，启用全新白底角色图标",
                "新增：支持在设置中切换显示语言（简体中文 / 繁體中文 / English），即时生效",
                "新增：设置「播放」分区 —— 后台播放开关，以及播放器界面（屏幕方向 / 封面样式 / 播放模式）",
                "新增：设置中标注开源作者 LOUDOU-OtervretO，并显示 GitHub 图标入口",
                "新增：播放页唱片样式 —— 黑胶唱片纹理，随播放状态旋转、暂停与继续",
                "新增：播放页支持横竖屏切换（自动 / 默认横屏 / 默认竖屏），横屏为左右分栏布局",
                "新增：播放模式支持顺序播放与单曲循环，可在设置或播放页胶囊按钮切换",
                "优化：底部导航固定宽度居中，单格按钮固定 1.5 : 1 宽高比，平板与宽屏下不再拉伸",
                "优化：默认下载目录更名为 Music/AbuMusic"
        }));
        ENTRIES.add(new Entry("1.0.3", "2026-12-19", new String[]{
                "优化：底部液态玻璃导航整体重绘 —— 加入细颗粒磨砂质感、左上角高光、外缘细描边与底部内阴影，浅色背景下轮廓更清晰",
                "优化：页面底部增加渐隐遮罩，滚动内容到导航前自然淡出，导航玻璃后方不再透出文字",
                "优化：按住拖动时滑块增加投影与镜片内阴影，立体感更强；选中标签文字改为更深的强调色，对比度更高"
        }));
        ENTRIES.add(new Entry("1.0.2", "2026-12-18", new String[]{
                "新增：首页不再默认搜索某位歌手，改为展示本地搜索历史（最多 20 条，长按单条可删除，可一键清空）",
                "新增：底部导航改为液态玻璃滑块，待机仅保留纤细边框，按住时光场成形、拖动带阻尼回弹、松手吸附后光场缓慢退场",
                "新增：更多导出格式 —— WAV (PCM 16bit 无损波形)",
                "新增：多P视频与合集自动续播，播放当前页后会把同视频其余分页 / 同合集其余分集加入播放队列，列表显示 P2/5 之类的分页标记",
                "修复：圆形与圆角按钮底部的方形白光溢出，全部改为按钮自身绘制的柔光，去掉 elevation 阴影",
                "修复：特长视频与合集加载慢、播放中断的问题，可见列表预取详情、起播缓冲下调、提前解析下一首"
        }));
        ENTRIES.add(new Entry("1.0.1", "2026-12-18", new String[]{
                "新增：液态玻璃（Liquid Glass）视觉，卡片、搜索栏、底部导航与播放页全部重做，带高光描边与磨砂层次",
                "新增：设置页（底部导航第三项），含主题颜色、文件保存位置、更新日志、检测更新",
                "新增：主题颜色可切换「跟随系统 / 浅色 / 深色」，浅色为全新亮色配色",
                "新增：文件保存位置可选任意文件夹（SAF），默认仍是系统音乐库 Music/AbuMusic",
                "新增：GitHub 更新渠道，检测到新版本可直接跳转下载",
                "优化：播放页封面背景虚化、列表点按反馈、标题与副标题层级更清晰",
                "优化：下载中/已完成卡片、下载弹窗的玻璃质感与进度条配色统一"
        }));
        ENTRIES.add(new Entry("1.0.0", "2026-12-18", new String[]{
                "首个正式版：B 站搜索、列表播放、M4A 直取 / MP3 320K / FLAC 下载",
                "内置 FFmpeg 转码，全程不跳转任何外部 App",
                "本地音乐离线播放、分享、删除，支持深色界面"
        }));
    }

    private Changelog() {
    }

    /** One-line summary of the newest entry, shown next to "更新日志" in settings. */
    public static String latestSummary() {
        if (ENTRIES.isEmpty()) return "";
        Entry e = ENTRIES.get(0);
        String first = e.items.length > 0 ? e.items[0] : "";
        if (first.startsWith("新增：") || first.startsWith("优化：") || first.startsWith("修复：")) {
            first = first.substring(3);
        }
        int cut = first.indexOf('，');
        if (cut > 0) first = first.substring(0, cut);
        return e.version + " " + L10n.t(first);
    }

    public static String render() {
        StringBuilder sb = new StringBuilder();
        for (Entry e : ENTRIES) {
            sb.append("v").append(e.version).append("  ·  ").append(e.date).append('\n');
            for (String item : e.items) {
                sb.append("· ").append(L10n.t(item)).append('\n');
            }
            sb.append('\n');
        }
        if (sb.length() > 0) sb.setLength(sb.length() - 1);
        return sb.toString();
    }
}