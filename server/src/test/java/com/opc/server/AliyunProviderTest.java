package com.opc.server;

import com.opc.server.ai.AiTaskRequest;
import com.opc.server.ai.AiTaskResult;
import com.opc.server.ai.ProgressListener;
import com.opc.server.ai.ProviderNames;
import com.opc.server.ai.impl.AliyunCosyVoiceTtsProvider;
import com.opc.server.ai.impl.AliyunKlingVideoProvider;
import com.opc.server.config.AliyunCosyVoiceTtsProperties;
import com.opc.server.config.AliyunKlingVideoProperties;
import com.opc.server.config.StorageProperties;
import com.opc.server.entity.enums.TaskType;
import com.opc.server.storage.FileStorageService;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class AliyunProviderTest {

    private HttpServer server;
    private int port;
    private final AtomicReference<String> lastBody = new AtomicReference<>();
    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/create-video", exchange -> {
            lastBody.set(readBody(exchange));
            respond(exchange, 200, """
                    {"output":{"task_id":"kling-job-1","task_status":"PENDING"},
                     "request_id":"req-create"}
                    """);
        });
        server.createContext("/tasks/kling-job-1", exchange ->
                respond(exchange, 200, """
                        {"output":{"task_id":"kling-job-1","task_status":"SUCCEEDED",
                         "video_url":"https://cdn.example/kling.mp4"},
                         "usage":{"duration":5,"size":"1280*720","fps":24},
                         "request_id":"req-query"}
                        """));
        server.createContext("/create-tts", exchange -> {
            lastBody.set(readBody(exchange));
            respond(exchange, 200, """
                    {"output":{"audio":{"url":"https://cdn.example/cosy.mp3"}},
                     "request_id":"req-tts"}
                    """);
        });
        server.start();
        port = server.getAddress().getPort();
    }

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void klingProviderSubmitsAndQueriesAsyncVideo() {
        AliyunKlingVideoProperties properties = new AliyunKlingVideoProperties();
        properties.setEnabled(true);
        properties.setBaseUrl("http://127.0.0.1:" + port);
        properties.setApiKey("test-key");
        properties.setModel("kling/kling-v3-omni-video-generation");
        properties.setCreatePath("/create-video");
        properties.setQueryPath("/tasks/{{providerTaskId}}");

        AliyunKlingVideoProvider provider =
                new AliyunKlingVideoProvider(properties, objectMapper);
        AiTaskRequest request = new AiTaskRequest(
                "task-kling-1", TaskType.IMAGE_TO_VIDEO,
                "人物头发被微风吹动", "画面抖动", "https://cdn.example/frame.png",
                "aliyun_kling_video_v1", properties.getModel(),
                20, 6.0, 1024, 576, null, 0,
                Map.of("durationSeconds", 5, "mode", "720p"));

        AiTaskResult submitted = provider.submit(request, ProgressListener.NOOP);
        assertThat(submitted.success()).isTrue();
        assertThat(submitted.isAsync()).isTrue();
        assertThat(submitted.providerTaskId()).isEqualTo("kling-job-1");
        assertThat(lastBody.get())
                .contains("\"first_frame\"")
                .contains("https://cdn.example/frame.png")
                .contains("\"duration\":5")
                .contains("\"mode\":\"std\"");

        AiTaskResult queried = provider.query("kling-job-1");
        assertThat(queried.success()).isTrue();
        assertThat(queried.resultUrl()).isEqualTo("https://cdn.example/kling.mp4");
        assertThat(queried.resultJson()).contains("\"durationSec\":5")
                .contains("\"width\":1280").contains("\"height\":720");
        assertThat(provider.getName()).isEqualTo(ProviderNames.ALIYUN_VIDEO);
    }

    @Test
    void cosyVoiceProviderCallsSpeechSynthesizer(@TempDir Path tempDir) {
        StorageProperties storageProperties = new StorageProperties();
        storageProperties.setUploadDir(tempDir.toString());
        FileStorageService storage = new FileStorageService(storageProperties);

        AliyunCosyVoiceTtsProperties properties = new AliyunCosyVoiceTtsProperties();
        properties.setEnabled(true);
        properties.setBaseUrl("http://127.0.0.1:" + port);
        properties.setApiKey("test-key");
        properties.setModel("cosyvoice-v3-plus");
        properties.setVoice("longanyang");
        properties.setCreatePath("/create-tts");

        AliyunCosyVoiceTtsProvider provider =
                new AliyunCosyVoiceTtsProvider(properties, objectMapper, storage);
        AiTaskRequest request = new AiTaskRequest(
                "task-tts-1", TaskType.TEXT_TO_AUDIO,
                "欢迎使用 CosyVoice", null, null,
                "aliyun_cosyvoice_v1", properties.getModel(),
                0, null, 0, 0, null, 0,
                Map.of("voiceCode", "warm_female", "format", "MP3", "speed", 1.1));

        AiTaskResult result = provider.submit(request, ProgressListener.NOOP);

        assertThat(result.success()).isTrue();
        assertThat(result.resultUrl()).isEqualTo("https://cdn.example/cosy.mp3");
        assertThat(lastBody.get())
                .contains("\"text\":\"欢迎使用 CosyVoice\"")
                .contains("\"voice\":\"longanyang\"")
                .contains("\"format\":\"mp3\"")
                .contains("\"rate\":1.1");
        assertThat(result.resultJson()).contains("\"kind\":\"audio\"");
        assertThat(provider.getName()).isEqualTo(ProviderNames.ALIYUN_TTS);
    }

    private String readBody(HttpExchange exchange) throws IOException {
        return new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
    }

    private void respond(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }
}
