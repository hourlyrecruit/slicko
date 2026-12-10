package com.slicko.notification.entity;

import com.slicko.notification.enums.Channel;
import com.slicko.notification.enums.NotificationStatus;
import com.slicko.notification.enums.RecipientType;
import com.slicko.notification.enums.SkipReason;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.ColumnTransformer;

/** Table notifications (notification-service.md s4.2). One row per event, recipient and template (dedupe_key). */
@Entity
@Table(name = "notifications")
public class Notification {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "public_id", nullable = false, updatable = false)
    private UUID publicId;
    @Column(name = "event_id", nullable = false, updatable = false)
    private UUID eventId;
    @Column(name = "event_type", nullable = false, updatable = false, length = 64)
    private String eventType;
    @Column(name = "template_code", length = 64)
    private String templateCode;
    @Enumerated(EnumType.STRING)
    @Column(name = "recipient_type", nullable = false, updatable = false, length = 12)
    private RecipientType recipientType;
    @Column(name = "recipient_auth_user_id", updatable = false)
    private UUID recipientAuthUserId;
    @Column(name = "recipient_email", nullable = false, updatable = false, length = 320)
    private String recipientEmail;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 12)
    private Channel channel = Channel.EMAIL;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private NotificationStatus status = NotificationStatus.PENDING;
    @Enumerated(EnumType.STRING)
    @Column(name = "skip_reason", length = 40)
    private SkipReason skipReason;
    @Column(name = "dedupe_key", nullable = false, updatable = false, length = 160)
    private String dedupeKey;
    @Column(name = "subject_rendered", length = 200)
    private String subjectRendered;
    @Column(name = "body_rendered", columnDefinition = "text")
    private String bodyRendered;
    @Column(columnDefinition = "jsonb", updatable = false)
    @ColumnTransformer(write = "?::jsonb")
    private String payload;
    @Column(name = "resend_of", updatable = false)
    private UUID resendOf;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
    @Column(name = "sent_at")
    private Instant sentAt;

    @PrePersist void onCreate() {
        if (publicId == null) publicId = UUID.randomUUID();
        if (createdAt == null) createdAt = Instant.now();
    }

    public Long getId() { return id; }
    public UUID getPublicId() { return publicId; }
    public void setPublicId(UUID v) { this.publicId = v; }
    public UUID getEventId() { return eventId; }
    public void setEventId(UUID v) { this.eventId = v; }
    public String getEventType() { return eventType; }
    public void setEventType(String v) { this.eventType = v; }
    public String getTemplateCode() { return templateCode; }
    public void setTemplateCode(String v) { this.templateCode = v; }
    public RecipientType getRecipientType() { return recipientType; }
    public void setRecipientType(RecipientType v) { this.recipientType = v; }
    public UUID getRecipientAuthUserId() { return recipientAuthUserId; }
    public void setRecipientAuthUserId(UUID v) { this.recipientAuthUserId = v; }
    public String getRecipientEmail() { return recipientEmail; }
    public void setRecipientEmail(String v) { this.recipientEmail = v; }
    public Channel getChannel() { return channel; }
    public NotificationStatus getStatus() { return status; }
    public void setStatus(NotificationStatus v) { this.status = v; }
    public SkipReason getSkipReason() { return skipReason; }
    public void setSkipReason(SkipReason v) { this.skipReason = v; }
    public String getDedupeKey() { return dedupeKey; }
    public void setDedupeKey(String v) { this.dedupeKey = v; }
    public String getSubjectRendered() { return subjectRendered; }
    public void setSubjectRendered(String v) { this.subjectRendered = v; }
    public String getBodyRendered() { return bodyRendered; }
    public void setBodyRendered(String v) { this.bodyRendered = v; }
    public String getPayload() { return payload; }
    public void setPayload(String v) { this.payload = v; }
    public UUID getResendOf() { return resendOf; }
    public void setResendOf(UUID v) { this.resendOf = v; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getSentAt() { return sentAt; }
    public void setSentAt(Instant v) { this.sentAt = v; }
}
