
package com.slicko.catalog.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

@Entity
@Table(
    name = "brands",
    uniqueConstraints = {
        @UniqueConstraint(
            name = "uk_brands_public_id",
            columnNames = "public_id"
        ),
        @UniqueConstraint(
            name = "uk_brands_name",
            columnNames = "name"
        ),
        @UniqueConstraint(
            name = "uk_brands_slug",
            columnNames = "slug"
        )
    }
)
public class Brand {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(
        name = "public_id",
        nullable = false,
        updatable = false
    )
    private UUID publicId;

    @Column(
        name = "name",
        nullable = false,
        length = 80
    )
    private String name;

    @Column(
        name = "slug",
        nullable = false,
        length = 120
    )
    private String slug;

    @Column(name = "description", length = 500)
    private String description;

    @Column(name = "logo_key", length = 512)
    private String logoKey;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    @Column(
        name = "created_at",
        nullable = false,
        updatable = false
    )
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    // JPA no-argument constructor.
    protected Brand() {
    }

    // Initialize UUID and timestamps before inserting.
    @PrePersist
    protected void onCreate() {

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);

        if (publicId == null) {
            publicId = UUID.randomUUID();
        }

        if (createdAt == null) {
            createdAt = now;
        }

        updatedAt = now;
    }

    // Update timestamp before updating the entity.
    @PreUpdate
    protected void onUpdate() {
        updatedAt = OffsetDateTime.now(ZoneOffset.UTC);
    }

    // Getters and Setters.

    public Long getId() {
        return id;
    }

    public UUID getPublicId() {
        return publicId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getSlug() {
        return slug;
    }

    public void setSlug(String slug) {
        this.slug = slug;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getLogoKey() {
        return logoKey;
    }

    public void setLogoKey(String logoKey) {
        this.logoKey = logoKey;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }
}
