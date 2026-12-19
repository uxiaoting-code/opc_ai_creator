package com.opc.server.mcp;

/** MCP 协议或传输异常。消息会直接展示到管理端，不能包含 API Key。 */
public class McpProtocolException extends RuntimeException {

    public McpProtocolException(String message) {
        super(message);
    }

    public McpProtocolException(String message, Throwable cause) {
        super(message, cause);
    }
}
