package com.opc.server.dto;

import com.opc.server.entity.Skill;
import java.math.BigDecimal;
import java.time.LocalDateTime;

public record AdminStyleResponse(
        Long id, String code, String name, String type, String typeLabel,
        String coverUrl, String description, String scene, String provider,
        String modelName, String sampler, Integer steps, BigDecimal cfgScale,
        Integer width, Integer height, String promptPrefix, String promptSuffix,
        String negativePrompt, String paramsJson, Integer usageCount,
        Integer favoriteCount, Integer sortOrder, Integer status,
        LocalDateTime updatedAt
) {
    public static AdminStyleResponse from(Skill skill) {
        return new AdminStyleResponse(
                skill.getId(), skill.getCode(), skill.getName(),
                skill.getType() == null ? null : skill.getType().name(),
                skill.getType() == null ? null : skill.getType().getLabel(),
                skill.getCoverUrl(), skill.getDescription(), skill.getScene(),
                skill.getProvider(), skill.getModelName(), skill.getSampler(),
                skill.getSteps(), skill.getCfgScale(), skill.getWidth(), skill.getHeight(),
                skill.getPromptPrefix(), skill.getPromptSuffix(), skill.getNegativePrompt(),
                skill.getParamsJson(), skill.getUsageCount(), skill.getFavoriteCount(),
                skill.getSortOrder(), skill.getStatus(), skill.getUpdatedAt());
    }
}
