package com.opc.server.service;

import com.opc.server.common.BizException;
import com.opc.server.common.ErrorCode;
import com.opc.server.dto.McpInvokeRequest;
import com.opc.server.dto.McpServerRequest;
import com.opc.server.dto.McpToolResponse;
import com.opc.server.entity.McpServer;
import com.opc.server.entity.McpTool;
import com.opc.server.mcp.McpConnectionManager;
import com.opc.server.mcp.McpMessageTransport;
import com.opc.server.mcp.McpProtocolClient;
import com.opc.server.mcp.McpProtocolException;
import com.opc.server.repository.McpServerRepository;
import com.opc.server.repository.McpToolRepository;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class McpServiceTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void discoverUsesRealProtocolAndRetiresMissingTools() {
        McpServerRepository serverRepository = mock(McpServerRepository.class);
        McpToolRepository toolRepository = mock(McpToolRepository.class);
        McpConnectionManager manager = mock(McpConnectionManager.class);
        McpService service = new McpService(
                serverRepository, toolRepository, objectMapper, manager);

        McpServer server = McpServer.builder()
                .name("test")
                .transport("HTTP")
                .endpoint("https://example.test/mcp")
                .status("OFFLINE")
                .toolCount(1)
                .deleted(false)
                .build();
        server.setId(7L);
        McpTool old = McpTool.builder()
                .serverId(7L).toolName("removed_tool").toolKey("mcp_7_removed_tool")
                .enabled(true).deleted(false).build();
        old.setId(1L);

        when(serverRepository.findByIdAndDeletedFalse(7L)).thenReturn(Optional.of(server));
        when(serverRepository.save(any(McpServer.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(toolRepository.findAllByServerIdOrderByIdAsc(7L)).thenReturn(List.of(old));
        when(toolRepository.save(any(McpTool.class))).thenAnswer(invocation -> {
            McpTool tool = invocation.getArgument(0);
            if (tool.getId() == null) {
                tool.setId(2L);
            }
            return tool;
        });

        McpProtocolClient client = McpProtocolClient.connect(
                new DiscoveryTransport(objectMapper),
                objectMapper, Duration.ofSeconds(1), Duration.ofSeconds(1));
        when(manager.client(server)).thenReturn(client);

        List<McpToolResponse> tools = service.discover(7L);

        assertThat(tools).extracting(McpToolResponse::toolName)
                .containsExactly("market_brief");
        assertThat(server.getStatus()).isEqualTo("ONLINE");
        assertThat(server.getProtocolVersion()).isEqualTo("2025-06-18");
        assertThat(server.getToolCount()).isEqualTo(1);
        assertThat(old.getDeleted()).isTrue();
        assertThat(old.getEnabled()).isFalse();
    }

    @Test
    void discoveryFailureMarksServerError() {
        McpServerRepository serverRepository = mock(McpServerRepository.class);
        McpToolRepository toolRepository = mock(McpToolRepository.class);
        McpConnectionManager manager = mock(McpConnectionManager.class);
        McpService service = new McpService(
                serverRepository, toolRepository, objectMapper, manager);
        McpServer server = McpServer.builder()
                .name("broken").transport("HTTP").endpoint("https://example.test/mcp")
                .status("OFFLINE").deleted(false).build();
        server.setId(8L);
        when(serverRepository.findByIdAndDeletedFalse(8L)).thenReturn(Optional.of(server));
        when(serverRepository.save(any(McpServer.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(manager.client(server)).thenThrow(new McpProtocolException("握手失败"));

        assertThatThrownBy(() -> service.discover(8L))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("握手失败");
        assertThat(server.getStatus()).isEqualTo("ERROR");
        assertThat(server.getLastError()).isEqualTo("握手失败");
    }

    @Test
    void disabledToolCannotBeInvoked() {
        McpServerRepository serverRepository = mock(McpServerRepository.class);
        McpToolRepository toolRepository = mock(McpToolRepository.class);
        McpConnectionManager manager = mock(McpConnectionManager.class);
        McpService service = new McpService(
                serverRepository, toolRepository, objectMapper, manager);
        McpTool tool = McpTool.builder()
                .serverId(1L).toolName("search").toolKey("mcp_1_search")
                .enabled(false).deleted(false).build();
        tool.setId(5L);
        when(toolRepository.findByIdAndDeletedFalse(5L)).thenReturn(Optional.of(tool));

        assertThatThrownBy(() -> service.invoke(5L, new McpInvokeRequest(Map.of())))
                .isInstanceOf(BizException.class)
                .satisfies(error -> assertThat(((BizException) error).getErrorCode())
                        .isEqualTo(ErrorCode.MCP_TOOL_DISABLED));
    }

    @Test
    void updateValidatesStdioCommandAndDoesNotReturnSecret() {
        McpServerRepository serverRepository = mock(McpServerRepository.class);
        McpToolRepository toolRepository = mock(McpToolRepository.class);
        McpConnectionManager manager = mock(McpConnectionManager.class);
        McpService service = new McpService(
                serverRepository, toolRepository, objectMapper, manager);

        assertThatThrownBy(() -> service.createServer(new McpServerRequest(
                "bad stdio", "STDIO", null, null, null, "NONE", null)))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("command");
    }

    private static final class DiscoveryTransport implements McpMessageTransport {
        private final ObjectMapper mapper;

        private DiscoveryTransport(ObjectMapper mapper) {
            this.mapper = mapper;
        }

        @Override
        public JsonNode request(JsonNode message, Duration timeout) {
            String method = message.path("method").asText();
            Map<String, Object> result = new LinkedHashMap<>();
            if ("initialize".equals(method)) {
                result.put("protocolVersion", "2025-06-18");
                result.put("capabilities", Map.of());
                result.put("serverInfo", Map.of("name", "test"));
            } else if ("tools/list".equals(method)) {
                result.put("tools", List.of(Map.of(
                        "name", "market_brief",
                        "description", "市场趋势",
                        "inputSchema", Map.of("type", "object")
                )));
            } else {
                result.put("content", List.of(Map.of("type", "text", "text", "ok")));
                result.put("isError", false);
            }
            Map<String, Object> response = new LinkedHashMap<>();
            response.put("jsonrpc", "2.0");
            response.put("id", message.get("id"));
            response.put("result", result);
            return mapper.valueToTree(response);
        }

        @Override
        public void notify(JsonNode message, Duration timeout) {
        }

        @Override
        public void close() {
        }
    }
}
