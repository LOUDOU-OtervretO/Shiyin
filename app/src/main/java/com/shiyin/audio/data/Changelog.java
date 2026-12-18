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