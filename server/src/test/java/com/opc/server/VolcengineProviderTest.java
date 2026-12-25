package com.opc.server;

import com.opc.server.ai.AiTaskRequest;
import com.opc.server.ai.AiTaskResult;
import com.opc.server.ai.ProgressListener;
import com.opc.server.ai.ProviderNames;
import com.opc.server.ai.impl.VolcengineTtsProvider;
import com.opc.server.ai.impl.VolcengineVideoProvider;
import com.opc.server.config.StorageProperties;
import com.opc.server.config.VolcengineTtsProperties;
import com.opc.server.config.VolcengineVideoProperties;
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
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class VolcengineProviderTest {

    private ServerSocket server;
    private Thread serverThread;
    private int port;
    private final AtomicReference<String> lastBody = new AtomicReference<>();
    private final AtomicReference<Throwable> serverFailure = new AtomicReference<>();
    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void startServer() throws IOException {
        server = new ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"));
        port = server.getLocalPort();
        serverThread = new Thread(this::serve, "volcengine-provider-test-server");
        serverThread.setDaemon(true);
        serverThread.start();
    }

    @AfterEach
    void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
        if (serverThread != null) {
            serverThread.join(5_000);
        }
        assertThat(serverFailure.get()).isNull();
    }

    @Test
    void videoProviderSubmitsThenQueriesAsyncResult() {
        VolcengineVideoProperties properties = new VolcengineVideoProperties();
        properties.setEnabled(true);
        properties.setBaseUrl("http://127.0.0.1:" + port);
        properties.setApiKey("test-key");
        properties.setModel("seedance-test");
        properties.setCreatePath("/create-video");
        properties.setQueryPath("/query-video/{{providerTaskId}}");
        properties.setRequestBodyJson("{\"model\":\"{{model}}\",\"prompt\":\"{{prompt}}\",\"image\":\"{{refImageUrl}}\",\"task_no\":\"{{taskNo}}\"}");
        properties.setResponseTaskIdPath("data.task_id");
        properties.setResponseStatusPath("data.status");
        properties.setResponseResultUrlPath("data.video_url");
        properties.setResponseErrorPath("data.error");

        VolcengineVideoProvider provider = new VolcengineVideoProvider(properties, objectMapper);
        AiTaskRequest request = new AiTaskRequest(
                "task-video-1", TaskType.IMAGE_TO_VIDEO, "camera move", null,
                "https://cdn.example/frame.png", "volcengine_video_v1", "seedance-test",
                20, 6.0, 1024, 576, null, 0, Map.of("durationSeconds", 5));

        AiTaskResult submitted = provider.submit(request, ProgressListener.NOOP);
        assertThat(submitted.success()).isTrue();
        assertThat(submitted.isAsync()).isTrue();
        assertThat(submitted.providerTaskId()).isEqualTo("job-1");
        assertThat(lastBody.get()).contains("camera move").contains("frame.png");

        AiTaskResult queried = provider.query("job-1");
        assertThat(queried.success()).isTrue();
        assertThat(queried.resultUrl()).isEqualTo("https://cdn.example/video.mp4");
        assertThat(provider.getName()).isEqualTo(ProviderNames.VOLCENGINE_VIDEO);
    }
    @Test
    void ttsProviderSavesBase64Audio(@TempDir Path tempDir) {
        StorageProperties storageProperties = new StorageProperties();
        storageProperties.setUploadDir(tempDir.toString());
        FileStorageService storage = new FileStorageService(storageProperties);

        VolcengineTtsProperties properties = new VolcengineTtsProperties();
        properties.setEnabled(true);
        properties.setBaseUrl("http://127.0.0.1:" + port);
        properties.setApiKey("test-key");
        properties.setModel("tts-test");
        properties.setCreatePath("/create-tts");
        properties.setRequestBodyJson("{\"model\":\"{{model}}\",\"text\":\"{{prompt}}\",\"voice\":\"{{voiceCode}}\",\"language\":\"{{language}}\"}");
        properties.setResponseAudioBase64Path("audio.base64");
        properties.setResponseErrorPath("error");

        VolcengineTtsProvider provider = new VolcengineTtsProvider(properties, storage, objectMapper);
        AiTaskRequest request = new AiTaskRequest(
                "task-tts-1", TaskType.TEXT_TO_AUDIO, "hello world", null,
                null, "volcengine_tts_v1", "tts-test", 0, 0.0, 0, 0,
                null, 0, Map.of("voiceCode", "warm_female", "language", "zh-CN", "format", "wav"));

        AiTaskResult result = provider.submit(request, ProgressListener.NOOP);

        assertThat(result.success()).isTrue();
        assertThat(result.resultUrl()).startsWith("/upload/");
        assertThat(tempDir.resolve(result.resultUrl().substring("/upload/".length()))).exists();
        assertThat(lastBody.get()).contains("hello world").contains("warm_female");
        assertThat(provider.getName()).isEqualTo(ProviderNames.VOLCENGINE_TTS);
    }

    private void serve() {
        while (!server.isClosed()) {
            try (Socket socket = server.accept()) {
                RequestData request = readRequest(socket.getInputStream());
                String response;
                if ("/create-video".equals(request.path())) {
                    lastBody.set(request.body());
                    response = "{\"data\":{\"task_id\":\"job-1\"}}";
                } else if ("/query-video/job-1".equals(request.path())) {
                    response = "{\"data\":{\"status\":\"succeeded\","
                            + "\"video_url\":\"https://cdn.example/video.mp4\"}}";
                } else if ("/create-tts".equals(request.path())) {
                    lastBody.set(request.body());
                    response = "{\"audio\":{\"base64\":\"AQID\"}}";
                } else {
                    response = "{\"error\":\"not found\"}";
                }
                respond(socket.getOutputStream(), response);
            } catch (IOException error) {
                if (!server.isClosed()) {
                    serverFailure.set(error);
                }
            }
        }
    }

    private RequestData readRequest(InputStream input) throws IOException {
        ByteArrayOutputStream headerBytes = new ByteArrayOutputStream();
        int matched = 0;
        while (matched < 4) {
            int next = input.read();
            if (next < 0) {
                break;
            }
            headerBytes.write(next);
            matched = switch (matched) {
                case 0 -> next == '\r' ? 1 : 0;
                case 1 -> next == '\n' ? 2 : (next == '\r' ? 1 : 0);
                case 2 -> next == '\r' ? 3 : 0;
                case 3 -> next == '\n' ? 4 : (next == '\r' ? 3 : 0);
                default -> matched;
            };
        }
        String headers = headerBytes.toString(StandardCharsets.UTF_8);
        String[] lines = headers.split("\r\n");
        String path = "";
        if (lines.length > 0 && lines[0].contains(" ")) {
            String[] parts = lines[0].split(" ");
            path = parts.length > 1 ? parts[1] : "";
        }
        Map<String, String> headerMap = new HashMap<>();
        for (int i = 1; i < lines.length; i++) {
            int colon = lines[i].indexOf(':');
            if (colon > 0) {
                headerMap.put(lines[i].substring(0, colon).trim().toLowerCase(),
                        lines[i].substring(colon + 1).trim());
            }
        }
        int contentLength = Integer.parseInt(
                headerMap.getOrDefault("content-length", "0"));
        byte[] body = input.readNBytes(contentLength);
        return new RequestData(path, new String(body, StandardCharsets.UTF_8));
    }

    private void respond(OutputStream output, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        String headers = "HTTP/1.1 200 OK\r\n"
                + "Content-Type: application/json\r\n"
                + "Content-Length: " + bytes.length + "\r\n"
                + "Connection: close\r\n\r\n";
        output.write(headers.getBytes(StandardCharsets.UTF_8));
        output.write(bytes);
        output.flush();
    }

    private record RequestData(String path, String body) {
    }
}
