package com.allearning.backend.config;

import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.provider.jdbctemplate.JdbcTemplateLockProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import javax.sql.DataSource;

import static org.assertj.core.api.Assertions.assertThat;

/** Locking is on unless app.scheduling.lock.enabled=false (meant for tests only). */
class SchedulerLockConfigTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(SchedulerLockConfig.class)
            .withBean(DataSource.class, () -> new DriverManagerDataSource("jdbc:h2:mem:lockcfg"));

    @Test
    @DisplayName("Enabled by default with a JDBC lock provider")
    void enabledByDefault() {
        runner.run(ctx -> assertThat(ctx).hasSingleBean(LockProvider.class)
                .getBean(LockProvider.class).isInstanceOf(JdbcTemplateLockProvider.class));
    }

    @Test
    @DisplayName("app.scheduling.lock.enabled=false removes the lock provider and the lock interceptor")
    void canBeDisabled() {
        runner.withPropertyValues("app.scheduling.lock.enabled=false")
                .run(ctx -> assertThat(ctx).doesNotHaveBean(LockProvider.class)
                        .doesNotHaveBean(SchedulerLockConfig.class));
    }
}
