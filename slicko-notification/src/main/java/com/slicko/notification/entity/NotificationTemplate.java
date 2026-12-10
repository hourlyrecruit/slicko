package com.slicko.notification.entity;

import com.slicko.notification.enums.Channel;
import com.slicko.notification.enums.RecipientType;
import jakarta.persistence.*;
import java.time.Instant;

/** Table notification_templates (notification-service.md s4.1). Versioned by row. */
@Entity
@Table(name = "notification_templates")
public class NotificationTemplate {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "template_code", nullable = false, updatable = false, length = 64)
    private String templateCode;
    @Column(name = "event_type", nullable = false, updatable = false, length = 64)
    private String eventType;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 12)
    private Channel channel = Channel.EMAIL;
    @Enumerated(EnumType.STRING)
    @Column(name = "recipient_type", nullable = false, updatable = false, length = 12)
    private RecipientType recipientType;
    @Column(name = "subject_template", nullable = false, length = 200)
    private String subjectTemplate;
    @Column(name = "body_template", nullable = false, columnDefinition = "text")
    private String bodyTemplate;
    @Column(nullable = false, updatable = false, length = 10)
    private String locale = "en-IN";
    @Column(nullable = false)
    private int version = 1;
    @Column(name = "is_active", nullable = false)
    private boolean active = true;
    @Column(length = 255)
    private String description;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist void onCreate() { Instant n = Instant.now(); createdAt = n; updatedAt = n; }
    @PreUpdate void onUpdate() { updatedAt = Instant.now(); }

    public Long getId() { return id; }
    public String getTemplateCode() { return templateCode; }
    public void setTemplateCode(String v) { this.templateCode = v; }
    public String getEventType() { return eventType; }
    public void setEventType(String v) { this.eventType = v; }
    public Channel getChannel() { return channel; }
    public void setChannel(Channel v) { this.channel = v; }
    public RecipientType getRecipientType() { return recipientType; }
    public void setRecipientType(RecipientType v) { this.recipientType = v; }
    public String getSubjectTemplate() { return subjectTemplate; }
    public void setSubjectTemplate(String v) { this.subjectTemplate = v; }
    public String getBodyTemplate() { return bodyTemplate; }
    public void setBodyTemplate(String v) { this.bodyTemplate = v; }
    public String getLocale() { return locale; }
    public void setLocale(String v) { this.locale = v; }
    public int getVersion() { return version; }
    public void setVersion(int v) { this.version = v; }
    public boolean isActive() { return active; }
    public void setActive(boolean v) { this.active = v; }
    public String getDescription() { return description; }
    public void setDescription(String v) { this.description = v; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
