package com.example.mens_clothing_store.db;

import com.example.mens_clothing_store.config.TestContainersConfiguration;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.MigrationState;
import org.flywaydb.core.api.output.MigrateResult;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@Import(TestContainersConfiguration.class)
class FlywayMigrationIntegrationTest {

    private static final int EXPECTED_MIGRATIONS = 8;

    @Autowired
    private Flyway flyway;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void cleanDatabaseIsMigratedAndSchemaMatchesEntities() {
        MigrationInfo[] migrations = flyway.info().all();

        assertThat(migrations).hasSize(EXPECTED_MIGRATIONS);
        assertThat(migrations)
                .allSatisfy(migration -> assertThat(migration.getState())
                        .isEqualTo(MigrationState.SUCCESS));

        Map<String, Set<String>> actualColumns = jdbcTemplate.query(
                """
                        SELECT table_name, column_name
                        FROM information_schema.columns
                        WHERE table_schema = current_schema()
                        """,
                rs -> {
                    Map<String, Set<String>> columns = new HashMap<>();
                    while (rs.next()) {
                        columns.computeIfAbsent(
                                rs.getString("table_name"),
                                key -> new HashSet<>()
                        ).add(rs.getString("column_name"));
                    }
                    return columns;
                }
        );

        Map<String, Set<String>> expectedColumns = expectedColumns();

        assertThat(actualColumns)
                .containsOnlyKeys(expectedTablesWithFlywayHistory());

        expectedColumns.forEach((tableName, columns) ->
                assertThat(actualColumns.get(tableName))
                        .as("columns of table %s", tableName)
                        .containsExactlyInAnyOrderElementsOf(columns)
        );
    }

    @Test
    void integrityConstraintsAndForeignKeysArePresent() {
        Set<String> constraints = new HashSet<>(jdbcTemplate.queryForList(
                """
                        SELECT conname
                        FROM pg_constraint
                        WHERE connamespace = current_schema()::regnamespace
                        """,
                String.class
        ));

        assertThat(constraints).contains(
                "fk_inventory_movements_order",
                "fk_inventory_reservations_order",
                "chk_inventory_balances_stock_non_negative",
                "chk_inventory_balances_reserved_within_stock",
                "chk_inventory_movements_quantity_positive",
                "chk_inventory_reservations_quantity_positive",
                "chk_orders_total_amount_non_negative",
                "chk_order_items_quantity_positive",
                "chk_payments_amount_positive",
                "chk_payments_refunded_within_amount",
                "chk_refunds_amount_positive"
        );

        Set<String> indexes = new HashSet<>(jdbcTemplate.queryForList(
                """
                        SELECT indexname
                        FROM pg_indexes
                        WHERE schemaname = current_schema()
                        """,
                String.class
        ));

        assertThat(indexes).contains(
                "idx_inventory_movements_variant_id",
                "idx_inventory_movements_order_id",
                "idx_inventory_reservations_order_id",
                "idx_inventory_reservations_status_expires_at",
                "idx_order_items_variant_id",
                "idx_refunds_status"
        );
    }

    @Test
    void repeatedMigrateOnExistingSchemaIsNoOp() {
        MigrateResult result = flyway.migrate();

        assertThat(result.migrationsExecuted).isZero();
        assertThat(flyway.info().all())
                .hasSize(EXPECTED_MIGRATIONS)
                .allSatisfy(migration -> assertThat(migration.getState())
                        .isEqualTo(MigrationState.SUCCESS));
    }

    private Set<String> expectedTablesWithFlywayHistory() {
        Set<String> tables = expectedColumns().keySet().stream()
                .collect(Collectors.toSet());
        tables.add("flyway_schema_history");
        return tables;
    }

