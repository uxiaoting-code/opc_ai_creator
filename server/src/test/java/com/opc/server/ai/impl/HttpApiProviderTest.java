package com.opc.server.ai.impl;

import com.opc.server.ai.AiTaskRequest;
import com.opc.server.ai.AiTaskResult;
import com.opc.server.ai.ProgressListener;
import com.opc.server.ai.ProviderRuntimeConfig;
import com.opc.server.entity.enums.TaskType;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class HttpApiProviderTest {

    @Test
    void selectedProviderModelOverridesSkillSnapshotModelName() {
        ProviderRuntimeConfig config = new ProviderRuntimeConfig(
                "http",
                "火山 Seedream",
                "doubao-seedream-5-5-261028",
                "IMAGE",
                "https://ark.cn-beijing.volces.com/api/v3",
                "NONE",
                null,
                null,
                null,
                "POST",
                "/images/generations",
                "application/json",
                null,
                null,
                "{\"model\":\"{{modelName}}\",\"prompt\":\"{{prompt}}\"}",
                null,
                "data.0.url",
                null,
                "error.message",
                null,
                30);
        AiTaskRequest request = new AiTaskRequest(
                "task-001",
                TaskType.TEXT_TO_IMAGE,
                "一只橘猫",
                null,
                null,
                "anime_v1",
                "doubao-seedream-5-5-261028",
                28,
                7.5,
                1024,
                1024,
                null,
                0,
                Map.of("modelName", "sd-xl-anime"));

        Map<String, String> vars = new HttpApiProvider(new ObjectMapper())
                .buildVars(config, request);

        assertThat(vars.get("modelName"))
                .isEqualTo("doubao-seedream-5-5-261028");
    }

    @Test
    void translatesCopyrightRestrictionIntoActionableMessage() {
        String message = new HttpApiProvider(new ObjectMapper()).friendlyError(
                "The request failed because the output image may be related to copyright "
                        + "restrictions. Request id: 021798168454006f836aa75e744066f138d0c171bcc77791affce");

        assertThat(message)
                .contains("版权保护", "完全原创", "021798168454006f836aa75e744066f138d0c171bcc77791affce");
    }

    @Test
    void submitUsesCompatibleTransportAndParsesConfiguredResult() throws Exception {
        AtomicReference<String> requestLine = new AtomicReference<>();
        AtomicReference<String> authorization = new AtomicReference<>();
        AtomicReference<Throwable> serverFailure = new AtomicReference<>();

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
                        if (line.regionMatches(true, 0, "Authorization:", 0, 14)) {
                            authorization.set(line.substring(14).trim());
                        }
                    }
                    if (contentLength > 0) {
                        char[] ignored = new char[contentLength];
                        reader.read(ignored);
                    }

                    byte[] body = "{\"data\":[{\"url\":\"https://media.example/result.png\"}]}"
                            .getBytes(StandardCharsets.UTF_8);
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
            }, "http-api-provider-test-server");
            responder.start();

            ProviderRuntimeConfig config = new ProviderRuntimeConfig(
                    "http",
                    "火山 Seedream",
                    "doubao-seedream-5-5-261028",
                    "IMAGE",
                    "http://127.0.0.1:" + server.getLocalPort(),
                    "API_KEY",
                    "test-key",
                    "Authorization",
                    null,
                    "POST",
                    "/images/generations",
                    "application/json",
                    null,
                    null,
                    "{\"model\":\"{{modelName}}\",\"prompt\":\"{{prompt}}\"}",
                    null,
                    "data.0.url",
                    null,
                    "error.message",
                    null,
                    5);
            AiTaskRequest request = new AiTaskRequest(
                    "task-002",
                    TaskType.TEXT_TO_IMAGE,
                    "a studio portrait",
                    null,
                    null,
                    "realistic_v1",
                    "doubao-seedream-5-5-261028",
                    30,
                    7.0,
                    1024,
                    1024,
                    null,
                    0,
                    Map.of());

            AiTaskResult result = new HttpApiProvider(new ObjectMapper())
                    .submit(config, request, ProgressListener.NOOP);

            responder.join(5_000);

            assertThat(serverFailure.get()).isNull();
            assertThat(requestLine.get()).startsWith("POST /images/generations ");
            assertThat(authorization.get()).isEqualTo("Bearer test-key");
            assertThat(result.success()).isTrue();
            assertThat(result.resultUrl()).isEqualTo("https://media.example/result.png");
            assertThat(result.errorMessage()).isNull();
        }
    }
}
