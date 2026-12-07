package com.opc.server.controller;

import com.opc.server.common.Result;
import com.opc.server.dto.AiAssistantOptionsResponse;
import com.opc.server.dto.AiAssistantResponse;
import com.opc.server.dto.AiWorkflowPlanRequest;
import com.opc.server.security.UserContext;
import com.opc.server.service.AiAssistantService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** AI 助手统一交互接口。 */
@RestController
@RequestMapping("/api/ai")
public class AiAssistantController {

    private final AiAssistantService assistantService;

    public AiAssistantController(AiAssistantService assistantService) {
        this.assistantService = assistantService;
    }

    @GetMapping("/options")
    public Result<AiAssistantOptionsResponse> options() {
        return Result.success(assistantService.options(UserContext.require()));
    }

    @PostMapping("/assistant")
    public Result<AiAssistantResponse> assistant(
            @Valid @RequestBody AiWorkflowPlanRequest request) {
        return Result.success(assistantService.respond(UserContext.require(), request));
    }
}
