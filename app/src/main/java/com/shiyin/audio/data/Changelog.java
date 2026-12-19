package com.shiyin.audio.data;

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
                "新增：文件保存位置可选任意文件夹（SAF），默认仍是系统音乐库 Music/Shiyin",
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
        if (first.startsWith("新增：")) first = first.substring(3);
        int cut = first.indexOf('，');
        if (cut > 0) first = first.substring(0, cut);
        return e.version + " " + first;
    }

    public static String render() {
        StringBuilder sb = new StringBuilder();
        for (Entry e : ENTRIES) {
            sb.append("v").append(e.version).append("  ·  ").append(e.date).append('\n');
            for (String item : e.items) {
                sb.append("· ").append(item).append('\n');
            }
            sb.append('\n');
        }
        if (sb.length() > 0) sb.setLength(sb.length() - 1);
        return sb.toString();
    }
}