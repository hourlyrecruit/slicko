package com.slicko.notification.messaging.producer;

import com.slicko.common.event.EventEnvelope;
import com.slicko.common.event.EventTypes;
import com.slicko.common.event.Topics;
import com.slicko.notification.entity.Notification;
import com.slicko.notification.messaging.outbox.OutboxEvent;
import com.slicko.notification.messaging.outbox.OutboxRepository;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/** Publishes NOTIFICATION_PERMANENTLY_FAILED through the transactional outbox (notification-service.md s7.2). */
@Component
public class NotificationEventPublisher {
    private static final String PRODUCER = "slicko-notification";
    private final OutboxRepository outbox;
    private final JsonMapper json;

    public NotificationEventPublisher(OutboxRepository outbox, JsonMapper json) { this.outbox = outbox; this.json = json; }

    @Transactional(propagation = Propagation.MANDATORY)
    public void permanentlyFailed(Notification n, int attempts, String lastError) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("notificationId", n.getPublicId());
        p.put("eventId", n.getEventId());
        p.put("eventType", n.getEventType());
        p.put("recipientType", n.getRecipientType().name());
        p.put("templateCode", n.getTemplateCode());
        p.put("attempts", attempts);
        p.put("lastError", lastError);
        String key = n.getPublicId().toString();
        EventEnvelope<Map<String, Object>> env =
                EventEnvelope.of(EventTypes.NOTIFICATION_PERMANENTLY_FAILED, 1, PRODUCER, key, p, n.getEventId().toString());
        OutboxEvent row = new OutboxEvent();
        row.setAggregateType("NOTIFICATION");
        row.setAggregateId(key);
        row.setEventType(EventTypes.NOTIFICATION_PERMANENTLY_FAILED);
        row.setTopic(Topics.NOTIFICATION);
        row.setPayload(json.writeValueAsString(env));
        String cid = MDC.get("correlationId");
        row.setHeaders(cid == null ? "{}" : "{\"correlationId\":\"" + cid.replace("\"", "") + "\"}");
        outbox.save(row);
    }
}
