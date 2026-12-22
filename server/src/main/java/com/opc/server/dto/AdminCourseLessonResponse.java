package com.opc.server.dto;

/** 管理端课时响应。 */
public record AdminCourseLessonResponse(
        Long id,
        String chapterTitle,
        String title,
        String summary,
        String teacherName,
        int durationSeconds,
        String videoSource,
        String videoSourceLabel,
        String videoUrl,
        String coverUrl,
        boolean previewAllowed,
        int sortOrder
) {
}
