package com.slicko.commission.util;

import com.slicko.common.error.ApiResponse;
import com.slicko.common.error.BusinessRuleException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.util.List;
import java.util.Set;

/** Zero-based pages, size at most 100, and an explicit sort allowlist per endpoint. */
public final class PageRequests {

    private PageRequests() { }

    /** @param sort "field" or "field,asc|desc"; null sorts by the default field, newest first */
    public static Pageable of(int page, int size, String sort, String defaultField, Set<String> allowed) {
        if (page < 0 || size < 1 || size > 100) {
            throw new BusinessRuleException("page must be >= 0 and size between 1 and 100");
        }
        String field = defaultField;
        Sort.Direction direction = Sort.Direction.DESC;
        if (sort != null && !sort.isBlank()) {
            String[] parts = sort.split(",");
            field = parts[0].trim();
            if (!allowed.contains(field)) {
                throw new BusinessRuleException("Cannot sort by '" + field + "'. Allowed: " + allowed);
            }
            if (parts.length > 1) {
                direction = Sort.Direction.fromOptionalString(parts[1].trim())
                    .orElseThrow(() -> new BusinessRuleException("Sort direction must be asc or desc"));
            }
        }
        return PageRequest.of(page, size, Sort.by(direction, field).and(Sort.by(direction, "id")));
    }

    public static <T> ApiResponse<List<T>> response(Page<T> p) {
        return ApiResponse.of(p.getContent(), p.getNumber(), p.getSize(), p.getTotalElements(), p.getTotalPages());
    }
}
