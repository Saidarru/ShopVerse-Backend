package com.shopverse.orderservice.shipment.dto;

import java.util.List;

public record ShipmentHistoryResponse(
        ShipmentResponse shipment,
        List<ShipmentTrackingEventResponse> events
) {}
