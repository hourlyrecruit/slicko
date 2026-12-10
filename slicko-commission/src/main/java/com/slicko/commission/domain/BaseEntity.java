package com.slicko.commission.domain;

import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import lombok.Getter;
import org.hibernate.Hibernate;

/**
 * Internal primary key shared by every table (BIGINT GENERATED ALWAYS AS IDENTITY).
 * The id is never exposed in an API or event: the outside world sees public_id or a business number.
 */
@Getter
@MappedSuperclass
public abstract class BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Two entities are equal only when they are the same row. Unsaved entities are equal to themselves only. */
    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (other == null || Hibernate.getClass(this) != Hibernate.getClass(other)) return false;
        Long otherId = ((BaseEntity) other).id;
        return id != null && id.equals(otherId);
    }

    @Override
    public int hashCode() { return Hibernate.getClass(this).hashCode(); }
}
