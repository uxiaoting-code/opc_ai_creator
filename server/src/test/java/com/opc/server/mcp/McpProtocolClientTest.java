package com.opc.server.mcp;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class McpProtocolClientTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void connectInitializesAndPaginatesToolsThenCallsTool() {
        FakeTransport transport = new FakeTransport(objectMapper);
        McpProtocolClient client = McpProtocolClient.connect(
                transport, objectMapper, Duration.ofSeconds(1), Duration.ofSeconds(1));

        assertThat(client.protocolVersion()).isEqualTo("2025-03-26");
        assertThat(transport.protocolVersion.get()).isEqualTo("2025-03-26");

        List<McpRemoteTool> tools = client.listTools();
        assertThat(tools).extracting(McpRemoteTool::name)
                .containsExactly("market_brief", "brand_guide");
        assertThat(tools.get(0).displayName()).isEqualTo("市场简报");
        assertThat(tools.get(0).inputSchema()).contains("\"region\"");

        McpCallResult result = client.callTool(
                "market_brief", Map.of("region", "SEA", "category", "家居"));
        assertThat(result.success()).isTrue();
        assertThat(result.content()).contains("自然材质", "浅色系");
        assertThat(transport.methods).containsSubsequence(
                "initialize", "notifications/initialized",
                "tools/list", "tools/list", "tools/call");
        client.close();
    }

    @Test
    void toolErrorResultIsNotReportedAsSuccess() {
        FakeTransport transport = new FakeTransport(objectMapper);
        transport.toolError = true;
        McpProtocolClient client = McpProtocolClient.connect(
                transport, objectMapper, Duration.ofSeconds(1), Duration.ofSeconds(1));

        McpCallResult result = client.callTool("market_brief", Map.of());

        assertThat(result.success()).isFalse();
        assertThat(result.errorMessage()).contains("参数不完整");
        client.close();
    }

    private static final class FakeTransport implements McpMessageTransport {
        private final ObjectMapper mapper;
        private final List<String> methods = new ArrayList<>();
        private final AtomicReference<String> protocolVersion = new AtomicReference<>();
        private boolean toolError;

        private FakeTransport(ObjectMapper mapper) {
            this.mapper = mapper;
        }

        @Override
        public JsonNode request(JsonNode message, Duration timeout) {
            String method = message.path("method").asText();
            methods.add(method);
            Map<String, Object> result = new LinkedHashMap<>();
            switch (method) {
                case "initialize" -> {
                    result.put("protocolVersion", "2025-03-26");
                    result.put("capabilities", Map.of("tools", Map.of()));
                    result.put("serverInfo", Map.of("name", "test-server"));
                }
                case "tools/list" -> {
                    String cursor = message.path("params").path("cursor").asText("");
                    if (cursor.isBlank()) {
                        result.put("tools", List.of(Map.of(
                                "name", "market_brief",
                                "title", "市场简报",
                                "description", "查询市场趋势",
                                "inputSchema", Map.of(
                                        "type", "object",
                                        "properties", Map.of(
                                                "region", Map.of("type", "string")
                                        )
                                )
                        )));
                        result.put("nextCursor", "page-2");
                    } else {
                        result.put("tools", List.of(Map.of(
                                "name", "brand_guide",
                                "description", "查询品牌规范",
                                "inputSchema", Map.of("type", "object")
                        )));
                    }
                }
                case "tools/call" -> {
                    result.put("content", List.of(Map.of(
                            "type", "text",
                            "text", toolError
                                    ? "参数不完整"
                                    : "{\"trend\":\"自然材质、浅色系\"}"
                    )));
                    result.put("isError", toolError);
                }
                default -> throw new IllegalArgumentException("unexpected method " + method);
            }
            Map<String, Object> response = new LinkedHashMap<>();
            response.put("jsonrpc", "2.0");
            response.put("id", message.get("id"));
            response.put("result", result);
            return mapper.valueToTree(response);
        }

        @Override
        public void notify(JsonNode message, Duration timeout) {
            methods.add(message.path("method").asText());
        }

        @Override
        public void setProtocolVersion(String protocolVersion) {
            this.protocolVersion.set(protocolVersion);
        }

        @Override
        public void close() {
            methods.add("close");
        }
    }
}
