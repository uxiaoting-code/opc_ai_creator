package com.opc.server.mcp;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

/**
 * MCP HTTP 传输的阻塞式请求助手。
 *
 * <p>不使用 {@code java.net.http.HttpClient}：部分 Windows/JDK 环境会在其
 * NIO selector 自管道初始化时报 {@code Unable to establish loopback connection}。
 * MCP 请求本身就是阻塞调用，{@link HttpURLConnection} 更兼容且不引入额外依赖。
 */
final class McpHttpTransportSupport {

    private McpHttpTransportSupport() {
    }

    record Response(int status, String contentType, String sessionId, String body) {
    }

    static Response send(URI uri,
                         String method,
                         String body,
                         Map<String, String> headers,
                         Duration timeout) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) uri.toURL().openConnection();
        try {
            connection.setRequestMethod(method);
            connection.setInstanceFollowRedirects(true);
            long timeoutMillis = Math.max(1L, timeout.toMillis());
            int timeoutValue = (int) Math.min(timeoutMillis, Integer.MAX_VALUE);
            connection.setConnectTimeout(Math.min(timeoutValue, 15_000));
            connection.setReadTimeout(timeoutValue);
            if (headers != null) {
                headers.forEach(connection::setRequestProperty);
            }
            if (body != null) {
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                connection.setDoOutput(true);
                connection.setFixedLengthStreamingMode(bytes.length);
                try (OutputStream output = connection.getOutputStream()) {
                    output.write(bytes);
                }
            }
            int status = connection.getResponseCode();
            InputStream stream = status >= 400
                    ? connection.getErrorStream() : connection.getInputStream();
            String responseBody = stream == null
                    ? "" : new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            if (stream != null) {
                stream.close();
            }
            return new Response(
                    status,
                    connection.getContentType(),
                    connection.getHeaderField("Mcp-Session-Id"),
                    responseBody
            );
        } finally {
            connection.disconnect();
        }
    }
}
