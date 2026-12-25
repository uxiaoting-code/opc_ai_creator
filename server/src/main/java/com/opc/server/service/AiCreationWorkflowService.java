package com.opc.server.service;

import com.opc.server.ai.langchain.AiWorkflowPlanner;
import com.opc.server.common.BizException;
import com.opc.server.common.ErrorCode;
import com.opc.server.dto.AiWorkflowPlan;
import com.opc.server.dto.AiWorkflowPlanRequest;
import com.opc.server.dto.AiWorkflowResponse;
import com.opc.server.dto.AiWorkflowStepPlan;
import com.opc.server.dto.AiWorkflowStepResponse;
import com.opc.server.dto.OrderDetailResponse;
import com.opc.server.dto.TaskResponse;
import com.opc.server.dto.WalletSummaryResponse;
import com.opc.server.dto.WorkResponse;
import com.opc.server.entity.AiChatSession;
import com.opc.server.entity.AiCreationWorkflow;
import com.opc.server.entity.AiCreationWorkflowStep;
import com.opc.server.entity.AiProviderConfig;
import com.opc.server.entity.Skill;
import com.opc.server.entity.AiTask;
import com.opc.server.entity.enums.AiWorkflowStatus;
import com.opc.server.entity.enums.AiWorkflowStepStatus;
import com.opc.server.entity.enums.AiWorkflowStepType;
import com.opc.server.entity.enums.SkillType;
import com.opc.server.entity.enums.TaskStatus;
import com.opc.server.entity.enums.TaskType;
import com.opc.server.repository.AiChatSessionRepository;
import com.opc.server.repository.AiCreationWorkflowRepository;
import com.opc.server.repository.AiCreationWorkflowStepRepository;
import com.opc.server.repository.AiProviderConfigRepository;
import com.opc.server.repository.AiTaskRepository;
import com.opc.server.repository.MarketOrderRepository;
import com.opc.server.repository.SkillRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** 固定步骤集合、依赖式执行的 AI 多步骤创作工作流。 */
@Service
public class AiCreationWorkflowService {

    private static final Logger log = LoggerFactory.getLogger(AiCreationWorkflowService.class);

    private final AiWorkflowPlanner planner;
    private final AiCreationWorkflowRepository workflowRepository;
    private final AiCreationWorkflowStepRepository stepRepository;
    private final AiProviderConfigRepository providerConfigRepository;
    private final SkillRepository skillRepository;
    private final AiChatSessionRepository sessionRepository;
    private final AiWorkflowTaskCreator workflowTaskCreator;
    private final AiTaskRepository taskRepository;
    private final MarketOrderRepository marketOrderRepository;
    private final WalletService walletService;
    private final OrderService orderService;
    private final WorkService workService;
    private final AdminSettingService settingService;
    private final ObjectMapper objectMapper;

