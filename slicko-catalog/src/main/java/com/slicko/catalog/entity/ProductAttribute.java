
package com.slicko.catalog.entity;

import com.slicko.catalog.enums.AttributeType;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.util.UUID;

@Entity
@Table(
    name = "product_attributes",
    uniqueConstraints = {
        @UniqueConstraint(
            name = "uk_product_attributes_public_id",
            columnNames = "public_id"
        ),
        @UniqueConstraint(
            name = "uk_product_attributes_code",
            columnNames = "code"
        )
    },
    indexes = {
        @Index(
            name = "ix_product_attributes_category",
            columnList = "category_id"
        ),
        @Index(
            name = "ix_product_attributes_filterable",
            columnList = "is_filterable"
        )
    }
)
public class ProductAttribute {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(
        name = "public_id",
        nullable = false,
        updatable = false
    )
    private UUID publicId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "category_id")
    private Category category;

    @Column(
        name = "name",
        nullable = false,
        length = 80
    )
    private String name;

    @Column(
        name = "code",
        nullable = false,
        length = 80
    )
    private String code;

    @Enumerated(EnumType.STRING)
    @Column(
        name = "data_type",
        nullable = false,
        length = 16
    )
    private AttributeType dataType;

    @Column(
        name = "is_filterable",
        nullable = false
    )
    private boolean filterable = false;

    public ProductAttribute() {
    }

    @PrePersist
    protected void onCreate() {
        if (publicId == null) {
            publicId = UUID.randomUUID();
        }
    }

    public Long getId() {
        return id;
    }

    public UUID getPublicId() {
        return publicId;
    }

    public Category getCategory() {
        return category;
    }

    public void setCategory(Category category) {
        this.category = category;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public AttributeType getDataType() {
        return dataType;
    }

    public void setDataType(AttributeType dataType) {
        this.dataType = dataType;
    }

    public boolean isFilterable() {
        return filterable;
    }

    public void setFilterable(boolean filterable) {
        this.filterable = filterable;
    }
}
