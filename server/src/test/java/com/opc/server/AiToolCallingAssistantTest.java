package com.opc.server;

import com.opc.server.ai.langchain.AiBusinessTools;
import com.opc.server.ai.langchain.AiToolCallingAssistant;
import com.opc.server.dto.WalletSummaryResponse;
import com.opc.server.entity.AiToolCallLog;
import com.opc.server.repository.AiTaskRepository;
import com.opc.server.repository.AiToolCallLogRepository;
import com.opc.server.repository.AiProviderConfigRepository;
import com.opc.server.repository.SkillRepository;
import com.opc.server.service.OrderService;
import com.opc.server.service.WalletService;
import com.opc.server.service.WorkService;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ToolExecutionResultMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.service.AiServices;
import dev.langchain4j.service.tool.ToolArgumentsErrorHandler;
import dev.langchain4j.service.tool.ToolExecutionErrorHandler;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AiToolCallingAssistantTest {

    @Test
    void langchain4jExecutesToolAndUsesResultInFinalAnswer() {
        WalletService walletService = mock(WalletService.class);
        when(walletService.summary(1L)).thenReturn(new WalletSummaryResponse(
                1000L, 0L, 2000L, 500L, 88));
        AiToolCallLogRepository logRepository = mock(AiToolCallLogRepository.class);
        when(logRepository.save(ArgumentMatchers.any())).thenAnswer(invocation -> invocation.getArgument(0));

        AiBusinessTools tools = new AiBusinessTools(
                1L, 10L, mock(OrderService.class), walletService,
                mock(WorkService.class), mock(AiProviderConfigRepository.class),
                mock(SkillRepository.class), mock(AiTaskRepository.class),
                logRepository, new ObjectMapper());

        AtomicInteger calls = new AtomicInteger();
        ChatModel model = new ChatModel() {
            @Override
            public ChatResponse doChat(ChatRequest request) {
                if (calls.getAndIncrement() == 0) {
                    return ChatResponse.builder()
                            .aiMessage(AiMessage.from(List.of(ToolExecutionRequest.builder()
                                    .id("call-1")
                                    .name("getWalletSummary")
                                    .arguments("{}")
                                    .build())))
                            .build();
                }
                boolean hasToolResult = request.messages().stream()
                        .anyMatch(ToolExecutionResultMessage.class::isInstance);
                return ChatResponse.builder()
                        .aiMessage(AiMessage.from(hasToolResult
                                ? "你的剩余算力是 88。"
                                : "没有拿到工具结果"))
                        .build();
            }
        };

        AiToolCallingAssistant assistant = AiServices.builder(AiToolCallingAssistant.class)
                .chatModel(model)
                .tools(tools)
                .toolArgumentsErrorHandler(ToolArgumentsErrorHandler.sendExceptionMessageToLlm())
                .toolExecutionErrorHandler(ToolExecutionErrorHandler.failInvocationUnlessVisibleToLlm())
                .build();

        String reply = assistant.chat("我的算力余额是多少？");

        assertThat(reply).contains("88");
        assertThat(calls).hasValue(2);
        verify(logRepository).save(ArgumentMatchers.any(AiToolCallLog.class));
    }
}

