package com.resqnet;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.stereotype.Component;

/**
 * Loads reference data, then the optional sample data, while the application starts and before the web
 * server accepts requests, so the first sign-in never finds an empty database.
 */
@Component
public class DataSeeding implements SmartInitializingSingleton {
    private final ReferenceDataSeeder reference;
    private final ObjectProvider<DemoDataSeeder> demo;

    /** The security check is a dependency so that an insecure live configuration stops start-up before any data is written. */
    public DataSeeding(com.resqnet.security.StartupSecurityCheck securityCheck,
                       ReferenceDataSeeder reference, ObjectProvider<DemoDataSeeder> demo) {
        this.reference = reference;
        this.demo = demo;
    }

    @Override
    public void afterSingletonsInstantiated() {
        try {
            reference.seed();
        } catch (Exception e) {
            throw new IllegalStateException("Could not load the reference data", e);
        }
        demo.ifAvailable(DemoDataSeeder::seed);
    }
}
