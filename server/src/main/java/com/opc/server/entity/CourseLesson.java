package com.opc.server.entity;

import com.opc.server.entity.enums.CourseVideoSource;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** 课程章节 / 课时。 */
@Entity
@Table(name = "t_course_lesson")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CourseLesson extends BaseEntity {

    @Column(name = "course_id", nullable = false)
    private Long courseId;

    @Column(name = "chapter_title", length = 160)
    private String chapterTitle;

    @Column(name = "title", nullable = false, length = 180)
    private String title;

    @Lob
    @Column(name = "summary")
    private String summary;

    @Column(name = "teacher_name", length = 80)
    private String teacherName;

    @Column(name = "duration_seconds", nullable = false)
    @Builder.Default
    private Integer durationSeconds = 0;

    @Enumerated(EnumType.STRING)
    @Column(name = "video_source", nullable = false, length = 20)
    @Builder.Default
    private CourseVideoSource videoSource = CourseVideoSource.URL;

    @Column(name = "video_url", length = 1000)
    private String videoUrl;

    @Column(name = "cover_url", length = 1000)
    private String coverUrl;

    @Column(name = "preview_allowed", nullable = false)
    @Builder.Default
    private Boolean previewAllowed = false;

    @Column(name = "sort_order", nullable = false)
    @Builder.Default
    private Integer sortOrder = 0;

    @Column(name = "deleted", nullable = false)
    @Builder.Default
    private Boolean deleted = false;
}
