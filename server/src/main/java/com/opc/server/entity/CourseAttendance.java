package com.opc.server.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/** 线下课程签到记录。 */
@Entity
@Table(name = "t_course_attendance",
        uniqueConstraints = @UniqueConstraint(name = "uk_course_attendance_enrollment", columnNames = "enrollment_id"))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CourseAttendance extends BaseEntity {

    @Column(name = "enrollment_id", nullable = false)
    private Long enrollmentId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "session_id", nullable = false)
    private Long sessionId;

    @Column(name = "checked_in_at", nullable = false)
    private LocalDateTime checkedInAt;

    @Column(name = "checked_in_by", nullable = false)
    private Long checkedInBy;

    @Column(name = "method", nullable = false, length = 20)
    @Builder.Default
    private String method = "CODE";

    @Column(name = "remark", length = 500)
    private String remark;
}
