package com.resqnet;

import com.resqnet.domain.Allocation;
import com.resqnet.domain.AppUser;
import com.resqnet.domain.AppUser.Role;
import com.resqnet.domain.Incident;
import com.resqnet.domain.Repositories.*;
import com.resqnet.domain.Resource;
import com.resqnet.domain.StockAddition;
import com.resqnet.service.IncidentService;
import com.resqnet.web.Dtos.IncidentRequest;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Optional sample data for demonstrations (app.seed-demo-data=true), loaded only into an empty database:
 * a field worker account, warehouse stock, eight sample incidents and the allocations already made for them.
 * Everything goes through the same records as real use, so the stock history adds up:
 * available = stock added − stock allocated. Set SEED_DEMO_DATA=false to start with an empty system.
 */
@Component
@ConditionalOnProperty(name = "app.seed-demo-data", havingValue = "true")
public class DemoDataSeeder {
    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);

    private final UserRepository users;
    private final ResourceRepository resources;
    private final IncidentRepository incidentRepo;
    private final AllocationRepository allocations;
    private final StockAdditionRepository additions;
    private final IncidentService incidents;
    private final PasswordEncoder encoder;

    public DemoDataSeeder(UserRepository users, ResourceRepository resources, IncidentRepository incidentRepo,
                          AllocationRepository allocations, StockAdditionRepository additions,
                          IncidentService incidents, PasswordEncoder encoder) {
        this.users = users;
        this.resources = resources;
        this.incidentRepo = incidentRepo;
        this.allocations = allocations;
        this.additions = additions;
        this.incidents = incidents;
        this.encoder = encoder;
    }

    @Transactional
    public void seed() {
        if (incidentRepo.count() > 0) return;
        Instant now = Instant.now();
        Instant start = now.minus(Duration.ofDays(3));

        if (users.findByUsername("field.vadodara").isEmpty())
            users.save(new AppUser("field.vadodara", encoder.encode("field@123"), Role.FIELD_WORKER, "Vadodara"));

        Map<String, Resource> res = new HashMap<>();
        resources.findAll().forEach(r -> res.put(r.resourceType, r));
        stock(res.get("Food packets"), 12000, start);
        stock(res.get("Water cans"), 3000, start);
        stock(res.get("Medical kits"), 400, start);
        stock(res.get("Rescue personnel"), 150, start);
        stock(res.get("Medical kits"), 200, now.minus(Duration.ofMinutes(23 * 60 + 50)));

        // [district, area, type, severity, people, minutes ago, notes, reported by]
        List<Object[]> raw = List.of(
                new Object[] {"Kutch", "Bhuj", "Earthquake", "High", 5200, 14 * 60, "Several old buildings collapsed in the walled city; families sheltering in open grounds.", "field.kutch"},
                new Object[] {"Bharuch", "Ankleshwar", "Cyclone", "Medium", 3500, 12 * 60, "Strong winds damaged roofs and brought down power lines near the industrial estate.", "field.bharuch"},
                new Object[] {"Banaskantha", "Tharad", "Drought", "Low", 2400, 2 * 1440, "Village wells have dried up; drinking water is short for families and livestock.", "field.banaskantha"},
                new Object[] {"Navsari", "Bilimora", "Flood", "Low", 300, 5 * 60, "Ambika river above the warning mark; low-lying houses evacuated as a precaution.", "field.navsari"},
                new Object[] {"Surat", "Varachha", "Flood", "Medium", 800, 3 * 60, "Waterlogging after heavy rain; several housing societies cut off.", "field.surat"},
                new Object[] {"Junagadh", "Girnar", "Landslide", "Medium", 150, 2 * 60, "Debris blocking the hill road; pilgrims stranded near the lower steps.", "field.junagadh"},
                new Object[] {"Rajkot", "Gondal", "Fire", "Low", 60, 60, "Fire in a cotton godown, now under control; nearby families moved out.", "field.rajkot"},
                new Object[] {"Vadodara", "Sayajigunj", "Flood", "High", 1200, 6, "Vishwamitri river overflowing; low-lying lanes flooded, families need food and drinking water.", "field.vadodara"});
        Map<String, Incident> byDistrict = new HashMap<>();
        for (Object[] r : raw) {
            var req = new IncidentRequest((String) r[0], (String) r[1], (String) r[2], (String) r[3], (Integer) r[4], (String) r[6]);
            Incident i = incidents.create(req, (String) r[7], now.minus(Duration.ofMinutes((Integer) r[5])));
            byDistrict.put(i.district, i);
        }

        Object[][] made = {
                {"Kutch", "Rescue personnel", 60, 13 * 60 + 40, "admin.kutch"}, {"Kutch", "Medical kits", 150, 13 * 60 + 38, "admin.kutch"},
                {"Kutch", "Food packets", 4000, 13 * 60 + 35, "admin.kutch"},
                {"Bharuch", "Food packets", 3000, 11 * 60 + 30, "admin.bharuch"}, {"Bharuch", "Water cans", 600, 11 * 60 + 28, "admin.bharuch"},
                {"Surat", "Food packets", 1200, 2 * 60 + 25, "admin.surat"}, {"Surat", "Water cans", 240, 2 * 60 + 24, "admin.surat"}};
        for (Object[] m : made) {
            Resource r = res.get((String) m[1]);
            r.availableQuantity -= (Integer) m[2];
            allocations.save(new Allocation(byDistrict.get((String) m[0]), r, (Integer) m[2],
                    now.minus(Duration.ofMinutes((Integer) m[3])), (String) m[4]));
        }
        log.info("Demo data loaded: {} incidents, {} allocations", raw.size(), made.length);
    }

    private void stock(Resource r, int qty, Instant at) {
        r.totalQuantity += qty;
        r.availableQuantity += qty;
        additions.save(new StockAddition(r, qty, at, "admin.vadodara"));
    }
}
