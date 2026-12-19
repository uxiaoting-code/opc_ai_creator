package com.opc.server.mcp.server;

import com.opc.server.common.PageResult;
import com.opc.server.dto.AiModelOptionResponse;
import com.opc.server.dto.TaskResponse;
import com.opc.server.entity.AiTask;
import com.opc.server.entity.enums.MediaType;
import com.opc.server.entity.enums.SkillType;
import com.opc.server.entity.enums.TaskStatus;
import com.opc.server.repository.AiProviderConfigRepository;
import com.opc.server.repository.AiTaskRepository;
import com.opc.server.harness.HarnessService;
import com.opc.server.service.AccessTokenService;
import com.opc.server.service.OrderService;
import com.opc.server.service.SkillService;
import com.opc.server.service.WorkService;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** OPC 对外只读 MCP 工具注册表。所有工具都只接收参数，userId 由 PAT 注入。 */
@Component
public class OpcMcpToolRegistry {

    private final OrderService orderService;
    private final SkillService skillService;
    private final AiProviderConfigRepository providerRepository;
    private final HarnessService harnessService;
    private final AiTaskRepository taskRepository;
    private final WorkService workService;
    private final Map<String, RegisteredTool> tools = new LinkedHashMap<>();

    public OpcMcpToolRegistry(OrderService orderService,
                              SkillService skillService,
                              AiProviderConfigRepository providerRepository,
                              HarnessService harnessService,
                              AiTaskRepository taskRepository,
                              WorkService workService) {
        this.orderService = orderService;
        this.skillService = skillService;
        this.providerRepository = providerRepository;
        this.harnessService = harnessService;
        this.taskRepository = taskRepository;
        this.workService = workService;
        registerAll();
    }

