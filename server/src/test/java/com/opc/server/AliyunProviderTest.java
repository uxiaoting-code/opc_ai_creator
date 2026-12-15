package com.opc.server;

import com.opc.server.ai.AiProvider;
import com.opc.server.ai.AiProviderRouter;
import com.opc.server.ai.AiTaskRequest;
import com.opc.server.ai.AiTaskResult;
import com.opc.server.ai.ProgressListener;
import com.opc.server.ai.ProviderNames;
import com.opc.server.ai.ProviderRuntimeConfig;
import com.opc.server.ai.impl.AliyunCosyVoiceTtsProvider;
import com.opc.server.ai.impl.AliyunKlingVideoProvider;
import com.opc.server.config.AliyunCosyVoiceTtsProperties;
import com.opc.server.config.AliyunKlingVideoProperties;
import com.opc.server.config.StorageProperties;
import com.opc.server.entity.enums.TaskType;
import com.opc.server.storage.FileStorageService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.ObjectMapper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class AliyunProviderTest {

    private ServerSocket server;
    private volatile boolean running;
    private Thread serverThread;
    private int port;
    private final AtomicReference<String> lastBody = new AtomicReference<>();
    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void startServer() throws IOException {
        server = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
        port = server.getLocalPort();
        running = true;
        serverThread = new Thread(this::serve, "aliyun-provider-test-server");
        serverThread.setDaemon(true);
        serverThread.start();
    }

    @AfterEach
    void stopServer() throws InterruptedException {
        running = false;
        if (server != null) {
            try {
                server.close();
            } catch (IOException ignored) {
                // Test cleanup only.
            }
        }
        if (serverThread != null) {
            serverThread.join(2_000);
        }
    }

    @Test
    void klingProviderSubmitsAndQueriesAsyncVideo(@TempDir Path tempDir) {
        StorageProperties storageProperties = new StorageProperties();
        storageProperties.setUploadDir(tempDir.toString());
        FileStorageService storage = new FileStorageService(storageProperties);

        AliyunKlingVideoProperties properties = new AliyunKlingVideoProperties();
        properties.setEnabled(true);
        properties.setBaseUrl("http://127.0.0.1:" + port);
        properties.setApiKey("test-key");
        properties.setModel("kling/kling-v3-omni-video-generation");
        properties.setCreatePath("/create-video");
        properties.setQueryPath("/tasks/{{providerTaskId}}");

        AliyunKlingVideoProvider provider =
                new AliyunKlingVideoProvider(properties, objectMapper, storage);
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

    @Test
    void configuredProvidersUseDatabaseValuesWithoutEnvironment(@TempDir Path tempDir) {
        StorageProperties storageProperties = new StorageProperties();
        storageProperties.setUploadDir(tempDir.toString());
        FileStorageService storage = new FileStorageService(storageProperties);
        String baseUrl = "http://127.0.0.1:" + port;

        AliyunKlingVideoProperties videoProperties = new AliyunKlingVideoProperties();
        videoProperties.setCreatePath("/create-video");
        videoProperties.setQueryPath("/tasks/{{providerTaskId}}");
        AliyunKlingVideoProvider videoProvider = new AliyunKlingVideoProvider(
                videoProperties, objectMapper, storage);
        ProviderRuntimeConfig videoConfig = runtimeConfig(
                ProviderNames.ALIYUN_VIDEO,
                "kling/kling-v3-omni-video-generation",
                "VIDEO",
                baseUrl,
                "db-video-key");
        AiProvider routedVideo = new AiProviderRouter(List.of(videoProvider))
                .routeByConfig(videoConfig);

        assertThat(videoProvider.isAvailable()).isFalse();
        assertThat(routedVideo.isAvailable()).isTrue();
        AiTaskRequest videoRequest = new AiTaskRequest(
                "task-db-video", TaskType.IMAGE_TO_VIDEO,
                "轻微移动", null, "https://cdn.example/frame.png",
                "aliyun_kling_video_v1", videoConfig.modelName(),
                20, 6.0, 1024, 576, null, 0, Map.of("durationSeconds", 5));
        AiTaskResult submitted = routedVideo.submit(videoRequest, ProgressListener.NOOP);
        assertThat(submitted.success()).isTrue();
        assertThat(submitted.providerTaskId()).isEqualTo("kling-job-1");
        assertThat(routedVideo.query("kling-job-1").resultUrl())
                .isEqualTo("https://cdn.example/kling.mp4");

        AliyunCosyVoiceTtsProperties ttsProperties = new AliyunCosyVoiceTtsProperties();
        ttsProperties.setCreatePath("/create-tts");
        AliyunCosyVoiceTtsProvider ttsProvider = new AliyunCosyVoiceTtsProvider(
                ttsProperties, objectMapper, storage);
        ProviderRuntimeConfig ttsConfig = runtimeConfig(
                ProviderNames.ALIYUN_TTS,
                "cosyvoice-v3-plus",
                "AUDIO",
                baseUrl,
                "db-tts-key");
        AiProvider routedTts = new AiProviderRouter(List.of(ttsProvider))
                .routeByConfig(ttsConfig);

        assertThat(ttsProvider.isAvailable()).isFalse();
        assertThat(routedTts.isAvailable()).isTrue();
        AiTaskRequest ttsRequest = new AiTaskRequest(
                "task-db-tts", TaskType.TEXT_TO_AUDIO,
                "数据库配置语音测试", null, null,
                "aliyun_cosyvoice_v1", ttsConfig.modelName(),
                0, null, 0, 0, null, 0,
                Map.of("voiceCode", "longanyang", "format", "mp3"));
        assertThat(routedTts.submit(ttsRequest, ProgressListener.NOOP).success()).isTrue();
    }

    private ProviderRuntimeConfig runtimeConfig(String impl,
                                                String model,
                                                String type,
                                                String baseUrl,
                                                String apiKey) {
        return new ProviderRuntimeConfig(
                impl,
                "Database " + impl,
                model,
                type,
                baseUrl,
                "API_KEY",
                apiKey,
                null,
                null,
                "POST",
                null,
                "application/json",
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                45);
    }

    private void serve() {
        while (running) {
            try (Socket socket = server.accept()) {
                handle(socket);
            } catch (SocketException error) {
                if (running) {
                    error.printStackTrace(System.err);
                }
            } catch (IOException error) {
                if (running) {
                    error.printStackTrace(System.err);
                }
            }
        }
    }

    private void handle(Socket socket) throws IOException {
        InputStream input = socket.getInputStream();
        ByteArrayOutputStream headerBytes = new ByteArrayOutputStream();
        int matched = 0;
        while (matched < 4) {
            int value = input.read();
            if (value < 0) {
                return;
            }
            headerBytes.write(value);
            matched = switch (matched) {
                case 0 -> value == '\r' ? 1 : 0;
                case 1 -> value == '\n' ? 2 : (value == '\r' ? 1 : 0);
                case 2 -> value == '\r' ? 3 : 0;
                case 3 -> value == '\n' ? 4 : 0;
                default -> matched;
            };
        }

        String headers = headerBytes.toString(StandardCharsets.UTF_8);
        String[] lines = headers.split("\r\n");
        String requestLine = lines.length == 0 ? "" : lines[0];
        int contentLength = 0;
        for (String line : lines) {
            if (line.toLowerCase(Locale.ROOT).startsWith("content-length:")) {
                contentLength = Integer.parseInt(line.substring("content-length:".length()).trim());
                break;
            }
        }

        byte[] bodyBytes = input.readNBytes(contentLength);
        String body = new String(bodyBytes, StandardCharsets.UTF_8);
        String path = requestLine.split(" ").length > 1
                ? requestLine.split(" ")[1]
                : "";

        if (path.startsWith("/create-video")) {
            lastBody.set(body);
            respond(socket, 200, """
                    {"output":{"task_id":"kling-job-1","task_status":"PENDING"},
                     "request_id":"req-create"}
                    """);
            return;
        }
        if (path.startsWith("/tasks/kling-job-1")) {
            respond(socket, 200, """
                    {"output":{"task_id":"kling-job-1","task_status":"SUCCEEDED",
                     "video_url":"https://cdn.example/kling.mp4"},
                     "usage":{"duration":5,"size":"1280*720","fps":24},
                     "request_id":"req-query"}
                    """);
            return;
        }
        if (path.startsWith("/create-tts")) {
            lastBody.set(body);
            respond(socket, 200, """
                    {"output":{"audio":{"url":"https://cdn.example/cosy.mp3"}},
                     "request_id":"req-tts"}
                    """);
            return;
        }
        respond(socket, 404, "{\"error\":\"not found\"}");
    }

    private void respond(Socket socket, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        String headers = "HTTP/1.1 " + status + " OK\r\n"
                + "Content-Type: application/json; charset=utf-8\r\n"
                + "Content-Length: " + bytes.length + "\r\n"
                + "Connection: close\r\n\r\n";
        OutputStream output = socket.getOutputStream();
        output.write(headers.getBytes(StandardCharsets.UTF_8));
        output.write(bytes);
        output.flush();
    }
}
