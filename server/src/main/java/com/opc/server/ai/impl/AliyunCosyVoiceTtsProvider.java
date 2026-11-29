package com.opc.server.ai.impl;

import com.opc.server.ai.AiProvider;
import com.opc.server.ai.AiTaskRequest;
import com.opc.server.ai.AiTaskResult;
import com.opc.server.ai.ProgressListener;
import com.opc.server.ai.ProviderNames;
import com.opc.server.config.AliyunCosyVoiceTtsProperties;
import com.opc.server.storage.FileStorageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

/** Alibaba Cloud Bailian CosyVoice text-to-speech provider. */
@Component
@ConditionalOnProperty(
        prefix = "opc.provider.aliyun-tts",
        name = "enabled",
        havingValue = "true")
public class AliyunCosyVoiceTtsProvider implements AiProvider {

    private static final Logger log = LoggerFactory.getLogger(AliyunCosyVoiceTtsProvider.class);

    private final AliyunCosyVoiceTtsProperties properties;
    private final ObjectMapper objectMapper;
    private final FileStorageService storage;
    private final HttpClient httpClient;

    public AliyunCosyVoiceTtsProvider(AliyunCosyVoiceTtsProperties properties,
                                      ObjectMapper objectMapper,
                                      FileStorageService storage) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.storage = storage;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    @Override
    public String getName() {
        return ProviderNames.ALIYUN_TTS;
    }

    @Override
    public boolean isAvailable() {
        return properties.isEnabled()
                && !isBlank(properties.getApiKey())
                && !isBlank(properties.getModel())
                && !isBlank(baseUrl())
                && !isBlank(properties.getCreatePath());
    }

    @Override
    public AiTaskResult submit(AiTaskRequest request, ProgressListener listener) {
        long start = System.currentTimeMillis();
        if (!isAvailable()) {
            return AiTaskResult.fail(
                    "Aliyun CosyVoice provider is not fully configured", elapsed(start));
        }
        if (isBlank(request.prompt())) {
            return AiTaskResult.fail("TTS text is empty", elapsed(start));
        }

        try {
            listener.onProgress(10);
            String format = normalizeFormat(stringParam(
                    request, "format", properties.getFormat()));
            String voice = resolveVoice(stringParam(
                    request, "voiceCode", properties.getVoice()));
            String body = objectMapper.writeValueAsString(buildBody(request, voice, format));
            HttpRequest httpRequest = HttpRequest.newBuilder(
                            URI.create(baseUrl() + properties.getCreatePath()))
                    .timeout(Duration.ofSeconds(properties.getTimeoutSeconds()))
                    .header("Authorization", "Bearer " + properties.getApiKey())
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                    .build();

            listener.onProgress(25);
            HttpResponse<String> response = httpClient.send(
                    httpRequest, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            JsonNode root = parse(response.body());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                return AiTaskResult.fail(errorMessage(root, response.statusCode()), elapsed(start));
            }

            String audioUrl = extract(root, properties.getResponseAudioUrlPath());
            if (!isBlank(audioUrl)) {
                listener.onProgress(90);
                return AiTaskResult.ok(audioUrl, null,
                        resultJson(request, voice, format, audioUrl, null), elapsed(start));
            }

            String audioBase64 = extract(root, properties.getResponseAudioBase64Path());
            if (!isBlank(audioBase64)) {
                byte[] bytes = Base64.getDecoder().decode(audioBase64);
                String storedUrl = storage.saveBytes(
                        bytes, extension(format), "task_" + request.taskNo() + "_tts");
                listener.onProgress(95);
                return AiTaskResult.ok(storedUrl, null,
                        resultJson(request, voice, format, storedUrl, bytes.length),
                        elapsed(start));
            }
            return AiTaskResult.fail(
                    "Aliyun CosyVoice response did not contain audio URL or audio data",
                    elapsed(start));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return AiTaskResult.fail("Aliyun CosyVoice request interrupted", elapsed(start));
        } catch (Exception e) {
            log.warn("Aliyun CosyVoice submit failed taskNo={}: {}",
                    request.taskNo(), e.getMessage());
            return AiTaskResult.fail(
                    "Aliyun CosyVoice call failed: " + e.getMessage(), elapsed(start));
        }
    }

