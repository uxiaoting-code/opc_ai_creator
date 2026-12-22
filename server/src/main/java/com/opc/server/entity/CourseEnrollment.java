package com.opc.server.entity;

import com.opc.server.entity.enums.CourseEnrollmentStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** 用户课程报名记录。 */
@Entity
@Table(name = "t_course_enrollment",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_course_enrollment_no", columnNames = "enrollment_no"),
                @UniqueConstraint(name = "uk_course_enrollment_dedupe", columnNames = "dedupe_key")
        })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CourseEnrollment extends BaseEntity {

    @Column(name = "dedupe_key", nullable = false, length = 80)
    private String dedupeKey;
    @Column(name = "enrollment_no", nullable = false, length = 32)
    private String enrollmentNo;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "course_id", nullable = false)
    private Long courseId;

    @Column(name = "session_id")
    private Long sessionId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    @Builder.Default
    private CourseEnrollmentStatus status = CourseEnrollmentStatus.ENROLLED;
}
