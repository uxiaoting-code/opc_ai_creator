package com.opc.server.dto;

import java.util.List;

/** 课程详情。 */
public record CourseDetailResponse(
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
        int lessonCount,
        int totalDurationSeconds,
        List<CourseSessionResponse> sessions,
        List<CourseLessonResponse> lessons,
        CourseEnrollmentResponse enrollment
) {
}
