package com.resqnet.web;

import com.resqnet.domain.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/** Request and response bodies of the REST API (JSON). */
public final class Dtos {
    private Dtos() {
    }

    // ---- auth
    public record LoginRequest(@NotBlank String username, @NotBlank String password, String role) {
    }

    public record UserInfo(String username, String role, String district, boolean mustChangePassword) {
        public static UserInfo of(AppUser u) {
            return new UserInfo(u.username, u.role.name(), u.district, u.mustChangePassword);
        }
    }

    public record ChangePasswordRequest(@NotBlank(message = "Enter your current password.") String currentPassword,
                                        @NotBlank @Size(min = 8, max = 72, message = "The new password must be 8 to 72 characters.") String newPassword) {
    }

    public record LoginResponse(String token, UserInfo user) {
    }

    // ---- reference data
    public record DistrictResponse(String name, String code, int riskScore, int gridRow, int gridCol) {
        public static DistrictResponse of(District d) {
            return new DistrictResponse(d.name, d.code, d.riskScore, d.gridRow, d.gridCol);
        }
    }

    public record SeverityResponse(String name, int rank, double multiplier) {
        public static SeverityResponse of(SeverityLevel s) {
            return new SeverityResponse(s.name, s.rank, s.multiplier);
        }
    }

    public record MetaResponse(List<String> disasterTypes, List<SeverityResponse> severities,
                               List<DistrictResponse> districts, Map<String, Object> model) {
    }

    // ---- incidents
    public record IncidentRequest(
            @NotBlank(message = "District is required.") @Size(max = 60) String district,
            @NotBlank(message = "Area is required.") @Size(max = 80) String area,
            @NotBlank @Pattern(regexp = "Flood|Cyclone|Earthquake|Landslide|Fire|Drought", message = "Unknown disaster type.") String disasterType,
            @NotBlank @Pattern(regexp = "Low|Medium|High", message = "Severity must be Low, Medium or High.") String severity,
            @NotNull(message = "People affected is required.") @Min(value = 1, message = "People affected must be at least 1.")
            @Max(value = 1_000_000, message = "People affected must be at most 1,000,000.") Integer peopleAffected,
            @Size(max = 500, message = "Notes can be at most 500 characters.") String notes) {
    }

    public record IncidentResponse(Long id, String district, String area, String location, String disasterType,
                                   String severity, double severityMultiplier, int peopleAffected, int locationRisk,
                                   String priority, String aiPriority, String verifiedBy, Instant verifiedAt,
                                   String verificationReason, Map<String, Double> probabilities, String predictionSource,
                                   Map<String, Integer> recommendedResources, String status, String notes,
                                   String reportedBy, Instant createdAt, Instant updatedAt, Instant resolvedAt,
                                   String resolvedBy) {
        public static IncidentResponse of(Incident i) {
            return new IncidentResponse(i.id, i.district, i.area, i.location, i.disasterType, i.severity,
                    i.severityMultiplier, i.peopleAffected, i.locationRisk, i.priority, i.aiPriority, i.verifiedBy,
                    i.verifiedAt, i.verificationReason,
                    Map.of("P1", i.probP1, "P2", i.probP2, "P3", i.probP3), i.predictionSource,
                    Map.copyOf(i.recommended), i.status.name(), i.notes, i.reportedBy, i.createdAt, i.updatedAt,
                    i.resolvedAt, i.resolvedBy);
        }
    }

    public record IncidentUpdateResponse(Long id, Instant updatedAt, String updatedBy, String changes,
                                         String priorityBefore, String priorityAfter) {
        public static IncidentUpdateResponse of(IncidentUpdate u) {
            return new IncidentUpdateResponse(u.id, u.updatedAt, u.updatedBy, u.changes, u.priorityBefore, u.priorityAfter);
        }
    }

    public record VerifyPriorityRequest(
            @NotNull @Pattern(regexp = "P1|P2|P3", message = "Priority must be P1, P2 or P3.") String priority,
            @Size(max = 300, message = "The reason can be at most 300 characters.") String reason) {
    }

    /** Model versions from the AI service plus the training data available in the database. */
    public record ModelStatus(Map<String, Object> ai, int verifiedIncidents, int corrections, int minimumForRetraining) {
    }

