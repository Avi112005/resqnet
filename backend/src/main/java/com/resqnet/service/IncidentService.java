package com.resqnet.service;

import com.resqnet.ai.AiClient;
import com.resqnet.domain.AppUser;
import com.resqnet.domain.District;
import com.resqnet.domain.Incident;
import com.resqnet.domain.IncidentUpdate;
import com.resqnet.domain.Repositories.DistrictRepository;
import com.resqnet.domain.Repositories.IncidentRepository;
import com.resqnet.domain.Repositories.IncidentUpdateRepository;
import com.resqnet.domain.Repositories.ResourceRepository;
import com.resqnet.domain.Repositories.SeverityRepository;
import com.resqnet.domain.SeverityLevel;
import com.resqnet.web.ApiException;
import com.resqnet.web.Dtos.IncidentRequest;
import java.text.NumberFormat;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Incident reporting, updates, AI prioritisation and resolution. */
@Service
public class IncidentService {
    /** Queue order: most urgent priority first, then the most people affected, then the newest. */
    public static final Comparator<Incident> QUEUE_ORDER = Comparator.comparing((Incident i) -> i.priority)
            .thenComparing(i -> -i.peopleAffected).thenComparing(i -> i.createdAt, Comparator.reverseOrder());

    private final IncidentRepository incidents;
    private final IncidentUpdateRepository updates;
    private final DistrictRepository districts;
    private final SeverityRepository severities;
    private final ResourceRepository resources;
    private final AiClient ai;

    public IncidentService(IncidentRepository incidents, IncidentUpdateRepository updates, DistrictRepository districts,
                           SeverityRepository severities, ResourceRepository resources, AiClient ai) {
        this.incidents = incidents;
        this.updates = updates;
        this.districts = districts;
        this.severities = severities;
        this.resources = resources;
        this.ai = ai;
    }

    /** status = ACTIVE, RESOLVED or ALL; district = a district name, or null/blank for all districts. */
    @Transactional(readOnly = true)
    public List<Incident> list(String status, String district) {
        List<Incident> list = switch (status.toUpperCase()) {
            case "ALL" -> incidents.findAll();
            case "ACTIVE", "RESOLVED" -> incidents.findByStatus(Incident.Status.valueOf(status.toUpperCase()));
            default -> throw new ApiException(HttpStatus.BAD_REQUEST, "status must be ACTIVE, RESOLVED or ALL.");
        };
        return list.stream()
                .filter(i -> district == null || district.isBlank() || i.district.equals(district.trim()))
                .sorted(QUEUE_ORDER).toList();
    }

    @Transactional(readOnly = true)
    public Incident get(long id) {
        return incidents.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Incident INC-" + id + " was not found."));
    }

    /** Stores a new report. The AI service predicts its priority and the resources it needs. */
    @Transactional
    public Incident create(IncidentRequest req, String reportedBy, Instant createdAt) {
        Incident i = new Incident();
        apply(i, req);
        i.reportedBy = reportedBy;
        i.createdAt = createdAt;
        assess(i);
        return incidents.save(i);
    }

    /**
     * Updates an active report when the situation changes (e.g. more people affected). The AI assesses it again
     * with the current settings, and the change is recorded. Administrators can update any report; field
     * workers only the reports they submitted.
     */
    @Transactional
    public Incident update(long id, IncidentRequest req, String by, AppUser.Role role) {
        Incident i = get(id);
        if (i.status != Incident.Status.ACTIVE) throw new ApiException(HttpStatus.CONFLICT, "A resolved incident cannot be changed.");
        if (role != AppUser.Role.ADMIN && !i.reportedBy.equals(by))
            throw new ApiException(HttpStatus.FORBIDDEN, "You can only update reports you submitted.");

        String before = i.priority;
        List<String> changes = new ArrayList<>();
        diff(changes, "District", i.district, req.district().trim());
        diff(changes, "Area", i.area, com.resqnet.security.TextSanitizer.line(req.area()));
        diff(changes, "Disaster type", i.disasterType, req.disasterType());
        diff(changes, "Severity", i.severity, req.severity());
        if (i.peopleAffected != req.peopleAffected())
            changes.add("People affected " + fmt(i.peopleAffected) + " → " + fmt(req.peopleAffected()));
        String notes = req.notes() == null ? "" : com.resqnet.security.TextSanitizer.multiline(req.notes());
        if (!Objects.equals(i.notes == null ? "" : i.notes, notes)) changes.add("Notes updated");
        if (changes.isEmpty()) throw new ApiException(HttpStatus.BAD_REQUEST, "Nothing was changed.");

        if (i.verifiedBy != null) changes.add("Verified priority cleared (the report changed, so the AI assessed it again)");
        apply(i, req);
        assess(i);
        i.updatedAt = Instant.now();
        updates.save(new IncidentUpdate(i, i.updatedAt, by, String.join("; ", changes), before, i.priority));
        return i;
    }

