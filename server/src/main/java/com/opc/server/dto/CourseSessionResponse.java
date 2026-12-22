package com.opc.server.dto;

import java.time.LocalDateTime;

/** 线下场次响应。 */
public record CourseSessionResponse(
        Long id,
        String sessionNo,
        String city,
        String term,
        LocalDateTime startAt,
        LocalDateTime endAt,
        String address,
        String teacherName,
        int capacity,
        long enrolledCount,
        int remainingSeats,
        String status,
        String statusLabel,
        LocalDateTime checkinStartAt,
        LocalDateTime checkinEndAt,
        boolean enrolled,
        Long myEnrollmentId
) {
}
