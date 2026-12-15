package com.opc.server;

import com.opc.server.ai.ProviderNames;
import com.opc.server.ai.langchain.LangChain4jProperties;
import com.opc.server.config.VolcengineImageProperties;
import com.opc.server.entity.AiProviderConfig;
import com.opc.server.init.ContainerModelSeeder;
import com.opc.server.repository.AiProviderConfigRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.ApplicationArguments;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ContainerModelSeederTest {

    @Test
    void seedsImageAndChatProvidersFromContainerEnvironment() {
        AiProviderConfigRepository repository = mock(AiProviderConfigRepository.class);
        when(repository.findByChannelAndDeletedFalse("VOLC-SEEDREAM"))
                .thenReturn(Optional.empty());
        when(repository.findByChannelAndDeletedFalse("DEEPSEEK-CHAT"))
                .thenReturn(Optional.empty());

        VolcengineImageProperties image = new VolcengineImageProperties();
        image.setEnabled(true);
        image.setBaseUrl("https://ark.example/api/v3");
        image.setApiKey("image-key");
        image.setModel("image-model");

        LangChain4jProperties chat = new LangChain4jProperties();
        chat.setEnabled(true);
        chat.setMode("openai-compatible");
        chat.setBaseUrl("https://api.deepseek.com/v1");
        chat.setApiKey("chat-key");
        chat.setModelName("deepseek-chat");

        new ContainerModelSeeder(repository, image, chat)
                .run(mock(ApplicationArguments.class));

        ArgumentCaptor<AiProviderConfig> captor = ArgumentCaptor.forClass(AiProviderConfig.class);
        verify(repository, times(2)).save(captor.capture());
        AiProviderConfig imageConfig = captor.getAllValues().stream()
                .filter(row -> "VOLC-SEEDREAM".equals(row.getChannel()))
                .findFirst().orElseThrow();
        AiProviderConfig chatConfig = captor.getAllValues().stream()
                .filter(row -> "DEEPSEEK-CHAT".equals(row.getChannel()))
                .findFirst().orElseThrow();

        assertThat(imageConfig.getProviderImpl()).isEqualTo(ProviderNames.HTTP);
        assertThat(imageConfig.getApiKey()).isEqualTo("image-key");
        assertThat(imageConfig.getRequestBodyJson()).contains("{{prompt}}");
        assertThat(imageConfig.getOnline()).isTrue();
        assertThat(chatConfig.getProviderImpl()).isEqualTo(ProviderNames.OPENAI);
        assertThat(chatConfig.getModelName()).isEqualTo("deepseek-chat");
        assertThat(chatConfig.getApiKey()).isEqualTo("chat-key");
        assertThat(chatConfig.getOnline()).isTrue();
    }
}
