package com.opc.server.mcp;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 旧版 MCP HTTP+SSE 兼容传输。
 *
 * <p>GET 保持 SSE 长连接，服务端先发送 endpoint 事件；客户端把 JSON-RPC POST 到该地址，
 * 再从 SSE 的 message 事件里等待同 id 响应。新接入优先使用 Streamable HTTP。
 */
public final class McpLegacySseTransport implements McpMessageTransport {

    private final URI sseEndpoint;
    private final String authType;
    private final String apiKey;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final ConcurrentHashMap<String, CompletableFuture<JsonNode>> pending =
            new ConcurrentHashMap<>();
    private final CompletableFuture<URI> messageEndpoint = new CompletableFuture<>();
    private final AtomicBoolean closed = new AtomicBoolean();
    private InputStream stream;
    private Thread readerThread;
    private volatile String protocolVersion;

    public McpLegacySseTransport(URI sseEndpoint,
                                 String authType,
                                 String apiKey,
                                 ObjectMapper objectMapper,
                                 Duration connectTimeout) {
        this.sseEndpoint = sseEndpoint;
        this.authType = authType;
        this.apiKey = apiKey;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(connectTimeout)
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
        open(connectTimeout);
    }

    @Override
    public JsonNode request(JsonNode message, Duration timeout) {
        String id = idOf(message);
        if (id == null) {
            throw new McpProtocolException("MCP SSE 请求缺少 id");
        }
        CompletableFuture<JsonNode> future = new CompletableFuture<>();
        pending.put(id, future);
        try {
            post(message, timeout);
            return future.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            throw new McpProtocolException("等待 MCP SSE 响应超时", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new McpProtocolException("等待 MCP SSE 响应被中断", e);
        } catch (McpProtocolException e) {
            throw e;
        } catch (Exception e) {
            throw new McpProtocolException("MCP SSE 请求失败：" + safeMessage(e), e);
        } finally {
            pending.remove(id);
        }
    }

    @Override
    public void notify(JsonNode message, Duration timeout) {
        post(message, timeout);
    }

    @Override
    public void setProtocolVersion(String protocolVersion) {
        this.protocolVersion = protocolVersion;
    }

    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        try {
            if (stream != null) {
                stream.close();
            }
        } catch (Exception ignored) {
            // 关闭长连接即可。
        }
        McpProtocolException failure = new McpProtocolException("MCP SSE 连接已关闭");
        messageEndpoint.completeExceptionally(failure);
        pending.values().forEach(future -> future.completeExceptionally(failure));
        pending.clear();
        if (readerThread != null) {
            readerThread.interrupt();
        }
    }

    private void open(Duration connectTimeout) {
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(sseEndpoint)
                    .timeout(connectTimeout)
                    .header("Accept", "text/event-stream")
                    .GET();
            applyAuth(builder);
            HttpResponse<InputStream> response = httpClient.send(
                    builder.build(), HttpResponse.BodyHandlers.ofInputStream());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                response.body().close();
                throw new McpProtocolException(
                        "MCP SSE 握手返回 HTTP " + response.statusCode());
            }
            stream = response.body();
            readerThread = Thread.ofPlatform()
                    .daemon(true)
                    .name("opc-mcp-sse-reader")
                    .start(() -> readLoop(stream));
            messageEndpoint.get(connectTimeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (McpProtocolException e) {
            close();
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            close();
            throw new McpProtocolException("MCP SSE 握手被中断", e);
        } catch (TimeoutException e) {
            close();
            throw new McpProtocolException("MCP SSE 握手超时：未收到 endpoint 事件", e);
        } catch (Exception e) {
            close();
            throw new McpProtocolException("无法连接 MCP SSE：" + safeMessage(e), e);
        }
    }

    private void readLoop(InputStream input) {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(input, StandardCharsets.UTF_8))) {
            StringBuilder data = new StringBuilder();
            String event = "message";
            String line;
            while (!closed.get() && (line = reader.readLine()) != null) {
                if (line.length() > 2_000_000) {
                    throw new McpProtocolException("MCP SSE 单条事件超过大小限制");
                }
                if (line.isEmpty()) {
                    dispatch(event, data.toString());
                    data.setLength(0);
                    event = "message";
                } else if (line.startsWith("event:")) {
                    event = line.substring(6).trim();
                } else if (line.startsWith("data:")) {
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
                dispatch(event, data.toString());
            }
            failAll(new McpProtocolException("MCP SSE 连接已关闭"));
        } catch (Exception e) {
            if (!closed.get()) {
                failAll(new McpProtocolException(
                        "MCP SSE 读取失败：" + safeMessage(e), e));
            }
        }
    }

    private void dispatch(String event, String data) {
        if (data == null || data.isBlank()) {
            return;
        }
        if ("endpoint".equalsIgnoreCase(event)) {
            try {
                URI uri = sseEndpoint.resolve(data.trim());
                messageEndpoint.complete(uri);
            } catch (Exception e) {
                messageEndpoint.completeExceptionally(
                        new McpProtocolException("MCP SSE endpoint 地址非法", e));
            }
            return;
        }
        try {
            JsonNode node = objectMapper.readTree(data);
            JsonNode id = node == null || !node.isObject() ? null : node.get("id");
            String key = id == null ? null : id.asText();
            if (key != null) {
                CompletableFuture<JsonNode> future = pending.remove(key);
                if (future != null) {
                    future.complete(node);
                }
            }
        } catch (Exception ignored) {
            // SSE 心跳或非 JSON 事件不影响 JSON-RPC 消息。
        }
    }

    private void post(JsonNode message, Duration timeout) {
        try {
            URI target = messageEndpoint.get(2, TimeUnit.SECONDS);
            String body = objectMapper.writeValueAsString(message);
            HttpRequest.Builder builder = HttpRequest.newBuilder(target)
                    .timeout(timeout)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
            applyAuth(builder);
            HttpResponse<Void> response = httpClient.send(
                    builder.build(), HttpResponse.BodyHandlers.discarding());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new McpProtocolException(
                        "MCP SSE 消息 POST 返回 HTTP " + response.statusCode());
            }
        } catch (McpProtocolException e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new McpProtocolException("MCP SSE POST 被中断", e);
        } catch (Exception e) {
            throw new McpProtocolException("MCP SSE POST 失败：" + safeMessage(e), e);
        }
    }

    private void applyAuth(HttpRequest.Builder builder) {
        if (protocolVersion != null && !protocolVersion.isBlank()) {
            builder.header("MCP-Protocol-Version", protocolVersion);
        }
        if (apiKey != null && !apiKey.isBlank()
                && ("API_KEY".equalsIgnoreCase(authType)
                || "BEARER".equalsIgnoreCase(authType))) {
            builder.header("Authorization", "Bearer " + apiKey);
        }
    }

    private void failAll(McpProtocolException failure) {
        messageEndpoint.completeExceptionally(failure);
        pending.values().forEach(future -> future.completeExceptionally(failure));
        pending.clear();
    }

    private static String idOf(JsonNode message) {
        JsonNode id = message == null ? null : message.get("id");
        return id == null || id.isNull() ? null : id.asText();
    }

    private static String safeMessage(Exception e) {
        return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
    }
}
