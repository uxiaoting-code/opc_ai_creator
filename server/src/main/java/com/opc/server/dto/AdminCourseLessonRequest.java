package com.opc.server.dto;

import com.opc.server.entity.enums.CourseVideoSource;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** 管理端课时请求。 */
public record AdminCourseLessonRequest(
        @Size(max = 160, message = "章节名最多 160 字")
        String chapterTitle,
        @NotBlank(message = "请填写课时标题")
        @Size(max = 180, message = "课时标题最多 180 字")
        String title,
        @Size(max = 5000, message = "课时简介最多 5000 字")
        String summary,
        @Size(max = 80, message = "讲师名称最多 80 字")
        String teacherName,
        @Min(value = 0, message = "视频时长不能为负数")
        Integer durationSeconds,
        @NotNull(message = "请选择视频来源")
        CourseVideoSource videoSource,
        @Size(max = 1000, message = "视频地址过长")
        String videoUrl,
        @Size(max = 1000, message = "封面地址过长")
        String coverUrl,
        Boolean previewAllowed,
        Integer sortOrder
) {
}
