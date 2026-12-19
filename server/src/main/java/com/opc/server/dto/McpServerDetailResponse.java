package com.opc.server.dto;

import java.time.LocalDateTime;

/**
 * MCP Server 编辑详情。
 *
 * <p>只返回连接配置和“是否已配置 API Key”，绝不把明文密钥送回浏览器。
 */
public record McpServerDetailResponse(
        Long id,
        String name,
        String transport,
        String endpoint,
        String command,
        String envJson,
        String authType,
        boolean apiKeyConfigured,
        String status,
        String protocolVersion,
        String lastError,
        LocalDateTime lastDiscoverAt,
        int toolCount,
        long enabledToolCount,
        LocalDateTime createdAt
) {
}
