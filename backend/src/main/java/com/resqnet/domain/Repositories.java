package com.resqnet.domain;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** Spring Data JPA repositories, one per table. */
public final class Repositories {
    private Repositories() {
    }

    public interface UserRepository extends JpaRepository<AppUser, Long> {
        Optional<AppUser> findByUsername(String username);
        List<AppUser> findAllByOrderByRoleAscUsernameAsc();
        long countByRoleAndActiveTrue(AppUser.Role role);
    }

    public interface IncidentRepository extends JpaRepository<Incident, Long> {
        List<Incident> findByStatus(Incident.Status status);
    }

    public interface ResourceRepository extends JpaRepository<Resource, Long> {
        List<Resource> findAllByOrderBySortOrderAscIdAsc();
        Optional<Resource> findByResourceTypeIgnoreCase(String resourceType);
    }

    public interface AllocationRepository extends JpaRepository<Allocation, Long> {
        List<Allocation> findAllByOrderByAllocatedAtDescIdDesc();
        List<Allocation> findByIncidentIdOrderByAllocatedAtDescIdDesc(Long incidentId);
    }

    public interface IncidentUpdateRepository extends JpaRepository<IncidentUpdate, Long> {
        List<IncidentUpdate> findByIncidentIdOrderByUpdatedAtDescIdDesc(Long incidentId);
    }

    public interface StockAdditionRepository extends JpaRepository<StockAddition, Long> {
    }

    public interface DistrictRepository extends JpaRepository<District, Long> {
        Optional<District> findByName(String name);
        List<District> findAllByOrderByNameAsc();
    }

    public interface SeverityRepository extends JpaRepository<SeverityLevel, Long> {
        Optional<SeverityLevel> findByName(String name);
        List<SeverityLevel> findAllByOrderByRankAsc();
    }
}
