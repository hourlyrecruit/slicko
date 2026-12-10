package com.slicko.notification.controller;

import com.slicko.common.error.ApiResponse;
import com.slicko.notification.dto.response.NotificationResponse;
import com.slicko.notification.dto.response.PagedResponse;
import com.slicko.notification.enums.NotificationStatus;
import com.slicko.notification.service.NotificationQueryService;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

/** Endpoints 1-2: own notification history. Owner only (ADMIN may read one by id). */
@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationController {
    private final NotificationQueryService queries;

    public NotificationController(NotificationQueryService queries) { this.queries = queries; }

    /** 1. GET /notifications?page=0&size=20&type=ORDER_CONFIRMED */
    @GetMapping
    public PagedResponse<NotificationResponse> myHistory(Authentication auth,
            @RequestParam(required = false) String type, @RequestParam(required = false) NotificationStatus status,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return queries.myHistory(UUID.fromString(auth.getName()), type, status, page, size);
    }

    /** 2. GET /notifications/{notificationId} - owner or ADMIN. */
    @GetMapping("/{notificationId}")
    public ApiResponse<NotificationResponse> get(Authentication auth, @PathVariable UUID notificationId) {
        boolean admin = auth.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN") || a.getAuthority().equals("ROLE_SUPER_ADMIN"));
        return ApiResponse.of(queries.get(UUID.fromString(auth.getName()), admin, notificationId));
    }
}
