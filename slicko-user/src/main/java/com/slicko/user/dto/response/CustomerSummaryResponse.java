package com.slicko.user.dto.response;

import java.util.UUID;

public record CustomerSummaryResponse(
        UUID customerId,
        String firstName,
        String lastName,
        String email,
        String phoneMasked,
        String status
) {}