    public AiCreationWorkflowService(AiWorkflowPlanner planner,
                                     AiCreationWorkflowRepository workflowRepository,
                                     AiCreationWorkflowStepRepository stepRepository,
                                     AiProviderConfigRepository providerConfigRepository,
                                     SkillRepository skillRepository,
                                     AiChatSessionRepository sessionRepository,
                                     AiWorkflowTaskCreator workflowTaskCreator,
                                     AiTaskRepository taskRepository,
                                     MarketOrderRepository marketOrderRepository,
                                     WalletService walletService,
                                     OrderService orderService,
                                     WorkService workService,
                                     AdminSettingService settingService,
                                     ObjectMapper objectMapper) {
        this.planner = planner;
        this.workflowRepository = workflowRepository;
        this.stepRepository = stepRepository;
        this.providerConfigRepository = providerConfigRepository;
        this.skillRepository = skillRepository;
        this.sessionRepository = sessionRepository;
        this.workflowTaskCreator = workflowTaskCreator;
        this.taskRepository = taskRepository;
        this.marketOrderRepository = marketOrderRepository;
        this.walletService = walletService;
        this.orderService = orderService;
        this.workService = workService;
        this.settingService = settingService;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public AiWorkflowResponse createPlan(Long userId, AiWorkflowPlanRequest request) {
        AiWorkflowPlan plan = planner.plan(request);
        List<AiWorkflowStepPlan> safeSteps = normalizeSteps(plan.steps());
        if (safeSteps.isEmpty()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "AI 没有生成可执行的工作流步骤");
        }
        // 只有调用方明确选择商单时才绑定订单。接单状态本身不会限制 AI 助手自由创作。
        Long orderId = request.orderId();
        Long sessionId = null;
        if (request.sessionNo() != null && !request.sessionNo().isBlank()) {
            sessionId = sessionRepository
                    .findBySessionNoAndUserIdAndDeletedFalse(request.sessionNo().trim(), userId)
                    .map(AiChatSession::getId)
                    .orElse(null);
        }
        AiWorkflowPlan normalized = new AiWorkflowPlan(
                plan.title() == null || plan.title().isBlank() ? "AI 创作工作流" : plan.title(),
                safeSteps
        );
        Long imageProviderId = resolveProviderConfigId(
                request.imageProviderConfigId(), "IMAGE", hintFor(safeSteps, "CREATE_IMAGE"));
        Long videoProviderId = resolveProviderConfigId(
                request.videoProviderConfigId(), "VIDEO", hintFor(safeSteps, "CREATE_VIDEO"));
        Long audioProviderId = resolveProviderConfigId(
                request.audioProviderConfigId(), "AUDIO", hintFor(safeSteps, "CREATE_AUDIO"));
        Long imageSkillId = resolveSkillId(
                request.imageSkillId(), SkillType.TEXT_TO_IMAGE,
                skillContextFor(safeSteps, "CREATE_IMAGE", request.message()));
        Long videoSkillId = resolveSkillId(
                request.videoSkillId(), SkillType.IMAGE_TO_VIDEO,
                skillContextFor(safeSteps, "CREATE_VIDEO", request.message()));
        Long audioSkillId = resolveSkillId(
                request.audioSkillId(), SkillType.TEXT_TO_AUDIO,
                skillContextFor(safeSteps, "CREATE_AUDIO", request.message()));
        AiCreationWorkflow workflow = AiCreationWorkflow.builder()
                .workflowNo("wf_" + UUID.randomUUID().toString().replace("-", ""))
                .userId(userId)
                .sessionId(sessionId)
                .orderId(orderId)
                .status(AiWorkflowStatus.WAITING_CONFIRMATION)
                .title(normalized.title())
                .inputMessage(request.message().trim())
                .planJson(toJson(normalized))
                .imageProviderConfigId(imageProviderId)
                .imageSkillId(imageSkillId)
                .videoProviderConfigId(videoProviderId)
                .videoSkillId(videoSkillId)
                .audioProviderConfigId(audioProviderId)
                .audioSkillId(audioSkillId)
                .estimatedCredits(estimateCredits(safeSteps))
                .deleted(false)
                .build();
        workflow = workflowRepository.save(workflow);

        for (int i = 0; i < safeSteps.size(); i++) {
            AiWorkflowStepPlan step = safeSteps.get(i);
            stepRepository.save(AiCreationWorkflowStep.builder()
                    .workflowId(workflow.getId())
                    .stepKey(step.key())
                    .stepNo(i + 1)
                    .stepType(AiWorkflowStepType.valueOf(step.type()))
                    .status(AiWorkflowStepStatus.PENDING)
                    .dependsOnJson(toJson(step.dependsOn() == null ? List.of() : step.dependsOn()))
                    .inputJson(toJson(step))
                    .build());
        }
        return response(workflow);
    }

    @Transactional
    public AiWorkflowResponse confirm(Long userId, String workflowNo) {
        AiCreationWorkflow workflow = load(userId, workflowNo);
        if (workflow.getStatus() != AiWorkflowStatus.WAITING_CONFIRMATION) {
            throw new BizException(ErrorCode.ADMIN_OPERATION_NOT_ALLOWED,
                    "当前工作流状态不允许确认执行");
        }
        workflow.setStatus(AiWorkflowStatus.RUNNING);
        workflow.setErrorMsg(null);
        workflowRepository.save(workflow);
        advance(workflow);
        return response(load(userId, workflowNo));
    }

