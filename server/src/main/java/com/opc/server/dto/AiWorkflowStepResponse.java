package com.opc.server.dto;

import java.util.List;

public record AiWorkflowStepResponse(
        Integer stepNo,
        String key,
        String type,
        String typeLabel,
        String status,
        List<String> dependsOn,
        String prompt,
        String negativePrompt,
        Integer durationSeconds,
        Long relatedTaskId,
        String outputJson,
        String errorMsg
) {
}