package com.shiyin.audio.net;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Heuristics added in 1.0.7: Bilibili's video search mixes songs with essays, gameplay, tutorials
 * and ranking videos. This filter estimates whether a search row actually looks like a song.
 *
 * <p>Pure Java on purpose: no Android dependencies, so the scoring rules can be tested on a
 * desktop JVM. Bilibili's own category is the strongest signal, title markers such as
 * "无损 / Hi-Res / OST / 完整版" add evidence, while tutorial / compilation / gameplay / AMV-style
 * wording without song markers and implausible durations reject the row outright.
 */
public final class MusicFilter {
    private MusicFilter() {
    }

    /** Single tracks shorter than this are usually clips, intros or sound effects. */
    public static final int MIN_DURATION_SEC = 15;
    /** 15 minutes; longer rows are almost always compilations, broadcasts or gameplay. */
    public static final int MAX_DURATION_SEC = 15 * 60;
    public static final int PASS_SCORE = 6;

    /** Bilibili categories that are clearly not music. */
    private static final Pattern REJECT_CATEGORY = Pattern.compile(
            "(?i)(游戏|电竞|电子竞技|单机|网游|手游|知识|科普|职场|资讯|财经|商业|校园|人文|历史|社科|法律|心理"
                    + "|美食|动物|宠物|汽车|时尚|美妆|健身|旅游|出行|三农|军事|搞笑|鬼畜|杂谈|解说|电视剧|电影"
                    + "|综艺|纪录片|番剧|国创|舞蹈|手工|绘画|体育|足球|篮球|运动|科技|数码|软件应用|计算机"
                    + "|人工智能|机械|家居|房产|摄影|vlog)");

    /** Categories that all count as music uploads (including covers and instrumentals). */
    private static final Pattern MUSIC_CATEGORY = Pattern.compile(
            "(?i)(音乐综合|翻唱|演奏|电台|音乐现场|原创音乐|音乐教学|清唱|音乐|\\bmv\\b|vocaloid|utau)");

    /** Neutral categories where songs, MVs, AMVs and short clips coexist. */
    private static final Pattern NEUTRAL_CATEGORY = Pattern.compile(
            "(?i)(mad|amv|动画|短片|影视|日常|娱乐|生活|放映厅)");

    /** Title wording that shouldn't appear in a single-song result. */
    private static final Pattern REJECT_TITLE = Pattern.compile(
            "(?i)(教学|教程|简谱|五线谱|六线谱|六线|曲谱|谱子|扒谱|指法|乐理|声乐课|试听课|开箱|测评|评测|盘点"
                    + "|排行|排名|十大|解说|实况|流程|攻略|通关|实机|试玩|录屏|剧情|直播回放|回放|录播|杂谈"
                    + "|解读|科普|分析|混剪|剪辑|鬼畜|恶搞|吐槽|\\breaction\\b|搞笑|名场面"
                    + "|合集|歌单|精选|全集|全mv|\\d+\\s*首|小时|\\bcompilation\\b|\\bplaylist\\b|\\btutorial\\b"
                    + "|小号谱|钢琴谱|吉他谱|总谱|附谱|看谱|识谱|谱例|打谱|制谱|弹谱)");

    /** Words that strongly indicate an official / full / high quality song upload. */
    private static final Pattern STRONG_TITLE = Pattern.compile(
            "(?i)(无损|hi-?res|高音质|hi-?fi|hifi|杜比|dolby|动态歌词|歌词|完整版|原版|官方|\\bost\\b|原声带"
                    + "|原声|主题曲|片尾曲|\\bop\\b|\\bed\\b|插曲|纯音乐|钢琴版|吉他版|钢琴改编|四重奏|钢琴|吉他"
                    + "|小提琴|大提琴|交响|翻唱|\\bcover\\b|演奏|现场版|\\blive\\b|\\bremix\\b|环绕音|沉浸|hi-?end)");

    /** Weaker hints: still useful when combined with a music category or several markers. */
    private static final Pattern WEAK_TITLE = Pattern.compile(
            "(?i)((?<![a-z0-9])[48]k(?![a-z])|\\bmv\\b|单曲|歌曲|音乐|伴奏|纯享|珍藏|现场|\\bdj\\b|混音|母带|重制|修复"
                    + "|试听|原唱|高燃|催泪|神曲)");

    private static final Pattern MUSIC_TAG = Pattern.compile(
            "(?i)(音乐|歌曲|\\bost\\b|主题曲|插曲|无损|高音质|hi-?res|纯音乐|翻唱|演奏|动漫音乐)");

    /**
     * Returns true only when the search row looks like a song / live / cover / instrumental
     * rather than a video essay, gameplay, tutorial or compilation.
     */
    public static boolean looksLikeSong(String title, String category, String tags,
                                        int durationSeconds, long playCount) {
        return score(title, category, tags, durationSeconds, playCount) >= PASS_SCORE;
    }

    /**
     * Score for sorting/debugging; negative means hard-rejected. A row with an unknown duration
     * is rejected because Bilibili's non-music videos often omit it.
     */
    public static int score(String title, String category, String tags,
                            int durationSeconds, long playCount) {
        String cleanTitle = title == null ? "" : title;
        String cleanCategory = category == null ? "" : category;
        String cleanTags = tags == null ? "" : tags;

        if (durationSeconds < MIN_DURATION_SEC || durationSeconds > MAX_DURATION_SEC) return -1;
        if (REJECT_CATEGORY.matcher(cleanCategory).find()) return -1;
        if (REJECT_TITLE.matcher(cleanTitle).find()) return -1;

        int score = 0;
        if (MUSIC_CATEGORY.matcher(cleanCategory).find()) {
            score += 5;
        } else if (NEUTRAL_CATEGORY.matcher(cleanCategory).find()) {
            score += 1;
        } else if (!cleanCategory.isEmpty()) {
            score -= 1;
        }

        int titleScore = 0;
        Matcher strong = STRONG_TITLE.matcher(cleanTitle);
        int guard = 0;
        while (strong.find() && guard < 6) {
            titleScore += 2;
            guard++;
        }
        Matcher weak = WEAK_TITLE.matcher(cleanTitle);
        guard = 0;
        while (weak.find() && guard < 6) {
            titleScore += 1;
            guard++;
        }
        score += Math.min(titleScore, 6);

        if (MUSIC_TAG.matcher(cleanTags).find()) score += 1;

        if (durationSeconds >= 45 && durationSeconds <= 480) {
            score += 2;
        } else if (durationSeconds >= 25 && durationSeconds <= 720) {
            score += 1;
        }
        return score;
    }
}