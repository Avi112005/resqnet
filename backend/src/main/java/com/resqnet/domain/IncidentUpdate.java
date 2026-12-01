package com.resqnet.domain;

import jakarta.persistence.*;
import java.time.Instant;

/** One change to an incident report: what changed, who changed it, and the priority before and after. */
@Entity
@Table(name = "incident_updates")
public class IncidentUpdate {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @ManyToOne(optional = false) @JoinColumn(name = "incident_id")
    public Incident incident;

    @Column(name = "updated_at", nullable = false)
    public Instant updatedAt;

    @Column(name = "updated_by", nullable = false, length = 50)
    public String updatedBy;

    /** e.g. "People affected 1,200 → 3,000; Severity Medium → High" */
    @Column(nullable = false, length = 1000)
    public String changes;

    @Column(name = "priority_before", nullable = false, length = 2)
    public String priorityBefore;

    @Column(name = "priority_after", nullable = false, length = 2)
    public String priorityAfter;

    protected IncidentUpdate() {
    }

    public IncidentUpdate(Incident incident, Instant updatedAt, String updatedBy, String changes,
                          String priorityBefore, String priorityAfter) {
        this.incident = incident;
        this.updatedAt = updatedAt;
        this.updatedBy = updatedBy;
        this.changes = changes;
        this.priorityBefore = priorityBefore;
        this.priorityAfter = priorityAfter;
    }
}
