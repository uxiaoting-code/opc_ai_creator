package com.opc.server.dto;

import java.util.List;

/** 管理端课程完整响应。 */
public record AdminCourseResponse(
        Long id,
        String courseNo,
        String title,
        String subtitle,
        String description,
        String type,
        String typeLabel,
        String coverUrl,
        String teacherName,
        String teacherTitle,
        String teacherBio,
        List<String> highlights,
        int passScore,
        String status,
        String statusLabel,
        int sortOrder,
        int lessonCount,
        int sessionCount,
        List<AdminCourseSessionResponse> sessions,
        List<AdminCourseLessonResponse> lessons
) {
}
