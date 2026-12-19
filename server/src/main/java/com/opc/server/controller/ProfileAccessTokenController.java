package com.opc.server.controller;

import com.opc.server.common.Result;
import com.opc.server.dto.AccessTokenCreateRequest;
import com.opc.server.dto.AccessTokenCreatedResponse;
import com.opc.server.dto.AccessTokenResponse;
import com.opc.server.security.UserContext;
import com.opc.server.service.AccessTokenService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** 用户为外部 MCP Client 管理个人只读访问令牌。 */
@RestController
@RequestMapping("/api/profile/access-tokens")
public class ProfileAccessTokenController {

    private final AccessTokenService service;

    public ProfileAccessTokenController(AccessTokenService service) {
        this.service = service;
    }

    @GetMapping
    public Result<List<AccessTokenResponse>> list() {
        return Result.success(service.list(UserContext.require()));
    }

    @PostMapping
    public Result<AccessTokenCreatedResponse> create(
            @Valid @RequestBody AccessTokenCreateRequest request) {
        return Result.success(service.create(UserContext.require(), request));
    }

    @DeleteMapping("/{id}")
    public Result<Void> revoke(@PathVariable Long id) {
        service.revoke(UserContext.require(), id);
        return Result.success();
    }
}
