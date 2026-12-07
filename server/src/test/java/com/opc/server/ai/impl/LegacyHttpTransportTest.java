package com.opc.server.ai.impl;

import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class LegacyHttpTransportTest {

    @Test
    void sendsPostWithoutJdkHttpClient() throws Exception {
        AtomicReference<Throwable> serverFailure = new AtomicReference<>();
        AtomicReference<String> requestLine = new AtomicReference<>();

        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            Thread responder = new Thread(() -> {
                try (Socket socket = server.accept()) {
                    BufferedReader reader = new BufferedReader(new InputStreamReader(
                            socket.getInputStream(), StandardCharsets.UTF_8));
                    requestLine.set(reader.readLine());
                    int contentLength = 0;
                    String line;
                    while ((line = reader.readLine()) != null && !line.isEmpty()) {
                        if (line.regionMatches(true, 0, "Content-Length:", 0, 15)) {
                            contentLength = Integer.parseInt(line.substring(15).trim());
                        }
                    }
                    if (contentLength > 0) {
                        reader.read(new char[contentLength]);
                    }

                    byte[] body = "{\"ok\":true}".getBytes(StandardCharsets.UTF_8);
                    String headers = "HTTP/1.1 200 OK\r\n"
                            + "Content-Type: application/json\r\n"
                            + "Content-Length: " + body.length + "\r\n"
                            + "Connection: close\r\n\r\n";
                    OutputStream output = socket.getOutputStream();
                    output.write(headers.getBytes(StandardCharsets.UTF_8));
                    output.write(body);
                    output.flush();
                } catch (Throwable error) {
                    serverFailure.set(error);
                }
            }, "legacy-http-test-server");
            responder.start();

            LegacyHttpTransport.Response response = LegacyHttpTransport.send(
                    "POST",
                    URI.create("http://127.0.0.1:" + server.getLocalPort() + "/test"),
                    "{\"prompt\":\"hello\"}",
                    Map.of("Content-Type", "application/json"),
                    Duration.ofSeconds(5));

            responder.join(5_000);

            assertThat(serverFailure.get()).isNull();
            assertThat(requestLine.get()).startsWith("POST /test ");
            assertThat(response.statusCode()).isEqualTo(200);
            assertThat(response.body()).isEqualTo("{\"ok\":true}");
        }
    }
}