    private Map<String, Object> buildBody(AiTaskRequest request, String voice, String format) {
        Map<String, Object> input = new LinkedHashMap<>();
        input.put("text", request.prompt());

        Map<String, Object> parameters = new LinkedHashMap<>();
        parameters.put("voice", voice);
        parameters.put("format", format);
        parameters.put("sample_rate", properties.getSampleRate());
        parameters.put("rate", doubleParam(request, "speed", properties.getRate()));
        parameters.put("volume", properties.getVolume());

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", defaultIfBlank(request.modelName(), properties.getModel()));
        body.put("input", input);
        body.put("parameters", parameters);
        return body;
    }

    private String resultJson(AiTaskRequest request, String voice, String format,
                              String resultUrl, Integer byteLength) {
        try {
            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("kind", "audio");
            meta.put("provider", getName());
            meta.put("model", defaultIfBlank(request.modelName(), properties.getModel()));
            meta.put("voice", voice);
            meta.put("format", format);
            meta.put("resultUrl", resultUrl);
            if (byteLength != null) {
                meta.put("bytes", byteLength);
            }
            return objectMapper.writeValueAsString(meta);
        } catch (Exception e) {
            return "{\"kind\":\"audio\",\"provider\":\"aliyun-cosyvoice\"}";
        }
    }

    private String resolveVoice(String requested) {
        if (!isBlank(requested) && requested.startsWith("long")) {
            return requested;
        }
        return properties.getVoice();
    }

    private String normalizeFormat(String value) {
        String format = isBlank(value) ? properties.getFormat() : value.trim().toLowerCase();
        return switch (format) {
            case "mp3", "wav", "pcm", "opus" -> format;
            default -> properties.getFormat();
        };
    }

    private String extension(String format) {
        return switch (format) {
            case "wav" -> "wav";
            case "pcm" -> "pcm";
            case "opus" -> "opus";
            default -> "mp3";
        };
    }

    private String stringParam(AiTaskRequest request, String key, String fallback) {
        Object value = request.extraParams() == null ? null : request.extraParams().get(key);
        return value == null || String.valueOf(value).isBlank()
                ? fallback : String.valueOf(value);
    }

    private double doubleParam(AiTaskRequest request, String key, double fallback) {
        Object value = request.extraParams() == null ? null : request.extraParams().get(key);
        if (value instanceof Number number) {
            return Math.max(0.5, Math.min(2.0, number.doubleValue()));
        }
        if (value != null) {
            try {
                return Math.max(0.5, Math.min(2.0, Double.parseDouble(String.valueOf(value))));
            } catch (NumberFormatException ignored) {
                // Use the configured default.
            }
        }
        return fallback;
    }

    private String errorMessage(JsonNode root, int statusCode) {
        String code = extract(root, properties.getResponseErrorCodePath());
        String message = extract(root, properties.getResponseErrorMessagePath());
        if (!isBlank(code) && !isBlank(message)) {
            return code + ": " + message;
        }
        if (!isBlank(message)) {
            return message;
        }
        if (!isBlank(code)) {
            return code;
        }
        return "Aliyun CosyVoice HTTP " + statusCode;
    }

    private String baseUrl() {
        if (!isBlank(properties.getBaseUrl())) {
            return stripTrailingSlash(properties.getBaseUrl());
        }
        if (isBlank(properties.getWorkspaceId())) {
            return "";
        }
        return "https://" + properties.getWorkspaceId()
                + ".cn-beijing.maas.aliyuncs.com";
    }

    private JsonNode parse(String body) {
        if (isBlank(body)) {
            return null;
        }
        try {
            return objectMapper.readTree(body);
        } catch (Exception e) {
            return null;
        }
    }

    private String extract(JsonNode root, String path) {
        if (root == null || isBlank(path)) {
            return null;
        }
        JsonNode node = root;
        for (String part : path.split("\\.")) {
            if (node == null || node.isMissingNode() || node.isNull()) {
                return null;
            }
            node = node.get(part);
        }
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        return node.isValueNode() ? node.asText() : node.toString();
    }

    private long elapsed(long start) {
        return System.currentTimeMillis() - start;
    }

    private static String stripTrailingSlash(String value) {
        return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }

    private static String defaultIfBlank(String value, String fallback) {
        return isBlank(value) ? fallback : value;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
