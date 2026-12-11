package com.skuad.procurement;

import lombok.extern.slf4j.Slf4j;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.flywaydb.core.api.Location;
import org.flywaydb.core.api.MigrationVersion;
import org.flywaydb.core.api.exception.FlywayValidateException;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.SQLException;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;

@Configuration(proxyBeanMethods = false)
@Slf4j
public class FlywayConfiguration {

    private static final MigrationVersion PURCHASE_ORDER_SEED_VERSION = MigrationVersion.fromVersion("4");
    private static final String PURCHASE_ORDER_SEED_DESCRIPTION = "seed purchase orders";
    private static final Location PURCHASE_ORDER_SEED_LOCATION =
            Location.fromPath("classpath:", "db/demo/purchase-orders");
    private static final String MISSING_SEED_VENDORS = """
            SELECT required.vendor_code
            FROM (VALUES ('VD-001'), ('VD-002'), ('VD-003'), ('VD-004'), ('VD-005')) AS required(vendor_code)
            WHERE NOT EXISTS (
                SELECT 1 FROM vendors WHERE vendors.vendor_code = required.vendor_code
            )
            ORDER BY required.vendor_code
            """;

    @Bean
    FlywayMigrationStrategy migratePurchaseOrderSchema(Environment environment) {
        boolean demoEnabled = environment.matchesProfiles("dev");
        return flyway -> {
            boolean seedAlreadyApplied = migrateSchema(flyway);
            if (demoEnabled && !seedAlreadyApplied) {
                seedDemoOrders(flyway);
            }
        };
    }

    private boolean migrateSchema(Flyway flyway) {
        if (!hasAppliedPurchaseOrderSeed(flyway)) {
            try {
                flyway.migrate();
                return false;
            } catch (FlywayValidateException failure) {
                // A dev instance can commit V4 after this instance's first history check.
                if (!hasAppliedPurchaseOrderSeed(flyway)) {
                    throw failure;
                }
            }
        }
        withDemoSeed(flyway, false).migrate();
        return true;
    }

    private void seedDemoOrders(Flyway flyway) {
        if (skipSeedWhenVendorsAreMissing(flyway)) {
            return;
        }
        try {
            withDemoSeed(flyway, true).migrate();
        } catch (FlywayException failure) {
            // A vendor code can change between checking the fixtures and inserting the demo orders.
            if (!isNotNullViolation(failure) || !skipSeedWhenVendorsAreMissing(flyway)) {
                throw failure;
            }
        }
    }

    private boolean hasAppliedPurchaseOrderSeed(Flyway flyway) {
        return Arrays.stream(flyway.info().applied())
                .anyMatch(migration -> PURCHASE_ORDER_SEED_VERSION.equals(migration.getVersion())
                        && PURCHASE_ORDER_SEED_DESCRIPTION.equals(migration.getDescription()));
    }

    private Flyway withDemoSeed(Flyway flyway, boolean allowOutOfOrder) {
        var configuration = flyway.getConfiguration();
        LinkedHashSet<Location> locations = new LinkedHashSet<>(List.of(configuration.getLocations()));
        locations.add(PURCHASE_ORDER_SEED_LOCATION);
        return Flyway.configure(configuration.getClassLoader())
                .configuration(configuration)
                .locations(locations.toArray(Location[]::new))
                .outOfOrder(allowOutOfOrder || configuration.isOutOfOrder())
                .load();
    }

    private boolean skipSeedWhenVendorsAreMissing(Flyway flyway) {
        JdbcTemplate jdbc = new JdbcTemplate(flyway.getConfiguration().getDataSource());
        List<String> missingVendors = jdbc.queryForList(MISSING_SEED_VENDORS, String.class);
        if (missingVendors.isEmpty()) {
            return false;
        }
        log.warn("Skipping purchase order demo seed because vendor codes are missing: {}", missingVendors);
        return true;
    }

    private boolean isNotNullViolation(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql && "23502".equals(sql.getSQLState())) {
                return true;
            }
        }
        return false;
    }
}
