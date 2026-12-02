package com.allearning.backend.ai;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.allearning.backend.ai.entity.AiFeature;
import com.allearning.backend.ai.exception.AiUnavailableException;
import com.allearning.backend.ai.provider.AiProviderResponse;
import com.allearning.backend.ai.provider.OpenAiCompatibleProvider;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Row 13 (safety valves): OpenAiCompatibleProvider against a local HTTP stub
 * (JDK HttpServer on 127.0.0.1 — never a real network call). Retries with
 * backoff on 429/5xx/timeouts, fails fast on 400/401/403, and never logs the
 * API key or request/response bodies.
 */
class OpenAiCompatibleProviderHttpTest {

    private static final String API_KEY = "sk-test-SUPER-SECRET-KEY-123";
    private static final String PROMPT = "PROMPT-SECRET-CONTENT";
    private static final String COMPLETION = "COMPLETION-SECRET-CONTENT";
    private static final String OK_BODY = "{\"choices\":[{\"message\":{\"content\":\"" + COMPLETION + "\"}}],\"usage\":{\"prompt_tokens\":11,\"completion_tokens\":7}}";

    private HttpServer server;
    private final Deque<Object> script = new ArrayDeque<>();   // Integer status, or HOLD
    private final AtomicInteger requests = new AtomicInteger();
    private final List<String> authHeaders = Collections.synchronizedList(new ArrayList<>());
    private final CountDownLatch release = new CountDownLatch(1);
    private static final Object HOLD = new Object();

    private ListAppender<ILoggingEvent> logs;

    @BeforeEach
    void startStub() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            requests.incrementAndGet();
            authHeaders.add(exchange.getRequestHeaders().getFirst("Authorization"));
            exchange.getRequestBody().readAllBytes();
            Object next;
            synchronized (script) { next = script.isEmpty() ? 200 : script.poll(); }
            if (next == HOLD) {
                try { release.await(5, TimeUnit.SECONDS); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
                next = 200;
            }
            int status = (Integer) next;
            byte[] body = (status == 200 ? OK_BODY : "{\"error\":\"stub " + status + "\"}").getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, body.length);
            try (OutputStream os = exchange.getResponseBody()) { os.write(body); }
        });
        server.setExecutor(java.util.concurrent.Executors.newCachedThreadPool());
        server.start();

        logs = new ListAppender<>();
        logs.start();
        ((Logger) LoggerFactory.getLogger(OpenAiCompatibleProvider.class)).addAppender(logs);
    }

    @AfterEach
    void stopStub() {
        release.countDown();
        server.stop(0);
        ((Logger) LoggerFactory.getLogger(OpenAiCompatibleProvider.class)).detachAppender(logs);
    }

    private OpenAiCompatibleProvider provider(int maxRetries) {
        // minInterval 0 and a 1 ms retry base keep the backoff deterministic and fast.
        return new OpenAiCompatibleProvider("http://127.0.0.1:" + server.getAddress().getPort() + "/v1",
                API_KEY, "gpt-4o-mini", 0L, maxRetries, 1L);
    }

    private AiProviderResponse call(OpenAiCompatibleProvider p, Duration timeout) {
        return p.generateCompletion(AiFeature.EXPLANATION_GENERATION, "system", PROMPT, 100, timeout);
    }

    private void script(Object... steps) {
        synchronized (script) { Collections.addAll(script, steps); }
    }

    @Test
    @DisplayName("200: returns content and token usage; sends the key only as a Bearer header")
    void success() {
        AiProviderResponse r = call(provider(3), Duration.ofSeconds(5));

        assertThat(r.content()).isEqualTo(COMPLETION);
        assertThat(r.inputTokens()).isEqualTo(11);
        assertThat(r.outputTokens()).isEqualTo(7);
        assertThat(authHeaders).containsExactly("Bearer " + API_KEY);
    }

    @ParameterizedTest(name = "HTTP {0} is retried")
    @ValueSource(ints = {429, 500, 502, 503})
    @DisplayName("Transient statuses are retried with backoff and then succeed")
    void transientStatusesAreRetried(int status) {
        script(status, status);

        AiProviderResponse r = call(provider(3), Duration.ofSeconds(5));

        assertThat(r.content()).isEqualTo(COMPLETION);
        assertThat(requests.get()).isEqualTo(3);
    }

    @Test
    @DisplayName("Retries stop after maxRetries and the call fails safely")
    void retriesAreBounded() {
        script(503, 503, 503, 503, 503);

        assertThatThrownBy(() -> call(provider(2), Duration.ofSeconds(5))).isInstanceOf(AiUnavailableException.class);
        assertThat(requests.get()).isEqualTo(3); // first try + 2 retries
    }

    @ParameterizedTest(name = "HTTP {0} fails fast")
    @ValueSource(ints = {400, 401, 403})
    @DisplayName("Client errors are not retried")
    void clientErrorsFailFast(int status) {
        script(status);

        assertThatThrownBy(() -> call(provider(3), Duration.ofSeconds(5))).isInstanceOf(AiUnavailableException.class);
        assertThat(requests.get()).isEqualTo(1);
    }

    @Test
    @DisplayName("A timed-out request is retried")
    void timeoutIsRetried() {
        script(HOLD);

        AiProviderResponse r = call(provider(2), Duration.ofMillis(300));

        assertThat(r.content()).isEqualTo(COMPLETION);
        assertThat(requests.get()).isEqualTo(2);
    }

    @Test
    @DisplayName("Logs never contain the API key, the prompt or the completion")
    void logsNeverContainSecretsOrBodies() {
        script(429, 500);
        call(provider(3), Duration.ofSeconds(5));
        script(401);
        assertThatThrownBy(() -> call(provider(3), Duration.ofSeconds(5))).isInstanceOf(AiUnavailableException.class);

        assertThat(logs.list).isNotEmpty();
        for (ILoggingEvent e : logs.list) {
            String line = e.getFormattedMessage() + (e.getThrowableProxy() != null ? e.getThrowableProxy().getMessage() : "");
            assertThat(line).doesNotContain(API_KEY).doesNotContain("SUPER-SECRET").doesNotContain(PROMPT).doesNotContain(COMPLETION);
        }
    }
}
