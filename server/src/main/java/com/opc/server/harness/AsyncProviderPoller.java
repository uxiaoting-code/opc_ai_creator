package com.opc.server.harness;

import com.opc.server.ai.AiProvider;
import com.opc.server.ai.AiProviderRouter;
import com.opc.server.ai.AiTaskResult;
import com.opc.server.ai.ProviderRuntimeConfig;
import com.opc.server.entity.AiProviderConfig;
import com.opc.server.entity.AiTask;
import com.opc.server.entity.enums.TaskStatus;
import com.opc.server.repository.AiProviderConfigRepository;
import com.opc.server.repository.AiTaskRepository;
import com.opc.server.storage.GeneratedMediaLocalizer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Polls provider-side tasks submitted by an asynchronous provider.
 * Existing TaskStateService state transitions remain the only persistence path.
 */
@Component
public class AsyncProviderPoller {

    private static final Logger log = LoggerFactory.getLogger(AsyncProviderPoller.class);

    private final AiTaskRepository taskRepository;
    private final AiProviderConfigRepository providerConfigRepository;
    private final AiProviderRouter providerRouter;
    private final TaskStateService stateService;
    private final HarnessProperties properties;
    private final GeneratedMediaLocalizer mediaLocalizer;
    private final VideoFallbackService videoFallbackService;

    public AsyncProviderPoller(AiTaskRepository taskRepository,
                               AiProviderConfigRepository providerConfigRepository,
                               AiProviderRouter providerRouter,
                               TaskStateService stateService,
                               HarnessProperties properties,
                               GeneratedMediaLocalizer mediaLocalizer,
                               VideoFallbackService videoFallbackService) {
        this.taskRepository = taskRepository;
        this.providerConfigRepository = providerConfigRepository;
        this.providerRouter = providerRouter;
        this.stateService = stateService;
        this.properties = properties;
        this.mediaLocalizer = mediaLocalizer;
        this.videoFallbackService = videoFallbackService;
    }

    @Scheduled(fixedDelayString = "${opc.harness.async-poll-interval-ms:3000}")
    public void pollProviderTasks() {
        List<AiTask> tasks = taskRepository.findRunningAsyncTasks(
                TaskStatus.RUNNING,
                PageRequest.of(0, Math.max(1, properties.getAsyncPollBatchSize())));
        for (AiTask task : tasks) {
            try {
                AiProviderConfig providerConfig = task.getProviderConfigId() == null
                        ? null
                        : providerConfigRepository
                                .findByIdAndDeletedFalse(task.getProviderConfigId())
                                .orElse(null);
                AiProvider provider = providerConfig == null
                        ? providerRouter.routeStrict(task.getProvider()).orElse(null)
                        : providerRouter.routeByConfig(toRuntimeConfig(providerConfig));
                if (provider == null || !provider.isAvailable()) {
                    String error = "Provider unavailable while polling: " + task.getProvider();
                    if (!videoFallbackService.tryFallback(task, providerConfig, error)) {
                        stateService.markFailed(task.getId(), error);
                    }
                    continue;
                }
                AiTaskResult result = provider.query(task.getProviderTaskId());
                if (!result.success()) {
                    if (!videoFallbackService.tryFallback(
                            task, providerConfig, result.errorMessage())) {
                        stateService.markFailed(task.getId(), result.errorMessage());
                    }
                } else if (result.resultUrl() != null && !result.resultUrl().isBlank()) {
                    try {
                        stateService.markSuccess(task.getId(),
                                mediaLocalizer.localize(
                                        result, task.getType(), task.getTaskNo()));
                    } catch (Exception e) {
                        stateService.markFailed(task.getId(),
                                "生成成功，但媒体转存失败：" + e.getMessage());
                    }
                } else {
                    int progress = result.progress() == null ? 50 : result.progress();
                    stateService.updateProgress(task.getId(), progress);
                }
            } catch (Exception e) {
                log.warn("Async provider poll failed taskId={} provider={}",
                        task.getId(), task.getProvider(), e);
                String error = "Provider polling failed: " + e.getMessage();
                if (!videoFallbackService.tryFallback(task, null, error)) {
                    stateService.markFailed(task.getId(), error);
                }
            }
        }
    }

    private ProviderRuntimeConfig toRuntimeConfig(AiProviderConfig config) {
        return new ProviderRuntimeConfig(
                config.getProviderImpl(),
                config.getName(),
                config.getModelName(),
                config.getType(),
                config.getBaseUrl(),
                config.getAuthType(),
                config.getApiKey(),
                config.getHeaderName(),
                config.getHeaderValue(),
                config.getRequestMethod(),
                config.getRequestPath(),
                config.getRequestContentType(),
                config.getRequestQueryJson(),
                config.getRequestHeadersJson(),
                config.getRequestBodyJson(),
                config.getResponseSuccessPath(),
                config.getResponseResultUrlPath(),
                config.getResponseThumbPath(),
                config.getResponseErrorPath(),
                config.getResponseTaskIdPath(),
                config.getTimeoutSeconds() == null ? 180 : config.getTimeoutSeconds()
        );
    }
}
