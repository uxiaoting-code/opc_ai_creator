package com.opc.server.ai.langchain;

import com.opc.server.common.BizException;
import com.opc.server.dto.AiModelOptionResponse;
import com.opc.server.dto.AiRecentOrderResponse;
import com.opc.server.dto.AiRecentWorkResponse;
import com.opc.server.dto.AiSkillOptionResponse;
import com.opc.server.dto.OrderDetailResponse;
import com.opc.server.dto.TaskResponse;
import com.opc.server.entity.AiTask;
import com.opc.server.entity.AiToolCallLog;
import com.opc.server.entity.Skill;
import com.opc.server.entity.enums.SkillType;
import com.opc.server.repository.AiTaskRepository;
import com.opc.server.repository.AiToolCallLogRepository;
import com.opc.server.repository.AiProviderConfigRepository;
import com.opc.server.repository.SkillRepository;
import com.opc.server.service.OrderService;
import com.opc.server.service.WalletService;
import com.opc.server.service.WorkService;
import dev.langchain4j.agent.tool.Tool;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import tools.jackson.databind.ObjectMapper;

import java.util.Locale;
import java.util.Map;
import java.util.List;
import java.util.function.Supplier;

/**
 * LangChain4j 固定业务工具。
 *
 * <p>每个请求创建一份实例，userId 和 sessionId 由服务端绑定，
 * 模型无法通过工具参数指定其他用户。
 */
public class AiBusinessTools {

    private static final Logger log = LoggerFactory.getLogger(AiBusinessTools.class);

    private final Long userId;
    private final Long sessionId;
    private final OrderService orderService;
    private final WalletService walletService;
    private final WorkService workService;
    private final AiProviderConfigRepository providerRepository;
    private final SkillRepository skillRepository;
    private final AiTaskRepository taskRepository;
    private final AiToolCallLogRepository toolCallLogRepository;
    private final ObjectMapper objectMapper;

    public AiBusinessTools(Long userId,
                           Long sessionId,
                           OrderService orderService,
                           WalletService walletService,
                           WorkService workService,
                           AiProviderConfigRepository providerRepository,
                           SkillRepository skillRepository,
                           AiTaskRepository taskRepository,
                           AiToolCallLogRepository toolCallLogRepository,
                           ObjectMapper objectMapper) {
        this.userId = userId;
        this.sessionId = sessionId;
        this.orderService = orderService;
        this.walletService = walletService;
        this.workService = workService;
        this.providerRepository = providerRepository;
        this.skillRepository = skillRepository;
        this.taskRepository = taskRepository;
        this.toolCallLogRepository = toolCallLogRepository;
        this.objectMapper = objectMapper;
    }

    @Tool("查询当前用户正在进行的接单、订单要求、截止时间、提交状态和可执行动作。"
            + "当用户询问当前订单、当前工作、接单进度或还能做什么时调用。")
    public String getCurrentWorkContext() {
        return run("getCurrentWorkContext", Map.of(),
                () -> orderService.getCurrentWork(userId));
    }

    @Tool("按任务编号查询当前用户自己的生成任务真实状态、进度和结果地址。"
            + "当用户询问任务是否完成、失败原因或结果时调用。")
    public String getTaskStatus(String taskNo) {
        return run("getTaskStatus", Map.of("taskNo", safe(taskNo)), () -> {
            AiTask task = taskRepository.findByTaskNoAndUserIdAndDeletedFalse(taskNo, userId)
                    .orElseThrow(() -> new IllegalArgumentException("任务不存在或无权访问"));
            return TaskResponse.from(task);
        });
    }

    @Tool("查询当前用户的钱包余额、冻结金额、累计收入和剩余算力。"
            + "当用户询问余额、算力、收入或提现相关信息时调用。")
    public String getWalletSummary() {
        return run("getWalletSummary", Map.of(),
                () -> walletService.summary(userId));
    }

    @Tool("查询当前用户最近生成的作品，可按 IMAGE、VIDEO 类型和标题/提示词关键词筛选。"
            + "当用户询问最近作品、某张图、历史生成内容时调用。")
    public String listRecentWorks(String type, String keyword, Integer limit) {
        return run("listRecentWorks",
                Map.of("type", safe(type), "keyword", safe(keyword),
                        "limit", safeLimit(limit)),
                () -> workService.listMyWorks(userId, 1, safeLimit(limit), safeLimit(limit))
                        .stream()
                        .filter(work -> type == null || type.isBlank()
                                || type.equalsIgnoreCase(work.type()))
                        .filter(work -> keyword == null || keyword.isBlank()
                                || contains(work.title(), keyword)
                                || contains(work.prompt(), keyword))
                        .map(AiRecentWorkResponse::from)
                        .toList());
    }

    @Tool("查询当前用户最近接单的订单要求，或查询接单大厅最近可接商单。"
            + "scope 使用 MY 查询我的最近接单，使用 AVAILABLE 查询最近可接商单。")
    public String listRecentOrders(String scope, Integer limit) {
        int size = safeLimit(limit);
        return run("listRecentOrders",
                Map.of("scope", safe(scope), "limit", size),
                () -> {
                    if ("AVAILABLE".equalsIgnoreCase(scope)) {
                        return orderService.listAvailable(userId, null, 1, size).list();
                    }
                    List<AiRecentOrderResponse> result = new java.util.ArrayList<>();
                    for (var acceptance : orderService.listMyAcceptances(
                            userId, null, 1, size).list()) {
                        try {
                            OrderDetailResponse detail =
                                    orderService.getDetail(userId, acceptance.orderId());
                            result.add(AiRecentOrderResponse.from(
                                    detail.order(), acceptance.status()));
                        } catch (Exception ignored) {
                            // A deleted order should not hide other valid history.
                        }
                    }
                    return result;
                });
    }

