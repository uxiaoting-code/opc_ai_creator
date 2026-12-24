package com.opc.server.agentskill;

import com.opc.server.dto.AiModelOptionResponse;
import com.opc.server.dto.AiSkillOptionResponse;
import com.opc.server.entity.AiToolCallLog;
import com.opc.server.entity.Skill;
import com.opc.server.repository.AiProviderConfigRepository;
import com.opc.server.repository.AiToolCallLogRepository;
import com.opc.server.repository.SkillRepository;
import com.opc.server.service.OrderService;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.model.chat.request.json.JsonObjectSchema;
import dev.langchain4j.service.tool.ToolExecutionRequestUtil;
import dev.langchain4j.service.tool.ToolExecutor;
import dev.langchain4j.service.tool.ToolProvider;
import dev.langchain4j.service.tool.ToolProviderRequest;
import dev.langchain4j.service.tool.ToolProviderResult;
import tools.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Agent Skill 的只读业务工具白名单；userId 与运行号由服务端绑定。 */
public class AgentSkillToolProvider implements ToolProvider {

    private final Long userId;
    private final Long runId;
    private final Set<String> allowed;
    private final OrderService orderService;
    private final SkillRepository skillRepository;
    private final AiProviderConfigRepository providerRepository;
    private final AiToolCallLogRepository logRepository;
    private final ObjectMapper objectMapper;
    private final Map<String, ToolSpecification> specs = new LinkedHashMap<>();

    public AgentSkillToolProvider(Long userId, Long runId, Set<String> allowed,
                                  OrderService orderService,
                                  SkillRepository skillRepository,
                                  AiProviderConfigRepository providerRepository,
                                  AiToolCallLogRepository logRepository,
                                  ObjectMapper objectMapper) {
        this.userId = userId;
        this.runId = runId;
        this.allowed = allowed;
        this.orderService = orderService;
        this.skillRepository = skillRepository;
        this.providerRepository = providerRepository;
        this.logRepository = logRepository;
        this.objectMapper = objectMapper;
        specs.put("get_current_work", ToolSpecification.builder()
                .name("get_current_work").description("查询当前用户正在进行的订单和可执行动作")
                .parameters(JsonObjectSchema.builder().build()).build());
        specs.put("get_order_detail", ToolSpecification.builder()
                .name("get_order_detail").description("按订单 ID 查询订单要求、截止时间和状态")
                .parameters(JsonObjectSchema.builder()
                        .addIntegerProperty("orderId", "订单 ID")
                        .required("orderId").build()).build());
        specs.put("list_available_styles", ToolSpecification.builder()
                .name("list_available_styles").description("查询启用创作风格（旧 t_skill）")
                .parameters(JsonObjectSchema.builder()
                        .addStringProperty("type", "TEXT_TO_IMAGE / IMAGE_TO_VIDEO / TEXT_TO_AUDIO")
                        .build()).build());
        specs.put("list_available_models", ToolSpecification.builder()
                .name("list_available_models").description("查询已上架模型配置")
                .parameters(JsonObjectSchema.builder()
                        .addStringProperty("type", "CHAT / IMAGE / VIDEO / AUDIO")
                        .build()).build());
    }

    @Override
    public ToolProviderResult provideTools(ToolProviderRequest request) {
        Map<ToolSpecification, ToolExecutor> result = new LinkedHashMap<>();
        specs.forEach((name, spec) -> {
            if (allowed.contains(name)) result.put(spec, (req, memory) -> execute(name, req));
        });
        return new ToolProviderResult(result);
    }

    @Override
    public boolean isDynamic() {
        return true;
    }

    private String execute(String name, ToolExecutionRequest request) {
        long start = System.currentTimeMillis();
        Map<String, Object> args = request == null || request.arguments() == null
                || request.arguments().isBlank()
                ? Map.of() : ToolExecutionRequestUtil.argumentsAsMap(request.arguments());
        try {
            Object value = switch (name) {
                case "get_current_work" -> orderService.getCurrentWork(userId);
                case "get_order_detail" -> orderService.getDetail(userId,
                        requiredLong(args, "orderId"));
                case "list_available_styles" -> skillRepository
                        .findByStatusOrderBySortOrderAscIdAsc(1).stream()
                        .filter(skill -> matchesSkillType(skill, text(args, "type")))
                        .map(AiSkillOptionResponse::from).toList();
                case "list_available_models" -> providerRepository
                        .findByTypeAndOnlineTrueAndDeletedFalseOrderBySortOrderAscIdAsc(
                                normalizeModelType(text(args, "type")))
                        .stream().map(AiModelOptionResponse::from).toList();
                default -> throw new IllegalArgumentException("工具不允许：" + name);
            };
            String output = objectMapper.writeValueAsString(value);
            record(name, args, output, true, System.currentTimeMillis() - start, null);
            return output;
        } catch (Exception error) {
            String message = error.getMessage() == null
                    ? error.getClass().getSimpleName() : error.getMessage();
            String output = "{\"error\":\"" + message.replace("\"", "'") + "\"}";
            record(name, args, output, false, System.currentTimeMillis() - start, message);
            return output;
        }
    }

    private void record(String name, Map<String, Object> args, String output,
                        boolean success, long elapsed, String error) {
        try {
            logRepository.save(AiToolCallLog.builder()
                    .sessionId(runId).userId(userId).toolName(name)
                    .inputJson(truncate(safeJson(args), 4000))
                    .outputJson(truncate(output, 4000))
                    .success(success).elapsedMs(elapsed)
                    .errorMsg(truncate(error, 1000)).build());
        } catch (Exception ignored) {
            // 审计失败不改变工具结果。
        }
    }

    private String safeJson(Object value) {
        try { return objectMapper.writeValueAsString(value); }
        catch (Exception e) { return String.valueOf(value); }
    }

    private static boolean matchesSkillType(Skill skill, String type) {
        if (type == null || type.isBlank()) return true;
        String value = type.trim().toUpperCase(Locale.ROOT);
        return skill.getType() != null && (skill.getType().name().equals(value)
                || (value.equals("IMAGE") && skill.getType().name().equals("TEXT_TO_IMAGE"))
                || (value.equals("VIDEO") && skill.getType().name().equals("IMAGE_TO_VIDEO"))
                || (value.equals("AUDIO") && skill.getType().name().equals("TEXT_TO_AUDIO")));
    }

    private static String normalizeModelType(String type) {
        if (type == null || type.isBlank()) return "IMAGE";
        String value = type.trim().toUpperCase(Locale.ROOT);
        return switch (value) {
            case "IMAGE", "VIDEO", "AUDIO", "CHAT" -> value;
            case "TEXT_TO_IMAGE" -> "IMAGE";
            case "IMAGE_TO_VIDEO" -> "VIDEO";
            case "TEXT_TO_AUDIO" -> "AUDIO";
            default -> value;
        };
    }

    private static String text(Map<String, Object> args, String key) {
        Object value = args.get(key);
        return value == null ? null : String.valueOf(value);
    }

    private static long requiredLong(Map<String, Object> args, String key) {
        Object value = args.get(key);
        if (value instanceof Number n) return n.longValue();
        if (value == null) throw new IllegalArgumentException("缺少参数：" + key);
        return Long.parseLong(String.valueOf(value));
    }

    private static String truncate(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }
}
