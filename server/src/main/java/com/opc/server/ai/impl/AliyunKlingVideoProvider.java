package com.opc.server.ai.impl;

import com.opc.server.ai.AiTaskRequest;
import com.opc.server.ai.AiTaskResult;
import com.opc.server.ai.ConfigAwareAiProvider;
import com.opc.server.ai.ProgressListener;
import com.opc.server.ai.ProviderConfigGuard;
import com.opc.server.ai.ProviderNames;
import com.opc.server.ai.ProviderRuntimeConfig;
import com.opc.server.ai.ProviderTestResult;
import com.opc.server.config.AliyunKlingVideoProperties;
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
import java.util.Locale;
import java.util.Map;

/** Alibaba Cloud Bailian asynchronous Kling image-to-video provider. */
@Component
public class AliyunKlingVideoProvider implements ConfigAwareAiProvider {

    private static final Logger log = LoggerFactory.getLogger(AliyunKlingVideoProvider.class);

    private record RuntimeSettings(String apiKey,
                                   String baseUrl,
                                   String model,
                                   int timeoutSeconds) {
    }

    private final AliyunKlingVideoProperties properties;
    private final ObjectMapper objectMapper;
    private final FileStorageService storage;

    public AliyunKlingVideoProvider(AliyunKlingVideoProperties properties,
                                    ObjectMapper objectMapper,
                                    FileStorageService storage) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.storage = storage;
    }

    @Override
    public String getName() {
        return ProviderNames.ALIYUN_VIDEO;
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
                && !isBlank(properties.getCreatePath())
                && !isBlank(properties.getQueryPath());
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
                    "Aliyun Kling video provider is not fully configured", elapsed(start));
        }
        if (isBlank(request.referenceImageUrl())) {
            return AiTaskResult.fail(
                    "Image-to-video requires a reference image", elapsed(start));
        }

        try {
            listener.onProgress(5);
            String body = objectMapper.writeValueAsString(buildSubmitBody(request, runtime));
            listener.onProgress(15);
            LegacyHttpTransport.Response response = LegacyHttpTransport.send(
                    "POST",
                    URI.create(runtime.baseUrl() + properties.getCreatePath()),
                    body,
                    Map.of(
                            "Authorization", "Bearer " + runtime.apiKey(),
                            "Content-Type", "application/json",
                            "X-DashScope-Async", "enable"),
                    Duration.ofSeconds(runtime.timeoutSeconds()));
            JsonNode root = parse(response.body());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                return AiTaskResult.fail(errorMessage(root, response.statusCode()), elapsed(start));
            }

            String taskId = extract(root, properties.getResponseTaskIdPath());
            if (isBlank(taskId)) {
                return AiTaskResult.fail(
                        "Aliyun Kling response did not contain output.task_id", elapsed(start));
            }
            listener.onProgress(25);
            log.info("Aliyun Kling video submitted taskNo={} providerTaskId={}",
                    request.taskNo(), taskId);
            return AiTaskResult.async(taskId, 10, response.body(), elapsed(start));
        } catch (Exception e) {
            log.warn("Aliyun Kling submit failed taskNo={}: {}", request.taskNo(), e.getMessage());
            return AiTaskResult.fail("Aliyun Kling call failed: " + e.getMessage(), elapsed(start));
        }
    }

    @Override
    public AiTaskResult query(String providerTaskId) {
        return query(null, providerTaskId);
    }

    @Override
    public AiTaskResult query(ProviderRuntimeConfig config, String providerTaskId) {
        long start = System.currentTimeMillis();
        if (isBlank(providerTaskId)) {
            return AiTaskResult.fail("Aliyun Kling providerTaskId is empty");
        }
        RuntimeSettings runtime = runtime(config);
        if (!isAvailable(runtime)) {
            return AiTaskResult.fail(
                    "Aliyun Kling video provider is not fully configured", elapsed(start));
        }
        try {
            String path = properties.getQueryPath().replace("{{providerTaskId}}", providerTaskId);
            LegacyHttpTransport.Response response = LegacyHttpTransport.send(
                    "GET",
                    URI.create(runtime.baseUrl() + path),
                    null,
                    Map.of("Authorization", "Bearer " + runtime.apiKey()),
                    Duration.ofSeconds(runtime.timeoutSeconds()));
            JsonNode root = parse(response.body());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                return AiTaskResult.fail(errorMessage(root, response.statusCode()), elapsed(start));
            }

            String status = extract(root, properties.getResponseStatusPath());
            if (matches(status, properties.getFailureStatuses())) {
                return AiTaskResult.fail(errorMessage(root, 200), elapsed(start));
            }
            if (matches(status, properties.getSuccessStatuses())) {
                String videoUrl = extract(root, properties.getResponseResultUrlPath());
                if (isBlank(videoUrl)) {
                    return AiTaskResult.fail(
                            "Aliyun Kling task succeeded without video_url", elapsed(start));
                }
                return AiTaskResult.ok(providerTaskId, videoUrl, null,
                        resultJson(providerTaskId, status, root, videoUrl), elapsed(start));
            }
            if (matches(status, properties.getProcessingStatuses())) {
                int progress = "RUNNING".equalsIgnoreCase(status) ? 55 : 20;
                return AiTaskResult.async(providerTaskId, progress,
                        resultJson(providerTaskId, status, root, null), elapsed(start));
            }
            return AiTaskResult.fail(
                    "Aliyun Kling returned unsupported task status: " + status, elapsed(start));
        } catch (Exception e) {
            log.warn("Aliyun Kling query failed providerTaskId={}: {}",
                    providerTaskId, e.getMessage());
            return AiTaskResult.fail("Aliyun Kling query failed: " + e.getMessage(), elapsed(start));
        }
    }

    @Override
    public ProviderTestResult test(ProviderRuntimeConfig config, String prompt) {
        RuntimeSettings runtime = runtime(config);
        if (!isAvailable(runtime)) {
            return ProviderTestResult.fail(
                    "阿里云可灵视频配置不完整，请填写服务地址、上游模型名和 API Key");
        }
        return new ProviderTestResult(
                true, 0, 0L, null, null, null, false,
                "阿里云可灵视频配置完整；真实请求将在正式生成任务时发送");
    }

    Map<String, Object> buildSubmitBody(AiTaskRequest request) {
        return buildSubmitBody(request, runtime(null));
    }

    private Map<String, Object> buildSubmitBody(AiTaskRequest request, RuntimeSettings runtime) {
        Map<String, Object> input = new LinkedHashMap<>();
        input.put("prompt", safe(request.prompt()));
        if (!isBlank(request.negativePrompt())) {
            input.put("negative_prompt", request.negativePrompt());
        }
        input.put("media", java.util.List.of(Map.of(
                "type", "first_frame",
                "url", referenceImageValue(request.referenceImageUrl()))));

        Map<String, Object> parameters = new LinkedHashMap<>();
        parameters.put("mode", normalizeMode(
                value(request, "mode", "resolution", properties.getMode())));
        parameters.put("duration", duration(request, runtime.model()));
        parameters.put("audio", booleanValue(request, "audio", properties.isAudio()));
        parameters.put("watermark", booleanValue(
                request, "watermark", properties.isWatermark()));
        String aspectRatio = value(request, "aspectRatio", "ratio", "");
        if (!isBlank(aspectRatio)) {
            parameters.put("aspect_ratio", aspectRatio);
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", defaultIfBlank(request.modelName(), runtime.model()));
        body.put("input", input);
        body.put("parameters", parameters);
        return body;
    }

    private String referenceImageValue(String referenceImageUrl) {
        String value = safe(referenceImageUrl).trim();
        if (value.startsWith("data:image/")) {
            return value;
        }
        if (value.startsWith("http://") || value.startsWith("https://")) {
            return value;
        }

        String filename = localFilename(value);
        if (filename == null) {
            throw new IllegalArgumentException(
                    "Unsupported reference image format: " + value);
        }
        long size = storage.sizeOf(filename);
        if (size <= 0) {
            throw new IllegalArgumentException("Reference image file does not exist");
        }
        if (size > 10 * 1024 * 1024) {
            throw new IllegalArgumentException("Reference image exceeds 10MB");
        }
        byte[] bytes = storage.read(filename);
        String mime = imageMime(filename);
        return "data:" + mime + ";base64,"
                + Base64.getEncoder().encodeToString(bytes);
    }

    private String localFilename(String value) {
        String path = value;
        if (path.startsWith("http://")) {
            try {
                URI uri = URI.create(path);
                String host = uri.getHost();
                if (host == null || !isLocalHost(host)) return null;
                path = uri.getPath();
            } catch (Exception ignored) {
                return null;
            }
        }
        int query = path.indexOf('?');
        if (query >= 0) path = path.substring(0, query);
        if (path.startsWith("/upload/")) {
            return path.substring("/upload/".length());
        }
        return null;
    }

    private boolean isLocalHost(String host) {
        String value = host.toLowerCase(Locale.ROOT);
        return "localhost".equals(value)
                || "127.0.0.1".equals(value)
                || "::1".equals(value)
                || value.startsWith("192.168.")
                || value.startsWith("10.")
                || value.matches("172\\.(1[6-9]|2\\d|3[01])\\..*");
    }

    private String imageMime(String filename) {
        String lower = filename.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
        if (lower.endsWith(".webp")) return "image/webp";
        if (lower.endsWith(".gif")) return "image/gif";
        if (lower.endsWith(".bmp")) return "image/bmp";
        return "image/png";
    }

    private int duration(AiTaskRequest request, String model) {
        int duration = intValue(request, properties.getDurationSeconds(),
                "durationSeconds", "duration");
        int max = safe(model).toLowerCase(Locale.ROOT).contains("v4") ? 30 : 15;
        return Math.max(3, Math.min(max, duration));
    }

    private String normalizeMode(String mode) {
        if (mode == null) {
            return properties.getMode();
        }
        return switch (mode.trim().toLowerCase()) {
            case "720", "720p", "std" -> "std";
            case "1080", "1080p", "pro" -> "pro";
            case "4k" -> "4k";
            default -> mode.trim();
        };
    }

    private String resultJson(String providerTaskId, String status,
                              JsonNode root, String videoUrl) {
        try {
            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("provider", getName());
            meta.put("providerTaskId", providerTaskId);
            meta.put("status", status);
            if (videoUrl != null) {
                meta.put("videoUrl", videoUrl);
            }
            JsonNode usage = root == null ? null : root.get("usage");
            if (usage != null) {
                meta.put("usage", usage);
                int[] dimensions = parseSize(usage.path("size").asText(null));
                if (dimensions != null) {
                    meta.put("width", dimensions[0]);
                    meta.put("height", dimensions[1]);
                }
                JsonNode duration = usage.get("duration");
                if (duration != null && duration.isNumber()) {
                    meta.put("durationSec", duration.asInt());
                }
            }
            meta.put("raw", root);
            return objectMapper.writeValueAsString(meta);
        } catch (Exception e) {
            return "{\"provider\":\"aliyun-kling-video\",\"providerTaskId\":\""
                    + providerTaskId + "\"}";
        }
    }

    private int[] parseSize(String size) {
        if (isBlank(size)) {
            return null;
        }
        String[] parts = size.toLowerCase().split("[x*]");
        if (parts.length != 2) {
            return null;
        }
        try {
            return new int[]{Integer.parseInt(parts[0].trim()), Integer.parseInt(parts[1].trim())};
        } catch (NumberFormatException e) {
            return null;
        }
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
        return "Aliyun Kling HTTP " + statusCode;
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

    private String value(AiTaskRequest request, String first, String second, String fallback) {
        Object value = request.extraParams() == null ? null : request.extraParams().get(first);
        if (value == null && request.extraParams() != null) {
            value = request.extraParams().get(second);
        }
        return value == null || String.valueOf(value).isBlank()
                ? fallback : String.valueOf(value);
    }

    private int intValue(AiTaskRequest request, int fallback, String... keys) {
        if (request.extraParams() != null) {
            for (String key : keys) {
                Object value = request.extraParams().get(key);
                if (value instanceof Number number) {
                    return number.intValue();
                }
                if (value != null) {
                    try {
                        return Integer.parseInt(String.valueOf(value));
                    } catch (NumberFormatException ignored) {
                        // Continue to the next alias/fallback.
                    }
                }
            }
        }
        return fallback;
    }

    private boolean booleanValue(AiTaskRequest request, String key, boolean fallback) {
        Object value = request.extraParams() == null ? null : request.extraParams().get(key);
        if (value instanceof Boolean bool) {
            return bool;
        }
        return value == null ? fallback : Boolean.parseBoolean(String.valueOf(value));
    }

    private boolean matches(String value, String csv) {
        if (isBlank(value) || isBlank(csv)) {
            return false;
        }
        for (String item : csv.split(",")) {
            if (item.trim().equalsIgnoreCase(value.trim())) {
                return true;
            }
        }
        return false;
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
