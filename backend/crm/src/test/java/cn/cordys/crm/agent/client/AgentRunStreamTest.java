package cn.cordys.crm.agent.client;

import cn.cordys.common.util.JSON;
import cn.cordys.crm.agent.dto.AgentConfirmRequest;
import cn.cordys.crm.agent.dto.AgentRunCreateRequest;
import cn.cordys.crm.system.domain.UserKey;
import cn.cordys.crm.system.service.UserKeyService;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.DirectFieldAccessor;

import java.io.IOException;
import java.net.ConnectException;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AgentRunStreamTest {

    private static final Duration DEADLINE = Duration.ofSeconds(5);
    private final AgentRunClient client = new AgentRunClient() {
        @Override
        protected Map<String, String> resolveUserHeaders(String userId, boolean createIfAbsent) {
            return Map.of("X-Test-User", userId);
        }
    };
    private final List<String> cursors = new CopyOnWriteArrayList<>();
    private HttpServer server;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        client.httpClient = HttpClient.newHttpClient();
        client.normalizedBaseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
        client.httpClient.shutdownNow();
    }

    @ParameterizedTest
    @CsvSource({
            "202, dialog, true,  true,  false",
            "202, other,  true,  false, false",
            "202, dialog, false, false, false",
            "404, 交互已失效, false, false, true",
            "404, 接口不存在, false, false, false",
            "503, 交互已失效, false, false, false"
    })
    void interactionRequiresMatchingReceiptAndOnlyExplicitExpiryClosesTheDialog(
            int status, String value, boolean accepted, boolean success, boolean expired) {
        new DirectFieldAccessor(client).setPropertyValue("callTimeout", DEADLINE);
        server.createContext("/api/v1/interactions/dialog/response", exchange -> {
            try (exchange) {
                var response = status == 202 ? Map.of("interactionId", value, "accepted", accepted)
                        : Map.of("detail", value);
                byte[] bytes = JSON.toJSONBytes(response);
                exchange.sendResponseHeaders(status, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        var input = new AgentConfirmRequest();
        input.setOutcome(AgentConfirmRequest.Outcome.ANSWERED);
        input.setAnswers(Map.of("question", "answer"));
        var result = client.respondToInteraction("dialog", input, "user", "org");
        assertEquals("dialog", result.getDialogId());
        assertEquals(success, result.isSuccess());
        assertEquals(expired, result.isExpired());
    }

    @ParameterizedTest
    @ValueSource(strings = {"request", "other"})
    void cancellationReceiptMustIdentifyTheOriginalRequest(String echoed) throws Exception {
        new DirectFieldAccessor(client).setPropertyValue("callTimeout", DEADLINE);
        server.createContext("/api/v1/runs/by-request/request", exchange -> {
            try (exchange) {
                byte[] bytes = JSON.toJSONBytes(Map.of("requestId", echoed, "pending", true, "cancelled", false));
                exchange.sendResponseHeaders(202, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        if ("request".equals(echoed)) {
            client.cancelRunByRequest("request", "user", "org");
        } else {
            assertThrows(IOException.class, () -> client.cancelRunByRequest("request", "user", "org"));
        }
    }

    @Test
    void archiveReadsOnlyTheOriginalRunWithAnExistingValidKey() throws Exception {
        var keys = new CopyOnWriteArrayList<UserKey>();
        new DirectFieldAccessor(client).setPropertyValue("userKeyService", new UserKeyService() {
            @Override
            public List<UserKey> getUserKeysInfo(String user) {
                assertEquals("user", user);
                return keys;
            }

            @Override
            public void addUserKey(String user) {
                throw new AssertionError("后台核对不能补建密钥");
            }
        });
        var paths = new CopyOnWriteArrayList<String>();
        server.createContext("/api/v1/runs", exchange -> {
            try (exchange) {
                paths.add(exchange.getRequestMethod() + " " + exchange.getRequestURI().getRawPath()
                        + " " + exchange.getRequestHeaders().getFirst("X-Org-Id")
                        + " " + exchange.getRequestHeaders().getFirst("X-Access-Key"));
                var result = JSON.toJSONBytes(Map.of("runId", "run"));
                exchange.sendResponseHeaders(200, result.length);
                exchange.getResponseBody().write(result);
            }
        });
        assertThrows(IOException.class, () -> client.readArchiveSnapshot(null, "r:1", "user", "org"));
        var key = new UserKey();
        key.setCreateUser("User");
        key.setAccessKey("sample");
        key.setSecretKey("test");
        key.setEnable(true);
        key.setForever(true);
        keys.add(key);
        assertThrows(IOException.class, () -> client.readArchiveSnapshot(null, "r:1", "user", "org"));
        key.setCreateUser("user");
        key.setForever(false);
        key.setExpireTime(1L);
        assertThrows(IOException.class, () -> client.readArchiveSnapshot(null, "r:1", "user", "org"));
        key.setForever(true);
        key.setEnable(false);
        assertThrows(IOException.class, () -> client.readArchiveSnapshot(null, "r:1", "user", "org"));
        key.setEnable(true);
        assertEquals("run", client.readArchiveSnapshot(null, "r:1", "user", "org").get("runId"));
        assertEquals("run", client.readArchiveSnapshot("run", "r:1", "user", "org").get("runId"));
        assertEquals(List.of("GET /api/v1/runs/by-request/r%3A1 org sample", "GET /api/v1/runs/run org sample"), paths);
    }

    @Test
    void dispatchVersionSurvivesCreationAndLookupButLegacyClientsOmitIt() throws Exception {
        new DirectFieldAccessor(client).setPropertyValue("callTimeout", DEADLINE);
        var request = AgentRunCreateRequest.builder().requestId("request").conversationId("conversation")
                .model(AgentRunCreateRequest.Model.builder().id("model").name("test").version(42L).build()).build();
        assertFalse(JSON.toJSONString(request).contains("dispatchVersion"));
        var sent = new CompletableFuture<String>();
        var token = new CompletableFuture<String>();
        server.createContext("/api/v1/runs", exchange -> {
            try (exchange) {
                if ("POST".equals(exchange.getRequestMethod())) {
                    token.complete(exchange.getRequestHeaders().getFirst("X-Agent-Dispatch-Token"));
                    sent.complete(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                }
                var result = JSON.toJSONBytes(Map.of("runId", "run", "conversationId", "conversation",
                        "requestId", "request", "dispatchVersion", 1, "duplicate", false, "eventsUrl", "/events"));
                exchange.sendResponseHeaders("POST".equals(exchange.getRequestMethod()) ? 202 : 200, result.length);
                exchange.getResponseBody().write(result);
            }
        });
        var created = client.createInteractiveRun(request.toBuilder().dispatchVersion(1L)
                .dispatchToken("private-token").build(), "user", "org");
        assertEquals("private-token", token.get(5, TimeUnit.SECONDS));
        assertFalse(sent.get(5, TimeUnit.SECONDS).contains("private-token"));
        var body = AgentRunResult.eventData(sent.get(5, TimeUnit.SECONDS));
        assertEquals(1, body.get("dispatchVersion"));
        assertFalse(((Map<?, ?>) body.get("model")).containsKey("version"));
        assertEquals("run", created.getRunId());
        assertEquals(1L, created.getDispatchVersion());
        assertEquals(1L, client.findRunByRequest("request", "user", "org").getDispatchVersion());
    }

    @Test
    void resetWithNoIdClearsTheOldCursorAndDoesNotDropTheSnapshot() {
        server.createContext("/api/v1/runs/run/events", exchange -> {
            try (exchange) {
                recordCursor(exchange);
                assertEquals("run", exchange.getRequestHeaders().getFirst("X-Event-Epoch"));
                var frames = ("event: reset\ndata: {\"eventEpoch\":\"run\"}\n\n"
                        + "id: 1\nevent: run.started\ndata: {}\n\n"
                        + "id: 1\nevent: run.started\ndata: {}\n\n"
                        + "id: 5\nevent: run.completed\ndata: {}\n\n").getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, frames.length);
                exchange.getResponseBody().write(frames);
            }
        });
        var events = client.streamRunEvents("run", 500, "user", "org").collectList().block(DEADLINE);
        assertEquals(List.of("500"), cursors);
        assertEquals(List.of("reset", "run.started", "run.completed"),
                events.stream().map(AgentRunClient.RunEvent::event).toList());
        assertEquals(List.of(0L, 1L, 5L), events.stream().map(AgentRunClient.RunEvent::sequence).toList());
    }

    @Test
    void resumeOnlyCompleteFramesAndKeepLongRichAnswer() {
        String answer = "答复😀".repeat(40000);
        String output = "{\"text\":\"" + answer + "\",\"richAnswer\":true,\"retryUnsafe\":true,"
                + "\"sources\":[{\"type\":\"customer\",\"id\":\"abc\"}]}";
        server.createContext("/api/v1/runs/run/events", exchange -> {
            try (exchange) {
                recordCursor(exchange);
                exchange.sendResponseHeaders(200, 0);
                var body = exchange.getResponseBody();
                body.write(": keep-alive\r\n\r\nid: 1001\r\nevent: run.started\r\ndata: {}\r\n\r\n"
                        .getBytes(StandardCharsets.UTF_8));
                body.write("id: 1002\nevent: run.completed\ndata: {\"output\":".getBytes(StandardCharsets.UTF_8));
                if (cursors.size() > 1) {
                    body.write(("\ndata: " + output + "}\n\n").getBytes(StandardCharsets.UTF_8));
                }
            }
        });

        var events = client.streamRunEvents("run", 1000, "user", "org").collectList().block(DEADLINE);
        assertEquals(List.of("1000", "1001"), cursors);
        assertEquals(List.of(new AgentRunClient.RunEvent(1001, "run.started", "{}"),
                new AgentRunClient.RunEvent(1002, "run.completed", "{\"output\":\n" + output + "}")), events);
    }

    @ParameterizedTest
    @ValueSource(ints = {200, 409})
    void interruptedTwiceDoesNotMarkAnAnswerReady(int status) {
        server.createContext("/", exchange -> {
            try (exchange) {
                recordCursor(exchange);
                exchange.sendResponseHeaders(status, 0);
                if (status == 409) {
                    return;
                }
                exchange.getResponseBody().write("id: 1\nevent: run.started\ndata: {}\n\n".getBytes(StandardCharsets.UTF_8));
            }
        });
        var failure = assertThrows(RuntimeException.class,
                () -> client.streamRunEvents("run", 0, "user", "org").blockLast(DEADLINE));
        assertInstanceOf(ConnectException.class, failure.getCause());
        assertEquals(List.of("", status == 200 ? "1" : ""), cursors);
    }

    @Test
    void exhaustedStreamRecoversOnlyTheOriginalTerminalSnapshot() {
        serveInterruptedRun("completed", "conversation", "request", "run", true);
        var result = client.streamCreatedRun("run", "conversation", "request", "user", "org")
                .collectList().block(DEADLINE);
        assertEquals(List.of("run.started", "run.completed"), result.stream().map(AgentRunClient.RunEvent::event).toList());
        assertEquals(0, result.getLast().sequence());
        assertTrue(result.getLast().data().contains("原始回复"));
        assertTrue(result.getLast().data().contains("totalTokens"));
        assertEquals(List.of("", "1", "snapshot"), cursors);
    }

    @Test
    void interruptedResetRestoresStartBeforeTheRecoveredAnswer() {
        serveInterruptedRun("completed", "conversation", "request", "run", false);
        server.createContext("/api/v1/runs/run/events", exchange -> {
            try (exchange) {
                recordCursor(exchange);
                String frame = cursors.size() == 1 ? "id: 1\nevent: run.started\ndata: {}\n\n"
                        : "event: reset\ndata: {\"eventEpoch\":\"run\"}\n\n";
                byte[] bytes = frame.getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        var result = client.streamCreatedRun("run", "conversation", "request", "user", "org")
                .collectList().block(DEADLINE);
        assertEquals(List.of("run.started", "reset", "run.started", "run.completed"),
                result.stream().map(AgentRunClient.RunEvent::event).toList());
        assertEquals(List.of(1L, 0L, 0L, 0L), result.stream().map(AgentRunClient.RunEvent::sequence).toList());
        assertEquals(List.of("", "1", "snapshot"), cursors);
    }

    @ParameterizedTest
    @CsvSource({"running,conversation,request,run", "completed,other,request,run",
            "completed,conversation,other,run", "completed,conversation,request,other"})
    void unknownOrMismatchedSnapshotNeverCompletesHistory(String state, String conversation, String request, String run) {
        serveInterruptedRun(state, conversation, request, run, false);
        var error = assertThrows(RuntimeException.class, () ->
                client.streamCreatedRun("run", "conversation", "request", "user", "org").blockLast(DEADLINE));
        assertInstanceOf(ConnectException.class, error.getCause());
        assertEquals(List.of("", "", "snapshot"), cursors);
    }

    @ParameterizedTest
    @ValueSource(strings = {"failed", "cancelled"})
    void snapshotBeforeFirstEventRestoresRunIdentityAndFailure(String status) {
        serveInterruptedRun(status, "conversation", "request", "run", false);
        var events = client.streamCreatedRun("run", "conversation", "request", "user", "org")
                .collectList().block(DEADLINE);
        assertEquals(List.of("run.started", "run." + status), events.stream().map(AgentRunClient.RunEvent::event).toList());
        assertEquals("run", AgentRunResult.eventData(events.getFirst().data()).get("runId"));
        assertEquals(List.of("", "", "snapshot"), cursors);
    }

    private void serveInterruptedRun(String status, String conversation, String request, String run, boolean started) {
        server.createContext("/api/v1/runs/run", exchange -> {
            try (exchange) {
                assertEquals("GET", exchange.getRequestMethod());
                assertEquals("user", exchange.getRequestHeaders().getFirst("X-Test-User"));
                assertEquals("org", exchange.getRequestHeaders().getFirst("X-Org-Id"));
                exchange.sendResponseHeaders(200, 0);
                if (exchange.getRequestURI().getPath().endsWith("/events")) {
                    recordCursor(exchange);
                    if (started && cursors.size() == 1) {
                        exchange.getResponseBody().write("id: 1\nevent: run.started\ndata: {}\n\n".getBytes(StandardCharsets.UTF_8));
                    }
                    return;
                }
                cursors.add("snapshot");
                String data = """
                        {"runId":"%s","conversationId":"%s","requestId":"%s","status":"%s",
                        "output":{"text":"原始回复"},"usage":{"totalTokens":12},"error":{"code":"%s","message":"已结束"}}
                        """.formatted(run, conversation, request, status,
                                "cancelled".equals(status) ? "RUN_CANCELLED" : "RUN_FAILED");
                exchange.getResponseBody().write(data.getBytes(StandardCharsets.UTF_8));
            }
        });
    }

    @Test
    void recoveredStartCarriesDispatchBindingWithoutInventingACursorOrAcceptingBrokenOutput() {
        Map<String, Object> snapshot = Map.of("status", "completed", "runId", "run",
                "conversationId", "conversation", "requestId", "request",
                "dispatchVersion", 7, "createdAt", "2026-03-02T05:05:00Z");
        assertTrue(AgentRunResult.restore(snapshot, "run", "conversation", "request", false).isEmpty());
        var completed = new LinkedHashMap<>(snapshot);
        completed.put("output", Map.of("text", 123));
        assertTrue(AgentRunResult.restore(completed, "run", "conversation", "request", false).isEmpty());
        completed.put("output", Map.of("text", "已完成"));
        var events = AgentRunResult.restore(completed, "run", "conversation", "request", false);
        assertEquals(List.of(0L, 0L), events.stream().map(AgentRunClient.RunEvent::sequence).toList());
        assertEquals(Map.of("runId", "run", "conversationId", "conversation", "requestId", "request",
                "dispatchVersion", 7, "occurredAt", "2026-03-02T05:05:00Z"),
                AgentRunResult.eventData(events.getFirst().data()));
        assertEquals(List.of(events.getLast()),
                AgentRunResult.restore(completed, "run", "conversation", "request", true));
    }

    @Test
    void invalidTerminalSnapshotsDoNotGenerateFailureOrCancellationFrames() {
        for (String status : List.of("failed", "cancelled")) {
            String expectedCode = "cancelled".equals(status) ? "RUN_CANCELLED" : "RUN_FAILED";
            String otherCode = "cancelled".equals(status) ? "RUN_FAILED" : "RUN_CANCELLED";
            for (Map<?, ?> error : List.of(Map.of("message", "没有错误码"), Map.of("code", expectedCode),
                    Map.of("message", 123, "code", expectedCode), Map.of("message", "错配", "code", otherCode))) {
                var snapshot = Map.of("runId", "run", "conversationId", "conversation", "requestId", "request",
                        "status", status, "error", error);
                assertTrue(AgentRunResult.restore(snapshot, "run", "conversation", "request", false).isEmpty());
            }
        }
    }

    @Test
    void lookupTimesOutWhenServerStopsAfterHeaders() {
        new DirectFieldAccessor(client).setPropertyValue("callTimeout", Duration.ofMillis(700));
        var headersSent = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        server.createContext("/api/v1/runs/by-request/request", exchange -> {
            try (exchange) {
                exchange.sendResponseHeaders(200, 0);
                exchange.getResponseBody().write('{');
                exchange.getResponseBody().flush();
                headersSent.countDown();
                release.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        });

        try {
            assertThrows(HttpTimeoutException.class, () -> client.findRunByRequest("request", "user", "org"));
            assertEquals(0, headersSent.getCount());
        } finally {
            release.countDown();
        }
    }

    @Test
    void rejectedRequestKeepsStatusAndIsNotRetried() {
        server.createContext("/", exchange -> {
            try (exchange) {
                recordCursor(exchange);
                exchange.sendResponseHeaders(403, -1);
            }
        });
        var failure = assertThrows(RuntimeException.class,
                () -> client.streamRunEvents("run", 0, "user", "org").blockLast(DEADLINE));
        assertEquals("Agent 权限不足, 请联系管理员开通", AgentRunFailure.friendlyMessage(failure, "未知"));
        assertEquals(List.of(""), cursors);
    }

    @Test
    void cancellingReaderReleasesTheHttpConnectionWithoutWaitingForServerEof() throws Exception {
        var release = new CompletableFuture<Void>();
        var first = new CompletableFuture<AgentRunClient.RunEvent>();
        server.createContext("/", exchange -> {
            try (exchange) {
                exchange.sendResponseHeaders(200, 0);
                var body = exchange.getResponseBody();
                body.write("id: 1\nevent: run.started\ndata: {}\n\n".getBytes(StandardCharsets.UTF_8));
                body.flush();
                release.orTimeout(10, TimeUnit.SECONDS).join();
            }
        });
        try {
            var reader = client.streamRunEvents("run", 0, "user", "org")
                    .subscribe(first::complete, first::completeExceptionally);
            assertEquals("run.started", first.get(5, TimeUnit.SECONDS).event());
            reader.dispose();
            client.httpClient.shutdown();
            assertTrue(client.httpClient.awaitTermination(DEADLINE));
            assertFalse(release.isDone());
        } finally {
            release.complete(null);
        }
    }

    private void recordCursor(HttpExchange exchange) {
        var headers = exchange.getRequestHeaders();
        assertEquals("GET", exchange.getRequestMethod());
        assertEquals("org", headers.getFirst("X-Org-Id"));
        assertEquals("user", headers.getFirst("X-Test-User"));
        cursors.add(headers.getFirst("Last-Event-ID") == null ? "" : headers.getFirst("Last-Event-ID"));
    }
}
