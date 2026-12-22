package com.opc.server.dto;

import java.time.LocalDateTime;

/** 用户报名记录，包含凭证、签到、考核与进度状态。 */
public record CourseEnrollmentResponse(
        Long id,
        String enrollmentNo,
        Long courseId,
        String courseTitle,
        String courseType,
        String courseTypeLabel,
        String coverUrl,
        Long sessionId,
        String sessionCity,
        String sessionTerm,
        LocalDateTime sessionStartAt,
        LocalDateTime sessionEndAt,
        String sessionAddress,
        String status,
        String statusLabel,
        LocalDateTime enrolledAt,
        boolean checkedIn,
        LocalDateTime checkedInAt,
        Integer score,
        Boolean passed,
        String assessmentComment,
        LocalDateTime assessedAt,
        int progressPercent,
        Long nextLessonId
) {
}