    public record PredictRequest(@NotBlank String district, @NotBlank String disasterType, @NotBlank String severity,
                                 @NotNull @Min(1) @Max(1_000_000) Integer peopleAffected) {
    }

    public record PredictResponse(String priority, Map<String, Double> probabilities, String source,
                                  Map<String, Integer> recommendedResources) {
    }

    // ---- resources
    public record ResourceResponse(Long id, String resourceType, int totalQuantity, int availableQuantity,
                                   double ratePerPerson, int minQuantity) {
        public static ResourceResponse of(Resource r) {
            return new ResourceResponse(r.id, r.resourceType, r.totalQuantity, r.availableQuantity, r.ratePerPerson, r.minQuantity);
        }
    }

    public record AddStockRequest(@NotNull Long resourceId,
                                  @NotNull @Min(value = 1, message = "Quantity must be a whole number above 0.")
                                  @Max(value = 1_000_000, message = "Quantity must be at most 1,000,000.") Integer quantity) {
    }

    public record NewResourceRequest(
            @NotBlank(message = "Resource name is required.") @Size(max = 40) String resourceType,
            @NotNull @Min(value = 0, message = "Initial stock cannot be negative.") @Max(1_000_000) Integer initialQuantity,
            @NotNull @DecimalMin(value = "0.0", message = "Rate cannot be negative.") @DecimalMax("100.0") Double ratePerPerson,
            @NotNull @Min(value = 0, message = "Minimum cannot be negative.") @Max(100_000) Integer minQuantity) {
    }

    public record UpdateRateRequest(
            @NotNull @DecimalMin(value = "0.0", message = "Rate cannot be negative.") @DecimalMax("100.0") Double ratePerPerson,
            @NotNull @Min(value = 0, message = "Minimum cannot be negative.") @Max(100_000) Integer minQuantity) {
    }

    public record UpdateSeverityRequest(
            @NotNull @DecimalMin(value = "0.1", message = "Multiplier must be at least 0.1.")
            @DecimalMax(value = "10.0", message = "Multiplier must be at most 10.") Double multiplier) {
    }

    public record StockChange(Instant at, String resourceType, int change, String by) {
    }

    // ---- allocations
    public record AllocationItem(@NotNull Long resourceId, @NotNull @Min(0) @Max(1_000_000) Integer quantity) {
    }

    public record AllocationRequest(@NotNull Long incidentId, @NotEmpty List<@Valid AllocationItem> items) {
    }

    public record IncidentRef(Long id, String location, String disasterType, String priority) {
    }

    public record AllocationResponse(Long id, Long incidentId, Long resourceId, String resourceType, int quantity,
                                     Instant allocatedAt, String allocatedBy, IncidentRef incident) {
        public static AllocationResponse of(Allocation a) {
            Incident i = a.incident;
            return new AllocationResponse(a.id, i.id, a.resource.id, a.resource.resourceType, a.quantity, a.allocatedAt,
                    a.allocatedBy, new IncidentRef(i.id, i.location, i.disasterType, i.priority));
        }
    }

    // ---- users (administrators only)
    public record UserResponse(Long id, String username, String role, String district, boolean active,
                               boolean mustChangePassword, Instant createdAt) {
        public static UserResponse of(AppUser u) {
            return new UserResponse(u.id, u.username, u.role.name(), u.district, u.active, u.mustChangePassword, u.createdAt);
        }
    }

    public record CreateUserRequest(
            @NotBlank @Pattern(regexp = "[a-z0-9._-]{3,50}", message = "Username: 3-50 lowercase letters, digits, dot, dash or underscore.") String username,
            @NotBlank @Size(min = 8, max = 72, message = "Password must be 8 to 72 characters.") String password,
            @NotNull @Pattern(regexp = "ADMIN|FIELD_WORKER", message = "Role must be ADMIN or FIELD_WORKER.") String role,
            @NotBlank(message = "District is required.") String district) {
    }

    public record UpdateUserRequest(Boolean active,
                                    @Size(min = 8, max = 72, message = "Password must be 8 to 72 characters.") String password) {
    }
}
