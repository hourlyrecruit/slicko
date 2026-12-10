package com.slicko.shipping.mapper;

import com.slicko.shipping.dto.response.ServiceabilityResponse;
import com.slicko.shipping.dto.response.ShipmentResponse;
import com.slicko.shipping.dto.response.ShipmentSummaryResponse;
import com.slicko.shipping.entity.ServiceablePincode;
import com.slicko.shipping.entity.Shipment;
import org.springframework.stereotype.Component;

@Component
public class ShipmentMapper {
    public ShipmentResponse toResponse(Shipment s) {
        return new ShipmentResponse(s.getPublicId(), s.getShipmentNumber(), s.getOrderId(), s.getSellerOrderId(),
                s.getSellerId(), s.getFulfilmentType().name(), s.getStatus().name(), s.getCarrierName(), s.getCarrierCode(),
                s.getTrackingNumber(), s.getTrackingUrl(), s.getEstimatedDeliveryDate(), s.getShippedAt(),
                s.getDeliveredAt(), s.getCreatedAt());
    }

    public ShipmentSummaryResponse toSummary(Shipment s) {
        return new ShipmentSummaryResponse(s.getPublicId(), s.getShipmentNumber(), s.getOrderId(), s.getSellerOrderId(),
                s.getSellerId(), s.getFulfilmentType().name(), s.getStatus().name(), s.getCarrierName(),
                s.getTrackingNumber(), s.getCreatedAt());
    }

    public ServiceabilityResponse toResponse(ServiceablePincode p) {
        return new ServiceabilityResponse(p.getPostalCode(), p.getRegion(), p.getState(), p.isServiceable(),
                p.getExpectedMinDays(), p.getExpectedMaxDays(), p.getUpdatedAt());
    }
}
