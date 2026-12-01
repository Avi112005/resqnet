package com.resqnet.web;

import com.resqnet.ai.AiClient;
import com.resqnet.ai.Rules;
import com.resqnet.domain.AppUser;
import com.resqnet.domain.Repositories.DistrictRepository;
import com.resqnet.domain.Repositories.UserRepository;
import com.resqnet.security.JwtService;
import com.resqnet.service.AdminService;
import com.resqnet.service.IncidentService;
import com.resqnet.service.ReliefService;
import com.resqnet.web.Dtos.*;
import jakarta.validation.Valid;
import java.security.Principal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

/** REST API of ResQNet (report Table 4.3). All endpoints except login and health need a JWT. */
@RestController
@RequestMapping("/api")
public class ApiController {
    private final UserRepository users;
    private final DistrictRepository districts;
    private final PasswordEncoder encoder;
    private final JwtService jwt;
    private final IncidentService incidents;
    private final ReliefService relief;
    private final AdminService admin;
    private final AiClient ai;
    private final com.resqnet.security.LoginThrottle throttle;
    /** Compared against when the username does not exist, so both cases take the same time (no user enumeration). */
    private final String dummyHash;

    public ApiController(UserRepository users, DistrictRepository districts, PasswordEncoder encoder, JwtService jwt,
                         IncidentService incidents, ReliefService relief, AdminService admin, AiClient ai,
                         com.resqnet.security.LoginThrottle throttle) {
        this.users = users;
        this.districts = districts;
        this.encoder = encoder;
        this.jwt = jwt;
        this.incidents = incidents;
        this.relief = relief;
        this.admin = admin;
        this.ai = ai;
        this.throttle = throttle;
        this.dummyHash = encoder.encode("not-a-real-password-" + java.util.UUID.randomUUID());
    }

