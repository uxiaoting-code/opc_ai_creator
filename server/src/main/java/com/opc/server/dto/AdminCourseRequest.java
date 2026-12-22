package com.opc.server.dto;

import com.opc.server.entity.enums.CourseStatus;
import com.opc.server.entity.enums.CourseType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/** 管理端课程新增 / 编辑请求。 */
public record AdminCourseRequest(
        @NotBlank(message = "请填写课程标题")
        @Size(max = 160, message = "课程标题最多 160 字")
        String title,
        @Size(max = 500, message = "课程副标题最多 500 字")
        String subtitle,
        @Size(max = 5000, message = "课程简介最多 5000 字")
        String description,
        @NotNull(message = "请选择课程类型")
        CourseType courseType,
        @Size(max = 1000, message = "封面地址过长")
        String coverUrl,
        @Size(max = 80, message = "讲师名称最多 80 字")
        String teacherName,
        @Size(max = 120, message = "讲师头衔最多 120 字")
        String teacherTitle,
        @Size(max = 1000, message = "讲师简介最多 1000 字")
        String teacherBio,
        List<@Size(max = 200, message = "课程亮点单项最多 200 字") String> highlights,
        @Min(value = 0, message = "及格分不能小于 0")
        @Max(value = 100, message = "及格分不能大于 100")
        Integer passScore,
        @NotNull(message = "请选择课程状态")
        CourseStatus status,
        Integer sortOrder
) {
}
