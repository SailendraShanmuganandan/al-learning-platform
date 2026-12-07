package com.allearning.backend.scheduling;

import com.allearning.backend.academic.entity.Chapter;
import com.allearning.backend.academic.entity.Subject;
import com.allearning.backend.academic.repository.ChapterRepository;
import com.allearning.backend.academic.repository.SubjectRepository;
import com.allearning.backend.auth.AccountStatus;
import com.allearning.backend.auth.User;
import com.allearning.backend.auth.UserRepository;
import com.allearning.backend.auth.UserRole;
import com.allearning.backend.catalog.entity.Note;
import com.allearning.backend.catalog.entity.Product;
import com.allearning.backend.catalog.entity.ProductStatus;
import com.allearning.backend.catalog.entity.ProductType;
import com.allearning.backend.catalog.repository.NoteRepository;
import com.allearning.backend.catalog.repository.ProductRepository;
import com.allearning.backend.commerce.entity.FulfillmentStatus;
import com.allearning.backend.commerce.entity.Order;
import com.allearning.backend.commerce.entity.OrderItem;
import com.allearning.backend.commerce.entity.PaymentStatus;
import com.allearning.backend.commerce.repository.OrderRepository;
import com.allearning.backend.commerce.scheduler.OrderExpiryScheduler;
import com.allearning.backend.commerce.service.OrderExpiryService;
import com.allearning.backend.config.ScheduledJobLocks;
import com.allearning.backend.learning.entity.ChapterDocument;
import com.allearning.backend.learning.entity.ChapterTopic;
import com.allearning.backend.learning.entity.ExtractionStatus;
import com.allearning.backend.learning.entity.JobStatus;
import com.allearning.backend.learning.entity.QuestionGenerationJob;
import com.allearning.backend.learning.entity.StudySession;
import com.allearning.backend.learning.entity.StudySessionStatus;
import com.allearning.backend.learning.entity.TopicStatus;
import com.allearning.backend.learning.generation.scheduler.StuckJobCleanupScheduler;
import com.allearning.backend.learning.generation.service.QuestionGenerationAsyncService;
import com.allearning.backend.learning.repository.ChapterDocumentRepository;
import com.allearning.backend.learning.repository.ChapterTopicRepository;
import com.allearning.backend.learning.repository.QuestionGenerationJobRepository;
import com.allearning.backend.learning.repository.QuestionRepository;
import com.allearning.backend.learning.repository.StudySessionRepository;
import com.allearning.backend.learning.scheduler.StudySessionCleanupScheduler;
import net.javacrumbs.shedlock.core.DefaultLockingTaskExecutor;
import net.javacrumbs.shedlock.core.LockConfiguration;
import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.core.LockingTaskExecutor;
import net.javacrumbs.shedlock.core.SimpleLock;
import net.javacrumbs.shedlock.provider.jdbctemplate.JdbcTemplateLockProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.util.AopTestUtils;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Multi-instance safety of the scheduled jobs and the generation-job claim, on a
 * real PostgreSQL 16 (Flyway V1..V24, so the real {@code shedlock} table).
 *
 * <p>A second application instance is simulated with a second
 * {@link JdbcTemplateLockProvider} on the same database: it shares nothing with
 * the application's lock provider except the table, exactly like another JVM.
 *
 * <p>No sleeps. Concurrency is ordered with latches and barriers, and the
 * passage of time is simulated by moving {@code lock_until} in the lock row
 * (locks use database time, so that is the clock ShedLock reads).
 *
 * <p>The schedules themselves are switched off ({@code -} crons, one-day fixed
 * delay); the tests call the scheduled methods through their Spring proxies, so
 * the {@code @SchedulerLock} interceptor and the configured durations apply.
 */
