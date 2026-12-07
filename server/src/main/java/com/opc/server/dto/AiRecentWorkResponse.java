package com.opc.server.dto;

import java.time.LocalDateTime;

/** AI 助手引用最近作品时使用的精简信息。 */
public record AiRecentWorkResponse(
        Long id,
        Long taskId,
        String title,
        String type,
        String coverUrl,
        String resourceUrl,
        String prompt,
        LocalDateTime createdAt
) {

    public static AiRecentWorkResponse from(WorkResponse work) {
        return new AiRecentWorkResponse(
                work.id(),
                work.taskId(),
                work.title(),
                work.type(),
                work.coverUrl(),
                work.resourceUrl(),
                work.prompt(),
                work.createdAt()
        );
    }
}
