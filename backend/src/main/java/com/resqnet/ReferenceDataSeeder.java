package com.resqnet;

import com.resqnet.domain.AppUser;
import com.resqnet.domain.District;
import com.resqnet.domain.Repositories.DistrictRepository;
import com.resqnet.domain.Repositories.ResourceRepository;
import com.resqnet.domain.Repositories.SeverityRepository;
import com.resqnet.domain.Repositories.UserRepository;
import com.resqnet.domain.Resource;
import com.resqnet.domain.SeverityLevel;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Loads the reference data the system needs, on first start only (each table is filled only when empty):
 * the 33 districts of Gujarat with risk scores (data/districts.csv), the severity multipliers and resource
 * types with recommendation rates from report Table 4.2, and the first administrator account.
 * All of these can then be changed by administrators in the app.
 */
@Component
public class ReferenceDataSeeder {
    private static final Logger log = LoggerFactory.getLogger(ReferenceDataSeeder.class);

    private final DistrictRepository districts;
    private final SeverityRepository severities;
    private final ResourceRepository resources;
    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final String adminUser, adminPassword, adminDistrict;

    public ReferenceDataSeeder(DistrictRepository districts, SeverityRepository severities, ResourceRepository resources,
                               UserRepository users, PasswordEncoder encoder,
                               @Value("${app.initial-admin.username}") String adminUser,
                               @Value("${app.initial-admin.password}") String adminPassword,
                               @Value("${app.initial-admin.district}") String adminDistrict) {
        this.districts = districts;
        this.severities = severities;
        this.resources = resources;
        this.users = users;
        this.encoder = encoder;
        this.adminUser = adminUser;
        this.adminPassword = adminPassword;
        this.adminDistrict = adminDistrict;
    }

    @Transactional
    public void seed() throws Exception {
        if (districts.count() == 0) {
            try (var in = new BufferedReader(new InputStreamReader(
                    new ClassPathResource("data/districts.csv").getInputStream(), StandardCharsets.UTF_8))) {
                in.lines().skip(1).filter(l -> !l.isBlank()).map(l -> l.split(",")).forEach(c ->
                        districts.save(new District(c[0].trim(), c[1].trim(), Integer.parseInt(c[2].trim()),
                                Integer.parseInt(c[3].trim()), Integer.parseInt(c[4].trim()))));
            }
            log.info("Loaded {} districts", districts.count());
        }
        if (severities.count() == 0) {
            severities.save(new SeverityLevel("Low", 1, 1.0));
            severities.save(new SeverityLevel("Medium", 2, 1.5));
            severities.save(new SeverityLevel("High", 3, 2.0));
        }
        if (resources.count() == 0) {
            resources.save(new Resource("Food packets", 0, 1.0, 0, 1));      // 1 per person
            resources.save(new Resource("Water cans", 0, 0.2, 0, 2));        // 20-litre can per 5 people
            resources.save(new Resource("Medical kits", 0, 0.02, 0, 3));     // 1 per 50 people
            resources.save(new Resource("Rescue personnel", 0, 0.01, 2, 4)); // 1 per 100 people, at least 2
        }
        if (users.count() == 0) {
            AppUser admin = new AppUser(adminUser, encoder.encode(adminPassword), AppUser.Role.ADMIN, adminDistrict);
            admin.mustChangePassword = true; // the default password must be replaced at first sign-in
            users.save(admin);
            log.info("Created the first administrator account '{}'. A new password is required at first sign-in.", adminUser);
        }
    }
}
