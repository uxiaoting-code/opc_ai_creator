package com.opc.server.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** AI 提示词优化请求。 */
public record AiPromptOptimizeRequest(
        @Size(max = 64, message = "会话编号最长 64 个字符") String sessionNo,
        Long providerConfigId,
        @Size(max = 20, message = "媒体类型最长 20 个字符") String mediaType,
        Long orderId,
        @NotBlank(message = "请输入创作需求")
        @Size(max = 2000, message = "创作需求最长 2000 个字符") String prompt
) {
}