package com.slicko.auth.service;

import java.util.UUID;

public record RefreshResult(UUID userId, String refreshToken) {}