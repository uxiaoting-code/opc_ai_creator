package com.opc.server.dto;

import com.opc.server.entity.UserAccessToken;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;

public record AccessTokenResponse(
        Long id,
        String name,
        String tokenPrefix,
        List<String> scopes,
        LocalDateTime expiresAt,
        LocalDateTime lastUsedAt,
        LocalDateTime revokedAt,
        boolean active,
        LocalDateTime createdAt
) {

    public static AccessTokenResponse from(UserAccessToken token) {
        boolean active = token.getRevokedAt() == null
                && token.getExpiresAt() != null
                && token.getExpiresAt().isAfter(LocalDateTime.now());
        return new AccessTokenResponse(
                token.getId(), token.getName(), token.getTokenPrefix(),
                splitScopes(token.getScopes()), token.getExpiresAt(),
                token.getLastUsedAt(), token.getRevokedAt(), active,
                token.getCreatedAt()
        );
    }

    public static List<String> splitScopes(String scopes) {
        if (scopes == null || scopes.isBlank()) {
            return List.of();
        }
        return Arrays.stream(scopes.split(","))
                .map(String::trim).filter(value -> !value.isEmpty()).toList();
    }
}
