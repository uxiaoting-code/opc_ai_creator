package com.opc.server.dto;

import jakarta.validation.constraints.NotBlank;

/** 管理端凭证码签到请求。 */
public record CourseCheckInRequest(
        @NotBlank(message = "请输入报名凭证码")
        String credentialCode
) {
}
