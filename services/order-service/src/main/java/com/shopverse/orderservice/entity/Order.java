package com.shopverse.orderservice.entity;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "orders")
public class Order extends BaseEntity {

    @Column(name = "order_number", nullable = false, unique = true, length = 36, updatable = false)
    private String orderNumber;

    @Column(name = "idempotency_key", nullable = false, length = 64, updatable = false)
    private String idempotencyKey;

    @Column(name = "request_fingerprint", nullable = false, length = 64, updatable = false)
    private String requestFingerprint;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Column(name = "customer_email", nullable = false, length = 150, updatable = false)
    private String customerEmail;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private OrderStatus status;

    @Column(name = "total_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal totalAmount;

    @Column(name = "currency", nullable = false, length = 3)
    private String currency;

    @Column(name = "shipping_address", nullable = false, length = 500)
    private String shippingAddress;

    @Column(name = "billing_address", nullable = false, length = 500)
    private String billingAddress;

    @Column(name = "shipping_address_id")
    private Long shippingAddressId;

    @Column(name = "billing_address_id")
    private Long billingAddressId;

    @Column(name = "shipping_address_snapshot", columnDefinition = "NVARCHAR(MAX)")
    private String shippingAddressSnapshot;

    @Column(name = "billing_address_snapshot", columnDefinition = "NVARCHAR(MAX)")
    private String billingAddressSnapshot;

    @Column(name = "modified_by", nullable = false, length = 100)
    private String modifiedBy;

    @Column(name = "payment_deadline")
    private LocalDateTime paymentDeadline;

    @Column(name = "gateway_order_id", length = 64)
    private String gatewayOrderId;

    @Column(name = "payment_id", length = 64)
    private String paymentId;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<OrderItem> items = new ArrayList<>();

    protected Order() {
        super();
    }

    public static Order create(
            String orderNumber,
            String idempotencyKey,
            String requestFingerprint,
            Long userId,
            String customerEmail,
            BigDecimal totalAmount,
            String currency,
            String shippingAddress,
            String billingAddress,
            OrderStatus initialStatus,
            String modifiedBy) {
        return create(
                orderNumber,
                idempotencyKey,
                requestFingerprint,
                userId,
                customerEmail,
                totalAmount,
                currency,
                shippingAddress,
                billingAddress,
                null,
                null,
                null,
                null,
                initialStatus,
                modifiedBy
        );
    }

    public static Order create(
            String orderNumber,
            String idempotencyKey,
            String requestFingerprint,
            Long userId,
            String customerEmail,
            BigDecimal totalAmount,
            String currency,
            String shippingAddress,
            String billingAddress,
            Long shippingAddressId,
            Long billingAddressId,
            String shippingAddressSnapshot,
            String billingAddressSnapshot,
            OrderStatus initialStatus,
            String modifiedBy) {
        Order order = new Order();
        order.orderNumber = orderNumber;
        order.idempotencyKey = idempotencyKey;
        order.requestFingerprint = requestFingerprint;
        order.userId = userId;
        order.customerEmail = customerEmail;
        order.totalAmount = totalAmount;
        order.currency = currency != null ? currency : "USD";
        order.shippingAddress = shippingAddress;
        order.billingAddress = billingAddress != null ? billingAddress : shippingAddress;
        order.shippingAddressId = shippingAddressId;
        order.billingAddressId = billingAddressId;
        order.shippingAddressSnapshot = shippingAddressSnapshot;
        order.billingAddressSnapshot = billingAddressSnapshot;
        order.status = initialStatus != null ? initialStatus : OrderStatus.PENDING_PAYMENT;
        order.modifiedBy = modifiedBy != null ? modifiedBy : "SYSTEM";
        return order;
    }

    public void addItem(OrderItem item) {
        items.add(item);
        item.setOrder(this);
    }

    public void setStatus(OrderStatus status, String actor) {
        this.status = status;
        this.modifiedBy = actor != null ? actor : "SYSTEM";
    }

    public void setPaymentDeadline(LocalDateTime paymentDeadline) {
        this.paymentDeadline = paymentDeadline;
    }

    public void setGatewayOrderId(String gatewayOrderId) {
        this.gatewayOrderId = gatewayOrderId;
    }

    public String getOrderNumber() {
        return orderNumber;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public String getRequestFingerprint() {
        return requestFingerprint;
    }

    public Long getUserId() {
        return userId;
    }

    public String getCustomerEmail() {
        return customerEmail;
    }

    public OrderStatus getStatus() {
        return status;
    }

    public BigDecimal getTotalAmount() {
        return totalAmount;
    }

    public String getCurrency() {
        return currency;
    }

    public String getShippingAddress() {
        return shippingAddress;
    }

    public String getBillingAddress() {
        return billingAddress;
    }

    public Long getShippingAddressId() {
        return shippingAddressId;
    }

    public Long getBillingAddressId() {
        return billingAddressId;
    }

    public String getShippingAddressSnapshot() {
        return shippingAddressSnapshot;
    }

    public String getBillingAddressSnapshot() {
        return billingAddressSnapshot;
    }

    public String getModifiedBy() {
        return modifiedBy;
    }

    public LocalDateTime getPaymentDeadline() {
        return paymentDeadline;
    }

    public String getGatewayOrderId() {
        return gatewayOrderId;
    }

    public String getPaymentId() {
        return paymentId;
    }

    public void setPaymentId(String paymentId) {
        this.paymentId = paymentId;
    }

    public List<OrderItem> getItems() {
        return items;
    }
}
