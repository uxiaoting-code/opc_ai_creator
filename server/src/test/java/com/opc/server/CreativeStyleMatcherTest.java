package com.opc.server;

import com.opc.server.entity.Skill;
import com.opc.server.service.CreativeStyleMatcher;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CreativeStyleMatcherTest {

    private final List<Skill> styles = List.of(
            style("anime_v1", "二次元插画", "头像 / 立绘 / 同人",
                    "日系赛璐璐画风，适合角色立绘与头像"),
            style("realistic_v1", "写实摄影", "人像 / 风景 / 产品",
                    "照片级真实感，适合商业人像与风光"),
            style("ecommerce_v1", "电商海报", "商品主图 / 促销 Banner",
                    "干净的纯色背景 + 商业布光，直接可用于商品主图"),
            style("guofeng_v1", "国风水墨", "国潮 / 文创 / 插画",
                    "水墨晕染 + 留白构图，适合东方美学题材")
    );

    @Test
    void realisticPromptIsNotHijackedByGenericCharacterWord() {
        Skill selected = CreativeStyleMatcher.best(styles,
                "电影级超写实科幻反派角色肖像与一秒动图");

        assertThat(selected.getCode()).isEqualTo("realistic_v1");
        assertThat(CreativeStyleMatcher.score(selected,
                "电影级超写实科幻反派角色肖像与一秒动图"))
                .isGreaterThan(CreativeStyleMatcher.score(styles.get(0),
                        "电影级超写实科幻反派角色肖像与一秒动图"));
    }

    @Test
    void explicitAnimePromptStillSelectsAnime() {
        Skill selected = CreativeStyleMatcher.best(styles,
                "二次元动漫角色立绘，日系赛璐璐画风");

        assertThat(selected.getCode()).isEqualTo("anime_v1");
    }

    @Test
    void ecommerceAndGuofengPromptsSelectTheirOwnStyles() {
        assertThat(CreativeStyleMatcher.best(styles, "夏季家居商品主图，电商促销")
                .getCode()).isEqualTo("ecommerce_v1");
        assertThat(CreativeStyleMatcher.best(styles, "国风水墨远山，东方留白构图")
                .getCode()).isEqualTo("guofeng_v1");
    }

    @Test
    void genericPromptFallsBackToNeutralRealisticStyle() {
        assertThat(CreativeStyleMatcher.best(styles, "帮我生成一张图片")
                .getCode()).isEqualTo("realistic_v1");
    }

    @Test
    void videoStylesDistinguishAnimeMotionFromGenericMotion() {
        List<Skill> videoStyles = List.of(
                style("motion_v1", "短视频运镜", "产品展示 / 场景转场",
                        "稳定的推拉摇移运镜，适合产品短视频"),
                style("anime_motion_v1", "动漫动态漫", "二次元短视频 / 动态壁纸",
                        "让静态二次元插画动起来，适合动态壁纸与短视频")
        );

        assertThat(CreativeStyleMatcher.best(videoStyles, "把这张图生成一秒动图")
                .getCode()).isEqualTo("motion_v1");
        assertThat(CreativeStyleMatcher.best(videoStyles, "把这张二次元插画做成动态壁纸")
                .getCode()).isEqualTo("anime_motion_v1");
    }

    private static Skill style(String code, String name, String scene, String description) {
        return Skill.builder()
                .code(code)
                .name(name)
                .scene(scene)
                .description(description)
                .build();
    }
}
