package com.slicko.notification.dto.response;

import com.slicko.common.error.BusinessRuleException;
import java.util.List;
import org.slf4j.MDC;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/** {"data":[...],"meta":{"correlationId","page","size","totalElements",...}} (shipping-service.md s6, api standards). */
public record PagedResponse<T>(List<T> data, PageMeta meta) {
    public static final int MAX_SIZE = 100;

    public static <T> PagedResponse<T> of(Page<T> page) {
        return new PagedResponse<>(page.getContent(), new PageMeta(MDC.get("correlationId"),
                page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages()));
    }

    /** Zero-based page, size 1..100. */
    public static Pageable pageable(int page, int size, Sort sort) {
        if (page < 0 || size < 1 || size > MAX_SIZE) {
            throw new BusinessRuleException("page must be >= 0 and size must be between 1 and " + MAX_SIZE);
        }
        return PageRequest.of(page, size, sort);
    }
}
