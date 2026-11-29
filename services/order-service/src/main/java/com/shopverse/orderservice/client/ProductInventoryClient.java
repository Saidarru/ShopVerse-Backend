package com.shopverse.orderservice.client;

import com.shopverse.orderservice.client.dto.ReservationRequest;
import com.shopverse.orderservice.client.dto.ReservationResponse;

import java.util.Optional;

public interface ProductInventoryClient {

    ReservationResponse reserve(ReservationRequest request);

    ReservationResponse confirm(String reservationId);

    ReservationResponse release(String reservationId, String reason);

    Optional<ReservationResponse> getReservation(String reservationId);
}

