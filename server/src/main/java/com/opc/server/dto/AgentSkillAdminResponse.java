package com.opc.server.dto;

import java.time.LocalDateTime;

public record AgentSkillAdminResponse(
        Long id,
        String code,
        String name,
        String category,
        String description,
        String icon,
        String status,
        Integer version,
        Integer publishedVersion,
        String instructionsMd,
        String manifestJson,
        String changeNote,
        LocalDateTime updatedAt
) {
}
