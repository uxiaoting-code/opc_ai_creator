package com.opc.server.controller;

import com.opc.server.agentskill.AgentSkillRuntimeService;
import com.opc.server.common.Result;
import com.opc.server.dto.AgentSkillConfirmRequest;
import com.opc.server.dto.AgentSkillOptionResponse;
import com.opc.server.dto.AgentSkillRunRequest;
import com.opc.server.dto.AgentSkillRunResponse;
import com.opc.server.dto.TaskResponse;
import com.opc.server.security.UserContext;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 用户端新 Agent Skill：选择技能、生成方案、确认后调用 Harness。 */
@RestController
@RequestMapping("/api/ai/skills")
public class AgentSkillController {

    private final AgentSkillRuntimeService runtimeService;

    public AgentSkillController(AgentSkillRuntimeService runtimeService) {
        this.runtimeService = runtimeService;
    }

    @GetMapping
    public Result<List<AgentSkillOptionResponse>> list() {
        return Result.success(runtimeService.listPublished());
    }

    @PostMapping("/{code}/run")
    public Result<AgentSkillRunResponse> run(@PathVariable String code,
                                             @Valid @RequestBody AgentSkillRunRequest request) {
        return Result.success(runtimeService.run(UserContext.require(), code, request));
    }

    @PostMapping("/runs/{runNo}/confirm")
    public Result<TaskResponse> confirm(@PathVariable String runNo,
                                        @Valid @RequestBody AgentSkillConfirmRequest request) {
        return Result.success(runtimeService.confirm(UserContext.require(), runNo, request));
    }
}
