package com.opc.server;

import com.opc.server.entity.User;
import com.opc.server.entity.Work;
import com.opc.server.entity.enums.WorkType;
import com.opc.server.repository.UserRepository;
import com.opc.server.repository.WorkRepository;
import com.opc.server.security.TokenService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.MOCK,
        properties = {
                "spring.datasource.url=jdbc:h2:mem:ai-http-test;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE",
                "spring.jpa.hibernate.ddl-auto=create-drop",
                "opc.seed.enabled=false",
                "opc.security.dev-token-enabled=false",
                "opc.ai.langchain.mode=mock"
        })
@AutoConfigureMockMvc
class AiControllerIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private WorkRepository workRepository;
    @Autowired private TokenService tokenService;

    private String token;

    @BeforeEach
    void setUp() {
        User user = userRepository.findByUsernameAndDeletedFalse("ai-http-user")
                .orElseGet(() -> userRepository.save(User.builder()
                        .username("ai-http-user")
                        .password("x")
                        .nickname("AI 接口测试")
                        .role("USER")
                        .credits(100)
                        .status(1)
                        .deleted(false)
                        .build()));
        token = tokenService.issue(user.getId(), user.getUsername());
    }

    @Test
    void optimizesPromptAndReturnsHistory() throws Exception {
        String body = """
                {"mediaType":"IMAGE","prompt":"香水商品主图，清爽一点"}
                """;

        String response = mockMvc.perform(post("/api/ai/prompt/optimize")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.prompt").isNotEmpty())
                .andExpect(jsonPath("$.data.mock").value(true))
                .andReturn().getResponse().getContentAsString();

        String sessionNo = tools.jackson.databind.json.JsonMapper.builder().build()
                .readTree(response).path("data").path("sessionNo").asText();

        mockMvc.perform(get("/api/ai/chat/{sessionNo}", sessionNo)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.messages.length()").value(2))
                .andExpect(jsonPath("$.data.messages[0].role").value("USER"))
                .andExpect(jsonPath("$.data.messages[1].role").value("ASSISTANT"));
    }

    @Test
    void assistantOptionsExposeModelsAndRecentContent() throws Exception {
        mockMvc.perform(get("/api/ai/options")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.imageModels").isArray())
                .andExpect(jsonPath("$.data.videoModels").isArray())
                .andExpect(jsonPath("$.data.recentWorks").isArray())
                .andExpect(jsonPath("$.data.recentOrders").isArray());
    }

    @Test
    void assistantRoutesCreationRequestToWorkflowPlan() throws Exception {
        String body = """
                {"message":"生成一张商品主图，顺便查一下余额"}
                """;

        mockMvc.perform(post("/api/ai/assistant")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.kind").value("PLAN"))
                .andExpect(jsonPath("$.data.workflow.steps").isArray())
                .andExpect(jsonPath("$.data.workflow.canRun").value(true));
    }

    @Test
    void assistantAsksUserToChooseWhenSeveralRecentWorksMatch() throws Exception {
        User user = userRepository.findByUsernameAndDeletedFalse("ai-http-user").orElseThrow();
        workRepository.save(Work.builder()
                .userId(user.getId())
                .title("紫色人物")
                .type(WorkType.IMAGE)
                .resourceUrl("/upload/purple.png")
                .prompt("紫色人物")
                .isPublic(false)
                .deleted(false)
                .build());
        workRepository.save(Work.builder()
                .userId(user.getId())
                .title("蓝色人物")
                .type(WorkType.IMAGE)
                .resourceUrl("/upload/blue.png")
                .prompt("蓝色人物")
                .isPublic(false)
                .deleted(false)
                .build());

        mockMvc.perform(post("/api/ai/assistant")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"用最近作品生成1秒视频\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.kind").value("CLARIFY"))
                .andExpect(jsonPath("$.data.candidateWorks.length()").value(2));
    }

    @Test
    void assistantReusesLatestImageForBasedOnThisVideoRequest() throws Exception {
        User user = userRepository.findByUsernameAndDeletedFalse("ai-latest-ref-user")
                .orElseGet(() -> userRepository.save(User.builder()
                        .username("ai-latest-ref-user")
                        .password("x")
                        .nickname("最近结果引用测试")
                        .role("USER")
                        .credits(100)
                        .status(1)
                        .deleted(false)
                        .build()));
        String userToken = tokenService.issue(user.getId(), user.getUsername());
        workRepository.save(Work.builder()
                .userId(user.getId())
                .title("第一张结果")
                .type(WorkType.IMAGE)
                .resourceUrl("/upload/ref-first.png")
                .prompt("第一张")
                .isPublic(false)
                .deleted(false)
                .build());
        Thread.sleep(5);
        workRepository.save(Work.builder()
                .userId(user.getId())
                .title("最新结果")
                .type(WorkType.IMAGE)
                .resourceUrl("/upload/ref-latest.png")
                .prompt("最新结果")
                .isPublic(false)
                .deleted(false)
                .build());

        mockMvc.perform(post("/api/ai/assistant")
                        .header("Authorization", "Bearer " + userToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"基于这个生产一个一秒的视频\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.kind").value("PLAN"))
                .andExpect(jsonPath("$.data.workflow.steps.length()").value(2))
                .andExpect(jsonPath("$.data.workflow.steps[0].type").value("SELECT_RECENT_WORK"))
                .andExpect(jsonPath("$.data.workflow.steps[1].type").value("CREATE_VIDEO"));
    }

    @Test
    void assistantKeepsMultiQueryRequestInChatMode() throws Exception {
        mockMvc.perform(post("/api/ai/assistant")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"查一下我最近的订单、作品和生成任务\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.kind").value("CHAT"))
                .andExpect(jsonPath("$.data.reply").isNotEmpty());
    }
}
