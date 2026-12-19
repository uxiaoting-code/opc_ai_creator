package com.opc.server;

import com.opc.server.entity.User;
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

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:mcp-own-server-test;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "opc.seed.enabled=false",
        "opc.security.dev-token-enabled=false",
        "opc.mcp.deepwiki-enabled=false"
})
@AutoConfigureMockMvc
class McpServerIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired UserRepository userRepository;
    @Autowired TokenService tokenService;

    @Test
    void patAuthenticatesMcpAndEnforcesReadOnlyScopes() throws Exception {
        String username = "mcp-owner-" + UUID.randomUUID().toString().substring(0, 8);
        User user = userRepository.save(User.builder()
                .username(username).password("x").nickname("MCP 测试")
                .role("USER").credits(100).status(1).deleted(false).build());
        String appToken = tokenService.issue(user.getId(), username);

        String created = mockMvc.perform(post("/api/profile/access-tokens")
                        .header("Authorization", "Bearer " + appToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"外部只读客户端","scopes":["orders:read"],"expiresInDays":30}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.token").value(
                        org.hamcrest.Matchers.startsWith("opc_pat_")))
                .andReturn().getResponse().getContentAsString();
        String pat = objectMapper.readTree(created).path("data").path("token").asText();

        String initBody = """
                {"jsonrpc":"2.0","id":1,"method":"initialize",
                 "params":{"protocolVersion":"2025-06-18","capabilities":{},
                 "clientInfo":{"name":"integration-test","version":"1"}}}
                """;
        String init = mockMvc.perform(post("/mcp")
                        .header("Authorization", "Bearer " + pat)
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.APPLICATION_JSON)
                        .content(initBody))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode initJson = objectMapper.readTree(init);
        assertThat(initJson.path("result").path("protocolVersion").asText())
                .isEqualTo("2025-06-18");
        assertThat(initJson.path("result").path("serverInfo").path("name").asText())
                .isEqualTo("opc-ai-creator");

        String list = mockMvc.perform(post("/mcp")
                        .header("Authorization", "Bearer " + pat)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"jsonrpc":"2.0","id":2,"method":"tools/list","params":{}}
                                """))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode names = objectMapper.readTree(list).path("result").path("tools");
        assertThat(names.toString()).contains(
                "get_current_work", "list_available_orders", "get_order_detail");
        assertThat(names.toString()).doesNotContain("get_task_status", "list_recent_works");

        String call = mockMvc.perform(post("/mcp")
                        .header("Authorization", "Bearer " + pat)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"jsonrpc":"2.0","id":3,"method":"tools/call",
                                 "params":{"name":"list_available_orders","arguments":{}}}
                                """))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode result = objectMapper.readTree(call).path("result");
        assertThat(result.path("isError").asBoolean()).isFalse();
        assertThat(result.path("structuredContent").path("list").isArray()).isTrue();

        String denied = mockMvc.perform(post("/mcp")
                        .header("Authorization", "Bearer " + pat)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"jsonrpc":"2.0","id":4,"method":"tools/call",
                                 "params":{"name":"get_task_status","arguments":{"taskNo":"task_x"}}}
                                """))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(objectMapper.readTree(denied).path("result").path("isError").asBoolean())
                .isTrue();

        mockMvc.perform(post("/mcp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(initBody))
                .andExpect(status().isUnauthorized());
    }
}
