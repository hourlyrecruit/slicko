package com.slicko.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.slicko.notification.entity.Notification;
import com.slicko.notification.entity.NotificationTemplate;
import com.slicko.notification.enums.MessageCategory;
import com.slicko.notification.enums.NotificationStatus;
import com.slicko.notification.enums.RecipientType;
import com.slicko.notification.enums.SkipReason;
import com.slicko.notification.repository.DeliveryAttemptRepository;
import com.slicko.notification.repository.NotificationRepository;
import com.slicko.notification.repository.ProcessedEventRepository;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class EventNotificationServiceTest {
    @Mock TransactionTemplate tx;
    @Mock ProcessedEventRepository processed;
    @Mock NotificationRepository notifications;
    @Mock DeliveryAttemptRepository attempts;
    @Mock TemplateResolver resolver;
    @Mock PreferenceService preferences;
    @Mock DeliveryService delivery;

    private EventNotificationService service;
    private final UUID eventId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();

    @BeforeEach
    @SuppressWarnings({"unchecked", "rawtypes"})
    void setUp() {
        when(tx.execute(any())).thenAnswer(inv -> ((TransactionCallback) inv.getArgument(0)).doInTransaction(null));
        when(notifications.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        when(notifications.existsByDedupeKey(anyString())).thenReturn(false);
        when(processed.existsByConsumerGroupAndEventId(anyString(), any())).thenReturn(false);
        when(preferences.allows(any(), any())).thenReturn(true);
        service = new EventNotificationService(JsonMapper.builder().build(), tx, processed, notifications, attempts,
                resolver, new TemplateRenderer(), preferences, delivery);
    }

    private NotificationTemplate orderConfirmedTemplate() {
        NotificationTemplate t = new NotificationTemplate();
        t.setTemplateCode("ORDER_CONFIRMED_CUSTOMER");
        t.setEventType("ORDER_CONFIRMED");
        t.setRecipientType(RecipientType.CUSTOMER);
        t.setSubjectTemplate("Your order {{orderNumber}} is confirmed");
        t.setBodyTemplate("<p>Confirmed {{confirmedAt}}</p>");
        return t;
    }

    private String event(String type, String payloadJson) {
        return "{\"eventId\":\"" + eventId + "\",\"eventType\":\"" + type + "\",\"occurredAt\":\"2026-12-08T10:01:14Z\","
                + "\"aggregateId\":\"agg\",\"payload\":" + payloadJson + "}";
    }

    private String confirmed(String extra) {
        return event("ORDER_CONFIRMED", "{\"orderId\":\"" + UUID.randomUUID() + "\",\"orderNumber\":\"ORD-1\","
                + "\"confirmedAt\":\"2026-12-08T10:00:00Z\",\"customerAuthUserId\":\"" + userId + "\"" + extra + "}");
    }

    private Notification saved() {
        ArgumentCaptor<Notification> c = ArgumentCaptor.forClass(Notification.class);
        verify(notifications).saveAndFlush(c.capture());
        return c.getValue();
    }

    @Test void validEventCreatesPendingNotificationAndDeliversIt() {
        when(resolver.resolve("ORDER_CONFIRMED", RecipientType.CUSTOMER)).thenReturn(Optional.of(orderConfirmedTemplate()));
        service.process(confirmed(",\"recipientEmail\":\"priya@example.com\""));
        Notification n = saved();
        assertThat(n.getStatus()).isEqualTo(NotificationStatus.PENDING);
        assertThat(n.getSubjectRendered()).isEqualTo("Your order ORD-1 is confirmed");
        assertThat(n.getRecipientAuthUserId()).isEqualTo(userId);
        assertThat(n.getDedupeKey()).isEqualTo(eventId + ":priya@example.com:ORDER_CONFIRMED_CUSTOMER");
        verify(delivery, times(1)).deliver(any());
    }

    @Test void missingTemplateIsSkippedNotFailed() {
        when(resolver.resolve(anyString(), any())).thenReturn(Optional.empty());
        service.process(confirmed(",\"recipientEmail\":\"priya@example.com\""));
        Notification n = saved();
        assertThat(n.getStatus()).isEqualTo(NotificationStatus.SKIPPED);
        assertThat(n.getSkipReason()).isEqualTo(SkipReason.TEMPLATE_NOT_FOUND);
        verify(delivery, never()).deliver(any());
    }

    @Test void invalidOrMissingRecipientIsSkipped() {
        when(resolver.resolve(anyString(), any())).thenReturn(Optional.of(orderConfirmedTemplate()));
        service.process(confirmed(""));                               // no email in the payload
        Notification n = saved();
        assertThat(n.getStatus()).isEqualTo(NotificationStatus.SKIPPED);
        assertThat(n.getSkipReason()).isEqualTo(SkipReason.INVALID_RECIPIENT);
        verify(delivery, never()).deliver(any());
    }

    @Test void optedOutNonEssentialMessageIsSkipped() {
        when(resolver.resolve(anyString(), any())).thenReturn(Optional.of(orderConfirmedTemplate()));
        when(preferences.allows(any(), any())).thenReturn(false);
        service.process(confirmed(",\"recipientEmail\":\"priya@example.com\""));
        assertThat(saved().getSkipReason()).isEqualTo(SkipReason.PREFERENCE_OFF);
        verify(delivery, never()).deliver(any());
    }

    @Test void renderErrorMarksNotificationFailed() {
        NotificationTemplate t = orderConfirmedTemplate();
        t.setBodyTemplate("<p>{{confirmedAt}} {{creditCard}}</p>");
        when(resolver.resolve(anyString(), any())).thenReturn(Optional.of(t));
        service.process(confirmed(",\"recipientEmail\":\"priya@example.com\""));
        assertThat(saved().getStatus()).isEqualTo(NotificationStatus.FAILED);
        verify(attempts).save(any());                                  // the failing variable is recorded
        verify(delivery, never()).deliver(any());
    }

    @Test void duplicateDedupeKeyCreatesNothing() {
        when(resolver.resolve(anyString(), any())).thenReturn(Optional.of(orderConfirmedTemplate()));
        when(notifications.existsByDedupeKey(anyString())).thenReturn(true);
        service.process(confirmed(",\"recipientEmail\":\"priya@example.com\""));
        verify(notifications, never()).saveAndFlush(any());
        verify(delivery, never()).deliver(any());
    }

    @Test void alreadyProcessedEventIsIgnored() {
        when(processed.existsByConsumerGroupAndEventId(anyString(), any())).thenReturn(true);
        service.process(confirmed(",\"recipientEmail\":\"priya@example.com\""));
        verify(notifications, never()).saveAndFlush(any());
    }

    @Test void unmappedEventTypeIsIgnored() {
        service.process(event("PAYMENT_INITIATED", "{\"paymentId\":\"p\"}"));
        verify(notifications, never()).saveAndFlush(any());
    }

    @Test void malformedEventIsRejectedForRetryAndDlt() {
        assertThatThrownBy(() -> service.process("not json")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.process("{\"eventType\":\"ORDER_CONFIRMED\"}")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.process(event("ORDER_CONFIRMED", "\"oops\""))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test void helpers() {
        UUID id = UUID.fromString("9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d");
        assertThat(EventNotificationService.dedupeKey(id, "A@B.com", "T")).isEqualTo(id + ":a@b.com:T");
        assertThat(EventNotificationService.dedupeKey(id, "x".repeat(300) + "@b.com", "T")).hasSizeLessThanOrEqualTo(160);
        // a bare "email" is only trusted for CUSTOMER recipients
        assertThat(EventNotificationService.resolveEmail(RecipientType.CUSTOMER, Map.of("email", "c@x.com"))).isEqualTo("c@x.com");
        assertThat(EventNotificationService.resolveEmail(RecipientType.SELLER, Map.of("email", "c@x.com"))).isNull();
        assertThat(EventNotificationService.resolveEmail(RecipientType.SELLER, Map.of("sellerEmail", "s@x.com"))).isEqualTo("s@x.com");
        var vars = EventNotificationService.variables(Map.of(), id, "ORDER_CONFIRMED",
                Map.of("orderNumber", "ORD-1", "resetToken", "secret", "sellerOrders", java.util.List.of("x")));
        assertThat(vars).containsEntry("orderNumber", "ORD-1").doesNotContainKey("resetToken").doesNotContainKey("sellerOrders");
        assertThat(EventCatalog.rulesFor("ORDER_CANCELLED")).hasSize(2);                   // customer and seller
        assertThat(EventCatalog.rulesFor("SELLER_ORDER_STATUS_CHANGED").get(0).category()).isEqualTo(MessageCategory.ORDER_UPDATES);
    }
}
