package com.resqnet.domain;

import jakarta.persistence.*;

/** A district with its location risk score (1 = low .. 5 = very high), used as a model feature. */
@Entity
@Table(name = "districts")
public class District {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(nullable = false, unique = true, length = 60)
    public String name;

    /** Short code shown on the dashboard district grid, e.g. VAD. */
    @Column(nullable = false, unique = true, length = 3)
    public String code;

    @Column(name = "risk_score", nullable = false)
    public int riskScore;

    /** Position on the dashboard's schematic state grid (1-based). */
    @Column(name = "grid_row", nullable = false)
    public int gridRow;

    @Column(name = "grid_col", nullable = false)
    public int gridCol;

    protected District() {
    }

    public District(String name, String code, int riskScore, int gridRow, int gridCol) {
        this.name = name;
        this.code = code;
        this.riskScore = riskScore;
        this.gridRow = gridRow;
        this.gridCol = gridCol;
    }
}
