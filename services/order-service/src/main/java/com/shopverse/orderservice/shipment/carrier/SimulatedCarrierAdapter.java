package com.shopverse.orderservice.shipment.carrier;

import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class SimulatedCarrierAdapter implements CarrierTrackingAdapter {

    @Override
    public String generateTrackingNumber(String carrier) {
        String prefix = switch (carrier != null ? carrier.toUpperCase() : "STANDARD") {
            case "FEDEX" -> "TRK-FDX";
            case "BLUEDART" -> "TRK-BLU";
            case "DELHIVERY" -> "TRK-DLV";
            case "UPS" -> "TRK-UPS";
            default -> "TRK-STD";
        };
        String randomSuffix = UUID.randomUUID().toString().replace("-", "").substring(0, 10).toUpperCase();
        return prefix + "-" + randomSuffix;
    }

    @Override
    public boolean supports(String carrier) {
        return true; // Supports simulated carrier handling
    }
}
