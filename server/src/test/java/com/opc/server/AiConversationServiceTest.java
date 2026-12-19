package com.opc.server;

import com.opc.server.ai.langchain.LangChain4jProperties;
import com.opc.server.ai.langchain.MockChatModel;
import com.opc.server.ai.langchain.ResolvedChatModel;
import com.opc.server.ai.langchain.ChatModelFactory;
import com.opc.server.dto.AiChatRequest;
import com.opc.server.dto.AiChatResponse;
import com.opc.server.dto.AiPromptOptimizeRequest;
import com.opc.server.dto.AiPromptOptimizeResponse;
import com.opc.server.entity.AiChatMessage;
import com.opc.server.entity.AiChatSession;
import com.opc.server.repository.AiChatMessageRepository;
import com.opc.server.repository.AiChatSessionRepository;
import com.opc.server.repository.AiProviderConfigRepository;
import com.opc.server.repository.AiTaskRepository;
import com.opc.server.repository.AiToolCallLogRepository;
import com.opc.server.repository.SkillRepository;
import com.opc.server.service.AiConversationService;
import com.opc.server.service.McpService;
import com.opc.server.service.OrderService;
import com.opc.server.service.WalletService;
import com.opc.server.service.WorkService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AiConversationServiceTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private AiChatSessionRepository sessionRepository;
    private AiChatMessageRepository messageRepository;
    private AiConversationService service;

    @BeforeEach
    void setUp() {
        sessionRepository = mock(AiChatSessionRepository.class);
        messageRepository = mock(AiChatMessageRepository.class);
        ChatModelFactory factory = mock(ChatModelFactory.class);
        LangChain4jProperties properties = new LangChain4jProperties();
        properties.setMemoryWindow(8);
        ResolvedChatModel resolved = new ResolvedChatModel(
                new MockChatModel(objectMapper), "mock-langchain4j", "local-mock", true);
        when(factory.resolve(ArgumentMatchers.any())).thenReturn(resolved);
        when(sessionRepository.save(ArgumentMatchers.any())).thenAnswer(invocation -> {
            AiChatSession session = invocation.getArgument(0);
            if (session.getId() == null) session.setId(10L);
            if (session.getCreatedAt() == null) session.setCreatedAt(LocalDateTime.now());
            return session;
        });
        when(messageRepository.findBySessionIdAndUserIdAndDeletedFalseOrderByCreatedAtDescIdDesc(
                ArgumentMatchers.any(), ArgumentMatchers.any(), ArgumentMatchers.any()))
                .thenReturn(List.of());
        when(messageRepository.save(ArgumentMatchers.any())).thenAnswer(invocation -> {
            AiChatMessage message = invocation.getArgument(0);
            if (message.getId() == null) message.setId(100L);
            if (message.getCreatedAt() == null) message.setCreatedAt(LocalDateTime.now());
            return message;
        });
        service = new AiConversationService(factory, properties, sessionRepository,
                messageRepository, mock(OrderService.class), mock(WalletService.class),
                mock(WorkService.class), mock(AiProviderConfigRepository.class),
                mock(SkillRepository.class), mock(AiTaskRepository.class),
                mock(AiToolCallLogRepository.class), mock(McpService.class), objectMapper);
    }

    @Test
    void chatPersistsUserAndAssistantMessages() {
        AiChatResponse response = service.chat(1L,
                new AiChatRequest(null, null, null, "帮我规划一个商品主图"));

        assertThat(response.sessionNo()).startsWith("ais_");
        assertThat(response.mock()).isTrue();
        assertThat(response.reply()).contains("LangChain4j Mock");
        verify(messageRepository, times(2)).save(ArgumentMatchers.any());
    }

    @Test
    void promptOptimizeReturnsStructuredResult() {
        AiPromptOptimizeResponse response = service.optimizePrompt(1L,
                new AiPromptOptimizeRequest(null, null, "IMAGE", null, "香水商品主图，清爽一点"));

        assertThat(response.sessionNo()).startsWith("ais_");
        assertThat(response.prompt()).contains("香水商品主图");
        assertThat(response.negativePrompt()).isNotBlank();
        assertThat(response.width()).isEqualTo(1024);
        assertThat(response.mock()).isTrue();
        verify(messageRepository, times(2)).save(ArgumentMatchers.any());
    }
}


