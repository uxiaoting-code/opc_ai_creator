package com.opc.server.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "opc.provider.aliyun-video")
@Getter
@Setter
public class AliyunKlingVideoProperties {
    private boolean enabled = false;
    private String workspaceId;
    private String baseUrl;
    private String apiKey;
    private String model = "kling/kling-v3-omni-video-generation";
    private String createPath = "/api/v1/services/aigc/video-generation/video-synthesis";
    private String queryPath = "/api/v1/tasks/{{providerTaskId}}";
    private int timeoutSeconds = 900;
    private String mode = "std";
    private int durationSeconds = 5;
    private boolean audio = false;
    private boolean watermark = false;
    private String responseTaskIdPath = "output.task_id";
    private String responseStatusPath = "output.task_status";
    private String responseResultUrlPath = "output.video_url";
    private String responseErrorCodePath = "output.code";
    private String responseErrorMessagePath = "output.message";
    private String processingStatuses = "PENDING,RUNNING";
    private String successStatuses = "SUCCEEDED";
    private String failureStatuses = "FAILED,CANCELED,UNKNOWN";
}
