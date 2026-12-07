package com.allearning.backend.config;

import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.provider.jdbctemplate.JdbcTemplateLockProvider;
import net.javacrumbs.shedlock.spring.annotation.EnableSchedulerLock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;

/**
 * Cross-instance locking for {@code @Scheduled} jobs (SRS §18). Methods annotated
 * with {@code @SchedulerLock} run on one instance at a time; the lock is a row in
 * the {@code shedlock} table (Flyway V24) of the application's PostgreSQL database.
 *
 * <p>Lock times use the database clock ({@code usingDbTime()}), so clock drift
 * between application hosts doesn't matter.
 *
 * <p>The lock interceptor runs before the transaction interceptor
 * ({@code order = HIGHEST_PRECEDENCE}), so a job's transaction commits before its
 * lock is released.
 *
 * <p>{@code app.scheduling.lock.enabled=false} turns locking off. It exists for
 * tests; deployments keep the default (enabled).
 */
@Configuration
@ConditionalOnProperty(name = "app.scheduling.lock.enabled", havingValue = "true", matchIfMissing = true)
@EnableSchedulerLock(
        defaultLockAtMostFor = "${app.scheduling.lock.default-at-most-for:PT10M}",
        order = Ordered.HIGHEST_PRECEDENCE
)
public class SchedulerLockConfig {

    @Bean
    public LockProvider lockProvider(DataSource dataSource) {
        return new JdbcTemplateLockProvider(
                JdbcTemplateLockProvider.Configuration.builder()
                        .withJdbcTemplate(new JdbcTemplate(dataSource))
                        .withTableName("shedlock")
                        .usingDbTime()
                        .build()
        );
    }
}
