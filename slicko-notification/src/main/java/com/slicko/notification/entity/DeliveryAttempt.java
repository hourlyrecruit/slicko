package com.slicko.notification.entity;

import com.slicko.notification.enums.AttemptStatus;
import jakarta.persistence.*;
import java.time.Instant;

/** Table delivery_attempts (notification-service.md s4.3). Each attempt is a separate row; unique per number. */
@Entity
@Table(name = "delivery_attempts")
public class DeliveryAttempt {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "notification_id", nullable = false, updatable = false)
    private Long notificationId;
    @Column(name = "attempt_number", nullable = false, updatable = false)
    private int attemptNumber;
    @Column(nullable = false, length = 40)
    private String provider;
    @Column(name = "provider_message_id", length = 120)
    private String providerMessageId;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private AttemptStatus status;
    @Column(name = "error_code", length = 64)
    private String errorCode;
    @Column(name = "error_message", length = 500)
    private String errorMessage;
    @Column(name = "duration_ms")
    private Integer durationMs;
    @Column(name = "attempted_at", nullable = false)
    private Instant attemptedAt;

    @PrePersist void onCreate() { if (attemptedAt == null) attemptedAt = Instant.now(); }

    public Long getId() { return id; }
    public Long getNotificationId() { return notificationId; }
    public void setNotificationId(Long v) { this.notificationId = v; }
    public int getAttemptNumber() { return attemptNumber; }
    public void setAttemptNumber(int v) { this.attemptNumber = v; }
    public String getProvider() { return provider; }
    public void setProvider(String v) { this.provider = v; }
    public String getProviderMessageId() { return providerMessageId; }
    public void setProviderMessageId(String v) { this.providerMessageId = v; }
    public AttemptStatus getStatus() { return status; }
    public void setStatus(AttemptStatus v) { this.status = v; }
    public String getErrorCode() { return errorCode; }
    public void setErrorCode(String v) { this.errorCode = v; }
    public String getErrorMessage() { return errorMessage; }
    public void setErrorMessage(String v) { this.errorMessage = v; }
    public Integer getDurationMs() { return durationMs; }
    public void setDurationMs(Integer v) { this.durationMs = v; }
    public Instant getAttemptedAt() { return attemptedAt; }
    public void setAttemptedAt(Instant v) { this.attemptedAt = v; }
}