    @Transactional
    public AiWorkflowResponse cancel(Long userId, String workflowNo) {
        AiCreationWorkflow workflow = load(userId, workflowNo);
        if (isTerminal(workflow.getStatus())) return response(workflow);
        for (AiCreationWorkflowStep step : steps(workflow)) {
            if (step.getStatus() == AiWorkflowStepStatus.PENDING
                    || step.getStatus() == AiWorkflowStepStatus.RUNNING) {
                cancelRelatedQueuedTask(step.getRelatedTaskId());
                step.setStatus(AiWorkflowStepStatus.SKIPPED);
                step.setFinishedAt(LocalDateTime.now());
                stepRepository.save(step);
            }
        }
        workflow.setStatus(AiWorkflowStatus.CANCELED);
        workflowRepository.save(workflow);
        return response(workflow);
    }

    @Transactional(readOnly = true)
    public AiWorkflowResponse get(Long userId, String workflowNo) {
        return response(load(userId, workflowNo));
    }

    /** 由独立调度器调用：检查所有等待中的生成任务，完成后解锁依赖步骤。 */
    @Transactional
    public void advanceFromTask(Long workflowId) {
        AiCreationWorkflow workflow = workflowRepository.findById(workflowId).orElse(null);
        if (workflow == null
                || Boolean.TRUE.equals(workflow.getDeleted())
                || workflow.getStatus() == AiWorkflowStatus.SUCCEEDED
                || workflow.getStatus() == AiWorkflowStatus.CANCELED) {
            return;
        }

        boolean recovered = false;
        for (AiCreationWorkflowStep step : steps(workflow)) {
            if ((step.getStatus() != AiWorkflowStepStatus.RUNNING
                    && step.getStatus() != AiWorkflowStepStatus.FAILED)
                    || step.getRelatedTaskId() == null) {
                continue;
            }
            AiTask task = taskRepository.findByIdAndUserIdAndDeletedFalse(
                    step.getRelatedTaskId(), workflow.getUserId()).orElse(null);
            if (task == null) {
                if (step.getStatus() != AiWorkflowStepStatus.FAILED) {
                    fail(workflow, step, "关联生成任务不存在");
                }
                continue;
            }
            if (task.getStatus() == TaskStatus.FAILED || task.getStatus() == TaskStatus.CANCELED) {
                if (step.getStatus() != AiWorkflowStepStatus.FAILED
                        || workflow.getStatus() != AiWorkflowStatus.FAILED) {
                    fail(workflow, step,
                            task.getErrorMsg() == null ? "生成任务失败" : task.getErrorMsg());
                }
                continue;
            }
            if (task.getStatus() != TaskStatus.SUCCESS) continue;

            completeStep(step, toJson(TaskResponse.from(task)));
            applyTaskResult(workflow, step, task);
            recovered = true;
        }
        if (workflow.getStatus() == AiWorkflowStatus.FAILED) {
            if (!recovered) return;
            workflow.setStatus(AiWorkflowStatus.RUNNING);
            workflow.setErrorMsg(null);
        }
        advance(workflow);
    }

    private void advance(AiCreationWorkflow workflow) {
        boolean progressed = true;
        while (progressed) {
            progressed = false;
            List<AiCreationWorkflowStep> steps = steps(workflow);
            Map<String, AiCreationWorkflowStep> byKey = new HashMap<>();
            steps.forEach(step -> byKey.put(step.getStepKey(), step));
            for (AiCreationWorkflowStep step : steps) {
                if (step.getStatus() != AiWorkflowStepStatus.PENDING) continue;
                if (!dependenciesMet(step, byKey)) continue;
                try {
                    if (executeReadOnly(workflow, step, byKey)) {
                        progressed = true;
                        continue;
                    }
                    createTaskStep(workflow, step, byKey);
                    progressed = true;
                } catch (Exception e) {
                    log.warn("工作流步骤执行失败 workflowNo={} step={} type={} message={}",
                            workflow.getWorkflowNo(), step.getStepKey(), step.getStepType(),
                            e.getMessage());
                    fail(workflow, step, e.getMessage() == null ? "步骤执行失败" : e.getMessage());
                    return;
                }
            }
        }

        List<AiCreationWorkflowStep> all = steps(workflow);
        boolean hasRunning = all.stream().anyMatch(s -> s.getStatus() == AiWorkflowStepStatus.RUNNING);
        boolean hasPending = all.stream().anyMatch(s -> s.getStatus() == AiWorkflowStepStatus.PENDING);
        boolean hasFailed = all.stream().anyMatch(s -> s.getStatus() == AiWorkflowStepStatus.FAILED);
        if (hasFailed) {
            workflow.setStatus(AiWorkflowStatus.FAILED);
        } else if (hasRunning) {
            workflow.setStatus(AiWorkflowStatus.WAITING_TASK);
        } else if (!hasPending) {
            workflow.setStatus(AiWorkflowStatus.SUCCEEDED);
            workflow.setErrorMsg(null);
        }
        workflowRepository.save(workflow);
    }

