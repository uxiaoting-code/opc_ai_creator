package com.opc.server.dto;

import com.opc.server.entity.Skill;

/** AI 助手可选择的创作线路。 */
public record AiSkillOptionResponse(
        Long id,
        String code,
        String name,
        String type,
        String scene,
        String description,
        String provider,
        String modelName
) {

    public static AiSkillOptionResponse from(Skill skill) {
        return new AiSkillOptionResponse(
                skill.getId(),
                skill.getCode(),
                skill.getName(),
                skill.getType() == null ? null : skill.getType().name(),
                skill.getScene(),
                skill.getDescription(),
                skill.getProvider(),
                skill.getModelName()
        );
    }
}
