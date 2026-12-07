package com.opc.server.ai.langchain;

import dev.langchain4j.exception.HttpException;
import dev.langchain4j.http.client.HttpClient;
import dev.langchain4j.http.client.HttpClientBuilder;
import dev.langchain4j.http.client.HttpRequest;
import dev.langchain4j.http.client.SuccessfulHttpResponse;
import dev.langchain4j.http.client.sse.ServerSentEventListener;
import dev.langchain4j.http.client.sse.ServerSentEventParser;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * LangChain4j HTTP 客户端适配器，使用 HttpURLConnection。
 *
 * <p>部分 Windows/JDK 组合下，LangChain4j 默认的 JDK HttpClient 在初始化
 * Selector 时无法建立内部 loopback channel，真实模型尚未发请求就会失败。
 * 这里改用兼容性更好的 HttpURLConnection，保持 LangChain4j 的 ChatModel、
 * Tool Calling 和结构化响应能力不变。
 */
public class UrlConnectionHttpClientBuilder implements HttpClientBuilder {

    private Duration connectTimeout = Duration.ofSeconds(10);
    private Duration readTimeout = Duration.ofSeconds(60);

    @Override
    public Duration connectTimeout() {
        return connectTimeout;
    }

    @Override
    public UrlConnectionHttpClientBuilder connectTimeout(Duration timeout) {
        if (timeout != null) this.connectTimeout = timeout;
        return this;
    }

    @Override
    public Duration readTimeout() {
        return readTimeout;
    }

    @Override
    public UrlConnectionHttpClientBuilder readTimeout(Duration timeout) {
        if (timeout != null) this.readTimeout = timeout;
        return this;
    }

    @Override
    public HttpClient build() {
        return new Client(connectTimeout, readTimeout);
    }

    private static final class Client implements HttpClient {

        private final int connectTimeoutMs;
        private final int readTimeoutMs;

        private Client(Duration connectTimeout, Duration readTimeout) {
            this.connectTimeoutMs = durationMillis(connectTimeout);
            this.readTimeoutMs = durationMillis(readTimeout);
        }

        @Override
        public SuccessfulHttpResponse execute(HttpRequest request) {
            HttpURLConnection connection = null;
            try {
                connection = (HttpURLConnection) URI.create(request.url()).toURL().openConnection();
                connection.setRequestMethod(request.method().name());
                connection.setConnectTimeout(connectTimeoutMs);
                connection.setReadTimeout(readTimeoutMs);
                connection.setInstanceFollowRedirects(true);

                for (Map.Entry<String, List<String>> header : request.headers().entrySet()) {
                    if (header.getKey() == null || header.getValue() == null) continue;
                    for (String value : header.getValue()) {
                        connection.addRequestProperty(header.getKey(), value);
                    }
                }

                if (request.body() != null) {
                    connection.setDoOutput(true);
                    byte[] bytes = request.body().getBytes(StandardCharsets.UTF_8);
                    connection.setFixedLengthStreamingMode(bytes.length);
                    try (var output = connection.getOutputStream()) {
                        output.write(bytes);
                    }
                }

                int status = connection.getResponseCode();
                String body = readBody(status >= 400
                        ? connection.getErrorStream()
                        : connection.getInputStream());
                if (status < 200 || status >= 300) {
                    throw new HttpException(status, body);
                }

                return SuccessfulHttpResponse.builder()
                        .statusCode(status)
                        .headers(responseHeaders(connection))
                        .body(body)
                        .build();
            } catch (HttpException e) {
                throw e;
            } catch (Exception e) {
                throw new RuntimeException("HTTP request failed: " + e.getMessage(), e);
            } finally {
                if (connection != null) connection.disconnect();
            }
        }

        @Override
        public void execute(HttpRequest request,
                            ServerSentEventParser parser,
                            ServerSentEventListener listener) {
            throw new UnsupportedOperationException(
                    "Streaming is not enabled for the compatible HttpURLConnection client");
        }

        private static Map<String, List<String>> responseHeaders(HttpURLConnection connection) {
            Map<String, List<String>> headers = new LinkedHashMap<>();
            connection.getHeaderFields().forEach((key, value) -> {
                if (key != null && value != null) {
                    headers.put(key, List.copyOf(value));
                }
            });
            return headers;
        }

        private static String readBody(InputStream stream) throws Exception {
            if (stream == null) return "";
            try (stream) {
                return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            }
        }

        private static int durationMillis(Duration duration) {
            if (duration == null || duration.isZero() || duration.isNegative()) {
                return 0;
            }
            long millis = duration.toMillis();
            return (int) Math.min(Integer.MAX_VALUE, millis);
        }
    }
}
