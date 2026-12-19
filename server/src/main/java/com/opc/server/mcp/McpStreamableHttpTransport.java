package com.opc.server.mcp;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * MCP Streamable HTTP Client。
 *
 * <p>每次请求 POST JSON-RPC；响应既可以是 application/json，也可以是
 * text/event-stream。服务端下发 Mcp-Session-Id 时，后续请求自动携带。
 */
public final class McpStreamableHttpTransport implements McpMessageTransport {

    private static final int MAX_RESPONSE_CHARS = 2_000_000;

    private final URI endpoint;
    private final String authType;
    private final String apiKey;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private volatile String sessionId;
    private volatile String protocolVersion;

    public McpStreamableHttpTransport(URI endpoint,
                                      String authType,
                                      String apiKey,
                                      ObjectMapper objectMapper) {
        this.endpoint = endpoint;
        this.authType = authType;
        this.apiKey = apiKey;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    @Override
    public JsonNode request(JsonNode message, Duration timeout) {
        HttpResponse<String> response = send(message, timeout);
        String contentType = response.headers().firstValue("Content-Type")
                .orElse("").toLowerCase();
        try {
            JsonNode payload;
            if (contentType.contains("text/event-stream")) {
                payload = findSseResponse(response.body(), message.get("id"), objectMapper);
            } else {
                payload = objectMapper.readTree(response.body());
            }
            if (payload == null || !payload.isObject()) {
                throw new McpProtocolException("MCP Streamable HTTP 没有返回 JSON-RPC 对象");
            }
            JsonNode responseId = payload.get("id");
            if (responseId != null && message.has("id")
                    && !sameId(responseId, message.get("id"))) {
                throw new McpProtocolException("MCP 响应 id 与请求不匹配");
            }
            return payload;
        } catch (McpProtocolException e) {
            throw e;
        } catch (Exception e) {
            throw new McpProtocolException("无法解析 MCP Streamable HTTP 响应：" + e.getMessage(), e);
        }
    }

    @Override
    public void notify(JsonNode message, Duration timeout) {
        HttpResponse<String> response = send(message, timeout);
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw httpError(response);
        }
    }

    @Override
    public void setProtocolVersion(String protocolVersion) {
        this.protocolVersion = protocolVersion;
    }

    @Override
    public void close() {
        if (sessionId == null || sessionId.isBlank()) {
            return;
        }
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(endpoint)
                    .timeout(Duration.ofSeconds(2))
                    .DELETE();
            applyCommonHeaders(builder);
            httpClient.send(builder.build(), HttpResponse.BodyHandlers.discarding());
        } catch (Exception ignored) {
            // 服务端可能不支持 DELETE；本地连接仍需正常关闭。
        }
        sessionId = null;
    }

    private HttpResponse<String> send(JsonNode message, Duration timeout) {
        try {
            String body = objectMapper.writeValueAsString(message);
            HttpRequest.Builder builder = HttpRequest.newBuilder(endpoint)
                    .timeout(timeout)
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json, text/event-stream")
                    .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
            applyCommonHeaders(builder);
            HttpResponse<String> response = httpClient.send(
                    builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.body() != null && response.body().length() > MAX_RESPONSE_CHARS) {
                throw new McpProtocolException("MCP 响应超过大小限制");
            }
            String returnedSession = response.headers()
                    .firstValue("Mcp-Session-Id").orElse(null);
            if (returnedSession != null && !returnedSession.isBlank()) {
                sessionId = returnedSession.trim();
            }
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw httpError(response);
            }
            return response;
        } catch (McpProtocolException e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new McpProtocolException("MCP 请求被中断", e);
        } catch (Exception e) {
            throw new McpProtocolException("无法连接 MCP Streamable HTTP：" + safeMessage(e), e);
        }
    }

    private void applyCommonHeaders(HttpRequest.Builder builder) {
        if (sessionId != null && !sessionId.isBlank()) {
            builder.header("Mcp-Session-Id", sessionId);
        }
        if (protocolVersion != null && !protocolVersion.isBlank()) {
            builder.header("MCP-Protocol-Version", protocolVersion);
        }
        if (apiKey != null && !apiKey.isBlank()
                && ("API_KEY".equalsIgnoreCase(authType)
                || "BEARER".equalsIgnoreCase(authType))) {
            builder.header("Authorization", "Bearer " + apiKey);
        }
    }

    private McpProtocolException httpError(HttpResponse<String> response) {
        String body = response.body() == null ? "" : response.body().trim();
        if (body.length() > 400) {
            body = body.substring(0, 400);
        }
        return new McpProtocolException("MCP 服务返回 HTTP " + response.statusCode()
                + (body.isEmpty() ? "" : "：" + body));
    }

    static JsonNode findSseResponse(String body, JsonNode expectedId,
                                    ObjectMapper mapper) {
        if (body == null || body.isBlank()) {
            return null;
        }
        StringBuilder data = new StringBuilder();
        String[] lines = body.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
        for (String line : lines) {
            if (line.isEmpty()) {
                JsonNode matched = parseSseDispatch(data.toString(), mapper, expectedId);
                if (matched != null) {
                    return matched;
                }
                data.setLength(0);
                continue;
            }
            if (line.startsWith(":")) {
                continue;
            }
            if (line.startsWith("data:")) {
                String value = line.substring(5);
                if (value.startsWith(" ")) {
                    value = value.substring(1);
                }
                if (!data.isEmpty()) {
                    data.append('\n');
                }
                data.append(value);
            }
        }
        if (!data.isEmpty()) {
            return parseSseDispatch(data.toString(), mapper, expectedId);
        }
        return null;
    }

    private static JsonNode parseSseDispatch(String data, ObjectMapper mapper,
                                             JsonNode expectedId) {
        if (data == null || data.isBlank()) {
            return null;
        }
        try {
            JsonNode node = mapper.readTree(data);
            if (node != null && node.isObject() && expectedId != null
                    && node.has("id") && sameId(node.get("id"), expectedId)) {
                return node;
            }
        } catch (Exception ignored) {
            // 忽略非 JSON 的事件，继续查找匹配 id 的响应。
        }
        return null;
    }

    private static boolean sameId(JsonNode left, JsonNode right) {
        if (left == null || right == null) {
            return false;
        }
        return left.asText().equals(right.asText());
    }

    private static String safeMessage(Exception e) {
        return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
    }
}
