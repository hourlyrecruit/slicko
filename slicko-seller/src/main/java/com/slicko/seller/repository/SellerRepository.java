package com.slicko.seller.repository;

import com.slicko.seller.entity.Seller;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface SellerRepository extends JpaRepository<Seller, Long>, JpaSpecificationExecutor<Seller> {

    Optional<Seller> findByPublicId(UUID publicId);

    Optional<Seller> findByAuthUserId(UUID authUserId);

    boolean existsByAuthUserId(UUID authUserId);
}
