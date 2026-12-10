package com.slicko.shipping.entity;

import jakarta.persistence.*;
import java.time.Instant;

/** Table serviceable_pincodes (shipping-service.md s4.4). Reference data; no COD column by design. */
@Entity
@Table(name = "serviceable_pincodes")
public class ServiceablePincode {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "postal_code", nullable = false, unique = true, length = 10)
    private String postalCode;
    @Column(length = 80)
    private String region;
    @Column(length = 80)
    private String state;
    @Column(name = "is_serviceable", nullable = false)
    private boolean serviceable = true;
    @Column(name = "expected_min_days", nullable = false)
    private int expectedMinDays = 3;
    @Column(name = "expected_max_days", nullable = false)
    private int expectedMaxDays = 7;
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist @PreUpdate void touch() { updatedAt = Instant.now(); }

    public Long getId() { return id; }
    public String getPostalCode() { return postalCode; }
    public void setPostalCode(String v) { this.postalCode = v; }
    public String getRegion() { return region; }
    public void setRegion(String v) { this.region = v; }
    public String getState() { return state; }
    public void setState(String v) { this.state = v; }
    public boolean isServiceable() { return serviceable; }
    public void setServiceable(boolean v) { this.serviceable = v; }
    public int getExpectedMinDays() { return expectedMinDays; }
    public void setExpectedMinDays(int v) { this.expectedMinDays = v; }
    public int getExpectedMaxDays() { return expectedMaxDays; }
    public void setExpectedMaxDays(int v) { this.expectedMaxDays = v; }
    public Instant getUpdatedAt() { return updatedAt; }
}
