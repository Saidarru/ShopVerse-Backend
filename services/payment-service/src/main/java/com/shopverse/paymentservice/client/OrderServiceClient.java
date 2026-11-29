package com.shopverse.paymentservice.client;

import com.shopverse.paymentservice.client.dto.InternalOrderDto;

public interface OrderServiceClient {
    InternalOrderDto getOrderDetails(String orderNumber);
    InternalOrderDto getOrderDetails(String orderNumber, String customerJwt);
}
