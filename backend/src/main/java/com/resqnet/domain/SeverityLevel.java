package com.resqnet.domain;

import jakarta.persistence.*;

/** A severity level and its multiplier for the resource recommendation (configurable, report Table 4.2). */
@Entity
@Table(name = "severity_levels")
public class SeverityLevel {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(nullable = false, unique = true, length = 10)
    public String name;         // Low / Medium / High (the model's severity feature)

    @Column(name = "severity_rank", nullable = false)
    public int rank;            // 1 = Low, 2 = Medium, 3 = High

    @Column(nullable = false)
    public double multiplier;

    protected SeverityLevel() {
    }

    public SeverityLevel(String name, int rank, double multiplier) {
        this.name = name;
        this.rank = rank;
        this.multiplier = multiplier;
    }
}
