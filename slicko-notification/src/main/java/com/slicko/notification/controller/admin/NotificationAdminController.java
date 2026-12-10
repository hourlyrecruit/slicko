package com.slicko.notification.controller.admin;

import com.slicko.common.error.ApiResponse;
import com.slicko.notification.dto.request.ResendRequest;
import com.slicko.notification.dto.request.TemplateRequest;
import com.slicko.notification.dto.response.NotificationResponse;
import com.slicko.notification.dto.response.PagedResponse;
import com.slicko.notification.dto.response.TemplateResponse;
import com.slicko.notification.enums.NotificationStatus;
import com.slicko.notification.mapper.NotificationMapper;
import com.slicko.notification.service.DeliveryService;
import com.slicko.notification.service.NotificationQueryService;
import com.slicko.notification.service.TemplateAdminService;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

/** Endpoints 5-8: admin search, template list/update (versioning) and resend. */
@RestController
@RequestMapping("/api/v1/admin")
public class NotificationAdminController {
    private final NotificationQueryService queries;
    private final TemplateAdminService templates;
    private final DeliveryService delivery;
    private final NotificationMapper mapper;

    public NotificationAdminController(NotificationQueryService queries, TemplateAdminService templates,
                                       DeliveryService delivery, NotificationMapper mapper) {
        this.queries = queries; this.templates = templates; this.delivery = delivery; this.mapper = mapper;
    }

    /** 5. GET /admin/notifications - permission order.read.all (audited). */
    @GetMapping("/notifications")
    @PreAuthorize("hasAuthority('order.read.all')")
    public PagedResponse<NotificationResponse> search(Authentication auth,
            @RequestParam(required = false) String type, @RequestParam(required = false) NotificationStatus status,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return queries.adminSearch(UUID.fromString(auth.getName()), type, status, page, size);
    }

    /** 6. GET /admin/notification-templates - SUPER_ADMIN. */
    @GetMapping("/notification-templates")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public PagedResponse<TemplateResponse> listTemplates(@RequestParam(defaultValue = "0") int page,
                                                         @RequestParam(defaultValue = "20") int size) {
        return templates.list(page, size);
    }

    /** 7. PUT /admin/notification-templates/{templateCode} - update or version a template; 200 with the new version. */
    @PutMapping("/notification-templates/{templateCode}")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public ApiResponse<TemplateResponse> updateTemplate(Authentication auth, @PathVariable String templateCode,
                                                        @Valid @RequestBody TemplateRequest request) {
        return ApiResponse.of(templates.update(UUID.fromString(auth.getName()), templateCode, request));
    }

    /** 8. POST /admin/notifications/{notificationId}/resend - 201 with a new notification referencing resendOf. */
    @PostMapping("/notifications/{notificationId}/resend")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public ResponseEntity<ApiResponse<NotificationResponse>> resend(Authentication auth, @PathVariable UUID notificationId,
                                                                     @Valid @RequestBody ResendRequest request) {
        var created = delivery.resend(notificationId, request.reason(), UUID.fromString(auth.getName()));
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.of(mapper.toDetail(created)));
    }
}
