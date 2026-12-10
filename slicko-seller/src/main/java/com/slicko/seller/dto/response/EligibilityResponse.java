package com.slicko.seller.dto.response;

import com.slicko.seller.enums.FulfilmentType;
import java.util.List;
import java.util.UUID;

/**
 * Answer to "may this seller sell right now?" (F-SELLER-11).
 * status is "NONE" for a seller that does not exist.
 */
public record EligibilityResponse(UUID sellerId, String status, boolean eligible,
                                  FulfilmentType fulfilmentType, List<String> reasons) {
}
