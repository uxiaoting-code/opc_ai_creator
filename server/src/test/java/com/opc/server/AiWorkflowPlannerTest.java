package com.opc.server;

import com.opc.server.ai.langchain.AiWorkflowPlanner;
import com.opc.server.ai.langchain.ChatModelFactory;
import com.opc.server.ai.langchain.MockChatModel;
import com.opc.server.ai.langchain.ResolvedChatModel;
import com.opc.server.dto.AiWorkflowPlan;
import com.opc.server.dto.AiWorkflowPlanRequest;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AiWorkflowPlannerTest {

    @Test
    void respectsUserOrderAndMediaDependency() {
        ObjectMapper mapper = new ObjectMapper();
        ChatModelFactory factory = mock(ChatModelFactory.class);
        when(factory.resolve(ArgumentMatchers.any())).thenReturn(
                new ResolvedChatModel(new MockChatModel(mapper), "mock", "mock", true));
        AiWorkflowPlanner planner = new AiWorkflowPlanner(factory, mapper);

        AiWorkflowPlan plan = planner.plan(new AiWorkflowPlanRequest(
                "先查钱包，再生成图片，最后用这张图生成1秒视频",
                null, null, null, null, null, null, null, null, null));

        assertThat(plan.steps()).extracting(s -> s.type())
                .containsExactly("QUERY_WALLET", "CREATE_IMAGE", "CREATE_VIDEO");
        assertThat(plan.steps().get(1).dependsOn()).contains("wallet");
        assertThat(plan.steps().get(2).dependsOn()).contains("image");
        assertThat(plan.steps().get(2).durationSeconds()).isEqualTo(1);
        assertThat(plan.steps().get(2).referenceFrom()).isEqualTo("image.resultUrl");
    }

    @Test
    void supportsOrderAndAudioQueries() {
        ObjectMapper mapper = new ObjectMapper();
        ChatModelFactory factory = mock(ChatModelFactory.class);
        when(factory.resolve(ArgumentMatchers.any())).thenReturn(
                new ResolvedChatModel(new MockChatModel(mapper), "mock", "mock", true));
        AiWorkflowPlanner planner = new AiWorkflowPlanner(factory, mapper);

        AiWorkflowPlan plan = planner.plan(new AiWorkflowPlanRequest(
                "生成一张图片，查一下当前订单要求，另外生成一段配音音频",
                null, null, null, null, null, null, null, null, null));

        assertThat(plan.steps()).extracting(s -> s.type())
                .contains("CREATE_IMAGE", "QUERY_ORDER", "CREATE_AUDIO");
    }

    @Test
    void selectedRecentWorkBecomesVideoReferenceStep() {
        ObjectMapper mapper = new ObjectMapper();
        ChatModelFactory factory = mock(ChatModelFactory.class);
        when(factory.resolve(ArgumentMatchers.any())).thenReturn(
                new ResolvedChatModel(new MockChatModel(mapper), "mock", "mock", true));
        AiWorkflowPlanner planner = new AiWorkflowPlanner(factory, mapper);

        AiWorkflowPlan plan = planner.plan(new AiWorkflowPlanRequest(
                "用最近作品做个1秒视频，顺便查一下余额",
                null, null, null,
                null, null, null, null, null, null, 42L, null));

        assertThat(plan.steps()).extracting(s -> s.type())
                .contains("SELECT_RECENT_WORK", "CREATE_VIDEO", "QUERY_WALLET");
        assertThat(plan.steps()).extracting(s -> s.type())
                .doesNotContain("CREATE_IMAGE");
        var reference = plan.steps().stream()
                .filter(step -> step.type().equals("SELECT_RECENT_WORK"))
                .findFirst().orElseThrow();
        var video = plan.steps().stream()
                .filter(step -> step.type().equals("CREATE_VIDEO"))
                .findFirst().orElseThrow();
        assertThat(reference.workId()).isEqualTo(42L);
        assertThat(video.dependsOn()).contains(reference.key());
        assertThat(video.referenceFrom()).isEqualTo(reference.key() + ".resourceUrl");
    }

    @Test
    void basedOnThisVideoRequestReusesExistingImage() {
        ObjectMapper mapper = new ObjectMapper();
        ChatModelFactory factory = mock(ChatModelFactory.class);
        when(factory.resolve(ArgumentMatchers.any())).thenReturn(
                new ResolvedChatModel(new MockChatModel(mapper), "mock", "mock", true));
        AiWorkflowPlanner planner = new AiWorkflowPlanner(factory, mapper);

        AiWorkflowPlan plan = planner.plan(new AiWorkflowPlanRequest(
                "基于这个生产一个一秒的视频",
                null, null, null, null, null, null, null,
                null, null, 42L, null, 1));

        assertThat(plan.steps()).extracting(s -> s.type())
                .containsExactly("SELECT_RECENT_WORK", "CREATE_VIDEO");
        assertThat(plan.steps().get(1).referenceFrom())
                .isEqualTo("reference_work.resourceUrl");
    }

    @Test
    void removesRedundantImageStepFromRealModelPlanWhenReferenceIsExplicit() {
        ObjectMapper mapper = new ObjectMapper();
        ChatModel model = new ChatModel() {
            @Override
            public ChatResponse doChat(ChatRequest request) {
                return ChatResponse.builder()
                        .aiMessage(AiMessage.from("""
                                {
                                  "title": "基于现有图片生成视频",
                                  "steps": [
                                    {
                                      "key": "image",
                                      "type": "CREATE_IMAGE",
                                      "dependsOn": [],
                                      "prompt": "重新生成一张底图"
                                    },
                                    {
                                      "key": "video",
                                      "type": "CREATE_VIDEO",
                                      "dependsOn": ["image"],
                                      "prompt": "镜头缓慢推进",
                                      "durationSeconds": 1,
                                      "referenceFrom": "image.resultUrl"
                                    }
                                  ]
                                }
                                """))
                        .build();
            }
        };
        ChatModelFactory factory = mock(ChatModelFactory.class);
        when(factory.resolve(ArgumentMatchers.any())).thenReturn(
                new ResolvedChatModel(model, "openai-compatible", "test-model", false));
        AiWorkflowPlanner planner = new AiWorkflowPlanner(factory, mapper);

        AiWorkflowPlan plan = planner.plan(new AiWorkflowPlanRequest(
                "基于这个生产一个一秒的视频",
                null, null, null, null, null, null, null,
                null, null, 42L, null, 1));

        assertThat(plan.steps()).extracting(step -> step.type())
                .containsExactly("SELECT_RECENT_WORK", "CREATE_VIDEO");
        assertThat(plan.steps().get(1).dependsOn()).containsExactly("reference_work");
        assertThat(plan.steps().get(1).referenceFrom())
                .isEqualTo("reference_work.resourceUrl");
    }
}
