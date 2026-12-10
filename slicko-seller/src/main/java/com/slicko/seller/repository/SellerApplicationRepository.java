package com.slicko.seller.repository;

import com.slicko.seller.entity.SellerApplication;
import com.slicko.seller.enums.ApplicationStatus;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SellerApplicationRepository extends JpaRepository<SellerApplication, Long> {

    Optional<SellerApplication> findFirstBySellerIdAndStatusOrderBySubmittedAtDesc(Long sellerId, ApplicationStatus status);

    Optional<SellerApplication> findFirstBySellerIdOrderBySubmittedAtDesc(Long sellerId);

    boolean existsBySellerIdAndStatus(Long sellerId, ApplicationStatus status);
}