    private boolean executeReadOnly(AiCreationWorkflow workflow, AiCreationWorkflowStep step,
                                    Map<String, AiCreationWorkflowStep> byKey) {
        AiWorkflowStepPlan plan = readStep(step.getInputJson());
        step.setStatus(AiWorkflowStepStatus.RUNNING);
        step.setStartedAt(LocalDateTime.now());
        stepRepository.save(step);
        switch (step.getStepType()) {
            case QUERY_WALLET -> {
                WalletSummaryResponse wallet = walletService.summary(workflow.getUserId());
                workflow.setWalletSnapshotJson(toJson(wallet));
                completeStep(step, toJson(wallet));
                return true;
            }
            case QUERY_ORDER -> {
                Object result;
                if (workflow.getOrderId() != null) {
                    OrderDetailResponse detail = orderService.getDetail(workflow.getUserId(), workflow.getOrderId());
                    result = detail;
                } else {
                    result = orderService.getCurrentWork(workflow.getUserId());
                }
                completeStep(step, toJson(result));
                return true;
            }
            case QUERY_TASK -> {
                String taskNo = plan == null ? null : plan.taskNo();
                Long taskId = null;
                if (plan != null && plan.taskFrom() != null) {
                    AiCreationWorkflowStep source = byKey.get(plan.taskFrom());
                    taskId = source == null ? null : source.getRelatedTaskId();
                }
                AiTask task;
                if (taskId != null) {
                    task = taskRepository.findByIdAndUserIdAndDeletedFalse(taskId, workflow.getUserId())
                            .orElseThrow(() -> new IllegalStateException("查询的任务不存在"));
                } else if (taskNo != null && !taskNo.isBlank()) {
                    task = taskRepository.findByTaskNoAndUserIdAndDeletedFalse(taskNo, workflow.getUserId())
                            .orElseThrow(() -> new IllegalStateException("查询的任务不存在"));
                } else {
                    throw new IllegalStateException("任务查询缺少 taskNo 或依赖步骤");
                }
                completeStep(step, toJson(TaskResponse.from(task)));
                return true;
            }
            case SELECT_RECENT_WORK -> {
                WorkResponse work = resolveReferenceWork(workflow.getUserId(), plan);
                completeStep(step, toJson(work));
                return true;
            }
            default -> {
                step.setStatus(AiWorkflowStepStatus.PENDING);
                step.setStartedAt(null);
                stepRepository.save(step);
                return false;
            }
        }
    }

    private void createTaskStep(AiCreationWorkflow workflow,
                                AiCreationWorkflowStep step,
                                Map<String, AiCreationWorkflowStep> byKey) {
        AiWorkflowStepPlan plan = readStep(step.getInputJson());
        TaskType taskType;
        Long skillId;
        Long providerConfigId;
        String negativePrompt;
        String refImageUrl = null;
        Map<String, Object> params = new LinkedHashMap<>();

        switch (step.getStepType()) {
            case CREATE_IMAGE -> {
                taskType = TaskType.TEXT_TO_IMAGE;
                skillId = workflow.getImageSkillId();
                providerConfigId = workflow.getImageProviderConfigId();
                negativePrompt = plan.negativePrompt();
            }
            case CREATE_VIDEO -> {
                taskType = TaskType.IMAGE_TO_VIDEO;
                skillId = workflow.getVideoSkillId();
                providerConfigId = workflow.getVideoProviderConfigId();
                negativePrompt = plan.negativePrompt();
                refImageUrl = imageReference(workflow, plan, byKey);
                params.put("durationSeconds",
                        plan.durationSeconds() == null ? 5 : plan.durationSeconds());
            }
            case CREATE_AUDIO -> {
                taskType = TaskType.TEXT_TO_AUDIO;
                skillId = workflow.getAudioSkillId();
                providerConfigId = workflow.getAudioProviderConfigId();
                negativePrompt = null;
                params.put("voiceCode",
                        plan.voiceCode() == null ? "warm_female" : plan.voiceCode());
                params.put("language",
                        plan.language() == null ? "zh-CN" : plan.language());
                params.put("speed", plan.speed() == null ? 1.0 : plan.speed());
                params.put("format", plan.format() == null ? "MP3" : plan.format());
            }
            default -> throw new IllegalStateException("非生成步骤不能创建任务");
        }

        AiTask task = workflowTaskCreator.create(
                workflow.getUserId(), taskType, skillId,
                plan.prompt(), negativePrompt, refImageUrl,
                orderIdForStep(workflow, taskType), providerConfigId, params);

        step.setStatus(AiWorkflowStepStatus.RUNNING);
        step.setStartedAt(LocalDateTime.now());
        step.setRelatedTaskId(task.getId());
        stepRepository.save(step);
        switch (step.getStepType()) {
            case CREATE_IMAGE -> workflow.setImageTaskId(task.getId());
            case CREATE_VIDEO -> workflow.setVideoTaskId(task.getId());
            case CREATE_AUDIO -> workflow.setAudioTaskId(task.getId());
            default -> { }
        }
        workflowRepository.save(workflow);
    }

