package com.opc.server.init;

import com.opc.server.ai.ProviderNames;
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

/** Adds Aliyun-only model catalog rows and fallback skill routes when enabled. */
@Component
@Order(8)
@ConditionalOnProperty(prefix = "opc.seed", name = "enabled",
        havingValue = "true", matchIfMissing = true)
public class AliyunProviderSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AliyunProviderSeeder.class);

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
        if (videoProperties.isEnabled()) {
            seedVideoModel();
        }
        if (ttsProperties.isEnabled()) {
            seedTtsModel();
        }
    }

    private void seedVideoModel() {
        if (!providerRepository.existsByChannelAndDeletedFalse("ALIYUN-KLING-VIDEO")) {
            providerRepository.save(AiProviderConfig.builder()
                    .name("可灵 AI 视频 · 阿里云百炼")
                    .vendor("阿里云百炼")
                    .type("VIDEO")
                    .channel("ALIYUN-KLING-VIDEO")
                    .modelName(videoProperties.getModel())
                    .baseUrl(videoProperties.getBaseUrl())
                    .providerImpl(ProviderNames.ALIYUN_VIDEO)
                    .authType("API_KEY")
                    .requestMethod("POST")
                    .requestContentType("application/json")
                    .priceUnit("CALL")
                    .timeoutSeconds(videoProperties.getTimeoutSeconds())
                    .online(true)
                    .sortOrder(31)
                    .remark("API Key is read from OPC_PROVIDER_ALIYUN_VIDEO_API_KEY")
                    .deleted(false)
                    .build());
            log.info("Added Aliyun Kling video model catalog row");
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
        if (!providerRepository.existsByChannelAndDeletedFalse("ALIYUN-COSYVOICE")) {
            providerRepository.save(AiProviderConfig.builder()
                    .name("CosyVoice TTS · 阿里云百炼")
                    .vendor("阿里云百炼")
                    .type("AUDIO")
                    .channel("ALIYUN-COSYVOICE")
                    .modelName(ttsProperties.getModel())
                    .baseUrl(ttsProperties.getBaseUrl())
                    .providerImpl(ProviderNames.ALIYUN_TTS)
                    .authType("API_KEY")
                    .requestMethod("POST")
                    .requestContentType("application/json")
                    .priceUnit("CALL")
                    .timeoutSeconds(ttsProperties.getTimeoutSeconds())
                    .online(true)
                    .sortOrder(32)
                    .remark("API Key is read from OPC_PROVIDER_ALIYUN_TTS_API_KEY")
                    .deleted(false)
                    .build());
            log.info("Added Aliyun CosyVoice model catalog row");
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
}
