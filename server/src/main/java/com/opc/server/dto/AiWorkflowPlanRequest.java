package com.opc.server.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AiWorkflowPlanRequest(
        @NotBlank @Size(max = 2000) String message,
        @Size(max = 64) String sessionNo,
        Long orderId,
        Long chatProviderConfigId,
        Long imageProviderConfigId,
        Long imageSkillId,
        Long videoProviderConfigId,
        Long videoSkillId,
        Long audioProviderConfigId,
        Long audioSkillId,
        Long referenceWorkId,
        Long referenceOrderId,
        @Min(1) @Max(10) Integer durationSeconds
) {

    /** 兼容未传参考商单的调用方。 */
    public AiWorkflowPlanRequest(String message,
                                 String sessionNo,
                                 Long orderId,
                                 Long chatProviderConfigId,
                                 Long imageProviderConfigId,
                                 Long imageSkillId,
                                 Long videoProviderConfigId,
                                 Long videoSkillId,
                                 Long audioProviderConfigId,
                                 Long audioSkillId,
                                 Long referenceWorkId,
                                 Integer durationSeconds) {
        this(message, sessionNo, orderId, chatProviderConfigId,
                imageProviderConfigId, imageSkillId, videoProviderConfigId, videoSkillId,
                audioProviderConfigId, audioSkillId, referenceWorkId, null,
                durationSeconds);
    }

    /** 兼容旧调用方的构造方式。 */
    public AiWorkflowPlanRequest(String message,
                                 String sessionNo,
                                 Long orderId,
                                 Long imageProviderConfigId,
                                 Long imageSkillId,
                                 Long videoProviderConfigId,
                                 Long videoSkillId,
                                 Long audioProviderConfigId,
                                 Long audioSkillId,
                                 Integer durationSeconds) {
        this(message, sessionNo, orderId, null,
                imageProviderConfigId, imageSkillId, videoProviderConfigId, videoSkillId,
                audioProviderConfigId, audioSkillId, null, null, durationSeconds);
    }
}
