package com.opc.server.dto;

import java.util.List;

/** 统一 AI 助手响应：普通聊天、创作计划或补充信息。 */
public record AiAssistantResponse(
        String kind,
        String sessionNo,
        String reply,
        boolean mock,
        String provider,
        String modelName,
        AiWorkflowResponse workflow,
        List<AiRecentWorkResponse> candidateWorks
) {

    public static AiAssistantResponse chat(AiChatResponse chat,
                                           List<AiRecentWorkResponse> candidateWorks) {
        return new AiAssistantResponse(
                "CHAT", chat.sessionNo(), chat.reply(), chat.mock(),
                chat.provider(), chat.modelName(), null, candidateWorks);
    }

    public static AiAssistantResponse plan(String sessionNo,
                                           AiWorkflowResponse workflow,
                                           List<AiRecentWorkResponse> candidateWorks) {
        return new AiAssistantResponse(
                "PLAN", sessionNo,
                "已生成可执行计划，请确认模型与步骤后开始。",
                false, "", "", workflow, candidateWorks);
    }

    public static AiAssistantResponse clarify(String sessionNo,
                                              String reply,
                                              List<AiRecentWorkResponse> candidateWorks) {
        return new AiAssistantResponse(
                "CLARIFY", sessionNo, reply, false, "", "",
                null, candidateWorks);
    }
}
