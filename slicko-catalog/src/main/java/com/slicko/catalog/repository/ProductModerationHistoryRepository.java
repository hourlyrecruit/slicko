
package com.slicko.catalog.repository;

import com.slicko.catalog.entity.ProductModerationHistory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ProductModerationHistoryRepository
    extends JpaRepository<ProductModerationHistory, Long> {

    List<ProductModerationHistory> findAllByProductIdOrderByOccurredAtDescIdDesc(
        Long productId
    );

    List<ProductModerationHistory> findAllByActorAuthUserIdOrderByOccurredAtDesc(
        java.util.UUID actorAuthUserId
    );
}
