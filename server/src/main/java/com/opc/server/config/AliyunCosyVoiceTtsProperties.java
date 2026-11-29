package com.opc.server.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "opc.provider.aliyun-tts")
@Getter
@Setter
public class AliyunCosyVoiceTtsProperties {
    private boolean enabled = false;
    private String workspaceId;
    private String baseUrl;
    private String apiKey;
    private String model = "cosyvoice-v3-plus";
    private String voice = "longanyang";
    private String format = "mp3";
    private int sampleRate = 22050;
    private int volume = 50;
    private double rate = 1.0;
    private String createPath = "/api/v1/services/audio/tts/SpeechSynthesizer";
    private int timeoutSeconds = 180;
    private String responseAudioUrlPath = "output.audio.url";
    private String responseAudioBase64Path = "output.audio.data";
    private String responseErrorCodePath = "code";
    private String responseErrorMessagePath = "message";
}
