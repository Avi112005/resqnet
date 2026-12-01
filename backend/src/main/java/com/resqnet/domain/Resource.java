package com.resqnet.domain;

import jakarta.persistence.*;

/**
 * A relief resource held in the warehouse (table "resources").
 * The recommendation rate is configurable by administrators (report Table 4.2):
 * suggested quantity = ceil(people affected x rate per person x severity multiplier), at least the minimum.
 */
@Entity
@Table(name = "resources")
public class Resource {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(name = "resource_type", nullable = false, unique = true, length = 40)
    public String resourceType;

    @Column(name = "total_quantity", nullable = false)
    public int totalQuantity;

    @Column(name = "available_quantity", nullable = false)
    public int availableQuantity;

    @Column(name = "rate_per_person", nullable = false)
    public double ratePerPerson;

    @Column(name = "min_quantity", nullable = false)
    public int minQuantity;

    @Column(name = "sort_order", nullable = false)
    public int sortOrder;

    protected Resource() {
    }

    public Resource(String resourceType, int quantity, double ratePerPerson, int minQuantity, int sortOrder) {
        this.resourceType = resourceType;
        this.totalQuantity = quantity;
        this.availableQuantity = quantity;
        this.ratePerPerson = ratePerPerson;
        this.minQuantity = minQuantity;
        this.sortOrder = sortOrder;
    }
}