    // ---------------------------------------------------------------- auth
    @PostMapping("/auth/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest req) {
        String username = req.username().trim();
        long locked = throttle.lockedForMinutes(username);
        if (locked > 0)
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS,
                    "Too many failed sign-in attempts. Try again in " + locked + " minute" + (locked == 1 ? "" : "s") + ".");
        boolean tooLong = req.password().getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72;
        var found = users.findByUsername(username);
        // always run one hash comparison, so a wrong username and a wrong password take the same time
        boolean ok = encoder.matches(tooLong ? "" : req.password(), found.map(x -> x.passwordHash).orElse(dummyHash))
                && found.isPresent() && !tooLong;
        if (!ok) {
            throttle.recordFailure(username);
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Wrong username or password.");
        }
        throttle.recordSuccess(username);
        AppUser u = found.get();
        if (!u.active) throw new ApiException(HttpStatus.FORBIDDEN, "This account is disabled. Contact an administrator.");
        if (req.role() != null && !req.role().isBlank() && !u.role.name().equals(req.role()))
            throw new ApiException(HttpStatus.FORBIDDEN, u.role == AppUser.Role.ADMIN
                    ? "This account is not a field worker account." : "This account is not an administrator account.");
        return new LoginResponse(jwt.issue(u), UserInfo.of(u));
    }

    @GetMapping("/auth/me")
    public UserInfo me(Principal me) {
        return users.findByUsername(me.getName()).map(UserInfo::of)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Please sign in again."));
    }

    /** Changes the caller's password. Earlier tokens stop working, so the response carries a new one. */
    @PostMapping("/auth/change-password")
    public LoginResponse changePassword(@Valid @RequestBody ChangePasswordRequest req, Principal me) {
        AppUser u = admin.changeOwnPassword(me.getName(), req.currentPassword(), req.newPassword());
        return new LoginResponse(jwt.issue(u), UserInfo.of(u));
    }

    @GetMapping("/health")
    public Map<String, String> health() {
        return Map.of("status", "UP");
    }

    /** Reference data for the forms and the dashboard, plus the AI model's details when the service is up. */
    @GetMapping("/meta")
    public MetaResponse meta() {
        return new MetaResponse(Rules.DISASTER_TYPES,
                admin.severities().stream().map(SeverityResponse::of).toList(),
                districts.findAllByOrderByNameAsc().stream().map(DistrictResponse::of).toList(),
                ai.modelInfo());
    }

    // ---------------------------------------------------------------- incidents
    @GetMapping("/incidents")
    public List<IncidentResponse> listIncidents(@RequestParam(defaultValue = "ACTIVE") String status,
                                                @RequestParam(required = false) String district) {
        return incidents.list(status, district).stream().map(IncidentResponse::of).toList();
    }

    @GetMapping("/incidents/{id}")
    public IncidentResponse getIncident(@PathVariable long id) {
        return IncidentResponse.of(incidents.get(id));
    }

    @PostMapping("/incidents")
    @ResponseStatus(HttpStatus.CREATED)
    public IncidentResponse report(@Valid @RequestBody IncidentRequest req, Principal me) {
        return IncidentResponse.of(incidents.create(req, me.getName(), Instant.now()));
    }

    /** Updates a report when the situation changes; the AI assesses it again. */
    @PutMapping("/incidents/{id}")
    public IncidentResponse update(@PathVariable long id, @Valid @RequestBody IncidentRequest req, Principal me) {
        AppUser u = users.findByUsername(me.getName()).orElseThrow();
        return IncidentResponse.of(incidents.update(id, req, u.username, u.role));
    }

    /** An administrator confirms or corrects the AI's priority (becomes training data). */
    @PutMapping("/incidents/{id}/priority")
    public IncidentResponse verifyPriority(@PathVariable long id, @Valid @RequestBody VerifyPriorityRequest req, Principal me) {
        return IncidentResponse.of(incidents.verifyPriority(id, req.priority(), req.reason(), me.getName()));
    }

    @GetMapping("/incidents/{id}/updates")
    public List<IncidentUpdateResponse> updates(@PathVariable long id) {
        return incidents.history(id).stream().map(IncidentUpdateResponse::of).toList();
    }

    @PatchMapping("/incidents/{id}/resolve")
    public IncidentResponse resolve(@PathVariable long id, Principal me) {
        return IncidentResponse.of(incidents.resolve(id, me.getName()));
    }

    /** Priority and resource preview for the report form; forwarded to the Flask service. Nothing is saved. */
    @PostMapping("/predict")
    public PredictResponse predict(@Valid @RequestBody PredictRequest req) {
        AiClient.Prediction p = incidents.preview(req.district(), req.disasterType(), req.severity(), req.peopleAffected());
        return new PredictResponse(p.priority(), Map.of("P1", p.p1(), "P2", p.p2(), "P3", p.p3()), p.source(), p.recommended());
    }

    // ---------------------------------------------------------------- resources
    @GetMapping("/resources")
    public List<ResourceResponse> resources() {
        return relief.resources().stream().map(ResourceResponse::of).toList();
    }

    @PostMapping("/resources")
    public ResourceResponse addStock(@Valid @RequestBody AddStockRequest req, Principal me) {
        return ResourceResponse.of(relief.addStock(req.resourceId(), req.quantity(), me.getName()));
    }

    @PostMapping("/resources/types")
    @ResponseStatus(HttpStatus.CREATED)
    public ResourceResponse addResourceType(@Valid @RequestBody NewResourceRequest req, Principal me) {
        return ResourceResponse.of(relief.addResourceType(req, me.getName()));
    }

    @PutMapping("/resources/{id}/rate")
    public ResourceResponse updateRate(@PathVariable long id, @Valid @RequestBody UpdateRateRequest req) {
        return ResourceResponse.of(relief.updateRate(id, req.ratePerPerson(), req.minQuantity()));
    }

    @GetMapping("/resources/history")
    public List<StockChange> history() {
        return relief.history();
    }

    // ---------------------------------------------------------------- allocations
    @PostMapping("/allocations")
    @ResponseStatus(HttpStatus.CREATED)
    public List<AllocationResponse> allocate(@Valid @RequestBody AllocationRequest req, Principal me) {
        return relief.allocate(req.incidentId(), req.items(), me.getName()).stream().map(AllocationResponse::of).toList();
    }

    @GetMapping("/allocations")
    public List<AllocationResponse> allocations() {
        return relief.allocations(null).stream().map(AllocationResponse::of).toList();
    }

    @GetMapping("/allocations/{incidentId}")
    public List<AllocationResponse> allocationsFor(@PathVariable long incidentId) {
        return relief.allocations(incidentId).stream().map(AllocationResponse::of).toList();
    }

    // ---------------------------------------------------------------- AI model versions and retraining
    private static final int MIN_RETRAIN = 3;

    @GetMapping("/model")
    public ModelStatus modelStatus() {
        var verified = incidents.verified();
        int corrections = (int) verified.stream().filter(i -> !i.priority.equals(i.aiPriority)).count();
        Map<String, Object> ai;
        try {
            ai = this.ai.versions();
        } catch (ApiException e) {
            ai = null; // the page shows that the AI service is offline
        }
        return new ModelStatus(ai, verified.size(), corrections, MIN_RETRAIN);
    }

    /** Retrains the model with every verified incident and makes the new version active. */
    @PostMapping("/model/retrain")
    public Map<String, Object> retrain(Principal me) {
        var verified = incidents.verified();
        if (verified.size() < MIN_RETRAIN)
            throw new ApiException(HttpStatus.BAD_REQUEST, "At least " + MIN_RETRAIN
                    + " incidents with a verified priority are needed to retrain (now " + verified.size() + ").");
        var records = verified.stream().map(i -> Map.<String, Object>of("disaster_type", i.disasterType, "severity", i.severity,
                "people_affected", i.peopleAffected, "location_risk_score", i.locationRisk, "priority_level", i.priority)).toList();
        return ai.retrain(records, me.getName());
    }

    @PostMapping("/model/versions/{version}/activate")
    public Map<String, Object> activateModel(@PathVariable int version) {
        return ai.activate(version);
    }

    // ---------------------------------------------------------------- administration
    @GetMapping("/users")
    public List<UserResponse> users() {
        return admin.users().stream().map(UserResponse::of).toList();
    }

    @PostMapping("/users")
    @ResponseStatus(HttpStatus.CREATED)
    public UserResponse createUser(@Valid @RequestBody CreateUserRequest req) {
        return UserResponse.of(admin.createUser(req));
    }

    @PatchMapping("/users/{id}")
    public UserResponse updateUser(@PathVariable long id, @Valid @RequestBody UpdateUserRequest req, Principal me) {
        return UserResponse.of(admin.updateUser(id, req, me.getName()));
    }

    @PutMapping("/settings/severity/{name}")
    public SeverityResponse updateSeverity(@PathVariable String name, @Valid @RequestBody UpdateSeverityRequest req) {
        return SeverityResponse.of(admin.updateSeverity(name, req.multiplier()));
    }
}
