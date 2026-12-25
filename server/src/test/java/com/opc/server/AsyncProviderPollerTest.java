package com.opc.server;

import com.opc.server.ai.AiProvider;
import com.opc.server.ai.AiProviderRouter;
import com.opc.server.ai.AiTaskRequest;
import com.opc.server.ai.AiTaskResult;
import com.opc.server.ai.ConfigAwareAiProvider;
import com.opc.server.ai.ProgressListener;
import com.opc.server.ai.ProviderNames;
import com.opc.server.ai.ProviderRuntimeConfig;
import com.opc.server.ai.ProviderTestResult;
import com.opc.server.entity.AiProviderConfig;
import com.opc.server.entity.AiTask;
import com.opc.server.entity.enums.TaskStatus;
import com.opc.server.harness.AsyncProviderPoller;
import com.opc.server.harness.HarnessProperties;
import com.opc.server.harness.TaskStateService;
import com.opc.server.harness.VideoFallbackService;
import com.opc.server.repository.AiProviderConfigRepository;
import com.opc.server.repository.AiTaskRepository;
import com.opc.server.storage.GeneratedMediaLocalizer;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AsyncProviderPollerTest {

    @Test
    void strictRouteFailsWhenRealProviderIsNotRegistered() {
        AiProviderRouter router = new AiProviderRouter(List.of());
        assertThat(router.routeStrict(ProviderNames.VOLCENGINE_VIDEO)).isEmpty();
    }

    @Test
    void pollsRunningProviderTaskAndMarksSuccess() {
        AiTaskRepository repository = mock(AiTaskRepository.class);
        AiProviderConfigRepository providerConfigRepository =
                mock(AiProviderConfigRepository.class);
        TaskStateService stateService = mock(TaskStateService.class);
        HarnessProperties properties = new HarnessProperties();
        properties.setAsyncPollBatchSize(10);

        AiTask task = AiTask.builder()
                .taskNo("task-async-1")
                .status(TaskStatus.RUNNING)
                .provider(ProviderNames.VOLCENGINE_VIDEO)
                .providerTaskId("provider-job-1")
                .deleted(false)
                .build();
        task.setId(7L);

        AiProvider provider = new AiProvider() {
            @Override
            public String getName() {
                return ProviderNames.VOLCENGINE_VIDEO;
            }

            @Override
            public AiTaskResult submit(AiTaskRequest request, ProgressListener listener) {
                return AiTaskResult.fail("not used");
            }

            @Override
            public AiTaskResult query(String providerTaskId) {
                return AiTaskResult.ok(
                        providerTaskId,
                        "https://cdn.example/video.mp4",
                        null,
                        "{}",
                        10L);
            }
        };

        AiProviderRouter router = new AiProviderRouter(List.of(provider));
        GeneratedMediaLocalizer localizer = mock(GeneratedMediaLocalizer.class);
        when(localizer.localize(any(AiTaskResult.class), any(), any()))
                .thenAnswer(invocation -> invocation.getArgument(0));
        AsyncProviderPoller poller = new AsyncProviderPoller(
                repository, providerConfigRepository, router, stateService, properties, localizer,
                mock(VideoFallbackService.class));

        when(repository.findRunningAsyncTasks(eq(TaskStatus.RUNNING), any(Pageable.class)))
                .thenReturn(List.of(task));

        poller.pollProviderTasks();

        verify(stateService).markSuccess(eq(7L), any(AiTaskResult.class));
    }

    @Test
    void pollsAsyncTaskUsingPersistedProviderConfig() {
        AiTaskRepository taskRepository = mock(AiTaskRepository.class);
        AiProviderConfigRepository providerConfigRepository =
                mock(AiProviderConfigRepository.class);
        TaskStateService stateService = mock(TaskStateService.class);
        GeneratedMediaLocalizer localizer = mock(GeneratedMediaLocalizer.class);
        when(localizer.localize(any(AiTaskResult.class), any(), any()))
                .thenAnswer(invocation -> invocation.getArgument(0));
        HarnessProperties properties = new HarnessProperties();
        properties.setAsyncPollBatchSize(10);

        AiProviderConfig config = AiProviderConfig.builder()
                .name("Database video")
                .type("VIDEO")
                .providerImpl(ProviderNames.ALIYUN_VIDEO)
                .modelName("kling/model")
                .baseUrl("http://provider.example")
                .apiKey("database-key")
                .timeoutSeconds(45)
                .deleted(false)
                .build();
        config.setId(34L);
        AiTask task = AiTask.builder()
                .taskNo("task-configured-async")
                .status(TaskStatus.RUNNING)
                .provider(ProviderNames.ALIYUN_VIDEO)
                .providerTaskId("provider-job-2")
                .providerConfigId(34L)
                .deleted(false)
                .build();
        task.setId(8L);
        when(providerConfigRepository.findByIdAndDeletedFalse(34L))
                .thenReturn(Optional.of(config));
        when(taskRepository.findRunningAsyncTasks(eq(TaskStatus.RUNNING), any(Pageable.class)))
                .thenReturn(List.of(task));

        ConfigAwareAiProvider provider = new ConfigAwareAiProvider() {
            @Override
            public String getName() {
                return ProviderNames.ALIYUN_VIDEO;
            }

            @Override
            public boolean isAvailable() {
                return false;
            }

            @Override
            public boolean isAvailable(ProviderRuntimeConfig runtime) {
                return "database-key".equals(runtime.apiKey());
            }

            @Override
            public AiTaskResult submit(AiTaskRequest request, ProgressListener listener) {
                return AiTaskResult.fail("not used");
            }

            @Override
            public AiTaskResult submit(ProviderRuntimeConfig runtime,
                                       AiTaskRequest request,
                                       ProgressListener listener) {
                return AiTaskResult.fail("not used");
            }

            @Override
            public AiTaskResult query(ProviderRuntimeConfig runtime, String providerTaskId) {
                return AiTaskResult.ok(providerTaskId, "https://cdn.example/configured.mp4",
                        null, "{}", 10L);
            }

            @Override
            public ProviderTestResult test(ProviderRuntimeConfig runtime, String prompt) {
                return new ProviderTestResult(true, 0, 0L, null, null, null, false, "ok");
            }
        };

        AsyncProviderPoller poller = new AsyncProviderPoller(
                taskRepository,
                providerConfigRepository,
                new AiProviderRouter(List.of(provider)),
                stateService,
                properties,
                localizer,
                mock(VideoFallbackService.class));

        poller.pollProviderTasks();

        verify(stateService).markSuccess(eq(8L), any(AiTaskResult.class));
    }

    @Test
    void queryFailureUsesVideoFallbackBeforeMarkingFailed() {
        AiTaskRepository repository = mock(AiTaskRepository.class);
        AiProviderConfigRepository providerConfigRepository =
                mock(AiProviderConfigRepository.class);
        TaskStateService stateService = mock(TaskStateService.class);
        VideoFallbackService fallbackService = mock(VideoFallbackService.class);
        GeneratedMediaLocalizer localizer = mock(GeneratedMediaLocalizer.class);
        HarnessProperties properties = new HarnessProperties();
        properties.setAsyncPollBatchSize(10);

        AiProviderConfig config = AiProviderConfig.builder()
                .name("Database video")
                .type("VIDEO")
                .providerImpl(ProviderNames.ALIYUN_VIDEO)
                .modelName("kling/model")
                .baseUrl("http://provider.example")
                .apiKey("database-key")
                .timeoutSeconds(45)
                .deleted(false)
                .build();
        config.setId(35L);
        AiTask task = AiTask.builder()
                .taskNo("task-fallback-video")
                .type(com.opc.server.entity.enums.TaskType.IMAGE_TO_VIDEO)
                .status(TaskStatus.RUNNING)
                .provider(ProviderNames.ALIYUN_VIDEO)
                .providerTaskId("provider-job-3")
                .providerConfigId(35L)
                .deleted(false)
                .build();
        task.setId(9L);
        when(providerConfigRepository.findByIdAndDeletedFalse(35L))
                .thenReturn(Optional.of(config));
        when(repository.findRunningAsyncTasks(eq(TaskStatus.RUNNING), any(Pageable.class)))
                .thenReturn(List.of(task));

        ConfigAwareAiProvider provider = new ConfigAwareAiProvider() {
            @Override
            public String getName() {
                return ProviderNames.ALIYUN_VIDEO;
            }

            @Override
            public boolean isAvailable() {
                return true;
            }

            @Override
            public boolean isAvailable(ProviderRuntimeConfig runtime) {
                return true;
            }

            @Override
            public AiTaskResult submit(AiTaskRequest request, ProgressListener listener) {
                return AiTaskResult.fail("not used");
            }

            @Override
            public AiTaskResult submit(ProviderRuntimeConfig runtime,
                                       AiTaskRequest request,
                                       ProgressListener listener) {
                return AiTaskResult.fail("not used");
            }

            @Override
            public AiTaskResult query(ProviderRuntimeConfig runtime, String providerTaskId) {
                return AiTaskResult.fail("InvalidParameter: The product is not activated");
            }

            @Override
            public ProviderTestResult test(ProviderRuntimeConfig runtime, String prompt) {
                return new ProviderTestResult(true, 0, 0L, null, null, null, false, "ok");
            }
        };
        when(fallbackService.tryFallback(
                task, config, "InvalidParameter: The product is not activated"))
                .thenReturn(true);
        AsyncProviderPoller poller = new AsyncProviderPoller(
                repository,
                providerConfigRepository,
                new AiProviderRouter(List.of(provider)),
                stateService,
                properties,
                localizer,
                fallbackService);

        poller.pollProviderTasks();

        verify(fallbackService).tryFallback(
                task, config, "InvalidParameter: The product is not activated");
        verify(stateService, org.mockito.Mockito.never())
                .markFailed(eq(9L), any());
    }
}
