package com.shopverse.orderservice.shipment.entity;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("ShipmentStatus State Machine & Rank Tests")
class ShipmentStatusTest {

    @Test
    @DisplayName("Forward transit statuses have correct strictly increasing ranks")
    void testForwardTransitRanks() {
        assertTrue(ShipmentStatus.PENDING.getRank() < ShipmentStatus.READY_FOR_PICKUP.getRank());
        assertTrue(ShipmentStatus.READY_FOR_PICKUP.getRank() < ShipmentStatus.PICKED_UP.getRank());
        assertTrue(ShipmentStatus.PICKED_UP.getRank() < ShipmentStatus.IN_TRANSIT.getRank());
        assertTrue(ShipmentStatus.IN_TRANSIT.getRank() < ShipmentStatus.OUT_FOR_DELIVERY.getRank());
        assertTrue(ShipmentStatus.OUT_FOR_DELIVERY.getRank() < ShipmentStatus.DELIVERED.getRank());

        assertTrue(ShipmentStatus.PENDING.isForwardTransit());
        assertTrue(ShipmentStatus.READY_FOR_PICKUP.isForwardTransit());
        assertTrue(ShipmentStatus.PICKED_UP.isForwardTransit());
        assertTrue(ShipmentStatus.IN_TRANSIT.isForwardTransit());
        assertTrue(ShipmentStatus.OUT_FOR_DELIVERY.isForwardTransit());
        assertTrue(ShipmentStatus.DELIVERED.isForwardTransit());
        assertFalse(ShipmentStatus.DELIVERY_FAILED.isForwardTransit());
        assertFalse(ShipmentStatus.CANCELLED.isForwardTransit());
    }

    @Test
    @DisplayName("Terminal state identification")
    void testTerminalStates() {
        assertTrue(ShipmentStatus.DELIVERED.isTerminal());
        assertTrue(ShipmentStatus.RETURNED.isTerminal());
        assertTrue(ShipmentStatus.CANCELLED.isTerminal());

        assertFalse(ShipmentStatus.PENDING.isTerminal());
        assertFalse(ShipmentStatus.READY_FOR_PICKUP.isTerminal());
        assertFalse(ShipmentStatus.PICKED_UP.isTerminal());
        assertFalse(ShipmentStatus.IN_TRANSIT.isTerminal());
        assertFalse(ShipmentStatus.OUT_FOR_DELIVERY.isTerminal());
        assertFalse(ShipmentStatus.DELIVERY_FAILED.isTerminal());
        assertFalse(ShipmentStatus.RETURN_INITIATED.isTerminal());
    }

    @Test
    @DisplayName("Valid forward state transitions succeed")
    void testValidTransitions() {
        assertTrue(ShipmentStatus.PENDING.canTransitionTo(ShipmentStatus.READY_FOR_PICKUP));
        assertTrue(ShipmentStatus.READY_FOR_PICKUP.canTransitionTo(ShipmentStatus.PICKED_UP));
        assertTrue(ShipmentStatus.PICKED_UP.canTransitionTo(ShipmentStatus.IN_TRANSIT));
        assertTrue(ShipmentStatus.IN_TRANSIT.canTransitionTo(ShipmentStatus.OUT_FOR_DELIVERY));
        assertTrue(ShipmentStatus.OUT_FOR_DELIVERY.canTransitionTo(ShipmentStatus.DELIVERED));
    }

    @Test
    @DisplayName("Valid exception and return transitions")
    void testExceptionTransitions() {
        assertTrue(ShipmentStatus.OUT_FOR_DELIVERY.canTransitionTo(ShipmentStatus.DELIVERY_FAILED));
        assertTrue(ShipmentStatus.DELIVERY_FAILED.canTransitionTo(ShipmentStatus.OUT_FOR_DELIVERY)); // Reattempt
        assertTrue(ShipmentStatus.DELIVERY_FAILED.canTransitionTo(ShipmentStatus.RETURN_INITIATED));
        assertTrue(ShipmentStatus.RETURN_INITIATED.canTransitionTo(ShipmentStatus.RETURNED));
        assertTrue(ShipmentStatus.DELIVERED.canTransitionTo(ShipmentStatus.RETURN_INITIATED)); // Post-delivery return
    }

    @Test
    @DisplayName("Invalid regressions and terminal transitions fail")
    void testInvalidTransitions() {
        assertFalse(ShipmentStatus.DELIVERED.canTransitionTo(ShipmentStatus.IN_TRANSIT));
        assertFalse(ShipmentStatus.DELIVERED.canTransitionTo(ShipmentStatus.OUT_FOR_DELIVERY));
        assertFalse(ShipmentStatus.DELIVERED.canTransitionTo(ShipmentStatus.PENDING));
        assertFalse(ShipmentStatus.CANCELLED.canTransitionTo(ShipmentStatus.IN_TRANSIT));
        assertFalse(ShipmentStatus.RETURNED.canTransitionTo(ShipmentStatus.PICKED_UP));
    }
}
