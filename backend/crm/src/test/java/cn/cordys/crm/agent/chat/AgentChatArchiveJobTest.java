package cn.cordys.crm.agent.chat;

import cn.cordys.common.util.JSON;
import cn.cordys.crm.agent.client.AgentRunClient;
import cn.cordys.crm.agent.domain.AgentChatArchive;
import cn.cordys.crm.agent.domain.AgentChatDispatch;
import cn.cordys.crm.agent.mapper.ExtAgentChatRequestMapper;
import org.apache.commons.codec.digest.DigestUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AgentChatArchiveJobTest {

    private AgentChatArchive item = candidate("run", 0);
    private final Map<String, Object> response = new HashMap<>(Map.of(
            "requestId", "request", "runId", "run", "conversationId", "chat", "dispatchVersion", 1,
            "createdAt", "2026-01-02T00:00:00Z", "status", "completed",
            "usage", Map.of("inputTokens", 12, "outputTokens", 8),
            "output", Map.of("text", "答案", "richAnswer", true, "retryUnsafe", true)));
    private final AgentChatArchive.Snapshot snapshot = new AgentChatArchive.Snapshot();
    private final CompletableFuture<ChatRecordCollector> saved = new CompletableFuture<>();
    private boolean offline;
    private boolean claimed = true;
    private boolean removed;
    private int queries;
    private int binds;
    private int reads;
    private long next;
    private final AgentChatArchiveJob job;

    AgentChatArchiveJobTest() {
        snapshot.setInputSnapshot(JSON.toJSONString(Map.of("message", "问题", "attachmentIds", List.of("file"),
                "picIds", List.of("pic"), "context", Map.of("page", "customer"))));
        snapshot.setInputDigest(DigestUtils.sha256Hex(snapshot.getInputSnapshot()));
        snapshot.setInputVersion(1);
        snapshot.setPolicySnapshot(JSON.toJSONString(Map.of("version", 1, "modelId", "model")));
        var type = ExtAgentChatRequestMapper.class;
        var mapper = (ExtAgentChatRequestMapper) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                (proxy, method, args) -> switch (method.getName()) {
                    case "dueArchives" -> List.of(item);
                    case "claimArchive" -> {
                        assertEquals(item, args[0]);
                        next = (long) args[1];
                        yield claimed ? 1 : 0;
                    }
                    case "archiveInput" -> {
                        reads++;
                        assertEquals(List.of(item, "run", next), List.of(args));
                        yield removed ? null : snapshot;
                    }
                    default -> throw new AssertionError(method);
                });
        var dispatches = new AgentChatDispatchService(mapper, null, null) {
            @Override
            public boolean bind(AgentChatDispatch.Key key, String conversation, long version, AgentRunClient.RunStatus run) {
                assertEquals(item.key(), key);
                assertEquals("chat", conversation);
                assertEquals("run", run.getRunId());
                assertEquals(1, version);
                binds++;
                return true;
            }
        };
        var client = new AgentRunClient() {
            @Override
            public Map<String, Object> readArchiveSnapshot(String runId, String request, String user, String org)
                    throws IOException {
                assertEquals(item.runId(), runId);
                assertEquals(List.of("request", "user", "org"), List.of(request, user, org));
                queries++;
                if (offline) {
                    throw new IOException("unavailable");
                }
                return response;
            }
        };
        var history = new AgentChatHistory(null, null, null, null) {
            @Override
            void saveHistory(ChatRecordCollector collector, String user, String org) {
                assertEquals("user", user);
                assertEquals("org", org);
                assertTrue(saved.complete(collector));
            }
        };
        job = new AgentChatArchiveJob(mapper, dispatches, client, history);
    }

    private static AgentChatArchive candidate(String run, int attempts) {
        return new AgentChatArchive(42, 1, attempts, "org", "user", "request", "chat", 1, run);
    }

    @AfterEach
    void close() {
        job.close();
    }

    @Test
    void scanRestoresOnlyTheFrozenInputAndFinalAnswer() throws Exception {
        item = candidate(null, 0);
        // 发布前已登记的请求仍带旧窗口字段，补查时应正常恢复原模型归属。
        snapshot.setPolicySnapshot(JSON.toJSONString(Map.of("version", 1, "modelId", "model", "contextWindow", 32768)));
        job.scan();
        var record = saved.get(5, TimeUnit.SECONDS);
        assertEquals(1, queries);
        assertEquals(1, binds);
        assertEquals("问题", record.getUserMessage());
        assertEquals("customer", record.getContext().page());
        assertEquals(List.of("file"), record.getAttachmentIds());
        assertEquals(List.of("pic"), record.getPicIds());
        assertEquals(42L, record.getRegistrationSeq());
        assertEquals(Instant.parse("2026-01-02T00:00:00Z"), record.getStartedAt());
        assertEquals("done", record.getMessageStatus());
        assertTrue(record.isDone());
        assertTrue(record.getAssistantReply().contains("答案"));
        assertTrue(record.getAssistantReply().contains("retryUnsafe"));
        assertEquals("model", record.getModelId());
        var usage = record.getTokenUsage();
        assertEquals(12L, usage.getInputTokens());
        assertEquals(8L, usage.getOutputTokens());
    }

    @ParameterizedTest
    @CsvSource({"failed, RUN_FAILED, failed", "cancelled, RUN_CANCELLED, stopped"})
    void trustedTerminalIncludesFailureTextAndUsage(String state, String code, String status) {
        response.put("status", state);
        response.put("error", Map.of("code", code, "message", "原始终态 java.net.ConnectException"));
        response.remove("output");
        job.reconcile(item);
        var record = saved.getNow(null);
        assertNotNull(record);
        assertEquals(status, record.getMessageStatus());
        assertTrue(record.getAssistantReply().endsWith("原始终态 java.net.ConnectException"));
        assertEquals(1L, record.getTokenUsage().getFailureCount());
    }

    @Test
    void mismatchedTerminalErrorNeverBindsAnUnconfirmedRun() {
        item = candidate(null, 0);
        response.put("status", "cancelled");
        response.put("error", Map.of("code", "RUN_FAILED", "message", "执行失败"));
        job.reconcile(item);
        assertEquals(0, binds);
        assertEquals(0, reads);
        assertNull(saved.getNow(null));
    }

    @ParameterizedTest
    @ValueSource(strings = {"requestId", "conversationId", "runId", "dispatchVersion", "status", "output",
            "offline", "running", "removed", "digest", "inputVersion", "policy"})
    void invalidOrIncompleteSnapshotNeverWritesHistory(String condition) {
        switch (condition) {
            case "offline" -> offline = true;
            case "removed" -> removed = true;
            case "digest" -> snapshot.setInputDigest("changed");
            case "inputVersion" -> snapshot.setInputVersion(2);
            case "policy" -> snapshot.setPolicySnapshot("{}");
            case "running" -> {
                item = candidate(null, 0);
                response.put("status", "running");
            }
            case "dispatchVersion" -> response.put(condition, 2);
            default -> response.put(condition, "other");
        }
        job.reconcile(item);
        assertEquals(1, queries);
        assertEquals(condition.equals("running") ? 1 : 0, binds);
        assertEquals(List.of("removed", "digest", "inputVersion", "policy").contains(condition) ? 1 : 0, reads);
        assertNull(saved.getNow(null));
    }

    @Test
    void fractionalDispatchVersionCannotBindOrArchive() {
        item = candidate(null, 0);
        response.put("dispatchVersion", 1.5);
        job.reconcile(item);
        assertEquals(0, binds);
        assertEquals(0, reads);
        assertNull(saved.getNow(null));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "invalid/run", "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"})
    void malformedRunIdNeverBindsAnUnconfirmedRun(String runId) {
        item = candidate(null, 0);
        response.put("runId", runId);
        job.reconcile(item);
        assertEquals(0, binds);
        assertEquals(0, reads);
        assertNull(saved.getNow(null));
    }

    @Test
    void competingWorkerDoesNotQueryAndBackoffIsBounded() {
        item = candidate("run", 999);
        claimed = false;
        long before = System.currentTimeMillis();
        job.reconcile(item);
        long limit = TimeUnit.HOURS.toMillis(3);
        assertTrue(next >= before + limit && next <= System.currentTimeMillis() + limit);
        assertEquals(0, queries);
        assertNull(saved.getNow(null));
    }
}