@SpringBootTest(properties = {
        "app.order.expiry-cron=-",
        "app.generation.cleanup-cron=-",
        "app.learning.study-session-cleanup-interval=86400000",
        "app.ai.provider=mock",
        "app.ai.min-interval-ms=0",
        "app.ai.global-daily-call-cap=0"
})
@Testcontainers(disabledWithoutDocker = true)
class ScheduledJobLockingPostgresTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        registry.add("spring.jpa.database-platform", () -> "org.hibernate.dialect.PostgreSQLDialect");
        registry.add("spring.jpa.show-sql", () -> "false");
    }

    private static final AtomicInteger SEQ = new AtomicInteger();

    @Autowired private DataSource dataSource;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private LockProvider appLockProvider;

    @Autowired private OrderExpiryScheduler orderExpiryScheduler;
    @Autowired private OrderExpiryService orderExpiryService;
    @Autowired private StuckJobCleanupScheduler stuckJobCleanupScheduler;
    @Autowired private StudySessionCleanupScheduler studySessionCleanupScheduler;
    @Autowired private QuestionGenerationAsyncService asyncService;

    @Autowired private UserRepository users;
    @Autowired private ProductRepository products;
    @Autowired private NoteRepository notes;
    @Autowired private OrderRepository orders;
    @Autowired private SubjectRepository subjects;
    @Autowired private ChapterRepository chapters;
    @Autowired private ChapterTopicRepository topics;
    @Autowired private ChapterDocumentRepository documents;
    @Autowired private QuestionGenerationJobRepository jobs;
    @Autowired private QuestionRepository questions;
    @Autowired private StudySessionRepository studySessions;

    /** "Instance B": its own lock provider on the same database. */
    private LockProvider otherInstance;

    @BeforeEach
    void setUp() {
        // The startup run of the stuck-job cleanup and the first study-session
        // cleanup take their locks when the context starts; start each test with
        // every lock free. Rows are released, not deleted: a lock provider
        // remembers which rows it created and then only UPDATEs them.
        jdbc.update("UPDATE shedlock SET lock_until = timezone('utc', now()) - interval '1 second'");
        otherInstance = new JdbcTemplateLockProvider(JdbcTemplateLockProvider.Configuration.builder()
                .withJdbcTemplate(new JdbcTemplate(dataSource))
                .usingDbTime()
                .build());
    }

    // ---------------------------------------------------------------- order expiry

    @Test
    @DisplayName("Order expiry is skipped while another instance holds the lock, and runs once it is released")
    void orderExpirySkippedWhileLockedElsewhere() {
        Product note = noteProduct(7);
        Order order = expiredPendingOrder(note, 3);

        SimpleLock held = lockOnOtherInstance(ScheduledJobLocks.ORDER_EXPIRY, Duration.ofMinutes(5));
        orderExpiryScheduler.runExpiryJob();

        assertThat(paymentStatus(order)).isEqualTo(PaymentStatus.PENDING);
        assertThat(stock(note)).isEqualTo(7);

        held.unlock();
        orderExpiryScheduler.runExpiryJob();

        assertThat(paymentStatus(order)).isEqualTo(PaymentStatus.EXPIRED);
        assertThat(stock(note)).isEqualTo(10);
    }

    @Test
    @DisplayName("Two instances racing for the order-expiry lock: only one runs the job; stock is restored once")
    void twoInstancesOnlyOneRuns() throws Exception {
        Product note = noteProduct(4);
        Order order = expiredPendingOrder(note, 2);
        LockConfiguration config = lockConfig(ScheduledJobLocks.ORDER_EXPIRY, Duration.ofMinutes(5), Duration.ZERO);
        LockingTaskExecutor instanceA = new DefaultLockingTaskExecutor(appLockProvider);
        LockingTaskExecutor instanceB = new DefaultLockingTaskExecutor(otherInstance);
        AtomicInteger runs = new AtomicInteger();
        CountDownLatch aIsRunning = new CountDownLatch(1);
        CountDownLatch letAFinish = new CountDownLatch(1);

        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            Future<LockingTaskExecutor.TaskResult<Integer>> a = pool.submit(() -> execute(instanceA,
                    (LockingTaskExecutor.TaskWithResult<Integer>) () -> {
                        runs.incrementAndGet();
                        aIsRunning.countDown();
                        assertThat(letAFinish.await(30, TimeUnit.SECONDS)).isTrue();
                        return orderExpiryService.expireOrdersAt(OffsetDateTime.now());
                    }, config));
            assertThat(aIsRunning.await(30, TimeUnit.SECONDS)).isTrue();

            // Instance B fires while A is still running.
            LockingTaskExecutor.TaskResult<Integer> b = execute(instanceB,
                    (LockingTaskExecutor.TaskWithResult<Integer>) () -> {
                        runs.incrementAndGet();
                        return orderExpiryService.expireOrdersAt(OffsetDateTime.now());
                    }, config);
            letAFinish.countDown();

            assertThat(b.wasExecuted()).isFalse();
            assertThat(a.get(30, TimeUnit.SECONDS).wasExecuted()).isTrue();
            assertThat(runs.get()).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
        assertThat(paymentStatus(order)).isEqualTo(PaymentStatus.EXPIRED);
        assertThat(stock(note)).isEqualTo(6);
    }

    @RepeatedTest(5)
    @DisplayName("Concurrent scheduled runs (through the lock) expire the order and restore stock exactly once")
    void concurrentScheduledRunsReleaseStockOnce() throws Exception {
        Product note = noteProduct(5);
        Order order = expiredPendingOrder(note, 5);

        runConcurrently(6, () -> {
            orderExpiryScheduler.runExpiryJob();
            return null;
        });

        assertThat(paymentStatus(order)).isEqualTo(PaymentStatus.EXPIRED);
        assertThat(stock(note)).isEqualTo(10);
    }

    @RepeatedTest(5)
    @DisplayName("Without the lock, the row lock still makes concurrent expiry runs release stock exactly once")
    void concurrentUnlockedRunsReleaseStockOnce() throws Exception {
        Product note = noteProduct(1);
        Order order = expiredPendingOrder(note, 4);

        List<Integer> expired = runConcurrently(6, () -> orderExpiryService.expireOrdersAt(OffsetDateTime.now()));

        assertThat(expired.stream().mapToInt(Integer::intValue).sum()).isEqualTo(1);
        assertThat(paymentStatus(order)).isEqualTo(PaymentStatus.EXPIRED);
        assertThat(stock(note)).isEqualTo(5);
    }

    @Test
    @DisplayName("lockAtLeastFor (30 s) holds the lock after a quick run; once that time has passed the job runs again")
    void lockAtLeastForThenRunsAgain() {
        orderExpiryScheduler.runExpiryJob();

        // Configured app.scheduling.lock.order-expiry.at-least-for = PT30S.
        assertThat(lockHoldMillis(ScheduledJobLocks.ORDER_EXPIRY)).isBetween(30_000L, 31_000L);

        Product note = noteProduct(0);
        Order order = expiredPendingOrder(note, 1);
        orderExpiryScheduler.runExpiryJob(); // fires again within 30 s: skipped
        assertThat(paymentStatus(order)).isEqualTo(PaymentStatus.PENDING);

        expireLock(ScheduledJobLocks.ORDER_EXPIRY); // 30 s pass
        orderExpiryScheduler.runExpiryJob();

        assertThat(paymentStatus(order)).isEqualTo(PaymentStatus.EXPIRED);
        assertThat(stock(note)).isEqualTo(1);
    }

    @Test
    @DisplayName("A lock left by a crashed instance expires after lockAtMostFor and the job runs again")
    void crashedInstanceLockExpires() {
        Product note = noteProduct(2);
        Order order = expiredPendingOrder(note, 2);

        lockOnOtherInstance(ScheduledJobLocks.ORDER_EXPIRY, Duration.ofMinutes(5)); // never unlocked
        orderExpiryScheduler.runExpiryJob();
        assertThat(paymentStatus(order)).isEqualTo(PaymentStatus.PENDING);

        expireLock(ScheduledJobLocks.ORDER_EXPIRY); // 5 minutes pass
        orderExpiryScheduler.runExpiryJob();

        assertThat(paymentStatus(order)).isEqualTo(PaymentStatus.EXPIRED);
        assertThat(stock(note)).isEqualTo(4);
        assertThat(lockedBy(ScheduledJobLocks.ORDER_EXPIRY)).isNotBlank();
    }

    // ------------------------------------------------------- stuck generation jobs

    @Test
    @DisplayName("Stuck-job cleanup (scheduled and startup runs) is skipped while locked elsewhere and works when free")
    void stuckJobCleanupUsesTheLock() {
        User admin = admin();
        Chapter chapter = chapter();
        QuestionGenerationJob stuck = job(chapter, document(chapter, admin, "text"), admin, JobStatus.RUNNING);
        stuck.setStartedAt(OffsetDateTime.now().minusMinutes(45));
        stuck = jobs.save(stuck);

        SimpleLock held = lockOnOtherInstance(ScheduledJobLocks.GENERATION_STUCK_JOB_CLEANUP, Duration.ofMinutes(10));
        stuckJobCleanupScheduler.runScheduledCleanup();
        stuckJobCleanupScheduler.onStartup();
        assertThat(jobs.findById(stuck.getJobId()).orElseThrow().getStatus()).isEqualTo(JobStatus.RUNNING);

        held.unlock();
        stuckJobCleanupScheduler.runScheduledCleanup();

        QuestionGenerationJob after = jobs.findById(stuck.getJobId()).orElseThrow();
        assertThat(after.getStatus()).isEqualTo(JobStatus.FAILED);
        assertThat(after.getErrorMessage())
                .isEqualTo("Job timed out or was interrupted (exceeded 30 minutes timeout).");
        assertThat(after.getCompletedAt()).isNotNull();
    }

    // ------------------------------------------------------------ study sessions

    @Test
    @DisplayName("Study-session expiry is skipped while locked elsewhere and abandons overdue sessions when free")
    void studySessionCleanupUsesTheLock() {
        User student = student();
        StudySession overdue = session(student, StudySessionStatus.ACTIVE, OffsetDateTime.now().minusMinutes(26));
        StudySession inGrace = session(student(), StudySessionStatus.ACTIVE, OffsetDateTime.now().minusMinutes(24));

        SimpleLock held = lockOnOtherInstance(ScheduledJobLocks.STUDY_SESSION_CLEANUP, Duration.ofMinutes(10));
        studySessionCleanupScheduler.runCleanup();
        assertThat(studySessions.findById(overdue.getSessionId()).orElseThrow().getStatus())
                .isEqualTo(StudySessionStatus.ACTIVE);

        held.unlock();
        studySessionCleanupScheduler.runCleanup();

        assertThat(studySessions.findById(overdue.getSessionId()).orElseThrow().getStatus())
                .isEqualTo(StudySessionStatus.ABANDONED);
        assertThat(studySessions.findById(inGrace.getSessionId()).orElseThrow().getStatus())
                .isEqualTo(StudySessionStatus.ACTIVE);
    }

    // --------------------------------------------------------- generation claim

    @RepeatedTest(5)
    @DisplayName("Concurrent claims of one PENDING job: exactly one succeeds and the job is RUNNING")
    void concurrentClaimsExactlyOneWins() throws Exception {
        User admin = admin();
        Chapter chapter = chapter();
        QuestionGenerationJob job = job(chapter, document(chapter, admin, "text"), admin, JobStatus.PENDING);

        List<Integer> results = runConcurrently(8, () ->
                jobs.claimJob(job.getJobId(), JobStatus.PENDING, JobStatus.RUNNING, OffsetDateTime.now()));

        assertThat(results).containsOnly(0, 1);
        assertThat(results.stream().filter(r -> r == 1)).hasSize(1);
        QuestionGenerationJob after = jobs.findById(job.getJobId()).orElseThrow();
        assertThat(after.getStatus()).isEqualTo(JobStatus.RUNNING);
        assertThat(after.getStartedAt()).isNotNull();
    }

    @RepeatedTest(3)
    @DisplayName("Two workers started for the same job: it is generated once, with no duplicate questions")
    void twoWorkersProcessAJobOnce() throws Exception {
        User admin = admin();
        Chapter chapter = chapter();
        ChapterTopic topic = new ChapterTopic(chapter.getChapterId(), "Number Systems");
        topic.setStatus(TopicStatus.ACTIVE);
        topics.save(topic);
        QuestionGenerationJob job = job(chapter, document(chapter, admin, String.join(" ",
                "Binary numbers use only the digits zero and one.",
                "A byte is made up of eight bits in total.",
                "Hexadecimal uses sixteen symbols including letters A to F.",
                "Two's complement represents negative integers in binary.")), admin, JobStatus.PENDING);
        QuestionGenerationAsyncService worker = AopTestUtils.getTargetObject(asyncService);

        runConcurrently(2, () -> {
            worker.processJobAsync(job.getJobId());
            return null;
        });

        QuestionGenerationJob after = jobs.findById(job.getJobId()).orElseThrow();
        assertThat(after.getStatus()).isEqualTo(JobStatus.DONE);
        assertThat(after.getGeneratedCount()).isEqualTo(3);
        assertThat(questions.findAll().stream().filter(q -> job.getJobId().equals(q.getGenerationJobId())))
                .hasSize(3);
    }

    @Test
    @DisplayName("A job that is no longer PENDING is not processed")
    void nonPendingJobIsNotProcessed() {
        User admin = admin();
        Chapter chapter = chapter();
        QuestionGenerationJob job = job(chapter, document(chapter, admin, "Some text about bytes."), admin, JobStatus.FAILED);

        AopTestUtils.<QuestionGenerationAsyncService>getTargetObject(asyncService).processJobAsync(job.getJobId());

        QuestionGenerationJob after = jobs.findById(job.getJobId()).orElseThrow();
        assertThat(after.getStatus()).isEqualTo(JobStatus.FAILED);
        assertThat(after.getStartedAt()).isNull();
    }

    // ------------------------------------------------------------------- helpers

    private <T> List<T> runConcurrently(int threads, Callable<T> task) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CyclicBarrier start = new CyclicBarrier(threads);
        try {
            List<Future<T>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    start.await(30, TimeUnit.SECONDS);
                    return task.call();
                }));
            }
            List<T> results = new ArrayList<>();
            for (Future<T> f : futures) {
                results.add(f.get(60, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    private static <T> LockingTaskExecutor.TaskResult<T> execute(
            LockingTaskExecutor executor, LockingTaskExecutor.TaskWithResult<T> task, LockConfiguration config) throws Exception {
        try {
            return executor.executeWithLock(task, config);
        } catch (Exception | Error e) {
            throw e;
        } catch (Throwable t) {
            throw new IllegalStateException(t);
        }
    }

    private LockConfiguration lockConfig(String name, Duration atMost, Duration atLeast) {
        return new LockConfiguration(Instant.now(), name, atMost, atLeast);
    }

    private SimpleLock lockOnOtherInstance(String name, Duration atMost) {
        Optional<SimpleLock> lock = otherInstance.lock(lockConfig(name, atMost, Duration.ZERO));
        assertThat(lock).as("other instance acquires %s", name).isPresent();
        return lock.get();
    }

    /** Simulates the lock's time running out: lock_until moves into the past (database clock). */
    private void expireLock(String name) {
        int updated = jdbc.update("UPDATE shedlock SET lock_until = timezone('utc', now()) - interval '1 second' WHERE name = ?", name);
        assertThat(updated).isEqualTo(1);
    }

    private long lockHoldMillis(String name) {
        Long millis = jdbc.queryForObject(
                "SELECT CAST(EXTRACT(EPOCH FROM (lock_until - locked_at)) * 1000 AS BIGINT) FROM shedlock WHERE name = ?",
                Long.class, name);
        return millis == null ? -1 : millis;
    }

    private String lockedBy(String name) {
        return jdbc.queryForObject("SELECT locked_by FROM shedlock WHERE name = ?", String.class, name);
    }

    private Product noteProduct(int stock) {
        int n = SEQ.incrementAndGet();
        Product p = new Product();
        p.setName("Lock Test Notes " + n);
        p.setSlug("lock-test-notes-" + n + "-" + System.nanoTime());
        p.setPrice(new BigDecimal("1000.00"));
        p.setProductType(ProductType.PHYSICAL_NOTE);
        p.setStatus(ProductStatus.PUBLISHED);
        p = products.save(p);
        notes.save(new Note(p, 100, stock));
        return p;
    }

    private int stock(Product p) {
        return notes.findById(p.getProductId()).orElseThrow().getStockQuantity();
    }

    private Order expiredPendingOrder(Product note, int quantity) {
        Order o = new Order();
        o.setUserId(student().getUserId());
        o.setPaymentStatus(PaymentStatus.PENDING);
        o.setFulfillmentStatus(FulfillmentStatus.PENDING);
        BigDecimal subtotal = new BigDecimal("1000.00").multiply(BigDecimal.valueOf(quantity));
        o.setSubtotal(subtotal);
        o.setDeliveryFee(new BigDecimal("150.00"));
        o.setTotalAmount(subtotal.add(new BigDecimal("150.00")));
        o.setExpiresAt(OffsetDateTime.now().minusMinutes(5));
        o.addItem(new OrderItem(note.getProductId(), note.getName(), "PHYSICAL_NOTE", quantity,
                new BigDecimal("1000.00"), subtotal));
        return orders.save(o);
    }

    private PaymentStatus paymentStatus(Order o) {
        return orders.findById(o.getOrderId()).orElseThrow().getPaymentStatus();
    }

    private User user(UserRole role) {
        int n = SEQ.incrementAndGet();
        User u = new User("Lock Test " + n, "lock" + n + "-" + System.nanoTime() + "@locking.test", "hash",
                "+9476" + String.format("%07d", n), role, AccountStatus.ACTIVE);
        u.setEmailVerified(true);
        return users.save(u);
    }

    private User admin() {
        return user(UserRole.ADMIN);
    }

    private User student() {
        return user(UserRole.STUDENT);
    }

    private Chapter chapter() {
        int n = SEQ.incrementAndGet();
        Subject subject = subjects.save(new Subject("Lock Subject " + n + "-" + System.nanoTime(), "subject"));
        return chapters.save(new Chapter(subject, "Lock Chapter " + n, 1, null));
    }

    private ChapterDocument document(Chapter chapter, User admin, String text) {
        ChapterDocument d = new ChapterDocument(chapter.getChapterId(), "Notes", "notes.txt", "text/plain", 100L,
                "key-" + System.nanoTime(), admin.getUserId(), false);
        d.setExtractionStatus(ExtractionStatus.EXTRACTED);
        d.setExtractedText(text);
        return documents.save(d);
    }

    private QuestionGenerationJob job(Chapter chapter, ChapterDocument doc, User admin, JobStatus status) {
        QuestionGenerationJob j = new QuestionGenerationJob();
        j.setChapterId(chapter.getChapterId());
        j.setDocumentId(doc.getDocumentId());
        j.setRequestedCount(3);
        j.setLanguage("EN");
        j.setStatus(status);
        j.setCreatedBy(admin.getUserId());
        return jobs.save(j);
    }

    private StudySession session(User u, StudySessionStatus status, OffsetDateTime startedAt) {
        StudySession s = new StudySession();
        s.setUserId(u.getUserId());
        s.setDurationMinutes(20);
        s.setStatus(status);
        s.setStartedAt(startedAt);
        return studySessions.save(s);
    }
}
