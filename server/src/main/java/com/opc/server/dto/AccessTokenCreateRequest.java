package com.opc.server.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

public record AccessTokenCreateRequest(
        @NotBlank(message = "请填写令牌名称")
        @Size(max = 100, message = "令牌名称最多 100 字")
        String name,
        @Size(max = 8, message = "Scope 数量过多")
        List<String> scopes,
        Integer expiresInDays
) {
}
