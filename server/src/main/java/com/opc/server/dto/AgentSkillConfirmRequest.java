package com.opc.server.dto;

import jakarta.validation.constraints.NotBlank;

import java.util.Map;

public record AgentSkillConfirmRequest(
        Long styleId,
        Long providerConfigId,
        @NotBlank(message = "提示词不能为空") String prompt,
        String negativePrompt,
        String refImageUrl,
        Map<String, Object> params
) {
}
