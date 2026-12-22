package com.opc.server.dto;

import jakarta.validation.constraints.Min;

/** 课时播放进度上报。 */
public record CourseProgressRequest(
        @Min(value = 0, message = "播放进度不能为负数") Integer progressSeconds,
        Boolean completed
) {
}
