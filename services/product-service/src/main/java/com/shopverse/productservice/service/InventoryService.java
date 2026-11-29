package com.shopverse.productservice.service;

import com.shopverse.productservice.dto.ReservationReleaseRequest;
import com.shopverse.productservice.dto.ReservationRequest;
import com.shopverse.productservice.dto.ReservationResponse;

public interface InventoryService {

    ReservationResponse reserve(ReservationRequest request);

    ReservationResponse confirm(String reservationId);

    ReservationResponse release(String reservationId, ReservationReleaseRequest request);

    ReservationResponse getReservation(String reservationId);

    int releaseExpiredReservations();
}

