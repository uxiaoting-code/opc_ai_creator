package com.opc.server.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** Volcengine Ark Seedream image model configuration for container seeding. */
@Component
@ConfigurationProperties(prefix = "opc.provider.volcengine-image")
@Getter
@Setter
public class VolcengineImageProperties {

    private boolean enabled = false;
    private String baseUrl = "https://ark.cn-beijing.volces.com/api/v3";
    private String apiKey;
    private String model = "doubao-seedream-5-5-261028";
    private String createPath = "/images/generations";
    private int timeoutSeconds = 180;
    private boolean watermark = true;
}
