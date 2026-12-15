package com.opc.server;

import com.opc.server.ai.AiProvider;
import com.opc.server.ai.AiProviderRouter;
import com.opc.server.ai.ProviderNames;
import com.opc.server.ai.ProviderRuntimeConfig;
import com.opc.server.ai.impl.HttpApiProvider;
import com.opc.server.ai.langchain.ChatModelFactory;
import com.opc.server.dto.ProviderTestResponse;
import com.opc.server.entity.AiProviderConfig;
import com.opc.server.repository.AiProviderConfigRepository;
import com.opc.server.service.AiProviderConfigService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AiProviderConfigServiceTest {

    @Mock
    private AiProviderConfigRepository repository;

    @Mock
    private HttpApiProvider httpApiProvider;

    @Mock
    private AiProviderRouter providerRouter;

    @Mock
    private ChatModelFactory chatModelFactory;

    @Mock
    private AiProvider provider;

    private AiProviderConfigService service;

    @BeforeEach
    void setUp() {
        service = new AiProviderConfigService(
                repository, httpApiProvider, providerRouter, chatModelFactory);
    }

    @Test
    void aliyunKlingVideoTestUsesRegisteredProvider() {
        AiProviderConfig config = AiProviderConfig.builder()
                .providerImpl(ProviderNames.ALIYUN_VIDEO)
                .baseUrl("https://example.com")
                .modelName("kling/model")
                .apiKey("key")
                .build();
        when(repository.findByIdAndDeletedFalse(7L)).thenReturn(Optional.of(config));
        when(providerRouter.isStrictRealProvider(ProviderNames.ALIYUN_VIDEO)).thenReturn(true);
        when(providerRouter.routeByConfig(any(ProviderRuntimeConfig.class)))
                .thenReturn(provider);
        when(provider.isAvailable()).thenReturn(true);

        ProviderTestResponse response = service.test(7L, null);

        assertTrue(response.success());
        assertTrue(response.message().contains("已启用且配置完整"));
        assertFalse(response.message().contains("不支持"));
    }

    @Test
    void aliyunKlingVideoTestExplainsDisabledOrIncompleteConfig() {
        AiProviderConfig config = AiProviderConfig.builder()
                .providerImpl(ProviderNames.ALIYUN_VIDEO)
                .build();
        when(repository.findByIdAndDeletedFalse(8L)).thenReturn(Optional.of(config));
        when(providerRouter.isStrictRealProvider(ProviderNames.ALIYUN_VIDEO)).thenReturn(true);
        when(providerRouter.routeByConfig(any(ProviderRuntimeConfig.class)))
                .thenReturn(provider);
        when(provider.isAvailable()).thenReturn(false);

        ProviderTestResponse response = service.test(8L, null);

        assertFalse(response.success());
        assertTrue(response.message().contains("配置不完整"));
        assertTrue(response.message().contains("API Key"));
        assertFalse(response.message().contains("不支持"));
    }

    @Test
    void chatTestExplainsMissingConfigurationBeforeCallingNetwork() {
        AiProviderConfig config = AiProviderConfig.builder()
                .type("CHAT")
                .providerImpl(ProviderNames.OPENAI)
                .baseUrl("https://llm.example.com/v1")
                .modelName("test-model")
                .build();
        when(repository.findByIdAndDeletedFalse(9L)).thenReturn(Optional.of(config));

        ProviderTestResponse response = service.test(9L, null);

        assertFalse(response.success());
        assertTrue(response.message().contains("baseUrl"));
        assertTrue(response.message().contains("API Key"));
    }
}
