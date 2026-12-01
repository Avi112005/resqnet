package com.resqnet.service;

import com.resqnet.domain.Allocation;
import com.resqnet.domain.Incident;
import com.resqnet.domain.Repositories.AllocationRepository;
import com.resqnet.domain.Repositories.ResourceRepository;
import com.resqnet.domain.Repositories.StockAdditionRepository;
import com.resqnet.domain.Resource;
import com.resqnet.domain.StockAddition;
import com.resqnet.web.ApiException;
import com.resqnet.web.Dtos.AllocationItem;
import com.resqnet.web.Dtos.NewResourceRequest;
import com.resqnet.web.Dtos.StockChange;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.stream.Stream;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Resource inventory, recommendation rates and allocation of resources to incidents. */
@Service
public class ReliefService {
    private final ResourceRepository resources;
    private final AllocationRepository allocations;
    private final StockAdditionRepository additions;
    private final IncidentService incidents;

    public ReliefService(ResourceRepository resources, AllocationRepository allocations,
                         StockAdditionRepository additions, IncidentService incidents) {
        this.resources = resources;
        this.allocations = allocations;
        this.additions = additions;
        this.incidents = incidents;
    }

    @Transactional(readOnly = true)
    public List<Resource> resources() {
        return resources.findAllByOrderBySortOrderAscIdAsc();
    }

    /** Adding stock increases both the total and the available quantity, and is logged. */
    @Transactional
    public Resource addStock(long resourceId, int quantity, String by) {
        Resource r = resource(resourceId);
        r.totalQuantity += quantity;
        r.availableQuantity += quantity;
        additions.save(new StockAddition(r, quantity, Instant.now(), by));
        return r;
    }

    /** A new resource type, e.g. "Blankets". It is included in recommendations for incidents reported from now on. */
    @Transactional
    public Resource addResourceType(NewResourceRequest req, String by) {
        String name = com.resqnet.security.TextSanitizer.line(req.resourceType());
        if (name.isEmpty()) throw new ApiException(HttpStatus.BAD_REQUEST, "Resource name is required.");
        if (resources.findByResourceTypeIgnoreCase(name).isPresent())
            throw new ApiException(HttpStatus.CONFLICT, "A resource called \"" + name + "\" already exists.");
        int order = resources.findAll().stream().mapToInt(x -> x.sortOrder).max().orElse(0) + 1;
        Resource r = resources.save(new Resource(name, req.initialQuantity(), req.ratePerPerson(), req.minQuantity(), order));
        if (req.initialQuantity() > 0) additions.save(new StockAddition(r, req.initialQuantity(), Instant.now(), by));
        return r;
    }

    @Transactional
    public Resource updateRate(long resourceId, double ratePerPerson, int minQuantity) {
        Resource r = resource(resourceId);
        r.ratePerPerson = ratePerPerson;
        r.minQuantity = minQuantity;
        return r;
    }

    /** Stock additions (+) and allocations (−), newest first. */
    @Transactional(readOnly = true)
    public List<StockChange> history() {
        return Stream.concat(
                        additions.findAll().stream().map(s -> new StockChange(s.addedAt, s.resource.resourceType, s.quantity, s.addedBy)),
                        allocations.findAll().stream().map(a -> new StockChange(a.allocatedAt, a.resource.resourceType, -a.quantity, a.allocatedBy)))
                .sorted(Comparator.comparing(StockChange::at).reversed())
                .toList();
    }

    /** Allocates several resources to one incident. All-or-nothing: nothing is saved if any quantity is too high. */
    @Transactional
    public List<Allocation> allocate(long incidentId, List<AllocationItem> items, String by) {
        Incident incident = incidents.get(incidentId);
        if (incident.status != Incident.Status.ACTIVE)
            throw new ApiException(HttpStatus.CONFLICT, "This incident is already resolved.");
        List<AllocationItem> wanted = items.stream().filter(it -> it.quantity() > 0).toList();
        if (wanted.isEmpty()) throw new ApiException(HttpStatus.BAD_REQUEST, "Enter a quantity for at least one resource.");
        if (new HashSet<>(wanted.stream().map(AllocationItem::resourceId).toList()).size() != wanted.size())
            throw new ApiException(HttpStatus.BAD_REQUEST, "Each resource can appear only once.");

        for (AllocationItem it : wanted) {
            Resource r = resource(it.resourceId());
            if (it.quantity() > r.availableQuantity)
                throw new ApiException(HttpStatus.CONFLICT,
                        "Only " + r.availableQuantity + " " + r.resourceType.toLowerCase() + " available.");
        }
        Instant now = Instant.now();
        List<Allocation> made = new ArrayList<>();
        for (AllocationItem it : wanted) {
            Resource r = resource(it.resourceId());
            r.availableQuantity -= it.quantity();
            made.add(allocations.save(new Allocation(incident, r, it.quantity(), now, by)));
        }
        return made;
    }

    @Transactional(readOnly = true)
    public List<Allocation> allocations(Long incidentId) {
        if (incidentId == null) return allocations.findAllByOrderByAllocatedAtDescIdDesc();
        incidents.get(incidentId); // 404 if the incident does not exist
        return allocations.findByIncidentIdOrderByAllocatedAtDescIdDesc(incidentId);
    }

    private Resource resource(long id) {
        return resources.findById(id).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Resource " + id + " was not found."));
    }
}
