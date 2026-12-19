package com.opc.server.dto;

import java.time.LocalDateTime;
import java.util.List;

/** 创建令牌时返回一次明文；之后接口只返回前缀。 */
public record AccessTokenCreatedResponse(
        Long id,
        String name,
        String token,
        String tokenPrefix,
        List<String> scopes,
        LocalDateTime expiresAt
) {
}
