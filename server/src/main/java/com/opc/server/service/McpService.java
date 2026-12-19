package com.opc.server.service;

import com.opc.server.common.BizException;
import com.opc.server.common.ErrorCode;
import com.opc.server.dto.McpInvokeRequest;
import com.opc.server.dto.McpInvokeResponse;
import com.opc.server.dto.McpServerDetailResponse;
import com.opc.server.dto.McpServerRequest;
import com.opc.server.dto.McpServerResponse;
import com.opc.server.dto.McpToolResponse;
import com.opc.server.entity.McpServer;
import com.opc.server.entity.McpTool;
import com.opc.server.mcp.McpCallResult;
import com.opc.server.mcp.McpConnectionManager;
import com.opc.server.mcp.McpProtocolClient;
import com.opc.server.mcp.McpRemoteTool;
import com.opc.server.repository.McpServerRepository;
import com.opc.server.repository.McpToolRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * MCP 接入服务。
 *
 * <p>管理端注册、发现、启停和试调用；AI 助手通过同一条客户端链路消费已启用工具。
 * 真实 Server 失败时返回真实错误，只有显式 {@code mock://} 地址才进入演示 Server。
 */
@Service
public class McpService {

    private static final Logger log = LoggerFactory.getLogger(McpService.class);
    private static final Set<String> TRANSPORTS =
            Set.of("HTTP", "STREAMABLE_HTTP", "SSE", "STDIO");

    private final McpServerRepository serverRepository;
    private final McpToolRepository toolRepository;
    private final ObjectMapper objectMapper;
    private final McpConnectionManager connectionManager;

    public McpService(McpServerRepository serverRepository,
                      McpToolRepository toolRepository,
                      ObjectMapper objectMapper,
                      McpConnectionManager connectionManager) {
        this.serverRepository = serverRepository;
        this.toolRepository = toolRepository;
        this.objectMapper = objectMapper;
        this.connectionManager = connectionManager;
    }

    // =========================================================================
    // Server
    // =========================================================================

    @Transactional(readOnly = true)
    public List<McpServerResponse> listServers() {
        return serverRepository.findAllByDeletedFalseOrderByIdAsc().stream()
                .map(this::toServerResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public McpServerDetailResponse getServerDetail(Long id) {
        return toDetail(loadServer(id));
    }

    @Transactional
    public McpServerResponse createServer(McpServerRequest request) {
        String transport = requireTransport(request.transport());
        validateConnection(transport, request.endpoint(), request.command(),
                request.envJson(), request.authType());
        McpServer server = McpServer.builder()
                .name(request.name().trim())
                .transport(transport)
                .endpoint(trimToNull(request.endpoint()))
                .command(trimToNull(request.command()))
                .envJson(trimToNull(request.envJson()))
                .authType(normalizeAuthType(request.authType()))
                .apiKey(trimToNull(request.apiKey()))
                .status("OFFLINE")
                .protocolVersion(null)
                .lastError(null)
                .toolCount(0)
                .deleted(false)
                .build();
        return toServerResponse(serverRepository.save(server));
    }

    @Transactional
    public McpServerResponse updateServer(Long id, McpServerRequest request) {
        McpServer server = loadServer(id);
        String transport = requireTransport(request.transport());
        validateConnection(transport, request.endpoint(), request.command(),
                request.envJson(), request.authType());

        connectionManager.invalidate(id);
        server.setName(request.name().trim());
        server.setTransport(transport);
        server.setEndpoint(trimToNull(request.endpoint()));
        server.setCommand(trimToNull(request.command()));
        server.setEnvJson(trimToNull(request.envJson()));
        server.setAuthType(normalizeAuthType(request.authType()));
        if (request.apiKey() != null && !request.apiKey().isBlank()
                && !request.apiKey().startsWith("****")) {
            server.setApiKey(request.apiKey().trim());
        }
        server.setStatus("OFFLINE");
        server.setProtocolVersion(null);
        server.setLastError(null);
        server.setLastDiscoverAt(null);
        server.setToolCount(0);
        McpServer saved = serverRepository.save(server);
        retireTools(id);
        return toServerResponse(saved);
    }

    @Transactional
    public void deleteServer(Long id) {
        McpServer server = loadServer(id);
        connectionManager.invalidate(id);
        server.setDeleted(true);
        server.setStatus("OFFLINE");
        serverRepository.save(server);
        retireTools(id);
    }

    // =========================================================================
    // 发现 / 工具
    // =========================================================================

    public List<McpToolResponse> discover(Long serverId) {
        McpServer server = loadServer(serverId);
        try {
            McpProtocolClient client = connectionManager.client(server);
            List<McpRemoteTool> definitions = client.listTools();
            List<McpTool> saved = syncTools(serverId, definitions);

            server.setLastDiscoverAt(LocalDateTime.now());
            server.setToolCount(saved.size());
            server.setProtocolVersion(client.protocolVersion());
            server.setLastError(null);
            server.setStatus("ONLINE");
            serverRepository.save(server);

            log.info("MCP 服务 {} 发现 {} 个工具，协议={}",
                    server.getName(), saved.size(), client.protocolVersion());
            return saved.stream().map(McpToolResponse::from).toList();
        } catch (Exception error) {
            String message = safeMessage(error);
            server.setStatus("ERROR");
            server.setLastError(truncate(message, 1000));
            serverRepository.save(server);
            connectionManager.invalidate(serverId);
            throw new BizException(ErrorCode.MCP_DISCOVER_FAILED,
                    "MCP 工具发现失败：" + message);
        }
    }

    @Transactional(readOnly = true)
    public List<McpToolResponse> listTools(Long serverId) {
        loadServer(serverId);
        return toolRepository.findByServerIdAndDeletedFalseOrderByIdAsc(serverId).stream()
                .map(McpToolResponse::from)
                .toList();
    }

    @Transactional
    public McpToolResponse enableTool(Long toolId, boolean enabled) {
        McpTool tool = loadTool(toolId);
        tool.setEnabled(enabled);
        return McpToolResponse.from(toolRepository.save(tool));
    }

    /** 管理端试调用。被禁用的工具必须在发网络请求前拒绝。 */
    public McpInvokeResponse invoke(Long toolId, McpInvokeRequest request) {
        McpTool tool = loadEnabledTool(toolId);
        McpServer server = loadServer(tool.getServerId());
        Map<String, Object> params = request == null || request.params() == null
                ? Map.of() : request.params();
        return invokeOnServer(server, tool, params);
    }

    /** AI 助手与智能体节点共用入口，同样遵守 enabled 开关。 */
    public McpInvokeResponse invokeForAi(Long toolId, Map<String, Object> params) {
        McpTool tool = loadEnabledTool(toolId);
        McpServer server = loadServer(tool.getServerId());
        return invokeOnServer(server, tool, params == null ? Map.of() : params);
    }

    @Transactional(readOnly = true)
    public List<McpTool> listRunnableTools() {
        List<McpTool> result = new ArrayList<>();
        for (McpTool tool : toolRepository.findByEnabledTrueAndDeletedFalseOrderByIdAsc()) {
            McpServer server = serverRepository.findByIdAndDeletedFalse(tool.getServerId())
                    .orElse(null);
            if (server != null && "ONLINE".equalsIgnoreCase(server.getStatus())) {
                result.add(tool);
            }
        }
        return result;
    }

    @Transactional(readOnly = true)
    public Optional<McpTool> findToolByKey(String toolKey) {
        if (toolKey == null || toolKey.isBlank()) {
            return Optional.empty();
        }
        return toolRepository.findByToolKeyAndDeletedFalse(toolKey.trim());
    }

    // =========================================================================
    // 内部执行
    // =========================================================================

    private McpInvokeResponse invokeOnServer(McpServer server, McpTool tool,
                                             Map<String, Object> params) {
        long start = System.currentTimeMillis();
        try {
            McpProtocolClient client = connectionManager.client(server);
            McpCallResult result = client.callTool(tool.getToolName(), params);
            tool.setLastInvokedAt(LocalDateTime.now());
            toolRepository.save(tool);

            // 工具返回 isError=true 说明协议连接正常，是远端工具逻辑失败。
            server.setStatus("ONLINE");
            server.setProtocolVersion(client.protocolVersion());
            server.setLastError(result.success() ? null : truncate(result.errorMessage(), 1000));
            serverRepository.save(server);
            return new McpInvokeResponse(
                    result.success(),
                    System.currentTimeMillis() - start,
                    result.content(),
                    result.errorMessage()
            );
        } catch (Exception error) {
            String message = safeMessage(error);
            server.setStatus("ERROR");
            server.setLastError(truncate(message, 1000));
            serverRepository.save(server);
            connectionManager.invalidate(server.getId());
            log.warn("MCP 工具调用失败 {}：{}", tool.getToolKey(), message);
            return new McpInvokeResponse(
                    false,
                    System.currentTimeMillis() - start,
                    null,
                    message
            );
        }
    }

    private List<McpTool> syncTools(Long serverId, List<McpRemoteTool> definitions) {
        List<McpTool> existing = toolRepository.findAllByServerIdOrderByIdAsc(serverId);
        Map<String, McpTool> byName = new LinkedHashMap<>();
        for (McpTool tool : existing) {
            byName.put(tool.getToolName(), tool);
        }

        Set<String> seen = new LinkedHashSet<>();
        List<McpTool> saved = new ArrayList<>();
        for (McpRemoteTool def : definitions) {
            seen.add(def.name());
            McpTool tool = byName.get(def.name());
            boolean wasDeleted = tool != null && Boolean.TRUE.equals(tool.getDeleted());
            if (tool == null) {
                tool = new McpTool();
                tool.setServerId(serverId);
                tool.setToolName(def.name());
                tool.setEnabled(true);
            } else if (wasDeleted) {
                tool.setEnabled(true);
            }
            tool.setToolKey(toolKey(serverId, def.name()));
            tool.setDisplayName(defaultIfBlank(def.displayName(), def.name()));
            tool.setDescription(trimToNull(def.description()));
            tool.setInputSchema(defaultIfBlank(def.inputSchema(), "{}"));
            tool.setDeleted(false);
            saved.add(toolRepository.save(tool));
        }

        for (McpTool tool : existing) {
            if (!seen.contains(tool.getToolName())
                    && !Boolean.TRUE.equals(tool.getDeleted())) {
                tool.setDeleted(true);
                tool.setEnabled(false);
                toolRepository.save(tool);
            }
        }
        return saved;
    }

    private void retireTools(Long serverId) {
        for (McpTool tool : toolRepository.findAllByServerIdOrderByIdAsc(serverId)) {
            if (!Boolean.TRUE.equals(tool.getDeleted())) {
                tool.setDeleted(true);
                tool.setEnabled(false);
                toolRepository.save(tool);
            }
        }
    }

    private McpServer loadServer(Long id) {
        return serverRepository.findByIdAndDeletedFalse(id)
                .orElseThrow(() -> new BizException(ErrorCode.MCP_SERVER_NOT_FOUND));
    }

    private McpTool loadTool(Long id) {
        return toolRepository.findByIdAndDeletedFalse(id)
                .orElseThrow(() -> new BizException(ErrorCode.MCP_TOOL_NOT_FOUND));
    }

    private McpTool loadEnabledTool(Long id) {
        McpTool tool = loadTool(id);
        if (!Boolean.TRUE.equals(tool.getEnabled())) {
            throw new BizException(ErrorCode.MCP_TOOL_DISABLED);
        }
        return tool;
    }

    private McpServerResponse toServerResponse(McpServer server) {
        long enabled = toolRepository
                .countByServerIdAndEnabledTrueAndDeletedFalse(server.getId());
        return new McpServerResponse(
                server.getId(),
                server.getName(),
                server.getTransport(),
                server.getEndpoint(),
                server.getStatus(),
                server.getProtocolVersion(),
                server.getLastError(),
                server.getLastDiscoverAt(),
                server.getToolCount() == null ? 0 : server.getToolCount(),
                enabled,
                server.getCreatedAt()
        );
    }

    private McpServerDetailResponse toDetail(McpServer server) {
        long enabled = toolRepository
                .countByServerIdAndEnabledTrueAndDeletedFalse(server.getId());
        return new McpServerDetailResponse(
                server.getId(),
                server.getName(),
                server.getTransport(),
                server.getEndpoint(),
                server.getCommand(),
                server.getEnvJson(),
                server.getAuthType(),
                server.getApiKey() != null && !server.getApiKey().isBlank(),
                server.getStatus(),
                server.getProtocolVersion(),
                server.getLastError(),
                server.getLastDiscoverAt(),
                server.getToolCount() == null ? 0 : server.getToolCount(),
                enabled,
                server.getCreatedAt()
        );
    }

    private String requireTransport(String transport) {
        String value = defaultIfBlank(transport, "HTTP").trim().toUpperCase();
        if (!TRANSPORTS.contains(value)) {
            throw new BizException(ErrorCode.MCP_TRANSPORT_UNSUPPORTED,
                    "transport 必须是 HTTP / SSE / STDIO");
        }
        return "STREAMABLE_HTTP".equals(value) ? "HTTP" : value;
    }

    private void validateConnection(String transport, String endpoint, String command,
                                    String envJson, String authType) {
        if ("STDIO".equals(transport)) {
            if (trimToNull(command) == null) {
                throw new BizException(ErrorCode.MCP_SERVER_CONFIG_INVALID,
                        "STDIO 模式必须填写 command");
            }
        } else {
            String value = trimToNull(endpoint);
            if (value == null) {
                throw new BizException(ErrorCode.MCP_SERVER_CONFIG_INVALID,
                        transport + " 模式必须填写 endpoint");
            }
            if (!value.startsWith("mock://")) {
                try {
                    URI uri = URI.create(value);
                    if (uri.getHost() == null
                            || (!"http".equalsIgnoreCase(uri.getScheme())
                            && !"https".equalsIgnoreCase(uri.getScheme()))) {
                        throw new IllegalArgumentException();
                    }
                } catch (Exception e) {
                    throw new BizException(ErrorCode.MCP_SERVER_CONFIG_INVALID,
                            "endpoint 必须是 http/https 地址，或 mock:// 演示地址");
                }
            }
        }
        if (envJson != null && !envJson.isBlank()) {
            try {
                JsonNode node = objectMapper.readTree(envJson);
                if (!node.isObject()) {
                    throw new IllegalArgumentException();
                }
            } catch (Exception e) {
                throw new BizException(ErrorCode.MCP_SERVER_CONFIG_INVALID,
                        "envJson 必须是 JSON 对象");
            }
        }
        String auth = normalizeAuthType(authType);
        if (!Set.of("NONE", "API_KEY", "BEARER").contains(auth)) {
            throw new BizException(ErrorCode.MCP_SERVER_CONFIG_INVALID,
                    "authType 只支持 NONE / API_KEY");
        }
    }

    private static String normalizeAuthType(String value) {
        return defaultIfBlank(value, "NONE").trim().toUpperCase();
    }

    private String toolKey(Long serverId, String toolName) {
        String safe = toolName.replaceAll("[^A-Za-z0-9_-]", "_");
        return "mcp_" + serverId + "_" + safe;
    }

    private static String safeMessage(Throwable error) {
        if (error == null) {
            return "未知错误";
        }
        String message = error.getMessage();
        return message == null || message.isBlank()
                ? error.getClass().getSimpleName() : message;
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }

    private static String defaultIfBlank(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
