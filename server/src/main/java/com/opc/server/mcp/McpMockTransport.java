package com.opc.server.mcp;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * `mock://` 演示 Server。
 *
 * <p>这里仍然实现标准 JSON-RPC 方法，只用于离线演示；真实 endpoint 失败不会落到这里。
 */
public final class McpMockTransport implements McpMessageTransport {

    private final ObjectMapper objectMapper;

    public McpMockTransport(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public JsonNode request(JsonNode message, Duration timeout) {
        String method = message.path("method").asText();
        Map<String, Object> result = switch (method) {
            case "initialize" -> Map.of(
                    "protocolVersion", McpProtocolClient.LATEST_PROTOCOL_VERSION,
                    "capabilities", Map.of("tools", Map.of("listChanged", false)),
                    "serverInfo", Map.of("name", "OPC Mock MCP", "version", "1.0.0")
            );
            case "tools/list" -> Map.of("tools", tools());
            case "tools/call" -> call(message.path("params"));
            default -> throw new McpProtocolException("Mock MCP 不支持方法：" + method);
        };
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("jsonrpc", "2.0");
        response.put("id", message.get("id"));
        response.put("result", result);
        return objectMapper.valueToTree(response);
    }

    @Override
    public void notify(JsonNode message, Duration timeout) {
        // 演示 Server 只需要接受 notifications/initialized。
    }

    @Override
    public void close() {
        // 无资源。
    }

    private List<Map<String, Object>> tools() {
        return List.of(
                Map.of(
                        "name", "web_search",
                        "title", "联网搜索",
                        "description", "MCP 联网搜索（演示）",
                        "inputSchema", Map.of(
                                "type", "object",
                                "properties", Map.of(
                                        "query", Map.of("type", "string", "description", "搜索词")
                                ),
                                "required", List.of("query")
                        )
                ),
                Map.of(
                        "name", "code_run",
                        "title", "代码执行",
                        "description", "MCP 代码执行（演示，不执行真实代码）",
                        "inputSchema", Map.of(
                                "type", "object",
                                "properties", Map.of(
                                        "code", Map.of("type", "string", "description", "代码片段")
                                )
                        )
                ),
                Map.of(
                        "name", "human_review",
                        "title", "人工审核",
                        "description", "MCP 人工审核（演示）",
                        "inputSchema", Map.of(
                                "type", "object",
                                "properties", Map.of(
                                        "content", Map.of("type", "string", "description", "待审核内容")
                                )
                        )
                )
        );
    }

    private Map<String, Object> call(JsonNode params) {
        String name = params.path("name").asText();
        Map<String, Object> content = switch (name) {
            case "web_search" -> Map.of(
                    "results", List.of(Map.of(
                            "title", "东南亚夏季家居热销榜",
                            "url", "https://example.com",
                            "summary", "自然材质、浅色系和可折叠收纳是主要趋势"
                    ))
            );
            case "code_run" -> Map.of("output", "12", "mock", true);
            case "human_review" -> Map.of("approved", true, "mock", true);
            default -> Map.of("ok", true, "mock", true);
        };
        // Map.of 不接受嵌套 null；这里的演示结果都是确定性的。
        String text;
        try {
            text = objectMapper.writeValueAsString(content);
        } catch (Exception e) {
            text = String.valueOf(content);
        }
        return Map.of(
                "content", List.of(Map.of("type", "text", "text", text)),
                "isError", false
        );
    }
}
