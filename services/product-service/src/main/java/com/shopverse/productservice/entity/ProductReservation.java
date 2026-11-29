package com.shopverse.productservice.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Entity representing an inventory reservation for an order line item.
 */
@Entity
@Table(name = "product_reservations")
public class ProductReservation extends BaseEntity {

    @Column(name = "reservation_id", nullable = false, unique = true, length = 64, updatable = false)
    private String reservationId;

    @Column(name = "order_number", nullable = false, length = 64, updatable = false)
    private String orderNumber;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "product_id", nullable = false, updatable = false)
    private Product product;

    @Column(name = "product_id", insertable = false, updatable = false)
    private Long productId;

    @Column(name = "quantity", nullable = false, updatable = false)
    private Integer quantity;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private ReservationStatus status;

    @Column(name = "unit_price", nullable = false, precision = 12, scale = 2, updatable = false)
    private BigDecimal unitPrice;

    @Column(name = "product_name", nullable = false, length = 150, updatable = false)
    private String productName;

    @Column(name = "sku", nullable = false, length = 100, updatable = false)
    private String sku;

    @Column(name = "expires_at", nullable = false, columnDefinition = "DATETIME")
    private LocalDateTime expiresAt;

    @Column(name = "confirmed_at", columnDefinition = "DATETIME")
    private LocalDateTime confirmedAt;

    @Column(name = "released_at", columnDefinition = "DATETIME")
    private LocalDateTime releasedAt;

    @Column(name = "release_reason", length = 255)
    private String releaseReason;

    protected ProductReservation() {
        super();
    }

    public static ProductReservation create(
            String reservationId,
            String orderNumber,
            Product product,
            Integer quantity,
            BigDecimal unitPrice,
            String productName,
            String sku,
            LocalDateTime expiresAt) {
        ProductReservation res = new ProductReservation();
        res.reservationId = reservationId;
        res.orderNumber = orderNumber;
        res.product = product;
        res.quantity = quantity;
        res.status = ReservationStatus.RESERVED;
        res.unitPrice = unitPrice;
        res.productName = productName;
        res.sku = sku;
        res.expiresAt = expiresAt;
        return res;
    }

    public void confirm() {
        this.status = ReservationStatus.CONFIRMED;
        this.confirmedAt = LocalDateTime.now();
    }

    public void release(String reason) {
        this.status = ReservationStatus.RELEASED;
        this.releasedAt = LocalDateTime.now();
        this.releaseReason = reason;
    }

    public String getReservationId() {
        return reservationId;
    }

    public String getOrderNumber() {
        return orderNumber;
    }

    public Product getProduct() {
        return product;
    }

    public Long resolveProductId() {
        if (productId != null) {
            return productId;
        }
        return product != null ? product.getId() : null;
    }

    public Integer getQuantity() {
        return quantity;
    }

    public ReservationStatus getStatus() {
        return status;
    }

    public BigDecimal getUnitPrice() {
        return unitPrice;
    }

    public String getProductName() {
        return productName;
    }

    public String getSku() {
        return sku;
    }

    public LocalDateTime getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(LocalDateTime expiresAt) {
        this.expiresAt = expiresAt;
    }

    public LocalDateTime getConfirmedAt() {
        return confirmedAt;
    }

    public LocalDateTime getReleasedAt() {
        return releasedAt;
    }

    public String getReleaseReason() {
        return releaseReason;
    }
}

