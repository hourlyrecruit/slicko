package com.slicko.user.dto.response;

import java.util.List;

public record CustomerDetailResponse(ProfileResponse profile, List<AddressResponse> addresses) {}