    private Map<String, Set<String>> expectedColumns() {
        return Map.ofEntries(
                Map.entry("users", Set.of(
                        "id", "email", "password", "phone_number", "role",
                        "enabled", "created_at", "updated_at"
                )),
                Map.entry("user_profiles", Set.of(
                        "id", "user_id", "first_name", "last_name", "patronymic",
                        "birth_date", "gender"
                )),
                Map.entry("user_addresses", Set.of(
                        "id", "user_id", "title", "country", "region", "city",
                        "street", "house", "apartment", "postal_code",
                        "default_address", "created_at"
                )),
                Map.entry("refresh_tokens", Set.of(
                        "id", "family_id", "user_id", "token_hash", "issued_at",
                        "expires_at", "revoked_at", "replaced_by_id"
                )),
                Map.entry("delivery_point", Set.of(
                        "id", "provider", "external_id", "name", "address",
                        "city", "postal_code"
                )),
                Map.entry("categories", Set.of(
                        "id", "name", "slug", "parent_id", "is_active"
                )),
                Map.entry("colors", Set.of(
                        "id", "name", "code", "hex_code"
                )),
                Map.entry("sizes", Set.of(
                        "id", "name", "sort_order"
                )),
                Map.entry("products", Set.of(
                        "id", "name", "description", "category_id", "base_price",
                        "is_active", "created_at", "updated_at"
                )),
                Map.entry("product_colors", Set.of(
                        "id", "product_id", "color_id", "created_at"
                )),
                Map.entry("product_variants", Set.of(
                        "id", "sku", "product_color_id", "size_id", "price",
                        "is_active", "is_default"
                )),
                Map.entry("product_images", Set.of(
                        "id", "product_id", "product_color_id", "storage_key",
                        "sort_order", "is_primary"
                )),
                Map.entry("product_attributes", Set.of(
                        "id", "name", "code", "data_type"
                )),
                Map.entry("product_attribute_values", Set.of(
                        "id", "product_id", "attribute_id", "value"
                )),
                Map.entry("inventory_balances", Set.of(
                        "id", "variant_id", "stock_quantity", "reserved_quantity",
                        "low_stock_threshold", "cost_price", "version"
                )),
                Map.entry("inventory_movements", Set.of(
                        "id", "variant_id", "movement_type", "quantity", "reason",
                        "order_id", "sale_price", "cost_price", "created_at"
                )),
                Map.entry("inventory_reservations", Set.of(
                        "id", "variant_id", "order_id", "quantity", "status",
                        "expires_at", "created_at"
                )),
                Map.entry("carts", Set.of(
                        "id", "user_id", "created_at", "updated_at", "version"
                )),
                Map.entry("cart_items", Set.of(
                        "id", "cart_id", "variant_id", "quantity", "created_at",
                        "updated_at"
                )),
                Map.entry("orders", Set.of(
                        "id", "order_number", "user_id", "status", "items_total",
                        "delivery_cost", "discount", "total_amount",
                        "payment_expires_at", "checkout_key", "created_at",
                        "updated_at", "version"
                )),
                Map.entry("order_items", Set.of(
                        "id", "order_id", "variant_id", "product_name", "sku",
                        "color_name", "size_name", "unit_price", "quantity",
                        "subtotal"
                )),
                Map.entry("deliveries", Set.of(
                        "id", "order_id", "provider", "method", "recipient_name",
                        "recipient_phone", "country", "region", "city",
                        "postal_code", "street", "house", "apartment",
                        "pickup_point_code", "pickup_point_name",
                        "pickup_point_address", "latitude", "longitude",
                        "external_shipment_id", "tracking_number", "delivery_cost",
                        "status", "created_at", "updated_at", "version"
                )),
                Map.entry("payments", Set.of(
                        "id", "order_id", "provider", "external_payment_id",
                        "amount", "currency", "status", "payment_url",
                        "idempotency_key", "refunded_amount", "created_at",
                        "updated_at", "paid_at", "refunded_at", "version"
                )),
                Map.entry("refunds", Set.of(
                        "id", "payment_id", "amount", "currency", "status",
                        "external_refund_id", "idempotency_key", "created_at",
                        "updated_at", "version"
                )),
                Map.entry("return_requests", Set.of(
                        "id", "order_id", "user_id", "status", "reason",
                        "created_at", "updated_at"
                )),
                Map.entry("return_items", Set.of(
                        "id", "return_request_id", "order_item_id", "quantity"
                ))
        );
    }
}
