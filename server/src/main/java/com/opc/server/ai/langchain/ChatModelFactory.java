package com.opc.server.ai.langchain;

import com.opc.server.ai.ProviderNames;
import com.opc.server.common.BizException;
import com.opc.server.common.ErrorCode;
import com.opc.server.entity.AiProviderConfig;
import com.opc.server.repository.AiProviderConfigRepository;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.openai.OpenAiChatModel;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.List;
import java.util.Locale;

/** 根据全局配置或后台模型配置构建 LangChain4j ChatModel。 */
@Component
public class ChatModelFactory {

    private final LangChain4jProperties properties;
    private final AiProviderConfigRepository providerRepository;
    private final ObjectMapper objectMapper;

    public ChatModelFactory(LangChain4jProperties properties,
                            AiProviderConfigRepository providerRepository,
                            ObjectMapper objectMapper) {
        this.properties = properties;
        this.providerRepository = providerRepository;
        this.objectMapper = objectMapper;
    }

    public ResolvedChatModel resolve(Long providerConfigId) {
        if (!properties.isEnabled()) {
            throw new BizException(ErrorCode.AI_FEATURE_DISABLED);
        }

        if (providerConfigId != null) {
            AiProviderConfig config = providerRepository.findByIdAndDeletedFalse(providerConfigId)
                    .orElseThrow(() -> new BizException(ErrorCode.AI_PROVIDER_UNAVAILABLE,
                            "所选 AI 模型配置不存在"));
            if (!config.isOnline() || !"CHAT".equalsIgnoreCase(config.getType())) {
                throw new BizException(ErrorCode.AI_PROVIDER_UNAVAILABLE,
                        "所选配置不是已上架的 CHAT 模型");
            }
            return fromConfig(config);
        }

        String mode = safe(properties.getMode()).toLowerCase(Locale.ROOT);
        boolean envChatConfigured = ("openai-compatible".equals(mode) || "openai".equals(mode))
                && !safe(properties.getApiKey()).isBlank();
        if (envChatConfigured) {
            return openAi(properties.getBaseUrl(), properties.getApiKey(),
                    properties.getModelName(), properties.getTimeoutSeconds());
        }

        // 管理端配置会持久化到 t_ai_provider_config。没有完整的环境变量时，
        // 使用已上架的真实 CHAT 通道，这样无需每次启动重新设置环境变量；
        // 演示用的 Mock 通道仍保留，但不会抢占真实模型。
        AiProviderConfig persisted = firstPersistedRealChat();
        if (persisted != null) {
            return fromConfig(persisted);
        }

        if ("mock".equals(mode)) {
            return mock();
        }
        if ("openai-compatible".equals(mode) || "openai".equals(mode)) {
            return openAi(properties.getBaseUrl(), properties.getApiKey(),
                    properties.getModelName(), properties.getTimeoutSeconds());
        }
        throw new BizException(ErrorCode.AI_PROVIDER_UNAVAILABLE,
                "不支持的 opc.ai.langchain.mode：" + properties.getMode());
    }

    AiProviderConfig firstPersistedRealChat() {
        List<AiProviderConfig> configs = providerRepository
                .findByTypeAndOnlineTrueAndDeletedFalseOrderBySortOrderAscIdAsc("CHAT");
        for (AiProviderConfig config : configs) {
            String impl = safe(config.getProviderImpl()).toLowerCase(Locale.ROOT);
            boolean supported = ProviderNames.OPENAI.equals(impl)
                    || "openai-compatible".equals(impl);
            if (supported
                    && !safe(config.getApiKey()).isBlank()
                    && !safe(config.getBaseUrl()).isBlank()
                    && !safe(config.getModelName()).isBlank()) {
                return config;
            }
        }
        return null;
    }

    /** 后台连通性测试使用，允许在配置上架前构建一次模型客户端。 */
    public ResolvedChatModel resolveFromConfig(AiProviderConfig config) {
        if (config == null) {
            throw new BizException(ErrorCode.AI_PROVIDER_UNAVAILABLE,
                    "AI 模型配置不存在");
        }
        return fromConfig(config);
    }

    private ResolvedChatModel fromConfig(AiProviderConfig config) {
        String impl = safe(config.getProviderImpl()).toLowerCase(Locale.ROOT);
        if (ProviderNames.MOCK.equals(impl)) {
            return mock();
        }
        if (ProviderNames.OPENAI.equals(impl) || "openai-compatible".equals(impl)) {
            return openAi(config.getBaseUrl(), config.getApiKey(), config.getModelName(),
                    config.getTimeoutSeconds() == null ? properties.getTimeoutSeconds()
                            : config.getTimeoutSeconds());
        }
        throw new BizException(ErrorCode.AI_PROVIDER_UNAVAILABLE,
                "当前 LangChain4j Chat 仅支持 mock 或 openai-compatible Provider");
    }

    private ResolvedChatModel openAi(String baseUrl, String apiKey, String modelName, int timeoutSeconds) {
        String key = safe(apiKey);
        if (key.isBlank()) {
            if (properties.isMockFallbackEnabled()) {
                return mock();
            }
            throw new BizException(ErrorCode.AI_PROVIDER_UNAVAILABLE,
                    "未配置 Chat 模型 API Key");
        }
        ChatModel model = OpenAiChatModel.builder()
                .baseUrl(defaultIfBlank(baseUrl, properties.getBaseUrl()))
                .apiKey(key)
                .modelName(defaultIfBlank(modelName, properties.getModelName()))
                .temperature(properties.getTemperature())
                .maxTokens(properties.getMaxOutputTokens())
                .timeout(Duration.ofSeconds(Math.max(5, timeoutSeconds)))
                .httpClientBuilder(new UrlConnectionHttpClientBuilder()
                        .connectTimeout(Duration.ofSeconds(Math.max(5, timeoutSeconds)))
                        .readTimeout(Duration.ofSeconds(Math.max(5, timeoutSeconds))))
                .build();
        return new ResolvedChatModel(model, "openai-compatible",
                defaultIfBlank(modelName, properties.getModelName()), false);
    }

    private ResolvedChatModel mock() {
        return new ResolvedChatModel(new MockChatModel(objectMapper),
                "mock-langchain4j", "local-mock", true);
    }

    private static String safe(String value) {
        return value == null ? "" : value.trim();
    }

    private static String defaultIfBlank(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }
}
