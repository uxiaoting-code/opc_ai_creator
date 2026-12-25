package com.opc.server.ai;

import java.net.URI;
import java.util.Locale;

/**
 * 真实 Provider 配置的基础地址校验。
 *
 * <p>管理端历史数据和环境变量里可能残留 example/placeholder 地址。
 * 这类地址虽然“非空”，但一定不可用，不能让它们被标记为在线模型，
 * 也不能让 Seeder 因为字段非空就跳过正确配置的补全。
 */
public final class ProviderConfigGuard {

    private ProviderConfigGuard() {
    }

    public static boolean isUsableBaseUrl(String value) {
        if (isBlank(value) || isPlaceholderBaseUrl(value)) {
            return false;
        }
        try {
            URI uri = URI.create(value.trim());
            String scheme = uri.getScheme();
            String host = uri.getHost();
            return ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))
                    && !isBlank(host);
        } catch (IllegalArgumentException ignored) {
            return false;
        }
    }

    public static boolean isPlaceholderBaseUrl(String value) {
        if (isBlank(value)) {
            return false;
        }
        String lower = value.trim().toLowerCase(Locale.ROOT);
        if (lower.contains("your-domain")
                || lower.contains("your_domain")
                || lower.contains("yourdomain")
                || lower.contains("replace-me")
                || lower.contains("changeme")
                || lower.contains("xxxxxxxx")) {
            return true;
        }
        try {
            URI uri = URI.create(value.trim());
            String host = uri.getHost();
            if (isBlank(host)) {
                return false;
            }
            String normalized = host.toLowerCase(Locale.ROOT);
            return normalized.equals("example.com")
                    || normalized.endsWith(".example.com")
                    || normalized.equals("example.org")
                    || normalized.endsWith(".example.org")
                    || normalized.equals("example.net")
                    || normalized.endsWith(".example.net");
        } catch (IllegalArgumentException ignored) {
            return false;
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
