-- ShedLock lock table: one row per scheduled job name. An instance runs a job
-- only while it holds that row (lock_until in the future), so a job runs on one
-- instance at a time. Times come from the database clock (usingDbTime), so
-- clock drift between application hosts doesn't matter.
CREATE TABLE shedlock (
    name       VARCHAR(64)  NOT NULL,
    lock_until TIMESTAMP(3) NOT NULL,
    locked_at  TIMESTAMP(3) NOT NULL,
    locked_by  VARCHAR(255) NOT NULL,
    CONSTRAINT pk_shedlock PRIMARY KEY (name)
);
