package com.slicko.notification.dto.response;

public record PreferenceResponse(boolean emailTransactional, boolean emailMarketing, boolean orderUpdates, boolean productUpdates) {}
