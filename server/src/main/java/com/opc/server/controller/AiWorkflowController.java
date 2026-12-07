package com.opc.server.controller;

import com.opc.server.common.Result;
import com.opc.server.dto.AiWorkflowPlanRequest;
import com.opc.server.dto.AiWorkflowResponse;
import com.opc.server.security.UserContext;
import com.opc.server.service.AiCreationWorkflowService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** AI 固定多步骤创作工作流接口。 */
@RestController
@RequestMapping("/api/ai/workflows")
public class AiWorkflowController {

    private final AiCreationWorkflowService workflowService;

    public AiWorkflowController(AiCreationWorkflowService workflowService) {
        this.workflowService = workflowService;
    }

    @PostMapping("/plan")
    public Result<AiWorkflowResponse> plan(@Valid @RequestBody AiWorkflowPlanRequest request) {
        return Result.success(workflowService.createPlan(UserContext.require(), request));
    }

    @PostMapping("/{workflowNo}/confirm")
    public Result<AiWorkflowResponse> confirm(@PathVariable String workflowNo) {
        return Result.success(workflowService.confirm(UserContext.require(), workflowNo));
    }

    @PostMapping("/{workflowNo}/cancel")
    public Result<AiWorkflowResponse> cancel(@PathVariable String workflowNo) {
        return Result.success(workflowService.cancel(UserContext.require(), workflowNo));
    }

    @GetMapping("/{workflowNo}")
    public Result<AiWorkflowResponse> get(@PathVariable String workflowNo) {
        return Result.success(workflowService.get(UserContext.require(), workflowNo));
    }
}