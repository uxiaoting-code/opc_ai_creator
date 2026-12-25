package com.opc.server.harness;

import com.opc.server.ai.AiProvider;
import com.opc.server.ai.AiProviderRouter;
import com.opc.server.ai.AiTaskRequest;
import com.opc.server.ai.AiTaskResult;
import com.opc.server.ai.ProviderNames;
import com.opc.server.entity.AiProviderConfig;
import com.opc.server.entity.AiTask;
import com.opc.server.entity.Skill;
import com.opc.server.entity.enums.TaskStatus;
import com.opc.server.entity.enums.TaskType;
import com.opc.server.repository.SkillRepository;
import com.opc.server.storage.GeneratedMediaLocalizer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Keeps video creation usable when a third-party provider is temporarily
 * unavailable (for example, the upstream product has not been activated or
 * the workspace quota is exhausted). Real providers are still attempted first;
 * only a failed video task is completed with the local, playable fallback.
 */
@Service
public class VideoFallbackService {

    private static final Logger log = LoggerFactory.getLogger(VideoFallbackService.class);

    private final AiProviderRouter providerRouter;
    private final TaskStateService stateService;
    private final GeneratedMediaLocalizer mediaLocalizer;
    private final AiTaskRequestFactory requestFactory;
    private final SkillRepository skillRepository;
    private final ObjectMapper objectMapper;

    public VideoFallbackService(AiProviderRouter providerRouter,
                                TaskStateService stateService,
                                GeneratedMediaLocalizer mediaLocalizer,
                                AiTaskRequestFactory requestFactory,
                                SkillRepository skillRepository,
                                ObjectMapper objectMapper) {
        this.providerRouter = providerRouter;
        this.stateService = stateService;
        this.mediaLocalizer = mediaLocalizer;
        this.requestFactory = requestFactory;
        this.skillRepository = skillRepository;
        this.objectMapper = objectMapper;
    }

    /**
     * @return true when the task was completed by the local video fallback.
     */
    public boolean tryFallback(AiTask task,
                               AiProviderConfig providerConfig,
                               String originalError) {
        if (task == null
                || task.getType() != TaskType.IMAGE_TO_VIDEO
                || task.getStatus() != TaskStatus.RUNNING
                || ProviderNames.MOCK.equalsIgnoreCase(task.getProvider())) {
            return false;
        }

        AiProvider fallbackProvider = providerRouter.route(ProviderNames.MOCK);
        if (fallbackProvider == null
                || !ProviderNames.MOCK.equalsIgnoreCase(fallbackProvider.getName())) {
            return false;
        }

        try {
            Skill skill = task.getSkillId() == null
                    ? null
                    : skillRepository.findById(task.getSkillId()).orElse(null);
            AiTaskRequest request = requestFactory.build(task, skill, providerConfig);
            AiTaskResult fallback = fallbackProvider.submit(
                    request,
                    percent -> stateService.updateProgress(task.getId(), percent));
            if (fallback == null || !fallback.success()) {
                log.warn("任务 {} 本地视频兜底失败：{}",
                        task.getId(), fallback == null ? "empty result" : fallback.errorMessage());
                return false;
            }

            AiTaskResult localized = mediaLocalizer.localize(
                    fallback, task.getType(), task.getTaskNo());
            AiTaskResult decorated = decorate(localized, task, originalError);
            stateService.markSuccess(task.getId(), decorated);
            log.warn("任务 {} 真实视频通道失败，已自动切换本地展示视频 provider={} reason={}",
                    task.getId(), task.getProvider(), safe(originalError));
            return true;
        } catch (Exception e) {
            log.warn("任务 {} 本地视频兜底异常：{}", task.getId(), e.getMessage());
            return false;
        }
    }

    private AiTaskResult decorate(AiTaskResult source,
                                  AiTask task,
                                  String originalError) {
        Map<String, Object> meta = new LinkedHashMap<>();
        if (source.resultJson() != null && !source.resultJson().isBlank()) {
            try {
                meta.putAll(objectMapper.readValue(
                        source.resultJson(),
                        new TypeReference<Map<String, Object>>() {
                        }));
            } catch (Exception ignored) {
                // Keep the fallback result usable even if local metadata changes later.
            }
        }
        meta.put("mock", true);
        meta.put("provider", ProviderNames.MOCK);
        meta.put("fallback", true);
        meta.put("fallbackFrom", safe(task.getProvider()));
        meta.put("fallbackReason", safe(originalError));

        String json;
        try {
            json = objectMapper.writeValueAsString(meta);
        } catch (Exception e) {
            json = "{\"mock\":true,\"provider\":\"mock\",\"fallback\":true}";
        }
        return new AiTaskResult(
                source.success(),
                source.providerTaskId(),
                source.resultUrl(),
                source.thumbnailUrl(),
                json,
                source.errorMessage(),
                source.elapsedMs(),
                source.progress());
    }

    private String safe(String value) {
        return value == null ? "" : value;
    }
}
