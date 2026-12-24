package com.opc.server.agentskill;

import com.opc.server.ai.langchain.AgentSkillAssistant;
import com.opc.server.ai.langchain.ChatModelFactory;
import com.opc.server.ai.langchain.McpLangChainToolProvider;
import com.opc.server.ai.langchain.ResolvedChatModel;
import com.opc.server.common.BizException;
import com.opc.server.common.ErrorCode;
import com.opc.server.dto.AgentSkillConfirmRequest;
import com.opc.server.dto.AgentSkillOptionResponse;
import com.opc.server.dto.AgentSkillRunRequest;
import com.opc.server.dto.AgentSkillRunResponse;
import com.opc.server.dto.AiModelOptionResponse;
import com.opc.server.dto.TaskResponse;
import com.opc.server.entity.AiSkillDefinition;
import com.opc.server.entity.AiSkillRun;
import com.opc.server.entity.AiSkillVersion;
import com.opc.server.entity.Skill;
import com.opc.server.entity.enums.SkillType;
import com.opc.server.entity.enums.TaskType;
import com.opc.server.harness.HarnessService;
import com.opc.server.repository.AiProviderConfigRepository;
import com.opc.server.repository.AiSkillDefinitionRepository;
import com.opc.server.repository.AiSkillRunRepository;
import com.opc.server.repository.AiSkillVersionRepository;
import com.opc.server.repository.AiToolCallLogRepository;
import com.opc.server.repository.SkillRepository;
import com.opc.server.service.OrderService;
import com.opc.server.service.McpService;
import dev.langchain4j.service.AiServices;
import dev.langchain4j.service.tool.ToolArgumentsErrorHandler;
import dev.langchain4j.service.tool.ToolExecutionErrorHandler;
import org.springframework.stereotype.Service;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** 新 Agent Skill 的真实运行、结构化方案和确认生成闭环。 */
@Service
public class AgentSkillRuntimeService {

    private static final Logger log = LoggerFactory.getLogger(AgentSkillRuntimeService.class);

    private final AiSkillDefinitionRepository definitionRepository;
    private final AiSkillVersionRepository versionRepository;
    private final AiSkillRunRepository runRepository;
    private final AiToolCallLogRepository toolLogRepository;
    private final OrderService orderService;
    private final SkillRepository styleRepository;
    private final AiProviderConfigRepository providerRepository;
    private final HarnessService harnessService;
    private final ChatModelFactory chatModelFactory;
    private final McpService mcpService;
    private final ObjectMapper objectMapper;

