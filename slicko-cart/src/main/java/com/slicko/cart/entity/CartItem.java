
package com.slicko.cart.entity;

import com.slicko.cart.enums.AvailabilityStatus;
import com.slicko.cart.enums.ValidationStatus;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(
    name = "cart_items",
    uniqueConstraints = {
        @UniqueConstraint(
            name = "uq_cart_items_cart_sku",
            columnNames = {"cart_id", "sku"}
        )
    },
    indexes = {
        @Index(
            name = "ix_cart_items_seller",
            columnList = "seller_id"
        ),
        @Index(
            name = "ix_cart_items_product",
            columnList = "product_id"
        )
    }
)
public class CartItem {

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

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "cart_id", nullable = false)
    private Cart cart;

    @Column(name = "sku", nullable = false, length = 64)
    private String sku;

    @Column(name = "product_id", nullable = false)
    private UUID productId;

    @Column(name = "variant_id")
    private UUID variantId;

    @Column(name = "seller_id", nullable = false)
    private UUID sellerId;

    @Column(
        name = "product_name_cached",
        nullable = false,
        length = 200
    )
    private String productNameCached;

    @Column(name = "variant_name_cached", length = 120)
    private String variantNameCached;

    @Column(name = "image_key_cached", length = 512)
    private String imageKeyCached;

    @Column(name = "unit_price_paise", nullable = false)
    private Long unitPricePaise;

    @Column(name = "mrp_paise")
    private Long mrpPaise;

    @Column(name = "currency", nullable = false, length = 3)
    private String currency = "INR";

    @Column(name = "price_captured_at", nullable = false)
    private Instant priceCapturedAt;

    @Column(name = "quantity", nullable = false)
    private Integer quantity = 1;

    @Enumerated(EnumType.STRING)
    @Column(
        name = "availability_status",
        nullable = false,
        length = 16
    )
    private AvailabilityStatus availabilityStatus =
        AvailabilityStatus.UNKNOWN;

    @Enumerated(EnumType.STRING)
    @Column(
        name = "validation_status",
        nullable = false,
        length = 24
    )
    private ValidationStatus validationStatus =
        ValidationStatus.VALID;

    @Column(
        name = "added_at",
        nullable = false,
        updatable = false
    )
    private Instant addedAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected CartItem() {
    }

    public CartItem(
        String sku,
        UUID productId,
        UUID variantId,
        UUID sellerId,
        String productNameCached,
        String variantNameCached,
        String imageKeyCached,
        Long unitPricePaise,
        Long mrpPaise,
        Integer quantity
    ) {

        this.publicId = UUID.randomUUID();
        this.sku = sku;
        this.productId = productId;
        this.variantId = variantId;
        this.sellerId = sellerId;
        this.productNameCached = productNameCached;
        this.variantNameCached = variantNameCached;
        this.imageKeyCached = imageKeyCached;
        this.unitPricePaise = unitPricePaise;
        this.mrpPaise = mrpPaise;
        this.quantity = quantity;
        this.currency = "INR";
        this.priceCapturedAt = Instant.now();
        this.availabilityStatus = AvailabilityStatus.UNKNOWN;
        this.validationStatus = ValidationStatus.VALID;
    }

    @PrePersist
    protected void onCreate() {

        Instant now = Instant.now();

        if (publicId == null) {
            publicId = UUID.randomUUID();
        }

        if (addedAt == null) {
            addedAt = now;
        }

        if (priceCapturedAt == null) {
            priceCapturedAt = now;
        }

        if (updatedAt == null) {
            updatedAt = now;
        }
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = Instant.now();
    }

    public void updateQuantity(Integer quantity) {

        if (quantity == null || quantity < 1 || quantity > 10) {
            throw new IllegalArgumentException(
                "Quantity must be between 1 and 10"
            );
        }

        this.quantity = quantity;
    }

    public void updatePrice(
        Long unitPricePaise,
        Long mrpPaise
    ) {

        if (unitPricePaise == null || unitPricePaise <= 0) {
            throw new IllegalArgumentException(
                "Unit price must be greater than zero"
            );
        }

        this.unitPricePaise = unitPricePaise;
        this.mrpPaise = mrpPaise;
        this.priceCapturedAt = Instant.now();
    }

    public Long getLineTotalPaise() {
        return Math.multiplyExact(
            unitPricePaise,
            quantity.longValue()
        );
    }

    public Long getId() {
        return id;
    }

    public UUID getPublicId() {
        return publicId;
    }

    public Cart getCart() {
        return cart;
    }

    public void setCart(Cart cart) {
        this.cart = cart;
    }

    public String getSku() {
        return sku;
    }

    public UUID getProductId() {
        return productId;
    }

    public UUID getVariantId() {
        return variantId;
    }

    public UUID getSellerId() {
        return sellerId;
    }

    public String getProductNameCached() {
        return productNameCached;
    }

    public String getVariantNameCached() {
        return variantNameCached;
    }

    public String getImageKeyCached() {
        return imageKeyCached;
    }

    public Long getUnitPricePaise() {
        return unitPricePaise;
    }

    public Long getMrpPaise() {
        return mrpPaise;
    }

    public String getCurrency() {
        return currency;
    }

    public Instant getPriceCapturedAt() {
        return priceCapturedAt;
    }

    public Integer getQuantity() {
        return quantity;
    }

    public AvailabilityStatus getAvailabilityStatus() {
        return availabilityStatus;
    }

    public void setAvailabilityStatus(
        AvailabilityStatus availabilityStatus
    ) {
        this.availabilityStatus = availabilityStatus;
    }

    public ValidationStatus getValidationStatus() {
        return validationStatus;
    }

    public void setValidationStatus(
        ValidationStatus validationStatus
    ) {
        this.validationStatus = validationStatus;
    }

    public Instant getAddedAt() {
        return addedAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
