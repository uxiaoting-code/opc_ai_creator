package com.opc.server.ai.langchain;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import tools.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * LangChain4j 的本地聊天模型。
 *
 * <p>它只用于开发、自动测试和没有真实模型密钥时的演示，
 * 必须在响应中通过 {@code mock=true} 明确标识，不能伪装成真实模型。
 */
public class MockChatModel implements ChatModel {

    public static final String PROMPT_OPTIMIZE_MARKER = "[PROMPT_OPTIMIZE]";

    private final ObjectMapper objectMapper;

    public MockChatModel(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public ChatResponse doChat(ChatRequest request) {
        String input = lastUserText(request);
        String output;
        if (input.contains(PROMPT_OPTIMIZE_MARKER)) {
            output = optimizeResponse(input);
        } else {
            output = "（LangChain4j Mock）已收到你的消息：" + input
                    + "。当前未配置真实 Chat 模型，此回复仅用于验证会话与接口链路。";
        }
        return ChatResponse.builder()
                .aiMessage(AiMessage.from(output))
                .modelName("local-mock")
                .build();
    }

    private String optimizeResponse(String input) {
        String userPrompt = afterMarker(input);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("prompt", userPrompt + "，主体清晰，柔和棚拍光，干净背景，商业级构图");
        result.put("negativePrompt", "低清晰度，模糊，文字错误，水印，畸形，过曝");
        result.put("style", "清爽商业摄影");
        result.put("width", 1024);
        result.put("height", 1024);
        result.put("reason", "LangChain4j Mock 根据输入生成的本地演示结果");
        try {
            return objectMapper.writeValueAsString(result);
        } catch (Exception e) {
            return "{\"prompt\":\"本地模拟提示词\",\"negativePrompt\":\"\",\"style\":\"\",\"width\":1024,\"height\":1024,\"reason\":\"mock\"}";
        }
    }

    private String lastUserText(ChatRequest request) {
        for (int i = request.messages().size() - 1; i >= 0; i--) {
            ChatMessage message = request.messages().get(i);
            if (message instanceof UserMessage userMessage) {
                return userMessage.singleText();
            }
        }
        return "";
    }

    private String afterMarker(String input) {
        int marker = input.indexOf(PROMPT_OPTIMIZE_MARKER);
        String rest = marker < 0 ? input : input.substring(marker + PROMPT_OPTIMIZE_MARKER.length());
        String[] lines = rest.trim().split("\\R");
        for (String line : lines) {
            if (line.startsWith("用户需求：")) {
                return line.substring("用户需求：".length()).trim();
            }
        }
        return rest.trim();
    }
}