package com.opc.server.mcp;

import com.opc.server.entity.McpServer;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.time.Duration;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * MCP 长连接/会话管理。
 *
 * <p>STDIO 和旧 SSE 需要保持进程或长连接；Streamable HTTP 需要保持协商后的会话 id。
 * 配置变化或删除 Server 时必须关闭旧会话，不能把上一次的认证信息继续复用。
 */
@Component
public class McpConnectionManager {

    private static final Set<String> HTTP_TRANSPORTS = Set.of("HTTP", "STREAMABLE_HTTP");

    private final ObjectMapper objectMapper;
    private final Duration connectTimeout;
    private final Duration requestTimeout;
    private final ConcurrentHashMap<Long, CachedClient> clients = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, Object> locks = new ConcurrentHashMap<>();

    public McpConnectionManager(
            ObjectMapper objectMapper,
            @Value("${opc.mcp.connect-timeout-seconds:10}") int connectTimeoutSeconds,
            @Value("${opc.mcp.request-timeout-seconds:30}") int requestTimeoutSeconds) {
        this.objectMapper = objectMapper;
        this.connectTimeout = Duration.ofSeconds(Math.max(1, connectTimeoutSeconds));
        this.requestTimeout = Duration.ofSeconds(Math.max(1, requestTimeoutSeconds));
    }

    public McpProtocolClient client(McpServer server) {
        if (server == null || server.getId() == null) {
            throw new McpProtocolException("MCP Server 尚未保存");
        }
        long id = server.getId();
        String fingerprint = fingerprint(server);
        Object lock = locks.computeIfAbsent(id, ignored -> new Object());
        synchronized (lock) {
            CachedClient cached = clients.get(id);
            if (cached != null && cached.fingerprint().equals(fingerprint)) {
                return cached.client();
            }
            closeUnlocked(id);
            McpMessageTransport transport = createTransport(server);
            McpProtocolClient client;
            try {
                client = McpProtocolClient.connect(
                        transport, objectMapper, connectTimeout, requestTimeout);
            } catch (RuntimeException e) {
                transport.close();
                throw e;
            }
            clients.put(id, new CachedClient(fingerprint, client));
            return client;
        }
    }

    public void invalidate(Long serverId) {
        if (serverId == null) {
            return;
        }
        Object lock = locks.computeIfAbsent(serverId, ignored -> new Object());
        synchronized (lock) {
            closeUnlocked(serverId);
        }
    }

    @PreDestroy
    public void shutdown() {
        for (Long id : clients.keySet()) {
            invalidate(id);
        }
    }

    private void closeUnlocked(Long serverId) {
        CachedClient removed = clients.remove(serverId);
        if (removed != null) {
            try {
                removed.client().close();
            } catch (Exception ignored) {
                // 关闭失败不应阻止配置更新或应用退出。
            }
        }
    }

    private McpMessageTransport createTransport(McpServer server) {
        String transport = server.getTransport() == null
                ? "HTTP" : server.getTransport().trim().toUpperCase();
        String endpoint = trimToNull(server.getEndpoint());
        if (endpoint != null && endpoint.startsWith("mock://")) {
            return new McpMockTransport(objectMapper);
        }
        if (HTTP_TRANSPORTS.contains(transport)) {
            return new McpStreamableHttpTransport(
                    endpointUri(endpoint, "HTTP"), server.getAuthType(), server.getApiKey(),
                    objectMapper);
        }
        if ("SSE".equals(transport)) {
            return new McpLegacySseTransport(
                    endpointUri(endpoint, "SSE"), server.getAuthType(), server.getApiKey(),
                    objectMapper, connectTimeout);
        }
        if ("STDIO".equals(transport)) {
            return new McpStdioTransport(
                    server.getCommand(), server.getEnvJson(), objectMapper);
        }
        throw new McpProtocolException("不支持的 MCP 传输方式：" + transport);
    }

    private static URI endpointUri(String endpoint, String transport) {
        if (endpoint == null || endpoint.isBlank()) {
            throw new McpProtocolException(transport + " MCP Server 缺少 endpoint");
        }
        try {
            URI uri = URI.create(endpoint);
            String scheme = uri.getScheme();
            if (scheme == null
                    || !("http".equalsIgnoreCase(scheme)
                    || "https".equalsIgnoreCase(scheme))) {
                throw new McpProtocolException(transport + " endpoint 只支持 http/https");
            }
            if (uri.getHost() == null || uri.getHost().isBlank()) {
                throw new McpProtocolException(transport + " endpoint 缺少主机名");
            }
            return uri;
        } catch (McpProtocolException e) {
            throw e;
        } catch (Exception e) {
            throw new McpProtocolException(transport + " endpoint 地址非法", e);
        }
    }

    private static String fingerprint(McpServer server) {
        // 只保存哈希结果，不把 API Key 留在缓存键或日志里。
        return String.valueOf(Objects.hash(
                server.getTransport(),
                server.getEndpoint(),
                server.getCommand(),
                server.getEnvJson(),
                server.getAuthType(),
                server.getApiKey()
        ));
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private record CachedClient(String fingerprint, McpProtocolClient client) {
    }
}
