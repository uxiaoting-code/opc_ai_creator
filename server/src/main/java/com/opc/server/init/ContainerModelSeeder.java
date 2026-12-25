package com.opc.server.init;

import com.opc.server.ai.ProviderNames;
import com.opc.server.ai.ProviderConfigGuard;
import com.opc.server.ai.langchain.LangChain4jProperties;
import com.opc.server.config.VolcengineImageProperties;
import com.opc.server.entity.AiProviderConfig;
import com.opc.server.repository.AiProviderConfigRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

/** Seeds real image and chat model rows from container environment variables. */
@Component
@Order(7)
@ConditionalOnProperty(prefix = "opc.seed", name = "enabled",
        havingValue = "true", matchIfMissing = true)
public class ContainerModelSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(ContainerModelSeeder.class);
    private static final String IMAGE_CHANNEL = "VOLC-SEEDREAM";
    private static final String CHAT_CHANNEL = "DEEPSEEK-CHAT";

    private final AiProviderConfigRepository providerRepository;
    private final VolcengineImageProperties imageProperties;
    private final LangChain4jProperties langChainProperties;

    public ContainerModelSeeder(AiProviderConfigRepository providerRepository,
                                VolcengineImageProperties imageProperties,
                                LangChain4jProperties langChainProperties) {
        this.providerRepository = providerRepository;
        this.imageProperties = imageProperties;
        this.langChainProperties = langChainProperties;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        seedVolcengineImage();
        seedDeepSeekChat();
    }

    private void seedVolcengineImage() {
        if (!imageProperties.isEnabled()) {
            return;
        }
        String baseUrl = trimToNull(imageProperties.getBaseUrl());
        String apiKey = trimToNull(imageProperties.getApiKey());
        String model = trimToNull(imageProperties.getModel());
        String requestBody = "{\"model\":\"{{modelName}}\",\"prompt\":\"{{prompt}}\","
                + "\"response_format\":\"url\",\"watermark\":"
                + imageProperties.isWatermark() + "}";

        AiProviderConfig existing = providerRepository
                .findByChannelAndDeletedFalse(IMAGE_CHANNEL)
                .orElse(null);
        if (existing == null) {
            providerRepository.save(AiProviderConfig.builder()
                    .name("火山 Seedream 图片")
                    .vendor("字节跳动")
                    .type("IMAGE")
                    .channel(IMAGE_CHANNEL)
                    .modelName(model)
                    .baseUrl(baseUrl)
                    .apiKey(apiKey)
                    .providerImpl(ProviderNames.HTTP)
                    .authType("API_KEY")
                    .requestMethod("POST")
                    .requestPath(trimToNull(imageProperties.getCreatePath()))
                    .requestContentType("application/json")
                    .requestBodyJson(requestBody)
                    .responseResultUrlPath("data.0.url")
                    .responseErrorPath("error.message")
                    .priceUnit("CALL")
                    .timeoutSeconds(imageProperties.getTimeoutSeconds())
                    .online(apiKey != null && baseUrl != null && model != null)
                    .sortOrder(30)
                    .remark("由容器环境变量 OPC_PROVIDER_VOLCENGINE_IMAGE_* 初始化")
                    .deleted(false)
                    .build());
            log.info("Added Volcengine Seedream image model from environment");
        } else if (fillBlank(existing, baseUrl, apiKey, model,
                imageProperties.getTimeoutSeconds())) {
            providerRepository.save(existing);
            log.info("Updated blank Volcengine Seedream image configuration from environment");
        }
    }

    private void seedDeepSeekChat() {
        String mode = trimToNull(langChainProperties.getMode());
        String apiKey = trimToNull(langChainProperties.getApiKey());
        if (!langChainProperties.isEnabled() || apiKey == null || mode == null
                || !("openai".equalsIgnoreCase(mode)
                || "openai-compatible".equalsIgnoreCase(mode))) {
            return;
        }
        String baseUrl = trimToNull(langChainProperties.getBaseUrl());
        String model = trimToNull(langChainProperties.getModelName());
        String vendor = baseUrl != null && baseUrl.toLowerCase(Locale.ROOT).contains("deepseek")
                ? "DeepSeek" : "OpenAI Compatible";
        String name = "DeepSeek".equals(vendor) ? "DeepSeek Chat" : "OpenAI Compatible Chat";

        AiProviderConfig existing = providerRepository
                .findByChannelAndDeletedFalse(CHAT_CHANNEL)
                .orElse(null);
        if (existing == null) {
            providerRepository.save(AiProviderConfig.builder()
                    .name(name)
                    .vendor(vendor)
                    .type("CHAT")
                    .channel(CHAT_CHANNEL)
                    .modelName(model)
                    .baseUrl(baseUrl)
                    .apiKey(apiKey)
                    .providerImpl(ProviderNames.OPENAI)
                    .authType("API_KEY")
                    .requestMethod("POST")
                    .requestContentType("application/json")
                    .priceUnit("TOKEN")
                    .timeoutSeconds(langChainProperties.getTimeoutSeconds())
                    .online(baseUrl != null && model != null)
                    .sortOrder(29)
                    .remark("由 OPC_AI_LANGCHAIN_* 环境变量初始化")
                    .deleted(false)
                    .build());
            log.info("Added {} chat model from environment", name);
        } else if (fillBlank(existing, baseUrl, apiKey, model,
                langChainProperties.getTimeoutSeconds())) {
            providerRepository.save(existing);
            log.info("Updated blank {} chat configuration from environment", name);
        }
    }

    private boolean fillBlank(AiProviderConfig config,
                              String baseUrl,
                              String apiKey,
                              String model,
                              int timeoutSeconds) {
        boolean changed = false;
        if (!ProviderConfigGuard.isUsableBaseUrl(config.getBaseUrl())
                && ProviderConfigGuard.isUsableBaseUrl(baseUrl)) {
            config.setBaseUrl(baseUrl);
            changed = true;
        }
        if (isBlank(config.getApiKey()) && apiKey != null) {
            config.setApiKey(apiKey);
            changed = true;
        }
        if (isBlank(config.getModelName()) && model != null) {
            config.setModelName(model);
            changed = true;
        }
        if (isBlank(config.getAuthType())) {
            config.setAuthType("API_KEY");
            changed = true;
        }
        if (config.getTimeoutSeconds() == null || config.getTimeoutSeconds() <= 0) {
            config.setTimeoutSeconds(timeoutSeconds);
            changed = true;
        }
        boolean complete = ProviderConfigGuard.isUsableBaseUrl(config.getBaseUrl())
                && !isBlank(config.getApiKey())
                && !isBlank(config.getModelName());
        if (!complete && Boolean.TRUE.equals(config.getOnline())) {
            config.setOnline(false);
            changed = true;
        }
        return changed;
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
