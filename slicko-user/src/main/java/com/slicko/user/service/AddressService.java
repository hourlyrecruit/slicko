package com.slicko.user.service;

import com.slicko.common.error.BusinessRuleException;
import com.slicko.common.error.NotFoundException;
import com.slicko.user.dto.request.CreateAddressRequest;
import com.slicko.user.dto.request.UpdateAddressRequest;
import com.slicko.user.entity.CustomerAddress;
import com.slicko.user.entity.CustomerProfile;
import com.slicko.user.repository.CustomerAddressRepository;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AddressService {
    private static final int MAX_ADDRESSES = 10;
    private final CustomerAddressRepository addressRepo;

    public AddressService(CustomerAddressRepository addressRepo) {
        this.addressRepo = addressRepo;
    }

    @Transactional(readOnly = true)
    public Page<CustomerAddress> list(Long customerId, Pageable pageable) {
        return addressRepo.findByCustomerIdAndDeletedAtIsNull(customerId, pageable);
    }

    @Transactional(readOnly = true)
    public List<CustomerAddress> listAll(Long customerId) {
        return addressRepo.findByCustomerIdAndDeletedAtIsNull(customerId);
    }

    @Transactional(readOnly = true)
    public CustomerAddress get(Long customerId, UUID addressPublicId) {
        return addressRepo.findByPublicIdAndCustomerIdAndDeletedAtIsNull(addressPublicId, customerId)
                .orElseThrow(() -> new NotFoundException("ADDRESS_NOT_FOUND"));
    }

    @Transactional
    public CustomerAddress create(Long customerId, CreateAddressRequest req) {
        long count = addressRepo.countByCustomerIdAndDeletedAtIsNull(customerId);
        if (count >= MAX_ADDRESSES) {
            throw new BusinessRuleException("ADDRESS_LIMIT_REACHED");
        }
        CustomerAddress a = new CustomerAddress();
        a.setCustomerId(customerId);
        a.setLabel(req.label());
        a.setRecipientName(req.recipientName());
        a.setPhone(req.phone());
        a.setLine1(req.line1());
        a.setLine2(req.line2());
        a.setLandmark(req.landmark());
        a.setCity(req.city());
        a.setState(req.state());
        a.setPostalCode(req.postalCode());
        a.setCountryCode("IN");
        a.setAddressType(req.addressType() == null ? com.slicko.user.enums.AddressType.HOME : req.addressType());
        a.setCreatedAt(OffsetDateTime.now());
        a.setUpdatedAt(OffsetDateTime.now());
        boolean makeDefault = (count == 0) || Boolean.TRUE.equals(req.makeDefault());
        a.setDefault(makeDefault);
        if (makeDefault) {
            clearDefault(customerId);
        }
        CustomerAddress saved = addressRepo.save(a);
        if (!makeDefault && count == 0) {
            // ensure first is default
            saved.setDefault(true);
            addressRepo.save(saved);
        }
        return saved;
    }

    @Transactional
    public CustomerAddress update(Long customerId, UUID addressPublicId, UpdateAddressRequest req) {
        CustomerAddress a = get(customerId, addressPublicId);
        if (req.label() != null) a.setLabel(req.label());
        if (req.recipientName() != null) a.setRecipientName(req.recipientName());
        if (req.phone() != null) a.setPhone(req.phone());
        if (req.line1() != null) a.setLine1(req.line1());
        if (req.line2() != null) a.setLine2(req.line2());
        if (req.landmark() != null) a.setLandmark(req.landmark());
        if (req.city() != null) a.setCity(req.city());
        if (req.state() != null) a.setState(req.state());
        if (req.postalCode() != null) a.setPostalCode(req.postalCode());
        if (req.addressType() != null) a.setAddressType(req.addressType());
        a.setUpdatedAt(OffsetDateTime.now());
        if (Boolean.TRUE.equals(req.makeDefault())) {
            clearDefault(customerId);
            a.setDefault(true);
        }
        return addressRepo.save(a);
    }

    @Transactional
    public void delete(Long customerId, UUID addressPublicId) {
        CustomerAddress a = get(customerId, addressPublicId);
        boolean wasDefault = a.isDefault();
        a.setDeletedAt(OffsetDateTime.now());
        a.setDefault(false);
        a.setUpdatedAt(OffsetDateTime.now());
        addressRepo.save(a);
        if (wasDefault) {
            // promote most recently created remaining
            List<CustomerAddress> remaining = addressRepo.findByCustomerIdAndDeletedAtIsNull(customerId);
            if (!remaining.isEmpty()) {
                CustomerAddress next = remaining.stream()
                        .max(java.util.Comparator.comparing(CustomerAddress::getCreatedAt))
                        .orElse(remaining.get(0));
                clearDefault(customerId);
                next.setDefault(true);
                next.setUpdatedAt(OffsetDateTime.now());
                addressRepo.save(next);
            }
        }
    }

    @Transactional
    public CustomerAddress setDefault(Long customerId, UUID addressPublicId) {
        CustomerAddress a = get(customerId, addressPublicId);
        clearDefault(customerId);
        a.setDefault(true);
        a.setUpdatedAt(OffsetDateTime.now());
        return addressRepo.save(a);
    }

    private void clearDefault(Long customerId) {
        addressRepo.findByCustomerIdAndIsDefaultTrueAndDeletedAtIsNull(customerId).ifPresent(d -> {
            d.setDefault(false);
            d.setUpdatedAt(OffsetDateTime.now());
            addressRepo.saveAndFlush(d);
        });
    }
}