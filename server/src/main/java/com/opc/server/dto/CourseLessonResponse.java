package com.opc.server.dto;

/** 课时目录响应；未报名且不可试看时 locked=true 且 videoUrl=null。 */
public record CourseLessonResponse(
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
        boolean locked,
        int progressSeconds,
        boolean completed,
        int sortOrder
) {
}
