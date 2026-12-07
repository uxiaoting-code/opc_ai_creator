package com.opc.server;

import com.opc.server.ai.langchain.AiBusinessTools;
import com.opc.server.dto.CurrentWorkContextResponse;
import com.opc.server.dto.WalletSummaryResponse;
import com.opc.server.entity.AiTask;
import com.opc.server.entity.AiToolCallLog;
import com.opc.server.entity.enums.TaskStatus;
import com.opc.server.entity.enums.TaskType;
import com.opc.server.repository.AiTaskRepository;
import com.opc.server.repository.AiToolCallLogRepository;
import com.opc.server.repository.AiProviderConfigRepository;
import com.opc.server.repository.SkillRepository;
import com.opc.server.service.OrderService;
import com.opc.server.service.WalletService;
import com.opc.server.service.WorkService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AiBusinessToolsTest {

    @Test
    void toolsReturnCurrentUserBusinessDataAndWriteAuditLogs() {
        OrderService orderService = mock(OrderService.class);
        WalletService walletService = mock(WalletService.class);
        AiTaskRepository taskRepository = mock(AiTaskRepository.class);
        AiToolCallLogRepository logRepository = mock(AiToolCallLogRepository.class);

        when(orderService.getCurrentWork(1L)).thenReturn(new CurrentWorkContextResponse(
                false, null, null, null, "NONE", false, false, true, null));
        when(walletService.summary(1L)).thenReturn(new WalletSummaryResponse(
                1000L, 0L, 2000L, 500L, 88));
        AiTask task = AiTask.builder()
                .taskNo("task_ai_tool_001")
                .userId(1L)
                .type(TaskType.TEXT_TO_IMAGE)
                .prompt("香水主图")
                .status(TaskStatus.QUEUED)
                .progress(0)
                .retryCount(0)
                .maxRetry(3)
                .deleted(false)
                .queueAt(LocalDateTime.now())
                .build();
        when(taskRepository.findByTaskNoAndUserIdAndDeletedFalse("task_ai_tool_001", 1L))
                .thenReturn(Optional.of(task));
        when(logRepository.save(ArgumentMatchers.any())).thenAnswer(invocation -> invocation.getArgument(0));

        AiBusinessTools tools = new AiBusinessTools(
                1L, 10L, orderService, walletService, mock(WorkService.class),
                mock(AiProviderConfigRepository.class), mock(SkillRepository.class),
                taskRepository, logRepository, new ObjectMapper());

        assertThat(tools.getCurrentWorkContext()).contains("canAcceptNew");
        assertThat(tools.getTaskStatus("task_ai_tool_001")).contains("task_ai_tool_001");
        assertThat(tools.getWalletSummary()).contains("88");

        verify(logRepository, times(3)).save(ArgumentMatchers.any(AiToolCallLog.class));
    }
}
