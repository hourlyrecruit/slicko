
package com.slicko.catalog.dto.response;

import java.time.OffsetDateTime;
import java.util.UUID;

public record ProductModerationHistoryResponse(

    Long historyId,
    UUID productId,
    String fromStatus,
    String toStatus,
    UUID actorAuthUserId,
    String actorRole,
    String reasonCode,
    String reason,
    OffsetDateTime occurredAt,
    String correlationId

) {
}
