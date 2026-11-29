package com.shopverse.orderservice.service;

import com.shopverse.orderservice.dto.CreateOrderRequest;
import com.shopverse.orderservice.dto.OrderResponse;
import com.shopverse.orderservice.dto.PagedResponse;
import org.springframework.data.domain.Pageable;

public interface OrderService {

    OrderResponse createOrder(Long userId, String customerEmail, String idempotencyKey, CreateOrderRequest request);

    OrderResponse getOrderById(Long id, Long currentUserId, boolean isAdmin);

    OrderResponse getOrderByOrderNumber(String orderNumber, Long currentUserId, boolean isAdmin);

    com.shopverse.orderservice.dto.InternalOrderDetailsDto getInternalOrderDetails(String orderNumber);

    java.util.List<com.shopverse.orderservice.dto.InternalOrderSummaryDto> getRecentOrdersForCustomer(Long userId, int limit);

    PagedResponse<OrderResponse> getOrders(Long currentUserId, boolean isAdmin, Pageable pageable);

    OrderResponse cancelOrder(Long id, Long currentUserId, boolean isAdmin, String reason);

    void handlePaymentCallback(String orderNumber, com.shopverse.orderservice.dto.PaymentCallbackRequest request);

    java.util.List<com.shopverse.orderservice.entity.OrderRefundOutbox> getFailedRefundsForAdmin();
}

