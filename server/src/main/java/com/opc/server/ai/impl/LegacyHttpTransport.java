package com.opc.server.ai.impl;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

/**
 * Minimal blocking HTTP transport for provider calls.
 *
 * <p>The JDK {@link java.net.http.HttpClient} relies on NIO selector/loopback
 * resources. Some Windows/JDK installations fail to initialize those resources
 * with {@code Unable to establish loopback connection}. Provider integrations
 * are blocking calls already, so {@link HttpURLConnection} is a reliable fallback
 * and keeps provider construction side-effect free.
 */
final class LegacyHttpTransport {

    private LegacyHttpTransport() {
    }

    record Response(int statusCode, String body) {
    }

    static Response send(String method,
                         URI uri,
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

            byte[] bodyBytes = body == null ? null : body.getBytes(StandardCharsets.UTF_8);
            if (bodyBytes != null) {
                connection.setDoOutput(true);
                connection.setFixedLengthStreamingMode(bodyBytes.length);
                try (OutputStream output = connection.getOutputStream()) {
                    output.write(bodyBytes);
                }
            }

            int status = connection.getResponseCode();
            InputStream responseStream = status >= 400
                    ? connection.getErrorStream()
                    : connection.getInputStream();
            String responseBody = responseStream == null
                    ? ""
                    : new String(responseStream.readAllBytes(), StandardCharsets.UTF_8);
            return new Response(status, responseBody);
        } finally {
            connection.disconnect();
        }
    }
}