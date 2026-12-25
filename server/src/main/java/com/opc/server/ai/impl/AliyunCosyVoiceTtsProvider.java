package com.opc.server.ai.impl;

import com.opc.server.ai.AiTaskRequest;
import com.opc.server.ai.AiTaskResult;
import com.opc.server.ai.ConfigAwareAiProvider;
import com.opc.server.ai.ProgressListener;
import com.opc.server.ai.ProviderConfigGuard;
import com.opc.server.ai.ProviderNames;
import com.opc.server.ai.ProviderRuntimeConfig;
import com.opc.server.ai.ProviderTestResult;
import com.opc.server.config.AliyunCosyVoiceTtsProperties;
import com.opc.server.storage.FileStorageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

/** Alibaba Cloud Bailian CosyVoice text-to-speech provider. */
@Component
public class AliyunCosyVoiceTtsProvider implements ConfigAwareAiProvider {

    private static final Logger log = LoggerFactory.getLogger(AliyunCosyVoiceTtsProvider.class);

    private record RuntimeSettings(String apiKey,
                                   String baseUrl,
                                   String model,
                                   int timeoutSeconds) {
    }

    private final AliyunCosyVoiceTtsProperties properties;
    private final ObjectMapper objectMapper;
    private final FileStorageService storage;

    public AliyunCosyVoiceTtsProvider(AliyunCosyVoiceTtsProperties properties,
                                      ObjectMapper objectMapper,
                                      FileStorageService storage) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.storage = storage;
    }

    @Override
    public String getName() {
        return ProviderNames.ALIYUN_TTS;
    }

    @Override
    public boolean isAvailable() {
        return properties.isEnabled()
                && isAvailable(runtime(null));
    }

    @Override
    public boolean isAvailable(ProviderRuntimeConfig config) {
        return isAvailable(runtime(config));
    }

    private boolean isAvailable(RuntimeSettings runtime) {
        return !isBlank(runtime.apiKey())
                && !isBlank(runtime.model())
                && ProviderConfigGuard.isUsableBaseUrl(runtime.baseUrl())
                && !isBlank(properties.getCreatePath());
    }

    @Override
    public AiTaskResult submit(AiTaskRequest request, ProgressListener listener) {
        return submit(null, request, listener);
    }

    @Override
    public AiTaskResult submit(ProviderRuntimeConfig config,
                               AiTaskRequest request,
                               ProgressListener listener) {
        long start = System.currentTimeMillis();
        RuntimeSettings runtime = runtime(config);
        if (!isAvailable(runtime)) {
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
            String body = objectMapper.writeValueAsString(
                    buildBody(request, voice, format, runtime.model()));
            listener.onProgress(25);
            LegacyHttpTransport.Response response = LegacyHttpTransport.send(
                    "POST",
                    URI.create(runtime.baseUrl() + properties.getCreatePath()),
                    body,
                    Map.of(
                            "Authorization", "Bearer " + runtime.apiKey(),
                            "Content-Type", "application/json"),
                    Duration.ofSeconds(runtime.timeoutSeconds()));
            JsonNode root = parse(response.body());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                return AiTaskResult.fail(errorMessage(root, response.statusCode()), elapsed(start));
            }

            String audioUrl = extract(root, properties.getResponseAudioUrlPath());
            if (!isBlank(audioUrl)) {
                listener.onProgress(90);
                return AiTaskResult.ok(audioUrl, null,
                        resultJson(voice, format, runtime.model(), audioUrl, null),
                        elapsed(start));
            }

            String audioBase64 = extract(root, properties.getResponseAudioBase64Path());
            if (!isBlank(audioBase64)) {
                byte[] bytes = Base64.getDecoder().decode(audioBase64);
                String storedUrl = storage.saveBytes(
                        bytes, extension(format), "task_" + request.taskNo() + "_tts");
                listener.onProgress(95);
                return AiTaskResult.ok(storedUrl, null,
                        resultJson(voice, format, runtime.model(), storedUrl, bytes.length),
                        elapsed(start));
            }
            return AiTaskResult.fail(
                    "Aliyun CosyVoice response did not contain audio URL or audio data",
                    elapsed(start));
        } catch (Exception e) {
            log.warn("Aliyun CosyVoice submit failed taskNo={}: {}",
                    request.taskNo(), e.getMessage());
            return AiTaskResult.fail(
                    "Aliyun CosyVoice call failed: " + e.getMessage(), elapsed(start));
        }
    }

    private Map<String, Object> buildBody(AiTaskRequest request,
                                          String voice,
                                          String format,
                                          String model) {
        Map<String, Object> input = new LinkedHashMap<>();
        input.put("text", request.prompt());

        Map<String, Object> parameters = new LinkedHashMap<>();
        parameters.put("voice", voice);
        parameters.put("format", format);
        parameters.put("sample_rate", properties.getSampleRate());
        parameters.put("rate", doubleParam(request, "speed", properties.getRate()));
        parameters.put("volume", properties.getVolume());

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", defaultIfBlank(request.modelName(), model));
        body.put("input", input);
        body.put("parameters", parameters);
        return body;
    }

    private String resultJson(String voice, String format,
                              String model, String resultUrl, Integer byteLength) {
        try {
            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("kind", "audio");
            meta.put("provider", getName());
            meta.put("model", model);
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

    @Override
    public ProviderTestResult test(ProviderRuntimeConfig config, String prompt) {
        RuntimeSettings runtime = runtime(config);
        if (!isAvailable(runtime)) {
            return ProviderTestResult.fail(
                    "阿里云 CosyVoice 配置不完整，请填写服务地址、上游模型名和 API Key");
        }
        return new ProviderTestResult(
                true, 0, 0L, null, null, null, false,
                "阿里云 CosyVoice 配置完整；真实请求将在正式生成任务时发送");
    }

    private RuntimeSettings runtime(ProviderRuntimeConfig config) {
        String apiKey = config != null && !isBlank(config.apiKey())
                ? config.apiKey().trim() : properties.getApiKey();
        String resolvedBaseUrl = config != null && !isBlank(config.baseUrl())
                ? stripTrailingSlash(config.baseUrl().trim()) : baseUrl();
        String model = config != null && !isBlank(config.modelName())
                ? config.modelName().trim() : properties.getModel();
        int timeout = config != null && config.timeoutSeconds() > 0
                ? config.timeoutSeconds() : properties.getTimeoutSeconds();
        return new RuntimeSettings(safe(apiKey), safe(resolvedBaseUrl), safe(model), timeout);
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

    private static String safe(String value) {
        return value == null ? "" : value;
    }
}
