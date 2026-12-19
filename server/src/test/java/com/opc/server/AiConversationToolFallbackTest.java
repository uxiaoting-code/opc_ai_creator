package com.opc.server;

import com.opc.server.ai.langchain.ChatModelFactory;
import com.opc.server.ai.langchain.LangChain4jProperties;
import com.opc.server.ai.langchain.ResolvedChatModel;
import com.opc.server.dto.AiChatRequest;
import com.opc.server.dto.AiChatResponse;
import com.opc.server.dto.WalletSummaryResponse;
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
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AiConversationToolFallbackTest {

    @Test
    void walletQuestionUsesToolFallbackWhenModelDoesNotCallTools() {
        ChatModelFactory factory = mock(ChatModelFactory.class);
        ChatModel model = new ChatModel() {
            @Override
            public ChatResponse doChat(ChatRequest request) {
                return ChatResponse.builder()
                        .aiMessage(AiMessage.from("我不能直接查看你的钱包。"))
                        .build();
            }
        };
        when(factory.resolve(ArgumentMatchers.any())).thenReturn(
                new ResolvedChatModel(model, "openai-compatible", "test-model", false));

        AiChatSessionRepository sessionRepository = mock(AiChatSessionRepository.class);
        AiChatMessageRepository messageRepository = mock(AiChatMessageRepository.class);
        AiToolCallLogRepository toolLogRepository = mock(AiToolCallLogRepository.class);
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
            message.setId(100L);
            message.setCreatedAt(LocalDateTime.now());
            return message;
        });
        when(toolLogRepository.countBySessionIdAndUserId(10L, 1L)).thenReturn(0L);
        WalletService walletService = mock(WalletService.class);
        when(walletService.summary(1L)).thenReturn(new WalletSummaryResponse(
                1000L, 0L, 2000L, 500L, 88));

        AiConversationService service = new AiConversationService(
                factory,
                new LangChain4jProperties(),
                sessionRepository,
                messageRepository,
                mock(OrderService.class),
                walletService,
                mock(WorkService.class),
                mock(AiProviderConfigRepository.class),
                mock(SkillRepository.class),
                mock(AiTaskRepository.class),
                toolLogRepository,
                mock(McpService.class),
                new ObjectMapper()
        );

        AiChatResponse response = service.chat(1L,
                new AiChatRequest(null, null, null, "我的钱包有多少钱"));

        assertThat(response.reply()).contains("¥10.00", "剩余算力 88");
    }
}
