
package com.slicko.cart.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(
    name = "wishlist_items",
    uniqueConstraints = {
        @UniqueConstraint(
            name = "uk_wishlist_customer_sku",
            columnNames = {"customer_auth_user_id", "sku"}
        )
    },
    indexes = {
        @Index(
            name = "idx_wishlist_customer",
            columnList = "customer_auth_user_id"
        )
    }
)
public class WishlistItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(
        name = "public_id",
        nullable = false,
        unique = true,
        updatable = false
    )
    private UUID publicId;

    @Column(
        name = "customer_auth_user_id",
        nullable = false,
        updatable = false
    )
    private UUID customerAuthUserId;

    @Column(
        name = "sku",
        nullable = false,
        length = 100
    )
    private String sku;

    @Column(
        name = "note",
        length = 500
    )
    private String note;

    @Column(
        name = "created_at",
        nullable = false,
        updatable = false
    )
    private Instant createdAt;

    protected WishlistItem() {
    }

    public WishlistItem(
        UUID customerAuthUserId,
        String sku,
        String note) {

        this.customerAuthUserId = customerAuthUserId;
        this.sku = sku;
        this.note = note;
    }

    @PrePersist
    protected void onCreate() {

        if (publicId == null) {
            publicId = UUID.randomUUID();
        }

        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }

    public Long getId() {
        return id;
    }

    public UUID getPublicId() {
        return publicId;
    }

    public UUID getCustomerAuthUserId() {
        return customerAuthUserId;
    }

    public String getSku() {
        return sku;
    }

    public String getNote() {
        return note;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void updateNote(String note) {
        this.note = note;
    }
}
