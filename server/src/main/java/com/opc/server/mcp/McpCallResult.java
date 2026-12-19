package com.opc.server.mcp;

/** 一次 MCP `tools/call` 的归一化结果。 */
public record McpCallResult(
        boolean success,
        String content,
        String errorMessage
) {
}
