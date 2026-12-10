package com.slicko.commission.repository;

import com.slicko.commission.domain.Settlement;
import com.slicko.commission.domain.enums.SettlementStatus;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

public interface SettlementRepository
    extends JpaRepository<Settlement, Long>, JpaSpecificationExecutor<Settlement> {

    Optional<Settlement> findByPublicId(UUID publicId);

    /**
     * Loads the batch with its items and their ledger lines in one query. Use it for workflow actions
     * (mark paid, cancel) that touch every line, so they do not trigger one query per line.
     */
    @EntityGraph(attributePaths = {"items", "items.sellerEarning"})
    Optional<Settlement> findDetailedByPublicId(UUID publicId);

    Optional<Settlement> findBySettlementNumber(String settlementNumber);

    /** Endpoint 3: a seller's own history. The service passes the statuses a seller may see (not DRAFT). */
    Page<Settlement> findBySellerIdAndStatusIn(UUID sellerId, Collection<SettlementStatus> statuses, Pageable pageable);

    /** Next value of settlement_number_seq (created in V2). The service formats it as STL-yyyy-nnnnnn. */
    @Query(value = "select nextval('settlement_number_seq')", nativeQuery = true)
    long nextSettlementSequence();
}
