package com.opc.server.entity;

import com.opc.server.entity.enums.CourseSessionStatus;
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

import java.time.LocalDateTime;

/** 线下课程场次。 */
@Entity
@Table(name = "t_course_session",
        uniqueConstraints = @UniqueConstraint(name = "uk_course_session_no", columnNames = "session_no"))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CourseSession extends BaseEntity {

    @Column(name = "course_id", nullable = false)
    private Long courseId;

    @Column(name = "session_no", nullable = false, length = 40)
    private String sessionNo;

    @Column(name = "city", nullable = false, length = 80)
    private String city;

    @Column(name = "term", nullable = false, length = 80)
    private String term;

    @Column(name = "start_at", nullable = false)
    private LocalDateTime startAt;

    @Column(name = "end_at", nullable = false)
    private LocalDateTime endAt;

    @Column(name = "address", nullable = false, length = 500)
    private String address;

    @Column(name = "teacher_name", length = 80)
    private String teacherName;

    @Column(name = "capacity", nullable = false)
    private Integer capacity;

    @Column(name = "checkin_start_at")
    private LocalDateTime checkinStartAt;

    @Column(name = "checkin_end_at")
    private LocalDateTime checkinEndAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    @Builder.Default
    private CourseSessionStatus status = CourseSessionStatus.OPEN;

    @Column(name = "sort_order", nullable = false)
    @Builder.Default
    private Integer sortOrder = 0;

    @Column(name = "deleted", nullable = false)
    @Builder.Default
    private Boolean deleted = false;
}
