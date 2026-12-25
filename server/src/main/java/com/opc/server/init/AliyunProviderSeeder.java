package com.opc.server.init;

import com.opc.server.ai.ProviderNames;
import com.opc.server.ai.ProviderConfigGuard;
import com.opc.server.config.AliyunCosyVoiceTtsProperties;
import com.opc.server.config.AliyunKlingVideoProperties;
import com.opc.server.entity.AiProviderConfig;
import com.opc.server.entity.Skill;
import com.opc.server.entity.enums.SkillType;
import com.opc.server.repository.AiProviderConfigRepository;
import com.opc.server.repository.SkillRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

/** Adds Aliyun model catalog rows and fallback skill routes. */
@Component
@Order(8)
@ConditionalOnProperty(prefix = "opc.seed", name = "enabled",
        havingValue = "true", matchIfMissing = true)
public class AliyunProviderSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AliyunProviderSeeder.class);
    private static final String VIDEO_CHANNEL = "ALIYUN-KLING-VIDEO";
    private static final String TTS_CHANNEL = "ALIYUN-COSYVOICE";

    private final AiProviderConfigRepository providerRepository;
    private final SkillRepository skillRepository;
    private final AliyunKlingVideoProperties videoProperties;
    private final AliyunCosyVoiceTtsProperties ttsProperties;

    public AliyunProviderSeeder(AiProviderConfigRepository providerRepository,
                                SkillRepository skillRepository,
                                AliyunKlingVideoProperties videoProperties,
                                AliyunCosyVoiceTtsProperties ttsProperties) {
        this.providerRepository = providerRepository;
        this.skillRepository = skillRepository;
        this.videoProperties = videoProperties;
        this.ttsProperties = ttsProperties;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        seedVideoModel();
        seedTtsModel();
    }

    private void seedVideoModel() {
        String baseUrl = resolveBaseUrl(
                videoProperties.getBaseUrl(), videoProperties.getWorkspaceId());
        String apiKey = videoProperties.isEnabled()
                ? trimToNull(videoProperties.getApiKey()) : null;
        String model = trimToNull(videoProperties.getModel());
        AiProviderConfig existing = providerRepository
                .findByChannelAndDeletedFalse(VIDEO_CHANNEL)
                .orElse(null);

        if (existing == null) {
            providerRepository.save(AiProviderConfig.builder()
                    .name("可灵 AI 视频 · 阿里云百炼")
                    .vendor("阿里云百炼")
                    .type("VIDEO")
                    .channel(VIDEO_CHANNEL)
                    .modelName(model)
                    .baseUrl(baseUrl)
                    .apiKey(apiKey)
                    .providerImpl(ProviderNames.ALIYUN_VIDEO)
                    .authType("API_KEY")
                    .requestMethod("POST")
                    .requestContentType("application/json")
                    .priceUnit("CALL")
                    .timeoutSeconds(videoProperties.getTimeoutSeconds())
                    .online(videoProperties.isEnabled()
                            && apiKey != null && baseUrl != null)
                    .sortOrder(31)
                    .remark("可在管理端维护 baseUrl、模型名、API Key 和超时；"
                            + "未配置时回退 OPC_PROVIDER_ALIYUN_VIDEO_* 环境变量")
                    .deleted(false)
                    .build());
            log.info("Added Aliyun Kling video model catalog row");
        } else if (repairProviderConfig(existing, baseUrl, apiKey, model,
                videoProperties.getTimeoutSeconds())) {
            providerRepository.save(existing);
            log.info("Repaired incomplete or placeholder Aliyun Kling video configuration from environment");
        }

        if (!skillRepository.existsByCode("aliyun_kling_video_v1")) {
            skillRepository.save(Skill.builder()
                    .code("aliyun_kling_video_v1")
                    .name("阿里云可灵图生视频")
                    .type(SkillType.IMAGE_TO_VIDEO)
                    .scene("image to video / product motion")
                    .description("Aliyun Bailian hosted Kling image-to-video route")
                    .provider(ProviderNames.ALIYUN_VIDEO)
                    .modelName(videoProperties.getModel())
                    .sampler("default")
                    .steps(20)
                    .cfgScale(new BigDecimal("6.0"))
                    .width(1024)
                    .height(576)
                    .promptPrefix("natural motion, stable camera, cinematic")
                    .negativePrompt("distorted, flickering, unstable")
                    .paramsJson("{\"durationSeconds\":5,\"mode\":\"std\",\"watermark\":false}")
                    .usageCount(0)
                    .favoriteCount(0)
                    .sortOrder(31)
                    .status(1)
                    .build());
        }
    }

    private void seedTtsModel() {
        String baseUrl = resolveBaseUrl(
                ttsProperties.getBaseUrl(), ttsProperties.getWorkspaceId());
        String apiKey = ttsProperties.isEnabled()
                ? trimToNull(ttsProperties.getApiKey()) : null;
        String model = trimToNull(ttsProperties.getModel());
        AiProviderConfig existing = providerRepository
                .findByChannelAndDeletedFalse(TTS_CHANNEL)
                .orElse(null);

        if (existing == null) {
            providerRepository.save(AiProviderConfig.builder()
                    .name("CosyVoice TTS · 阿里云百炼")
                    .vendor("阿里云百炼")
                    .type("AUDIO")
                    .channel(TTS_CHANNEL)
                    .modelName(model)
                    .baseUrl(baseUrl)
                    .apiKey(apiKey)
                    .providerImpl(ProviderNames.ALIYUN_TTS)
                    .authType("API_KEY")
                    .requestMethod("POST")
                    .requestContentType("application/json")
                    .priceUnit("CALL")
                    .timeoutSeconds(ttsProperties.getTimeoutSeconds())
                    .online(ttsProperties.isEnabled()
                            && apiKey != null && baseUrl != null)
                    .sortOrder(32)
                    .remark("可在管理端维护 baseUrl、模型名、API Key 和超时；"
                            + "未配置时回退 OPC_PROVIDER_ALIYUN_TTS_* 环境变量")
                    .deleted(false)
                    .build());
            log.info("Added Aliyun CosyVoice model catalog row");
        } else if (repairProviderConfig(existing, baseUrl, apiKey, model,
                ttsProperties.getTimeoutSeconds())) {
            providerRepository.save(existing);
            log.info("Repaired incomplete or placeholder Aliyun CosyVoice configuration from environment");
        }

        if (!skillRepository.existsByCode("aliyun_cosyvoice_v1")) {
            skillRepository.save(Skill.builder()
                    .code("aliyun_cosyvoice_v1")
                    .name("阿里云 CosyVoice")
                    .type(SkillType.TEXT_TO_AUDIO)
                    .scene("voice over / narration")
                    .description("Aliyun Bailian CosyVoice real TTS route")
                    .provider(ProviderNames.ALIYUN_TTS)
                    .modelName(ttsProperties.getModel())
                    .sampler("default")
                    .steps(0)
                    .cfgScale(BigDecimal.ZERO)
                    .width(0)
                    .height(0)
                    .promptPrefix("")
                    .negativePrompt("")
                    .paramsJson("{\"voiceCode\":\"longanyang\",\"format\":\"mp3\",\"speed\":1.0}")
                    .usageCount(0)
                    .favoriteCount(0)
                    .sortOrder(32)
                    .status(1)
                    .build());
        }
    }

    private boolean repairProviderConfig(AiProviderConfig config,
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
        } else if (changed && complete) {
            config.setOnline(true);
        }
        return changed;
    }

    private String resolveBaseUrl(String configuredBaseUrl, String workspaceId) {
        String baseUrl = trimToNull(configuredBaseUrl);
        if (ProviderConfigGuard.isUsableBaseUrl(baseUrl)) {
            return baseUrl.endsWith("/")
                    ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        }
        String workspace = trimToNull(workspaceId);
        if (workspace == null) {
            return null;
        }
        String derived = "https://" + workspace + ".cn-beijing.maas.aliyuncs.com";
        return ProviderConfigGuard.isUsableBaseUrl(derived) ? derived : null;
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
