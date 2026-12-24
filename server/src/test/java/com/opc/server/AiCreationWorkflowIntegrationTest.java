package com.opc.server;

import com.opc.server.dto.AiWorkflowPlanRequest;
import com.opc.server.dto.AiWorkflowResponse;
import com.opc.server.entity.AiTask;
import com.opc.server.entity.MarketOrder;
import com.opc.server.entity.OrderAcceptance;
import com.opc.server.entity.Skill;
import com.opc.server.entity.User;
import com.opc.server.entity.Work;
import com.opc.server.entity.enums.AcceptanceStatus;
import com.opc.server.entity.enums.MarketOrderStatus;
import com.opc.server.entity.enums.MediaType;
import com.opc.server.entity.enums.SkillType;
import com.opc.server.entity.enums.WorkType;
import com.opc.server.repository.AiTaskRepository;
import com.opc.server.repository.MarketOrderRepository;
import com.opc.server.repository.OrderAcceptanceRepository;
import com.opc.server.repository.SkillRepository;
import com.opc.server.repository.WorkRepository;
import com.opc.server.repository.UserRepository;
import com.opc.server.service.AiCreationWorkflowService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.LocalDateTime;
import java.util.List;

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

    @Autowired
    private AiTaskRepository taskRepository;

    @Autowired
    private MarketOrderRepository marketOrderRepository;

    @Autowired
    private OrderAcceptanceRepository acceptanceRepository;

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

    @Test
    void acceptedOrderDoesNotLockAssistantWithoutExplicitSelection() {
        User user = saveUser("workflow-free-user");
        MarketOrder order = saveImageOrder("MO-WF-FREE", user.getId());

        AiWorkflowResponse plan = workflowService.createPlan(user.getId(),
                new AiWorkflowPlanRequest(
                        "生成一张赛博朋克城市夜景图片",
                        null, null, null, null, null, null, null, null, null));

        assertThat(order.getId()).isNotNull();
        assertThat(plan.orderId()).isNull();
    }

    @Test
    void mixedMediaWorkflowOnlyBindsMediaCompatibleOrderStep() throws Exception {
        User user = saveUser("workflow-mixed-order-user");
        MarketOrder order = saveImageOrder("MO-WF-MIXED", user.getId());

        AiWorkflowResponse plan = workflowService.createPlan(user.getId(),
                new AiWorkflowPlanRequest(
                        "生成一张清爽的商品主图，再用这张图生成1秒动图",
                        null, order.getId(), null, null, null,
                        null, null, null, null, null, null, null));
        assertThat(plan.orderId()).isEqualTo(order.getId());

        workflowService.confirm(user.getId(), plan.workflowNo());
        AiWorkflowResponse current = plan;
        for (int i = 0; i < 200; i++) {
            Thread.sleep(100);
            current = workflowService.get(user.getId(), plan.workflowNo());
            if ("SUCCEEDED".equals(current.status()) || "FAILED".equals(current.status())) {
                break;
            }
        }

        assertThat(current.status()).isEqualTo("SUCCEEDED");
        AiTask imageTask = taskRepository.findById(current.imageTaskId()).orElseThrow();
        AiTask videoTask = taskRepository.findById(current.videoTaskId()).orElseThrow();
        assertThat(imageTask.getOrderId()).isEqualTo(order.getId());
        assertThat(videoTask.getOrderId()).isNull();
        assertThat(current.videoResultUrl()).endsWith(".mp4");
    }

    @Test
    void failedTaskCreationPersistsFailureInsteadOfRollbackLoop() {
        User user = saveUser("workflow-failure-user");
        MarketOrder order = saveImageOrder("MO-WF-FAIL", user.getId());

        AiWorkflowResponse plan = workflowService.createPlan(user.getId(),
                new AiWorkflowPlanRequest(
                        "生成一张商品主图",
                        null, order.getId(), null, null, null,
                        null, null, null, null, null, null, null));

        OrderAcceptance acceptance = acceptanceRepository
                .findByOrderIdAndUserId(order.getId(), user.getId())
                .orElseThrow();
        acceptance.setStatus(AcceptanceStatus.CANCELLED);
        acceptanceRepository.save(acceptance);

        AiWorkflowResponse confirmed = workflowService.confirm(user.getId(), plan.workflowNo());

        assertThat(confirmed.status()).isEqualTo("FAILED");
        assertThat(confirmed.errorMsg()).contains("当前接单状态不允许继续生成");
        assertThat(workflowService.get(user.getId(), plan.workflowNo()).status())
                .isEqualTo("FAILED");
    }

    private User saveUser(String username) {
        return userRepository.save(User.builder()
                .username(username)
                .password("x")
                .nickname(username)
                .role("USER")
                .credits(10000)
                .status(1)
                .deleted(false)
                .build());
    }

    private MarketOrder saveImageOrder(String orderNo, Long userId) {
        MarketOrder order = marketOrderRepository.save(MarketOrder.builder()
                .orderNo(orderNo)
                .title("图片商单 " + orderNo)
                .brandName("测试品牌")
                .description("生成一张清爽商品主图")
                .mediaType(MediaType.IMAGE)
                .rewardFen(6800L)
                .creditCost(12)
                .requirements(List.of("商品主图", "自然光"))
                .deadlineAt(LocalDateTime.now().plusDays(1))
                .tasksTotal(5)
                .tasksTaken(1)
                .status(MarketOrderStatus.OPEN)
                .build());
        acceptanceRepository.save(OrderAcceptance.builder()
                .acceptanceNo("OA-" + orderNo)
                .orderId(order.getId())
                .userId(userId)
                .status(AcceptanceStatus.ACCEPTED)
                .acceptedAt(LocalDateTime.now())
                .build());
        return order;
    }
}

