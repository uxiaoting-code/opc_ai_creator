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

/** 管理员录入的课程考核结果。 */
@Entity
@Table(name = "t_course_assessment",
        uniqueConstraints = @UniqueConstraint(name = "uk_course_assessment_enrollment", columnNames = "enrollment_id"))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CourseAssessment extends BaseEntity {

    @Column(name = "enrollment_id", nullable = false)
    private Long enrollmentId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "course_id", nullable = false)
    private Long courseId;

    @Column(name = "score", nullable = false)
    private Integer score;

    @Column(name = "is_passed", nullable = false)
    private Boolean passed;

    @Column(name = "comment", length = 1000)
    private String comment;

    @Column(name = "assessed_by", nullable = false)
    private Long assessedBy;

    @Column(name = "assessed_at", nullable = false)
    private LocalDateTime assessedAt;
}
