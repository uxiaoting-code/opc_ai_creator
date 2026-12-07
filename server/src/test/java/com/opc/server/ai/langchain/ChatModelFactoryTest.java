package com.opc.server.ai.langchain;

import com.opc.server.ai.ProviderNames;
import com.opc.server.entity.AiProviderConfig;
import com.opc.server.repository.AiProviderConfigRepository;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ChatModelFactoryTest {

    @Test
    void usesPersistedOnlineRealChatWithoutEnvironmentConfiguration() {
        LangChain4jProperties properties = new LangChain4jProperties();
        properties.setMode("mock");
        AiProviderConfigRepository repository = mock(AiProviderConfigRepository.class);
        when(repository.findByTypeAndOnlineTrueAndDeletedFalseOrderBySortOrderAscIdAsc("CHAT"))
                .thenReturn(List.of(
                        config("演示 Chat", ProviderNames.MOCK, "", ""),
                        config("真实 Chat", ProviderNames.OPENAI,
                                "https://llm.example.com/v1", "persisted-key")
                ));

        ChatModelFactory factory = new ChatModelFactory(
                properties, repository, new ObjectMapper());
        AiProviderConfig resolved = factory.firstPersistedRealChat();

        assertThat(resolved).isNotNull();
        assertThat(resolved.getName()).isEqualTo("真实 Chat");
        assertThat(resolved.getProviderImpl()).isEqualTo(ProviderNames.OPENAI);
    }

    @Test
    void fallsBackToMockWhenNoPersistedRealChatExists() {
        LangChain4jProperties properties = new LangChain4jProperties();
        properties.setMode("mock");
        AiProviderConfigRepository repository = mock(AiProviderConfigRepository.class);
        when(repository.findByTypeAndOnlineTrueAndDeletedFalseOrderBySortOrderAscIdAsc("CHAT"))
                .thenReturn(List.of(config("演示 Chat", ProviderNames.MOCK, "", "")));

        ChatModelFactory factory = new ChatModelFactory(
                properties, repository, new ObjectMapper());
        ResolvedChatModel resolved = factory.resolve(null);

        assertThat(resolved.mock()).isTrue();
        assertThat(resolved.provider()).isEqualTo("mock-langchain4j");
    }

    private AiProviderConfig config(String name, String impl, String baseUrl, String apiKey) {
        return AiProviderConfig.builder()
                .name(name)
                .type("CHAT")
                .providerImpl(impl)
                .baseUrl(baseUrl)
                .apiKey(apiKey)
                .modelName("test-model")
                .online(true)
                .deleted(false)
                .build();
    }
}
