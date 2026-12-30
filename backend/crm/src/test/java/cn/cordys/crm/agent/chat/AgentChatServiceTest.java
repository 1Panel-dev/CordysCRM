package cn.cordys.crm.agent.chat;

import cn.cordys.common.exception.GenericException;
import cn.cordys.common.util.JSON;
import cn.cordys.crm.agent.client.AgentRunClient;
import cn.cordys.crm.agent.client.AgentRunResult;
import cn.cordys.crm.agent.domain.AgentChatDispatch;
import cn.cordys.crm.agent.domain.AgentChatDispatch.State;
import cn.cordys.crm.agent.domain.AgentMessage;
import cn.cordys.crm.agent.domain.AgentModel;
import cn.cordys.crm.agent.dto.AgentChatRequest;
import cn.cordys.crm.agent.dto.AgentRunCreateRequest;
import cn.cordys.crm.agent.dto.ModelTokenUsage;
import cn.cordys.crm.agent.mapper.ExtAgentChatRequestMapper;
import cn.cordys.crm.agent.mapper.ExtAgentConversationMapper;
import cn.cordys.crm.agent.mcp.AgentMcpConfigService;
import cn.cordys.crm.agent.service.AgentModelSelector;
import cn.cordys.crm.agent.service.AgentModelService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.DirectFieldAccessor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AgentChatServiceTest {

    private static void stubDispatchLookup(DirectFieldAccessor fields, AgentChatDispatch row) {
        fields.setPropertyValue("dispatches", new AgentChatDispatchService(null, null, null) {
            @Override
            public AgentChatDispatch find(AgentChatDispatch.Key key) {
                return row;
            }
        });
    }

    private static AgentModelService trackModelPreferences(AtomicInteger writes) {
        return new AgentModelService() {
            @Override
            public void saveLastSelectedModel(String modelId, String currentUser, String orgId) {
                assertEquals(List.of("model", "user", "org"), List.of(modelId, currentUser, orgId));
                writes.incrementAndGet();
            }
        };
    }

    @ParameterizedTest
    @CsvSource({"BOUND, REQUEST_REJECTED", "CANCELLED, STOPPED", "DELETED, REQUEST_REJECTED"})
    void duplicateRegistrationNeverChangesModelPreference(State state, String code) {
        var history = new AgentConversationService() {
            @Override
            public Map<String, String> savedConversations(List<String> ids, String user, String org) {
                return Map.of();
            }
        };
        var preferences = new AtomicInteger();
        var chat = chatWithCompletedRun("unused", history, null, preferences);
        new DirectFieldAccessor(chat).setPropertyValue("dispatches", new AgentChatDispatchService(null, null, null) {
            @Override
            public long register(AgentChatDispatch.Key key, AgentChatRequest source, AgentRunCreateRequest run,
                                 AgentChatAttachmentService.PreparedAttachments attachments) {
                throw new DuplicateKeyException("request");
            }

            @Override
            public AgentChatDispatch find(AgentChatDispatch.Key key) {
                var row = new AgentChatDispatch();
                row.setDispatchState(state);
                return row;
            }
        });
        var request = new AgentChatRequest();
        request.setRequestId("request");
        request.setConversationId("conversation");
        request.setModelId("model");
        request.setMessage("重复提交");
        var event = chat.chatStream(request, "user", "org", "127.0.0.1").single().block(Duration.ofSeconds(5));
        assertEquals("error", event.event());
        assertEquals(code, AgentRunResult.eventData(event.data()).get("code"));
        assertEquals(0, preferences.get());
    }

    @Test
    void disconnectDuringPreparationStillSavesTheOriginalAnswerOnce() throws Exception {
        var preparing = new CompletableFuture<String>();
        var release = new CompletableFuture<Void>();
        var saved = new CompletableFuture<ChatRecordCollector>();
        var writes = new AtomicInteger();
        var history = new AgentConversationService() {
            @Override
            public Map<String, String> savedConversations(List<String> ids, String user, String org) {
                return Map.of();
            }

            @Override
            public void lockConversation(String id, String user, String org) {
                preparing.complete(id);
                release.orTimeout(10, TimeUnit.SECONDS).join();
            }

            @Override
            public boolean saveHistory(ChatRecordCollector collector, String user, String org) {
                writes.incrementAndGet();
                saved.complete(collector);
                return false;
            }
        };
        var executor = new AgentHistoryExecutor();
        try {
            var preferences = new AtomicInteger();
            var chat = chatWithCompletedRun("回答", history, executor, preferences);
            var request = new AgentChatRequest();
            request.setConversationId("conversation");
            request.setRequestId("request");
            request.setModelId("model");
            request.setMessage("原始问题");
            var browser = chat.chatStream(request, "user", "org", "127.0.0.1").subscribe();
            String id = preparing.get(5, TimeUnit.SECONDS);
            assertEquals(0, preferences.get());
            browser.dispose();
            release.complete(null);
            var record = saved.get(5, TimeUnit.SECONDS);
            assertEquals(1, preferences.get());
            assertEquals(id, record.getConversationId());
            assertEquals("run", record.getRunId());
            assertEquals("原始问题", record.getUserMessage());
            assertTrue(record.getAssistantReply().endsWith("回答"));
        } finally {
            release.complete(null);
            executor.close();
        }
        assertEquals(1, writes.get());
    }

    @Test
    void reconnectWithoutConversationRequiresZeroCursorAndScopedRequest() {
        var chat = new AgentChatService();
        assertThrows(GenericException.class, () -> chat.reconnect(null, "request", 1, "user", "org", false));
        assertThrows(GenericException.class, () -> chat.reconnect(" ", "request", -1, "user", "org", false));
        assertThrows(GenericException.class, () -> chat.reconnect(null, " ", 0, "user", "org", false));
        assertThrows(GenericException.class, () -> chat.reconnect(null, "request", 0, "", "org", false));
        assertThrows(GenericException.class, () -> chat.reconnect(null, "request", 0, "user", "", false));
    }

    private static class ReplayHistory extends AgentConversationService {
        private final String source;
        private final AtomicInteger ownershipChecks = new AtomicInteger();

        ReplayHistory(String source) {
            this.source = source;
        }

        @Override
        public void requireConversation(String id, String user, String org) {
            ownershipChecks.incrementAndGet();
            assertEquals(List.of("conversation", "user", "org"), List.of(id, user, org));
            if ("deleted".equals(source)) {
                throw new GenericException("conversation deleted");
            }
            if ("db-offline".equals(source)) {
                throw new IllegalStateException("private database detail");
            }
        }
    }

    @ParameterizedTest
    @CsvSource({
            "saved,                  ,             ,    , true",
            "missing,                ,             ,    , ",
            "live,            request, conversation, run, false",
            "history-offline, request, conversation, run, false",
            "db-offline,      request, conversation, run, ",
            "deleted,         request, conversation, run, ",
            "live,            Request, conversation, run, ",
            "live,            request,             , run, ",
            "live,            request, conversation,    , "
    })
    void reconnectBeforeFirstFrameResolvesOnlyTheOriginalRun(
            String source, String request, String conversation, String run, Boolean finished) {
        var chat = new AgentChatService();
        var fields = new DirectFieldAccessor(chat);
        stubDispatchLookup(fields, null);
        ReplayHistory history = new ReplayHistory(source) {
            @Override
            public AgentMessage savedRun(String requestId, String user, String org) {
                assertEquals(List.of("request", "user", "org"), List.of(requestId, user, org));
                if (source.endsWith("-offline")) {
                    throw new IllegalStateException("history unavailable");
                }
                if (!"saved".equals(source)) {
                    return null;
                }
                var message = new AgentMessage();
                message.setConversationId("conversation");
                message.setRunId("run");
                return message;
            }
        };
        fields.setPropertyValue("agentConversationService", history);
        var subscriptions = new AtomicInteger();
        fields.setPropertyValue("agentRunClient", new AgentRunClient() {
            @Override
            public RunStatus findRunByRequest(String requestId, String user, String org) {
                assertFalse("saved".equals(source));
                assertEquals(List.of("request", "user", "org"), List.of(requestId, user, org));
                if ("missing".equals(source)) {
                    return null;
                }
                var status = new RunStatus();
                status.setConversationId(conversation);
                status.setRequestId(request);
                status.setRunId(run);
                return status;
            }

            @Override
            public Flux<RunEvent> streamRunEvents(String runId, long lastSequence, String user, String org) {
                subscriptions.incrementAndGet();
                assertEquals(Boolean.FALSE, finished);
                assertEquals(0, lastSequence);
                assertEquals(List.of("run", "user", "org"), List.of(runId, user, org));
                return Flux.just(new RunEvent(1, "run.started", "{\"runId\":\"run\"}"),
                        new RunEvent(2, "run.completed", "{\"runId\":\"run\",\"output\":{\"text\":\"回答\"}}"));
            }
        });
        var events = chat.reconnect(null, "request", 0, "user", "org", false)
                .collectList().block(Duration.ofSeconds(5));
        boolean denied = "deleted".equals(source) || "db-offline".equals(source);
        assertEquals(denied || Boolean.FALSE.equals(finished) ? 1 : 0, history.ownershipChecks.get());
        assertEquals(Boolean.FALSE.equals(finished) ? 1 : 0, subscriptions.get());
        if (finished == null) {
            assertEquals(List.of("error"), events.stream().map(ServerSentEvent::event).toList());
            assertNull(events.getFirst().id());
            if (denied) {
                assertEquals("暂时无法核验原会话，请稍后重试恢复", events.getFirst().data());
            }
            return;
        }
        assertEquals("run", events.getFirst().event());
        assertNull(events.getFirst().id());
        assertEquals(Map.of("runId", "run", "conversationId", "conversation", "userMessageId", "run:user",
                "assistantMessageId", "run:assistant"), AgentRunResult.eventData(events.getFirst().data()));
        assertEquals("reconnect", events.get(1).event());
        assertEquals(finished, AgentRunResult.eventData(events.get(1).data()).get("finished"));
        if (finished) {
            assertEquals(2, events.size());
        } else {
            assertEquals(events.getFirst().data(), events.get(2).data());
            assertEquals("1", events.get(2).id());
            assertEquals("done", events.getLast().event());
            assertEquals("2", events.getLast().id());
        }
    }

    @ParameterizedTest
    @CsvSource({
            "              , conversation, request, run, done",
            "              , Conversation, request, run, error",
            "              , conversation, Request, run, error",
            "              , conversation, request,    , error",
            "history-offline, conversation, request, run, done",
            "db-offline    , conversation, request, run, error",
            "db-offline    , other,        request, run, error",
            "deleted       , conversation, request, run, error",
            "conversation  ,             ,        ,    , reconnect",
            "other         ,             ,        ,    , error"
    })
    void reconnectChecksConversationAndRequestBeforeExposingHistoryOrEvents(
            String marker, String conversation, String request, String run, String expected) {
        boolean historyOffline = "db-offline".equals(marker) || "history-offline".equals(marker);
        boolean noHistory = historyOffline || "deleted".equals(marker) || marker == null;
        var chat = new AgentChatService();
        var fields = new DirectFieldAccessor(chat);
        stubDispatchLookup(fields, null);
        ReplayHistory history = new ReplayHistory(marker) {
            @Override
            public Map<String, String> savedConversations(List<String> ids, String user, String org) {
                if (historyOffline) {
                    throw new IllegalStateException("history unavailable");
                }
                return noHistory ? Map.of() : Map.of("request", marker);
            }
        };
        fields.setPropertyValue("agentConversationService", history);
        var lookups = new AtomicInteger();
        var subscriptions = new AtomicInteger();
        fields.setPropertyValue("agentRunClient", new AgentRunClient() {
            @Override
            public RunStatus findRunByRequest(String requestId, String user, String org) {
                lookups.incrementAndGet();
                assertEquals(List.of("request", "user", "org"), List.of(requestId, user, org));
                var status = new RunStatus();
                status.setConversationId(conversation);
                status.setRequestId(request);
                status.setRunId(run);
                return status;
            }

            @Override
            public Flux<RunEvent> streamRunEvents(String runId, long lastSequence, String user, String org) {
                subscriptions.incrementAndGet();
                assertEquals(12, lastSequence);
                assertEquals(List.of("run", "user", "org"), List.of(runId, user, org));
                return Flux.just(new RunEvent(13, "run.completed", JSON.toJSONString(Map.of(
                        "runId", runId, "output", Map.of("text", "答复")))));
            }
        });

        var events = chat.reconnect("conversation", "request", 12, "user", "org", false)
                .collectList().block(Duration.ofSeconds(5));
        assertEquals(expected, events.getLast().event());
        assertEquals(noHistory ? 1 : 0, lookups.get());
        boolean validRun = "conversation".equals(conversation) && "request".equals(request) && "run".equals(run);
        assertEquals(noHistory && validRun ? 1 : 0, history.ownershipChecks.get());
        assertEquals(expected.equals("done") ? 1 : 0, subscriptions.get());
        if (expected.equals("error")) {
            assertEquals(1, events.size());
            if (noHistory && validRun) {
                assertEquals("暂时无法核验原会话，请稍后重试恢复", events.getFirst().data());
            }
        } else {
            assertEquals("reconnect", events.getFirst().event());
            assertEquals(!noHistory, AgentRunResult.eventData(events.getFirst().data()).get("finished"));
        }
    }

    @Test
    void statusAndReconnectOnlyExposeHistoryThatStillExists() {
        var chat = new AgentChatService();
        var fields = new DirectFieldAccessor(chat);
        stubDispatchLookup(fields, null);
        var lookups = new AtomicInteger();
        fields.setPropertyValue("agentConversationService", new AgentConversationService() {
            @Override
            public Map<String, String> savedConversations(List<String> ids, String user, String org) {
                assertEquals("org", org);
                assertEquals("user", user);
                if (lookups.incrementAndGet() == 1) {
                    assertEquals(List.of("deleted", "request", "missing"), ids);
                } else {
                    assertEquals(List.of("request"), ids);
                }
                return lookups.get() > 3 ? Map.of() : Map.of("request", "conversation");
            }
        });
        var ids = List.of("deleted", "request", "missing");
        assertEquals(Map.of("deleted", false, "request", true, "missing", false), chat.getRequestCompletion(ids, "user", "org"));
        var event = chat.reconnect("conversation", "request", 7, "user", "org", false)
                .single().block(Duration.ofSeconds(5));
        assertEquals("reconnect", event.event());
        assertEquals(true, AgentRunResult.eventData(event.data()).get("finished"));
        assertEquals("error", chat.reconnect("other", "request", 0, "user", "org", false)
                .single().block(Duration.ofSeconds(5)).event());
        assertEquals(3, lookups.get());
        assertEquals(Map.of("request", false), chat.getRequestCompletion(List.of("request"), "user", "org"));
    }

    @Test
    void postingAnAlreadySavedRequestCannotStartOrWriteAnotherRun() {
        var writes = new AtomicInteger();
        var history = new AgentConversationService() {
            @Override
            public void requireConversation(String conversationId, String userId, String organizationId) {
                assertEquals("conversation", conversationId);
            }

            @Override
            public Map<String, String> savedConversations(List<String> ids, String user, String org) {
                assertEquals(List.of("request"), ids);
                return Map.of("request", "conversation");
            }

            @Override
            public boolean saveHistory(ChatRecordCollector collector, String user, String org) {
                writes.incrementAndGet();
                return false;
            }
        };
        var executor = new AgentHistoryExecutor();
        try {
            AgentChatService chat = chatWithCompletedRun("answer", history, executor);
            var request = new AgentChatRequest();
            request.setConversationId("conversation");
            request.setRequestId("request");
            request.setMessage("新输入也不能复用旧请求号");
            var event = chat.chatStream(request, "user", "org", "127.0.0.1").single().block(Duration.ofSeconds(5));
            assertEquals("error", event.event());
            assertTrue(event.data().contains("请求已保存"));
        } finally {
            executor.close();
        }
        assertEquals(0, writes.get());
    }

    @Test
    void cancellingOnAcceptedNeverStartsARunAndReconnectReportsTheSameStop() {
        var history = new ReplayHistory("live") {
            @Override
            public Map<String, String> savedConversations(List<String> ids, String user, String org) {
                return Map.of();
            }

            @Override
            public void lockConversation(String id, String user, String org) {
                assertEquals("conversation", id);
            }
        };
        var executor = new AgentHistoryExecutor();
        try {
            var chat = chatWithCompletedRun("unused", history, executor);
            var request = new AgentChatRequest();
            request.setConversationId("conversation");
            request.setRequestId("request");
            request.setMessage("问题");
            new DirectFieldAccessor(chat).setPropertyValue("agentRunClient", new AgentRunClient() {
                @Override
                public RunStatus createInteractiveRun(AgentRunCreateRequest input, String user, String org) {
                    throw new AssertionError("预取消后不能派发");
                }
            });
            var events = chat.chatStream(request, "user", "org", "127.0.0.1")
                    .doOnNext(frame -> {
                        if ("accepted".equals(frame.event())) {
                            chat.cancelRun("conversation", null, "request", "user", "org");
                        }
                    }).collectList().block(Duration.ofSeconds(5));
            assertEquals(List.of("accepted", "error"), events.stream().map(ServerSentEvent::event).toList());
            assertEquals("STOPPED", AgentRunResult.eventData(events.getLast().data()).get("code"));
            var replay = chat.reconnect(null, "request", 0, "user", "org", false)
                    .single().block(Duration.ofSeconds(5));
            assertEquals(events.getLast().data(), replay.data());
        } finally {
            executor.close();
        }
    }

    @Test
    void syncCannotReuseARegisteredOrCancelledRequest() {
        var chat = new AgentChatService();
        var row = new AgentChatDispatch();
        stubDispatchLookup(new DirectFieldAccessor(chat), row);
        var request = new AgentChatRequest();
        request.setRequestId("request");
        for (var state : State.values()) {
            row.setDispatchState(state);
            assertEquals("请求已登记，请查询原请求", chat.chat(request, "user", "org").getAnswer());
        }
    }

    @ParameterizedTest
    @CsvSource({"REGISTERED, 0", "DISPATCHING, 1"})
    void earlyReconnectRechecksRegistrationBeforeEmittingFrames(State initial, int expectedRemoteLookups) {
        var chat = new AgentChatService();
        var fields = new DirectFieldAccessor(chat);
        var finds = new AtomicInteger();
        var lookups = new AtomicInteger();
        fields.setPropertyValue("dispatches", new AgentChatDispatchService(null, null, null) {
            @Override
            public AgentChatDispatch find(AgentChatDispatch.Key key) {
                assertEquals(new AgentChatDispatch.Key("org", "user", "request"), key);
                var row = new AgentChatDispatch();
                row.setConversationId("conversation");
                if (finds.incrementAndGet() == 1) {
                    row.setDispatchState(initial);
                } else {
                    row.setDispatchState(State.BOUND);
                    row.setSaved(true);
                    row.setRunId("run");
                }
                return row;
            }
        });
        fields.setPropertyValue("agentConversationService", new ReplayHistory("saved"));
        fields.setPropertyValue("agentRunClient", new AgentRunClient() {
            @Override
            public RunStatus findRunByRequest(String id, String user, String org) throws IOException {
                lookups.incrementAndGet();
                throw statusException(404, "");
            }
        });
        var events = chat.reconnect(null, "request", 0, "user", "org", false)
                .collectList().block(Duration.ofSeconds(5));
        assertEquals(List.of("run", "reconnect"), events.stream().map(ServerSentEvent::event).toList());
        assertEquals(true, AgentRunResult.eventData(events.getLast().data()).get("finished"));
        assertEquals(2, finds.get());
        assertEquals(expectedRemoteLookups, lookups.get());
    }

    @ParameterizedTest
    @CsvSource({"BOUND, 404", "DISPATCHING, 403"})
    void authoritativeFailureIsNotRetried(State state, int status) {
        var chat = new AgentChatService();
        var fields = new DirectFieldAccessor(chat);
        var row = new AgentChatDispatch();
        row.setConversationId("conversation");
        row.setDispatchState(state);
        stubDispatchLookup(fields, row);
        var lookups = new AtomicInteger();
        fields.setPropertyValue("agentRunClient", new AgentRunClient() {
            @Override
            public RunStatus findRunByRequest(String id, String user, String org) throws IOException {
                lookups.incrementAndGet();
                throw statusException(status, "");
            }
        });
        var event = chat.reconnect(null, "request", 0, "user", "org", false)
                .single().block(Duration.ofSeconds(5));
        assertEquals("error", event.event());
        assertEquals(1, lookups.get());
    }

    @Test
    void preCancellationCannotHideAnArchivedLegacyAnswer() {
        var chat = new AgentChatService();
        var fields = new DirectFieldAccessor(chat);
        var row = new AgentChatDispatch();
        row.setDispatchState(State.CANCELLED);
        stubDispatchLookup(fields, row);
        fields.setPropertyValue("agentConversationService", new ReplayHistory("saved") {
            @Override
            public AgentMessage savedRun(String requestId, String user, String org) {
                var saved = new AgentMessage();
                saved.setConversationId("conversation");
                saved.setRunId("run");
                return saved;
            }
        });
        var events = chat.reconnect(null, "request", 0, "user", "org", false)
                .collectList().block(Duration.ofSeconds(5));
        assertEquals(List.of("run", "reconnect"), events.stream().map(ServerSentEvent::event).toList());
        assertEquals(Boolean.TRUE, AgentRunResult.eventData(events.getLast().data()).get("finished"));
    }

    @Test
    void failedStopDoesNotReportSuccessOrExposeRemoteError() {
        var chat = new AgentChatService();
        new DirectFieldAccessor(chat).setPropertyValue("agentRunClient", new AgentRunClient() {
            @Override
            public void cancelRun(String id, String user, String org) throws IOException {
                throw new IOException("internal details");
            }
        });
        var error = assertThrows(GenericException.class,
                () -> chat.cancelRun("conversation", "run", null, "user", "org"));
        assertFalse(error.getMessage().contains("internal details"));
        assertThrows(GenericException.class, () -> chat.cancelRun("conversation", null, null, "user", "org"));
    }

    @ParameterizedTest
    @CsvSource({"request, conversation, run, , true", "other, conversation, run, , false",
            "request, other, run, , false", "request, conversation, other, , false",
            "request, conversation, run, 1, false"})
    void cancelWithLegacyRunIdRequiresTheExactUnversionedRun(
            String requestId, String conversationId, String runId, Long version, boolean match) {
        var chat = new AgentChatService();
        var fields = new DirectFieldAccessor(chat);
        stubDispatchLookup(fields, null);
        var history = new ReplayHistory("live");
        fields.setPropertyValue("agentConversationService", history);
        var cancellations = new AtomicInteger();
        fields.setPropertyValue("agentRunClient", new AgentRunClient() {
            @Override
            public RunStatus findRunByRequest(String id, String user, String org) {
                assertEquals(List.of("request", "user", "org"), List.of(id, user, org));
                var run = new RunStatus();
                run.setRequestId(requestId);
                run.setConversationId(conversationId);
                run.setRunId(runId);
                run.setDispatchVersion(version);
                return run;
            }

            @Override
            public void cancelRun(String id, String user, String org) {
                assertEquals(List.of("run", "user", "org"), List.of(id, user, org));
                cancellations.incrementAndGet();
            }
        });
        if (match) {
            chat.cancelRun("conversation", "run", "request", "user", "org");
        } else {
            assertThrows(GenericException.class, () -> chat.cancelRun("conversation", "run", "request", "user", "org"));
        }
        assertEquals(match ? 1 : 0, cancellations.get());
        assertEquals(match ? 1 : 0, history.ownershipChecks.get());
    }

    @ParameterizedTest
    @CsvSource({"false, false", "true, false", "false, true", "true, true"})
    void lostCreateResponseOrSubscriptionOnlyQueriesOriginalRun(boolean created, boolean cancelled) {
        var attempts = new AtomicInteger();
        var writes = new AtomicInteger();
        var history = new ReplayHistory("live") {
            @Override
            public Map<String, String> savedConversations(List<String> ids, String user, String org) {
                return Map.of();
            }

            @Override
            public void lockConversation(String conversationId, String userId, String organizationId) {
                assertEquals("conversation", conversationId);
            }

            @Override
            public boolean saveHistory(ChatRecordCollector collector, String user, String org) {
                writes.incrementAndGet();
                return false;
            }
        };
        var executor = new AgentHistoryExecutor();
        try {
            var chat = chatWithCompletedRun("unused", history, executor);
            var lookups = new AtomicInteger();
            var cancellations = new AtomicInteger();
            new DirectFieldAccessor(chat).setPropertyValue("agentRunClient", new AgentRunClient() {
                @Override
                public RunStatus createInteractiveRun(AgentRunCreateRequest request, String user, String org)
                        throws IOException {
                    attempts.incrementAndGet();
                    if (!created) {
                        throw statusException(504, "");
                    }
                    return createdRun(request);
                }

                @Override
                public RunStatus findRunByRequest(String id, String user, String org) {
                    var status = new RunStatus();
                    status.setRunId("run");
                    status.setConversationId("conversation");
                    status.setRequestId(id);
                    status.setDispatchVersion(lookups.incrementAndGet() == 1 ? 2L : 1L);
                    status.setStatus("running");
                    return status;
                }

                @Override
                public void cancelRun(String id, String user, String org) {
                    assertEquals(List.of("run", "user", "org"), List.of(id, user, org));
                    cancellations.incrementAndGet();
                }

                @Override
                public Flux<RunEvent> streamRunEvents(String runId, long lastSequence, String user, String org) {
                    if (lookups.get() == 0) {
                        return Flux.error(new IOException("stream closed"));
                    }
                    assertEquals(2, lookups.get());
                    return Flux.just(new RunEvent(2, "run.completed", JSON.toJSONString(Map.of(
                            "runId", runId, "conversationId", "conversation", "requestId", "request",
                            "dispatchVersion", 1, "output", Map.of("text", "恢复回答")))));
                }
            });
            var request = new AgentChatRequest();
            request.setConversationId("conversation");
            request.setRequestId("request");
            request.setMessage("原始问题");
            var events = chat.chatStream(request, "user", "org", "127.0.0.1").collectList().block(Duration.ofSeconds(5));
            assertEquals(List.of("accepted", "error"), events.stream().map(ServerSentEvent::event).toList());
            var event = events.getLast();
            assertEquals("error", event.event());
            assertEquals("STREAM_INTERRUPTED", AgentRunResult.eventData(event.data()).get("code"));
            if (cancelled) {
                var dispatches = (AgentChatDispatchService) new DirectFieldAccessor(chat).getPropertyValue("dispatches");
                dispatches.find(new AgentChatDispatch.Key("org", "user", "request")).setCancelRequested(true);
            }
            var mismatch = chat.reconnect(null, "request", 0, "user", "org", false)
                    .single().block(Duration.ofSeconds(5));
            assertEquals("error", mismatch.event());
            assertEquals(0, cancellations.get());
            var resumed = chat.reconnect(null, "request", 0, "user", "org", false)
                    .collectList().block(Duration.ofSeconds(5));
            assertEquals(List.of("run", "reconnect", "chunk", "done"),
                    resumed.stream().map(ServerSentEvent::event).toList());
            assertEquals("恢复回答", resumed.get(2).data());
            assertEquals(cancelled ? 1 : 0, cancellations.get());
        } finally {
            executor.close();
        }
        assertEquals(1, attempts.get());
        assertEquals(0, writes.get());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void completedStreamKeepsFullAnswerWhenHistoryBlocksThenFails(boolean shuttingDown) throws Exception {
        String answer = "跟进建议".repeat(1200) + "😀";
        var writing = new CompletableFuture<ChatRecordCollector>();
        var release = new CompletableFuture<Void>();
        var history = new AgentConversationService() {
            @Override
            public Map<String, String> savedConversations(List<String> ids, String user, String org) {
                return Map.of();
            }

            @Override
            public void lockConversation(String conversationId, String userId, String organizationId) {
                assertEquals("conversation", conversationId);
            }

            @Override
            public boolean saveHistory(ChatRecordCollector collector, String user, String org) {
                writing.complete(collector);
                release.orTimeout(10, TimeUnit.SECONDS).join();
                throw new IllegalStateException("模拟历史写入失败");
            }
        };
        var executor = new AgentHistoryExecutor();
        if (shuttingDown) {
            // 同时覆盖执行器已关停、在流的终态回调线程直接保存的兜底路径。
            executor.close();
        }
        try {
            AgentChatService chat = chatWithCompletedRun(answer, history, executor);
            var request = new AgentChatRequest();
            request.setConversationId("conversation");
            request.setRequestId("request");
            request.setMessage("跟进建议");
            var response = chat.chatStream(request, "user", "org", "127.0.0.1").collectList().toFuture();

            // 历史写入仍在阻塞时就应收到完整终态，长答案应完整进入执行日志。
            ChatRecordCollector collector = writing.get(5, TimeUnit.SECONDS);
            var events = response.get(2, TimeUnit.SECONDS);
            assertEquals(List.of("accepted", "run", "chunk", "done"), events.stream().map(ServerSentEvent::event).toList());
            assertNull(events.getFirst().id());
            assertEquals(Map.of("conversationId", "conversation", "requestId", "request"),
                    AgentRunResult.eventData(events.getFirst().data()));
            assertEquals(answer, events.get(2).data());
            assertEquals("SUCCESS", AgentRunResult.eventData(events.getLast().data()).get("state"));
            assertEquals("127.0.0.1", collector.getCallIp());
            assertTrue(collector.getAssistantReply().endsWith(answer));
            assertEquals(answer, collector.traceSnapshot().fields().get("answer"));
            assertFalse(release.isDone());
        } finally {
            release.complete(null);
            executor.close();
        }
    }

    private static AgentRunClient.RunEvent preview(long sequence, Object text) {
        return new AgentRunClient.RunEvent(sequence, "answer.preview", JSON.toJSONString(Map.of(
                "conversationId", "conversation", "requestId", "request", "dispatchVersion", 1,
                "runId", "run", "text", text, "extra", "不得透传")));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void answerPreviewIsOptInAndNeverCollectedAsAnswer(boolean enabled) throws Exception {
        var saved = new CompletableFuture<ChatRecordCollector>();
        var history = new ReplayHistory("live") {
            @Override
            public Map<String, String> savedConversations(List<String> ids, String user, String org) {
                return Map.of();
            }

            @Override
            public void lockConversation(String id, String user, String org) {
                assertEquals("conversation", id);
            }

            @Override
            public boolean saveHistory(ChatRecordCollector collector, String user, String org) {
                saved.complete(collector);
                return false;
            }
        };
        var executor = new AgentHistoryExecutor();
        String boundary = "临时".repeat(2047) + "😀";
        try {
            var chat = chatWithCompletedRun("unused", history, executor);
            new DirectFieldAccessor(chat).setPropertyValue("agentRunClient", new AgentRunClient() {
                @Override
                public RunStatus createInteractiveRun(AgentRunCreateRequest request, String user, String org) {
                    var body = AgentRunResult.eventData(JSON.toJSONString(request));
                    assertEquals(enabled ? Boolean.TRUE : null, body.get("answerPreview"));
                    return createdRun(request);
                }

                @Override
                public Flux<RunEvent> streamRunEvents(String runId, long last, String user, String org) {
                    return Flux.just(
                            preview(0, "无序号"), preview(1, Map.of("text", "非法类型")),
                            preview(2, boundary + "超限"), preview(3, boundary), preview(4, ""),
                            preview(5, "临时文本\n下一行"),
                            new RunEvent(6, "run.completed", JSON.toJSONString(Map.of(
                                    "runId", runId, "conversationId", "conversation", "requestId", "request",
                                    "dispatchVersion", 1, "output", Map.of("text", "最终结果")))));
                }
            });
            var request = new AgentChatRequest();
            request.setConversationId("conversation");
            request.setRequestId("request");
            request.setMessage("原始问题");
            request.setProgress(false);
            request.setAnswerPreview(enabled);
            var events = chat.chatStream(request, "user", "org", "127.0.0.1")
                    .collectList().block(Duration.ofSeconds(5));
            assertEquals(enabled ? List.of("accepted", "preview", "preview", "preview", "chunk", "done")
                    : List.of("accepted", "chunk", "done"), events.stream().map(ServerSentEvent::event).toList());
            if (enabled) {
                var previews = events.subList(1, 4);
                assertEquals(List.of("3", "4", "5"), previews.stream().map(ServerSentEvent::id).toList());
                assertEquals(List.of(Map.of("text", boundary), Map.of("text", ""), Map.of("text", "临时文本\n下一行")),
                        previews.stream().map(e -> AgentRunResult.eventData(e.data())).toList());
            }
            assertEquals("最终结果", events.get(events.size() - 2).data());
            assertEquals("6", events.getLast().id());
            var record = saved.get(5, TimeUnit.SECONDS);
            assertEquals("最终结果", record.getAssistantReply());
            assertFalse(JSON.toJSONString(record.traceSnapshot().fields()).contains("临时"));
        } finally {
            executor.close();
        }
    }

    @ParameterizedTest
    @CsvSource({"true, running, false, true", "false, running, false, false",
            "true, completed, false, false", "true, running, true, false"})
    void reconnectForwardsOnlyLiveOptedInPreviewsAfterReset(
            boolean enabled, String status, boolean cancelling, boolean shown) {
        var chat = new AgentChatService();
        var fields = new DirectFieldAccessor(chat);
        var entry = new AgentChatDispatch();
        entry.setDispatchState(State.BOUND);
        entry.setDispatchVersion(1);
        entry.setRunId("run");
        entry.setConversationId("conversation");
        entry.setCancelRequested(cancelling);
        stubDispatchLookup(fields, entry);
        fields.setPropertyValue("agentConversationService", new ReplayHistory("live"));
        fields.setPropertyValue("agentRunClient", new AgentRunClient() {
            @Override
            public RunStatus findRunByRequest(String id, String user, String org) {
                var run = new RunStatus();
                run.setRunId("run");
                run.setRequestId(id);
                run.setConversationId("conversation");
                run.setDispatchVersion(1L);
                run.setStatus(status);
                return run;
            }

            @Override
            public void cancelRun(String id, String user, String org) {
                assertTrue(cancelling);
            }

            @Override
            public Flux<RunEvent> streamRunEvents(String runId, long last, String user, String org) {
                assertEquals(999, last);
                return Flux.just(new RunEvent(0, "reset", JSON.toJSONString(Map.of(
                                "runId", runId, "eventEpoch", runId, "conversationId", "conversation",
                                "requestId", "request", "dispatchVersion", 1))),
                        preview(12, "替换预览"),
                        new RunEvent(13, cancelling ? "run.cancelled" : "run.completed", JSON.toJSONString(Map.of(
                                "runId", runId, "conversationId", "conversation", "requestId", "request",
                                "dispatchVersion", 1, "output", Map.of("text", "最终结果")))));
            }
        });
        var events = chat.reconnect("conversation", "request", 999, "user", "org", enabled)
                .collectList().block(Duration.ofSeconds(5));
        assertEquals("reconnect", events.getFirst().event());
        assertEquals("reset", events.get(1).event());
        assertEquals(shown ? "preview" : cancelling ? "error" : "chunk", events.get(2).event());
        if (shown) {
            assertEquals("12", events.get(2).id());
            assertEquals(Map.of("text", "替换预览"), AgentRunResult.eventData(events.get(2).data()));
        }
        assertEquals(cancelling ? "error" : "done", events.getLast().event());
    }

    private static AgentRunClient.RunStatus createdRun(AgentRunCreateRequest request) {
        assertEquals(1L, request.getDispatchVersion());
        var run = new AgentRunClient.RunStatus();
        run.setConversationId(request.getConversationId());
        run.setRequestId(request.getRequestId());
        run.setDispatchVersion(request.getDispatchVersion());
        run.setRunId("run");
        return run;
    }

    private static AgentChatService chatWithCompletedRun(
            String answer, AgentConversationService history, AgentHistoryExecutor executor) {
        return chatWithCompletedRun(answer, history, executor, new AtomicInteger());
    }

    private static AgentChatService chatWithCompletedRun(String answer, AgentConversationService history,
            AgentHistoryExecutor executor, AtomicInteger preferences) {
        var chat = new AgentChatService();
        var fields = new DirectFieldAccessor(chat);
        var conversations = mock(ExtAgentConversationMapper.class);
        when(conversations.previousFeedbackReasons("conversation", "user", "org", 11L)).thenReturn("CONTEXT,OTHER");
        new DirectFieldAccessor(history).setPropertyValue("extAgentConversationMapper", conversations);
        fields.setPropertyValue("agentConversationService", history);
        var row = new AgentChatDispatch();
        var type = ExtAgentChatRequestMapper.class;
        var mapper = (ExtAgentChatRequestMapper) Proxy.newProxyInstance(type.getClassLoader(),
                new Class<?>[]{type}, (proxy, method, args) -> switch (method.getName()) {
                    case "register" -> {
                        ((AgentChatDispatch) args[6]).setRegistrationSeq(11L);
                        row.setConversationId((String) args[1]);
                        row.setDispatchState(State.REGISTERED);
                        yield null;
                    }
                    case "cancel" -> {
                        assertEquals(State.REGISTERED, row.getDispatchState());
                        row.setCancelRequested(true);
                        row.setDispatchState(State.CANCELLED);
                        yield null;
                    }
                    case "claim" -> {
                        if (row.isCancelRequested()) {
                            yield 0;
                        }
                        assertEquals(State.REGISTERED, row.getDispatchState());
                        row.setDispatchState(State.DISPATCHING);
                        row.setDispatchVersion(1L);
                        yield 1;
                    }
                    case "bind" -> {
                        assertEquals(State.DISPATCHING, row.getDispatchState());
                        row.setDispatchState(State.BOUND);
                        row.setRunId((String) args[3]);
                        yield 1;
                    }
                    case "find" -> row;
                    default -> throw new AssertionError(method);
                });
        var attachments = new AgentChatAttachmentService();
        fields.setPropertyValue("dispatches", new AgentChatDispatchService(mapper, history, attachments));
        fields.setPropertyValue("history", new AgentChatHistory(history, executor, null, null));
        fields.setPropertyValue("agentChatAttachmentService", attachments);
        var selector = new AgentModelSelector(null, null) {
            @Override
            public AgentModel selectForChat(String user, String org, String modelId) {
                var model = new AgentModel();
                model.setId("model");
                model.setEnable(true);
                return model;
            }
        };
        fields.setPropertyValue("requests", new AgentChatRequestFactory(selector, trackModelPreferences(preferences),
                new AgentMcpConfigService(), attachments, null));
        fields.setPropertyValue("agentRunClient", new AgentRunClient() {
            @Override
            public RunStatus createInteractiveRun(AgentRunCreateRequest request, String user, String org) {
                assertEquals(State.DISPATCHING, row.getDispatchState());
                var body = AgentRunResult.eventData(JSON.toJSONString(request));
                assertEquals(List.of("CONTEXT", "OTHER"), body.get("feedbackReasons"));
                return createdRun(request);
            }

            @Override
            public Flux<RunEvent> streamRunEvents(String runId, long lastSequence, String user, String org) {
                assertEquals(State.BOUND, row.getDispatchState());
                return Flux.just(
                        new RunEvent(1, "run.started", JSON.toJSONString(Map.of("runId", runId,
                                "conversationId", "conversation", "requestId", "request", "dispatchVersion", 1))),
                        new RunEvent(2, "run.completed", JSON.toJSONString(Map.of(
                                "runId", runId, "conversationId", "conversation", "requestId", "request",
                                "dispatchVersion", 1, "output", Map.of("text", answer)))));
            }
        });
        return chat;
    }

    @Test
    void questionDisplaysKnownValuesAndHintsOnlyDuringTheInteraction() {
        var known = Map.of("名称", "本次创建的客户", "地区", List.of("华东"), "金额", 0);
        var question = Map.of("field", "产品", "label", "意向产品", "multiple", true,
                "hint", "可选多个产品", "options", List.of("A, B"), "internal", "内部字段");
        var payload = AgentChatEventPayload.interactionData(Map.of("type", "questions", "interactionId", "dialog",
                "module", "account", "values", known, "questions", List.of(question)));
        assertEquals("dialog", payload.get("dialogId"));
        assertEquals(false, payload.get("confirmation"));
        assertEquals("account", payload.get("module"));
        assertEquals(known, payload.get("values"));
        assertEquals(List.of(Map.of("prompt", "产品", "title", "意向产品", "selectionType", "MULTIPLE",
                "hint", "可选多个产品", "textInput", false,
                "options", List.of(Map.of("label", "A, B", "description", "", "value", "A, B")))), payload.get("items"));

        var collector = new ChatRecordCollector("request", "conversation", "创建", "user", null, null);
        var adapter = new AgentChatEventAdapter(null, true, false, collector, "user", "org", null);
        var frames = adapter.adapt(new AgentRunClient.RunEvent(1, "interaction.required",
                JSON.toJSONString(Map.of("interaction", Map.of("type", "questions", "interactionId", "dialog",
                        "module", "account", "values", known, "questions", List.of(question))))));
        assertEquals("confirm", frames.getFirst().event());
        assertEquals("", collector.getAssistantReply());
        assertTrue(collector.traceSnapshot().fields().isEmpty());
    }

    @Test
    void confirmationAndMalformedQuestionContextDoNotExposeAdditionalFields() {
        var confirmation = AgentChatEventPayload.interactionData(Map.of("type", "confirmation", "module", "account",
                "title", "确认更新", "description", "操作详情", "values", Map.of("字段", "已知信息")));
        assertEquals(true, confirmation.get("confirmation"));
        assertEquals(List.of(Map.of("prompt", "操作详情", "title", "确认更新", "selectionType", "SINGLE",
                "options", List.of())), confirmation.get("items"));
        assertFalse(confirmation.containsKey("values"));
        assertFalse(confirmation.containsKey("module"));

        for (Object module : List.of("  ", "account\n", Map.of("name", "account"))) {
            var payload = AgentChatEventPayload.interactionData(Map.of("type", "questions", "module", module,
                    "questions", List.of(Map.of("field", "名称", "label", "客户名称"))));
            assertFalse(payload.containsKey("module"));
        }

        var questions = AgentChatEventPayload.interactionData(Map.of("type", "questions", "values", List.of("无效"),
                "questions", List.of(Map.of("field", "名称", "label", "客户名称", "hint", Map.of("raw", "无效")))));
        assertFalse(questions.containsKey("values"));
        assertFalse(questions.containsKey("module"));
        assertEquals(List.of(Map.of("prompt", "名称", "title", "客户名称", "selectionType", "SINGLE",
                "options", List.of(), "textInput", true)), questions.get("items"));
    }

    @Test
    void progressUsesMcpTitleAndFallsBackToMachineName() {
        assertEquals("读取 CRM 表单", AgentChatEventPayload.progressToolTitle(Map.of(
                "tool", "crm_form_get", "toolTitle", "读取 CRM 表单")));
        assertEquals("crm_record_search", AgentChatEventPayload.progressToolTitle(Map.of(
                "tool", "crm_record_search")));
    }

    @Test
    void toolProgressUsesOnlyBoundedSummariesAndCanReplayCompletionIndependently() {
        Map<String, Object> completed = AgentChatEventPayload.toolProgressData(Map.of(
                "toolTitle", "查询客户记录", "status", "succeeded",
                "inputSummary", "  按名称查询客户  ", "outputSummary", "返回 2 条记录",
                "args", Map.of("raw", "原始参数"), "result", "原始结果",
                "details", Map.of("output", "原始详情")), "search", 9, true);
        assertEquals("search", completed.get("actionId"));
        assertEquals(9L, completed.get("sequence"));
        assertEquals("SUCCESS", completed.get("status"));
        assertEquals("查询客户记录", completed.get("actionTitle"));
        assertEquals("已完成：查询客户记录", completed.get("title"));
        assertEquals("返回 2 条记录", completed.get("description"));
        assertEquals(Map.of("input", "按名称查询客户", "output", "返回 2 条记录"), completed.get("details"));
        assertFalse(completed.toString().contains("原始"));

        Map<String, Object> started = AgentChatEventPayload.toolProgressData(Map.of(
                "toolTitle", "查询客户记录", "status", "running",
                "inputSummary", "按名称查询客户", "outputSummary", "不应展示"), "search", 8, false);
        assertEquals(completed.get("actionId"), started.get("actionId"));
        assertEquals(completed.get("actionTitle"), started.get("actionTitle"));
        assertEquals("RUNNING", started.get("status"));
        assertEquals("正在处理：查询客户记录", started.get("title"));
        assertEquals("按名称查询客户", started.get("description"));
        assertEquals(Map.of("input", "按名称查询客户"), started.get("details"));
    }

    @Test
    void toolProgressReplaysOriginalTimeAndOnlyAcceptsCompletedIntegerDuration() {
        String occurredAt = "2026-11-03T12:04:05.123Z";
        Map<String, Object> event = Map.of("occurredAt", occurredAt, "durationMs", 0);
        Map<String, Object> completed = AgentChatEventPayload.toolProgressData(event, "search", 4, true);
        assertEquals(occurredAt, completed.get("timestamp"));
        assertEquals(0L, completed.get("durationMs"));
        assertFalse(AgentChatEventPayload.toolProgressData(event, "search", 3, false).containsKey("durationMs"));
        assertEquals(1234L, AgentChatEventPayload.toolProgressData(
                Map.of("durationMs", 1234L), "search", 4, true).get("durationMs"));
        for (Object invalid : List.of(-10, 3.4, "200", true, Map.of("value", 1))) {
            assertFalse(AgentChatEventPayload.toolProgressData(
                    Map.of("durationMs", invalid), "search", 4, true).containsKey("durationMs"));
        }
    }

    @Test
    void missingOrInvalidEventTimeFallsBackToReceiptTime() {
        Instant before = Instant.now();
        for (Map<String, Object> event : List.<Map<String, Object>>of(
                Map.of(), Map.of("occurredAt", "invalid"), Map.of("occurredAt", 1))) {
            Map<String, Object> progress = AgentChatEventPayload.toolProgressData(event, "search", 4, true);
            Instant timestamp = Instant.parse((String) progress.get("timestamp"));
            assertFalse(timestamp.isBefore(before));
            assertFalse(timestamp.isAfter(Instant.now()));
            assertFalse(progress.containsKey("durationMs"));
        }
    }

    @Test
    void cancellationKeepsOnlyThePublicResultFromTheExpectedProtocol() {
        String result = "运行已取消\n\n删除申请已提交审批，记录尚未删除。";
        assertEquals(result, AgentChatEventPayload.cancelledMessage(Map.of(
                "code", "RUN_CANCELLED", "message", result, "details", "内部信息")));
        for (Map<?, ?> error : List.of(Map.of(), Map.of("code", "RUN_CANCELLED", "message", "  "),
                Map.of("code", "RUN_CANCELLED", "message", Map.of("details", "内部信息")),
                Map.of("code", "OTHER", "message", "内部信息"))) {
            assertEquals("对话已被手动停止", AgentChatEventPayload.cancelledMessage(error));
        }
    }

    @Test
    void toolCompletionDoesNotImplyVerifiedSuccess() {
        Map.of("failed", "FAILED", "cancelled", "CANCELLED", "pending", "PENDING",
                "unknown", "UNKNOWN", "partial", "PARTIAL", "unrecognized", "ENDED").forEach((status, expected) -> {
            Map<String, Object> completed = AgentChatEventPayload.toolProgressData(
                    Map.of("status", status, "toolTitle", "创建跟进记录"), "create", 3, true);
            assertEquals(expected, completed.get("status"));
            assertFalse(completed.get("title").toString().startsWith("已完成"));
        });
        Map<String, Object> legacy = AgentChatEventPayload.toolProgressData(
                Map.of("tool", "crm_record_search"), "search", 5, true);
        assertEquals("ENDED", legacy.get("status"));
        assertEquals("已结束：crm_record_search", legacy.get("title"));
        assertFalse(legacy.containsKey("details"));
        assertFalse(legacy.containsKey("description"));
    }

    @Test
    void toolProgressIgnoresMalformedSummariesAndDoesNotSplitUnicodeCharacters() {
        Map<String, Object> invalid = AgentChatEventPayload.toolProgressData(Map.of(
                "inputSummary", Map.of("text", "原始参数"), "outputSummary", "   ",
                "output", "原始结果", "status", true), "search", 3, true);
        assertFalse(invalid.containsKey("details"));
        assertFalse(invalid.containsKey("description"));
        assertEquals("ENDED", invalid.get("status"));

        Map<String, Object> unsafe = AgentChatEventPayload.toolProgressData(Map.of(
                "inputSummary", "换\n行", "outputSummary", "隐藏\u200B字符"), "search", 4, true);
        assertFalse(unsafe.containsKey("details"));

        String input = "客".repeat(239);
        String output = "客".repeat(238) + "😀";
        Map<String, Object> bounded = AgentChatEventPayload.toolProgressData(Map.of(
                "inputSummary", input + "😀其余输入", "outputSummary", output + "其余输出"), "search", 5, true);
        assertEquals(Map.of("input", input, "output", output), bounded.get("details"));
        assertEquals(output, bounded.get("description"));
    }

    @Test
    void reasoningStagesUpdateOneProgressActionWithoutExposingThinkingText() {
        String occurredAt = "2026-11-03T12:04:05.123Z";
        Map<String, Object> event = Map.of("runId", "run-id", "occurredAt", occurredAt, "text", "思考正文");
        Map<String, Object> started = AgentChatEventPayload.reasoningProgressData(event, 2, false);
        Map<String, Object> completed = AgentChatEventPayload.reasoningProgressData(event, 3, true);

        assertEquals("reasoning-run-id", started.get("actionId"));
        assertEquals(occurredAt, started.get("timestamp"));
        assertEquals(occurredAt, completed.get("timestamp"));
        assertFalse(completed.toString().contains("思考正文"));
        assertEquals(started.get("actionId"), completed.get("actionId"));
        assertEquals("RUNNING", started.get("status"));
        assertEquals("SUCCESS", completed.get("status"));
        assertFalse(started.containsKey("details"));
        assertFalse(completed.containsKey("details"));
    }

    @Test
    void collectsStandardUsageForTheSelectedModel() {
        ChatRecordCollector collector = new ChatRecordCollector(
                "request", "conversation", "hello", "user", null, null);
        collector.setModelId("model-id");

        ModelTokenUsage usage = AgentRunResult.modelTokenUsage(Map.of(
                "usage", Map.of("inputTokens", 12, "outputTokens", 5, "totalTokens", 17)), true);
        collector.collectUsage(usage);

        assertEquals("model-id", collector.getModelId());
        assertEquals(12L, collector.getTokenUsage().getInputTokens());
        assertEquals(5L, collector.getTokenUsage().getOutputTokens());
        assertEquals(1L, collector.getTokenUsage().getSuccessCount());
    }
}
