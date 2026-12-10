package com.slicko.notification.dto.response;

public record PageMeta(String correlationId, int page, int size, long totalElements, int totalPages) {}
