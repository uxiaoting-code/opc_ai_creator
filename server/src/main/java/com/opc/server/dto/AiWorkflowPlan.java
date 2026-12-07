package com.opc.server.dto;

import java.util.List;

public record AiWorkflowPlan(
        String title,
        List<AiWorkflowStepPlan> steps
) {
}