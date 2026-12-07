package com.opc.server.dto;

import java.time.LocalDateTime;
import java.util.List;

/** AI 会话历史响应。 */
public record AiChatHistoryResponse(
        String sessionNo,
        String title,
        LocalDateTime createdAt,
        List<AiChatMessageResponse> messages
) {
}