    @Tool("按订单 ID 查询当前用户可见的订单详情、要求、截止时间和接单状态。")
    public String getOrderDetail(Long orderId) {
        return run("getOrderDetail", Map.of("orderId", orderId == null ? "" : orderId),
                () -> {
                    if (orderId == null) {
                        throw new IllegalArgumentException("缺少 orderId");
                    }
                    return orderService.getDetail(userId, orderId);
                });
    }

    @Tool("查询当前用户最近的生成任务，可按任务类型和状态筛选。")
    public String listRecentTasks(String type, String status, Integer limit) {
        int size = safeLimit(limit);
        return run("listRecentTasks",
                Map.of("type", safe(type), "status", safe(status), "limit", size),
                () -> taskRepository.findByUserAndStatus(
                                userId, parseTaskStatus(status), PageRequest.of(0, 50))
                        .getContent()
                        .stream()
                        .filter(task -> type == null || type.isBlank()
                                || type.equalsIgnoreCase(task.getType().name()))
                        .limit(size)
                        .map(TaskResponse::from)
                        .toList());
    }

    @Tool("查询当前已上架的生成模型。type 使用 CHAT、IMAGE、VIDEO 或 AUDIO。")
    public String listAvailableModels(String type) {
        return run("listAvailableModels", Map.of("type", safe(type)),
                () -> providerRepository
                        .findByTypeAndOnlineTrueAndDeletedFalseOrderBySortOrderAscIdAsc(
                                normalizeProviderType(type))
                        .stream()
                        .map(AiModelOptionResponse::from)
                        .toList());
    }

    @Tool("查询当前启用的创作线路。type 使用 IMAGE、VIDEO、AUDIO 或对应 SkillType。")
    public String listAvailableSkills(String type) {
        return run("listAvailableSkills", Map.of("type", safe(type)),
                () -> {
                    SkillType skillType = normalizeSkillType(type);
                    List<Skill> skills = skillType == null
                            ? skillRepository.findByStatusOrderBySortOrderAscIdAsc(1)
                            : skillRepository.findByStatusAndTypeOrderBySortOrderAscIdAsc(
                                    1, skillType);
                    return skills.stream().map(AiSkillOptionResponse::from).toList();
                });
    }

    private String run(String toolName, Map<String, Object> input, Supplier<Object> action) {
        long start = System.currentTimeMillis();
        try {
            Object result = action.get();
            String output = toJson(result);
            record(toolName, input, output, true, System.currentTimeMillis() - start, null);
            return output;
        } catch (Exception error) {
            String message = error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage();
            String visibleMessage = error instanceof BizException || error instanceof IllegalArgumentException
                    ? message : "工具暂时不可用";
            String output = "{\"error\":\"" + escape(visibleMessage) + "\"}";
            record(toolName, input, output, false, System.currentTimeMillis() - start, message);
            return output;
        }
    }

    private void record(String toolName, Map<String, Object> input, String output,
                        boolean success, long elapsedMs, String errorMsg) {
        try {
            toolCallLogRepository.save(AiToolCallLog.builder()
                    .sessionId(sessionId)
                    .userId(userId)
                    .toolName(toolName)
                    .inputJson(truncate(toJson(input), 4000))
                    .outputJson(truncate(output, 4000))
                    .success(success)
                    .elapsedMs(elapsedMs)
                    .errorMsg(truncate(errorMsg, 1000))
                    .build());
        } catch (Exception e) {
            log.warn("记录 AI 工具调用失败 tool={} message={}", toolName, e.getMessage());
        }
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            return String.valueOf(value);
        }
    }

    private static String safe(String value) {
        return value == null ? "" : value.trim();
    }

    private static int safeLimit(Integer value) {
        return value == null ? 8 : Math.max(1, Math.min(20, value));
    }

    private static boolean contains(String value, String keyword) {
        return value != null && value.toLowerCase(Locale.ROOT)
                .contains(keyword.toLowerCase(Locale.ROOT));
    }

    private static com.opc.server.entity.enums.TaskStatus parseTaskStatus(String status) {
        if (status == null || status.isBlank()) return null;
        try {
            return com.opc.server.entity.enums.TaskStatus.valueOf(
                    status.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private static String normalizeProviderType(String type) {
        String value = safe(type).toUpperCase(Locale.ROOT);
        return switch (value) {
            case "IMAGE", "VIDEO", "AUDIO", "CHAT" -> value;
            case "TEXT_TO_IMAGE" -> "IMAGE";
            case "IMAGE_TO_VIDEO" -> "VIDEO";
            case "TEXT_TO_AUDIO" -> "AUDIO";
            default -> "IMAGE";
        };
    }

    private static SkillType normalizeSkillType(String type) {
        String value = safe(type).toUpperCase(Locale.ROOT);
        return switch (value) {
            case "IMAGE", "TEXT_TO_IMAGE" -> SkillType.TEXT_TO_IMAGE;
            case "VIDEO", "IMAGE_TO_VIDEO" -> SkillType.IMAGE_TO_VIDEO;
            case "AUDIO", "TEXT_TO_AUDIO" -> SkillType.TEXT_TO_AUDIO;
            default -> null;
        };
    }

    private static String truncate(String value, int max) {
        if (value == null || value.length() <= max) return value;
        return value.substring(0, max);
    }

    private static String escape(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}

