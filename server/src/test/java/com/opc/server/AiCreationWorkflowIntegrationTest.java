package com.opc.server;

import com.opc.server.dto.AiWorkflowPlanRequest;
import com.opc.server.dto.AiWorkflowResponse;
import com.opc.server.entity.Skill;
import com.opc.server.entity.User;
import com.opc.server.entity.Work;
import com.opc.server.entity.enums.SkillType;
import com.opc.server.entity.enums.WorkType;
import com.opc.server.repository.SkillRepository;
import com.opc.server.repository.WorkRepository;
import com.opc.server.repository.UserRepository;
import com.opc.server.service.AiCreationWorkflowService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:ai-workflow-test;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "opc.seed.enabled=false",
        "opc.security.dev-token-enabled=false",
        "opc.ai.langchain.mode=mock",
        "opc.mock.min-delay-ms=20",
        "opc.mock.max-delay-ms=40",
        "opc.harness.poll-interval-ms=50",
        "opc.ai.workflow.poll-interval-ms=50"
})
class AiCreationWorkflowIntegrationTest {

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private AiCreationWorkflowService workflowService;

    @Autowired
    private WorkRepository workRepository;

    @Autowired
    private SkillRepository skillRepository;

    @Test
    void imageWalletVideoWorkflowCompletesWithOneSecondVideo() throws Exception {
        User user = userRepository.save(User.builder()
                .username("workflow-user")
                .password("x")
                .nickname("工作流测试")
                .role("USER")
                .credits(10000)
                .status(1)
                .deleted(false)
                .build());

        AiWorkflowResponse plan = workflowService.createPlan(user.getId(),
                new AiWorkflowPlanRequest(
                        "生成一张原创紫色宇宙反派图片，查一下我的余额，再用这张图生成1秒动图",
                        null, null, null, null, null, null, null, null, null));
        assertThat(plan.steps()).hasSize(3);
        assertThat(plan.steps().get(2).durationSeconds()).isEqualTo(1);
        assertThat(plan.canRun()).isTrue();

        AiWorkflowResponse confirmed = workflowService.confirm(user.getId(), plan.workflowNo());
        assertThat(confirmed.status()).isIn("WAITING_TASK", "WAITING_IMAGE", "RUNNING");

        AiWorkflowResponse current = confirmed;
        for (int i = 0; i < 100; i++) {
            Thread.sleep(100);
            current = workflowService.get(user.getId(), plan.workflowNo());
            if ("SUCCEEDED".equals(current.status()) || "FAILED".equals(current.status())) break;
        }

        assertThat(current.status()).isEqualTo("SUCCEEDED");
        assertThat(current.imageResultUrl()).isNotBlank();
        assertThat(current.walletSnapshotJson()).contains("credits");
        assertThat(current.videoResultUrl()).endsWith(".mp4");
        assertThat(current.errorMsg()).isNull();
    }

    @Test
    void audioOnlyWorkflowCompletes() throws Exception {
        User user = userRepository.save(User.builder()
                .username("workflow-audio-user")
                .password("x")
                .nickname("音频工作流测试")
                .role("USER")
                .credits(10000)
                .status(1)
                .deleted(false)
                .build());

        AiWorkflowResponse plan = workflowService.createPlan(user.getId(),
                new AiWorkflowPlanRequest(
                        "生成一段商品口播配音音频",
                        null, null, null, null, null, null, null, null, null));
        assertThat(plan.steps()).hasSize(1);
        assertThat(plan.steps().get(0).type()).isEqualTo("CREATE_AUDIO");
        workflowService.confirm(user.getId(), plan.workflowNo());

        AiWorkflowResponse current = plan;
        for (int i = 0; i < 100; i++) {
            Thread.sleep(100);
            current = workflowService.get(user.getId(), plan.workflowNo());
            if ("SUCCEEDED".equals(current.status()) || "FAILED".equals(current.status())) break;
        }
        assertThat(current.status()).isEqualTo("SUCCEEDED");
        assertThat(current.audioResultUrl()).endsWith(".wav");
    }

    @Test
    void recentWorkCanBeUsedAsVideoReference() throws Exception {
        User user = userRepository.save(User.builder()
                .username("workflow-reference-user")
                .password("x")
                .nickname("作品引用测试")
                .role("USER")
                .credits(10000)
                .status(1)
                .deleted(false)
                .build());
        Work work = workRepository.save(Work.builder()
                .userId(user.getId())
                .title("最近的紫色人物")
                .type(WorkType.IMAGE)
                .resourceUrl("/upload/reference.png")
                .prompt("紫色人物")
                .isPublic(false)
                .deleted(false)
                .build());

        AiWorkflowResponse plan = workflowService.createPlan(user.getId(),
                new AiWorkflowPlanRequest(
                        "用最近作品生成1秒视频", null, null, null,
                        null, null, null, null, null, null, work.getId(), null));
        assertThat(plan.steps()).extracting(step -> step.type())
                .contains("SELECT_RECENT_WORK", "CREATE_VIDEO");

        workflowService.confirm(user.getId(), plan.workflowNo());
        AiWorkflowResponse current = plan;
        for (int i = 0; i < 100; i++) {
            Thread.sleep(100);
            current = workflowService.get(user.getId(), plan.workflowNo());
            if ("SUCCEEDED".equals(current.status()) || "FAILED".equals(current.status())) break;
        }

        assertThat(current.status()).isEqualTo("SUCCEEDED");
        assertThat(current.videoResultUrl()).endsWith(".mp4");
    }

    @Test
    void automaticStyleSelectionUsesThePromptInsteadOfFirstRow() {
        skillRepository.save(Skill.builder()
                .code("workflow_anime_test")
                .name("二次元插画")
                .type(SkillType.TEXT_TO_IMAGE)
                .scene("头像 / 立绘 / 同人")
                .description("日系赛璐璐画风，适合角色立绘")
                .sortOrder(1)
                .status(1)
                .build());
        skillRepository.save(Skill.builder()
                .code("workflow_realistic_test")
                .name("写实摄影")
                .type(SkillType.TEXT_TO_IMAGE)
                .scene("人像 / 风景 / 产品")
                .description("照片级真实感，适合商业人像")
                .sortOrder(2)
                .status(1)
                .build());
        User user = userRepository.save(User.builder()
                .username("workflow-style-user")
                .password("x")
                .nickname("风格匹配测试")
                .role("USER")
                .credits(10000)
                .status(1)
                .deleted(false)
                .build());

        AiWorkflowResponse plan = workflowService.createPlan(user.getId(),
                new AiWorkflowPlanRequest(
                        "电影级超写实科幻反派角色肖像与一秒动图",
                        null, null, null, null, null, null, null, null, null));

        assertThat(plan.imageSkillName()).isEqualTo("写实摄影");
    }
}

