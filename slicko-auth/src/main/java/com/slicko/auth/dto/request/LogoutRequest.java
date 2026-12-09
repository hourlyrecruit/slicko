package com.slicko.auth.dto.request;

import jakarta.validation.constraints.Size;

public record LogoutRequest(String refreshToken) {}