package com.opc.server.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.JsonNode;

public record AgentSkillAdminRequest(
        @NotBlank String code,
        @NotBlank @Size(max = 100) String name,
        @NotBlank String category,
        @Size(max = 500) String description,
        @Size(max = 20) String icon,
        @NotBlank String instructionsMd,
        JsonNode manifest,
        @Size(max = 500) String changeNote
) {
}
