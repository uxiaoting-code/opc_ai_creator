package com.opc.server.mcp;

import com.opc.server.dto.McpInvokeRequest;
import com.opc.server.dto.McpInvokeResponse;
import com.opc.server.dto.McpToolResponse;
import com.opc.server.entity.McpServer;
import com.opc.server.repository.McpServerRepository;
import com.opc.server.service.McpService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 真实公网 MCP 冒烟测试。
 *
 * <p>默认跳过，避免离线 CI 失败；执行：
 * {@code .\mvnw.cmd -Dopc.mcp.live=true -Dtest=McpDeepWikiLiveTest test}
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:mcp-deepwiki-live;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "opc.seed.enabled=true",
        "opc.mcp.deepwiki-enabled=true",
        "opc.security.dev-token-enabled=false",
        "opc.mcp.request-timeout-seconds=60"
})
@EnabledIfSystemProperty(named = "opc.mcp.live", matches = "true")
class McpDeepWikiLiveTest {

    @Autowired
    private McpService mcpService;

    @Autowired
    private McpServerRepository serverRepository;

    @Test
    void discoversAndInvokesRealDeepWikiMcpTool() {
        McpServer stored = serverRepository
                .findFirstByNameAndDeletedFalseOrderByIdAsc("DeepWiki MCP")
                .orElseThrow();
        assertThat(stored.getStatus()).isEqualTo("ONLINE");
        assertThat(stored.getProtocolVersion()).isEqualTo("2025-06-18");
        assertThat(stored.getEndpoint()).isEqualTo("https://mcp.deepwiki.com/mcp");
        assertThat(stored.getToolCount()).isEqualTo(3);

        List<McpToolResponse> tools = mcpService.listTools(stored.getId());
        assertThat(tools).extracting(McpToolResponse::toolName)
                .containsExactlyInAnyOrder(
                        "read_wiki_structure", "read_wiki_contents", "ask_wiki_question");
        assertThat(tools).allMatch(McpToolResponse::enabled);

        McpToolResponse structure = tools.stream()
                .filter(tool -> "read_wiki_structure".equals(tool.toolName()))
                .findFirst()
                .orElseThrow();
        McpInvokeResponse response = mcpService.invoke(
                structure.id(),
                new McpInvokeRequest(Map.of(
                        "repoName", "modelcontextprotocol/modelcontextprotocol"
                ))
        );

        assertThat(response.success()).isTrue();
        assertThat(response.errorMessage()).isNull();
        assertThat(response.result()).isNotBlank();
        assertThat(response.elapsedMs()).isGreaterThanOrEqualTo(0);
        assertThat(mcpService.listTools(stored.getId()))
                .filteredOn(tool -> "read_wiki_structure".equals(tool.toolName()))
                .singleElement()
                .satisfies(tool -> assertThat(tool.lastInvokedAt()).isNotNull());
    }
}
