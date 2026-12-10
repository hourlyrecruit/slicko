package com.slicko.shipping.repository;

import com.slicko.shipping.entity.ServiceablePincode;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface ServiceabilityRepository extends JpaRepository<ServiceablePincode, Long>, JpaSpecificationExecutor<ServiceablePincode> {
    Optional<ServiceablePincode> findByPostalCode(String postalCode);
}
