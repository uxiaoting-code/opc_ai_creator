package com.opc.server.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AgentSkillRunRequest(
        @NotBlank(message = "请输入任务内容")
        @Size(max = 2000, message = "输入最多 2000 字")
        String message,
        String sessionNo,
        Long orderId,
        Long providerConfigId
) {
}
