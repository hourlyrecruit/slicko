package com.slicko.user.mapper;

import com.slicko.user.dto.response.AddressResponse;
import com.slicko.user.entity.CustomerAddress;

public final class AddressMapper {
    private AddressMapper() {}
    public static AddressResponse toResponse(CustomerAddress a) {
        return new AddressResponse(a.getPublicId(), a.getLabel(), a.getRecipientName(), a.getPhone(),
                a.getLine1(), a.getLine2(), a.getLandmark(), a.getCity(), a.getState(), a.getPostalCode(),
                a.getCountryCode(), a.getAddressType(), a.isDefault(), a.getCreatedAt());
    }
}