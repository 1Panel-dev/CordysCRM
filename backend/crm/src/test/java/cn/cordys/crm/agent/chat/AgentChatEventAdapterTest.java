package cn.cordys.crm.agent.chat;

import cn.cordys.common.exception.GenericException;
import cn.cordys.common.util.JSON;
import cn.cordys.crm.agent.client.AgentRunClient;
import cn.cordys.crm.agent.client.AgentRunResult;
import org.junit.jupiter.api.Test;
import org.springframework.http.codec.ServerSentEvent;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class AgentChatEventAdapterTest {

    private final AgentActionService actions = mock(AgentActionService.class);
    private final ChatRecordCollector collector = new ChatRecordCollector("req", "conv", "问", "user", null, null);

    @Test
    void resetChecksOwnershipBeforeRestartingLegacyProgressNumbers() {
        collector.setRunId("run");
        var adapter = new AgentChatEventAdapter(actions, true, true, collector, "user", "org", 3L);
        assertEquals("action-1", actionId(adapter, "tool.started"));
        assertEquals("action-2", actionId(adapter, "tool.started"));
        assertThrows(GenericException.class, () -> adapter.adapt(event("reset", Map.of("eventEpoch", "other"))));
        assertThrows(GenericException.class, () -> adapter.adapt(event("reset", Map.of(
                "eventEpoch", "run", "dispatchVersion", 2))));
        assertEquals("action-2", actionId(adapter, "tool.completed"));
        ServerSentEvent<String> reset = adapter.adapt(event("reset", Map.of("eventEpoch", "run"))).getFirst();
        assertNull(reset.id());
        assertEquals("reset", reset.event());
        assertEquals("action-1", actionId(adapter, "tool.completed"));
        assertTrue(adapter.adapt(event("tool.unknown", Map.of())).isEmpty());
    }

    @Test
    void resetReplacesStaleHistoryFramesWithoutErasingObservedToolFailuresFromTrace() {
        collector.setRunId("run");
        var adapter = new AgentChatEventAdapter(actions, true, true, collector, "user", "org", 3L);
        adapter.adapt(event("run.started", Map.of()));
        adapter.adapt(event(2, "tool.completed", Map.of("actionId", "prior", "status", "failed")));
        adapter.adapt(event(3, "tool.started", Map.of("actionId", "stale")));
        String previous = collector.getAssistantReply();
        assertThrows(GenericException.class, () -> adapter.adapt(event(0, "reset", Map.of("eventEpoch", "other"))));
        assertEquals(previous, collector.getAssistantReply());

        adapter.adapt(event(0, "reset", Map.of("eventEpoch", "run", "lastSequence", 300)));
        assertEquals("", collector.getAssistantReply());
        String start = adapter.adapt(event("run.started", Map.of())).getFirst().data();
        String next = adapter.adapt(event(301, "tool.completed", Map.of(
                "actionId", "next", "status", "succeeded"))).getFirst().data();
        adapter.adapt(event(302, "run.completed", Map.of("output", Map.of("text", "最终答复"))));
        assertEquals(start + next + "最终答复", collector.getAssistantReply());
        assertEquals("partial", collector.traceStatus());
        assertEquals(2, collector.traceSnapshot().fields().get("toolCount"));
        assertEquals(1, collector.traceSnapshot().fields().get("toolIssueCount"));
    }

    @Test
    void disabledProgressStillChecksRunOwnershipAndNeverStoresPrivateInteractions() {
        collector.setRunId("run");
        var adapter = new AgentChatEventAdapter(actions, false, true, collector, "user", "org", 3L);
        assertThrows(GenericException.class, () -> adapter.adapt(event("tool.started", Map.of("runId", "other"))));
        assertTrue(adapter.adapt(event("tool.completed", Map.of("status", "failed"))).isEmpty());
        var interaction = Map.of("writeId", "hidden");
        assertTrue(adapter.adapt(event("interaction.required", Map.of("interaction", interaction))).isEmpty());
        verify(actions).visible(interaction, "run", "user", "org");
        assertEquals("", collector.getAssistantReply());
        assertFalse(collector.traceSnapshot().fields().containsKey("tools"));
    }

    @Test
    void malformedCompletionNeverBecomesASuccessfulHistory() {
        collector.setRunId("run");
        var adapter = new AgentChatEventAdapter(actions, true, true, collector, "user", "org", 3L);
        for (Object output : List.of(Map.of(), Map.of("text", 42), "invalid")) {
            var terminal = event("run.completed", Map.of("output", output));
            assertThrows(GenericException.class, () -> adapter.adapt(terminal));
            assertFalse(collector.isDone());
            assertEquals("", collector.getAssistantReply());
        }
        var successful = adapter.adapt(event("run.completed", Map.of("output", Map.of("text", ""))));
        assertEquals("done", successful.getLast().event());
        assertTrue(collector.isDone());
    }

    @Test
    void snapshotRecoveryUsesCockpitTimestampsForDuration() {
        collector.setRunId("run");
        var adapter = new AgentChatEventAdapter(actions, false, false, collector, "user", "org", 3L);
        Map<String, Object> snapshot = Map.of("runId", "run", "conversationId", "conv", "requestId", "req",
                "dispatchVersion", 3, "status", "completed", "output", Map.of("text", "完成"),
                "createdAt", "2026-03-02T05:05:00Z", "finishedAt", "2026-03-02T05:05:01.250Z");
        adapter.adapt(event("run.started", Map.of("occurredAt", snapshot.get("createdAt"))));
        adapter.adapt(event("run.completed", snapshot));
        assertEquals(1250L, collector.traceSnapshot().fields().get("durationMs"));
    }

    private static String actionId(AgentChatEventAdapter adapter, String name) {
        List<ServerSentEvent<String>> frames = adapter.adapt(event(name, Map.of()));
        assertEquals(1, frames.size());
        assertEquals("progress", frames.getFirst().event());
        return (String) AgentRunResult.eventData(frames.getFirst().data()).get("actionId");
    }

    private static AgentRunClient.RunEvent event(String name, Map<String, Object> fields) {
        return event(1L, name, fields);
    }

    private static AgentRunClient.RunEvent event(long sequence, String name, Map<String, Object> fields) {
        Map<String, Object> data = new LinkedHashMap<>(Map.of(
                "runId", "run", "conversationId", "conv", "requestId", "req", "dispatchVersion", 3));
        data.putAll(fields);
        return new AgentRunClient.RunEvent(sequence, name, JSON.toJSONString(data));
    }
}
