package com.opc.server.dto;

import java.time.LocalDateTime;
import java.util.List;

public record AiWorkflowResponse(
        String workflowNo,
        String title,
        String status,
        Integer estimatedCredits,
        Long orderId,
        boolean canRun,
        String reason,
        List<AiWorkflowStepResponse> steps,
        Long imageTaskId,
        String imageResultUrl,
        String walletSnapshotJson,
        Long audioTaskId,
        String audioResultUrl,
        Long videoTaskId,
        String videoResultUrl,
        String imageProviderName,
        String imageSkillName,
        String videoProviderName,
        String videoSkillName,
        String audioProviderName,
        String audioSkillName,
        String errorMsg,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
