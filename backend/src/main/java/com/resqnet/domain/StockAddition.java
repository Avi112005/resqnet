package com.resqnet.domain;

import jakarta.persistence.*;
import java.time.Instant;

/** Stock added to the warehouse; logged for the inventory history (table "stock_additions"). */
@Entity
@Table(name = "stock_additions")
public class StockAddition {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @ManyToOne(optional = false) @JoinColumn(name = "resource_id")
    public Resource resource;

    @Column(nullable = false)
    public int quantity;

    @Column(name = "added_at", nullable = false)
    public Instant addedAt;

    @Column(name = "added_by", nullable = false, length = 50)
    public String addedBy;

    protected StockAddition() {
    }

    public StockAddition(Resource resource, int quantity, Instant addedAt, String addedBy) {
        this.resource = resource;
        this.quantity = quantity;
        this.addedAt = addedAt;
        this.addedBy = addedBy;
    }
}
