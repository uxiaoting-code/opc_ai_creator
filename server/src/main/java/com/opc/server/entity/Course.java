package com.opc.server.entity;

import com.opc.server.entity.enums.CourseStatus;
import com.opc.server.entity.enums.CourseType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.util.ArrayList;
import java.util.List;

/** 课程主数据。 */
@Entity
@Table(name = "t_course",
        uniqueConstraints = @UniqueConstraint(name = "uk_course_no", columnNames = "course_no"))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Course extends BaseEntity {

    @Column(name = "course_no", nullable = false, length = 40)
    private String courseNo;

    @Column(name = "title", nullable = false, length = 160)
    private String title;

    @Column(name = "subtitle", length = 500)
    private String subtitle;

    @Lob
    @Column(name = "description")
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "course_type", nullable = false, length = 20)
    @Builder.Default
    private CourseType courseType = CourseType.ONLINE;

    @Column(name = "cover_url", length = 1000)
    private String coverUrl;

    @Column(name = "teacher_name", length = 80)
    private String teacherName;

    @Column(name = "teacher_title", length = 120)
    private String teacherTitle;

    @Column(name = "teacher_bio", length = 1000)
    private String teacherBio;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "highlights_json", columnDefinition = "json")
    @Builder.Default
    private List<String> highlights = new ArrayList<>();

    @Column(name = "pass_score", nullable = false)
    @Builder.Default
    private Integer passScore = 80;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    @Builder.Default
    private CourseStatus status = CourseStatus.DRAFT;

    @Column(name = "sort_order", nullable = false)
    @Builder.Default
    private Integer sortOrder = 0;

    @Column(name = "deleted", nullable = false)
    @Builder.Default
    private Boolean deleted = false;
}
