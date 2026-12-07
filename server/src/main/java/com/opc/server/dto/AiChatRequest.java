package com.opc.server.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** LangChain4j 对话请求。 */
public record AiChatRequest(
        @Size(max = 64, message = "会话编号最长 64 个字符") String sessionNo,
        Long providerConfigId,
        Long orderId,
        @NotBlank(message = "请输入消息")
        @Size(max = 4000, message = "消息最长 4000 个字符") String message
) {
}
