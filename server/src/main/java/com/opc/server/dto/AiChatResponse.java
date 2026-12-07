package com.opc.server.dto;

import java.time.LocalDateTime;

/** AI 对话响应。 */
public record AiChatResponse(
        String sessionNo,
        String reply,
        String provider,
        String modelName,
        boolean mock,
        LocalDateTime createdAt
) {
}