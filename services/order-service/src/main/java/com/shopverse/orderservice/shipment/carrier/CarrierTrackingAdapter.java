package com.shopverse.orderservice.shipment.carrier;

public interface CarrierTrackingAdapter {

    String generateTrackingNumber(String carrier);

    boolean supports(String carrier);
}
