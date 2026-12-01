package com.civicshield.user.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.civicshield.user.entity.Role;
import com.civicshield.user.entity.User;
import com.civicshield.user.entity.UserRoleAudit;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Starting this test also checks that the entities match the migrated tables (ddl-auto: validate). */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class UserSchemaMigrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16");

    @Autowired
    private Flyway flyway;

    @Autowired
    private UserRepository users;

    @Autowired
    private UserRoleAuditRepository audits;

    @Autowired
    private JdbcTemplate jdbc;

    private User user(String email) {
        User user = new User();
        user.setEmail(email);
        user.setPasswordHash("hash");
        user.setFirstName("Test");
        user.setLastName("User");
        user.setRole(Role.CITIZEN);
        return user;
    }

    @Test
    void flywayCreatedTheSchema() {
        assertEquals("1", flyway.info().current().getVersion().getVersion());
    }

    @Test
    void usersAndRoleAuditsCanBeSaved() {
        User saved = users.saveAndFlush(user("a@example.com"));
        UserRoleAudit audit = audits.saveAndFlush(new UserRoleAudit(
                UUID.randomUUID(), saved.getId(), Role.CITIZEN, Role.OPERATOR));

        assertNotNull(saved.getCreatedAt());
        assertNotNull(audit.getChangedAt());
        assertEquals(saved.getId(), users.findByEmail("a@example.com").orElseThrow().getId());
    }

    @Test
    void theDatabaseRejectsASecondAccountWithTheSameEmail() {
        users.saveAndFlush(user("b@example.com"));

        assertThrows(DataIntegrityViolationException.class,
                () -> users.saveAndFlush(user("b@example.com")));
    }

    @Test
    void theDatabaseRejectsAnUnknownRole() {
        users.saveAndFlush(user("c@example.com"));

        assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("UPDATE users SET role = 'ROOT'"));
    }
}
