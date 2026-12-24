package com.opc.server.dto;

public record AgentSkillOptionResponse(
        Long id,
        String code,
        String name,
        String category,
        String description,
        String icon,
        Integer version,
        String status
) {
}
