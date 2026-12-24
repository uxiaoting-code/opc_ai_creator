package com.opc.server;

import com.opc.server.entity.User;
import com.opc.server.entity.MarketOrder;
import com.opc.server.entity.OrderAcceptance;
import com.opc.server.entity.enums.AcceptanceStatus;
import com.opc.server.entity.enums.MarketOrderStatus;
import com.opc.server.repository.MarketOrderRepository;
import com.opc.server.repository.OrderAcceptanceRepository;
import com.opc.server.repository.UserRepository;
import com.opc.server.security.TokenService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:agent-skill-test;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "opc.seed.enabled=true",
        "opc.security.dev-token-enabled=false",
        "opc.mcp.deepwiki-enabled=false"
})
@AutoConfigureMockMvc
class AgentSkillIntegrationTest {
    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired UserRepository userRepository;
    @Autowired TokenService tokenService;
    @Autowired MarketOrderRepository marketOrderRepository;
    @Autowired OrderAcceptanceRepository acceptanceRepository;

    @Test
    void listsRunsAndConfirmsOrderVisualDirector() throws Exception {
        User user = userRepository.findByUsernameAndDeletedFalse("demo").orElseThrow();
        String appToken = tokenService.issue(user.getId(), user.getUsername());

        String list = mockMvc.perform(get("/api/ai/skills")
                        .header("Authorization", "Bearer " + appToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(objectMapper.readTree(list).path("data").toString())
                .contains("order-visual-director", "商单视觉导演");

        String run = mockMvc.perform(post("/api/ai/skills/order-visual-director/run")
                        .header("Authorization", "Bearer " + appToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"message":"根据当前需求设计一张清爽的夏季家居商品主图"}
                                """))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode runJson = objectMapper.readTree(run).path("data");
        String runNo = runJson.path("runNo").asText();
        JsonNode recommendation = runJson.path("plan").path("recommendations").get(0);
        assertThat(runNo).startsWith("asr_");
        assertThat(runJson.path("status").asText()).isEqualTo("WAITING_CONFIRMATION");
        assertThat(recommendation.path("prompt").asText()).isNotBlank();
        assertThat(recommendation.path("styleCode").asText()).isEqualTo("ecommerce_v1");

        long styleId = recommendation.path("styleId").asLong();
        long modelId = recommendation.path("providerConfigId").asLong();
        String confirmBody = objectMapper.writeValueAsString(java.util.Map.of(
                "styleId", styleId,
                "providerConfigId", modelId,
                "prompt", recommendation.path("prompt").asText(),
                "negativePrompt", recommendation.path("negativePrompt").asText(""),
                "params", java.util.Map.of("width", 1024, "height", 1024)
        ));
        String confirmed = mockMvc.perform(post("/api/ai/skills/runs/" + runNo + "/confirm")
                        .header("Authorization", "Bearer " + appToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(confirmBody))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode task = objectMapper.readTree(confirmed).path("data");
        assertThat(task.path("taskNo").asText()).isNotBlank();
        assertThat(task.path("type").asText()).isEqualTo("TEXT_TO_IMAGE");
        assertThat(task.path("skillId").asLong()).isEqualTo(styleId);

        String again = mockMvc.perform(post("/api/ai/skills/runs/" + runNo + "/confirm")
                        .header("Authorization", "Bearer " + appToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(confirmBody))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(objectMapper.readTree(again).path("data").path("taskNo").asText())
                .isEqualTo(task.path("taskNo").asText());
    }

    @Test
    void realisticPromptDoesNotSelectAnimeStyle() throws Exception {
        User user = userRepository.findByUsernameAndDeletedFalse("demo").orElseThrow();
        String appToken = tokenService.issue(user.getId(), user.getUsername());

        String run = mockMvc.perform(post("/api/ai/skills/order-visual-director/run")
                        .header("Authorization", "Bearer " + appToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"message":"电影级超写实科幻反派角色肖像"}
                                """))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        JsonNode recommendation = objectMapper.readTree(run)
                .path("data").path("plan").path("recommendations").get(0);
        assertThat(recommendation.path("styleCode").asText()).isEqualTo("realistic_v1");
        assertThat(recommendation.path("styleName").asText()).isEqualTo("写实摄影");
    }

    @Test
    void agentSkillDoesNotAutomaticallyUseAcceptedOrderForFreeCreation() throws Exception {
        User user = userRepository.findByUsernameAndDeletedFalse("demo").orElseThrow();
        MarketOrder order = marketOrderRepository.save(MarketOrder.builder()
                .orderNo("MO-AGENT-FREE")
                .title("电商海报商品主图促销礼盒")
                .brandName("测试品牌")
                .description("商品主图、电商海报、促销礼盒、商业摄影")
                .mediaType(com.opc.server.entity.enums.MediaType.IMAGE)
                .rewardFen(6800L)
                .creditCost(12)
                .requirements(List.of("商品主图", "电商海报"))
                .deadlineAt(LocalDateTime.now().plusDays(1))
                .tasksTotal(5)
                .tasksTaken(1)
                .status(MarketOrderStatus.OPEN)
                .build());
        acceptanceRepository.save(OrderAcceptance.builder()
                .acceptanceNo("OA-AGENT-FREE")
                .orderId(order.getId())
                .userId(user.getId())
                .status(AcceptanceStatus.ACCEPTED)
                .acceptedAt(LocalDateTime.now())
                .build());
        String appToken = tokenService.issue(user.getId(), user.getUsername());

        String run = mockMvc.perform(post("/api/ai/skills/order-visual-director/run")
                        .header("Authorization", "Bearer " + appToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"message":"电影级超写实科幻反派角色肖像"}
                                """))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        JsonNode plan = objectMapper.readTree(run).path("data").path("plan");
        JsonNode recommendation = plan.path("recommendations").get(0);
        assertThat(plan.path("orderId").isNull()).isTrue();
        assertThat(recommendation.path("styleCode").asText()).isEqualTo("realistic_v1");
    }
}
