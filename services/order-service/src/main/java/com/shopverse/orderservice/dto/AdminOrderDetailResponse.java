package com.shopverse.orderservice.dto;

import com.shopverse.orderservice.shipment.dto.ShipmentResponse;

import java.util.List;

public record AdminOrderDetailResponse(
        OrderResponse order,
        AdminSagaSummaryDto saga,
        ShipmentResponse shipment,
        List<AdminRefundOutboxDto> refundOutbox
) {
}
