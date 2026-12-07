package com.opc.server.dto;

import com.opc.server.entity.AiProviderConfig;

/** AI 助手可选择的已上架模型。 */
public record AiModelOptionResponse(
        Long id,
        String name,
        String vendor,
        String type,
        String modelName,
        String providerImpl,
        boolean real
) {

    public static AiModelOptionResponse from(AiProviderConfig config) {
        return new AiModelOptionResponse(
                config.getId(),
                config.getName(),
                config.getVendor(),
                config.getType(),
                config.getModelName(),
                config.getProviderImpl(),
                config.getProviderImpl() != null
                        && !"mock".equalsIgnoreCase(config.getProviderImpl())
        );
    }
}
