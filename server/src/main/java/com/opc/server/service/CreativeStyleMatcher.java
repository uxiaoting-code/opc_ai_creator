package com.opc.server.service;

import com.opc.server.entity.Skill;

import java.util.List;
import java.util.Locale;

/**
 * 旧创作线路（前台展示为“风格/创作线路”）的确定性匹配器。
 *
 * <p>大模型给出的 skillHint 可能和用户原话冲突，例如用户明确要求“超写实电影级”，
 * 模型却给出“二次元”。因此匹配必须基于用户原话和步骤提示词加权评分，
 * skillHint 只作为上下文补充，不能单独压过明确的需求。
 */
public final class CreativeStyleMatcher {

    private CreativeStyleMatcher() {
    }

    public static int score(Skill style, String context) {
        if (style == null || context == null || context.isBlank()) {
            return 0;
        }
        String text = context.toLowerCase(Locale.ROOT);
        String code = lower(style.getCode());
        String meta = lower(String.join(" ",
                safe(style.getName()), safe(style.getScene()), safe(style.getDescription())));

        int score = 0;
        if (isAnime(code, meta)) {
            score += keywordScore(text, 7, "二次元", "动漫", "anime");
            score += keywordScore(text, 4, "卡通", "赛璐璐", "日系", "动画");
            score += keywordScore(text, 3, "插画", "立绘", "同人");
            score += keywordScore(text, 1, "角色");
        }
        if (isRealistic(code, meta)) {
            score += keywordScore(text, 8, "超写实", "照片级", "真实感", "photorealistic");
            score += keywordScore(text, 5, "写实", "商业摄影", "realistic");
            score += keywordScore(text, 4, "摄影", "真人", "电影级", "电影感", "cinematic");
            score += keywordScore(text, 3, "自然光", "光影", "肖像", "人像", "portrait");
            score += keywordScore(text, 1, "产品", "模特", "上身", "女装");
        }
        if (isEcommerce(code, meta)) {
            score += keywordScore(text, 7,
                    "商品主图", "电商海报", "商业海报", "产品主图", "ecommerce");
            score += keywordScore(text, 4,
                    "电商", "商品图", "促销", "礼盒", "品牌海报", "主图");
            score += keywordScore(text, 2, "商品", "海报", "封面", "product photography");
        }
        if (isGuofeng(code, meta)) {
            score += keywordScore(text, 7, "国风水墨", "chinese ink", "ink wash");
            score += keywordScore(text, 5, "国风", "水墨", "国潮");
            score += keywordScore(text, 3, "文创", "东方", "古风", "水墨画");
        }
        if (isGenericMotion(code, meta)) {
            score += keywordScore(text, 5, "动图", "运镜", "画面运动", "动态壁纸");
            score += keywordScore(text, 3, "短视频", "视频生成", "镜头运动", "natural motion");
            score += keywordScore(text, 1, "转场", "稳定", "衔接");
        }
        return score;
    }

    public static Skill best(List<Skill> styles, String context) {
        if (styles == null || styles.isEmpty()) {
            return null;
        }
        Skill best = null;
        int bestScore = 0;
        for (Skill style : styles) {
            int score = score(style, context);
            if (score > bestScore) {
                bestScore = score;
                best = style;
            }
        }
        if (best != null) {
            return best;
        }
        // 没有明显风格词时使用写实摄影作为中性默认，避免第一条恰好是二次元造成误选。
        for (Skill style : styles) {
            String code = lower(style.getCode());
            String meta = lower(String.join(" ", safe(style.getName()), safe(style.getScene()),
                    safe(style.getDescription())));
            if (isRealistic(code, meta)) {
                return style;
            }
        }
        return styles.get(0);
    }

    private static boolean isAnime(String code, String meta) {
        return code.contains("anime") || meta.contains("二次元") || meta.contains("动漫")
                || meta.contains("动漫动态漫");
    }

    private static boolean isRealistic(String code, String meta) {
        return code.contains("real") || meta.contains("写实") || meta.contains("摄影");
    }

    private static boolean isEcommerce(String code, String meta) {
        return code.contains("ecommerce") || meta.contains("电商") || meta.contains("海报")
                || meta.contains("商品主图");
    }

    private static boolean isGuofeng(String code, String meta) {
        return code.contains("guofeng") || meta.contains("国风") || meta.contains("水墨");
    }

    private static boolean isGenericMotion(String code, String meta) {
        return code.contains("motion")
                && !code.contains("anime")
                && !meta.contains("二次元")
                && !meta.contains("动漫");
    }

    private static int keywordScore(String text, int weight, String... keywords) {
        int score = 0;
        for (String keyword : keywords) {
            if (text.contains(keyword.toLowerCase(Locale.ROOT))) {
                score += weight;
            }
        }
        return score;
    }

    private static String lower(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT);
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }
}