    /**
     * 商单只绑定媒体类型匹配的生成步骤。例如图片商单工作流里额外生成的视频，
     * 按自由创作执行，不携带图片商单上下文，也不会影响图片步骤继续提交到该商单。
     */
    private Long orderIdForStep(AiCreationWorkflow workflow, TaskType taskType) {
        Long orderId = workflow.getOrderId();
        if (orderId == null) {
            return null;
        }
        var order = marketOrderRepository.findById(orderId).orElse(null);
        if (order != null
                && order.getMediaType() != null
                && order.getMediaType() != taskType.mediaType()) {
            log.info("工作流 {} 按自由创作执行 {} 步骤，订单 {} 的媒体类型为 {}",
                    workflow.getWorkflowNo(), taskType,
                    orderId, order.getMediaType());
            return null;
        }
        return orderId;
    }

    private WorkResponse resolveReferenceWork(Long userId, AiWorkflowStepPlan plan) {
        if (plan != null && plan.workId() != null) {
            return workService.getWork(userId, plan.workId());
        }
        String type = plan == null || plan.workType() == null
                ? "IMAGE" : plan.workType().toUpperCase();
        String keyword = plan == null ? null : plan.keyword();
        return workService.listMyWorks(userId, 1, 50, 50).stream()
                .filter(work -> type.equalsIgnoreCase(work.type()))
                .filter(work -> keyword == null || keyword.isBlank()
                        || contains(work.title(), keyword)
                        || contains(work.prompt(), keyword))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("没有找到可用的最近作品"));
    }

    private String imageReference(AiCreationWorkflow workflow,
                                  AiWorkflowStepPlan plan,
                                  Map<String, AiCreationWorkflowStep> byKey) {
        if (plan != null && plan.referenceFrom() != null) {
            String sourceKey = plan.referenceFrom().replace(".resourceUrl", "")
                    .replace(".resultUrl", "");
            AiCreationWorkflowStep source = byKey.get(sourceKey);
            if (source != null && source.getOutputJson() != null) {
                try {
                    tools.jackson.databind.JsonNode output =
                            objectMapper.readTree(source.getOutputJson());
                    String resourceUrl = output.path("resourceUrl").asText(null);
                    if (resourceUrl != null && !resourceUrl.isBlank()) {
                        return resourceUrl;
                    }
                    String resultUrl = output.path("resultUrl").asText(null);
                    if (resultUrl != null && !resultUrl.isBlank()) {
                        return resultUrl;
                    }
                } catch (Exception ignored) {
                    // Fall through to the workflow snapshot.
                }
            }
        }
        if (workflow.getImageResultUrl() != null) {
            return workflow.getImageResultUrl();
        }
        throw new IllegalStateException("视频步骤缺少图片参考结果");
    }

    private void applyTaskResult(AiCreationWorkflow workflow, AiCreationWorkflowStep step, AiTask task) {
        switch (step.getStepType()) {
            case CREATE_IMAGE -> workflow.setImageResultUrl(task.getResultUrl());
            case CREATE_VIDEO -> workflow.setVideoResultUrl(task.getResultUrl());
            case CREATE_AUDIO -> workflow.setAudioResultUrl(task.getResultUrl());
            default -> { }
        }
        workflowRepository.save(workflow);
    }

    private boolean dependenciesMet(AiCreationWorkflowStep step,
                                    Map<String, AiCreationWorkflowStep> byKey) {
        List<String> deps = readDependencies(step.getDependsOnJson());
        for (String dep : deps) {
            AiCreationWorkflowStep dependency = byKey.get(dep);
            if (dependency == null || dependency.getStatus() != AiWorkflowStepStatus.SUCCESS) {
                return false;
            }
        }
        return true;
    }

    private void fail(AiCreationWorkflow workflow, AiCreationWorkflowStep step, String message) {
        step.setStatus(AiWorkflowStepStatus.FAILED);
        step.setErrorMsg(message);
        step.setFinishedAt(LocalDateTime.now());
        stepRepository.save(step);
        for (AiCreationWorkflowStep other : steps(workflow)) {
            if (other.getStatus() == AiWorkflowStepStatus.PENDING
                    && readDependencies(other.getDependsOnJson()).contains(step.getStepKey())) {
                other.setStatus(AiWorkflowStepStatus.SKIPPED);
                other.setErrorMsg("前置步骤失败");
                other.setFinishedAt(LocalDateTime.now());
                stepRepository.save(other);
            }
        }
        workflow.setStatus(AiWorkflowStatus.FAILED);
        workflow.setErrorMsg(message);
        workflowRepository.save(workflow);
    }

    private void completeStep(AiCreationWorkflowStep step, String outputJson) {
        step.setStatus(AiWorkflowStepStatus.SUCCESS);
        step.setOutputJson(outputJson);
        step.setFinishedAt(LocalDateTime.now());
        step.setErrorMsg(null);
        stepRepository.save(step);
    }

    private void cancelRelatedQueuedTask(Long taskId) {
        if (taskId == null) return;
        try {
            taskRepository.findById(taskId).ifPresent(task -> {
                if (task.getStatus() == TaskStatus.QUEUED) {
                    task.markCanceled();
                    taskRepository.save(task);
                }
            });
        } catch (Exception ignored) {
            // 任务已进入终态时取消失败可忽略
        }
    }

    private AiCreationWorkflow load(Long userId, String workflowNo) {
        return workflowRepository.findByWorkflowNoAndUserIdAndDeletedFalse(workflowNo, userId)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, "AI 工作流不存在或无权限"));
    }

    private List<AiCreationWorkflowStep> steps(AiCreationWorkflow workflow) {
        return stepRepository.findByWorkflowIdOrderByStepNoAsc(workflow.getId());
    }

    private Long resolveProviderConfigId(Long requestedId, String type, String hint) {
        if (requestedId != null) {
            AiProviderConfig config = providerConfigRepository
                    .findByIdAndDeletedFalse(requestedId)
                    .orElseThrow(() -> new BizException(
                            ErrorCode.BAD_REQUEST, "所选生成模型不存在"));
            if (!config.isOnline() || !type.equalsIgnoreCase(config.getType())) {
                throw new BizException(ErrorCode.BAD_REQUEST,
                        "所选模型未上架或与生成类型不匹配");
            }
            return requestId(config);
        }
        List<AiProviderConfig> configs = providerConfigRepository
                .findByTypeAndOnlineTrueAndDeletedFalseOrderBySortOrderAscIdAsc(type);
        if (hint != null && !hint.isBlank()) {
            for (AiProviderConfig config : configs) {
                if (matches(config.getName(), hint)
                        || matches(config.getVendor(), hint)
                        || matches(config.getModelName(), hint)
                        || matches(config.getProviderImpl(), hint)) {
                    return requestId(config);
                }
            }
        }
        return configs.stream()
                .filter(config -> !"mock".equalsIgnoreCase(config.getProviderImpl()))
                .map(AiCreationWorkflowService::requestId)
                .findFirst()
                .orElse(null);
    }

    private Long resolveSkillId(Long requestedId, SkillType type, String context) {
        if (requestedId != null) {
            Skill skill = skillRepository.findById(requestedId)
                    .orElseThrow(() -> new BizException(
                            ErrorCode.BAD_REQUEST, "所选创作线路不存在"));
            if (!skill.isOnline() || skill.getType() != type) {
                throw new BizException(ErrorCode.BAD_REQUEST,
                        "所选创作线路未启用或与生成类型不匹配");
            }
            return skill.getId();
        }
        if (context == null || context.isBlank()) return null;
        Skill best = null;
        int bestScore = 0;
        for (Skill skill : skillRepository.findByStatusAndTypeOrderBySortOrderAscIdAsc(1, type)) {
            int score = CreativeStyleMatcher.score(skill, context);
            if (score > bestScore) {
                bestScore = score;
                best = skill;
            }
        }
        return best == null ? null : best.getId();
    }

    private String hintFor(List<AiWorkflowStepPlan> steps, String type) {
        return steps.stream()
                .filter(step -> type.equalsIgnoreCase(step.type()))
                .map(AiWorkflowStepPlan::providerHint)
                .filter(value -> value != null && !value.isBlank())
                .findFirst()
                .orElse(null);
    }

    private String skillContextFor(List<AiWorkflowStepPlan> steps,
                                   String type,
                                   String inputMessage) {
        return steps.stream()
                .filter(step -> type.equalsIgnoreCase(step.type()))
                .map(step -> String.join(" ",
                        inputMessage == null ? "" : inputMessage,
                        step.prompt() == null ? "" : step.prompt(),
                        step.skillHint() == null ? "" : step.skillHint()))
                .findFirst()
                .orElse(inputMessage);
    }

    private List<AiWorkflowStepPlan> normalizeSteps(List<AiWorkflowStepPlan> steps) {
        if (steps == null) return List.of();
        List<AiWorkflowStepPlan> result = new ArrayList<>();
        Set<String> keys = new HashSet<>();
        Set<String> imageSources = new HashSet<>();
        for (int i = 0; i < steps.size(); i++) {
            AiWorkflowStepPlan step = steps.get(i);
            if (step == null || step.type() == null) continue;
            String type = step.type().toUpperCase();
            if (!Set.of("CREATE_IMAGE", "CREATE_VIDEO", "CREATE_AUDIO",
                    "QUERY_WALLET", "QUERY_ORDER", "QUERY_TASK",
                    "SELECT_RECENT_WORK").contains(type)) continue;
            if ("QUERY_TASK".equals(type)
                    && isBlank(step.taskNo())
                    && (isBlank(step.taskFrom()) || !keys.contains(step.taskFrom()))) {
                continue;
            }
            if ("CREATE_VIDEO".equals(type)) {
                if (!isBlank(step.referenceFrom())) {
                    String source = step.referenceFrom()
                            .replace(".resourceUrl", "")
                            .replace(".resultUrl", "");
                    if (!imageSources.contains(source)) {
                        throw new BizException(ErrorCode.BAD_REQUEST,
                                "视频步骤引用了不存在的图片结果");
                    }
                } else if (imageSources.isEmpty()) {
                    throw new BizException(ErrorCode.BAD_REQUEST,
                            "视频步骤缺少图片参考，请先生成图片或选择最近作品");
                }
            }
            String key = step.key() == null || step.key().isBlank()
                    ? type.toLowerCase() + "_" + (i + 1) : step.key();
            while (keys.contains(key)) key = key + "_" + (i + 1);
            List<String> validDependencies = step.dependsOn() == null
                    ? List.of()
                    : step.dependsOn().stream().filter(keys::contains).distinct().toList();
            result.add(new AiWorkflowStepPlan(
                    key, type, validDependencies,
                    step.prompt(), step.negativePrompt(), normalizeDuration(step.durationSeconds()),
                    step.referenceFrom(), step.taskNo(), step.taskFrom(), step.voiceCode(),
                    step.language(), step.speed(), step.format(), step.providerHint(),
                    step.skillHint(), step.workId(), step.workType(), step.keyword()
            ));
            keys.add(key);
            if ("CREATE_IMAGE".equals(type) || "SELECT_RECENT_WORK".equals(type)) {
                imageSources.add(key);
            }
        }
        return result;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private Integer normalizeDuration(Integer duration) {
        return duration == null ? null : Math.max(1, Math.min(10, duration));
    }

    private AiWorkflowStepPlan readStep(String json) {
        try {
            return objectMapper.readValue(json, AiWorkflowStepPlan.class);
        } catch (Exception e) {
            throw new BizException(ErrorCode.BAD_REQUEST, "工作流步骤配置损坏");
        }
    }

    private List<String> readDependencies(String json) {
        try {
            if (json == null || json.isBlank()) return List.of();
            return objectMapper.readValue(json, objectMapper.getTypeFactory()
                    .constructCollectionType(List.class, String.class));
        } catch (Exception e) {
            return List.of();
        }
    }

    private int estimateCredits(List<AiWorkflowStepPlan> steps) {
        int generation = settingService.getSettings().generationCostCredits();
        long count = steps.stream().filter(step -> step.type().startsWith("CREATE_")).count();
        return (int) (generation * count);
    }

    private boolean isTerminal(AiWorkflowStatus status) {
        return status == AiWorkflowStatus.SUCCEEDED || status == AiWorkflowStatus.FAILED
                || status == AiWorkflowStatus.CANCELED;
    }

    private AiWorkflowResponse response(AiCreationWorkflow workflow) {
        List<AiWorkflowStepResponse> steps = steps(workflow).stream().map(step -> {
            AiWorkflowStepPlan plan = safeRead(step.getInputJson());
            return new AiWorkflowStepResponse(
                    step.getStepNo(), step.getStepKey(), step.getStepType().name(),
                    stepTypeLabel(step.getStepType()), step.getStatus().name(),
                    readDependencies(step.getDependsOnJson()),
                    plan == null ? null : plan.prompt(), plan == null ? null : plan.negativePrompt(),
                    plan == null ? null : plan.durationSeconds(), step.getRelatedTaskId(),
                    step.getOutputJson(), step.getErrorMsg());
        }).toList();
        return new AiWorkflowResponse(
                workflow.getWorkflowNo(), workflow.getTitle(), workflow.getStatus().name(),
                workflow.getEstimatedCredits(), workflow.getOrderId(),
                workflow.getStatus() == AiWorkflowStatus.WAITING_CONFIRMATION,
                workflow.getErrorMsg(), steps, workflow.getImageTaskId(), workflow.getImageResultUrl(),
                workflow.getWalletSnapshotJson(), workflow.getAudioTaskId(), workflow.getAudioResultUrl(),
                workflow.getVideoTaskId(), workflow.getVideoResultUrl(),
                providerName(workflow.getImageProviderConfigId()),
                skillName(workflow.getImageSkillId()),
                providerName(workflow.getVideoProviderConfigId()),
                skillName(workflow.getVideoSkillId()),
                providerName(workflow.getAudioProviderConfigId()),
                skillName(workflow.getAudioSkillId()),
                workflow.getErrorMsg(), workflow.getCreatedAt(), workflow.getUpdatedAt());
    }

    private AiWorkflowStepPlan safeRead(String json) {
        try {
            return objectMapper.readValue(json, AiWorkflowStepPlan.class);
        } catch (Exception e) {
            return null;
        }
    }

    private String stepTypeLabel(AiWorkflowStepType type) {
        return switch (type) {
            case CREATE_IMAGE -> "生成图片";
            case CREATE_VIDEO -> "生成视频";
            case CREATE_AUDIO -> "生成音频";
            case QUERY_WALLET -> "查询钱包";
            case QUERY_ORDER -> "查询订单";
            case QUERY_TASK -> "查询任务";
            case SELECT_RECENT_WORK -> "选择最近作品";
        };
    }

    private static Long requestId(AiProviderConfig config) {
        return config.getId();
    }

    private static boolean matches(String value, String keyword) {
        return value != null && value.toLowerCase().contains(keyword.toLowerCase());
    }

    private static boolean contains(String value, String keyword) {
        return value != null && value.toLowerCase().contains(keyword.toLowerCase());
    }

    private String providerName(Long id) {
        return id == null ? null : providerConfigRepository.findByIdAndDeletedFalse(id)
                .map(AiProviderConfig::getName)
                .orElse(null);
    }

    private String skillName(Long id) {
        return id == null ? null : skillRepository.findById(id)
                .map(Skill::getName)
                .orElse(null);
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "工作流数据序列化失败");
        }
    }
}
