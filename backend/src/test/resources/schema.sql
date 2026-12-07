-- H2 test databases are built from the JPA entities with Flyway disabled, so
-- V24 (the ShedLock table) never runs there. Spring runs this file on embedded
-- databases only; the PostgreSQL tests get the table from Flyway.
CREATE TABLE IF NOT EXISTS shedlock (
    name       VARCHAR(64)  NOT NULL,
    lock_until TIMESTAMP(3) NOT NULL,
    locked_at  TIMESTAMP(3) NOT NULL,
    locked_by  VARCHAR(255) NOT NULL,
    CONSTRAINT pk_shedlock PRIMARY KEY (name)
);
