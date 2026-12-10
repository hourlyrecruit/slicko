
package com.slicko.catalog.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

@Entity
@Table(
    name = "categories",
    uniqueConstraints = {
        @UniqueConstraint(
            name = "uk_categories_public_id",
            columnNames = "public_id"
        ),
        @UniqueConstraint(
            name = "uk_categories_slug",
            columnNames = "slug"
        )
    }
)
public class Category {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(
        name = "public_id",
        nullable = false,
        updatable = false
    )
    private UUID publicId;

    // Parent category for hierarchical structure.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "parent_id")
    private Category parent;

    @Column(
        name = "name",
        nullable = false,
        length = 80
    )
    private String name;

    @Column(
        name = "slug",
        nullable = false,
        length = 100
    )
    private String slug;

    @Column(name = "description", length = 500)
    private String description;

    // Category hierarchy depth: 1, 2 or 3.
    @Column(name = "depth", nullable = false)
    private Integer depth = 1;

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
    protected Category() {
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

    public Category getParent() {
        return parent;
    }

    public void setParent(Category parent) {
        this.parent = parent;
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

    public Integer getDepth() {
        return depth;
    }

    public void setDepth(Integer depth) {
        this.depth = depth;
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
