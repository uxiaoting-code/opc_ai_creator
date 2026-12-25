package com.opc.server.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record AdminStyleRequest(
        @NotBlank @Size(max = 50) String code,
        @NotBlank @Size(max = 50) String name,
        @NotBlank String type,
        @Size(max = 255) String coverUrl,
        @Size(max = 500) String description,
        @Size(max = 100) String scene,
        @Size(max = 50) String provider,
        @Size(max = 100) String modelName,
        @Size(max = 50) String sampler,
        @NotNull Integer steps,
        @NotNull BigDecimal cfgScale,
        @NotNull Integer width,
        @NotNull Integer height,
        @Size(max = 500) String promptPrefix,
        @Size(max = 500) String promptSuffix,
        @Size(max = 500) String negativePrompt,
        String paramsJson,
        Integer sortOrder
) {
}
