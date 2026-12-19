package com.opc.server.mcp.server;

import com.opc.server.common.BizException;
import com.opc.server.entity.McpServerCallLog;
import com.opc.server.repository.McpServerCallLogRepository;
import com.opc.server.service.AccessTokenService;
import org.springframework.stereotype.Service;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** OPC 只读 MCP Server 的 JSON-RPC 协议实现。 */
@Service
public class OpcMcpProtocolService {

    public static final String PROTOCOL_VERSION = "2025-06-18";
    private static final Set<String> SUPPORTED_VERSIONS =
            Set.of("2024-11-05", "2025-03-26", "2025-06-18");
    private static final int MAX_CALLS_PER_MINUTE = 120;

    private final AccessTokenService accessTokenService;
    private final OpcMcpToolRegistry registry;
    private final McpServerCallLogRepository callLogRepository;
    private final ObjectMapper objectMapper;
    private final ConcurrentHashMap<Long, RateWindow> rates = new ConcurrentHashMap<>();

    public OpcMcpProtocolService(AccessTokenService accessTokenService,
                                 OpcMcpToolRegistry registry,
                                 McpServerCallLogRepository callLogRepository,
                                 ObjectMapper objectMapper) {
        this.accessTokenService = accessTokenService;
        this.registry = registry;
        this.callLogRepository = callLogRepository;
        this.objectMapper = objectMapper;
    }

    public Response handle(String authorization, String protocolHeader, JsonNode body) {
        AccessTokenService.Principal principal;
        try {
            principal = accessTokenService.authenticate(bearer(authorization));
        } catch (BizException error) {
            return new Response(401, errorEnvelope(null, -32001, error.getMessage()),
                    "Bearer realm=\"opc-mcp\"");
        }
        if (protocolHeader != null && !protocolHeader.isBlank()
                && !SUPPORTED_VERSIONS.contains(protocolHeader.trim())) {
            return new Response(200, errorEnvelope(body == null ? null : body.get("id"),
                    -32600, "不支持的 MCP-Protocol-Version：" + protocolHeader), null);
        }
        if (body == null || !body.isObject()) {
            return new Response(200, errorEnvelope(null, -32700, "JSON-RPC 消息不是对象"), null);
        }
        JsonNode id = body.get("id");
        String method = body.path("method").asText("");
        if (id == null || id.isNull()) {
            return new Response(202, null, null);
        }
        try {
            Object result = switch (method) {
                case "initialize" -> initialize();
                case "ping" -> Map.of();
                case "tools/list" -> Map.of("tools", registry.listTools(principal.scopes()));
                case "tools/call" -> callTool(principal, body.path("params"));
                default -> throw new RpcError(-32601, "未知 MCP 方法：" + method);
            };
            return new Response(200, successEnvelope(id, result), null);
        } catch (RpcError error) {
            return new Response(200, errorEnvelope(id, error.code, error.getMessage()), null);
        } catch (Exception error) {
            return new Response(200, errorEnvelope(id, -32603,
                    safeMessage(error)), null);
        }
    }

    private Map<String, Object> initialize() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("protocolVersion", PROTOCOL_VERSION);
        result.put("capabilities", Map.of("tools", Map.of("listChanged", false)));
        result.put("serverInfo", Map.of(
                "name", "opc-ai-creator",
                "title", "OPC AI 创作平台",
                "version", "1.0.0"
        ));
        result.put("instructions",
                "OPC MCP Server 提供当前令牌所属用户的只读订单、创作线路、模型、任务和作品查询。"
                        + "工具参数中不能指定 userId，所有数据都按访问令牌所属用户隔离。");
        return result;
    }

    private Map<String, Object> callTool(AccessTokenService.Principal principal,
                                         JsonNode params) {
        if (!allow(principal.tokenId())) {
            throw new RpcError(-32002, "调用过于频繁，请稍后重试");
        }
        String name = params.path("name").asText("");
        Map<String, Object> arguments = params.has("arguments")
                && !params.get("arguments").isNull()
                ? objectMapper.convertValue(params.get("arguments"),
                new TypeReference<Map<String, Object>>() { })
                : Map.of();
        long start = System.currentTimeMillis();
        try {
            Object value = registry.call(principal, name, arguments);
            JsonNode structured = objectMapper.valueToTree(value);
            String text = objectMapper.writeValueAsString(value);
            record(principal, name, arguments, true,
                    System.currentTimeMillis() - start, null);
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("content", List.of(Map.of("type", "text", "text", text)));
            result.put("structuredContent", structured);
            result.put("isError", false);
            return result;
        } catch (OpcMcpToolRegistry.UnknownToolException error) {
            throw new RpcError(-32602, error.getMessage());
        } catch (Exception error) {
            // 业务错误与 Scope 拒绝按 MCP 规范放入工具结果的 isError，而不是协议错误。
            String message = safeMessage(error);
            record(principal, name, arguments, false,
                    System.currentTimeMillis() - start, message);
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("content", List.of(Map.of("type", "text", "text", message)));
            result.put("isError", true);
            return result;
        }
    }

    private void record(AccessTokenService.Principal principal, String tool,
                        Map<String, Object> args, boolean success,
                        long elapsed, String error) {
        try {
            String input = objectMapper.writeValueAsString(args);
            callLogRepository.save(McpServerCallLog.builder()
                    .userId(principal.userId())
                    .tokenId(principal.tokenId())
                    .toolName(tool)
                    .inputJson(truncate(input, 4000))
                    .success(success)
                    .elapsedMs(elapsed)
                    .errorMsg(truncate(error, 1000))
                    .build());
        } catch (Exception ignored) {
            // 审计失败不能改变工具调用结果。
        }
    }

    private boolean allow(Long tokenId) {
        long minute = System.currentTimeMillis() / 60_000L;
        RateWindow window = rates.compute(tokenId, (key, old) ->
                old == null || old.minute() != minute
                        ? new RateWindow(minute, 1)
                        : new RateWindow(minute, old.count() + 1));
        return window.count() <= MAX_CALLS_PER_MINUTE;
    }

    private Map<String, Object> successEnvelope(JsonNode id, Object result) {
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("jsonrpc", "2.0");
        envelope.put("id", id);
        envelope.put("result", result);
        return envelope;
    }

    private Map<String, Object> errorEnvelope(JsonNode id, int code, String message) {
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("jsonrpc", "2.0");
        envelope.put("id", id);
        envelope.put("error", Map.of("code", code, "message", message));
        return envelope;
    }

    private static String bearer(String header) {
        if (header == null || !header.startsWith("Bearer ")) return null;
        return header.substring(7).trim();
    }

    private static String truncate(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }

    private static String safeMessage(Throwable error) {
        return error.getMessage() == null || error.getMessage().isBlank()
                ? error.getClass().getSimpleName() : error.getMessage();
    }

    private record RateWindow(long minute, int count) {
    }

    private static final class RpcError extends RuntimeException {
        private final int code;

        private RpcError(int code, String message) {
            super(message);
            this.code = code;
        }
    }

    public record Response(int status, Object body, String authenticateHeader) {
    }
}
