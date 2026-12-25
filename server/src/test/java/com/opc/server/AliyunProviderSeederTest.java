package com.opc.server;

import com.opc.server.ai.ProviderNames;
import com.opc.server.config.AliyunCosyVoiceTtsProperties;
import com.opc.server.config.AliyunKlingVideoProperties;
import com.opc.server.entity.AiProviderConfig;
import com.opc.server.init.AliyunProviderSeeder;
import com.opc.server.repository.AiProviderConfigRepository;
import com.opc.server.repository.SkillRepository;
import org.junit.jupiter.api.Test;
import org.springframework.boot.ApplicationArguments;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AliyunProviderSeederTest {

    @Test
    void fillsBlankDatabaseProviderConfigurationFromEnvironment() {
        AiProviderConfigRepository providerRepository = mock(AiProviderConfigRepository.class);
        SkillRepository skillRepository = mock(SkillRepository.class);
        AiProviderConfig video = AiProviderConfig.builder()
                .name("可灵")
                .type("VIDEO")
                .channel("ALIYUN-KLING-VIDEO")
                .providerImpl(ProviderNames.ALIYUN_VIDEO)
                .timeoutSeconds(null)
                .online(true)
                .deleted(false)
                .build();
        AiProviderConfig tts = AiProviderConfig.builder()
                .name("CosyVoice")
                .type("AUDIO")
                .channel("ALIYUN-COSYVOICE")
                .providerImpl(ProviderNames.ALIYUN_TTS)
                .timeoutSeconds(null)
                .online(true)
                .deleted(false)
                .build();

        when(providerRepository.findByChannelAndDeletedFalse("ALIYUN-KLING-VIDEO"))
                .thenReturn(Optional.of(video));
        when(providerRepository.findByChannelAndDeletedFalse("ALIYUN-COSYVOICE"))
                .thenReturn(Optional.of(tts));

        AliyunKlingVideoProperties videoProperties = new AliyunKlingVideoProperties();
        videoProperties.setEnabled(true);
        videoProperties.setWorkspaceId("ws-test");
        videoProperties.setApiKey("env-video-key");
        videoProperties.setModel("kling/kling-v3-omni-video-generation");
        videoProperties.setTimeoutSeconds(600);

        AliyunCosyVoiceTtsProperties ttsProperties = new AliyunCosyVoiceTtsProperties();
        ttsProperties.setEnabled(true);
        ttsProperties.setWorkspaceId("ws-test");
        ttsProperties.setApiKey("env-tts-key");
        ttsProperties.setModel("cosyvoice-v3-plus");
        ttsProperties.setTimeoutSeconds(120);

        AliyunProviderSeeder seeder = new AliyunProviderSeeder(
                providerRepository, skillRepository, videoProperties, ttsProperties);

        seeder.run(mock(ApplicationArguments.class));

        verify(providerRepository).save(video);
        verify(providerRepository).save(tts);
        assertThat(video.getBaseUrl())
                .isEqualTo("https://ws-test.cn-beijing.maas.aliyuncs.com");
        assertThat(video.getApiKey()).isEqualTo("env-video-key");
        assertThat(video.getModelName()).isEqualTo("kling/kling-v3-omni-video-generation");
        assertThat(video.getTimeoutSeconds()).isEqualTo(600);
        assertThat(video.getOnline()).isTrue();
        assertThat(tts.getBaseUrl())
                .isEqualTo("https://ws-test.cn-beijing.maas.aliyuncs.com");
        assertThat(tts.getApiKey()).isEqualTo("env-tts-key");
        assertThat(tts.getModelName()).isEqualTo("cosyvoice-v3-plus");
        assertThat(tts.getTimeoutSeconds()).isEqualTo(120);
        assertThat(tts.getOnline()).isTrue();
    }

    @Test
    void repairsPlaceholderBaseUrlsInsteadOfKeepingThemOnline() {
        AiProviderConfigRepository providerRepository = mock(AiProviderConfigRepository.class);
        SkillRepository skillRepository = mock(SkillRepository.class);
        AiProviderConfig video = AiProviderConfig.builder()
                .name("可灵AI视频·阿里云百炼")
                .type("VIDEO")
                .channel("ALIYUN-KLING-VIDEO")
                .providerImpl(ProviderNames.ALIYUN_VIDEO)
                .baseUrl("https://api.example.com/v1/generate")
                .apiKey("db-video-key")
                .modelName("kling/kling-v3-omni-video-generation")
                .timeoutSeconds(600)
                .online(true)
                .deleted(false)
                .build();
        AiProviderConfig tts = AiProviderConfig.builder()
                .name("CosyVoice TTS·阿里云百炼")
                .type("AUDIO")
                .channel("ALIYUN-COSYVOICE")
                .providerImpl(ProviderNames.ALIYUN_TTS)
                .baseUrl("https://api.example.com/v1/generate")
                .apiKey("db-tts-key")
                .modelName("cosyvoice-v3-plus")
                .timeoutSeconds(180)
                .online(true)
                .deleted(false)
                .build();
        when(providerRepository.findByChannelAndDeletedFalse("ALIYUN-KLING-VIDEO"))
                .thenReturn(Optional.of(video));
        when(providerRepository.findByChannelAndDeletedFalse("ALIYUN-COSYVOICE"))
                .thenReturn(Optional.of(tts));

        AliyunKlingVideoProperties videoProperties = new AliyunKlingVideoProperties();
        videoProperties.setEnabled(true);
        videoProperties.setWorkspaceId("ws-real");
        AliyunCosyVoiceTtsProperties ttsProperties = new AliyunCosyVoiceTtsProperties();
        ttsProperties.setEnabled(true);
        ttsProperties.setWorkspaceId("ws-real");

        new AliyunProviderSeeder(
                providerRepository, skillRepository, videoProperties, ttsProperties)
                .run(mock(ApplicationArguments.class));

        assertThat(video.getBaseUrl())
                .isEqualTo("https://ws-real.cn-beijing.maas.aliyuncs.com");
        assertThat(tts.getBaseUrl())
                .isEqualTo("https://ws-real.cn-beijing.maas.aliyuncs.com");
        assertThat(video.getOnline()).isTrue();
        assertThat(tts.getOnline()).isTrue();
    }
}
