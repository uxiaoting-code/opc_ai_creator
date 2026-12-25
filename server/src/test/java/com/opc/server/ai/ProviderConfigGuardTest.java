package com.opc.server.ai;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ProviderConfigGuardTest {

    @Test
    void rejectsReservedExampleAndPlaceholderUrls() {
        assertThat(ProviderConfigGuard.isUsableBaseUrl(
                "https://api.example.com/v1/generate")).isFalse();
        assertThat(ProviderConfigGuard.isUsableBaseUrl(
                "https://ws-xxxxxxxx.cn-beijing.maas.aliyuncs.com")).isFalse();
        assertThat(ProviderConfigGuard.isUsableBaseUrl(
                "https://your-domain.com/v1")).isFalse();
    }

    @Test
    void acceptsRealRemoteAndLocalDevelopmentUrls() {
        assertThat(ProviderConfigGuard.isUsableBaseUrl(
                "https://ws-real.cn-beijing.maas.aliyuncs.com")).isTrue();
        assertThat(ProviderConfigGuard.isUsableBaseUrl(
                "https://api.deepseek.com")).isTrue();
        assertThat(ProviderConfigGuard.isUsableBaseUrl(
                "http://127.0.0.1:7860")).isTrue();
    }
}
