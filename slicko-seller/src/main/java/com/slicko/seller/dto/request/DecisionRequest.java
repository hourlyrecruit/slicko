package com.slicko.seller.dto.request;

import jakarta.validation.constraints.Size;

/** Optional reviewer note for an approval or rejection. */
public record DecisionRequest(@Size(max = 500) String note) {
}
