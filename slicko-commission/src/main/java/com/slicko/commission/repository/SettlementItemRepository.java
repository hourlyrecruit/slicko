package com.slicko.commission.repository;

import com.slicko.commission.domain.SettlementItem;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SettlementItemRepository extends JpaRepository<SettlementItem, Long> {

    /** Paged item list for the settlement detail endpoint, with each ledger line loaded in the same query. */
    @EntityGraph(attributePaths = "sellerEarning")
    Page<SettlementItem> findBySettlementPublicId(UUID settlementPublicId, Pageable pageable);

    long countBySettlementPublicId(UUID settlementPublicId);
}
