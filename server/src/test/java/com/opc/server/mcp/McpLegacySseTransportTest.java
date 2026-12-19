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
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class McpLegacySseTransportTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void exchangesJsonRpcMessagesOverLegacySseEndpointAndPost() throws Exception {
        assumeTrue(loopbackAvailable());
        BlockingQueue<JsonNode> responses = new LinkedBlockingQueue<>();
        AtomicBoolean closed = new AtomicBoolean();
        HttpServer server = HttpServer.create(
                new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/sse", exchange -> stream(exchange, responses, closed));
        server.createContext("/messages", exchange -> receive(exchange, responses));
        server.start();
        String base = "http://127.0.0.1:" + server.getAddress().getPort();
        McpLegacySseTransport transport = new McpLegacySseTransport(
                java.net.URI.create(base + "/sse"), "API_KEY", "sse-token",
                objectMapper, Duration.ofSeconds(3));
        McpProtocolClient client = McpProtocolClient.connect(
                transport, objectMapper, Duration.ofSeconds(3), Duration.ofSeconds(3));
        try {
            assertThat(client.listTools()).extracting(McpRemoteTool::name)
                    .containsExactly("echo");
            assertThat(client.callTool("echo", Map.of("input", "SSE OK")).content())
                    .isEqualTo("SSE OK");
        } finally {
            client.close();
            closed.set(true);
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

    private void stream(HttpExchange exchange,
                        BlockingQueue<JsonNode> responses,
                        AtomicBoolean closed) throws IOException {
        exchange.getResponseHeaders().add("Content-Type", "text/event-stream");
        exchange.sendResponseHeaders(200, 0);
        exchange.getResponseBody().write(
                "event: endpoint\ndata: /messages?session=sse-1\n\n"
                        .getBytes(StandardCharsets.UTF_8));
        exchange.getResponseBody().flush();
        try {
            while (!closed.get()) {
                JsonNode response = responses.poll(50, TimeUnit.MILLISECONDS);
                if (response == null) {
                    continue;
                }
                String event = "event: message\ndata: "
                        + objectMapper.writeValueAsString(response) + "\n\n";
                exchange.getResponseBody().write(event.getBytes(StandardCharsets.UTF_8));
                exchange.getResponseBody().flush();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            exchange.close();
        }
    }

    private void receive(HttpExchange exchange,
                         BlockingQueue<JsonNode> responses) throws IOException {
        String authorization = exchange.getRequestHeaders().getFirst("Authorization");
        if (!"Bearer sse-token".equals(authorization)) {
            exchange.sendResponseHeaders(401, -1);
            exchange.close();
            return;
        }
        JsonNode request = objectMapper.readTree(
                new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
        exchange.sendResponseHeaders(202, -1);
        exchange.close();
        if (!request.has("id")) {
            return;
        }
        String method = request.path("method").asText();
        Map<String, Object> result = new LinkedHashMap<>();
        if ("initialize".equals(method)) {
            result.put("protocolVersion", "2025-03-26");
            result.put("capabilities", Map.of());
            result.put("serverInfo", Map.of("name", "sse-test"));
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
        responses.add(objectMapper.valueToTree(response));
    }
}
