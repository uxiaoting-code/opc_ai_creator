package com.opc.server.dto;

import java.time.LocalDateTime;

/** 课程列表卡片。 */
public record CourseSummaryResponse(
        Long id,
        String courseNo,
        String title,
        String subtitle,
        String type,
        String typeLabel,
        String coverUrl,
        String teacherName,
        String meta,
        int lessonCount,
        int totalDurationSeconds,
        boolean enrolled,
        Long myEnrollmentId,
        String enrollmentStatus,
        int progressPercent
) {
}
