package com.opc.server.init;

import com.opc.server.entity.Course;
import com.opc.server.entity.CourseLesson;
import com.opc.server.entity.CourseSession;
import com.opc.server.entity.enums.CourseSessionStatus;
import com.opc.server.entity.enums.CourseStatus;
import com.opc.server.entity.enums.CourseType;
import com.opc.server.entity.enums.CourseVideoSource;
import com.opc.server.repository.CourseLessonRepository;
import com.opc.server.repository.CourseRepository;
import com.opc.server.repository.CourseSessionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/** 初始化课程中心的基础课程骨架；真实视频由管理员后台上传或填写 URL。 */
@Component
@Order(11)
@ConditionalOnProperty(prefix = "opc.seed", name = "enabled", havingValue = "true", matchIfMissing = true)
public class CourseSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(CourseSeeder.class);

    private final CourseRepository courseRepository;
    private final CourseSessionRepository sessionRepository;
    private final CourseLessonRepository lessonRepository;

    public CourseSeeder(CourseRepository courseRepository,
                        CourseSessionRepository sessionRepository,
                        CourseLessonRepository lessonRepository) {
        this.courseRepository = courseRepository;
        this.sessionRepository = sessionRepository;
        this.lessonRepository = lessonRepository;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (courseRepository.countByDeletedFalse() > 0) {
            return;
        }
        Course offline = courseRepository.save(Course.builder()
                .courseNo("CRS-DEMO-OFFLINE")
                .title("AI 电商创作训练营")
                .subtitle("从商品图、短视频到数字人，完整跑通一条接单链路")
                .description("面向 OPC 创作者的线下实战培训，包含提示词、商品图、短视频和接单交付全流程。")
                .courseType(CourseType.OFFLINE)
                .teacherName("陈老师")
                .teacherTitle("资深电商视觉设计师")
                .teacherBio("长期从事电商视觉设计，擅长商品主图、短视频和 AI 创作工作流。")
                .highlights(List.of("商品主图与提示词", "短视频与数字人", "接单实战与审核"))
                .passScore(80)
                .status(CourseStatus.PUBLISHED)
                .sortOrder(10)
                .deleted(false)
                .build());
        LocalDateTime start = LocalDateTime.now().plusDays(14)
                .withHour(9).withMinute(0).withSecond(0).withNano(0);
        sessionRepository.save(CourseSession.builder()
                .courseId(offline.getId())
                .sessionNo("SES-DEMO-GZ-12")
                .city("广州")
                .term("第 12 期")
                .startAt(start)
                .endAt(start.plusDays(1).withHour(17).withMinute(0))
                .address("广州市天河区线下培训教室")
                .teacherName("陈老师")
                .capacity(40)
                .status(CourseSessionStatus.OPEN)
                .sortOrder(10)
                .deleted(false)
                .build());
        seedLessons(offline.getId(), List.of(
                List.of("Day 1", "电商视觉基础与构图", "讲解电商主图的视觉逻辑、构图法则与色彩搭配。"),
                List.of("Day 1", "AI 生图工具实战", "从提示词到成图的完整工作流与实操。"),
                List.of("Day 2", "视频与音频生成技巧", "商品短视频、数字人口播与多语言配音。"),
                List.of("Day 2", "综合考核与交付复盘", "按真实商单要求完成实操与交付复盘。")
        ));

        Course image = courseRepository.save(Course.builder()
                .courseNo("CRS-DEMO-IMAGE")
                .title("商品主图：用对提示词，少改十版")
                .subtitle("风格、光线、场景与比例的高效写法")
                .description("零基础掌握商品主图的分镜、构图、光线与提示词方法。")
                .courseType(CourseType.ONLINE)
                .teacherName("林老师")
                .teacherTitle("电商视觉讲师")
                .teacherBio("专注电商主图与 AI 生图实战教学。")
                .highlights(List.of("光与影", "电商构图", "常见改稿问题"))
                .passScore(80)
                .status(CourseStatus.PUBLISHED)
                .sortOrder(20)
                .deleted(false)
                .build());
        seedLessons(image.getId(), List.of(
                List.of("第一章", "电商主图的视觉逻辑", "从用户视线和转化目标理解主图。"),
                List.of("第二章", "光线与场景提示词", "拆解光线、背景和材质描述方法。"),
                List.of("第三章", "构图与比例控制", "常见比例、主体位置和留白处理。"),
                List.of("第四章", "改稿与迭代", "根据反馈快速调整提示词和参数。")
        ));

        Course avatar = courseRepository.save(Course.builder()
                .courseNo("CRS-DEMO-AVATAR")
                .title("数字人口播：从文案到成片")
                .subtitle("音色、口型与节奏的完整演示")
                .description("从口播文案、音色选择到视频生成的完整数字人创作流程。")
                .courseType(CourseType.ONLINE)
                .teacherName("周老师")
                .teacherTitle("短视频创作讲师")
                .teacherBio("擅长数字人口播、短视频脚本和成片节奏设计。")
                .highlights(List.of("口播文案", "数字人选择", "成片节奏"))
                .passScore(80)
                .status(CourseStatus.PUBLISHED)
                .sortOrder(30)
                .deleted(false)
                .build());
        seedLessons(avatar.getId(), List.of(
                List.of("第一章", "口播文案结构", "开场、卖点和行动引导的写法。"),
                List.of("第二章", "音色与数字人选择", "根据内容和场景选择合适音色。"),
                List.of("第三章", "成片节奏与字幕", "控制语速、停顿和字幕节奏。")
        ));
        log.info("课程中心基础课程初始化完成：3 门课程");
    }

    private void seedLessons(Long courseId, List<List<String>> items) {
        int order = 10;
        for (List<String> item : items) {
            lessonRepository.save(CourseLesson.builder()
                    .courseId(courseId)
                    .chapterTitle(item.get(0))
                    .title(item.get(1))
                    .summary(item.get(2))
                    .teacherName(null)
                    .durationSeconds(0)
                    .videoSource(CourseVideoSource.URL)
                    .videoUrl(null)
                    .previewAllowed(false)
                    .sortOrder(order)
                    .deleted(false)
                    .build());
            order += 10;
        }
    }
}
