package com.opc.server.dto;

import com.opc.server.entity.enums.CourseSessionStatus;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

/** 管理端线下场次请求。 */
public record AdminCourseSessionRequest(
        @NotBlank(message = "请填写城市")
        @Size(max = 80, message = "城市最多 80 字")
        String city,
        @NotBlank(message = "请填写期数")
        @Size(max = 80, message = "期数最多 80 字")
        String term,
        @NotNull(message = "请选择开始时间")
        LocalDateTime startAt,
        @NotNull(message = "请选择结束时间")
        LocalDateTime endAt,
        @NotBlank(message = "请填写培训地址")
        @Size(max = 500, message = "地址最多 500 字")
        String address,
        @Size(max = 80, message = "讲师名称最多 80 字")
        String teacherName,
        @NotNull(message = "请填写容量")
        @Min(value = 1, message = "容量至少为 1")
        Integer capacity,
        LocalDateTime checkinStartAt,
        LocalDateTime checkinEndAt,
        @NotNull(message = "请选择场次状态")
        CourseSessionStatus status,
        Integer sortOrder
) {
}
