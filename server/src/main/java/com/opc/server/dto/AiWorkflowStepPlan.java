package com.opc.server.dto;

import java.util.List;

public record AiWorkflowStepPlan(
        String key,
        String type,
        List<String> dependsOn,
        String prompt,
        String negativePrompt,
        Integer durationSeconds,
        String referenceFrom,
        String taskNo,
        String taskFrom,
        String voiceCode,
        String language,
        Double speed,
        String format,
        String providerHint,
        String skillHint,
        Long workId,
        String workType,
        String keyword
) {

    public AiWorkflowStepPlan(String key,
                              String type,
                              List<String> dependsOn,
                              String prompt,
                              String negativePrompt,
                              Integer durationSeconds,
                              String referenceFrom,
                              String taskNo,
                              String taskFrom,
                              String voiceCode,
                              String language,
                              Double speed,
                              String format) {
        this(key, type, dependsOn, prompt, negativePrompt, durationSeconds,
                referenceFrom, taskNo, taskFrom, voiceCode, language, speed, format,
                null, null, null, null, null);
    }
}
