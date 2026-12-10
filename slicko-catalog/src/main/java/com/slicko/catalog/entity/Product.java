
package com.slicko.catalog.entity;

import com.slicko.catalog.enums.ProductStatus;

import jakarta.persistence.*;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

@Entity
@Table(
    name = "products",
    uniqueConstraints = {
        @UniqueConstraint(
            name = "uk_products_public_id",
            columnNames = "public_id"
        ),
        @UniqueConstraint(
            name = "uk_products_slug",
            columnNames = "slug"
        )
    },
    indexes = {
        @Index(
            name = "ix_products_seller_status",
            columnList = "seller_id, status"
        ),
        @Index(
            name = "ix_products_category_status",
            columnList = "category_id, status"
        )
    }
)
public class Product {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "public_id", nullable = false, updatable = false)
    private UUID publicId;

    @Column(name = "seller_id", nullable = false, updatable = false)
    private UUID sellerId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id", nullable = false)
    private Category category;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "brand_id")
    private Brand brand;

    @Column(nullable = false, length = 200)
    private String name;

    @Column(nullable = false, length = 220)
    private String slug;

    @Column(columnDefinition = "text")
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private ProductStatus status = ProductStatus.DRAFT;

    @Column(name = "tax_rate_bps", nullable = false)
    private Integer taxRateBps = 0;

    @Column(name = "tax_code", length = 20)
    private String taxCode;

    @Column(name = "min_price_paise")
    private Long minPricePaise;

    @Column(name = "max_price_paise")
    private Long maxPricePaise;

    @Column(name = "published_at")
    private OffsetDateTime publishedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    @Version
    private Long version;

    protected Product() {
        // Required by JPA
    }

    @PrePersist
    protected void onCreate() {

        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);

        if (publicId == null) {
            publicId = UUID.randomUUID();
        }

        createdAt = now;
        updatedAt = now;

        if (status == null) {
            status = ProductStatus.DRAFT;
        }

        if (taxRateBps == null) {
            taxRateBps = 0;
        }
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = OffsetDateTime.now(ZoneOffset.UTC);
    }

    public Long getId() {
        return id;
    }

    public UUID getPublicId() {
        return publicId;
    }

    public UUID getSellerId() {
        return sellerId;
    }

    public void setSellerId(UUID sellerId) {
        this.sellerId = sellerId;
    }

    public Category getCategory() {
        return category;
    }

    public void setCategory(Category category) {
        this.category = category;
    }

    public Brand getBrand() {
        return brand;
    }

    public void setBrand(Brand brand) {
        this.brand = brand;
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

    public ProductStatus getStatus() {
        return status;
    }

    public void setStatus(ProductStatus status) {
        this.status = status;
    }

    public Integer getTaxRateBps() {
        return taxRateBps;
    }

    public void setTaxRateBps(Integer taxRateBps) {
        this.taxRateBps = taxRateBps;
    }

    public String getTaxCode() {
        return taxCode;
    }

    public void setTaxCode(String taxCode) {
        this.taxCode = taxCode;
    }

    public Long getMinPricePaise() {
        return minPricePaise;
    }

    public void setMinPricePaise(Long minPricePaise) {
        this.minPricePaise = minPricePaise;
    }

    public Long getMaxPricePaise() {
        return maxPricePaise;
    }

    public void setMaxPricePaise(Long maxPricePaise) {
        this.maxPricePaise = maxPricePaise;
    }

    public OffsetDateTime getPublishedAt() {
        return publishedAt;
    }

    public void setPublishedAt(OffsetDateTime publishedAt) {
        this.publishedAt = publishedAt;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }

    public Long getVersion() {
        return version;
    }
}
