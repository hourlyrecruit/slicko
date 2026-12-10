package com.slicko.commission.controller.admin;

import com.slicko.commission.domain.enums.RuleScope;
import com.slicko.commission.domain.enums.RuleStatus;
import com.slicko.commission.dto.request.RuleRequest;
import com.slicko.commission.dto.response.RuleResponse;
import com.slicko.commission.service.CommissionRuleService;
import com.slicko.commission.util.PageRequests;
import com.slicko.commission.config.Access;
import com.slicko.common.error.ApiResponse;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Endpoints 4 to 7. */
@RestController
@RequestMapping("/api/v1/admin/commission-rules")
@PreAuthorize(Access.COMMISSION_MANAGE)
public class CommissionRuleController {

    private static final Logger log = LoggerFactory.getLogger(CommissionRuleController.class);

    private final CommissionRuleService rules;

    public CommissionRuleController(CommissionRuleService rules) {
        this.rules = rules;
    }

    @GetMapping
    public ApiResponse<List<RuleResponse>> list(
            @RequestParam(required = false) RuleScope scope,
            @RequestParam(required = false) RuleStatus status,
            @RequestParam(required = false) UUID sellerId,
            @RequestParam(required = false) UUID categoryId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort) {
        var pageable = PageRequests.of(page, size, sort, "createdAt",
            Set.of("createdAt", "effectiveFrom", "rateBps"));
        return PageRequests.response(rules.list(scope, status, sellerId, categoryId, pageable));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<RuleResponse> create(@AuthenticationPrincipal Jwt jwt,
                                            @Valid @RequestBody RuleRequest request) {
        RuleResponse rule = rules.create(request, UUID.fromString(jwt.getSubject()));
        log.info("Rule {} created by {}", rule.ruleId(), jwt.getSubject());
        return ApiResponse.of(rule);
    }

    @PutMapping("/{ruleId}")
    public ApiResponse<RuleResponse> update(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID ruleId,
                                            @Valid @RequestBody RuleRequest request) {
        RuleResponse rule = rules.update(ruleId, request);
        log.info("Rule {} updated by {}", ruleId, jwt.getSubject());
        return ApiResponse.of(rule);
    }

    @PostMapping("/{ruleId}/deactivate")
    public ApiResponse<RuleResponse> deactivate(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID ruleId) {
        RuleResponse rule = rules.deactivate(ruleId);
        log.info("Rule {} deactivated by {}", ruleId, jwt.getSubject());
        return ApiResponse.of(rule);
    }
}
