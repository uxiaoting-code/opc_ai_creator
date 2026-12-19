package com.opc.server.init;

import com.opc.server.dto.McpServerRequest;
import com.opc.server.dto.McpServerResponse;
import com.opc.server.dto.McpToolResponse;
import com.opc.server.entity.McpServer;
import com.opc.server.repository.McpServerRepository;
import com.opc.server.service.McpService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;

/**
 * MCP 初始化：
 * <ul>
 *   <li>离线演示：{@code mock://demo}</li>
 *   <li>真实公网：DeepWiki Streamable HTTP，仅开放三个公开只读工具</li>
 * </ul>
 *
 * <p>按 Server 名称幂等初始化，不因已有 mock 数据而跳过真实接入。
 */
@Component
@Order(5)
@ConditionalOnProperty(prefix = "opc.seed", name = "enabled",
        havingValue = "true", matchIfMissing = true)
public class AdminMcpSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminMcpSeeder.class);
    private static final String MOCK_NAME = "Mock MCP Server";
    private static final String DEEPWIKI_NAME = "DeepWiki MCP";
    private static final Set<String> DEEPWIKI_PUBLIC_TOOLS = Set.of(
            "read_wiki_structure",
            "read_wiki_contents",
            "ask_wiki_question"
    );

    private final McpServerRepository serverRepository;
    private final McpService mcpService;
    private final boolean deepWikiEnabled;
    private final String deepWikiEndpoint;

    public AdminMcpSeeder(
            McpServerRepository serverRepository,
            McpService mcpService,
            @Value("${opc.mcp.deepwiki-enabled:true}") boolean deepWikiEnabled,
            @Value("${opc.mcp.deepwiki-endpoint:https://mcp.deepwiki.com/mcp}")
            String deepWikiEndpoint) {
        this.serverRepository = serverRepository;
        this.mcpService = mcpService;
        this.deepWikiEnabled = deepWikiEnabled;
        this.deepWikiEndpoint = deepWikiEndpoint;
    }

    @Override
    public void run(ApplicationArguments args) {
        ensureMockServer();
        if (deepWikiEnabled) {
            ensureDeepWiki();
        } else {
            log.info("DeepWiki MCP 已通过配置关闭");
        }
    }

    private void ensureMockServer() {
        try {
            McpServer existing = serverRepository
                    .findFirstByNameAndDeletedFalseOrderByIdAsc(MOCK_NAME)
                    .orElse(null);
            McpServerResponse server = existing == null
                    ? mcpService.createServer(new McpServerRequest(
                    MOCK_NAME, "HTTP", "mock://demo",
                    null, null, "NONE", null))
                    : toResponse(existing);
            if (!"ONLINE".equalsIgnoreCase(server.status())) {
                int count = mcpService.discover(server.id()).size();
                log.info("已初始化 Mock MCP，发现 {} 个工具", count);
            }
        } catch (Exception error) {
            // 离线演示失败不应阻止真实 MCP 初始化或应用启动。
            log.warn("Mock MCP 初始化失败：{}", error.getMessage());
        }
    }

    private void ensureDeepWiki() {
        try {
            McpServer existing = serverRepository
                    .findFirstByNameAndDeletedFalseOrderByIdAsc(DEEPWIKI_NAME)
                    .orElse(null);
            McpServerResponse server = existing == null
                    ? mcpService.createServer(new McpServerRequest(
                    DEEPWIKI_NAME, "HTTP", deepWikiEndpoint,
                    null, null, "NONE", null))
                    : toResponse(existing);
            List<McpToolResponse> tools = "ONLINE".equalsIgnoreCase(server.status())
                    ? mcpService.listTools(server.id())
                    : mcpService.discover(server.id());
            applyPublicAllowlist(tools);
            log.info("DeepWiki MCP 已连接：{}，发现 {} 个工具，公开只读 {} 个",
                    deepWikiEndpoint, tools.size(), DEEPWIKI_PUBLIC_TOOLS.size());
        } catch (Exception error) {
            // 公网暂时不可用时保留 ERROR 状态，管理端可见；下次启动自动重试。
            log.warn("DeepWiki MCP 初始化失败（下次启动将重试）：{}", error.getMessage());
        }
    }

    private void applyPublicAllowlist(List<McpToolResponse> tools) {
        for (McpToolResponse tool : tools) {
            boolean shouldEnable = DEEPWIKI_PUBLIC_TOOLS.contains(tool.toolName());
            if (tool.enabled() != shouldEnable) {
                mcpService.enableTool(tool.id(), shouldEnable);
            }
        }
    }

    private static McpServerResponse toResponse(McpServer server) {
        return new McpServerResponse(
                server.getId(), server.getName(), server.getTransport(),
                server.getEndpoint(), server.getStatus(), server.getProtocolVersion(),
                server.getLastError(), server.getLastDiscoverAt(),
                server.getToolCount() == null ? 0 : server.getToolCount(),
                0, server.getCreatedAt());
    }
}
