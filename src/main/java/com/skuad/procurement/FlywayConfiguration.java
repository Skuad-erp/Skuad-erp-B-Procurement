package com.skuad.procurement;

import org.flywaydb.core.api.Location;
import org.flywaydb.core.api.MigrationVersion;
import org.springframework.boot.flyway.autoconfigure.FlywayConfigurationCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;

@Configuration(proxyBeanMethods = false)
@Profile("!dev")
public class FlywayConfiguration {

    private static final MigrationVersion PURCHASE_ORDER_SEED_VERSION = MigrationVersion.fromVersion("4");
    private static final String PURCHASE_ORDER_SEED_DESCRIPTION = "seed purchase orders";
    private static final Location PURCHASE_ORDER_SEED_LOCATION =
            Location.fromPath("classpath:", "db/demo/purchase-orders");

    @Bean
    FlywayConfigurationCustomizer recognizeAppliedPurchaseOrderSeed() {
        return configuration -> {
            // Flyway must still find the original V4 script to validate a database seeded under dev.
            boolean seedAlreadyApplied = Arrays.stream(configuration.load().info().applied())
                    .anyMatch(migration -> PURCHASE_ORDER_SEED_VERSION.equals(migration.getVersion())
                            && PURCHASE_ORDER_SEED_DESCRIPTION.equals(migration.getDescription()));
            if (seedAlreadyApplied) {
                LinkedHashSet<Location> locations = new LinkedHashSet<>(List.of(configuration.getLocations()));
                locations.add(PURCHASE_ORDER_SEED_LOCATION);
                configuration.locations(locations.toArray(Location[]::new));
            }
        };
    }
}
