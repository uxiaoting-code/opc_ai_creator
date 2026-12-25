package com.opc.server;

import com.opc.server.ai.AiProvider;
import com.opc.server.ai.AiProviderRouter;
import com.opc.server.ai.AiTaskRequest;
import com.opc.server.ai.AiTaskResult;
import com.opc.server.ai.ProgressListener;
import com.opc.server.ai.ProviderNames;
import com.opc.server.entity.AiProviderConfig;
import com.opc.server.entity.AiTask;
import com.opc.server.entity.enums.TaskStatus;
import com.opc.server.entity.enums.TaskType;
import com.opc.server.harness.AiTaskRequestFactory;
import com.opc.server.harness.TaskStateService;
import com.opc.server.harness.VideoFallbackService;
import com.opc.server.repository.SkillRepository;
import com.opc.server.storage.GeneratedMediaLocalizer;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class VideoFallbackServiceTest {

    @Test
    void failedRealVideoTaskIsCompletedByLocalReferenceVideo() {
        AiProviderRouter router = mock(AiProviderRouter.class);
        TaskStateService stateService = mock(TaskStateService.class);
        GeneratedMediaLocalizer localizer = mock(GeneratedMediaLocalizer.class);
        SkillRepository skillRepository = mock(SkillRepository.class);
        AiTaskRequestFactory requestFactory = mock(AiTaskRequestFactory.class);
        ObjectMapper objectMapper = new ObjectMapper();

        AiProvider mockProvider = new AiProvider() {
            @Override
            public String getName() {
                return ProviderNames.MOCK;
            }

            @Override
            public boolean isAvailable() {
                return true;
            }

            @Override
            public AiTaskResult submit(AiTaskRequest request, ProgressListener listener) {
                listener.onProgress(100);
                return AiTaskResult.ok(
                        "/upload/fallback.mp4",
                        "/upload/fallback.png",
                        "{\"mock\":true,\"width\":640,\"height\":640,\"durationSec\":3}",
                        120L);
            }
        };
        when(router.route(ProviderNames.MOCK)).thenReturn(mockProvider);
        when(requestFactory.build(any(), any(), any()))
                .thenReturn(new AiTaskRequest(
                        "task-fallback-1",
                        TaskType.IMAGE_TO_VIDEO,
                        "slow push in",
                        null,
                        "/upload/reference.png",
                        "motion_v1",
                        "kling/model",
                        20,
                        7.0,
                        640,
                        640,
                        null,
                        0,
                        Map.of("durationSeconds", 3)));
        when(localizer.localize(any(AiTaskResult.class), eq(TaskType.IMAGE_TO_VIDEO), eq("task-fallback-1")))
                .thenAnswer(invocation -> invocation.getArgument(0));

        VideoFallbackService service = new VideoFallbackService(
                router,
                stateService,
                localizer,
                requestFactory,
                skillRepository,
                objectMapper);
        AiTask task = AiTask.builder()
                .taskNo("task-fallback-1")
                .type(TaskType.IMAGE_TO_VIDEO)
                .status(TaskStatus.RUNNING)
                .provider(ProviderNames.ALIYUN_VIDEO)
                .deleted(false)
                .build();
        task.setId(77L);
        AiProviderConfig config = AiProviderConfig.builder()
                .name("Kling")
                .providerImpl(ProviderNames.ALIYUN_VIDEO)
                .modelName("kling/model")
                .deleted(false)
                .build();

        boolean handled = service.tryFallback(
                task,
                config,
                "InvalidParameter: The product is not activated");

        assertThat(handled).isTrue();
        ArgumentCaptor<AiTaskResult> resultCaptor =
                ArgumentCaptor.forClass(AiTaskResult.class);
        verify(stateService).markSuccess(eq(77L), resultCaptor.capture());
        AiTaskResult saved = resultCaptor.getValue();
        assertThat(saved.resultUrl()).isEqualTo("/upload/fallback.mp4");
        assertThat(saved.resultJson())
                .contains("\"fallback\":true")
                .contains("\"fallbackFrom\":\"aliyun-kling-video\"")
                .contains("The product is not activated");
    }
}
