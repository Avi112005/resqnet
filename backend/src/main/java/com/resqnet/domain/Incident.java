package com.resqnet.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/** A reported disaster incident with its AI-predicted priority (table "incidents"). */
@Entity
@Table(name = "incidents")
public class Incident {
    public enum Status { ACTIVE, RESOLVED }

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "incident_seq")
    @SequenceGenerator(name = "incident_seq", sequenceName = "incident_seq", initialValue = 1035, allocationSize = 1)
    public Long id;

    @Column(nullable = false, length = 60)  public String district;
    @Column(nullable = false, length = 80)  public String area;
    @Column(nullable = false, length = 150) public String location;          // "District – Area"
    @Column(name = "disaster_type", nullable = false, length = 30) public String disasterType;
    @Column(nullable = false, length = 10)  public String severity;          // Low / Medium / High
    @Column(name = "people_affected", nullable = false) public int peopleAffected;
    @Column(name = "location_risk_score", nullable = false) public int locationRisk;

    /** Priority in use: the AI's prediction, or the administrator's verified priority if one was set. */
    @Column(name = "priority_level", length = 2) public String priority;      // P1 / P2 / P3
    /** What the AI predicted, kept even when an administrator changes the priority. */
    @Column(name = "ai_priority", length = 2) public String aiPriority;
    /** Set when an administrator confirms or corrects the priority; such incidents become training data. */
    @Column(name = "verified_by", length = 50) public String verifiedBy;
    @Column(name = "verified_at") public java.time.Instant verifiedAt;
    @Column(name = "verification_reason", length = 300) public String verificationReason;
    @Column(name = "prob_p1") public double probP1;
    @Column(name = "prob_p2") public double probP2;
    @Column(name = "prob_p3") public double probP3;
    @Column(name = "prediction_source", length = 80) public String predictionSource;

    /** Severity multiplier in force when the incident was reported (kept so old records stay accurate). */
    @Column(name = "severity_multiplier", nullable = false) public double severityMultiplier;

    /** Resource quantities recommended by the AI service when the incident was reported (resource type -> quantity). */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "incident_recommendations", joinColumns = @JoinColumn(name = "incident_id"))
    @MapKeyColumn(name = "resource_type", length = 40)
    @Column(name = "quantity")
    public Map<String, Integer> recommended = new LinkedHashMap<>();

    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 10)
    public Status status = Status.ACTIVE;

    @Column(length = 500) public String notes;
    @Column(name = "reported_by", nullable = false, length = 50) public String reportedBy;
    @Column(name = "created_at", nullable = false) public Instant createdAt;
    @Column(name = "resolved_at") public Instant resolvedAt;
    @Column(name = "resolved_by", length = 50) public String resolvedBy;
    @Column(name = "updated_at") public Instant updatedAt;   // last change to the report, if any
}
