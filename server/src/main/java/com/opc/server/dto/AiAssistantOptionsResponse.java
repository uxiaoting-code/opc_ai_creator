package com.opc.server.dto;

import java.util.List;

/** AI 助手聊天窗口需要的模型、线路和最近内容。 */
public record AiAssistantOptionsResponse(
        CurrentWorkContextResponse currentWork,
        List<AiModelOptionResponse> chatModels,
        List<AiModelOptionResponse> imageModels,
        List<AiModelOptionResponse> videoModels,
        List<AiModelOptionResponse> audioModels,
        List<AiSkillOptionResponse> imageSkills,
        List<AiSkillOptionResponse> videoSkills,
        List<AiSkillOptionResponse> audioSkills,
        List<AiRecentWorkResponse> recentWorks,
        List<AiRecentOrderResponse> recentOrders,
        List<MarketOrderResponse> availableOrders
) {
}
