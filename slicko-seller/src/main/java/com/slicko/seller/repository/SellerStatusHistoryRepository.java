package com.slicko.seller.repository;

import com.slicko.seller.entity.SellerStatusHistory;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SellerStatusHistoryRepository extends JpaRepository<SellerStatusHistory, Long> {

    List<SellerStatusHistory> findBySellerIdOrderByOccurredAtDesc(Long sellerId);
}
