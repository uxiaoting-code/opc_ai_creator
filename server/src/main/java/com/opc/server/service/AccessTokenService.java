package com.opc.server.service;

import com.opc.server.common.BizException;
import com.opc.server.dto.AccessTokenCreateRequest;
import com.opc.server.dto.AccessTokenCreatedResponse;
import com.opc.server.dto.AccessTokenResponse;
import com.opc.server.entity.User;
import com.opc.server.entity.UserAccessToken;
import com.opc.server.repository.UserAccessTokenRepository;
import com.opc.server.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** 用户个人访问令牌（PAT）的创建、吊销和 MCP 请求认证。 */
@Service
public class AccessTokenService {

    public static final Set<String> ALLOWED_SCOPES = Set.of(
            "orders:read", "tasks:read", "skills:read",
            "models:read", "works:read"
    );

    private static final SecureRandom RANDOM = new SecureRandom();
    private final UserAccessTokenRepository tokenRepository;
    private final UserRepository userRepository;

    public AccessTokenService(UserAccessTokenRepository tokenRepository,
                              UserRepository userRepository) {
        this.tokenRepository = tokenRepository;
        this.userRepository = userRepository;
    }

    @Transactional
    public AccessTokenCreatedResponse create(Long userId, AccessTokenCreateRequest request) {
        List<String> scopes = normalizeScopes(request.scopes());
        int days = request.expiresInDays() == null
                ? 90 : Math.max(1, Math.min(365, request.expiresInDays()));
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String raw = "opc_pat_" + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        UserAccessToken token = tokenRepository.save(UserAccessToken.builder()
                .userId(userId)
                .name(request.name().trim())
                .tokenPrefix(raw.substring(0, Math.min(18, raw.length())))
                .tokenHash(hash(raw))
                .scopes(String.join(",", scopes))
                .expiresAt(LocalDateTime.now().plusDays(days))
                .build());
        return new AccessTokenCreatedResponse(
                token.getId(), token.getName(), raw, token.getTokenPrefix(),
                AccessTokenResponse.splitScopes(token.getScopes()),
                token.getExpiresAt());
    }

    @Transactional(readOnly = true)
    public List<AccessTokenResponse> list(Long userId) {
        return tokenRepository.findByUserIdOrderByCreatedAtDescIdDesc(userId)
                .stream().map(AccessTokenResponse::from).toList();
    }

    @Transactional
    public void revoke(Long userId, Long tokenId) {
        UserAccessToken token = tokenRepository.findByIdAndUserId(tokenId, userId)
                .orElseThrow(() -> new BizException(
                        com.opc.server.common.ErrorCode.BAD_REQUEST, "访问令牌不存在"));
        if (token.getRevokedAt() == null) {
            token.setRevokedAt(LocalDateTime.now());
            tokenRepository.save(token);
        }
    }

    /**
     * 校验 MCP Bearer Token，返回令牌所属用户和 Scope。
     * Token 参数中的 userId 一律不可信，身份只来自这里。
     */
    @Transactional
    public Principal authenticate(String rawToken) {
        if (rawToken == null || rawToken.isBlank() || !rawToken.startsWith("opc_pat_")) {
            throw BizException.unauthorized("缺少或无效的 OPC 访问令牌");
        }
        UserAccessToken token = tokenRepository.findByTokenHash(hash(rawToken.trim()))
                .orElseThrow(() -> BizException.unauthorized("访问令牌无效"));
        LocalDateTime now = LocalDateTime.now();
        if (token.getRevokedAt() != null) {
            throw BizException.unauthorized("访问令牌已吊销");
        }
        if (token.getExpiresAt() == null || !token.getExpiresAt().isAfter(now)) {
            throw BizException.unauthorized("访问令牌已过期");
        }
        User user = userRepository.findByIdAndDeletedFalse(token.getUserId())
                .orElseThrow(() -> BizException.unauthorized("令牌所属用户不存在"));
        if (user.getStatus() == null || user.getStatus() != 1) {
            throw BizException.unauthorized("令牌所属账号已停用");
        }
        if (token.getLastUsedAt() == null
                || token.getLastUsedAt().isBefore(now.minusMinutes(1))) {
            token.setLastUsedAt(now);
            tokenRepository.save(token);
        }
        return new Principal(token.getUserId(), token.getId(), token.getName(),
                Set.copyOf(AccessTokenResponse.splitScopes(token.getScopes())));
    }

    private List<String> normalizeScopes(List<String> requested) {
        LinkedHashSet<String> values = new LinkedHashSet<>();
        if (requested == null || requested.isEmpty()) {
            values.addAll(List.of("orders:read", "tasks:read", "skills:read",
                    "models:read", "works:read"));
        } else {
            for (String value : requested) {
                String scope = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
                if (!ALLOWED_SCOPES.contains(scope)) {
                    throw new BizException(com.opc.server.common.ErrorCode.BAD_REQUEST,
                            "不支持的 Scope：" + value + "；只允许只读 Scope");
                }
                values.add(scope);
            }
        }
        return List.copyOf(values);
    }

    private static String hash(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(
                    digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    public record Principal(Long userId, Long tokenId, String tokenName, Set<String> scopes) {
        public boolean hasScope(String scope) {
            return scopes.contains(scope);
        }
    }
}
