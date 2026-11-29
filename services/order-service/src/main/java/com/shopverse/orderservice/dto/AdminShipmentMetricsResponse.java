package com.shopverse.orderservice.dto;

import java.util.Map;

public record AdminShipmentMetricsResponse(
        long totalShipments,
        long createdShipments,
        long inTransitShipments,
        long outForDeliveryShipments,
        long deliveredShipments,
        long failedDeliveryShipments,
        long cancelledShipments,
        Map<String, Long> countByCarrier
) {
}
