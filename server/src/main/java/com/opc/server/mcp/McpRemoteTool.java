package com.opc.server.mcp;

/** 从 MCP `tools/list` 读取的工具定义。 */
public record McpRemoteTool(
        String name,
        String displayName,
        String description,
        String inputSchema
) {
}
