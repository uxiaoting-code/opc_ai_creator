package com.opc.server.dto;

import com.opc.server.entity.enums.AcceptanceStatus;
import com.opc.server.entity.enums.MediaType;

import java.time.LocalDateTime;
import java.util.List;

/** AI 助手最近接单摘要。 */
public record AiRecentOrderResponse(
        Long orderId,
        String orderNo,
        String title,
        String brandName,
        String description,
        MediaType mediaType,
        List<String> requirements,
        Long rewardFen,
        LocalDateTime deadlineAt,
        AcceptanceStatus acceptanceStatus
) {

    public static AiRecentOrderResponse from(MarketOrderResponse order,
                                             AcceptanceStatus acceptanceStatus) {
        return new AiRecentOrderResponse(
                order.id(),
                order.orderNo(),
                order.title(),
                order.brandName(),
                order.description(),
                order.mediaType(),
                order.requirements(),
                order.rewardFen(),
                order.deadlineAt(),
                acceptanceStatus
        );
    }
}
