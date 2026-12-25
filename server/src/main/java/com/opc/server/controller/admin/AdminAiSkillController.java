package com.opc.server.controller.admin;

import com.opc.server.agentskill.AgentSkillAdminService;
import com.opc.server.common.Result;
import com.opc.server.dto.AgentSkillAdminRequest;
import com.opc.server.dto.AgentSkillAdminResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/admin/ai-skills")
public class AdminAiSkillController {

    private final AgentSkillAdminService service;

    public AdminAiSkillController(AgentSkillAdminService service) {
        this.service = service;
    }

    @GetMapping
    public Result<List<AgentSkillAdminResponse>> list() {
        return Result.success(service.list());
    }

    @PostMapping
    public Result<AgentSkillAdminResponse> create(
            @Valid @RequestBody AgentSkillAdminRequest request) {
        return Result.success(service.create(request));
    }

    @PutMapping("/{id}")
    public Result<AgentSkillAdminResponse> update(
            @PathVariable Long id,
            @Valid @RequestBody AgentSkillAdminRequest request) {
        return Result.success(service.update(id, request));
    }

    @PostMapping("/{id}/publish")
    public Result<AgentSkillAdminResponse> publish(@PathVariable Long id) {
        return Result.success(service.publish(id));
    }

    @PostMapping("/{id}/offline")
    public Result<AgentSkillAdminResponse> offline(@PathVariable Long id) {
        return Result.success(service.offline(id));
    }
}
