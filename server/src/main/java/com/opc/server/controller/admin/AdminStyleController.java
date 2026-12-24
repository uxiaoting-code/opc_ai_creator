package com.opc.server.controller.admin;

import com.opc.server.common.Result;
import com.opc.server.dto.AdminStyleRequest;
import com.opc.server.dto.AdminStyleResponse;
import com.opc.server.service.AdminStyleService;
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
@RequestMapping("/api/admin/styles")
public class AdminStyleController {
    private final AdminStyleService service;
    public AdminStyleController(AdminStyleService service) { this.service = service; }

    @GetMapping
    public Result<List<AdminStyleResponse>> list() { return Result.success(service.list()); }

    @PostMapping
    public Result<AdminStyleResponse> create(@Valid @RequestBody AdminStyleRequest request) {
        return Result.success(service.create(request));
    }

    @PutMapping("/{id}")
    public Result<AdminStyleResponse> update(@PathVariable Long id,
                                             @Valid @RequestBody AdminStyleRequest request) {
        return Result.success(service.update(id, request));
    }

    @PostMapping("/{id}/publish")
    public Result<AdminStyleResponse> publish(@PathVariable Long id) {
        return Result.success(service.publish(id));
    }

    @PostMapping("/{id}/offline")
    public Result<AdminStyleResponse> offline(@PathVariable Long id) {
        return Result.success(service.offline(id));
    }

    @PostMapping("/{id}/clone")
    public Result<AdminStyleResponse> cloneStyle(@PathVariable Long id) {
        return Result.success(service.cloneStyle(id));
    }
}
