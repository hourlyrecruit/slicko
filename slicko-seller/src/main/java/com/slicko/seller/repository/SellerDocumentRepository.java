package com.slicko.seller.repository;

import com.slicko.seller.entity.SellerDocument;
import com.slicko.seller.enums.DocumentStatus;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SellerDocumentRepository extends JpaRepository<SellerDocument, Long> {

    List<SellerDocument> findBySellerIdOrderByUploadedAtDesc(Long sellerId);

    List<SellerDocument> findByApplicationId(Long applicationId);

    Optional<SellerDocument> findByPublicIdAndSellerId(UUID publicId, Long sellerId);

    long countBySellerId(Long sellerId);

    List<SellerDocument> findBySellerIdAndStatus(Long sellerId, DocumentStatus status);
}
