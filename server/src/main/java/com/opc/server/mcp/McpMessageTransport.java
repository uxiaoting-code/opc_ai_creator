package com.opc.server.mcp;

import tools.jackson.databind.JsonNode;

import java.time.Duration;

/**
 * MCP JSON-RPC 消息传输。
 *
 * <p>协议层负责构造 JSON-RPC envelope；传输层只负责把消息送给服务端并取回对应响应。
 */
public interface McpMessageTransport extends AutoCloseable {

    /** 发送带 id 的请求并等待同 id 的 JSON-RPC 响应。 */
    JsonNode request(JsonNode message, Duration timeout);

    /** 发送 notification，不需要响应。 */
    void notify(JsonNode message, Duration timeout);

    /** initialize 协商完成后设置后续 HTTP 请求的协议版本头。 */
    default void setProtocolVersion(String protocolVersion) {
        // stdio、旧 SSE 和 mock 不需要额外请求头。
    }

    @Override
    void close();
}
