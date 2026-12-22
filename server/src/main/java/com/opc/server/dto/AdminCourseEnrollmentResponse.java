package com.opc.server.dto;

import java.time.LocalDateTime;

/** 管理端报名、签到与考核列表行。 */
public record AdminCourseEnrollmentResponse(
        Long id,
        String enrollmentNo,
        Long userId,
        String username,
        String nickname,
        Long courseId,
        String courseTitle,
        Long sessionId,
        String sessionCity,
        String sessionTerm,
        String status,
        String statusLabel,
        LocalDateTime enrolledAt,
        boolean checkedIn,
        LocalDateTime checkedInAt,
        Integer score,
        Boolean passed,
        String assessmentComment,
        LocalDateTime assessedAt
) {
}
