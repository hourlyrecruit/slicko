package com.slicko.user.repository;

import com.slicko.user.entity.CustomerAddress;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CustomerAddressRepository extends JpaRepository<CustomerAddress, Long> {
    List<CustomerAddress> findByCustomerIdAndDeletedAtIsNull(Long customerId);
    Page<CustomerAddress> findByCustomerIdAndDeletedAtIsNull(Long customerId, Pageable pageable);
    Optional<CustomerAddress> findByPublicIdAndCustomerIdAndDeletedAtIsNull(UUID publicId, Long customerId);
    Optional<CustomerAddress> findByCustomerIdAndIsDefaultTrueAndDeletedAtIsNull(Long customerId);
    long countByCustomerIdAndDeletedAtIsNull(Long customerId);
}