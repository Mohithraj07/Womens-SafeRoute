package com.saferoute.contacts;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest
@Testcontainers
class V3MigrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
            DockerImageName.parse("postgis/postgis:16-3.4").asCompatibleSubstituteFor("postgres"))
            .withDatabaseName("saferoute_v3_test")
            .withUsername("saferoute")
            .withPassword("saferoute_test_pw");

    @DynamicPropertySource
    static void registerProps(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void v3MigrationCreatesTablesAndEnforcesConstraints() {
        Integer flywayCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE version IN ('1', '2', '3') AND success = true",
                Integer.class);
        assertEquals(3, flywayCount);

        UUID user1 = UUID.randomUUID();
        UUID user2 = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO users (id, full_name, email, normalized_email, mobile_number, normalized_mobile_number, password_hash, account_status) " +
                        "VALUES (?, 'User One', 'u1@example.com', 'u1@example.com', '+919876500001', '+919876500001', 'hash', 'ACTIVE')",
                user1);
        jdbcTemplate.update(
                "INSERT INTO users (id, full_name, email, normalized_email, mobile_number, normalized_mobile_number, password_hash, account_status) " +
                        "VALUES (?, 'User Two', 'u2@example.com', 'u2@example.com', '+919876500002', '+919876500002', 'hash', 'ACTIVE')",
                user2);

        UUID contact1 = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO emergency_contacts (id, owner_user_id, full_name, relationship, phone_number, normalized_phone_number, priority_tier, priority_order, availability_status) " +
                        "VALUES (?, ?, 'Mom', 'PARENT', '+919876543210', '+919876543210', 'PRIMARY', 1, 'DO_NOT_DISTURB')",
                contact1, user1);

        // Composite FK must reject child verification row with mismatched owner_user_id
        assertThrows(DataIntegrityViolationException.class, () ->
                jdbcTemplate.update(
                        "INSERT INTO contact_verifications (contact_id, owner_user_id, normalized_phone_number, otp_hash, expires_at, resend_available_at) " +
                                "VALUES (?, ?, '+919876543210', 'hash', NOW() + INTERVAL '5 minutes', NOW() + INTERVAL '1 minute')",
                        contact1, user2));

        // Unique (owner_user_id, normalized_phone_number) must reject duplicate phone for same owner
        assertThrows(DataIntegrityViolationException.class, () ->
                jdbcTemplate.update(
                        "INSERT INTO emergency_contacts (id, owner_user_id, full_name, relationship, phone_number, normalized_phone_number, priority_tier, priority_order) " +
                                "VALUES (?, ?, 'Mom Duplicate', 'PARENT', '+919876543210', '+919876543210', 'PRIMARY', 2)",
                        UUID.randomUUID(), user1));

        // Inactive contact must have priority_order IS NULL
        assertThrows(DataIntegrityViolationException.class, () ->
                jdbcTemplate.update(
                        "INSERT INTO emergency_contacts (id, owner_user_id, full_name, relationship, phone_number, normalized_phone_number, priority_tier, priority_order, is_active) " +
                                "VALUES (?, ?, 'Inactive', 'FRIEND', '+919876543211', '+919876543211', 'SECONDARY', 2, FALSE)",
                        UUID.randomUUID(), user1));
    }
}
