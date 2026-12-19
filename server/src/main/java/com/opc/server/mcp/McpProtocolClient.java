package com.opc.server.mcp;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 标准 MCP Client 协议层。
 *
 * <p>负责 initialize、notifications/initialized、tools/list cursor 分页和 tools/call，
 * 不关心底层是 Streamable HTTP、旧 HTTP+SSE 还是 STDIO。
 */
public final class McpProtocolClient implements AutoCloseable {

    public static final String LATEST_PROTOCOL_VERSION = "2025-06-18";
    private static final int MAX_TOOL_PAGES = 100;
    private static final int MAX_RESULT_CHARS = 100_000;

    private final McpMessageTransport transport;
    private final ObjectMapper objectMapper;
    private final Duration requestTimeout;
    private final AtomicLong ids = new AtomicLong();
    private String protocolVersion = LATEST_PROTOCOL_VERSION;

    private McpProtocolClient(McpMessageTransport transport,
                              ObjectMapper objectMapper,
                              Duration requestTimeout) {
        this.transport = transport;
        this.objectMapper = objectMapper;
        this.requestTimeout = requestTimeout;
    }

    public static McpProtocolClient connect(McpMessageTransport transport,
                                            ObjectMapper objectMapper,
                                            Duration connectTimeout,
                                            Duration requestTimeout) {
        McpProtocolClient client = new McpProtocolClient(
                transport, objectMapper, requestTimeout);
        boolean connected = false;
        try {
            client.initialize(connectTimeout);
            connected = true;
            return client;
        } finally {
            if (!connected) {
                transport.close();
            }
        }
    }

    public String protocolVersion() {
        return protocolVersion;
    }

    @Override
    public void close() {
        transport.close();
    }

    public List<McpRemoteTool> listTools() {
        List<McpRemoteTool> tools = new ArrayList<>();
        String cursor = null;
        for (int page = 0; page < MAX_TOOL_PAGES; page++) {
            Map<String, Object> params = new LinkedHashMap<>();
            if (cursor != null && !cursor.isBlank()) {
                params.put("cursor", cursor);
            }
            JsonNode result = request("tools/list", params, requestTimeout);
            JsonNode array = result.path("tools");
            if (!array.isArray()) {
                throw new McpProtocolException("MCP tools/list 响应缺少 tools 数组");
            }
            for (JsonNode node : array) {
                String name = text(node, "name");
                if (name == null || name.isBlank()) {
                    continue;
                }
                String displayName = firstNonBlank(
                        text(node, "title"),
                        text(node, "displayName"),
                        text(node, "display_name"),
                        name);
                JsonNode schema = node.get("inputSchema");
                if (schema == null) {
                    schema = node.get("input_schema");
                }
                tools.add(new McpRemoteTool(
                        name.trim(),
                        displayName,
                        firstNonBlank(text(node, "description"), ""),
                        schema == null || schema.isNull() ? "{}" : schema.toString()
                ));
            }
            String next = text(result, "nextCursor");
            if (next == null || next.isBlank() || next.equals(cursor)) {
                return List.copyOf(tools);
            }
            cursor = next;
        }
        throw new McpProtocolException("MCP tools/list 分页超过 " + MAX_TOOL_PAGES + " 页");
    }

    public McpCallResult callTool(String toolName, Map<String, Object> arguments) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("name", toolName);
        params.put("arguments", arguments == null ? Map.of() : arguments);
        JsonNode result = request("tools/call", params, requestTimeout);
        boolean error = result.path("isError").asBoolean(false);
        String content = renderContent(result);
        if (error) {
            return new McpCallResult(false, content, firstNonBlank(content, "MCP 工具返回错误"));
        }
        return new McpCallResult(true, content, null);
    }

    private void initialize(Duration timeout) {
        Map<String, Object> clientInfo = new LinkedHashMap<>();
        clientInfo.put("name", "opc-ai-creator");
        clientInfo.put("version", "1.0.0");
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("protocolVersion", LATEST_PROTOCOL_VERSION);
        params.put("capabilities", Map.of());
        params.put("clientInfo", clientInfo);

        JsonNode result = request("initialize", params, timeout);
        String negotiated = text(result, "protocolVersion");
        if (negotiated == null || negotiated.isBlank()) {
            throw new McpProtocolException("MCP initialize 响应缺少 protocolVersion");
        }
        protocolVersion = negotiated.trim();
        transport.setProtocolVersion(protocolVersion);
        notification("notifications/initialized", Map.of());
    }

    private JsonNode request(String method, Map<String, Object> params, Duration timeout) {
        long id = ids.incrementAndGet();
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("jsonrpc", "2.0");
        envelope.put("id", id);
        envelope.put("method", method);
        if (params != null && !params.isEmpty()) {
            envelope.put("params", params);
        }
        JsonNode response = transport.request(
                objectMapper.valueToTree(envelope), timeout);
        if (response == null || !response.isObject()) {
            throw new McpProtocolException("MCP " + method + " 没有返回 JSON-RPC 对象");
        }
        JsonNode error = response.get("error");
        if (error != null && !error.isNull()) {
            String message = firstNonBlank(
                    text(error, "message"), "MCP 返回未知错误");
            JsonNode code = error.get("code");
            throw new McpProtocolException(
                    "MCP " + method + " 失败"
                            + (code == null ? "" : "（" + code.asText() + "）")
                            + "：" + message);
        }
        JsonNode result = response.get("result");
        if (result == null) {
            throw new McpProtocolException("MCP " + method + " 响应缺少 result");
        }
        return result;
    }

    private void notification(String method, Map<String, Object> params) {
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("jsonrpc", "2.0");
        envelope.put("method", method);
        if (params != null && !params.isEmpty()) {
            envelope.put("params", params);
        }
        transport.notify(objectMapper.valueToTree(envelope), requestTimeout);
    }

    private String renderContent(JsonNode result) {
        JsonNode content = result.get("content");
        List<String> parts = new ArrayList<>();
        if (content != null && content.isArray()) {
            for (JsonNode item : content) {
                String type = text(item, "type");
                if ("text".equalsIgnoreCase(type)) {
                    String value = text(item, "text");
                    if (value != null) {
                        parts.add(value);
                    }
                } else if ("resource".equalsIgnoreCase(type)) {
                    JsonNode resource = item.path("resource");
                    String value = firstNonBlank(
                            text(resource, "text"),
                            text(resource, "uri"),
                            item.toString());
                    parts.add(value);
                } else {
                    parts.add(item.toString());
                }
            }
        }
        if (parts.isEmpty()) {
            JsonNode structured = result.get("structuredContent");
            if (structured != null && !structured.isNull()) {
                parts.add(structured.toString());
            } else {
                parts.add(result.toString());
            }
        }
        String joined = String.join("\n", parts);
        return joined.length() <= MAX_RESULT_CHARS
                ? joined : joined.substring(0, MAX_RESULT_CHARS) + "\n…（结果已截断）";
    }

    private static String text(JsonNode node, String field) {
        if (node == null || !node.isObject()) {
            return null;
        }
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asText();
    }

    private static String firstNonBlank(String... values) {
        if (values == null) {
            return "";
        }
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return "";
    }
}