    public List<Map<String, Object>> listTools(Set<String> scopes) {
        List<Map<String, Object>> result = new ArrayList<>();
        for (RegisteredTool tool : tools.values()) {
            if (scopes.contains(tool.scope())) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("name", tool.name());
                item.put("title", tool.title());
                item.put("description", tool.description());
                item.put("inputSchema", tool.inputSchema());
                item.put("annotations", Map.of("readOnlyHint", true));
                result.add(item);
            }
        }
        return result;
    }

    public Object call(AccessTokenService.Principal principal,
                       String name, Map<String, Object> arguments) {
        RegisteredTool tool = tools.get(name);
        if (tool == null) {
            throw new UnknownToolException("未知 MCP 工具：" + name);
        }
        if (!principal.hasScope(tool.scope())) {
            throw new ToolDeniedException("当前访问令牌没有 Scope：" + tool.scope());
        }
        return tool.handler().call(principal.userId(),
                arguments == null ? Map.of() : arguments);
    }

    private void registerAll() {
        register("get_current_work", "当前工作上下文",
                "查询当前用户正在进行的接单、最新提交和可执行动作。",
                "orders:read", objectSchema(Map.of(), List.of()),
                (userId, args) -> orderService.getCurrentWork(userId));
        register("list_available_orders", "可接订单",
                "查询当前用户还能接的订单，可按 IMAGE、VIDEO、AUDIO 筛选。",
                "orders:read", objectSchema(Map.of(
                        "mediaType", string("媒体类型：IMAGE / VIDEO / AUDIO", "IMAGE", "VIDEO", "AUDIO"),
                        "page", integer("页码，默认 1"), "pageSize", integer("每页数量，默认 10，最大 50")
                ), List.of()),
                (userId, args) -> orderService.listAvailable(userId,
                        parseMediaType(text(args, "mediaType")),
                        positive(args, "page", 1), positive(args, "pageSize", 10)));
        register("get_order_detail", "订单详情",
                "按订单 ID 查询当前用户可见的订单要求、截止时间和接单状态。",
                "orders:read", objectSchema(Map.of("orderId", integer("订单 ID")), List.of("orderId")),
                (userId, args) -> orderService.getDetail(userId,
                        requiredLong(args, "orderId")));
        register("list_available_skills", "创作线路",
                "查询启用的图片、视频、音频创作线路，可按 TEXT_TO_IMAGE / IMAGE_TO_VIDEO / TEXT_TO_AUDIO 筛选。",
                "skills:read", objectSchema(Map.of(
                        "type", string("线路类型：TEXT_TO_IMAGE / IMAGE_TO_VIDEO / TEXT_TO_AUDIO")
                ), List.of()),
                (userId, args) -> {
                    List<?> list = skillService.listSkills(parseSkillType(text(args, "type")), null);
                    return Map.of("items", list, "count", list.size());
                });
        register("list_available_models", "可用模型",
                "查询当前已上架的生成模型，可按 CHAT、IMAGE、VIDEO、AUDIO 筛选。",
                "models:read", objectSchema(Map.of(
                        "type", string("模型类型：CHAT / IMAGE / VIDEO / AUDIO")
                ), List.of()),
                (userId, args) -> {
                    String type = text(args, "type");
                    List<AiModelOptionResponse> list = type == null || type.isBlank()
                            ? providerRepository.findAll().stream()
                            .filter(config -> config.isOnline()
                                    && !Boolean.TRUE.equals(config.getDeleted()))
                            .map(AiModelOptionResponse::from).toList()
                            : providerRepository
                            .findByTypeAndOnlineTrueAndDeletedFalseOrderBySortOrderAscIdAsc(
                                    type.trim().toUpperCase(Locale.ROOT))
                            .stream().map(AiModelOptionResponse::from).toList();
                    return Map.of("items", list, "count", list.size());
                });
        register("list_my_tasks", "我的生成任务",
                "分页查询当前用户的生成任务，可按 status 筛选。",
                "tasks:read", objectSchema(Map.of(
                        "status", string("状态：QUEUED / RUNNING / SUCCESS / FAILED / CANCELED"),
                        "page", integer("页码，默认 1"), "pageSize", integer("每页数量，默认 10，最大 50")
                ), List.of()),
                (userId, args) -> {
                    int page = positive(args, "page", 1);
                    int size = Math.min(50, positive(args, "pageSize", 10));
                    var result = harnessService.listTasks(userId,
                            parseTaskStatus(text(args, "status")), page, size);
                    return PageResult.from(result, TaskResponse::from);
                });
        register("get_task_status", "任务状态",
                "按任务编号查询当前用户自己的生成任务状态、进度和结果地址。",
                "tasks:read", objectSchema(Map.of(
                        "taskNo", string("任务编号，如 task_xxx")
                ), List.of("taskNo")),
                (userId, args) -> {
                    String taskNo = requiredText(args, "taskNo");
                    AiTask task = taskRepository
                            .findByTaskNoAndUserIdAndDeletedFalse(taskNo, userId)
                            .orElseThrow(() -> new IllegalArgumentException("任务不存在或无权访问"));
                    return TaskResponse.from(task);
                });
        register("list_recent_works", "最近作品",
                "查询当前用户最近生成的图片或视频作品。",
                "works:read", objectSchema(Map.of(
                        "page", integer("页码，默认 1"), "pageSize", integer("每页数量，默认 10，最大 50")
                ), List.of()),
                (userId, args) -> {
                    int page = positive(args, "page", 1);
                    int size = Math.min(50, positive(args, "pageSize", 10));
                    var list = workService.listMyWorks(userId, page, size, size);
                    return Map.of("items", list, "page", page, "pageSize", size, "count", list.size());
                });
    }

    private void register(String name, String title, String description, String scope,
                          Map<String, Object> inputSchema, Handler handler) {
        tools.put(name, new RegisteredTool(name, title, description, scope, inputSchema, handler));
    }

    private static Map<String, Object> objectSchema(Map<String, Object> properties,
                                                    List<String> required) {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", properties);
        if (!required.isEmpty()) {
            schema.put("required", required);
        }
        schema.put("additionalProperties", false);
        return schema;
    }

    private static Map<String, Object> string(String description, String... values) {
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "string");
        schema.put("description", description);
        if (values.length > 0) schema.put("enum", List.of(values));
        return schema;
    }

    private static Map<String, Object> integer(String description) {
        return Map.of("type", "integer", "description", description);
    }

    private static String text(Map<String, Object> args, String key) {
        Object value = args.get(key);
        return value == null ? null : String.valueOf(value);
    }

    private static String requiredText(Map<String, Object> args, String key) {
        String value = text(args, key);
        if (value == null || value.isBlank()) throw new IllegalArgumentException("缺少参数：" + key);
        return value.trim();
    }

    private static long requiredLong(Map<String, Object> args, String key) {
        Object value = args.get(key);
        if (value instanceof Number number) return number.longValue();
        try {
            return Long.parseLong(requiredText(args, key));
        } catch (Exception e) {
            throw new IllegalArgumentException("参数必须是整数：" + key);
        }
    }

    private static int positive(Map<String, Object> args, String key, int fallback) {
        Object value = args.get(key);
        if (value == null) return fallback;
        int number = value instanceof Number n ? n.intValue()
                : Integer.parseInt(String.valueOf(value));
        return Math.max(1, number);
    }

    private static MediaType parseMediaType(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            return MediaType.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (Exception e) {
            throw new IllegalArgumentException("mediaType 不合法");
        }
    }

    private static SkillType parseSkillType(String value) {
        if (value == null || value.isBlank()) return null;
        String normalized = value.trim().toUpperCase(Locale.ROOT);
        normalized = switch (normalized) {
            case "IMAGE" -> "TEXT_TO_IMAGE";
            case "VIDEO" -> "IMAGE_TO_VIDEO";
            case "AUDIO" -> "TEXT_TO_AUDIO";
            default -> normalized;
        };
        try {
            return SkillType.valueOf(normalized);
        } catch (Exception e) {
            throw new IllegalArgumentException("type 不合法");
        }
    }

    private static TaskStatus parseTaskStatus(String value) {
        if (value == null || value.isBlank()) return null;
        try {
            return TaskStatus.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (Exception e) {
            throw new IllegalArgumentException("status 不合法");
        }
    }

    @FunctionalInterface
    private interface Handler {
        Object call(Long userId, Map<String, Object> arguments);
    }

    private record RegisteredTool(String name, String title, String description,
                                  String scope, Map<String, Object> inputSchema, Handler handler) {
    }

    public static class UnknownToolException extends RuntimeException {
        public UnknownToolException(String message) { super(message); }
    }

    public static class ToolDeniedException extends RuntimeException {
        public ToolDeniedException(String message) { super(message); }
    }
}
