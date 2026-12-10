package com.slicko.shipping.service;

import com.slicko.shipping.dto.request.ServiceabilityRequest;
import com.slicko.shipping.dto.response.PagedResponse;
import com.slicko.shipping.dto.response.ServiceabilityResponse;
import com.slicko.shipping.entity.ServiceablePincode;
import com.slicko.shipping.exception.ShippingErrorCode;
import com.slicko.shipping.exception.ShippingException;
import com.slicko.shipping.mapper.ShipmentMapper;
import com.slicko.shipping.repository.ServiceabilityRepository;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** F-SHP-07: serviceable pincode reference data. Maintained and exposed; does not block checkout (PD-07). */
@Service
public class ServiceabilityService {
    private static final Pattern PINCODE = Pattern.compile("^[0-9]{4,10}$");
    public record UpsertResult(ServiceabilityResponse body, boolean created) {}

    private final ServiceabilityRepository repo;
    private final ShipmentMapper mapper;

    public ServiceabilityService(ServiceabilityRepository repo, ShipmentMapper mapper) { this.repo = repo; this.mapper = mapper; }

    @Transactional
    public UpsertResult upsert(String postalCode, ServiceabilityRequest r) {
        if (postalCode == null || !PINCODE.matcher(postalCode).matches()) {
            throw new ShippingException(ShippingErrorCode.VALIDATION_FAILED, "postalCode must be 4-10 digits");
        }
        Optional<ServiceablePincode> found = repo.findByPostalCode(postalCode);
        ServiceablePincode p = found.orElseGet(ServiceablePincode::new);
        p.setPostalCode(postalCode);
        if (r.region() != null || found.isEmpty()) p.setRegion(r.region());
        if (r.state() != null || found.isEmpty()) p.setState(r.state());
        if (r.serviceable() != null) p.setServiceable(r.serviceable());
        if (r.expectedMinDays() != null) p.setExpectedMinDays(r.expectedMinDays());
        if (r.expectedMaxDays() != null) p.setExpectedMaxDays(r.expectedMaxDays());
        if (p.getExpectedMaxDays() < p.getExpectedMinDays()) {
            throw new ShippingException(ShippingErrorCode.VALIDATION_FAILED, "expectedMaxDays must be >= expectedMinDays");
        }
        return new UpsertResult(mapper.toResponse(repo.save(p)), found.isEmpty());
    }

    @Transactional(readOnly = true)
    public PagedResponse<ServiceabilityResponse> list(Boolean serviceable, String state, int page, int size) {
        Specification<ServiceablePincode> spec = (root, q, cb) -> cb.conjunction();
        if (serviceable != null) spec = spec.and((root, q, cb) -> cb.equal(root.get("serviceable"), serviceable));
        if (state != null && !state.isBlank()) spec = spec.and((root, q, cb) -> cb.equal(cb.lower(root.get("state")), state.toLowerCase()));
        return PagedResponse.of(repo.findAll(spec, PagedResponse.pageable(page, size, Sort.by("postalCode"))).map(mapper::toResponse));
    }
}
