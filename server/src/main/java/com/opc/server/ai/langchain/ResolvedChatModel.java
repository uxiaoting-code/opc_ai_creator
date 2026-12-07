package com.opc.server.ai.langchain;

import dev.langchain4j.model.chat.ChatModel;

/** 当前请求实际使用的聊天模型及可观测元数据。 */
public record ResolvedChatModel(
        ChatModel model,
        String provider,
        String modelName,
        boolean mock
) {
}