    public AgentSkillRuntimeService(
            AiSkillDefinitionRepository definitionRepository,
            AiSkillVersionRepository versionRepository,
            AiSkillRunRepository runRepository,
            AiToolCallLogRepository toolLogRepository,
            OrderService orderService,
            SkillRepository styleRepository,
            AiProviderConfigRepository providerRepository,
            HarnessService harnessService,
            ChatModelFactory chatModelFactory,
            McpService mcpService,
            ObjectMapper objectMapper) {
        this.definitionRepository = definitionRepository;
        this.versionRepository = versionRepository;
        this.runRepository = runRepository;
        this.toolLogRepository = toolLogRepository;
        this.orderService = orderService;
        this.styleRepository = styleRepository;
        this.providerRepository = providerRepository;
        this.harnessService = harnessService;
        this.chatModelFactory = chatModelFactory;
        this.mcpService = mcpService;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public List<AgentSkillOptionResponse> listPublished() {
        return definitionRepository.findByStatusOrderByIdAsc("PUBLISHED").stream()
                .filter(item -> item.getPublishedVersion() != null)
                .map(item -> new AgentSkillOptionResponse(
                        item.getId(), item.getCode(), item.getName(), item.getCategory(),
                        item.getDescription(), item.getIcon(), item.getPublishedVersion(),
                        item.getStatus()))
                .toList();
    }

    @Transactional
    public AgentSkillRunResponse run(Long userId, String code, AgentSkillRunRequest request) {
        AiSkillDefinition definition = definitionRepository.findByCode(code)
                .filter(item -> "PUBLISHED".equals(item.getStatus())
                        && item.getPublishedVersion() != null)
                .orElseThrow(() -> new BizException(ErrorCode.BAD_REQUEST, "Agent Skill 未发布或不存在"));
        AiSkillVersion version = versionRepository
                .findBySkillIdAndVersionNo(definition.getId(), definition.getPublishedVersion())
                .orElseThrow(() -> new BizException(ErrorCode.BAD_REQUEST, "Agent Skill 版本不存在"));
        Manifest manifest = manifest(version);

        AiSkillRun run = runRepository.save(AiSkillRun.builder()
                .runNo("asr_" + UUID.randomUUID().toString().replace("-", ""))
                .userId(userId).sessionNo(request.sessionNo())
                .skillCode(code).skillVersion(version.getVersionNo())
                .orderId(request.orderId()).status("RUNNING")
                .inputMessage(request.message().trim()).build());
        long start = System.currentTimeMillis();
        try {
            ResolvedChatModel resolved = chatModelFactory.resolve(request.providerConfigId());
            JsonNode plan;
            String reply;
            boolean effectiveMock = resolved.mock();
            if (resolved.mock()) {
                Map<String, Object> mockPlan = mockPlan(userId, request.message().trim(),
                        request.orderId());
                plan = objectMapper.valueToTree(mockPlan);
                reply = "已生成创作方案（Mock 模型演示），请确认后创建任务。";
            } else {
                AgentSkillToolProvider tools = new AgentSkillToolProvider(
                        userId, run.getId(), Set.copyOf(manifest.allowedTools()),
                        orderService, styleRepository, providerRepository,
                        toolLogRepository, objectMapper);
                AgentSkillAssistant assistant = AiServices.builder(AgentSkillAssistant.class)
                        .chatModel(resolved.model())
                        .systemMessage(systemMessage(version.getInstructionsMd(), manifest))
                        .toolProviders(tools, new McpLangChainToolProvider(
                                userId, run.getId(), mcpService, toolLogRepository,
                                objectMapper, Set.copyOf(manifest.allowedTools())))
                        .maxToolCallingRoundTrips(Math.max(1, manifest.maxRounds()))
                        .toolArgumentsErrorHandler(ToolArgumentsErrorHandler.sendExceptionMessageToLlm())
                        .toolExecutionErrorHandler(ToolExecutionErrorHandler.failInvocationUnlessVisibleToLlm())
                        .build();
                String userPayload = request.message().trim()
                        + (request.orderId() == null ? "" : "\n当前 orderId=" + request.orderId());
                String raw = assistant.chat(userPayload);
                try {
                    plan = parsePlan(raw);
                    reply = plan.path("summary").asText("已生成创作方案，请确认后创建任务。");
                } catch (Exception firstError) {
                    // 标准两阶段：第一阶段模型调用真实工具；第二阶段不再暴露工具，
                    // 把真实工具结果交给同模型整理为 JSON，避免空手重写或再次调用工具。
                    String repairedRaw = null;
                    try {
                        var evidenceLogs = toolLogRepository
                                .findBySessionIdAndUserIdOrderByIdAsc(run.getId(), userId);
                        AgentSkillAssistant finalizer = AiServices.builder(AgentSkillAssistant.class)
                                .chatModel(resolved.model())
                                .systemMessage("""
                                        你是结构化方案整理器。只能依据提供的真实工具结果生成 JSON，
                                        不得编造订单、风格或模型；不得输出 Markdown。
                                        必须严格返回以下形状，不能改字段名：
                                        {
                                          "summary": "方案摘要",
                                          "recommendations": [{
                                            "title": "方案标题",
                                            "styleId": 1,
                                            "styleCode": "从风格工具结果复制",
                                            "providerConfigId": 2,
                                            "prompt": "完整中文提示词",
                                            "negativePrompt": "负面词",
                                            "reason": "推荐理由"
                                          }],
                                          "risks": [],
                                          "nextAction": "CONFIRM_GENERATE"
                                        }
                                        根对象必须包含 recommendations 数组，至少 1 项。
                                        """)
                                .build();
                        StringBuilder repairPayload = new StringBuilder();
                        repairPayload.append("用户任务：").append(request.message().trim()).append('\n');
                        if (request.orderId() != null) {
                            repairPayload.append("当前订单 ID：").append(request.orderId()).append('\n');
                        }
                        repairPayload.append("真实工具返回：\n");
                        for (var log : evidenceLogs) {
                            repairPayload.append("- ").append(log.getToolName()).append(": ")
                                    .append(truncate(log.getOutputJson(), 6000)).append('\n');
                        }
                        String repaired = finalizer.chat(repairPayload.toString());
                        repairedRaw = repaired;
                        plan = parsePlan(repaired);
                        reply = plan.path("summary").asText("已生成创作方案，请确认后创建任务。");
                    } catch (Exception secondError) {
                        log.warn("Agent Skill 模型输出整理失败。首轮原始输出：{}；整理阶段原始输出：{}；错误：{}",
                                truncate(raw, 1500), truncate(repairedRaw, 3000),
                                safeMessage(secondError));
                        effectiveMock = true;
                        Map<String, Object> fallback = mockPlan(
                                userId, request.message().trim(), request.orderId());
                        fallback.put("fallbackReason",
                                "真实模型未返回可解析 JSON：" + safeMessage(secondError));
                        plan = objectMapper.valueToTree(fallback);
                        reply = "真实模型没有返回可解析方案，已用本地规则生成降级方案；"
                                + "请确认后生成，或切换支持工具调用/JSON 输出的 Chat 模型重试。";
                        run.setErrorMsg(truncate(
                                "模型 JSON 解析失败并规则降级：" + safeMessage(firstError),
                                1000));
                    }
                }
            }
            long elapsed = System.currentTimeMillis() - start;
            var toolLogs = toolLogRepository
                    .findBySessionIdAndUserIdOrderByIdAsc(run.getId(), userId);
            long toolCalls = toolLogs.size();
            List<String> trace = toolLogs.stream().map(item -> item.getToolName()).toList();
            run.setPlanJson(objectMapper.writeValueAsString(plan));
            run.setStatus("WAITING_CONFIRMATION");
            run.setElapsedMs(elapsed);
            runRepository.save(run);
            return new AgentSkillRunResponse(
                    run.getRunNo(), definition.getCode(), definition.getName(),
                    version.getVersionNo(), run.getStatus(), effectiveMock,
                    resolved.provider(), resolved.modelName(), reply, plan,
                    toolCalls, trace, elapsed);
        } catch (BizException error) {
            run.setStatus("FAILED");
            run.setErrorMsg(truncate(safeMessage(error), 1000));
            run.setElapsedMs(System.currentTimeMillis() - start);
            runRepository.save(run);
            throw error;
        } catch (Exception error) {
            run.setStatus("FAILED");
            run.setErrorMsg(truncate(safeMessage(error), 1000));
            run.setElapsedMs(System.currentTimeMillis() - start);
            runRepository.save(run);
            throw new BizException(ErrorCode.AI_PROVIDER_RESPONSE_INVALID,
                    "Agent Skill 执行失败：" + safeMessage(error)
                            + "。请检查所选 Chat 模型是否支持工具调用并返回 JSON。");
        }
    }

    @Transactional
    public TaskResponse confirm(Long userId, String runNo, AgentSkillConfirmRequest request) {
        AiSkillRun run = runRepository.findByRunNoAndUserIdForUpdate(runNo, userId)
                .orElseThrow(() -> new BizException(ErrorCode.BAD_REQUEST, "Skill 运行记录不存在"));
        if ("SUCCEEDED".equals(run.getStatus()) && run.getResultTaskId() != null) {
            return TaskResponse.from(harnessService.getTask(userId, run.getResultTaskId()));
        }
        if (!"WAITING_CONFIRMATION".equals(run.getStatus())) {
            throw new BizException(ErrorCode.BAD_REQUEST, "当前 Skill 运行状态不能确认生成");
        }
        AiSkillDefinition definition = definitionRepository.findByCode(run.getSkillCode())
                .orElseThrow(() -> new BizException(ErrorCode.BAD_REQUEST, "Skill 不存在"));
        AiSkillVersion version = versionRepository
                .findBySkillIdAndVersionNo(definition.getId(), run.getSkillVersion())
                .orElseThrow(() -> new BizException(ErrorCode.BAD_REQUEST, "Skill 版本不存在"));
        Manifest manifest = manifest(version);
        if (!manifest.allowedActions().contains("CREATE_IMAGE_TASK")) {
            throw new BizException(ErrorCode.BAD_REQUEST, "当前 Skill 未授权创建图片任务");
        }
        Skill style = styleRepository.findById(request.styleId())
                .orElseThrow(() -> new BizException(ErrorCode.SKILL_NOT_FOUND));
        if (style.getType() != SkillType.TEXT_TO_IMAGE) {
            throw new BizException(ErrorCode.BAD_REQUEST, "所选风格不是文生图风格");
        }
        if (!manifest.allowedStyles().isEmpty()
                && !manifest.allowedStyles().contains(style.getCode())) {
            throw new BizException(ErrorCode.BAD_REQUEST, "所选风格不在当前 Skill 白名单内");
        }
        if (!manifest.allowedModels().isEmpty()
                && (request.providerConfigId() == null
                || !manifest.allowedModels().contains(String.valueOf(request.providerConfigId())))) {
            throw new BizException(ErrorCode.BAD_REQUEST, "所选模型不在当前 Skill 白名单内");
        }
        var task = harnessService.createTask(
                userId, TaskType.TEXT_TO_IMAGE, request.styleId(),
                request.prompt().trim(), trimToNull(request.negativePrompt()),
                trimToNull(request.refImageUrl()), run.getOrderId(),
                request.providerConfigId(), request.params() == null ? Map.of() : request.params());
        run.setResultTaskId(task.getId());
        run.setStatus("SUCCEEDED");
        runRepository.save(run);
        return TaskResponse.from(task);
    }

    private Map<String, Object> mockPlan(Long userId, String message, Long orderId) {
        var currentWork = orderService.getCurrentWork(userId);
        List<Skill> styles = styleRepository
                .findByStatusAndTypeOrderBySortOrderAscIdAsc(1, SkillType.TEXT_TO_IMAGE);
        List<AiModelOptionResponse> models = providerRepository
                .findByTypeAndOnlineTrueAndDeletedFalseOrderBySortOrderAscIdAsc("IMAGE")
                .stream().map(AiModelOptionResponse::from).toList();
        String orderContext = message;
        if (currentWork.order() != null) {
            var order = currentWork.order();
            orderContext += " " + nullSafe(order.title()) + " " + nullSafe(order.brandName())
                    + " " + nullSafe(order.description()) + " "
                    + String.join(" ", order.requirements() == null ? List.of() : order.requirements());
        }
        Skill style = bestStyle(styles, orderContext);
        AiModelOptionResponse model = models.isEmpty() ? null : models.get(0);
        String basePrompt = currentWork.order() == null
                ? message
                : currentWork.order().title() + "，" + currentWork.order().description();
        String prompt = basePrompt + (style == null ? "" : "，" + style.getScene());
        Map<String, Object> recommendation = new LinkedHashMap<>();
        recommendation.put("title", style == null ? "图片创作方案" : style.getName());
        recommendation.put("styleId", style == null ? null : style.getId());
        recommendation.put("styleCode", style == null ? null : style.getCode());
        recommendation.put("styleName", style == null ? null : style.getName());
        recommendation.put("providerConfigId", model == null ? null : model.id());
        recommendation.put("modelName", model == null ? null : model.name());
        recommendation.put("mediaType", "IMAGE");
        recommendation.put("prompt", prompt);
        recommendation.put("negativePrompt", style == null ? null : style.getNegativePrompt());
        recommendation.put("params", Map.of("width", 1024, "height", 1024));
        recommendation.put("reason", "本地规则根据订单内容匹配「"
                + (style == null ? "图片方案" : style.getName()) + "」风格与当前可用模型");
        Map<String, Object> plan = new LinkedHashMap<>();
        plan.put("orderId", orderId != null ? orderId : currentWork.order() == null
                ? null : currentWork.order().id());
        plan.put("summary", "已结合当前工作和可用创作风格生成图片方案");
        plan.put("recommendations", List.of(recommendation));
        plan.put("risks", List.of("当前使用 Mock 模型，提示词仅用于联调演示"));
        plan.put("nextAction", "CONFIRM_GENERATE");
        return plan;
    }

    private Skill bestStyle(List<Skill> styles, String context) {
        if (styles.isEmpty()) return null;
        String text = nullSafe(context).toLowerCase();
        Skill best = styles.get(0);
        int bestScore = Integer.MIN_VALUE;
        for (Skill style : styles) {
            String code = nullSafe(style.getCode()).toLowerCase();
            String meta = (nullSafe(style.getName()) + " " + nullSafe(style.getScene())
                    + " " + nullSafe(style.getDescription())).toLowerCase();
            int score = 0;
            if (code.contains("anime") || meta.contains("二次元") || meta.contains("动漫")) {
                score += keywordScore(text, "二次元", "动漫", "插画", "头像", "立绘", "角色", "同人");
            }
            if (code.contains("real") || meta.contains("写实") || meta.contains("摄影")) {
                score += keywordScore(text, "写实", "摄影", "真人", "模特", "上身", "女装", "人像", "产品");
            }
            if (code.contains("ecommerce") || meta.contains("电商") || meta.contains("海报")) {
                score += 2 + keywordScore(text, "商品", "主图", "电商", "海报", "促销", "礼盒", "品牌", "封面");
            }
            if (code.contains("guofeng") || meta.contains("国风") || meta.contains("水墨")) {
                score += keywordScore(text, "国风", "水墨", "国潮", "文创", "东方");
            }
            if (score > bestScore) {
                bestScore = score;
                best = style;
            }
        }
        return best;
    }

    private static int keywordScore(String text, String... keywords) {
        int score = 0;
        for (String keyword : keywords) {
            if (text.contains(keyword)) score += 2;
        }
        return score;
    }

    private static String nullSafe(String value) {
        return value == null ? "" : value;
    }

    private JsonNode parsePlan(String raw) throws Exception {
        if (raw == null || raw.isBlank()) throw new IllegalArgumentException("模型没有返回方案");
        String value = raw.trim();
        if (value.startsWith("```")) {
            value = value.replaceFirst("^```(?:json)?\\s*", "")
                    .replaceFirst("\\s*```$", "");
        }
        int start = value.indexOf('{');
        int end = value.lastIndexOf('}');
        if (start >= 0 && end > start) value = value.substring(start, end + 1);
        JsonNode plan = objectMapper.readTree(value);
        if (!plan.isObject() || !plan.path("recommendations").isArray()
                || plan.path("recommendations").isEmpty()) {
            throw new IllegalArgumentException("模型返回的方案缺少 recommendations");
        }
        return plan;
    }

    private String systemMessage(String instructions, Manifest manifest) {
        return instructions + "\n\n允许的旧创作风格 code：" + manifest.allowedStyles()
                + "\n只能使用已授权工具：" + manifest.allowedTools()
                + "\n最终只输出一个 JSON 对象，根对象只允许 summary、recommendations、risks、nextAction 四个字段，"
                + "不得添加 orderFacts、analysis 等额外字段；不得输出 Markdown。"
                + "recommendations 最多 3 项，每项提示词保持简洁。";
    }

    private Manifest manifest(AiSkillVersion version) {
        try {
            JsonNode node = objectMapper.readTree(version.getManifestJson());
            List<String> tools = strings(node.path("allowedTools"));
            List<String> styles = strings(node.path("allowedStyles"));
            List<String> actions = strings(node.path("allowedActions"));
            List<String> models = strings(node.path("allowedModels"));
            int maxRounds = node.path("maxRounds").asInt(6);
            int timeout = node.path("timeoutSeconds").asInt(60);
            return new Manifest(tools, styles, actions, models, maxRounds, timeout);
        } catch (Exception e) {
            throw new BizException(ErrorCode.BAD_REQUEST, "Skill Manifest 损坏");
        }
    }

    private static List<String> strings(JsonNode node) {
        List<String> result = new ArrayList<>();
        if (node != null && node.isArray()) {
            for (JsonNode item : node) if (item.isString()) result.add(item.asText());
        }
        return result;
    }

    private static String safeMessage(Throwable error) {
        return error.getMessage() == null || error.getMessage().isBlank()
                ? error.getClass().getSimpleName() : error.getMessage();
    }

    private static String truncate(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }

    private static String trimToNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private record Manifest(List<String> allowedTools, List<String> allowedStyles,
                            List<String> allowedActions, List<String> allowedModels,
                            int maxRounds, int timeoutSeconds) {
    }
}
