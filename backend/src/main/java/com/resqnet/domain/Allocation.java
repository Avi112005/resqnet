package com.resqnet.domain;

import jakarta.persistence.*;
import java.time.Instant;

/** Resources sent to an incident; every row is part of the audit trail (table "allocations"). */
@Entity
@Table(name = "allocations")
public class Allocation {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @ManyToOne(optional = false) @JoinColumn(name = "incident_id")
    public Incident incident;

    @ManyToOne(optional = false) @JoinColumn(name = "resource_id")
    public Resource resource;

    @Column(name = "quantity_allocated", nullable = false)
    public int quantity;

    @Column(name = "allocated_at", nullable = false)
    public Instant allocatedAt;

    @Column(name = "allocated_by", nullable = false, length = 50)
    public String allocatedBy;

    protected Allocation() {
    }

    public Allocation(Incident incident, Resource resource, int quantity, Instant allocatedAt, String allocatedBy) {
        this.incident = incident;
        this.resource = resource;
        this.quantity = quantity;
        this.allocatedAt = allocatedAt;
        this.allocatedBy = allocatedBy;
    }
}
