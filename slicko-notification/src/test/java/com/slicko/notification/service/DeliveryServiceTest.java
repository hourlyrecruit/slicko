package com.slicko.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.slicko.notification.entity.DeliveryAttempt;
import com.slicko.notification.entity.Notification;
import com.slicko.notification.enums.NotificationStatus;
import com.slicko.notification.enums.RecipientType;
import com.slicko.notification.exception.NotificationException;
import com.slicko.notification.messaging.producer.NotificationEventPublisher;
import com.slicko.notification.repository.DeliveryAttemptRepository;
import com.slicko.notification.repository.NotificationRepository;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class DeliveryServiceTest {
    @Mock NotificationRepository notifications;
    @Mock DeliveryAttemptRepository attempts;
    @Mock NotificationSender sender;
    @Mock NotificationEventPublisher publisher;
    @Mock TemplateResolver resolver;
    @Mock TransactionTemplate tx;

    private DeliveryService service;

    @BeforeEach
    @SuppressWarnings({"unchecked", "rawtypes"})
    void setUp() {
        doAnswer(inv -> { ((Consumer) inv.getArgument(0)).accept(null); return null; }).when(tx).executeWithoutResult(any());
        when(tx.execute(any())).thenAnswer(inv -> ((TransactionCallback) inv.getArgument(0)).doInTransaction(null));
        when(sender.providerName()).thenReturn("SMTP");
        when(attempts.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        when(attempts.findFirstByNotificationIdOrderByAttemptNumberDesc(any())).thenReturn(Optional.empty());
        service = new DeliveryService(notifications, attempts, sender, publisher, resolver, new TemplateRenderer(), tx,
                JsonMapper.builder().build(), 5);
    }

    private Notification pending(long id) {
        Notification n = new Notification();
        ReflectionTestUtils.setField(n, "id", id);
        n.setPublicId(UUID.randomUUID());
        n.setEventId(UUID.randomUUID());
        n.setEventType("ORDER_CONFIRMED");
        n.setTemplateCode("ORDER_CONFIRMED_CUSTOMER");
        n.setRecipientType(RecipientType.CUSTOMER);
        n.setRecipientEmail("priya@example.com");
        n.setSubjectRendered("s");
        n.setBodyRendered("<p>b</p>");
        n.setStatus(NotificationStatus.PENDING);
        when(notifications.findById(id)).thenReturn(Optional.of(n));
        return n;
    }

    private void priorAttempts(int number) {
        DeliveryAttempt a = new DeliveryAttempt();
        a.setAttemptNumber(number);
        when(attempts.findFirstByNotificationIdOrderByAttemptNumberDesc(any())).thenReturn(Optional.of(a));
    }

    @Test void successMarksSentAndRecordsAttempt() {
        Notification n = pending(1L);
        when(sender.send(any())).thenReturn(NotificationSender.SendResult.ok("<msg-1@slicko>"));
        service.deliver(1L);
        assertThat(n.getStatus()).isEqualTo(NotificationStatus.SENT);
        assertThat(n.getSentAt()).isNotNull();
        verify(attempts).saveAndFlush(any(DeliveryAttempt.class));
    }

    @Test void transientFailureKeepsPendingForRetry() {
        Notification n = pending(1L);
        when(sender.send(any())).thenReturn(NotificationSender.SendResult.transientError("PROVIDER_UNAVAILABLE", "timeout"));
        service.deliver(1L);
        assertThat(n.getStatus()).isEqualTo(NotificationStatus.PENDING);
        verify(publisher, never()).permanentlyFailed(any(), anyInt(), anyString());
    }

    @Test void lastTransientFailureExhaustsRetriesAndPublishesFailureEvent() {
        Notification n = pending(1L);
        priorAttempts(4);                                              // this is attempt 5
        when(sender.send(any())).thenReturn(NotificationSender.SendResult.transientError("PROVIDER_UNAVAILABLE", "timeout"));
        service.deliver(1L);
        assertThat(n.getStatus()).isEqualTo(NotificationStatus.FAILED);
        verify(publisher).permanentlyFailed(n, 5, "timeout");
    }

    @Test void permanentRejectionFailsImmediatelyWithoutRetry() {
        Notification n = pending(1L);
        when(sender.send(any())).thenReturn(NotificationSender.SendResult.permanentError("PROVIDER_REJECTED", "550 user unknown"));
        service.deliver(1L);
        assertThat(n.getStatus()).isEqualTo(NotificationStatus.FAILED);
        verify(publisher).permanentlyFailed(n, 1, "550 user unknown");
    }

    @Test void nonPendingNotificationIsNotSentAgain() {
        Notification n = pending(1L);
        n.setStatus(NotificationStatus.SENT);
        service.deliver(1L);
        verify(sender, never()).send(any());
    }

    @Test void resendOfSentNotificationIsRejected() {
        Notification n = pending(1L);
        n.setStatus(NotificationStatus.SENT);
        when(notifications.findByPublicId(n.getPublicId())).thenReturn(Optional.of(n));
        assertThatThrownBy(() -> service.resend(n.getPublicId(), "retry", UUID.randomUUID())).isInstanceOf(NotificationException.class);
    }

    @Test void resendOfFailedCreatesNewNotificationReferencingOriginal() {
        Notification original = pending(1L);
        original.setStatus(NotificationStatus.FAILED);
        original.setPayload("{\"orderNumber\":\"ORD-1\"}");
        when(notifications.findByPublicId(original.getPublicId())).thenReturn(Optional.of(original));
        when(notifications.saveAndFlush(any())).thenAnswer(inv -> {
            Notification copy = inv.getArgument(0);
            ReflectionTestUtils.setField(copy, "id", 2L);
            when(notifications.findById(2L)).thenReturn(Optional.of(copy));
            return copy;
        });
        when(sender.send(any())).thenReturn(NotificationSender.SendResult.ok("<m2>"));

        Notification created = service.resend(original.getPublicId(), "Provider outage", UUID.randomUUID());

        assertThat(created.getPublicId()).isNotEqualTo(original.getPublicId());
        assertThat(created.getResendOf()).isEqualTo(original.getPublicId());
        assertThat(created.getPayload()).isEqualTo(original.getPayload());
        assertThat(created.getStatus()).isEqualTo(NotificationStatus.SENT);
        assertThat(original.getStatus()).isEqualTo(NotificationStatus.FAILED);   // history stays linear
    }
}
