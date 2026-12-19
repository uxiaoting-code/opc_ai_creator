package com.opc.server.mcp;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class McpStreamableHttpTransportTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void findsJsonRpcResponseInsideSseStream() {
        String body = """
                event: message
                data: {"jsonrpc":"2.0","method":"notifications/progress","params":{"progress":1}}

                : keep-alive

                event: message
                data: {"jsonrpc":"2.0","id":7,"result":{"tools":[]}}

                """;
        JsonNode response = McpStreamableHttpTransport.findSseResponse(
                body, objectMapper.valueToTree(Map.of("id", 7)).get("id"), objectMapper);

        assertThat(response).isNotNull();
        assertThat(response.path("id").asInt()).isEqualTo(7);
        assertThat(response.path("result").path("tools").isArray()).isTrue();
    }

    @Test
    void completesSessionAndProtocolHeadersOverStreamableHttp() throws Exception {
        assumeTrue(loopbackAvailable());
        AtomicReference<String> sessionHeader = new AtomicReference<>();
        AtomicReference<String> protocolHeader = new AtomicReference<>();
        AtomicReference<String> authorization = new AtomicReference<>();
        HttpServer server = HttpServer.create(
                new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/mcp", exchange -> handle(exchange,
                sessionHeader, protocolHeader, authorization));
        server.start();
        String endpoint = "http://127.0.0.1:" + server.getAddress().getPort() + "/mcp";
        McpStreamableHttpTransport transport = new McpStreamableHttpTransport(
                java.net.URI.create(endpoint), "API_KEY", "secret-token", objectMapper);
        McpProtocolClient client = McpProtocolClient.connect(
                transport, objectMapper, Duration.ofSeconds(3), Duration.ofSeconds(3));
        try {
            assertThat(client.listTools()).extracting(McpRemoteTool::name)
                    .containsExactly("echo");
            McpCallResult result = client.callTool("echo", Map.of("input", "你好"));
            assertThat(result.success()).isTrue();
            assertThat(result.content()).isEqualTo("你好");
            assertThat(sessionHeader.get()).isEqualTo("session-1");
            assertThat(protocolHeader.get()).isEqualTo("2025-06-18");
            assertThat(authorization.get()).isEqualTo("Bearer secret-token");
        } finally {
            client.close();
            server.stop(0);
        }
    }

    private static boolean loopbackAvailable() {
        try {
            HttpServer probe = HttpServer.create(
                    new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            probe.stop(0);
            return true;
        } catch (IOException unavailable) {
            return false;
        }
    }

    private void handle(HttpExchange exchange,
                        AtomicReference<String> sessionHeader,
                        AtomicReference<String> protocolHeader,
                        AtomicReference<String> authorization) throws IOException {
        if ("DELETE".equals(exchange.getRequestMethod())) {
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
            return;
        }
        JsonNode request = objectMapper.readTree(
                new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
        String method = request.path("method").asText();
        if ("notifications/initialized".equals(method)) {
            sessionHeader.set(exchange.getRequestHeaders().getFirst("Mcp-Session-Id"));
            protocolHeader.set(exchange.getRequestHeaders().getFirst("MCP-Protocol-Version"));
            authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            exchange.sendResponseHeaders(202, -1);
            exchange.close();
            return;
        }
        Map<String, Object> result = new LinkedHashMap<>();
        if ("initialize".equals(method)) {
            result.put("protocolVersion", McpProtocolClient.LATEST_PROTOCOL_VERSION);
            result.put("capabilities", Map.of("tools", Map.of()));
            result.put("serverInfo", Map.of("name", "http-test"));
            exchange.getResponseHeaders().add("Mcp-Session-Id", "session-1");
        } else if ("tools/list".equals(method)) {
            result.put("tools", List.of(Map.of(
                    "name", "echo",
                    "description", "回显",
                    "inputSchema", Map.of("type", "object")
            )));
        } else {
            String input = request.path("params").path("arguments").path("input").asText();
            result.put("content", List.of(Map.of("type", "text", "text", input)));
            result.put("isError", false);
        }
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("jsonrpc", "2.0");
        response.put("id", request.get("id"));
        response.put("result", result);
        byte[] json = objectMapper.writeValueAsBytes(response);
        boolean sse = "tools/list".equals(method);
        if (sse) {
            exchange.getResponseHeaders().add("Content-Type", "text/event-stream");
            exchange.sendResponseHeaders(200, 0);
            String payload = "event: message\ndata: "
                    + new String(json, StandardCharsets.UTF_8) + "\n\n";
            exchange.getResponseBody().write(payload.getBytes(StandardCharsets.UTF_8));
        } else {
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, json.length);
            exchange.getResponseBody().write(json);
        }
        exchange.close();
    }
}
