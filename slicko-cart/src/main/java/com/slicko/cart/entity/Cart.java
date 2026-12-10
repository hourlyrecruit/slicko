package com.slicko.cart.entity;

import com.slicko.cart.enums.CartStatus;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(
    name = "carts",
    indexes = {
        @Index(
            name = "ix_carts_customer",
            columnList = "customer_auth_user_id"
        )
    }
)
public class Cart {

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
        nullable = false
    )
    private UUID customerAuthUserId;

    @Column(
        name = "currency",
        nullable = false,
        length = 3
    )
    private String currency = "INR";

    @Enumerated(EnumType.STRING)
    @Column(
        name = "status",
        nullable = false,
        length = 12
    )
    private CartStatus status = CartStatus.ACTIVE;

    @Column(name = "item_count", nullable = false)
    private Integer itemCount = 0;

    @Column(name = "subtotal_paise", nullable = false)
    private Long subtotalPaise = 0L;

    @Column(name = "last_validated_at")
    private Instant lastValidatedAt;

    @Version
    @Column(name = "version", nullable = false)
    private Long version = 0L;

    @Column(
        name = "created_at",
        nullable = false,
        updatable = false
    )
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @OneToMany(
        mappedBy = "cart",
        cascade = CascadeType.ALL,
        orphanRemoval = true
    )
    @OrderBy("addedAt ASC")
    private List<CartItem> items = new ArrayList<>();

    protected Cart() {
    }

    public Cart(UUID customerAuthUserId) {
        this.customerAuthUserId = customerAuthUserId;
        this.publicId = UUID.randomUUID();
        this.currency = "INR";
        this.status = CartStatus.ACTIVE;
        this.itemCount = 0;
        this.subtotalPaise = 0L;
    }

    @PrePersist
    protected void onCreate() {

        Instant now = Instant.now();

        if (publicId == null) {
            publicId = UUID.randomUUID();
        }

        if (createdAt == null) {
            createdAt = now;
        }

        if (updatedAt == null) {
            updatedAt = now;
        }
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = Instant.now();
    }

    public void addItem(CartItem item) {

        if (item == null) {
            throw new IllegalArgumentException(
                "Cart item cannot be null"
            );
        }

        items.add(item);
        item.setCart(this);
    }

    public void removeItem(CartItem item) {

        if (item != null && items.remove(item)) {
            item.setCart(null);
        }
    }

    public void clearItems() {
        items.clear();
        itemCount = 0;
        subtotalPaise = 0L;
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

    public String getCurrency() {
        return currency;
    }

    public CartStatus getStatus() {
        return status;
    }

    public Integer getItemCount() {
        return itemCount;
    }

    public Long getSubtotalPaise() {
        return subtotalPaise;
    }

    public Instant getLastValidatedAt() {
        return lastValidatedAt;
    }

    public Long getVersion() {
        return version;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public List<CartItem> getItems() {
        return items;
    }

    public void setStatus(CartStatus status) {
        this.status = status;
    }

    public void setItemCount(Integer itemCount) {
        this.itemCount = itemCount;
    }

    public void setSubtotalPaise(Long subtotalPaise) {
        this.subtotalPaise = subtotalPaise;
    }

    public void setLastValidatedAt(Instant lastValidatedAt) {
        this.lastValidatedAt = lastValidatedAt;
    }
}
