package com.shopverse.orderservice.shipment.entity;

import java.util.EnumSet;
import java.util.Set;

public enum ShipmentStatus {
    PENDING(1),
    READY_FOR_PICKUP(2),
    PICKED_UP(3),
    IN_TRANSIT(4),
    OUT_FOR_DELIVERY(5),
    DELIVERED(6),
    DELIVERY_FAILED(100),
    RETURN_INITIATED(101),
    RETURNED(102),
    CANCELLED(103);

    private final int rank;

    ShipmentStatus(int rank) {
        this.rank = rank;
    }

    public int getRank() {
        return rank;
    }

    public boolean isForwardTransit() {
        return rank >= 1 && rank <= 6;
    }

    public boolean isTerminal() {
        return this == DELIVERED || this == RETURNED || this == CANCELLED;
    }

    public boolean canTransitionTo(ShipmentStatus next) {
        if (next == null) {
            return false;
        }
        if (this == next) {
            return true; // Idempotent same-state
        }
        return switch (this) {
            case PENDING -> next == READY_FOR_PICKUP || next == CANCELLED;
            case READY_FOR_PICKUP -> next == PICKED_UP || next == CANCELLED;
            case PICKED_UP -> next == IN_TRANSIT || next == DELIVERY_FAILED || next == CANCELLED;
            case IN_TRANSIT -> next == OUT_FOR_DELIVERY || next == DELIVERY_FAILED;
            case OUT_FOR_DELIVERY -> next == DELIVERED || next == DELIVERY_FAILED;
            case DELIVERY_FAILED -> next == OUT_FOR_DELIVERY || next == RETURN_INITIATED || next == RETURNED;
            case RETURN_INITIATED -> next == RETURNED;
            case DELIVERED -> next == RETURN_INITIATED;
            case RETURNED, CANCELLED -> false;
        };
    }
}
