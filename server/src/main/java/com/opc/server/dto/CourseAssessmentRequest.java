package com.opc.server.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** 管理端录入考核结果请求。 */
public record CourseAssessmentRequest(
        @NotNull(message = "请输入考核分数")
        @Min(value = 0, message = "分数不能小于 0")
        @Max(value = 100, message = "分数不能大于 100")
        Integer score,
        @Size(max = 1000, message = "评语最多 1000 字")
        String comment
) {
}