    /**
     * An administrator confirms the AI's priority or corrects it (a reason is required for a correction).
     * Verified incidents are the training data for the next model version. Works for resolved incidents too,
     * because the final outcome is often the best judge of the right priority.
     */
    @Transactional
    public Incident verifyPriority(long id, String priority, String reason, String by) {
        Incident i = get(id);
        String note = reason == null ? "" : com.resqnet.security.TextSanitizer.line(reason);
        boolean correction = !priority.equals(i.aiPriority);
        if (correction && note.isEmpty())
            throw new ApiException(HttpStatus.BAD_REQUEST, "Give a reason when you change the AI's priority.");
        String before = i.priority;
        i.priority = priority;
        i.verifiedBy = by;
        i.verifiedAt = Instant.now();
        i.verificationReason = note.isEmpty() ? null : note;
        String text = correction
                ? "Priority corrected by administrator: AI said " + i.aiPriority + ", set to " + priority + " — " + note
                : "AI priority " + priority + " confirmed by administrator" + (note.isEmpty() ? "" : " — " + note);
        updates.save(new IncidentUpdate(i, i.verifiedAt, by, text, before, priority));
        return i;
    }

    /** Incidents with a verified priority (training data for retraining). */
    @Transactional(readOnly = true)
    public List<Incident> verified() {
        return incidents.findAll().stream().filter(i -> i.verifiedBy != null).toList();
    }

    @Transactional(readOnly = true)
    public List<IncidentUpdate> history(long id) {
        get(id);
        return updates.findByIncidentIdOrderByUpdatedAtDescIdDesc(id);
    }

    @Transactional
    public Incident resolve(long id, String by) {
        Incident i = get(id);
        if (i.status == Incident.Status.RESOLVED) throw new ApiException(HttpStatus.CONFLICT, "This incident is already resolved.");
        i.status = Incident.Status.RESOLVED;
        i.resolvedAt = Instant.now();
        i.resolvedBy = by;
        return i;
    }

    /** Priority and resource preview for the report form, without saving anything. */
    @Transactional(readOnly = true)
    public AiClient.Prediction preview(String districtName, String type, String severityName, int people) {
        District d = district(districtName);
        SeverityLevel s = severity(severityName);
        return ai.predict(type, s.name, people, d.riskScore, s.multiplier, resources.findAllByOrderBySortOrderAscIdAsc());
    }

    // ---- helpers

    private void apply(Incident i, IncidentRequest req) {
        District district = district(req.district());
        SeverityLevel severity = severity(req.severity());
        i.district = district.name;
        i.area = required(com.resqnet.security.TextSanitizer.line(req.area()), "Area");
        i.location = i.district + " – " + i.area;
        i.disasterType = req.disasterType();
        i.severity = severity.name;
        i.severityMultiplier = severity.multiplier;
        i.peopleAffected = req.peopleAffected();
        i.locationRisk = district.riskScore;
        i.notes = req.notes() == null ? "" : com.resqnet.security.TextSanitizer.multiline(req.notes());
    }

    private static String required(String value, String label) {
        if (value == null || value.isEmpty()) throw new ApiException(HttpStatus.BAD_REQUEST, label + " is required.");
        return value;
    }

    /** Asks the AI service for the priority and recommended resources, using the current settings. */
    private void assess(Incident i) {
        AiClient.Prediction p = ai.predict(i.disasterType, i.severity, i.peopleAffected, i.locationRisk,
                i.severityMultiplier, resources.findAllByOrderBySortOrderAscIdAsc());
        i.priority = p.priority();
        i.aiPriority = p.priority();
        i.verifiedBy = null;
        i.verifiedAt = null;
        i.verificationReason = null;
        i.probP1 = p.p1();
        i.probP2 = p.p2();
        i.probP3 = p.p3();
        i.predictionSource = p.source();
        i.recommended.clear();
        i.recommended.putAll(p.recommended());
    }

    private static void diff(List<String> out, String label, String a, String b) {
        if (!Objects.equals(a, b)) out.add(label + " " + a + " → " + b);
    }

    private static String fmt(int n) {
        return NumberFormat.getIntegerInstance(Locale.forLanguageTag("en-IN")).format(n);
    }

    private District district(String name) {
        return districts.findByName(name == null ? "" : name.trim())
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "Unknown district: " + name));
    }

    private SeverityLevel severity(String name) {
        return severities.findByName(name)
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "Unknown severity: " + name));
    }
}
