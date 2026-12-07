package com.opc.server.dto;

import com.opc.server.entity.AiChatMessage;

import java.time.LocalDateTime;

/** AI 会话消息响应。 */
public record AiChatMessageResponse(
        Long id,
        String role,
        String content,
        String provider,
        String modelName,
        boolean mock,
        LocalDateTime createdAt
) {
    public static AiChatMessageResponse from(AiChatMessage message) {
        return new AiChatMessageResponse(
                message.getId(),
                message.getRole(),
                message.getContent(),
                message.getProvider(),
                message.getModelName(),
                Boolean.TRUE.equals(message.getMock()),
                message.getCreatedAt()
        );
    }
}