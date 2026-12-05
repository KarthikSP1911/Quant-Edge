package com.quantedge.backend.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import com.quantedge.backend.entity.AuditLog;
import com.quantedge.backend.entity.User;
import com.quantedge.backend.enums.AuthProvider;
import com.quantedge.backend.enums.Role;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * The activity timeline query against real PostgreSQL (Flyway-migrated). H2, used by the fast
 * {@code mvn test} run, accepted the old {@code :param is null} JPQL that Postgres rejected, so
 * this check needs the real database.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class AuditLogRepositoryIT {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void overrideProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        registry.add("spring.flyway.enabled", () -> "true");
    }

    @Autowired
    private AuditLogRepository auditLogRepository;

    @Autowired
    private UserRepository userRepository;

    private User user;
    private User otherUser;

    @BeforeEach
    void setUp() {
        user = userRepository.save(newUser("timeline@example.test"));
        otherUser = userRepository.save(newUser("someone-else@example.test"));
        auditLogRepository.save(entry(user, "BUY", "ORDER"));
        auditLogRepository.save(entry(user, "WATCHLIST_ADD", "WATCHLIST"));
        auditLogRepository.save(entry(user, "BACKTEST_RUN", "BACKTEST"));
        auditLogRepository.save(entry(otherUser, "BUY", "ORDER"));
        auditLogRepository.flush();
    }

    @Test
    void noFiltersReturnsOnlyTheCallersEntriesNewestFirst() {
        Page<AuditLog> page = auditLogRepository.search(user, null, null, null, null, PageRequest.of(0, 20));

        assertThat(page.getTotalElements()).isEqualTo(3);
        assertThat(page.getContent())
                .allSatisfy(a -> assertThat(a.getUser().getId()).isEqualTo(user.getId()));
        assertThat(page.getContent()).extracting(AuditLog::getCreatedAt).isSortedAccordingTo((a, b) -> b.compareTo(a));
    }

    @Test
    void actionAndEntityTypeFilter() {
        assertThat(auditLogRepository
                        .search(user, "BACKTEST_RUN", null, null, null, PageRequest.of(0, 20))
                        .getContent())
                .extracting(AuditLog::getAction)
                .containsExactly("BACKTEST_RUN");
        assertThat(auditLogRepository
                        .search(user, null, "ORDER", null, null, PageRequest.of(0, 20))
                        .getTotalElements())
                .isEqualTo(1);
    }

    @Test
    void dateBoundsFilter() {
        Instant now = Instant.now();
        Instant hourAgo = now.minus(1, ChronoUnit.HOURS);
        Instant inAnHour = now.plus(1, ChronoUnit.HOURS);

        assertThat(auditLogRepository
                        .search(user, null, null, hourAgo, inAnHour, PageRequest.of(0, 20))
                        .getTotalElements())
                .isEqualTo(3);
        assertThat(auditLogRepository
                        .search(user, null, null, inAnHour, null, PageRequest.of(0, 20))
                        .getTotalElements())
                .isZero();
        assertThat(auditLogRepository
                        .search(user, "BUY", "ORDER", null, hourAgo, PageRequest.of(0, 20))
                        .getTotalElements())
                .isZero();
    }

    @Test
    void pagesThroughResults() {
        Page<AuditLog> first = auditLogRepository.search(user, null, null, null, null, PageRequest.of(0, 2));
        Page<AuditLog> second = auditLogRepository.search(user, null, null, null, null, PageRequest.of(1, 2));

        assertThat(first.getContent()).hasSize(2);
        assertThat(second.getContent()).hasSize(1);
        assertThat(first.getTotalPages()).isEqualTo(2);
    }

    private static User newUser(String email) {
        return User.builder()
                .email(email)
                .passwordHash("not-a-real-hash")
                .name("Timeline Test")
                .role(Role.USER)
                .authProvider(AuthProvider.LOCAL)
                .build();
    }

    private static AuditLog entry(User owner, String action, String entityType) {
        return AuditLog.builder()
                .user(owner)
                .action(action)
                .entityType(entityType)
                .entityId("x")
                .build();
    }
}
