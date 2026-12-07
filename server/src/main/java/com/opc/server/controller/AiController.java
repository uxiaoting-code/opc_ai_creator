package com.opc.server.controller;

import com.opc.server.common.Result;
import com.opc.server.dto.AiChatHistoryResponse;
import com.opc.server.dto.AiChatRequest;
import com.opc.server.dto.AiChatResponse;
import com.opc.server.dto.AiPromptOptimizeRequest;
import com.opc.server.dto.AiPromptOptimizeResponse;
import com.opc.server.security.UserContext;
import com.opc.server.service.AiConversationService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** LangChain4j 用户端 AI 编排接口。 */
@RestController
@RequestMapping("/api/ai")
public class AiController {

    private final AiConversationService conversationService;

    public AiController(AiConversationService conversationService) {
        this.conversationService = conversationService;
    }

    @PostMapping("/chat")
    public Result<AiChatResponse> chat(@Valid @RequestBody AiChatRequest request) {
        return Result.success(conversationService.chat(UserContext.require(), request));
    }

    @PostMapping("/prompt/optimize")
    public Result<AiPromptOptimizeResponse> optimizePrompt(
            @Valid @RequestBody AiPromptOptimizeRequest request) {
        return Result.success(conversationService.optimizePrompt(UserContext.require(), request));
    }

    @GetMapping("/chat/{sessionNo}")
    public Result<AiChatHistoryResponse> history(
            @PathVariable String sessionNo,
            @RequestParam(defaultValue = "20") int limit) {
        return Result.success(conversationService.history(
                UserContext.require(), sessionNo, limit));
    }
}