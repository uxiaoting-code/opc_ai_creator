package com.opc.server.dto;

/** AI 提示词优化响应。 */
public record AiPromptOptimizeResponse(
        String sessionNo,
        String prompt,
        String negativePrompt,
        String style,
        Integer width,
        Integer height,
        String reason,
        String provider,
        String modelName,
        boolean mock
) {
}