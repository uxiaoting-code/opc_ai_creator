package com.opc.server.dto;

import tools.jackson.databind.JsonNode;

public record AgentSkillRunResponse(
        String runNo,
        String skillCode,
        String skillName,
        Integer skillVersion,
        String status,
        boolean mock,
        String provider,
        String modelName,
        String reply,
        JsonNode plan,
        long toolCallCount,
        long elapsedMs
) {
}
