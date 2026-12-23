package com.shiyin.audio.data;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 1.0.8: curated playlist types shown on the "合集" tab.
 *
 * <p>Normal collections are built from Bilibili's public music search through the strict song
 * filter, so a collection is a list of single songs. Collections with {@link #compilation} = true
 * instead collect long "one video = many songs" uploads, which play continuously.
 */
public final class MusicCollection {
    public final String id;
    public final String title;
    public final String subtitle;
    public final String query;
    public final String tag;
    public final String symbol;
    public final int startColor;
    public final int endColor;
    /** True when this collection lists multi-song compilation videos instead of single songs. */
    public final boolean compilation;

    private MusicCollection(String id, String title, String subtitle, String query,
                            String tag, String symbol, int startColor, int endColor,
                            boolean compilation) {
        this.id = id;
        this.title = title;
        this.subtitle = subtitle;
        this.query = query;
        this.tag = tag;
        this.symbol = symbol;
        this.startColor = startColor;
        this.endColor = endColor;
        this.compilation = compilation;
    }

    private MusicCollection(String id, String title, String subtitle, String query,
                            String tag, String symbol, int startColor, int endColor) {
        this(id, title, subtitle, query, tag, symbol, startColor, endColor, false);
    }

    private static final List<MusicCollection> ALL = new ArrayList<>();

    static {
        // 知名歌手 —— 1.0.8.1 新增，点开就是这位歌手的连续歌单
        ALL.add(new MusicCollection("artist_jay", "周杰伦精选", "华语乐坛的青春记忆",
                "周杰伦 无损 歌曲", "歌手", "Jay", 0xFF8B5CF6, 0xFF3B82F6));
        ALL.add(new MusicCollection("artist_jj", "林俊杰精选", "行走的 CD · 情歌与高音",
                "林俊杰 无损 歌曲", "歌手", "JJ", 0xFFF472B6, 0xFF8B5CF6));
        ALL.add(new MusicCollection("artist_eason", "陈奕迅精选", "陪你度过漫长岁月",
                "陈奕迅 无损 歌曲", "歌手", "Eason", 0xFFF59E0B, 0xFFB45309));
        ALL.add(new MusicCollection("artist_gem", "邓紫棋精选", "铁肺天后 · 爆发力金曲",
                "邓紫棋 无损 歌曲", "歌手", "G.E.M.", 0xFFEC4899, 0xFF7C3AED));
        ALL.add(new MusicCollection("artist_joker", "薛之谦精选", "深情与倔强都在歌里",
                "薛之谦 无损 歌曲", "歌手", "Joker", 0xFF6366F1, 0xFF0EA5E9));
        ALL.add(new MusicCollection("artist_mayday", "五月天精选", "青春 · 热血 · 大合唱",
                "五月天 无损 歌曲", "乐队", "MAYDAY", 0xFFEF4444, 0xFFF97316));
        ALL.add(new MusicCollection("artist_zhoushen", "周深精选", "空灵嗓音 · 天籁现场",
                "周深 无损 歌曲", "歌手", "周深", 0xFF14B8A6, 0xFF3B82F6));
        ALL.add(new MusicCollection("artist_taylor", "Taylor Swift", "霉霉 · 从乡村到流行",
                "Taylor Swift 无损", "欧美", "Taylor", 0xFFA855F7, 0xFFEC4899));

        // 分类歌单
        ALL.add(new MusicCollection("mandopop", "华语流行精选", "熟悉的旋律，循环一整天",
                "华语流行 无损 单曲", "华语", "华语", 0xFFFF5E8A, 0xFF8B5CFF));
        ALL.add(new MusicCollection("anime", "动漫神曲现场", "热血与泪目的主题曲",
                "动漫OST 主题曲", "动漫 OST", "OST", 0xFF4CC9F0, 0xFF4F6BFF));
        ALL.add(new MusicCollection("instrumental", "治愈纯音乐", "写作业 / 睡前放松",
                "纯音乐 治愈 钢琴", "纯音乐", "PURE", 0xFF2DD4BF, 0xFF2E8FB8));
        ALL.add(new MusicCollection("cantopop", "粤语黄金年代", "百听不厌的港乐经典",
                "粤语经典 无损", "粤语", "粤语", 0xFFF59E0B, 0xFFD92B60));
        ALL.add(new MusicCollection("westpop", "欧美流行热歌", "耳机里的英文单曲",
                "英文歌 无损", "英文", "POP", 0xFF6366F1, 0xFFEC4899));
        ALL.add(new MusicCollection("guofeng", "国风古韵", "戏腔与古风原创",
                "国风 无损 单曲", "古风", "国风", 0xFF10B981, 0xFF0F766E));
        ALL.add(new MusicCollection("rap", "中文说唱精选", "态度与节奏都在线",
                "中文说唱 歌曲", "说唱", "RAP", 0xFFF97316, 0xFFDC2626));
        ALL.add(new MusicCollection("lofi", "Lo-Fi 学习电台", "写作业不困的背景音",
                "Lo-Fi 纯音乐", "Lo-Fi", "LOFI", 0xFF8B5CFF, 0xFF3B82F6));
        ALL.add(new MusicCollection("rock", "摇滚现场", "吉他与鼓点的高能时刻",
                "摇滚 乐队 现场", "摇滚", "ROCK", 0xFF64748B, 0xFF111827));
        ALL.add(new MusicCollection("electronic", "电子律动", "通勤与运动的节拍",
                "电音 无损 单曲", "电音", "EDM", 0xFF06B6D4, 0xFF7C3AED));

        // B 站「一个视频里放了一堆歌」的连播合集
        ALL.add(new MusicCollection("mix_hits", "B站宝藏合集", "一个视频连播几十首歌",
                "歌曲合集 歌单", "连播", "MIX", 0xFFFF6B6B, 0xFF8B5CF6, true));
        ALL.add(new MusicCollection("mix_mandopop", "华语金曲连播", "经典华语一首接一首",
                "华语经典 歌曲合集", "连播", "华语", 0xFFFF5E8A, 0xFFF59E0B, true));
        ALL.add(new MusicCollection("mix_anime", "二次元神曲连播", "一口气听完动漫名曲",
                "动漫歌曲 合集", "连播", "动漫", 0xFF4CC9F0, 0xFF6366F1, true));
        ALL.add(new MusicCollection("mix_pure", "纯音乐循环电台", "写作业 / 专注背景音乐",
                "纯音乐 合集 一小时", "连播", "纯音", 0xFF2DD4BF, 0xFF0F766E, true));
    }

    public static List<MusicCollection> all() {
        return Collections.unmodifiableList(ALL);
    }

    /** 1.0.8: query-bound playlist shown when the search keyword matches no curated collection. */
    public static MusicCollection forSearch(String keyword) {
        String kw = keyword == null ? "" : keyword.trim();
        return new MusicCollection("search", "「" + kw + "」歌曲合集", "按关键词自动整理 · 点开连续播放",
                kw, "搜索", "歌单", 0xFFFF5E8A, 0xFF8B5CFF);
    }
}